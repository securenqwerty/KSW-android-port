"""Generate an original front-view cutaway and a self-contained KSW preset."""
import base64, json, math, subprocess
from pathlib import Path
root = Path(__file__).resolve().parent
svg = ['<svg xmlns="http://www.w3.org/2000/svg" width="1080" height="2400"><rect width="1080" height="2400" fill="black"/>',
       '<g transform="translate(1080 0) scale(-1 1)" stroke-linejoin="round" stroke-linecap="round">']
def tone(t):
    return f'rgb({t},{t},{t})'
def shape(tag, attrs, t, w, fill):
    svg.append(f'<{tag} {attrs} stroke="{tone(t)}" stroke-width="{w}" fill="{fill}"/>')
def box(x,y,a,b,r=5,t=180,w=3,fill='black'):
    shape('rect',f'x="{x}" y="{y}" width="{a}" height="{b}" rx="{r}"',t,w,fill)
def ring(x,y,r,t=200,w=3,fill='none'):
    shape('circle',f'cx="{x}" cy="{y}" r="{r}"',t,w,fill)
def path(d,t=160,w=3,fill='none'):
    shape('path',f'd="{d}"',t,w,fill)
def label(x,y,s,size=24,t=210):
    svg.append(f'<text font-family="monospace" font-size="{size}" fill="{tone(t)}" text-anchor="middle" transform="translate({x} {y}) scale(-1 1)">{s}</text>')
def bolt(x,y):
    ring(x,y,20,145,3,'black')
    ring(x,y,14,90,2)
    path(f'M{x-6} {y-6}l12 12m0 -12l-12 12',220,4)
def ic(x,y,a,b,name=''):
    for u in range(12,a-5,10):
        path(f'M{x+u} {y-6}v{b+12}',145,4)
    for u in range(12,b-5,10):
        path(f'M{x-6} {y+u}h{a+12}',145,4)
    box(x,y,a,b,7,225,4)
    box(x+9,y+9,a-18,b-18,4,85,2)
    ring(x+18,y+18,3,190)
    if name: label(x+a/2,y+b/2+8,name,21)
def lens(x,y,r):
    box(x-r,y-r,2*r,2*r,r*.23,235,5)
    for f,t,w in [(0.92,91,3),(.82,232,6),(.73,145,3),(.67,59,5),(.5,197,3),(.32,90,3),(.21,220,4)]:
        ring(x,y,r*f,t,w)
    for i in range(32):
        a=i*math.pi/16
        path(f'M{x+math.cos(a)*r*.73} {y+math.sin(a)*r*.73}l{math.cos(a)*r*.08} {math.sin(a)*r*.08}',123,2)
    ring(x-r*.15,y-r*.19,r*.07,255,1,'white')
    for dx in [-1,1]:
        for dy in [-1,1]:
            ring(x+dx*r*.8,y+dy*r*.8,4,130,3)
def pads(x,y,n,m):
    for i in range(n):
        for j in range(m):
            box(x+21*i,y+j*30,11,20,2,125,2,tone(36))
            path(f'M{x+21*i} {y+j*30+4}h10',185,4)
# midframe, battery stack and taped edges
box(24,28,1032,2344,118,90,4)
box(41,45,998,2310,106,62,3)
box(76,734,927,1278,34,210,5)
box(96,765,886,1222,24,83,3)
for i in range(15):
    path(f'M128 {830+i*78}h820',33,2)
for x in [62,1017]:
    for j in range(9):
        box(x,810+j*128,5,88,2,135,2)
for i in range(4):
    path(f'M{948+i*10} 695v268l-27 27v715l27 27v353',112,3)
# board shields, contacts, signal traces
# 3520L3SM0A: display-side outline, U3100 and neighbouring package.
path('M50 706V164Q50 62 149 62H504V178Q504 202 530 202H666Q688 202 688 176V66H725V331H893V64H957Q1042 64 1042 166V697L1003 734H566Q533 674 491 734H271V509Q271 464 239 464H111V706Z',212,4)
path('M109 149Q109 115 146 115H408Q443 115 443 151V390L410 429H111Z',121,3)
path('M266 447H429L455 410H580L635 360H941Q973 360 973 394V658L934 699H301V517H416V463H266',145,3)
box(691,76,200,64,17,150)
for i in range(12): box(708+i*14,92,5,28,2,120,2)
for j in range(5):
    path(f'M{725+j*10} 164v{122-j*9}l36 36h73l48 -48',112,3)
