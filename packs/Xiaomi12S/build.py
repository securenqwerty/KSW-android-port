"""Procedural attenuation mask for the Xiaomi 12S. No photo assets required."""
import base64, io, json, math, random
from pathlib import Path
import cairo as cr
import numpy as np
from PIL import Image, ImageFilter

root = Path(__file__).resolve().parent
W, H = 1080, 2400
surf = cr.ImageSurface(cr.FORMAT_ARGB32, W, H)
ctx = cr.Context(surf)
# Draw from the rear. Transmission is seen from the front.
ctx.translate(W, 0)
ctx.scale(-1, 1)
rng = random.Random(3520)
rand = rng.randint

def paint(v, a=1, stroke=0):
    ctx.set_source_rgba(v/255, v/255, v/255, a)
    if stroke:
        ctx.set_line_width(stroke)
        ctx.stroke()
    else:
        ctx.fill()

def box(x,y,w,h,r,v,a=1,stroke=0):
    r=min(r,w/2,h/2)
    ctx.new_path()
    for k,(dx,dy) in enumerate([(w-r,h-r),(r,h-r),(r,r),(w-r,r)]):
        ctx.arc(x+dx,y+dy,r,k*math.pi/2,(k+1)*math.pi/2)
    ctx.close_path()
    paint(v,a,stroke)

def dot(x,y,r,v,a=1,stroke=0):
    ctx.new_path()
    ctx.arc(x,y,r,0,math.tau)
    paint(v,a,stroke)

def grid(x,y,w,h,step,v=0,a=.55):
    for i in range(x,x+w,step):
        for j in range(y,y+h,step):
            if rand(0,10): dot(i,j,step*.29,v,a)

def bolt(x,y,r=19):
    for f,v in [(1.35,80),(1,24),(.76,54),(.59,4),(.29,17)]:
        dot(x,y,r*f,v,.88)
    dot(x,y,r*.9,104,.32,2)

