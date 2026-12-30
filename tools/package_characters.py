"""Bundle the desktop tool without any character assets."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parent.parent
out = root / 'dist/KSW-Characters-Sequences.zip'
out.parent.mkdir(exist_ok=True)
with ZipFile(out, 'w', ZIP_DEFLATED) as z:
    z.mkdir('Characters/')
    for name in ['Создать шейдер.sh', 'LICENSE', 'tools/characters.py', 'tools/glb_scene.py',
                 'tools/export_pheony.py', 'tools/animation_tracks.py', 'tools/thumbnail.cpp',
                 'tools/character.frag', 'docs/ShaderKit.md', 'examples/PolarSilk.frag', 'examples/Pheony.frag', 'examples/sequence.json', 'tools/sequence_pack.py']:
        z.write(root / name, name)
    z.write(root / 'tools/CHARACTERS.md', 'README.md')
    z.write(root / 'app/src/main/cpp/legacy_clips.h', 'tools/legacy_clips.h')
    z.write(root / 'app/src/main/cpp/model3d.h', 'tools/model3d.h')
print(out)
