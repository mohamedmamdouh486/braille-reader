#!/bin/bash
# يشغّل قياس الدقة على قايمة صور (كل صورة لازم يكون جنبها ملف .csv بنفس الاسم)
#   bash tests/run_accuracy.sh list.txt
set -e
HERE="$(cd "$(dirname "$0")/.." && pwd)"
: "${JDK:?set JDK}"
: "${ORT_JAR:?set ORT_JAR}"
LIST=${1:?usage: run_accuracy.sh list.txt}
CP=$HERE/build_test/classes:$ORT_JAR
"$JDK/bin/java" -Xmx900m -cp "$CP" PipelineTest "$LIST" \
  "$HERE/src/main/assets/braille_det.onnx" \
  "$HERE/src/main/assets/cell_cls_int8.onnx"