def parts(x,y,w,h,d=12):
    # Banks of SMD packages, solder pads and vias.
    for i in range(x,x+w-d,d):
        for j in range(y,y+h-d,d):
            if rand(0,6)==0: continue
            u=rand(1,5)
            if u==1:
                grid(i,j,d,d,max(3,d//4),2,.65)
            else:
                for n in range(2 if u==2 else 1):
                    a=i+1+n*d//2
                    b=d//2-2 if u==2 else d-2
                    box(a,j+1,b,d-2,1,rand(0,15),rng.uniform(.43,.95))
                    if u>=3:
                        box(a,j+3,b,d-6,1,rand(9,55),.6)

def package(x,y,w,h):
    box(x-5,y-5,w+10,h+10,9,6,.87)
    box(x,y,w,h,6,25,.8)
    grid(x+4,y+4,w-7,h-7,5,0,.9)
    for i in range(38):
        box(x+rand(2,w-32),y+rand(2,h-23),rand(8,30),rand(5,21),1,0,.52)
    box(x+w*.22,y+h*.19,w*.56,h*.62,3,0,.52)
    box(x+5,y+5,w-10,h-10,3,58,.4,2)

def lens(x,y,r):
    for f,v in [(1.15,6),(1.03,38),(.99,5),(.94,70),(.89,47)]:
        box(x-r*f,y-r*f,2*r*f,2*r*f,r*.12,v)
    for u in [-1,1]:
        for z in [-1,1]:
            dot(x+u*r*.79,y+z*r*.79,r*.047,8)
        for i in range(4):
            ctx.save()
            ctx.translate(x,y)
            ctx.rotate(math.pi*.5*i)
            box(-r*.44,-r*.95,r*.88,r*.115,4,4)
            box(-r*.66,-r*.88,r*.16,r*.055,2,11)
            ctx.restore()
    for f,v in [(.83,71),(.74,64),(.6,31),(.51,43),(.4,60),(.33,52),(.24,75)]:
        dot(x,y,r*f,v,.91)
    dot(x,y,.79*r,97,.3,4)
    dot(x,y,.42*r,23,.4,3)

# Aluminium midframe. Multiple overlapping bevels represent casting thickness.
box(0,0,W,H,0,67)
for inset,v in [(8,82),(17,105),(29,87),(47,116),(76,98),(90,121)]:
    box(inset,inset,W-inset*2,H-inset*2,64,v)
for x in [24,1006]:
    for y,h in [(44,101),(164,258),(456,212),(720,184),(1050,196),(1300,392),(1755,245),(2091,300)]:
        box(x,y,50,h,12,rand(46,132),.76)
        box(x+7,y+5,34,h-10,9,rand(74,120),.82)
        if h>200: parts(x+9,y+20,34,h-42,10)
    for y in [192,682,1028,1709,2040,2286]:bolt(x+20,y,13)
for y,h in [(480,261),(811,165)]:
    box(9,y,27,h,11,120)
    box(15,y+6,14,h-12,7,16)
    box(23,y+18,4,h-36,1,105)
box(998,804,34,201,9,34)
box(1007,815,16,177,3,11)
# Side antennas and dual flex assembly behind the cell.
for i in range(10):
    box(106+i*3,704,3,1318,1,46,.36)
    box(942+i*3,668,3,1360,1,45,.46)
box(74,730,932,1286,34,74)
box(90,748,900,1251,29,116)
for i in range(8):
    box(114+i,763+i,852-2*i,1218-2*i,12,80-i*6,.55)
box(124,774,832,1199,9,31)
for w,v in [(132,6),(115,66),(101,12)]:
    ctx.new_path()
    ctx.move_to(496,701)
    ctx.line_to(599,701)
    ctx.curve_to(660,701,660,777,660,923)
    ctx.line_to(197,1770)
    ctx.line_to(197,2046)
    paint(v,.12,w)
for r in range(218,365,10):dot(540,1342,r,0,.11,6)
dot(540,1342,385,0,.09)
box(130,778,820,1188,6,35,.68)
for y in (1550,1761):
    grid(381,y,308,17,7,0,.4)
grid(143,1863,148,91,6,0,.26)
for y in [742,1992]:
    box(146,y,782,13,5,135,.67)
# Camera apertures, upper transducer and the two stacked PCBs.
box(61,-20,967,757,47,62)
box(64,26,424,654,34,10)
box(79,45,352,403,16,52)
box(339,1,365,100,16,37)
box(372,10,297,57,11,2)
box(410,26,216,19,6,24)
parts(395,74,246,34,9)
box(452,93,165,132,12,30)
dot(540,146,49,6)
dot(540,146,35,50)
dot(540,146,23,20)
dot(540,146,15,66)
box(690,24,283,116,14,18)
box(708,33,243,89,16,0)
box(718,41,223,73,14,16)
box(721,46,217,65,12,4)
for x,y,w,h in [(436,228,577,475),(275,446,218,244),(694,149,320,249),(877,43,129,182)]:
    box(x,y,w,h,18,22,.95)
    grid(x+5,y+6,w-10,h-10,6,3,.9)
    parts(x+12,y+11,w-23,h-20)
    box(x+6,y+6,w-12,h-12,15,66,.48,3)
for i in range(21):
    box(305+i*5,458+i*3,635-i*6,220-i*4,22,69,.25,1.4)
package(524,422,217,216)
package(775,376,167,189)
package(481,248,123,90)
package(842,597,70,66)
package(436,545,66,73)
parts(749,163,211,128,16)
parts(619,250,115,103,9)
for x,y in [(455,310),(657,355),(980,158),(420,658),(975,681),(91,150),(93,688),(492,192)]:
    bolt(x,y)
lens(265,272,144)
lens(188,534,66)
lens(188,678,54)
box(273,455,154,199,9,4)
box(280,464,142,179,5,52)
box(291,490,123,134,4,28)
parts(301,474,111,18,8)
for y in [500,600]:box(294,y,118,17,3,6)
for i in range(3):
    box(99,698+i*17,825,12,4,17,.57)
for x,w in [(141,193),(443,128),(679,215)]:
    box(x,711,w,42,6,42)
    parts(x+9,717,w-19,30,9)
# Lower daughterboard, USB-C, SIM, haptic unit and speaker chamber.
box(65,2012,950,403,33,61)
box(86,2021,899,347,39,26)
parts(108,2034,845,299,13)
box(739,2048,224,301,28,59,.91)
box(748,2066,206,259,11,19,.83)
for j in range(3):
    for i in range(2):
        box(765+j*60,2102+i*84,38,67,10,5)
        box(769+j*60,2113+i*84,30,47,7,62)
box(738,2326,231,37,11,11)
box(396,2151,288,259,20,4)
box(417,2171,246,205,11,64)
box(433,2244,214,150,17,18)
box(452,2261,176,118,12,4)
for i in range(20):box(445+10*i,2181,5,48,2,6)
package(446,2046,128,81)
box(104,2045,299,110,26,3)
box(139,2065,222,66,12,13)
box(193,2081,111,32,6,0)
box(103,2164,276,209,49,8)
box(125,2179,232,179,41,51)
box(142,2193,198,148,33,0)
for x,y in [(109,2045),(386,2171),(699,2301),(971,2067),(121,2342),(967,2334)]:bolt(x,y)
# Detector scatter, edge falloff and slight fixed grain. Baked once, not per frame.
surf.flush()
raw=np.frombuffer(surf.get_data(),np.uint8).reshape(H,W,4)[:,:,0].copy()
im=Image.fromarray(raw)
arr=np.zeros((H,W),np.float32)
for radius,weight in [(0.55,.38),(1.7,.39),(4,.17),(12,.06)]:
    arr+=np.asarray(im.filter(ImageFilter.GaussianBlur(radius)))*weight
u=np.linspace(-1,1,W)
arr+=7*u**6
arr+=np.random.default_rng(12).normal(0,.67,arr.shape)
img=Image.fromarray(arr.clip(0,255).astype('uint8'))
data=io.BytesIO()
img.convert('RGB').save(data,'PNG')
shader={'ksw':1,'version':2,'name':'Xiaomi 12S · Thermal X-Ray',
        'code':[(root/'heat.frag').read_text(),'','','',(root/'image.frag').read_text(),''],
        'settings':{':r0':10,':r16':10,':r17':1,':t1':'data:'+base64.b64encode(data.getvalue()).decode()}}
(root.parents[1]/'dist'/'Xiaomi-12S-XRay.json').write_text(json.dumps(shader,ensure_ascii=False,indent=2))
