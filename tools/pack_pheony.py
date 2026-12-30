"""Build a standalone Pheony pack and record the compatible files for the native reader."""
from hashlib import sha256
import json
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parents[1]
source = root / "packs/Pheony"
output = root / "dist/Pheony-3D.ksw.zip"
output.parent.mkdir(exist_ok=True)
files = {}
with ZipFile(output, "w", ZIP_DEFLATED, compresslevel=3) as archive:
    archive.writestr("scene.json", json.dumps({"scene": "pheony", "version": 2}))
    for file in sorted(source.glob("*/*")):
        if file.is_file() and not file.name.startswith("."):
            name = file.relative_to(source).as_posix()
            files[name] = [file.stat().st_size, sha256(file.read_bytes()).hexdigest()]
            archive.write(file, name)
(root / "app/src/main/res/raw/scene_files.json").write_text(json.dumps(files, indent=2)+"\n")
print(output, output.stat().st_size)
