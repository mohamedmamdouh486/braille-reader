import sys, glob
import numpy as np, torch, onnxruntime as ort
sys.path.insert(0, '/workspace/eval')
from train import Net, prep

net = Net()
net.load_state_dict(torch.load('/workspace/eval/cls.pt', weights_only=False)['m'])
net.eval()

d = np.load('/workspace/eval/crops/va_000.npz')
X, Y = d['X'][::2], d['Y'][::2]
X, Y = X[:4000], Y[:4000]

s = ort.InferenceSession('/workspace/eval/cell_cls_fp32.onnx')
iname = s.get_inputs()[0].name
x = X.astype(np.float32) / 255.0
x = (x - 0.5) / 0.5
x = x[:, None, :, :]
onnx_pred = []
for i in range(0, len(x), 512):
    out = s.run(None, {iname: x[i:i + 512]})[0]
    onnx_pred.append((out > 0).astype(np.uint8))
onnx_pred = np.concatenate(onnx_pred)

with torch.no_grad():
    torch_pred = (torch.sigmoid(net(prep(X))) > 0.5).numpy().astype(np.uint8)

print('onnx cell acc  %.2f%%' % (100 * (onnx_pred == Y).all(1).mean()))
print('torch cell acc %.2f%%' % (100 * (torch_pred == Y).all(1).mean()))
print('agreement %.2f%%' % (100 * (onnx_pred == torch_pred).all(1).mean()))
