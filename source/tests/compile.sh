#!/bin/bash
# يبني منطق القراءة + أدوات الاختبار على JVM (بدون أندرويد)
set -e
HERE="$(cd "$(dirname "$0")/.." && pwd)"
: "${JDK:?set JDK}"
: "${ORT_JAR:?set ORT_JAR (onnxruntime-<ver>.jar من Maven Central)}"
OUT=$HERE/build_test
rm -rf "$OUT"; mkdir -p "$OUT/classes"
"$JDK/bin/javac" -encoding UTF-8 -d "$OUT/classes" -cp "$ORT_JAR" \
  "$HERE/src/main/java/com/mohamed/braille/BrailleOcr.java" \
  "$HERE/src/main/java/com/mohamed/braille/ArabicBraille.java" \
  "$HERE/tests/PipelineTest.java" \
  "$HERE/tests/OcrText.java"
echo COMPILED
