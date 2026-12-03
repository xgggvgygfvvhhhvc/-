package com.dainamicabsan.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DeepBlue = Color(0xFF073B5C)
private val Ocean = Color(0xFF087EAE)
private val Aqua = Color(0xFFE7F6FC)
private val Canvas = Color(0xFFF5F9FC)
private val Ink = Color(0xFF1B3444)

class MainActivity : ComponentActivity() {
    private val api by lazy { SupabaseApi(applicationContext) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DynamicAbsanRoot(api, this) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DynamicAbsanRoot(api: SupabaseApi, activity: MainActivity) {
    val scope = rememberCoroutineScope()
    var route by remember { mutableStateOf("home") }
    var user by remember { mutableStateOf(api.currentUser) }
    var isAdmin by remember { mutableStateOf(false) }
    var products by remember { mutableStateOf<List<Product>>(emptyList()) }
    var categories by remember { mutableStateOf<List<Category>>(emptyList()) }
    var orders by remember { mutableStateOf<List<StoreOrder>>(emptyList()) }
    var selectedOrder by remember { mutableStateOf<StoreOrder?>(null) }
    var selectedProduct by remember { mutableStateOf<Product?>(null) }
    var orderLines by remember { mutableStateOf<List<OrderLine>>(emptyList()) }
    var messages by remember { mutableStateOf<List<StoreMessage>>(emptyList()) }
    var receipts by remember { mutableStateOf<List<ReceiptSubmission>>(emptyList()) }
    var adminProducts by remember { mutableStateOf<List<Product>>(emptyList()) }
    var adminMessages by remember { mutableStateOf<List<StoreMessage>>(emptyList()) }
    var receiptPreviewUrl by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(org.json.JSONObject()) }
    val cart = remember { mutableStateMapOf<String, Int>() }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("") }

    fun runTask(success: String? = null, block: suspend () -> Unit) {
        scope.launch {
            busy = true
            notice = null
            try {
                block()
                if (success != null) notice = success
                user = api.currentUser
                isAdmin = api.currentUser?.isAdmin == true
            } catch (e: Exception) {
                notice = e.message ?: "عملیات انجام نشد"
            } finally { busy = false }
        }
    }

    suspend fun refreshStore() {
        products = api.loadProducts()
        categories = api.loadCategories()
        settings = api.loadSettings()
    }

    suspend fun refreshOrders() { orders = api.loadOrders() }

    LaunchedEffect(Unit) {
        busy = true
        try {
            api.restoreSession()
            user = api.currentUser
            isAdmin = api.currentUser?.isAdmin == true
            if (user != null) isAdmin = api.isAdmin()
            refreshStore()
            if (user != null) refreshOrders()
        } catch (e: Exception) { notice = e.message ?: "اتصال اولیه برقرار نشد" }
        finally { busy = false }
    }

    val visibleProducts = products.filter { p ->
        (search.isBlank() || p.name.contains(search, true) || p.sku.contains(search, true) || p.description.contains(search, true)) &&
            (categoryFilter.isBlank() || p.categoryId == categoryFilter)
    }
    val cartCount = cart.values.sum()
    val showBottom = route in listOf("home", "products", "cart", "orders", "profile")

