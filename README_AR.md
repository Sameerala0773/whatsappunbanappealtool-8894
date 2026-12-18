# أداة طلبات فك حظر واتساب (أندرويد)

تطبيق أندرويد مبني بـ **Kotlin + Material 3** بنفس خصائص مستودع `dev-coco/WhatsApp-Batch-Unbanned-Tool` مع واجهة عربية كاملة (RTL) ودعم طريقتين للإرسال (يدوية عبر Gmail أو تلقائية عبر Google Apps Script).

## 1. بناء ملف APK تلقائياً عبر GitHub Actions
1. ارفع محتويات هذا المجلد إلى مستودع GitHub جديد.
2. افتح تبويب **Actions** ثم شغّل **Build Android APK** (يعمل تلقائياً عند كل `push`).
3. بعد اكتمال البناء، حمّل ملف `WhatsAppUnbanAppealTool-debug-apk` من قسم **Artifacts**.

## 2. طريقة الإرسال الأولى (مباشرة بدون إعداد)
1. افتح تبويب **الإرسال** واكتب الأرقام بالصيغة الدولية (رقم في كل سطر).
2. اضغط **تجهيز القائمة** ثم **إرسال الطلب التالي** لفتح Gmail برسالة جاهزة إلى `support@support.whatsapp.com`.

## 3. طريقة الإرسال والمزامنة التلقائية عبر Google Apps Script
1. أنشئ جدول **Google Sheets** جديداً وأضف ورقتين باسم: `Data` و `Result`.
2. افتح **Extensions ← Apps Script** والصق محتوى الملف `google_apps_script/code.gs`.
3. استبدل `YOUR_SHEET_ID` بمعرّف الجدول، ثم اضغط **Deploy ← New deployment ← Web app**:
   - **Execute as:** `Me`
   - **Who has access:** `Anyone`
4. انسخ رابط الـ Web app والصقه في تبويب **السجل** داخل التطبيق ثم اضغط **اختبار الاتصال والمزامنة**.
5. يمكنك الآن استخدام **إرسال تلقائي عبر Apps Script** و **مزامنة الردود من Gmail (Apps Script)** مباشرة.
