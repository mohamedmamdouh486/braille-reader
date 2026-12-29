#!/bin/bash
# يطبع النص العربي اللي التطبيق بيقراه من صورة واحدة
#   bash tests/read_image.sh image.jpg
set -e
HERE="$(cd "$(dirname "$0")/.." && pwd)"
: "${JDK:?set JDK}"
: "${ORT_JAR:?set ORT_JAR}"
IMG=${1:?usage: read_image.sh image.jpg}
CP=$HERE/build_test/classes:$ORT_JAR
"$JDK/bin/java" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 \
  -Xmx900m -cp "$CP" OcrText "$IMG" \
  "$HERE/src/main/assets/braille_det.onnx" \
  "$HERE/src/main/assets/cell_cls_int8.onnx"
