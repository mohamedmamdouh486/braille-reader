import os, glob
import numpy as np, torch, torch.onnx
from onnxruntime.quantization import quantize_dynamic, QuantType
import sys
sys.path.insert(0, '/workspace/eval')
from train import Net

net = Net()
ck = torch.load('/workspace/eval/cls.pt', weights_only=False)
net.load_state_dict(ck['m'])
net.eval()
dummy = torch.randn(1, 1, 48, 32)
fp32 = '/workspace/eval/cell_cls_fp32.onnx'
torch.onnx.export(net, dummy, fp32, input_names=['input'], output_names=['logits'],
                  opset_version=12, do_constant_folding=True,
                  dynamic_axes={'input': {0: 'batch'}, 'logits': {0: 'batch'}})
print('fp32 MB', round(os.path.getsize(fp32)/1e6, 2))
q = '/workspace/eval/cell_cls_int8.onnx'
pass

import onnxruntime as ort
s = ort.InferenceSession(q)
print('in', s.get_inputs()[0].name, s.get_inputs()[0].shape, 'out', s.get_outputs()[0].name, s.get_outputs()[0].shape)
