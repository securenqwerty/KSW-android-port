import json,sys,os
from pathlib import Path
import numpy as np
from PIL import Image
def pairs(folder,ref):
    paths=json.loads((ref/'paths.json').read_text())
    for path in sorted(folder.glob('*.raw')):
        key=path.stem
        index,w,h,scale=map(int,key.split('-'))
        if os.environ.get("SMALL") and (w,h) not in [(160,90),(90,160)]: continue
        manifest=ref/f'{key}.done'
        if not manifest.exists(): continue
        frames=json.loads(manifest.read_text())
        files=[ref/f'{key}-{i}.png' for i,r in enumerate(frames) if r[4]]
        a=np.fromfile(path,'B').reshape(len(files),h,w,4)[:,::-1,:,:3].copy()
        b=np.stack([np.asarray(Image.open(f)) for f in files])
        yield key,paths[index],a,b
def stats(a,b):
    a,b=a.astype('f'),b.astype('f')
    diff=abs(a-b)
    frame=lambda x: x.mean(axis=(1,2,3))
    contrast=lambda x: x.std(axis=(1,2)).mean(axis=1)
    motion=lambda x: abs(np.diff(x,axis=0)).mean()
    return [float(v) for v in (diff.mean(),frame(diff).max(),contrast(a).mean(),contrast(b).mean(),motion(a),motion(b),contrast(a).min(),contrast(b).min())]
if __name__=='__main__':
    rows=[]
    for key,name,a,b in pairs(Path(sys.argv[1]),Path(sys.argv[2])):
        rows.append((key,Path(name).stem,stats(a,b)))
    print('tests',len(rows),'exact',sum(r[2][0]==0 for r in rows),'MAE<1',sum(r[2][0]<1 for r in rows))
    for key,name,(err,worst,ca,cb,ma,mb,lo,lb) in sorted(rows,key=lambda r:-r[2][0]):
        if err>1 or min(ca,cb)<4 or min(ma,mb)<.15 or min(lo,lb)<.1:
            print('%-14s %-26s %6.2f %6.2f   sd %5.1f %5.1f   motion %5.1f %5.1f  min %5.1f %5.1f'%(key,name,err,worst,ca,cb,ma,mb,lo,lb))
