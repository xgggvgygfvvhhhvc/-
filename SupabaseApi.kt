package com.dainamicabsan.app

import android.content.Context
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

class ApiException(message: String, val statusCode: Int = 0) : Exception(message)

data class AppUser(val id: String, val email: String, val phone: String = "", val isAdmin: Boolean = false)
data class Product(
    val id: String,
    val name: String,
    val slug: String,
    val sku: String,
    val description: String,
    val price: Long,
    val comparePrice: Long,
    val stock: Int,
    val imageUrl: String,
    val categoryId: String,
    val featured: Boolean,
    val allowQuote: Boolean
)
data class Category(val id: String, val name: String, val slug: String)
data class StoreOrder(
    val id: String,
    val code: String,
    val status: String,
    val paymentStatus: String,
    val total: Long,
    val shipping: Long,
    val createdAt: String,
    val customerName: String,
    val phone: String,
    val address: String,
    val city: String,
    val trackingNumber: String = "",
    val shippingCollected: Long = 0L
)
data class OrderLine(val name: String, val quantity: Int, val unitPrice: Long, val lineTotal: Long)
data class StoreMessage(val id: String, val body: String, val senderRole: String, val createdAt: String, val userId: String = "")
data class ReceiptSubmission(val id: String, val orderId: String, val receiptPath: String, val amount: Long, val status: String, val payer: String, val tracking: String)

