import sys, os, json, random
import numpy as np
from PIL import Image
sys.path.insert(0,'/workspace/eval')
from eval_dnn import load_gt
random.seed(0); np.random.seed(0)
CW, CH = 32, 48
def crop(im, box, jit):
    l,t,r,b = box[:4]
    w,h = r-l, b-t
    if jit:
        cx = (l+r)/2 + np.random.uniform(-0.08,0.08)*w
        cy = (t+b)/2 + np.random.uniform(-0.08,0.08)*h
        s = np.random.uniform(0.92,1.18)
        w2, h2 = w*s, h*s
        l, r = cx-w2/2, cx+w2/2
        t, b = cy-h2/2, cy+h2/2
    else:
        p = 0.10*w
        l, r, t, b = l-p, r+p, t-0.10*h, b+0.10*h
    return im.crop((int(l),int(t),int(r),int(b))).resize((CW,CH), Image.LANCZOS)
def main():
    lst = sys.argv[1]; tag = sys.argv[2]; budget=float(sys.argv[3]) if len(sys.argv)>3 else 90
    import time; t0=time.time()
    imgs=[l.strip() for l in open(lst) if l.strip()]
    idx = 0
    while os.path.exists(f"/workspace/eval/crops/{tag}_{idx:03d}.npz"): idx+=1
    X=[];Y=[];B=[]  # B = cell box for eval (only for non-jitter, but we store both)
    done=0
    for img in imgs:
        if time.time()-t0>budget: break
        try:
            im=Image.open(img).convert("L"); W,H=im.size
        except Exception: continue
        gt=load_gt(img[:-4]+".csv",W,H)
        if not gt: continue
        for g in gt:
            lab=g[4]
            if lab<=0: continue
            y=[(lab>>i)&1 for i in range(6)]
            for jit in (0,1):
                c=crop(im,g,jit)
                X.append(np.asarray(c,dtype=np.uint8)); Y.append(y)
        done+=1
    if X:
        np.savez_compressed(f"/workspace/eval/crops/{tag}_{idx:03d}.npz", X=np.stack(X), Y=np.array(Y,dtype=np.uint8))
    print(json.dumps(dict(tag=tag,chunk=idx,images=done,crops=len(X))))
main()
