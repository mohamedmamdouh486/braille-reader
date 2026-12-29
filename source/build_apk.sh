#!/bin/bash
# بناء APK قارئ برايل بدون Gradle (aapt2 + javac + d8 + apksigner)
#
# محتاج متغيرات البيئة دي:
#   JDK             مجلد JDK 17
#   BT              مجلد Android build-tools (فيه aapt2, d8, zipalign, apksigner)
#   PLATFORM_JAR    android.jar بتاع platform 33
#   ORT_CLASSES_JAR classes.jar من onnxruntime-android AAR
#   ORT_JNI_DIR     مجلد jni من نفس الـAAR
set -e
APP="$(cd "$(dirname "$0")" && pwd)"
OUT=$APP/build

: "${JDK:?set JDK}"
: "${BT:?set BT}"
: "${PLATFORM_JAR:?set PLATFORM_JAR}"
: "${ORT_CLASSES_JAR:?set ORT_CLASSES_JAR}"
: "${ORT_JNI_DIR:?set ORT_JNI_DIR}"

if [ ! -f "$APP/src/main/assets/braille_det.onnx" ]; then
  echo "مفيش src/main/assets/braille_det.onnx — شغّل tools/get_model.sh الأول"
  exit 1
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/res"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir "$APP/src/main/res" -o "$OUT/res"

echo "== aapt2 link =="
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLATFORM_JAR" \
  --manifest "$APP/src/main/AndroidManifest.xml" \
  --min-sdk-version 21 --target-sdk-version 34 \
  --java "$OUT/gen" \
  "$OUT"/res/*.flat

echo "== javac =="
"$JDK/bin/javac" -encoding UTF-8 -source 8 -target 8 \
  -bootclasspath "$PLATFORM_JAR" -classpath "$ORT_CLASSES_JAR" \
  -d "$OUT/classes" $(find "$APP/src/main/java" "$OUT/gen" -name '*.java')

echo "== d8 =="
"$BT/d8" --min-api 21 --lib "$PLATFORM_JAR" --output "$OUT/dex" \
  "$ORT_CLASSES_JAR" $(find "$OUT/classes" -name '*.class')

echo "== package =="
cp "$OUT/base.apk" "$OUT/app.apk"
cd "$OUT"
mkdir -p lib/arm64-v8a assets
cp "$ORT_JNI_DIR"/arm64-v8a/*.so lib/arm64-v8a/
cp "$APP/src/main/assets/"*.onnx assets/
zip -q -j app.apk dex/classes.dex
zip -q -r app.apk lib
zip -q -0 -r app.apk assets

echo "== zipalign =="
"$BT/zipalign" -f 4 app.apk app-aligned.apk

echo "== sign =="
KS=$APP/keystore.jks
PASSFILE=$APP/keystore.pass
if [ ! -f "$KS" ]; then
  # مفتاح جديد بكلمة سر عشوائية (محفوظة في keystore.pass خارج المستودع)
  if [ -f "$PASSFILE" ]; then PASS=$(cat "$PASSFILE"); else
    PASS=$(head -c 18 /dev/urandom | base64 | tr -d '/+=' | head -c 20)
    echo "$PASS" > "$PASSFILE"
  fi
  "$JDK/bin/keytool" -genkeypair -keystore "$KS" -alias braille -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=Braille Reader, O=Braille Reader, C=EG"
fi
PASS=$(cat "$PASSFILE")
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT/braille-reader.apk" app-aligned.apk

echo "== verify =="
"$BT/apksigner" verify --print-certs "$OUT/braille-reader.apk" | head -3
ls -l "$OUT/braille-reader.apk"
