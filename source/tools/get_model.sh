#!/bin/bash
# ينزّل نموذج كشف الخلايا (DotNeuralNet YOLOv8-m، MIT) ويحوّله ONNX ويعمل تكميم int8 للأوزان.
# الناتج: app/src/main/assets/braille_det.onnx (٢٦٬١٣٧٬٠٨٦ بايت)
set -e
HERE="$(cd "$(dirname "$0")/.." && pwd)"
WORK=${WORK:-/tmp/braille_model}
mkdir -p "$WORK"

echo "== تنزيل yolov8_braille.pt =="
curl -L -o "$WORK/yolov8_braille.pt" \
  https://github.com/snoop2head/DotNeuralNet/raw/main/weights/yolov8_braille.pt

echo "== تصدير ONNX =="
python3 - "$WORK" <<'PY'
import sys
from ultralytics import YOLO
w = sys.argv[1]
m = YOLO(w + "/yolov8_braille.pt")
p = m.export(format="onnx", imgsz=640, opset=12, simplify=True)
print("exported", p)
PY

echo "== تكميم int8 للأوزان (W8A32) =="
python3 "$HERE/training/quant_w8a32.py" "$WORK/yolov8_braille.onnx" "$HERE/src/main/assets/braille_det.onnx"

echo "== تحقق =="
ls -l "$HERE/src/main/assets/braille_det.onnx"
sha256sum "$HERE/src/main/assets/braille_det.onnx"
echo "المتوقع: 54277733f5b7f057482d7c8c076fe1c4c8c0ad9396df14ed8d325e8468d063ca"