    MaterialTheme(
        colorScheme = lightColorScheme(primary = DeepBlue, secondary = Ocean, background = Canvas, surface = Color.White, onPrimary = Color.White)
    ) {
        Scaffold(
            containerColor = Canvas,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("داینامیک آبسان", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 19.sp)
                            Text("راهکار هوشمند آب و تأسیسات ساختمان", color = Color(0xFFD8F2FF), fontSize = 10.sp)
                        }
                    },
                    navigationIcon = {
                        if (!showBottom) IconButton(onClick = { route = when (route) { "checkout", "product", "messages", "admin" -> "profile"; "receipt_preview" -> "admin"; "order_detail", "receipt" -> "orders"; else -> "home" } }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "بازگشت", tint = Color.White)
                        } else Icon(Icons.Default.WaterDrop, contentDescription = null, tint = Color.White, modifier = Modifier.padding(start = 14.dp))
                    },
                    actions = {
                        IconButton(onClick = { runTask { refreshStore(); if (user != null) refreshOrders() } }) {
                            Icon(Icons.Default.Refresh, contentDescription = "به‌روزرسانی", tint = Color.White)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = DeepBlue)
                )
            },
            bottomBar = {
                if (showBottom) NavigationBar(containerColor = Color.White) {
                    NavigationBarItem(selected = route == "home", onClick = { route = "home" }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("خانه") })
                    NavigationBarItem(selected = route == "products", onClick = { route = "products" }, icon = { Icon(Icons.Default.Inventory2, null) }, label = { Text("محصولات") })
                    NavigationBarItem(selected = route == "cart", onClick = { route = "cart" }, icon = { BadgedBox(badge = { if (cartCount > 0) Badge { Text(cartCount.toString()) } }) { Icon(Icons.Default.ShoppingCart, null) } }, label = { Text("سبد") })
                    NavigationBarItem(selected = route == "orders", onClick = { if (user == null) route = "profile" else { runTask { refreshOrders() }; route = "orders" } }, icon = { Icon(Icons.Default.ListAlt, null) }, label = { Text("سفارش‌ها") })
                    NavigationBarItem(selected = route == "profile", onClick = { route = "profile" }, icon = { Icon(Icons.Default.AccountCircle, null) }, label = { Text("حساب") })
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (notice != null) {
                    Surface(color = if (notice!!.contains("انجام نشد") || notice!!.contains("خطا")) Color(0xFFFFE9E7) else Color(0xFFE7F5E9), modifier = Modifier.fillMaxWidth()) {
                        Text(notice!!, color = Ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), fontSize = 13.sp)
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ocean)
                when (route) {
                    "home" -> HomeScreen(products, categories, settings, onProducts = { route = "products" }, onProduct = { selectedProduct = it; route = "product" }, onAdd = { p -> cart[p.id] = (cart[p.id] ?: 0) + 1; notice = "به سبد خرید اضافه شد" }, onCategory = { categoryFilter = it; route = "products" })
                    "products" -> ProductsScreen(visibleProducts, categories, search, { search = it }, categoryFilter, { categoryFilter = it }, onProduct = { selectedProduct = it; route = "product" }, onAdd = { p -> cart[p.id] = (cart[p.id] ?: 0) + 1; notice = "به سبد خرید اضافه شد" })
                    "product" -> selectedProduct?.let { ProductDetailScreen(it, onAdd = { cart[it.id] = (cart[it.id] ?: 0) + 1; notice = "به سبد خرید اضافه شد"; route = "cart" }, onQuote = { route = "quote" }) } ?: EmptyState("محصولی انتخاب نشده است")
                    "cart" -> CartScreen(products, cart, onQuantity = { id, q -> if (q <= 0) cart.remove(id) else cart[id] = q }, onCheckout = { if (cart.isEmpty()) notice = "سبد خرید خالی است" else if (user == null) route = "profile" else route = "checkout" })
                    "checkout" -> CheckoutScreen(products, cart, onSubmit = { name, phone, address, city, postal, notes ->
                        runTask {
                            val result = api.createOrder(name, normalizeDigits(phone), address, city, normalizeDigits(postal), notes, cart.toMap())
                            val orderData = result.optJSONObject("order") ?: result
                            cart.clear(); refreshOrders()
                            notice = "کد سفارش: ${orderData.optString("order_code")}"
                            route = "orders"
                        }
                    })
                    "orders" -> OrdersScreen(orders, onRefresh = { runTask { refreshOrders() } }, onOpen = { order ->
                        selectedOrder = order
                        runTask { orderLines = api.loadOrderLines(order.id) }
                        route = "order_detail"
                    })
                    "order_detail" -> selectedOrder?.let { OrderDetailScreen(it, orderLines, onReceipt = { route = "receipt" }) } ?: EmptyState("سفارشی انتخاب نشده است")
                    "receipt" -> selectedOrder?.let { order -> ReceiptScreen(order, settings, onSubmit = { uri, payer, tracking ->
                        runTask("رسید پرداخت ارسال شد و در انتظار بررسی مدیریت است") { api.uploadReceipt(activity, order, uri, payer, tracking); route = "orders"; refreshOrders() }
                    }) } ?: EmptyState("سفارش پیدا نشد")
                    "profile" -> ProfileScreen(user, isAdmin, onSignIn = { email, pass -> runTask("ورود موفق بود") { api.signIn(email, pass); user = api.currentUser; isAdmin = api.isAdmin(); refreshOrders() } }, onSignUp = { email, pass -> runTask { api.signUp(email, pass) } }, onSignOut = { runTask("از حساب خارج شدید") { api.signOut(); user = null; isAdmin = false; orders = emptyList() } }, onMessages = { if (user == null) notice = "ابتدا وارد حساب شوید" else { runTask { messages = api.loadMessages() }; route = "messages" } }, onAdmin = { runTask { isAdmin = api.isAdmin(); if (!isAdmin) throw ApiException("دسترسی مدیریت برای این حساب فعال نیست"); orders = api.loadAllOrders(); receipts = api.loadPaymentSubmissions(); adminProducts = api.loadAdminProducts(); adminMessages = api.loadAllMessages() }; route = "admin" }, onQuote = { route = "quote" }, onService = { route = "service" })
                    "messages" -> MessagesScreen(messages, onSend = { body -> runTask("پیام ارسال شد") { api.sendMessage(body); messages = api.loadMessages() } }, onRefresh = { runTask { messages = api.loadMessages() } })
                    "admin" -> AdminScreen(orders, receipts, adminProducts, adminMessages, settings,
                        onRefresh = { runTask { orders = api.loadAllOrders(); receipts = api.loadPaymentSubmissions(); adminProducts = api.loadAdminProducts(); adminMessages = api.loadAllMessages(); settings = api.loadSettings() } },
                        onStatus = { order, status -> runTask("وضعیت سفارش به‌روزرسانی شد") { api.updateOrderStatus(order.id, status); orders = api.loadAllOrders() } },
                        onReceipt = { receipt, approve -> runTask("رسید بررسی شد") { api.reviewReceipt(receipt, approve); receipts = api.loadPaymentSubmissions(); orders = api.loadAllOrders() } },
                        onPreview = { receipt -> runTask { receiptPreviewUrl = api.signedReceiptUrl(receipt.receiptPath); route = "receipt_preview" } },
                        onStock = { product, stock -> runTask("موجودی به‌روزرسانی شد") { api.updateProductStock(product.id, stock); adminProducts = api.loadAdminProducts(); products = api.loadProducts() } },
                        onSavePayment = { card, holder -> runTask("اطلاعات کارت ذخیره شد") { api.savePaymentSettings(normalizeDigits(card), holder); settings = api.loadSettings() } },
                        onAdminMessage = { uid, body -> runTask("پیام مدیریت ارسال شد") { api.sendMessage(body, uid, true); adminMessages = api.loadAllMessages() } })
                    "receipt_preview" -> ReceiptPreviewScreen(receiptPreviewUrl)
                    "quote" -> SimpleRequestScreen("درخواست استعلام قیمت", "شرح نیاز یا محصول موردنظر", onSubmit = { name, phone, city, message -> runTask("درخواست استعلام ارسال شد") { api.createQuote(name, phone, user?.email ?: "", city, message); route = "home" } })
                    "service" -> SimpleRequestScreen("درخواست خدمات", "نوع خدمات و توضیحات", onSubmit = { name, phone, city, message -> runTask("درخواست خدمات ثبت شد") { api.createServiceRequest(name, phone, city, "سرویس و تعمیر", "", message); route = "home" } })
                    else -> HomeScreen(products, categories, settings, onProducts = { route = "products" }, onProduct = { selectedProduct = it; route = "product" }, onAdd = { p -> cart[p.id] = (cart[p.id] ?: 0) + 1 }, onCategory = { categoryFilter = it; route = "products" })
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(products: List<Product>, categories: List<Category>, settings: org.json.JSONObject, onProducts: () -> Unit, onProduct: (Product) -> Unit, onAdd: (Product) -> Unit, onCategory: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Surface(color = DeepBlue, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("آب سالم، انتخاب مطمئن", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("تجهیزات و قطعات تخصصی تصفیه آب و تأسیسات ساختمان", color = Color(0xFFDDF5FF), fontSize = 14.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onProducts, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = DeepBlue)) { Text("مشاهده محصولات") }
                }
            }
        }
        item { SectionTitle("دسته‌بندی‌ها", "دسته موردنظر را انتخاب کن") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                categories.take(3).forEach { category -> AssistChip(onClick = { onCategory(category.id) }, label = { Text(category.name, maxLines = 1) }) }
            }
        }
        item { SectionTitle("محصولات منتخب", "محصولات به‌روز از فروشگاه") }
        if (products.isEmpty()) item { EmptyState("هنوز محصول منتشرشده‌ای در فروشگاه وجود ندارد") }
        items(products.take(8), key = { it.id }) { product -> ProductCard(product, onClick = { onProduct(product) }, onAdd = { onAdd(product) }) }
        item { OutlinedButton(onClick = onProducts, modifier = Modifier.fillMaxWidth()) { Text("مشاهده همه محصولات") } }
    }
}

