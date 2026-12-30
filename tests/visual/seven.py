"""Supplement to the stock KDE baseline. Writes ONLY to a separate directory."""
import json
import os
from pathlib import Path

import reference as ref

IDS = [3, 33, 122, 164, 166, 174, 205]


def configure(idx, args, image, passes, common):
    resources = ref.ui / 'Resources'
    if idx == 33:
        # The original Alkama version initializes the accumulator.
        image = image.replace('float w,t', 'o=vec4(0.); float w,t')
    elif idx == 122:
        args.tex0 = str(resources / 'Shadertoy_Pebbles.png')
        args.tex1 = args.tex2 = str(resources / 'Shadertoy_Organic_2.jpg')
    elif idx == 164:
        args.tex0 = str(resources / 'Shadertoy_Gray_Noise_Medium.png')
        # Independent fixed dimension for the bundled 96x96 noise.
        image = image.replace('/256.0,0.0)', '/96.0,0.0)')
    elif idx == 166:
        image = image.replace('if(hx > 0.0) return tx;', 'p=ori+dir*tx; if(hx > 0.0) return tx;')
    elif idx == 174:
        # Only checks routing. This is not a recovered Shadertoy pass.
        passes['A'] = Path('app/src/main/assets/Android/Ripple.glsl').read_text()
        args.channels = 'bufferA'
    elif idx == 205 and args.height * args.scale < 256:
        image = image.replace('texture(iChannel0, getUVText(p/falloff))',
                              'textureLod(iChannel0, getUVText(p/falloff), 0.)')
    return image, passes, common


if __name__ == '__main__':
    gpu = ref.kde.Context(False)
    print(gpu.renderer)
    assert ref.out.name == 'configured', 'Use a separate RESULTS directory named configured'
    for idx in IDS:
        for w,h,s in [(160,90,100),(90,160,100),(480,270,100),(180,320,50),(540,960,100)]:
            ref.run(idx,w,h,s,configure)
