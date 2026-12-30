#!/bin/bash
# Run on the same physical GPU as the Android emulator, or set
# LIBGL_ALWAYS_SOFTWARE=1 for an additional llvmpipe baseline.
set -eu
: "${KDE_SRC:?Point to the checkout of KDE Shader Wallpaper}"
: "${RESULTS:?Choose an empty output directory}"
export KDE_SRC RESULTS EGL_PLATFORM=surfaceless LP_NUM_THREADS=2 OPENBLAS_NUM_THREADS=1
mkdir -p "$RESULTS"
python - <<'PY'
import os
from pathlib import Path
import json
ui=Path(os.environ['KDE_SRC'])/'package/contents/ui'
names=[s['shaderPath'] for s in json.loads((ui/'shader_index.json').read_text())['shaders']]+['Shaders/Nebula_Fall.frag']
assert len(set(names))==280
(Path(os.environ["RESULTS"])/"paths.json").write_text(json.dumps(names))
PY
export CASES=160x90x100,90x160x100,480x270x100,180x320x50
if [ "${SEVEN:-no}" = yes ]; then
    CASES="$CASES,540x960x100" python tests/visual/reference.py 3 33 122 164 166 174 205
    mkdir -p "$RESULTS/configured"
    cp "$RESULTS/paths.json" "$RESULTS/configured"
    RESULTS="$RESULTS/configured" python tests/visual/seven.py
    exit
fi
seq 0 279 | xargs -n 10 -P 2 python tests/visual/reference.py
CASES=192x108x100 python tests/visual/reference.py 22 235 246 250
test "$(find "$RESULTS" -maxdepth 1 -name '*.done' | wc -l)" -eq 1124