@Composable
private fun ProductsScreen(products: List<Product>, categories: List<Category>, search: String, onSearch: (String) -> Unit, selectedCategory: String, onCategory: (String) -> Unit, onProduct: (Product) -> Unit, onAdd: (Product) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), leadingIcon = { Icon(Icons.Default.Search, null) }, placeholder = { Text("جست‌وجوی نام یا کد کالا") }, singleLine = true, shape = RoundedCornerShape(16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selectedCategory.isBlank(), { onCategory("") }, label = { Text("همه") })
            categories.forEach { FilterChip(selectedCategory == it.id, { onCategory(it.id) }, label = { Text(it.name, maxLines = 1) }) }
        }
        if (products.isEmpty()) EmptyState("محصولی با این مشخصات پیدا نشد")
        else LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(products, key = { it.id }) { ProductCard(it, { onProduct(it) }, { onAdd(it) }) }
        }
    }
}

@Composable
private fun ProductCard(product: Product, onClick: () -> Unit, onAdd: () -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(18.dp), shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.clickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (product.imageUrl.isNotBlank()) AsyncImage(model = product.imageUrl, contentDescription = product.name, modifier = Modifier.size(100.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
            else Box(Modifier.size(100.dp).clip(RoundedCornerShape(14.dp)).background(Aqua), contentAlignment = Alignment.Center) { Icon(Icons.Default.WaterDrop, null, tint = Ocean, modifier = Modifier.size(42.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(product.name, color = DeepBlue, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (product.sku.isNotBlank()) Text("کد کالا: ${product.sku}", color = Color.Gray, fontSize = 10.sp)
                Text(product.description, color = Color.Gray, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(product.price.toman(), color = Ocean, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                if (product.stock <= 0) Text("ناموجود", color = Color(0xFFB3261E), fontSize = 11.sp)
            }
            IconButton(onClick = onAdd, enabled = product.stock > 0 && product.price > 0) { Icon(Icons.Default.ShoppingCart, "افزودن", tint = Ocean) }
        }
    }
}

@Composable
private fun ProductDetailScreen(product: Product, onAdd: (Product) -> Unit, onQuote: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(color = Color.White, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(16.dp)) {
                    if (product.imageUrl.isNotBlank()) AsyncImage(product.imageUrl, product.name, Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Fit)
                    else Box(Modifier.fillMaxWidth().height(200.dp).background(Aqua, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.WaterDrop, null, tint = Ocean, modifier = Modifier.size(80.dp)) }
                    Spacer(Modifier.height(16.dp))
                    Text(product.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DeepBlue)
                    Text("کد کالا: ${product.sku.ifBlank { "ثبت نشده" }}", color = Color.Gray, fontSize = 12.sp)
                    Text(product.price.toman(), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ocean)
                    Text("موجودی: ${product.stock}", color = Ink)
                    Divider(Modifier.padding(vertical = 8.dp))
                    Text(product.description.ifBlank { "توضیحی برای این محصول ثبت نشده است." }, color = Ink)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { onAdd(product) }, enabled = product.stock > 0 && product.price > 0, modifier = Modifier.fillMaxWidth()) { Text("افزودن به سبد خرید") }
                    if (product.allowQuote || product.price <= 0) OutlinedButton(onClick = onQuote, modifier = Modifier.fillMaxWidth()) { Text("درخواست استعلام قیمت") }
                }
            }
        }
    }
}

@Composable
private fun CartScreen(products: List<Product>, cart: SnapshotStateMap<String, Int>, onQuantity: (String, Int) -> Unit, onCheckout: () -> Unit) {
    val selected = products.filter { cart.containsKey(it.id) }
    val total = selected.sumOf { it.price * (cart[it.id] ?: 0) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("سبد خرید", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DeepBlue)
        if (selected.isEmpty()) EmptyState("سبد خرید شما خالی است")
        else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(selected, key = { it.id }) { p ->
                    Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(p.name, color = DeepBlue, fontWeight = FontWeight.Bold); Text(p.price.toman(), color = Ocean); Text("جمع: ${(p.price * (cart[p.id] ?: 0)).toman()}", fontSize = 12.sp) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onQuantity(p.id, (cart[p.id] ?: 0) - 1) }) { Text("−", fontSize = 24.sp) }
                                Text((cart[p.id] ?: 0).toString(), fontWeight = FontWeight.Bold)
                                IconButton(onClick = { onQuantity(p.id, (cart[p.id] ?: 0) + 1) }, enabled = (cart[p.id] ?: 0) < p.stock) { Text("+", fontSize = 22.sp) }
                            }
                        }
                    }
                }
            }
            Surface(color = Color.White, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("جمع کالاها"); Text(total.toman(), fontWeight = FontWeight.Bold, color = Ocean) }
                    Text("هزینه ارسال پس از بررسی نشانی اعلام و هنگام تحویل دریافت می‌شود.", color = Color.Gray, fontSize = 11.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onCheckout, modifier = Modifier.fillMaxWidth()) { Text("ادامه و ثبت سفارش") }
                }
            }
        }
    }
}

