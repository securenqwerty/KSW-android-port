#!/bin/sh
set -e
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp" <<'PY'
import json,base64,sys
x=json.load(open('dist/Xiaomi-12S-XRay.json'))
open(sys.argv[1]+'/mi16.png','wb').write(base64.b64decode(x['settings'][':t1'][5:]))
PY
magick $tmp/mi16.png -flip -depth 8 rgba:$tmp/mi16.raw
c++ -std=c++17 -Iapp/src/main/cpp tests/thermal.cpp -lEGL -lGLESv2 -o $tmp/thermal
export EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1
$tmp/thermal $tmp/mi16.raw $tmp/cold.raw $tmp/hot.raw
for n in cold hot; do magick -size 540x1200 -depth 8 rgba:$tmp/$n.raw -flip $tmp/$n.png; done
magick $tmp/cold.png $tmp/hot.png +append -resize 680x dist/Xiaomi-12S-preview.png
