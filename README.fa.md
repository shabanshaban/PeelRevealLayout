# روکش جدید برای اندروید

این پروژه یک کامپوننت مستقل به نام `PeelRevealLayout` دارد. دکمه، تصویر، متن یا
یک لایه کامل را داخل آن قرار بده؛ روکش با کشیدن به چپ یا لمس کنار می رود و سپس
عملکرد اصلی همان آیتم قابل استفاده است.

## اجرا

پروژه را در Android Studio باز کن و ماژول **sample** را اجرا کن. نمونه شامل
دکمه، تصویر و متن مربعی است. با دکمه تعویض حساب می توانی مستقل بودن وضعیت حساب
A و B را ببینی. دکمه بازنشانی، فقط همین سه نمونه را برای حساب انتخاب شده برمی گرداند.

نیازمندی ها: SDK 36، جاوا 17 یا بالاتر و گوشی با اندروید 7 یا بالاتر.

```powershell
.\gradlew.bat :sample:assembleDebug
```

## استفاده در اپ دیگر

برای گرفتن کتابخانه از Gradle، مخزن JitPack را به فهرست مخزن های پروژه اضافه کن:

```kotlin
maven { url = uri("https://jitpack.io") }
```

سپس در وابستگی های ماژول اپ، به جای `VERSION` یک تگ یا شناسه کامیت ثابت بگذار:

```kotlin
implementation("com.github.shabanshaban.PeelRevealLayout:peelreveal:VERSION")
```

قبل از استفاده در نسخه منتشر شده، موفق بودن ساخت همان نسخه در JitPack را بررسی کن.
برای استفاده به صورت ماژول محلی، روش زیر هم قابل استفاده است.

ماژول `peelreveal` را به پروژه اضافه کن و داخل `settings.gradle.kts` بنویس:

```kotlin
include(":peelreveal")
```

داخل وابستگی های ماژول اپ:

```kotlin
implementation(project(":peelreveal"))
```

این کتابخانه به Compose، کلاس های زبان فلای، فونت خاص یا کتابخانه انیمیشن وابسته نیست.

## استفاده در XML

```xml
<io.github.shabanshaban.peelreveal.PeelRevealLayout
    android:id="@+id/newFeatureCover"
    android:layout_width="wrap_content"
    android:layout_height="wrap_content"
    app:peelCornerRadius="16dp">

    <!-- دکمه، تصویر، متن یا لایه مورد نظر را اینجا قرار بده -->

</io.github.shabanshaban.peelreveal.PeelRevealLayout>
```

شناسه و listener خود آیتم را نگه دار. constraint ها و margin مربوط به قرارگیری
در صفحه را روی لایه بیرونی بگذار. متن روکش، رنگ و شعاع گوشه ها قابل تنظیم هستند.
برای هدف خیلی کوچک، فضای لمس 48dp در نظر بگیر و خود آیتم را وسط آن قرار بده.

## نمایش یک بار برای هر حساب و آیتم

```kotlin
binding.newFeatureCover.bindFeature(
    featureKey = "audio_book_entry_v1",
    accountKey = user.id.toString(),
)
```

شناسه حساب را از پروفایل فعلی بگیر. برای هر آیتم یک کلید ثابت و مستقل انتخاب کن.
وضعیت بعد از کامل شدن باز شدن روکش ذخیره می شود و با بستن برنامه برنمی گردد.
برای مورد قدیمی، `isNew = false` بده. با تعویض حساب یا آیتم RecyclerView، دوباره
`bindFeature` را صدا بزن.

ذخیره سازی محلی است و با پاک کردن داده های اپ یا حذف برنامه پاک می شود. می توانی
با پیاده سازی `PeelFeatureStore` ذخیره سازی دلخواه خودت را متصل کنی.

## وضعیت بررسی

ساختار منابع و فایل های XML بررسی شده اند. کامپایل این محیط قبل از شروع، به خاطر
عدم دسترسی به دانلود Gradle متوقف شد. اجرای نمونه روی گوشی هنوز باید انجام شود.

جزئیات بیشتر و روش های تنظیم در [راهنمای انگلیسی](README.md) آمده است.
