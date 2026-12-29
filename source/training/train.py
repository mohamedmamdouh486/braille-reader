import os, sys, time, json, glob
import numpy as np, torch, torch.nn as nn, torch.nn.functional as F
torch.manual_seed(0); np.random.seed(0)
CKPT="/workspace/eval/cls.pt"
def load(tag):
    Xs=[];Ys=[]
    for f in sorted(glob.glob(f"/workspace/eval/crops/{tag}_*.npz")):
        d=np.load(f); Xs.append(d["X"]); Ys.append(d["Y"])
    return np.concatenate(Xs), np.concatenate(Ys)
class Net(nn.Module):
    def __init__(s):
        super().__init__()
        s.f=nn.Sequential(
            nn.Conv2d(1,16,3,padding=1), nn.BatchNorm2d(16), nn.ReLU(), nn.MaxPool2d(2),
            nn.Conv2d(16,32,3,padding=1), nn.BatchNorm2d(32), nn.ReLU(), nn.MaxPool2d(2),
            nn.Conv2d(32,64,3,padding=1), nn.BatchNorm2d(64), nn.ReLU(), nn.MaxPool2d(2),
            nn.Conv2d(64,96,3,padding=1), nn.BatchNorm2d(96), nn.ReLU())
        s.head=nn.Sequential(nn.Flatten(), nn.Linear(96*4*6,256), nn.ReLU(), nn.Dropout(0.2), nn.Linear(256,6))
    def forward(s,x): return s.head(s.f(x))
def prep(X):
    x=torch.from_numpy(X).float().unsqueeze(1)/255.0
    return (x-0.5)/0.5
def main():
    epochs=int(sys.argv[1]); budget=float(sys.argv[2]); bs=256
    X,Y=load("tr"); Xv,Yv=load("va")
    Xv=Xv[::2]; Yv=Yv[::2]     # clean crops only for val
    print("train",X.shape,"val",Xv.shape, flush=True)
    net=Net(); opt=torch.optim.Adam(net.parameters(),lr=1e-3)
    start_ep=0
    if os.path.exists(CKPT):
        ck=torch.load(CKPT, weights_only=False); net.load_state_dict(ck["m"]); opt.load_state_dict(ck["o"]); start_ep=ck["ep"]
        print("resumed at epoch",start_ep, flush=True)
    n=len(X); idx=np.arange(n)
    t0=time.time()
    for ep in range(start_ep, start_ep+epochs):
        net.train(); np.random.shuffle(idx); tot=0; nb=0
        for i in range(0,n,bs):
            b=idx[i:i+bs]
            xb=prep(X[b]); yb=torch.from_numpy(Y[b]).float()
            loss=F.binary_cross_entropy_with_logits(net(xb), yb)
            opt.zero_grad(); loss.backward(); opt.step()
            tot+=loss.item(); nb+=1
            if time.time()-t0>budget:
                torch.save({"m":net.state_dict(),"o":opt.state_dict(),"ep":ep},CKPT)
                print(json.dumps(dict(status="budget",epoch=ep,loss=round(tot/max(1,nb),4))), flush=True); return
        # eval
        net.eval(); correct=0; dotc=0; dotn=0
        with torch.no_grad():
            for i in range(0,len(Xv),512):
                xb=prep(Xv[i:i+512]); yb=Yv[i:i+512]
                p=(torch.sigmoid(net(xb))>0.5).numpy().astype(np.uint8)
                correct+=int(((p==yb).all(1)).sum()); dotc+=int((p==yb).sum()); dotn+=yb.size
        print(json.dumps(dict(epoch=ep,train_loss=round(tot/max(1,nb),4),val_cell_acc=round(100*correct/len(Xv),2),val_dot_acc=round(100*dotc/dotn,2),secs=int(time.time()-t0))), flush=True)
        torch.save({"m":net.state_dict(),"o":opt.state_dict(),"ep":ep+1},CKPT)
if __name__ == '__main__':
    main()