for j in range(4):
    path(f'M{681+j*10} 227v{91-j*8}l-47 47h-74l-33 33',129,3)
for j in range(4):
    path(f'M{365+j*10} 502v11l-43 43v86l46 46h96',102,3)
lens(267,270,136)
lens(191,534,64)
lens(191,673,57)
ring(540,122,45,208,4,'black')
ring(540,122,29,101)
ring(540,122,13,173)
ic(524,422,217,216,'SM8475')
label(632,583,'U3100',17,143)
ic(775,376,167,189,'UFS')
ic(437,543,64,74)
ic(847,593,66,62)
ic(481,248,123,90,'RF')
ic(911,169,67,92)
pads(614,243,3,3)
pads(464,373,2,5)
pads(415,238,2,5)
pads(927,284,4,2)
pads(796,600,2,3)
pads(421,641,4,2)
pads(548,660,10,2)
pads(974,420,2,7)
pads(79,198,1,6)
pads(369,548,2,3)
pads(306,456,5,1)
pads(938,601,1,3)
for x,y in [(125,99),(451,182),(667,208),(964,114),(1005,364),(993,686),(446,414),(317,675)]:
    bolt(x,y)
# board interconnect
def ribbon(d):
    for w,t in [(143,186),(135,9),(112,85),(105,8),(87,55),(79,8),(53,45),(47,8)]:
        path(d,t,w)
ribbon('M532 738H588Q660 738 660 800V927L196 1796V2070')
box(434,704,149,80,10,197)
pads(452,718,6,2)
label(659,860,'MAIN',22)
label(196,1938,'SUB',22)
# wireless coil, ferrite edge and alignment marks
ring(540,1334,388,80,3)
ring(540,1334,364,165,4,tone(7))
for i in range(13):
    ring(540,1334,351-i*11,225-i*7,5)
ring(540,1334,196,95,3)
for j in range(60):
    a=j*math.pi/30
    s=18 if j%5==0 else 7
    path(f'M{540+370*math.cos(a)} {1334+370*math.sin(a)}l{s*math.cos(a)} {s*math.sin(a)}',172,3)
path('M515 1240L604 1344H551L569 1428L476 1324H531Z',248,7)
label(562,1857,'4 5 0 0   m A h',31)
label(562,1904,'LI-ION   /   12S',23,130)
for i in range(19):
    path(f'M{310+i*12} 798v24',164,4)
# lower daughterboard, speaker, port, motor
box(69,2029,945,293,57,187,4)
# SIM shield and contacts under the lower board
box(743,2073,237,229,19,199,4)
path('M762 2093H918L961 2136V2278H762Z',160,3)
for x in (782,843,904):
    for y in (2141,2200):
        box(x,y,35,39,7,154,3)
label(861,2270,'SIM',18)
box(254,2038,166,75,15,165,3)
for x in (277,300,323,346,369,392):
    path(f'M{x} 2052v43',143,4)
box(107,2114,250,146,22,201,4)
for i in range(13):box(130+i*16,2134,7,107,3,128,2)
box(430,2165,220,167,15,215,5)
box(445,2283,190,40,18,220,4)
path('M477 2303h126',183,6)
pads(464,2187,8,2)
ic(449,2053,129,78,'USB')
pads(602,2052,3,3)
box(666,2052,55,138,11,155)
path('M694 2072v99m-12 -86l12 -14 12 14m0 71l-12 14 -12 -14',204,4)
for x,y in [(110,2077),(393,2154),(702,2254),(970,2066),(147,2290),(944,2290)]:
    bolt(x,y)
svg.append('</g></svg>')
png = subprocess.check_output(['rsvg-convert'],input=''.join(svg).encode())
shader = {'ksw':1,'version':2,'name':'Xiaomi 12S · Thermal Outline',
          'code':[(root/'heat.frag').read_text(),'','','',(root/'outline.frag').read_text(),''],
          'settings':{':r0':10,':r16':10,':r17':1,':t1':'data:'+base64.b64encode(png).decode()}}
(root.parents[1]/'dist'/'Xiaomi-12S-Outline.json').write_text(json.dumps(shader,ensure_ascii=False,indent=2))
