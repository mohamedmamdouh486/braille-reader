# قارئ برايل — تطبيق أندرويد لقراءة برايل عربي من صورة

تطبيق أندرويد (Java، بدون Gradle) يقرا صورة برايل — من الكاميرا أو من الملفات — ويحوّلها نص عربي مقروء بالصوت عبر TalkBack/TTS. شغّال **أوفلاين بالكامل**، الموديل جوه الـAPK.

النسخة الحالية: **1.1** (versionCode 2) · package `com.mohamed.braille` · APK ~32.8 ميجا.

---

## كيف بيشتغل (٣ مراحل)

1. **كشف الخلايا** — نموذج YOLOv8-m (مشروع DotNeuralNet، رخصة MIT) بيكتشف مكان كل خلية برايل في الصورة. النموذج بيتنبأ بـ٦٤ نمط نقط (مش حروف)، فمحايد لغويًا.
2. **قراءة النقط** — مصنّف CNN صغير (٦ مخارج sigmoid) بيقرا النقط الستة جوه كل خلية. اتدرب هنا على داتاسيت Angelina (CC-BY 4.0).
3. **الترتيب والتحويل** — ترتيب الخلايا في سطور مع ملاءمة ميل (عشان الصور المايلة)، استنتاج المسافات من الفجوات، وتحويل النمط لحرف عربي بجدول liblouis `ar-ar-g1` (برايل عربي الموحد، Mada قطر، LGPL-2.1+).

الكود الأساسي في `app/src/main/java/com/mohamed/braille/`:
- `BrailleOcr.java` — السلسلة كاملة (خالص Java، من غير أي اعتماد على أندرويد، فبيتشغل على JVM للاختبار).
- `ArabicBraille.java` — جدول النمط ← الحرف العربي (مولّد من liblouis).
- `MainActivity.java` — الواجهة العربية، الكاميرا، TTS، نسخ، مشاركة، أوصاف TalkBack.
- `SimpleFileProvider.java` — مزوّد ملفات بسيط لكتابة صورة الكاميرا بدون مكتبات دعم.

## نتائج الدقة (مقاسة فعليًا)

| مجموعة الاختبار | عدد الخلايا | دقة الحرف |
|---|---|---|
| ١٥ صورة برايل **حقيقية** (موبايل، من مستخدمين) | ٣٦٢٢ | **٩٩.٢%** |
| ٤٣ صفحة برايل **مطبوع** | ١٣٢٨٦ | **٩٩.١%** |

- السرعة: ~٠.٧ ثانية للصورة على معالج واحد (CPU).
- التفاصيل الكاملة في `RESULTS.md`.
- ⚠️ الصور **المولّدة بكود** مش مقياس صحيح (النقط المسطحة مش زي البرايل البارز)، وبتطلع أخطاء في نقط مفردة.

## الملفات المطلوبة للبناء

| ملف | من فين |
|---|---|
| `app/src/main/assets/braille_det.onnx` (٢٦.١ ميجا) | **مش موجود في الـzip** (حجمه أكبر من حد المرفقات). شغّل `tools/get_model.sh` وهو بينزّله ويحوّله ويضبط بصمته. |
| `app/src/main/assets/cell_cls_int8.onnx` (٢٢ كيلو) | موجود في الـzip (مصنّف الخلايا المدرّب). |

`tools/get_model.sh` بينزّل `yolov8_braille.pt` من ريبو DotNeuralNet، ويصدّره ONNX، ويعمل تكميم int8 للأوزان بس (W8A32) بالسكربت `training/quant_w8a32.py`.
البصمة المتوقعة للملف الناتج: `54277733f5b7f057482d7c8c076fe1c4c8c0ad9396df14ed8d325e8468d063ca` (٢٦٬١٣٧٬٠٨٦ بايت).

## البناء (بدون Gradle ولا Android Studio)

محتاج: JDK 17 · Android build-tools 33 (`aapt2`, `d8`, `zipalign`, `apksigner`) · `android.jar` (API 33) · ONNX Runtime Android AAR (1.20.0) مفكوك.

```
export JDK=/path/to/jdk-17
export BT=/path/to/build-tools/33.0.0
export PLATFORM_JAR=/path/to/platform-33/android.jar
export ORT_CLASSES_JAR=/path/to/ort-android/classes.jar
export ORT_JNI_DIR=/path/to/ort-android/jni
bash build_apk.sh
```

`build_apk.sh` بيعمل: aapt2 compile → aapt2 link → javac → d8 → دمج `classes.dex` + `assets` (بـ `zip -0` غير مضغوط) + `lib/arm64-v8a` → zipalign → apksigner.

**التوقيع:** السكربت بيستخدم `app/keystore.jks` لو موجود، وإلا بيولّد واحد جديد بكلمة سر عشوائية ويحفظها في `app/keystore.pass` (خارج المستودع). **مفتاح التوقيع مش موجود في الـzip** — أي بناء جديد لازم يكون بنفس المفتاح بتاع النسخ السابقة عشان التحديث يتركب فوق القديم.

## اختبار المنطق بدون جهاز

```
bash tests/compile.sh            # يبني BrailleOcr + ArabicBraille + أدوات الاختبار على JVM
bash tests/run_accuracy.sh list.txt   # قايمة مسارات صور + ملف .csv جنب كل صورة
java ... OcrText image.jpg braille_det.onnx cell_cls_int8.onnx   # يطبع النص العربي لصورة واحدة
```

بيانات الاختبار: AngelinaDataset (https://github.com/IlyaOvodov/AngelinaDataset) — أنوتیشن CSV لكل خلية.

## إعادة تدريب مصنّف الخلايا (اختياري)

`training/` فيه: `build_crops.py` (تقطيع الخلايا من الداتاسيت مع jitter)، `train.py` (الشبكة والتدريب)، `export_cls.py` (تصدير ONNX)، `quant_w8a32.py` (تكميم أوزان الكاشف).

## الرخص

- كود التطبيق: ملك صاحب المشروع.
- DotNeuralNet (نموذج كشف الخلايا): MIT — https://github.com/snoop2head/DotNeuralNet
- AngelinaDataset (بيانات تدريب مصنّف الخلايا): CC-BY 4.0 — يلزم ذكر المصدر.
- جدول برايل العربي: liblouis `ar-ar-g1` — LGPL-2.1+ (Mada / Qatar Assistive Technology Center).
- ONNX Runtime: MIT.

## قيود معروفة

- مكتبات **arm64-v8a** بس.
- الكاميرا / TalkBack / TTS **مش متجربين على جهاز حقيقي** (البناء والمنطق والمحتويات متحققة فقط).
- الميل القوي (>١٠°) في الصور لسه متجربش على صور حقيقية.

## ملاحظة على سكربتات التدريب

سكربتات `training/` مكتوبة بأسماء مسارات محلية من بيئة التطوير (`/workspace/eval/...`). عدّل `CKPT` ومسارات الصور في أول كل ملف قبل التشغيل. `train.py` و`build_crops.py` محتاجين داتاسيت Angelina مفكوك محليًا.