@Composable
private fun CheckoutScreen(products: List<Product>, cart: Map<String, Int>, onSubmit: (String, String, String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var postal by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    val total = products.filter { cart.containsKey(it.id) }.sumOf { it.price * (cart[it.id] ?: 0) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("اطلاعات تحویل سفارش", fontSize = 21.sp, color = DeepBlue, fontWeight = FontWeight.Bold) }
        item { FormField("نام و نام خانوادگی", name, { name = it }) }
        item { FormField("شماره تماس", phone, { phone = it }, keyboard = KeyboardType.Phone) }
        item { FormField("شهر", city, { city = it }) }
        item { FormField("نشانی کامل", address, { address = it }, minLines = 3) }
        item { FormField("کد پستی (اختیاری)", postal, { postal = it }, keyboard = KeyboardType.Number) }
        item { FormField("توضیحات سفارش (اختیاری)", notes, { notes = it }, minLines = 2) }
        item {
            Surface(color = Aqua, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("مبلغ کالاها: ${total.toman()}", color = DeepBlue, fontWeight = FontWeight.Bold)
                    Text("پرداخت کالا از طریق کارت‌به‌کارت و ارسال رسید انجام می‌شود.", color = Ink, fontSize = 12.sp)
                    Text("هزینه ارسال جداگانه هنگام تحویل دریافت می‌شود.", color = Ink, fontSize = 12.sp)
                }
            }
        }
        item { Button(onClick = { onSubmit(name, phone, address, city, postal, notes) }, modifier = Modifier.fillMaxWidth(), enabled = name.trim().length >= 2 && phone.filter { it.isDigit() }.length >= 8 && address.trim().length >= 8 && city.trim().length >= 2) { Text("ثبت نهایی سفارش") } }
    }
}