class SupabaseApi(context: Context) {
    private val base = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey = BuildConfig.SUPABASE_ANON_KEY
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .build()
    private val prefs = run {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context,
            "dynamic_absan_secure_session",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var currentUser: AppUser? = null
        private set
    private var accessToken: String? = prefs.getString("access", null)
    private var refreshToken: String? = prefs.getString("refresh", null)
    private var expiresAt: Long = prefs.getLong("expires", 0L)

    private fun saveSession(json: JSONObject) {
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        if (access.isBlank()) return
        accessToken = access
        refreshToken = refresh.ifBlank { refreshToken }
        expiresAt = System.currentTimeMillis() / 1000L + json.optLong("expires_in", 3600L)
        val user = json.optJSONObject("user") ?: JSONObject()
        val id = user.optString("id")
        val email = user.optString("email")
        val phone = user.optString("phone")
        val appMeta = user.optJSONObject("app_metadata") ?: JSONObject()
        val isAdmin = appMeta.optString("role") == "admin"
        currentUser = if (id.isNotBlank()) AppUser(id, email, phone, isAdmin) else null
        prefs.edit()
            .putString("access", accessToken)
            .putString("refresh", refreshToken)
            .putLong("expires", expiresAt)
            .putString("uid", currentUser?.id)
            .putString("email", currentUser?.email)
            .putString("phone", currentUser?.phone)
            .putBoolean("admin", currentUser?.isAdmin == true)
            .apply()
    }

    private fun clearSession() {
        accessToken = null
        refreshToken = null
        expiresAt = 0L
        currentUser = null
        prefs.edit().clear().apply()
    }

    suspend fun restoreSession() {
        val uid = prefs.getString("uid", null)
        val email = prefs.getString("email", null)
        if (!uid.isNullOrBlank() && !email.isNullOrBlank() && !accessToken.isNullOrBlank()) {
            currentUser = AppUser(uid, email, prefs.getString("phone", "") ?: "", prefs.getBoolean("admin", false))
            if (expiresAt < System.currentTimeMillis() / 1000L + 90) {
                try { refreshSession() } catch (_: Exception) { clearSession() }
            }
            if (currentUser != null) {
                try {
                    val userJson = rawRequest("/auth/v1/user", "GET", null, accessToken)
                    val meta = userJson.optJSONObject("app_metadata") ?: JSONObject()
                    currentUser = currentUser?.copy(
                        email = userJson.optString("email", currentUser!!.email),
                        phone = userJson.optString("phone", currentUser!!.phone),
                        isAdmin = meta.optString("role") == "admin"
                    )
                    prefs.edit().putBoolean("admin", currentUser?.isAdmin == true).apply()
                } catch (_: Exception) { clearSession() }
            }
        }
    }

    private suspend fun refreshSession() {
        val token = refreshToken ?: throw ApiException("نشست منقضی شده است؛ دوباره وارد شوید")
        val body = JSONObject().put("refresh_token", token)
        val json = rawRequest("/auth/v1/token?grant_type=refresh_token", "POST", body, null)
        saveSession(json)
    }

    private suspend fun validToken(): String? {
        if (accessToken.isNullOrBlank()) return null
        if (expiresAt < System.currentTimeMillis() / 1000L + 60) refreshSession()
        return accessToken
    }

    private suspend fun rawRequest(
        path: String,
        method: String,
        json: JSONObject? = null,
        bearer: String? = null,
        bytes: ByteArray? = null,
        contentType: String = "application/json",
        extraHeaders: Map<String, String> = emptyMap()
    ): JSONObject = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) throw ApiException("کلید عمومی Supabase تنظیم نشده است")
        val body = when {
            bytes != null -> bytes.toRequestBody(contentType.toMediaType())
            json != null -> json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            method == "GET" || method == "DELETE" -> null
            else -> ByteArray(0).toRequestBody(null)
        }
        val builder = Request.Builder().url(base + path)
            .addHeader("apikey", apiKey)
            .addHeader("Accept", "application/json")
        if (!bearer.isNullOrBlank()) builder.addHeader("Authorization", "Bearer $bearer")
        else builder.addHeader("Authorization", "Bearer $apiKey")
        extraHeaders.forEach { (k, v) -> builder.addHeader(k, v) }
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(body!!)
            "PATCH" -> builder.patch(body!!)
            "PUT" -> builder.put(body!!)
            "DELETE" -> if (body != null) builder.delete(body) else builder.delete()
            else -> throw ApiException("روش درخواست پشتیبانی نمی‌شود")
        }
        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val parsed = try { if (text.isBlank()) JSONObject() else JSONObject(text) } catch (_: Exception) { JSONObject().put("raw", text) }
            if (!response.isSuccessful) {
                val message = parsed.optString("message").ifBlank {
                    parsed.optString("error_description").ifBlank { parsed.optString("error").ifBlank { "خطای ارتباط با سرور (${response.code})" } }
                }
                throw ApiException(message, response.code)
            }
            parsed
        }
    }

    private suspend fun apiRequest(path: String, method: String = "GET", json: JSONObject? = null,
                                   authenticated: Boolean = true, extraHeaders: Map<String, String> = emptyMap()): JSONObject {
        val token = if (authenticated) validToken() else null
        if (authenticated && token.isNullOrBlank()) throw ApiException("برای ادامه وارد حساب کاربری شوید")
        return rawRequest(path, method, json, token, extraHeaders = extraHeaders)
    }

    private suspend fun apiArray(path: String, authenticated: Boolean = false): JSONArray {
        val token = if (authenticated) validToken() else null
        if (authenticated && token.isNullOrBlank()) throw ApiException("ابتدا وارد حساب شوید")
        return withContext(Dispatchers.IO) {
            val request = Request.Builder().url(base + path)
                .addHeader("apikey", apiKey)
                .addHeader("Authorization", "Bearer ${token ?: apiKey}")
                .addHeader("Accept", "application/json")
                .get().build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val msg = try { JSONObject(text).optString("message") } catch (_: Exception) { "خطای دریافت اطلاعات (${response.code})" }
                    throw ApiException(msg.ifBlank { "خطای دریافت اطلاعات (${response.code})" }, response.code)
                }
                JSONArray(text)
            }
        }
    }

    suspend fun signUp(email: String, password: String) {
        val result = rawRequest("/auth/v1/signup", "POST", JSONObject().put("email", email.trim()).put("password", password), null)
        if (result.has("access_token")) saveSession(result)
        else throw ApiException("حساب ساخته شد. ایمیل تأیید را بررسی کن و سپس وارد شو.")
    }

    suspend fun signIn(email: String, password: String) {
        val result = rawRequest("/auth/v1/token?grant_type=password", "POST", JSONObject().put("email", email.trim()).put("password", password), null)
        saveSession(result)
        if (currentUser == null) throw ApiException("ورود انجام شد اما اطلاعات حساب دریافت نشد")
        try {
            val user = rawRequest("/auth/v1/user", "GET", null, accessToken)
            val meta = user.optJSONObject("app_metadata") ?: JSONObject()
            currentUser = currentUser?.copy(isAdmin = meta.optString("role") == "admin", phone = user.optString("phone"))
            prefs.edit().putBoolean("admin", currentUser?.isAdmin == true).putString("phone", currentUser?.phone).apply()
        } catch (_: Exception) { }
    }

    suspend fun signOut() {
        try { apiRequest("/auth/v1/logout?scope=local", "POST", JSONObject()) } finally { clearSession() }
    }

    suspend fun loadProducts(): List<Product> {
        val arr = apiArray("/rest/v1/products?select=id,name,slug,sku,short_description,description,price_toman,compare_at_price_toman,stock_quantity,image_urls,category_id,is_featured,allow_quote&is_published=eq.true&order=is_featured.desc,created_at.desc")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val images = o.optJSONArray("image_urls")
            Product(
                id = o.optString("id"), name = o.optString("name"), slug = o.optString("slug"), sku = o.optString("sku"),
                description = o.optString("short_description").ifBlank { o.optString("description") },
                price = o.optLong("price_toman"), comparePrice = o.optLong("compare_at_price_toman"),
                stock = o.optInt("stock_quantity"), imageUrl = publicImage(images?.optString(0).orEmpty()),
                categoryId = o.optString("category_id"), featured = o.optBoolean("is_featured"), allowQuote = o.optBoolean("allow_quote")
            )
        }
    }

    suspend fun loadAdminProducts(): List<Product> {
        val arr = apiArray("/rest/v1/products?select=id,name,slug,sku,short_description,description,price_toman,compare_at_price_toman,stock_quantity,image_urls,category_id,is_featured,allow_quote&order=created_at.desc&limit=200", true)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val images = o.optJSONArray("image_urls")
            Product(o.optString("id"), o.optString("name"), o.optString("slug"), o.optString("sku"),
                o.optString("short_description").ifBlank { o.optString("description") }, o.optLong("price_toman"),
                o.optLong("compare_at_price_toman"), o.optInt("stock_quantity"), publicImage(images?.optString(0).orEmpty()),
                o.optString("category_id"), o.optBoolean("is_featured"), o.optBoolean("allow_quote"))
        }
    }

    suspend fun loadCategories(): List<Category> {
        val arr = apiArray("/rest/v1/categories?select=id,name,slug&is_active=eq.true&order=sort_order.asc")
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { Category(it.optString("id"), it.optString("name"), it.optString("slug")) } }
    }

    suspend fun loadSettings(): JSONObject {
        val arr = apiArray("/rest/v1/site_settings?select=key,value")
        val result = JSONObject()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            result.put(o.optString("key"), o.optJSONObject("value") ?: JSONObject())
        }
        return result
    }

    suspend fun createOrder(name: String, phone: String, address: String, city: String, postal: String, notes: String, cart: Map<String, Int>): JSONObject {
        val items = JSONArray()
        cart.forEach { (id, quantity) -> items.put(JSONObject().put("product_id", id).put("quantity", quantity)) }
        val body = JSONObject()
            .put("customer_name", name)
            .put("phone", phone)
            .put("address", address)
            .put("city", city)
            .put("postal_code", postal)
            .put("notes", notes)
            .put("items", items)
        return apiRequest("/functions/v1/mobile-create-order", "POST", body, true)
    }

    suspend fun loadOrders(): List<StoreOrder> {
        val uid = currentUser?.id ?: throw ApiException("ابتدا وارد حساب شوید")
        val arr = apiArray("/rest/v1/orders?select=id,order_code,status,payment_status,total_toman,shipping_toman,shipping_collected_toman,tracking_number,created_at,customer_name,phone,address,city&user_id=eq.$uid&order=created_at.desc", true)
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.toOrder() }
    }

    suspend fun loadAllOrders(): List<StoreOrder> {
        val arr = apiArray("/rest/v1/orders?select=id,order_code,status,payment_status,total_toman,shipping_toman,shipping_collected_toman,tracking_number,created_at,customer_name,phone,address,city&order=created_at.desc&limit=100", true)
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.toOrder() }
    }

    suspend fun loadOrderLines(orderId: String): List<OrderLine> {
        val arr = apiArray("/rest/v1/order_items?select=product_name,quantity,unit_price_toman,line_total_toman&order_id=eq.$orderId", true)
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { OrderLine(it.optString("product_name"), it.optInt("quantity"), it.optLong("unit_price_toman"), it.optLong("line_total_toman")) } }
    }

    suspend fun uploadReceipt(context: Context, order: StoreOrder, uri: Uri, payer: String, tracking: String) {
        val userId = currentUser?.id ?: throw ApiException("ابتدا وارد حساب شوید")
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw ApiException("خواندن فایل انتخاب‌شده ممکن نشد")
        if (bytes.size > 8 * 1024 * 1024) throw ApiException("حجم رسید باید کمتر از ۸ مگابایت باشد")
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        if (mime !in setOf("application/pdf", "image/jpeg", "image/png", "image/webp")) {
            throw ApiException("فرمت رسید باید JPG، PNG، WEBP یا PDF باشد")
        }
        val ext = when (mime) { "application/pdf" -> "pdf"; "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
        val path = "$userId/${order.id}/${UUID.randomUUID()}.$ext"
        val token = validToken() ?: throw ApiException("ابتدا وارد حساب شوید")
        rawRequest("/storage/v1/object/payment-receipts/$path", "POST", null, token, bytes, mime, mapOf("x-upsert" to "false"))
        val row = JSONObject()
            .put("order_id", order.id)
            .put("user_id", userId)
            .put("receipt_path", path)
            .put("payer_name", payer)
            .put("tracking_code", tracking)
            .put("amount_toman", order.total)
            .put("status", "pending")
        apiRequest("/rest/v1/payment_submissions", "POST", row, true, mapOf("Prefer" to "return=minimal"))
    }

    suspend fun loadPaymentSubmissions(): List<ReceiptSubmission> {
        val arr = apiArray("/rest/v1/payment_submissions?select=id,order_id,receipt_path,amount_toman,status,payer_name,tracking_code&order=created_at.desc&limit=100", true)
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { ReceiptSubmission(it.optString("id"), it.optString("order_id"), it.optString("receipt_path"), it.optLong("amount_toman"), it.optString("status"), it.optString("payer_name"), it.optString("tracking_code")) } }
    }

    suspend fun reviewReceipt(submission: ReceiptSubmission, approve: Boolean) {
        val status = if (approve) "approved" else "rejected"
        apiRequest("/rest/v1/payment_submissions?id=eq.${submission.id}", "PATCH", JSONObject().put("status", status).put("admin_note", if (approve) "تأیید شد" else "رسید نیاز به بررسی مجدد دارد").put("reviewed_by", currentUser?.id).put("reviewed_at", java.time.Instant.now().toString()), true, mapOf("Prefer" to "return=minimal"))
        if (approve) {
            apiRequest("/rest/v1/orders?id=eq.${submission.orderId}", "PATCH", JSONObject().put("payment_status", "paid").put("paid_at", java.time.Instant.now().toString()).put("status", "confirmed"), true, mapOf("Prefer" to "return=minimal"))
        }
    }

    suspend fun updateOrderStatus(orderId: String, status: String) {
        apiRequest("/rest/v1/orders?id=eq.$orderId", "PATCH", JSONObject().put("status", status), true, mapOf("Prefer" to "return=minimal"))
    }

    suspend fun loadMessages(userId: String = currentUser?.id ?: ""): List<StoreMessage> {
        val arr = apiArray("/rest/v1/customer_messages?select=id,body,sender_role,created_at&user_id=eq.$userId&order=created_at.asc&limit=200", true)
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { StoreMessage(it.optString("id"), it.optString("body"), it.optString("sender_role"), it.optString("created_at"), it.optString("user_id")) } }
    }

    suspend fun loadAllMessages(): List<StoreMessage> {
        val arr = apiArray("/rest/v1/customer_messages?select=id,user_id,body,sender_role,created_at&order=created_at.desc&limit=200", true)
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { StoreMessage(it.optString("id"), it.optString("body"), it.optString("sender_role"), it.optString("created_at"), it.optString("user_id")) } }
    }

    suspend fun sendMessage(body: String, userId: String = currentUser?.id ?: "", asAdmin: Boolean = false) {
        val row = JSONObject().put("user_id", userId).put("sender_id", currentUser?.id).put("sender_role", if (asAdmin) "admin" else "customer").put("body", body.trim())
        apiRequest("/rest/v1/customer_messages", "POST", row, true, mapOf("Prefer" to "return=minimal"))
    }

    suspend fun isAdmin(): Boolean {
        val token = validToken() ?: return false
        val user = rawRequest("/auth/v1/user", "GET", null, token)
        val meta = user.optJSONObject("app_metadata") ?: JSONObject()
        val admin = meta.optString("role") == "admin"
        currentUser = currentUser?.copy(isAdmin = admin)
        prefs.edit().putBoolean("admin", admin).apply()
        return admin
    }

    suspend fun createQuote(name: String, phone: String, email: String, city: String, message: String) {
        val row = JSONObject().put("name", name).put("phone", phone).put("email", email).put("city", city).put("message", message)
        apiRequest("/rest/v1/quote_requests", "POST", row, false, mapOf("Prefer" to "return=minimal"))
    }

    suspend fun createServiceRequest(name: String, phone: String, city: String, type: String, address: String, message: String) {
        val row = JSONObject().put("name", name).put("phone", phone).put("city", city).put("service_type", type).put("address", address).put("message", message)
        apiRequest("/rest/v1/service_requests", "POST", row, false, mapOf("Prefer" to "return=minimal"))
    }

    suspend fun updateProductStock(productId: String, stock: Int) {
        apiRequest("/rest/v1/products?id=eq.$productId", "PATCH", JSONObject().put("stock_quantity", stock), true, mapOf("Prefer" to "return=minimal"))
    }

    suspend fun savePaymentSettings(cardNumber: String, cardHolder: String) {
        val value = JSONObject().put("card_number", cardNumber.trim()).put("card_holder", cardHolder.trim())
        val row = JSONObject().put("key", "storefront.payment").put("value", value).put("updated_at", java.time.Instant.now().toString())
        apiRequest("/rest/v1/site_settings?on_conflict=key", "POST", row, true, mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"))
    }

    suspend fun signedReceiptUrl(path: String): String {
        val result = apiRequest("/storage/v1/object/sign/payment-receipts/$path", "POST", JSONObject().put("expiresIn", 600), true)
        val signed = result.optString("signedURL")
        if (signed.startsWith("http")) return signed
        return when {
            signed.startsWith("/storage/v1/") -> base + signed
            signed.startsWith("/") -> base + "/storage/v1" + signed
            else -> base + "/storage/v1/$signed"
        }
    }

    private fun publicImage(path: String): String {
        if (path.isBlank()) return ""
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        return "$base/storage/v1/object/public/dynamic-absan-media/${path.trimStart('/')}"
    }

    private fun JSONObject.toOrder() = StoreOrder(
        id = optString("id"), code = optString("order_code"), status = optString("status"),
        paymentStatus = optString("payment_status"), total = optLong("total_toman"), shipping = optLong("shipping_toman"),
        createdAt = optString("created_at"), customerName = optString("customer_name"), phone = optString("phone"),
        address = optString("address"), city = optString("city"), trackingNumber = optString("tracking_number"),
        shippingCollected = optLong("shipping_collected_toman")
    )
}

fun Long.toman(): String = if (this <= 0L) "استعلام قیمت" else String.format("%,d تومان", this)
