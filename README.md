# اپلیکیشن Native داینامیک آبسان

نسخه مستقل اندروید با Kotlin و Jetpack Compose؛ این برنامه سایت را در WebView باز نمی‌کند. اپ و سایت از همان پروژه Supabase و همان جداول فروشگاه استفاده می‌کنند.

## امکانات پیاده‌سازی‌شده

- صفحه اصلی، فهرست محصولات، دسته‌بندی و جست‌وجو
- جزئیات محصول، قیمت، موجودی و تصاویر
- سبد خرید و ثبت سفارش
- ثبت سفارش با پرداخت کارت‌به‌کارت؛ درگاه پرداخت آنلاین در اپ فعال نیست
- بارگذاری رسید در Storage خصوصی `payment-receipts`
- مشاهده سفارش‌ها، وضعیت و اقلام سفارش
- پیام‌رسان مشتری و مدیریت
- درخواست استعلام قیمت و درخواست خدمات
- پنل مدیریت سفارش‌ها و تغییر وضعیت
- بررسی و تأیید/رد رسید پرداخت
- مدیریت موجودی کالا
- تنظیم شماره کارت و نام صاحب کارت در `site_settings` با کلید `storefront.payment`
- نگهداری نشست ورود در فضای رمزنگاری‌شده دستگاه
- ساخت APK با GitHub Actions

هزینه ارسال در هنگام ثبت سفارش صفر است و مطابق تنظیمات فروشگاه، بعد از بررسی نشانی اعلام می‌شود و هنگام تحویل دریافت می‌شود.

## اتصال Supabase

این پروژه برای همان پروژه Supabase داینامیک آبسان تنظیم شده است:

- URL: `https://zlwtqrvjytkklqabulvq.supabase.co`
- جدول‌ها: `products`, `categories`, `orders`, `order_items`, `payment_submissions`, `customer_messages`, `site_settings` و جداول مرتبط موجود
- Storage: `dynamic-absan-media` برای تصاویر عمومی و `payment-receipts` برای رسیدهای خصوصی

**کلید موردنیاز اپ فقط کلید عمومی (Publishable یا anon قدیمی) است. هرگز `service_role` یا `sb_secret` را داخل برنامه، ZIP، GitHub یا APK قرار ندهید.**

### تنظیم GitHub Secrets

در مخزن GitHub برو به:

`Settings → Secrets and variables → Actions → New repository secret`

دو Secret بساز:

1. `SUPABASE_URL` با مقدار `https://zlwtqrvjytkklqabulvq.supabase.co`
2. `SUPABASE_ANON_KEY` با مقدار کلید عمومی پروژه Supabase (Publishable key یا anon legacy)

### ساخت APK

1. کل محتویات این پوشه را در ریشه مخزن GitHub قرار بده؛ یعنی `settings.gradle` و `build.gradle` باید در ریشه مخزن باشند.
2. از تب **Actions** گردش کار **Build Dynamic Absan Android APK** را انتخاب کن.
3. روی **Run workflow** بزن یا یک commit جدید انجام بده.
4. پس از سبز شدن اجرا، پایین صفحه در بخش **Artifacts** فایل `DynamicAbsan-Android-APK` را دریافت کن.
5. ZIP آرتیفکت را استخراج و `app-debug.apk` را روی گوشی نصب کن.

برای ساخت محلی نیز می‌توانی از Android Studio و Gradle 8.9 استفاده کنی و کلید عمومی را از متغیر محیطی `SUPABASE_ANON_KEY` بدهی.

## آماده‌سازی سمت Supabase

برای ثبت سفارش موبایل، تابع امن `create_mobile_order` و Edge Function به نام `mobile-create-order` در پروژه متصل‌شده ایجاد و فعال شده‌اند. Edge Function توکن کاربر را اعتبارسنجی می‌کند و سپس با دسترسی سروری، تابع تراکنشی را اجرا می‌کند. اجرای تابع دیتابیس فقط برای نقش `service_role` مجاز است؛ کلید سروری فقط در محیط امن Supabase باقی می‌ماند.

فایل SQL همراه پروژه در مسیر `supabase/migrations/202612030001_create_mobile_order.sql` برای نگهداری نسخه و بازسازی در محیط دیگر قرار دارد. در پروژه متصل‌شده، تغییرات لازم اعمال شده‌اند؛ لازم نیست این SQL را دوباره اجرا کنی.

## ورود و مدیریت

- مشتری با ایمیل و رمز عبور Supabase ثبت‌نام یا وارد می‌شود.
- اگر تأیید ایمیل در Supabase فعال باشد، باید ایمیل را تأیید کند.
- برای دسترسی مدیریت، حساب باید در `app_metadata` دارای `role: admin` باشد؛ برنامه از همان تابع `is_admin()` و منطق فعلی پروژه استفاده می‌کند.
- SMS یا سرویس پیامکی خارجی استفاده نمی‌شود.

## نکات امنیتی و محدودیت‌ها

- کلید عمومی داخل APK قابل استخراج است؛ امنیت داده‌ها بر پایه RLS و Edge Function امن است، نه مخفی‌کردن کلید عمومی.
- رسیدهای پرداخت در bucket خصوصی قرار می‌گیرند و فقط مالک سفارش یا مدیر مجاز به خواندن آن‌هاست.
- برای نمایش شماره کارت، مدیر باید از پنل اپ شماره کارت و نام صاحب کارت را ذخیره کند. این اطلاعات در همان `site_settings` مشترک ذخیره می‌شود.
- اپلیکیشن مستقل است، اما برای محصولات، حساب، سفارش‌ها و پیام‌ها به اینترنت نیاز دارد؛ چون دیتابیس با سایت مشترک است.
- خروجی فعلی GitHub Actions نسخه Debug است. برای انتشار عمومی در فروشگاه‌ها باید کلید امضای Release جداگانه ایجاد و در GitHub Secrets نگهداری شود.

## ساختار اصلی

```text
.
├── .github/workflows/build-apk.yml
├── app/
│   ├── build.gradle
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/dainamicabsan/app/
│       │   ├── MainActivity.kt
│       │   └── SupabaseApi.kt
│       └── res/values/styles.xml
├── supabase/
│   ├── functions/mobile-create-order/index.ts
│   └── migrations/202612030001_create_mobile_order.sql
├── build.gradle
├── gradle.properties
└── settings.gradle
```