@Composable
private fun OrdersScreen(orders: List<StoreOrder>, onRefresh: () -> Unit, onOpen: (StoreOrder) -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("سفارش‌های من", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = DeepBlue); IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, null) } }
        if (orders.isEmpty()) EmptyState("هنوز سفارشی ثبت نکرده‌اید")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(orders, key = { it.id }) { order ->
                Surface(color = Color.White, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().clickable { onOpen(order) }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("سفارش ${order.code}", color = DeepBlue, fontWeight = FontWeight.Bold); StatusPill(order.status) }
                        Text(order.total.toman(), color = Ocean, fontWeight = FontWeight.Bold)
                        Text("پرداخت: ${paymentLabel(order.paymentStatus)}", color = Color.Gray, fontSize = 12.sp)
                        Text("تاریخ: ${formatDate(order.createdAt)}", color = Color.Gray, fontSize = 11.sp)
                        Text("مشاهده جزئیات و ارسال رسید ←", color = Ocean, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderDetailScreen(order: StoreOrder, lines: List<OrderLine>, onReceipt: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("جزئیات سفارش ${order.code}", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = DeepBlue) }
        item { Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("وضعیت: ${statusLabel(order.status)}", fontWeight = FontWeight.Bold, color = Ocean)
            Text("وضعیت پرداخت: ${paymentLabel(order.paymentStatus)}")
            Text("مبلغ کالاها: ${order.total.toman()}")
            Text("هزینه ارسال: ${if (order.shipping == 0L) "پس از بررسی نشانی" else order.shipping.toman()}")
            if (order.shippingCollected > 0) Text("هزینه ارسال دریافت‌شده: ${order.shippingCollected.toman()}")
            if (order.trackingNumber.isNotBlank()) Text("کد رهگیری: ${order.trackingNumber}", color = Ocean, fontWeight = FontWeight.Bold)
            Text("گیرنده: ${order.customerName}")
            Text("نشانی: ${order.city}، ${order.address}")
        } } }
        item { Text("اقلام سفارش", fontWeight = FontWeight.Bold, color = DeepBlue, fontSize = 17.sp) }
        items(lines) { line -> Surface(color = Color.White, shape = RoundedCornerShape(12.dp)) { Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) { Column(Modifier.weight(1f)) { Text(line.name, fontWeight = FontWeight.SemiBold); Text("تعداد: ${line.quantity}", color = Color.Gray, fontSize = 12.sp) }; Text(line.lineTotal.toman(), color = Ocean, fontWeight = FontWeight.Bold) } } }
        if (order.paymentStatus != "paid" && order.status != "cancelled") item { Button(onClick = onReceipt, modifier = Modifier.fillMaxWidth()) { Text("ارسال تصویر رسید پرداخت") } }
        item { Text("یادآوری: هزینه ارسال در این مرحله دریافت نمی‌شود و هنگام تحویل کالا پرداخت خواهد شد.", color = Color.Gray, fontSize = 12.sp) }
    }
}

@Composable
private fun ReceiptScreen(order: StoreOrder, settings: org.json.JSONObject, onSubmit: (Uri, String, String) -> Unit) {
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var payer by remember { mutableStateOf("") }
    var tracking by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selectedUri = it }
    val payment = settings.optJSONObject("storefront.payment") ?: org.json.JSONObject()
    val card = payment.optString("card_number").ifBlank { payment.optString("cardNumber") }
    val holder = payment.optString("card_holder").ifBlank { payment.optString("cardHolder") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("ارسال رسید پرداخت", fontSize = 21.sp, color = DeepBlue, fontWeight = FontWeight.Bold) }
        item { Text("سفارش ${order.code} — مبلغ ${order.total.toman()}", color = Ocean, fontWeight = FontWeight.Bold) }
        item {
            Surface(color = Aqua, shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(14.dp)) {
                Text("اطلاعات کارت فروشگاه", fontWeight = FontWeight.Bold, color = DeepBlue)
                Text(if (card.isBlank()) "اطلاعات کارت هنوز در تنظیمات فروشگاه ثبت نشده است. پیش از پرداخت با پشتیبانی هماهنگ کنید." else card, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (holder.isNotBlank()) Text("به نام: $holder")
                Text("پس از واریز، تصویر رسید را انتخاب و ارسال کنید.", fontSize = 12.sp)
            } }
        }
        item { OutlinedButton(onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }, modifier = Modifier.fillMaxWidth()) { Text(if (selectedUri == null) "انتخاب تصویر یا PDF رسید" else "فایل رسید انتخاب شد ✓") } }
        item { FormField("نام پرداخت‌کننده", payer, { payer = it }) }
        item { FormField("شماره پیگیری (اختیاری)", tracking, { tracking = it }) }
        item { Button(onClick = { selectedUri?.let { onSubmit(it, payer, tracking) } }, enabled = selectedUri != null, modifier = Modifier.fillMaxWidth()) { Text("ارسال رسید برای تأیید مدیریت") } }
        item { Text("رسید در فضای خصوصی ذخیره می‌شود و فقط صاحب سفارش و مدیریت می‌توانند آن را مشاهده کنند.", color = Color.Gray, fontSize = 11.sp) }
    }
}

