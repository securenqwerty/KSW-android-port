"""Run tests/scene_repeat.cpp against the actual Pheony package."""
from pathlib import Path
import json, os, subprocess, sys, tempfile, zipfile
with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(sys.argv[1]) as z:
    folder=Path(tmp)
    meta=json.loads(z.read("scene.json"))
    for name in ["model.kswm","scene.frag",*[f"tex{i}.webp" for i in range(7)]]:
        (folder/name).write_bytes(z.read(name))
    names=meta["clips"]
    line=next(s for s in (folder/"scene.frag").read_text().splitlines() if s.startswith("// @ksw-scene "))
    schema=json.loads(line[len("// @ksw-scene "):])
    ids={n:i for i,n in enumerate(names)}
    ids["-"]=-1
    assert not schema["defaults"]["homeRepeat"] and not schema["defaults"]["lockRepeat"]
    links=[ids[schema[k][n]] for k in ("next","entry","exit") for n in names]
    links.extend(ids[n] for row in schema["via"] for n in row)
    subprocess.run([sys.argv[2],tmp],input=" ".join(map(str,links)),text=True,check=True,
                   env=dict(os.environ,EGL_PLATFORM="surfaceless",LP_NUM_THREADS="4"))
