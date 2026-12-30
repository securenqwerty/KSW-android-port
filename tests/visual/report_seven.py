"""Validate the seven effects against both stock and configured desktop GL."""
import base64, csv, io, json, sys
from pathlib import Path

import numpy as np
from PIL import Image
from metrics import pairs

root, output = map(Path, sys.argv[1:])
output.mkdir(parents=True,exist_ok=True)
notes = {
    3: ('3D Clouds', 'Код KDE без изменений. Android передаёт точное значение множителя из C++.'),
    33: ('Crazy Waves', 'На рабочем столе начальный цвет задан нулём, как у Alkama.'),
    122: ('Mouse3', 'Включены Pebbles, Organic 2 и Organic 2 из ранней конфигурации KDE.'),
    164: ('Satellite Eye', 'Подключён Gray Noise Medium. В настольном коде указан размер 96, на Android он определяется автоматически.'),
    166: ('Seascape', 'При промахе луча точка задана на дальнем конце отрезка.'),
    174: ('Simple · замена', 'Оригинальный Buffer A от fish не найден. В обеих настроенных версиях используется новая «Рябь». Проверяется только передача результата через iChannel0.'),
    205: ('Text', 'При высоте рендера менее 256 пикселей принудительно выбран нулевой уровень атласа. При больших размерах KDE без изменений.'),
}
images = {}
def embed(arr):
    out = io.BytesIO()
    Image.fromarray(arr).save(out,format='WEBP',lossless=True,method=1)
    payload = base64.b64encode(out.getvalue()).decode()
    return images.setdefault(payload,len(images))

data = {}
def load(kind,ref):
    for key,name,a,b in pairs(root/kind,ref):
        yield key,a,b

with (output/'seven.csv').open('w',encoding='utf-8-sig',newline='') as f:
    csvout = csv.writer(f)
    csvout.writerow(['shader','width','height','scale_pct','time_s','MAE_stock','MAE_configured','max_configured','MAE_off_stock','MAE_motion_from_first'])
    for (k,a,b),(k2,off,_),(k3,_,c) in zip(load('r3',root),load('r3off',root),load('r3',root/'configured'),strict=True):
        i,w,h,s = map(int,k.split('-'))
        assert k==k2==k3 and len(a)==3
        def schedule(folder): return [row[:5] for row in json.loads((folder/(k+'.done')).read_text())]
        assert schedule(root)==schedule(root/'configured')
        assert all(np.any(frame != frame[0,0]) for frame in a) and np.any(a[0]!=a[-1]), k
        frames=[]
        for j,t in enumerate([.125,3.25,11.5]):
            delta=np.abs(a[j].astype('i2')-c[j])
            def mae(x,y): return round(float(np.abs(x.astype('i2')-y).mean()),8)
            metrics=[mae(a[j],b[j]),mae(a[j],c[j]),int(delta.max()),mae(off[j],b[j]),mae(a[j],a[0])]
            assert (delta.max()<=1 if s==100 else delta.mean()<1), (k,metrics)
            csvout.writerow([notes[i][0],w,h,s,t,*metrics])
            frames.append([[embed(x[j]) for x in (b,c,a)],metrics])
        data.setdefault(i, {})[f'{w} × {h} · {s}%']=frames
assert set(data)==set(notes) and all(len(m)==5 for m in data.values())
page=Path(__file__).with_name('seven.html').read_text()
for marker,value in [('NOTES',notes),('ROWS',data),('PICTURES',list(images))]:
    page=page.replace('/*'+marker+'*/',json.dumps(value,ensure_ascii=False))
(output/'seven.html').write_text(page)
