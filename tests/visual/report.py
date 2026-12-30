"""Generate a self-contained comparison viewer and raw per-frame RGB measurements."""
import base64
import csv
import io
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

from metrics import pairs

ref = Path(sys.argv[1])
output = Path(sys.argv[2])
output.mkdir(exist_ok=True)
notes = {
    3: "Коэффициент шума передаётся напрямую из C++.",
    22: "Часы меняются раз в минуту. В длинной проверке меняется время суток.",
    33: "KDE на тестовом GPU показывал чёрный кадр. В Android сумма цветов инициализируется нулём.",
    56: "В Android явно инициализированы цвет и расстояние трассировки.",
    122: "Без текстур в KDE получается сплошной серый цвет. В Android для трёх каналов назначены изображения из комплекта KDE.",
    164: "В KDE без входного шума поверхность однотонная. В Android назначена текстура серого шума из комплекта KDE.",
    166: "В Android луч, не встретивший воду, имеет определённую конечную точку. В эталоне встречаются чёрные пятна на небе.",
    174: "Нет исходного SimpleBufferA. В KDE кадр чёрный. В Android включена альтернативная анимация «Рябь». Можно выбрать свою текстуру или добавить код Buffer A.",
    205: "При уменьшении атласа в оригинале исчезают буквы. В Android ниже 256 пикселей по высоте используется нулевой уровень детализации шрифта.",
    235: "В дополнительном сценарии указатель останавливается вне окна для открытия портала.",
    246: "Дополнительно проверено 96 последовательных кадров с движением окна и нажатием.",
    250: "Дополнительно проверено 96 последовательных кадров с движением окна и нажатием.",
}
catalog = json.loads((Path("app/src/main/assets/shader_index.json")).read_text())["shaders"]
items = [dict(name=item["name"], note=notes.get(i, ""), cases=[]) for i,item in enumerate(catalog+[dict(name="Nebula Fall")])]
pictures=[]
def picture(rgb):
    buffer=io.BytesIO()
    Image.fromarray(rgb).save(buffer,format="WEBP",lossless=True,method=1)
    pictures.append(base64.b64encode(buffer.getvalue()).decode())
    return len(pictures)-1

def index(key):
    return int(key.split("-")[0])

strict={}
for key, name, a,b in pairs(ref/'strict',ref):
    strict[key]=round(float(np.abs(a.astype("i2")-b).mean()),6)
runs=frames=0
with (output/"frames.csv").open("w",encoding="utf-8-sig",newline="") as report:
    writer=csv.writer(report)
    writer.writerow(["shader","width","height","scale_pct","frame","time_s","MAE_RGB","max_error","changed_pixels_pct","android_spatial_std","kde_spatial_std","android_motion_from_first","kde_motion_from_first","case_MAE_adapt_off"])
    for key,name,a,b in pairs(ref/'final',ref):
        i,w,h,s=map(int,key.split('-'))
        schedule=json.loads((ref/(key+'.done')).read_text())
        stamps=[(j,row[0]) for j,row in enumerate(schedule) if row[4]]
        assert len(a)==len(b)==len(stamps)==3
        case=dict(w=w,h=h,s=s,imgs=[],off=strict.get(key))
        delta=np.abs(a.astype('i2')-b)
        case['error']=round(float(delta.mean()),6)
        case['worst']=round(float(delta.mean(axis=(1,2,3)).max()),6)
        case['exact']=not delta.any()
        case['moves']=bool((a[1:]!=a[0]).any())
        case['detail']=bool((a!=a[:,:1,:1,:]).any())
        for j,(frame,t) in enumerate(stamps):
            writer.writerow([name,w,h,s,frame,round(t,5),round(float(delta[j].mean()),6),delta[j].max(),round(float(np.any(delta[j],axis=2).mean()*100),4),
                *[round(float(im[j].std(axis=(0,1)).mean()),6) for im in (a,b)],
                *[round(float(abs(im[j].astype('i2')-im[0]).mean()),6) for im in (a,b)],case['off']])
            if s==100 and w<=192:
                original=picture(b[j])
                android=picture(a[j]) if delta[j].any() else original
                case['imgs'].append([round(t,3),original,android])
        items[i]['cases'].append(case)
        items[i]['path']=name
        frames+=len(schedule)
        runs+=1
assert runs==1124 and len(strict)==32
for item in items:
    cases=item['cases']
    assert len(cases)>=4
    item['err']=max(c['error'] for c in cases)
    item['exact']=all(c['exact'] for c in cases if c['s']==100)
    item['still']=not any(c['moves'] for c in cases)
    item['flat']=not any(c['detail'] for c in cases)
    item['off']=any(c['off'] is not None for c in cases)
print('cases',runs,'rendered frames per side',frames,'exact native shaders',sum(r['exact'] for r in items))
for field in ['flat','still']:
    print(field,[r['name'] for r in items if r[field]])
print('max case mean below 1:',sum(r['err']<1 for r in items))
print('worst',[(r['name'],r['err']) for r in sorted(items,key=lambda r:-r['err'])[:12]])
print('native cases exact',sum(c['exact'] for r in items for c in r['cases'] if c['s']==100))
print('native cases',sum(c['s']==100 for r in items for c in r['cases']))
print('all frames per shader < 1', sum(max(c['worst'] for c in r['cases'])<1 for r in items))
(output/'results.json').write_text(json.dumps(items,ensure_ascii=False))
html=Path(__file__).with_name("viewer.html").read_text()
(output/'comparison.html').write_text(html.replace('/*ITEMS*/',json.dumps(items,ensure_ascii=False)).replace('/*DATA*/',json.dumps(pictures,separators=(',',':'))))
