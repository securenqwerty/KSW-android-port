"""Capture original KDE desktop GL frames, using its own developer renderer."""
import os,sys,types,json,signal,traceback
from pathlib import Path
import numpy as np
from PIL import Image
base=Path(os.environ["KDE_SRC"])
sys.path.insert(0,str(base/"scripts/dev"))
import render_shader as kde
ui=base/"package/contents/ui"
out=Path(os.environ['RESULTS'])
names=json.loads((Path(os.environ["RESULTS"])/"paths.json").read_text())
assert len(set(names))==280
# Inject a single known window matching the virtual Android one.
kde.windows_at=lambda t,w,h,mode:[((wx-.18)*w,(wy-.09)*h,.36*w,.18*h)]
audio=kde.SyntheticAudio.texture
def capture_audio(self,t):
    b=np.rint(audio(self,t)*255).astype(np.uint8)
    (out/f'{tag}.audio').write_bytes(b[:,:,0].tobytes())
    return b.astype(np.float32)/255
kde.SyntheticAudio.texture=capture_audio
def run(idx,w,h,scale,configure=None):
    global tag,wx,wy
    path=ui/names[idx]
    key=f'{idx:03}-{w}-{h}-{scale}'
    if (out/(key+'.done')).exists(): return
    print('start',key,path.stem,flush=True)
    signal.alarm(180)
    args=types.SimpleNamespace(width=w,height=h,gles=False,scale=scale/100,channels=None,sim_max_height=0,
        audio='test',audio_silence=0,tex0=None,tex1=None,tex2=None,tex3=None,default_wallpaper=None,hdr=False,half_float=False,
        fps=30,speed=1,mouse='still',windows='test',no_dither=True)
    package=kde.discover_package(path)
    if configure: package=configure(idx,args,*package)
    renderer=kde.Renderer(args,*package)
    count=12 if renderer.passes or renderer.audio else 3
    if configure: count=3  # replay the original single-pass schedule
    extended=(w,h)==(192,108)
    if extended: count=96 if renderer.passes else 3
    dt=1/30
    schedule=[]
    for i in range(count):
        t=[.125,3.25,11.5][i] if count==3 else 3.25+i*dt
        x,y=(.5,.5) if i==0 else ((.625,.375) if i<=count//2 else (.375,.625))
        if extended and idx==22: t+=i*70
        wx,wy=(x,y)
        if extended:
            wx,wy=(.25+.5*min(1,max(0,(i-55)/20)),.75)
            x,y=(.625,.375) if i<52 else (.25,.375)
        kde.MOUSE_POS[:]=[x,y]
        args.mouse='hold' if i==count//2 else 'still'
        if extended: args.mouse='hold' if 39<=i<49 else 'still'
        renderer.time=t-dt
        tag=f'{key}-{i}'
        renderer.step(dt)
        if renderer.gl_error_reported: raise RuntimeError('GL error')
        save=i in (0,count//2,count-1)
        schedule.append([t,x,y,int(args.mouse=='hold'),int(save),wx,wy])
        if save:
            im,_=renderer.snapshot(False)
            im.save(out/f'{tag}.png')
    (out/(key+'.done')).write_text(json.dumps(schedule))
    print('ok',key,flush=True)
    signal.alarm(0)
if __name__=='__main__':
    print(kde.Context(False).renderer,flush=True)
    for idx in map(int,sys.argv[1:]):
        for size in os.getenv("CASES","160x90x100,90x160x100").split(","):
            w,h,s=map(int,size.split("x"))
            try: run(idx,w,h,s)
            except (Exception,SystemExit): traceback.print_exc()