@Composable
private fun ProfileScreen(user: AppUser?, isAdmin: Boolean, onSignIn: (String, String) -> Unit, onSignUp: (String, String) -> Unit, onSignOut: () -> Unit, onMessages: () -> Unit, onAdmin: () -> Unit, onQuote: () -> Unit, onService: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var signup by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("حساب کاربری", fontSize = 22.sp, color = DeepBlue, fontWeight = FontWeight.Bold) }
        if (user == null) {
            item { Text("برای ثبت سفارش، مشاهده سفارش‌ها و گفت‌وگو با پشتیبانی وارد حساب شوید.", color = Color.Gray) }
            item { FormField("ایمیل", email, { email = it }, keyboard = KeyboardType.Email) }
            item { OutlinedTextField(password, { password = it }, label = { Text("رمز عبور") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(14.dp)) }
            item { Button(onClick = { if (signup) onSignUp(email, password) else onSignIn(email, password) }, modifier = Modifier.fillMaxWidth(), enabled = email.contains("@") && password.length >= 6) { Text(if (signup) "ساخت حساب" else "ورود") } }
            item { TextButton(onClick = { signup = !signup }) { Text(if (signup) "حساب دارم؛ ورود" else "حساب ندارم؛ ثبت‌نام") } }
            item { Text("ثبت‌نام با ایمیل انجام می‌شود. در صورت فعال بودن تأیید ایمیل، صندوق ورودی خود را بررسی کنید.", color = Color.Gray, fontSize = 11.sp) }
        } else {
            item { Surface(color = Aqua, shape = RoundedCornerShape(18.dp)) { Column(Modifier.fillMaxWidth().padding(16.dp)) { Text(user.email, color = DeepBlue, fontWeight = FontWeight.Bold); Text(if (isAdmin) "مدیر فروشگاه" else "مشتری داینامیک آبسان", color = Ocean, fontSize = 12.sp) } } }
            item { MenuButton("پیام‌رسان پشتیبانی", Icons.Default.Chat, onMessages) }
            item { MenuButton("درخواست استعلام قیمت", Icons.Default.Search, onQuote) }
            item { MenuButton("درخواست سرویس و تعمیر", Icons.Default.Tune, onService) }
            if (isAdmin) item { MenuButton("پنل مدیریت اپلیکیشن", Icons.Default.Inventory2, onAdmin) }
            item { OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("خروج از حساب") } }
        }
        item { Text("داینامیک آبسان · نسخه ۱.۰.۰", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp)) }
    }
}

