"""تكميم int8 للأوزان فقط (W8A32) لنموذج ONNX.

كل أوزان Conv/MatMul/Gemm بتتحول int8 بمقياس واحد لكل تينسور، وبيتضاف عقدة
DequantizeLinear قبلها. النشاطات تفضل float، فالدقة بتفضل زي ما هي تقريبًا
والحجم بينزل لحوالي الربع.

    python3 quant_w8a32.py in.onnx out.onnx
"""
import os
import sys

import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper

SRC = sys.argv[1]
DST = sys.argv[2]

m = onnx.load(SRC)
g = m.graph
inits = {i.name: i for i in g.initializer}
print("initializers", len(g.initializer), flush=True)

new_inits = []
new_nodes = []
quantized = set()
CONV_TYPES = {"Conv", "MatMul", "Gemm"}

for node in list(g.node):
    if node.op_type not in CONV_TYPES or len(node.input) < 2:
        continue
    wn = node.input[1]
    init = inits.get(wn)
    if init is None or init.name in quantized:
        continue
    if init.data_type != TensorProto.FLOAT or len(init.dims) == 0:
        continue
    W = numpy_helper.to_array(init).astype(np.float32)
    if W.ndim < 2:
        continue
    amax = float(np.abs(W).max())
    scale = np.array(amax / 127.0 if amax > 0 else 1.0, dtype=np.float32)
    q = np.round(W / scale).clip(-127, 127).astype(np.int8)
    qname, sname, dqname = wn + "_q", wn + "_scale", wn + "_dq"
    new_inits.append(numpy_helper.from_array(q, qname))
    new_inits.append(numpy_helper.from_array(scale, sname))
    new_nodes.append(helper.make_node("DequantizeLinear", [qname, sname], [dqname], name=wn + "_deq"))
    node.input[1] = dqname
    quantized.add(init.name)
    del W, q

print("quantized weights", len(quantized), flush=True)
keep = [i for i in g.initializer if i.name not in quantized]
del g.initializer[:]
g.initializer.extend(keep)
g.initializer.extend(new_inits)
orig = list(g.node)
del g.node[:]
g.node.extend(new_nodes + orig)  # عقد فك التكميم لازم تيجي الأول (ترتيب طوبولوجي)
onnx.checker.check_model(m, full_check=False)
onnx.save(m, DST)
print("SIZE_MB", round(os.path.getsize(DST) / 1e6, 1))
