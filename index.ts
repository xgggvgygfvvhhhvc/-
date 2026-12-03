import { createClient } from "npm:@supabase/supabase-js@2";

const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};
const reply = (status: number, body: Record<string, unknown>) =>
  new Response(JSON.stringify(body), { status, headers });

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers });
  if (req.method !== "POST") return reply(405, { error: "Method not allowed" });
  try {
    const token = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "").trim();
    if (!token) return reply(401, { error: "ابتدا وارد حساب کاربری شوید" });

    const url = Deno.env.get("SUPABASE_URL");
    const publishableKeys = JSON.parse(Deno.env.get("SUPABASE_PUBLISHABLE_KEYS") ?? "{}");
    const secretKeys = JSON.parse(Deno.env.get("SUPABASE_SECRET_KEYS") ?? "{}");
    const publishable = publishableKeys.default ?? Deno.env.get("SUPABASE_ANON_KEY");
    const secret = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? secretKeys.default;
    if (!url || !publishable || !secret) return reply(503, { error: "پیکربندی امن سرور کامل نیست" });

    const authClient = createClient(url, publishable, {
      global: { headers: { Authorization: `Bearer ${token}` } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: authData, error: authError } = await authClient.auth.getUser(token);
    const user = authData?.user;
    if (authError || !user) return reply(401, { error: "نشست کاربری معتبر نیست" });
    if (user.is_anonymous) return reply(403, { error: "برای ثبت سفارش باید حساب دائمی داشته باشید" });

    const body = await req.json();
    const items = body?.items;
    if (!Array.isArray(items) || items.length < 1 || items.length > 40 ||
      items.some((item) => !item || typeof item.product_id !== "string" || !Number.isInteger(item.quantity))) {
      return reply(400, { error: "اقلام سبد خرید معتبر نیستند" });
    }

    const db = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data, error } = await db.rpc("create_mobile_order", {
      p_user_id: user.id,
      p_customer_name: String(body?.customer_name ?? ""),
      p_phone: String(body?.phone ?? ""),
      p_address: String(body?.address ?? ""),
      p_city: String(body?.city ?? ""),
      p_postal_code: String(body?.postal_code ?? "") || null,
      p_notes: String(body?.notes ?? "") || null,
      p_items: items,
    });
    if (error) return reply(400, { error: error.message || "ثبت سفارش انجام نشد" });
    return reply(200, { ok: true, order: data });
  } catch (_error) {
    return reply(500, { error: "خطای داخلی؛ دوباره تلاش کنید" });
  }
});