@Composable
private fun MessagesScreen(messages: List<StoreMessage>, onSend: (String) -> Unit, onRefresh: () -> Unit) {
    var body by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("گفت‌وگو با پشتیبانی", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = DeepBlue); IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, null) } }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), reverseLayout = false) {
            items(messages, key = { it.id }) { msg ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (msg.senderRole == "customer") Arrangement.End else Arrangement.Start) {
                    Surface(color = if (msg.senderRole == "customer") Aqua else Color.White, shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max = 300.dp)) {
                        Column(Modifier.padding(12.dp)) { Text(msg.body, color = Ink); Text(formatDate(msg.createdAt), fontSize = 9.sp, color = Color.Gray) }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(body, { body = it }, modifier = Modifier.weight(1f), placeholder = { Text("پیام شما...") }, maxLines = 3, shape = RoundedCornerShape(16.dp))
            Button(onClick = { if (body.isNotBlank()) { onSend(body); body = "" } }, enabled = body.trim().isNotEmpty()) { Text("ارسال") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminScreen(
    orders: List<StoreOrder>,
    receipts: List<ReceiptSubmission>,
    products: List<Product>,
    messages: List<StoreMessage>,
    settings: org.json.JSONObject,
    onRefresh: () -> Unit,
    onStatus: (StoreOrder, String) -> Unit,
    onReceipt: (ReceiptSubmission, Boolean) -> Unit,
    onPreview: (ReceiptSubmission) -> Unit,
    onStock: (Product, Int) -> Unit,
    onSavePayment: (String, String) -> Unit,
    onAdminMessage: (String, String) -> Unit
) {
    var tab by remember { mutableStateOf("orders") }
    val tabs = listOf("orders", "receipts", "stock", "payment", "messages")
    val titles = listOf("سفارش‌ها", "رسیدها", "موجودی", "کارت", "پیام‌ها")
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("پنل مدیریت", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = DeepBlue)
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, null) }
        }
        ScrollableTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0), edgePadding = 0.dp) {
            tabs.forEachIndexed { index, key -> Tab(selected = tab == key, onClick = { tab = key }, text = { Text(titles[index], fontSize = 11.sp) }) }
        }
        when (tab) {
            "orders" -> {
                if (orders.isEmpty()) EmptyState("سفارشی ثبت نشده است")
                else LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(orders, key = { it.id }) { order ->
                        Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("${order.code} · ${order.customerName}", color = DeepBlue, fontWeight = FontWeight.Bold)
                                Text("${order.total.toman()} · ${order.phone}", color = Ocean)
                                Text("${order.city}، ${order.address}", fontSize = 11.sp, color = Color.Gray)
                                if (order.trackingNumber.isNotBlank()) Text("رهگیری: ${order.trackingNumber}", color = Ocean, fontSize = 11.sp)
                                Text("وضعیت فعلی: ${statusLabel(order.status)}", fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    listOf("confirmed", "processing", "packed", "shipped", "delivered", "cancelled").forEach { status ->
                                        TextButton(onClick = { onStatus(order, status) }, contentPadding = PaddingValues(horizontal = 3.dp)) { Text(statusLabel(status), fontSize = 9.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "receipts" -> {
                if (receipts.isEmpty()) EmptyState("رسید پرداختی برای بررسی وجود ندارد")
                else LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(receipts, key = { it.id }) { receipt ->
                        Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("سفارش: ${receipt.orderId.take(8)}", color = DeepBlue, fontWeight = FontWeight.Bold)
                                Text("مبلغ: ${receipt.amount.toman()} · ${receipt.status}")
                                Text("پرداخت‌کننده: ${receipt.payer.ifBlank { "ثبت نشده" }}")
                                Text("شماره پیگیری: ${receipt.tracking.ifBlank { "ثبت نشده" }}")
                                OutlinedButton(onClick = { onPreview(receipt) }, modifier = Modifier.fillMaxWidth()) { Text("مشاهده رسید") }
                                if (receipt.status == "pending") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onReceipt(receipt, true) }, modifier = Modifier.weight(1f)) { Text("تأیید رسید") }
                                    OutlinedButton(onClick = { onReceipt(receipt, false) }, modifier = Modifier.weight(1f)) { Text("رد رسید") }
                                }
                            }
                        }
                    }
                }
            }
            "stock" -> {
                val stockValues = remember(products) { androidx.compose.runtime.mutableStateMapOf<String, String>().apply { products.forEach { put(it.id, it.stock.toString()) } } }
                if (products.isEmpty()) EmptyState("محصولی برای مدیریت موجودی نیست")
                else LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(products, key = { it.id }) { product ->
                        Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f)) { Text(product.name, color = DeepBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp); Text(product.sku, color = Color.Gray, fontSize = 10.sp) }
                                OutlinedTextField(value = stockValues[product.id] ?: product.stock.toString(), onValueChange = { stockValues[product.id] = normalizeDigits(it).filter(Char::isDigit).take(6) }, modifier = Modifier.width(90.dp), label = { Text("موجودی") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                                IconButton(onClick = { onStock(product, (stockValues[product.id] ?: "0").toIntOrNull() ?: product.stock) }) { Icon(Icons.Default.Refresh, "ذخیره", tint = Ocean) }
                            }
                        }
                    }
                }
            }
            "payment" -> {
                val payment = settings.optJSONObject("storefront.payment") ?: org.json.JSONObject()
                var cardNumber by remember(settings) { mutableStateOf(payment.optString("card_number").ifBlank { payment.optString("cardNumber") }) }
                var cardHolder by remember(settings) { mutableStateOf(payment.optString("card_holder").ifBlank { payment.optString("cardHolder") }) }
                Column(Modifier.fillMaxSize().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("اطلاعات کارت برای پرداخت مشتریان", color = DeepBlue, fontWeight = FontWeight.Bold)
                    FormField("شماره کارت", cardNumber, { cardNumber = it }, keyboard = KeyboardType.Number)
                    FormField("نام صاحب کارت", cardHolder, { cardHolder = it })
                    Button(onClick = { onSavePayment(cardNumber, cardHolder) }, modifier = Modifier.fillMaxWidth(), enabled = cardNumber.length >= 16 && cardHolder.trim().length >= 2) { Text("ذخیره اطلاعات کارت") }
                    Text("این اطلاعات در کلید storefront.payment ذخیره می‌شود تا سایت و اپ بتوانند از یک منبع مشترک بخوانند.", color = Color.Gray, fontSize = 11.sp)
                }
            }
            "messages" -> {
                var targetId by remember { mutableStateOf("") }
                var body by remember { mutableStateOf("") }
                Column(Modifier.fillMaxSize().padding(top = 10.dp)) {
                    Text("پیام‌های اخیر مشتریان", color = DeepBlue, fontWeight = FontWeight.Bold)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(messages, key = { it.id }) { msg ->
                            Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().clickable { targetId = msg.userId }) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("شناسه مشتری: ${msg.userId}", color = Ocean, fontSize = 10.sp)
                                    Text(msg.body, color = Ink, fontSize = 13.sp)
                                    Text(if (msg.senderRole == "customer") "پیام مشتری" else "پاسخ مدیریت", color = Color.Gray, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                    FormField("شناسه کاربر برای پاسخ", targetId, { targetId = it })
                    OutlinedTextField(body, { body = it }, modifier = Modifier.fillMaxWidth(), label = { Text("متن پاسخ") }, minLines = 2, maxLines = 3)
                    Button(onClick = { onAdminMessage(targetId, body); body = "" }, modifier = Modifier.fillMaxWidth(), enabled = targetId.length >= 30 && body.trim().isNotEmpty()) { Text("ارسال پاسخ") }
                }
            }
        }
    }
}

@Composable
private fun ReceiptPreviewScreen(url: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("نمایش رسید پرداخت", color = DeepBlue, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("لینک موقت و خصوصی رسید آماده است. برای مشاهده فایل، آن را با برنامه مناسب دستگاه باز کنید.", color = Color.Gray)
        Button(onClick = {
            if (url.isNotBlank()) {
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))
                context.startActivity(intent)
            }
        }, enabled = url.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("بازکردن رسید") }
    }
}

@Composable
private fun SimpleRequestScreen(title: String, hint: String, onSubmit: (String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DeepBlue)
        FormField("نام و نام خانوادگی", name, { name = it })
        FormField("شماره تماس", phone, { phone = it }, keyboard = KeyboardType.Phone)
        FormField("شهر", city, { city = it })
        FormField(hint, message, { message = it }, minLines = 4)
        Button(onClick = { onSubmit(name, phone, city, message) }, modifier = Modifier.fillMaxWidth(), enabled = name.trim().length >= 2 && phone.filter { it.isDigit() }.length >= 8 && message.trim().length >= 5) { Text("ارسال درخواست") }
    }
}

@Composable
private fun FormField(label: String, value: String, onValue: (String) -> Unit, keyboard: KeyboardType = KeyboardType.Text, minLines: Int = 1) {
    OutlinedTextField(value, onValue, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = keyboard), minLines = minLines, maxLines = if (minLines == 1) 1 else 5, shape = RoundedCornerShape(14.dp))
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column { Text(title, color = DeepBlue, fontWeight = FontWeight.Bold, fontSize = 18.sp); Text(subtitle, color = Color.Gray, fontSize = 11.sp) }
}

@Composable
private fun MenuButton(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(icon, null, tint = Ocean); Text(title, color = Ink, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun StatusPill(status: String) {
    Surface(color = Aqua, shape = CircleShape) { Text(statusLabel(status), color = DeepBlue, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) }
}

@Composable
private fun EmptyState(message: String) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Text(message, color = Color.Gray, fontSize = 13.sp) }
}

private fun normalizeDigits(value: String): String = buildString {
    value.forEach { ch ->
        append(when (ch) {
            in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
            in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
            else -> ch
        })
    }
}

private fun statusLabel(value: String): String = when (value) {
    "new" -> "ثبت‌شده"; "payment_review" -> "بررسی پرداخت"; "confirmed" -> "تأییدشده"; "processing" -> "در حال آماده‌سازی"; "packed" -> "بسته‌بندی‌شده"; "shipped" -> "ارسال‌شده"; "in_transit" -> "در مسیر"; "out_for_delivery" -> "در حال تحویل"; "delivered" -> "تحویل‌شده"; "cancelled" -> "لغوشده"; "returned" -> "مرجوع‌شده"; else -> value
}
private fun paymentLabel(value: String): String = when (value) { "pending" -> "در انتظار پرداخت"; "pending_review" -> "در انتظار تأیید رسید"; "paid" -> "پرداخت تأیید شد"; "failed" -> "ناموفق"; "refunded" -> "بازپرداخت‌شده"; else -> value }
private fun formatDate(value: String): String = try { val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US); val date = parser.parse(value.substringBefore('.').removeSuffix("Z")); SimpleDateFormat("yyyy/MM/dd", Locale("fa" )).format(date ?: Date()) } catch (_: Exception) { value.take(10) }
