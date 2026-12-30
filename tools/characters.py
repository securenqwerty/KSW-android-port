#!/usr/bin/env python3
"""Build Android wallpaper scenes from a local character collection."""
import argparse
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED, BadZipFile

HERE=Path(__file__).resolve().parent
ROOT=HERE.parent
COLLECTION=Path.home()/"Проекты/3D-models"
EXPORTS=Path("/mnt/windows/oz-work/out")


@dataclass(frozen=True)
class Source:
    path: Path
    member: str = ""

    @property
    def stem(self):
        return Path(self.member or self.path.name).stem

    @property
    def name(self):
        short=re.sub(r"^Avatar_(?:Female|Male)_Size\d+_", "",self.stem,flags=re.I)
        if short.lower() in ("model","scene","avatar","character"):
            short=Path(self.member).parent.name or (self.path.stem if self.member else self.path.parent.name)
        return re.sub(r"[_\s]+"," ",short).strip()[:80] or "Character"


def scan(roots):
    seen=set()
    items=[]
    for root in roots:
        if not root.exists():
            continue
        files=[root] if root.is_file() else sorted(root.rglob("*"))
        for path in files:
            if not path.is_file() or path.resolve() in seen:
                continue
            seen.add(path.resolve())
            ext=path.suffix.lower()
            if ext in (".glb",".vrm"):
                items.append(Source(path))
            elif ext in (".fbx",".blend"):
                if not path.with_suffix(".glb").exists() and not (path.parent.parent/(path.stem+".glb")).exists():
                    items.append(Source(path))
            elif ext==".zip" and not path.name.endswith(".ksw.zip"):
                try:
                    with ZipFile(path) as z:
                        items.extend(Source(path,m) for m in z.namelist() if m.lower().endswith((".glb",".vrm")))
                except (BadZipFile,OSError):
                    continue
    unique={}
    for src in items:
        # The same export often lives both in the collection and in oz-work.
        key=(src.stem,src.name,src.path.stat().st_size,src.member)
        unique.setdefault(key,src)
    return sorted(unique.values(),key=lambda s:s.name.casefold())


def extract(src,work):
    if src.member:
        glb=work/"source.glb"
        with ZipFile(src.path) as archive:
            if archive.getinfo(src.member).file_size>1024**3:
                raise ValueError("Модель больше 1 ГБ")
            with archive.open(src.member) as raw,glb.open("wb") as out:
                shutil.copyfileobj(raw,out)
        return glb
    if src.path.suffix.lower() in (".glb",".vrm"):
        return src.path
    if not shutil.which("blender"):
        raise ValueError("Для FBX и BLEND требуется Blender")
    glb=work/"source.glb"
    command=["blender","--background","--factory-startup","--disable-autoexec","--python-exit-code","1"]
    if src.path.suffix.lower()==".blend":
        command.append(str(src.path))
        setup=""
    else:
        setup="bpy.ops.wm.read_factory_settings(use_empty=True);bpy.ops.import_scene.fbx(filepath=sys.argv[-2]);"
    code="import bpy,sys;"+setup+"bpy.ops.export_scene.gltf(filepath=sys.argv[-1],export_format='GLB',export_animations=True,export_skins=True,export_morph=True)"
    subprocess.run(command+["--python-expr",code,"--",str(src.path),str(glb)],cwd=work,check=True)
    return glb


def thumbnail(folder,textures):
    from PIL import Image
    binary=folder.parent/"thumbnail"
    include=ROOT/"app/src/main/cpp" if (ROOT/"app/src/main/cpp/model3d.h").exists() else HERE
    subprocess.run(["c++","-std=c++17","-O2","-I",str(include),str(HERE/"thumbnail.cpp"),
                    "-lEGL","-lGLESv2","-lwebp","-o",str(binary)],check=True)
    raw=subprocess.check_output([str(binary),*textures],cwd=folder,
                                env=dict(os.environ,EGL_PLATFORM="surfaceless",LIBGL_ALWAYS_SOFTWARE="1"))
    Image.frombytes("RGBA",(480,360),raw).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(folder/"cover.png")


def scene_shader(clips, template=None):
    """Compile defaults and the clip graph into a standalone v1 scene."""
    if template is None:
        template=(HERE/"character.frag").read_text()
    prefix="// @ksw-scene "
    line=next(t for t in template.splitlines() if t.startswith(prefix))
    schema=json.loads(line[len(prefix):])
    names=set(clips)
    defaults=schema.setdefault("defaults", {})
    for key,candidates in (("lockClip",["Idle_AFK","Idle_Loop"]),("homeClip",["MC_Idle_Loop","Idle_Loop"])):
        defaults.setdefault(key,next((n for n in candidates if n in names),clips[0]))
    schema.setdefault("settleClips",[n for n in clips if "Idle" in n])
    # "-" repeats a one-shot with a crossfade. Only seamless loops should
    # point to themselves. An authored route always beats a naming convention.
    onward={n:"-" for n in clips}
    entry={n:"-" for n in clips}
    exit_map={n:"-" for n in clips}
    for n in clips:
        if n.lower().endswith("_loop"):
            onward[n]=n
            stem=n[:-5]
            for first in (stem+"_Start",stem):
                if first in names:
                    entry[n]=first
                    onward[first]=n
                    break
            if stem+"_End" in names:
                exit_map[n]=stem+"_End"
        elif n+"_End" in names and n+"_Loop" not in names:
            onward[n]=n+"_End"
    for start,end in (("Walk_Start","Walk_Loop"),("WalkToRun","Run_Loop"),
                      ("Evade_To_Run","Run_Loop"),("Attack_Normal_01","Attack_Normal_01 _End"),
                      ("Attack_Special_02","Attack_Special_End"),("SwitchIn_Attack_Ex_Start","SwitchIn_Attack_Ex")):
        if {start,end}<=names:
            onward[start]=end
    if {"Walk_Loop","Run_Loop","WalkToRun"}<=names:
        schema.setdefault("via",[["Walk_Loop","Run_Loop","WalkToRun"]])
    if {"Attack_Special_01_Loop","Attack_Special_End"}<=names:
        exit_map["Attack_Special_01_Loop"]="Attack_Special_End"
    if {"MC_Sprint_Loop","MC_Run_End_L"}<=names:
        exit_map["MC_Sprint_Loop"]="MC_Run_End_L"
    # A one-shot follows its ending exactly once. Never point an end
    # clip back at the attack: full-clip replay is a user override.
    for start,end in onward.items():
        if end.endswith("_End"):
            exit_map[start]=end
    loops=[n for n in clips if n.lower().endswith("_loop")]
    for n in clips:
        if onward[n]!="-":
            continue
        preferred=["MC_Idle_Loop","Idle_Loop"] if n.startswith("MC_") or n=="Gal_Special_End" else ["Idle_Loop","MC_Idle_Loop"]
        idle=next((v for v in preferred if v in names),None)
        if not idle:
            idle=next((v for v in loops if "idle" in v.lower() or "rest" in v.lower()),None)
        if not idle:
            idle=next((v for v in clips if v.lower() in ("rest","idle")),None)
        if idle and idle!=n:
            onward[n]=idle
    for key,table in (("next",onward),("entry",entry),("exit",exit_map)):
        table.update(schema.get(key,{}))
        schema[key]=table
    def emit():
        return template.replace(line,prefix+json.dumps(schema,ensure_ascii=False,separators=(",",":")))
    text=emit()
    if len(text.encode())>16384:
        # Older readers cap scene.frag at 16 KiB. Only omit redundant
        # negative entries on non-loop clips, never discard positive edges.
        for key in ("entry","exit"):
            schema[key]={n:v for n,v in schema[key].items()
                         if v!="-" or n.lower().endswith("_loop")}
        text=emit()
    if len(text.encode())>16384:
        raise ValueError("Граф анимаций не помещается в scene.frag (16 КиБ)")
    return text


def read_shader(path):
    """Allow a readable JSON object in an authoring comment; emit ordinary v1."""
    source=path.read_text()
    block=re.search(r"(?ms)^/\* @ksw-scene\s+(.*?)\s*\*/",source)
    if block:
        header=json.dumps(json.loads(block[1]),ensure_ascii=False,separators=(",",":"))
        source=source[:block.start()]+"// @ksw-scene "+header+source[block.end():]
    return source


def validate_scene(text, clips):
    """Validate the same named links the Android v1 reader resolves."""
    prefix="// @ksw-scene "
    line=next((t.strip() for t in text.splitlines() if t.strip().startswith(prefix)),None)
    if line is None:
        return
    schema=json.loads(line[len(prefix):])
    names=set(clips)
    def known(name):
        if name not in names:
            raise ValueError(f"Не найден клип {name}")
    for field in ("next","entry","exit"):
        for name,target in schema.get(field,{}).items():
            known(name)
            if target!="-":
                known(target)
    for route in schema.get("via",[]):
        if len(route)!=3:
            raise ValueError("Переход via должен содержать три имени")
        for name in route:
            known(name)
    for name in schema.get("settleClips",[]):
        known(name)
    for screen in ("lock","home"):
        defaults=schema.get("defaults",{})
        if screen+"Clip" in defaults:
            known(defaults[screen+"Clip"])
        steps=defaults.get(screen+"Steps",[])
        if not isinstance(steps,list) or len(steps)>64:
            raise ValueError("В цепочке допускается до 64 шагов")
        for name in steps:
            known(name)
        start=defaults.get(screen+"LoopFrom",-1)
        if not isinstance(start,int) or not -1<=start<len(steps):
            raise ValueError("Неизвестный шаг повтора")
        for name in defaults.get(screen+"Pool",[]):
            known(name)


def scene_index(folder):
    if (folder/"scene.frag").stat().st_size>16384:
        raise ValueError("scene.frag превышает 16 КиБ")
    files={}
    for f in sorted(folder.iterdir()):
        with f.open("rb") as stream:
            files[f.name]=[f.stat().st_size,hashlib.file_digest(stream,"sha256").hexdigest()]
    return files


def restyle(source,shader,destination,title=None):
    """Change a generic package without rebaking meshes or motions."""
    destination.mkdir(parents=True,exist_ok=True)
    with ZipFile(source) as z, tempfile.TemporaryDirectory(prefix="ksw-") as tmp:
        folder=Path(tmp)
        meta=json.loads(z.read("scene.json"))
        if meta.get("scene")!="character" or meta.get("version")!=1:
            raise ValueError("Нужна сцена KSW Characters")
        textures=meta["textures"]
        if len(textures)>32 or textures!=[f"tex{i}.webp" for i in range(len(textures))]:
            raise ValueError("Неверный список текстур")
        for filename in ["model.kswm","cover.png",*textures]:
            if z.getinfo(filename).file_size>(128 if filename=="model.kswm" else 4)*1024**2:
                raise ValueError("Слишком большой ресурс")
            with z.open(filename) as src,(folder/filename).open("wb") as out:
                shutil.copyfileobj(src,out)
        (folder/"scene.frag").write_text(read_shader(shader) if shader else scene_shader(meta["clips"]))
        validate_scene((folder/"scene.frag").read_text(),meta["clips"])
        files=scene_index(folder)
        for name in files:
            if name!="scene.frag" and files[name]!=meta["files"][name]:
                raise ValueError("Повреждён файл "+name)
        if title:
            if len(title)>80:
                raise ValueError("Слишком длинное имя сцены")
            meta["name"]=title
        meta["files"]=files
        result=destination/(source.name.removesuffix(".ksw.zip")+"-studio.ksw.zip")
        with ZipFile(result,"w",ZIP_DEFLATED,compresslevel=3) as out:
            out.writestr("scene.json",json.dumps(meta,ensure_ascii=False))
            for name in files:
                out.write(folder/name,name)
        return result


def build(src,destination,report=print):
    from glb_scene import convert
    destination.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="ksw-") as tmp:
        work=Path(tmp)
        folder=work/"scene"
        folder.mkdir()
        report("Открываю модель · "+src.name)
        path=extract(src,work)
        raw={}
        if not src.member:
            for directory in (src.path.parent/"AnimationClip",EXPORTS/src.stem/"AnimationClip"):
                prefix=src.stem+"_Ani_"
                if directory.is_dir():
                    raw={p.stem[len(prefix):]:p for p in directory.glob("*.anim") if p.stem.startswith(prefix)}
                    if raw:
                        break
        clips,textures=convert(path,folder,report,raw)
        report("Рендерю обложку и проверяю модель")
        thumbnail(folder,textures)
        custom=src.path.with_suffix(".frag")
        shader=read_shader(custom) if custom.is_file() and not src.member else scene_shader(clips)
        validate_scene(shader,clips)
        (folder/"scene.frag").write_text(shader)
        files=scene_index(folder)
        meta={"scene":"character","version":1,"name":src.name,"clips":clips,
              "textures":textures,"files":files}
        report("Упаковываю шейдер")
        safe=re.sub(r"[^\w.-]+","-",src.name).strip(".-") or "Character"
        out=destination/(safe+"-"+files["model.kswm"][1][:8]+".ksw.zip")
        with tempfile.NamedTemporaryFile(dir=destination,delete=False) as f:
            part=Path(f.name)
        try:
            with ZipFile(part,"w",ZIP_DEFLATED,compresslevel=3) as z:
                z.writestr("scene.json",json.dumps(meta,ensure_ascii=False))
                for name in files:
                    z.write(folder/name,name)
            with ZipFile(part) as z:
                if z.testzip():
                    raise ValueError("Ошибка проверки ZIP")
            part.replace(out)
        finally:
            part.unlink(missing_ok=True)
        return out,len(clips)


def choose(items):
    if not items:
        return None
    command=["kdialog","--title","KSW · 3D-обои","--menu","Выберите персонажа"]
    for i,s in enumerate(items):
        command.extend([str(i),f"{s.name}   ·   {s.path.name}"])
    command.extend(["file","Открыть другой файл…"])
    result=subprocess.run(command,text=True,capture_output=True)
    if result.returncode:
        raise SystemExit(0)
    key=result.stdout.strip()
    return items[int(key)] if key!="file" else None


def main():
    parser=argparse.ArgumentParser(description="Персонаж → 3D-обои KSW")
    parser.add_argument("source",nargs="*",type=Path,help="Папка, GLB, VRM, FBX, BLEND или ZIP с GLB")
    parser.add_argument("--out",type=Path,default=ROOT/"dist"/"Characters")
    parser.add_argument("--list",action="store_true")
    parser.add_argument("--build",metavar="NAME",help="Имя персонажа или номер из --list")
    parser.add_argument("--gui",action="store_true",help="Открыть выбор персонажа в KDE")
    parser.add_argument("--restyle",type=Path,help="Заменить шейдер в ZIP без конвертации модели")
    parser.add_argument("--shader",type=Path,help="Файл scene.frag для --restyle")
    parser.add_argument("--title",help="Имя новой сцены при --restyle")
    args=parser.parse_args()
    if args.restyle:
        print(restyle(args.restyle,args.shader,args.out,args.title))
        return
    if args.shader:
        parser.error("--shader используется вместе с --restyle")
    gui=bool(args.gui and shutil.which("kdialog") and (os.getenv("DISPLAY") or os.getenv("WAYLAND_DISPLAY")))
    progress=None
    try:
        items=scan(args.source or [ROOT/"Characters",COLLECTION,EXPORTS])
        if args.list or (not gui and not args.build and len(items)>1):
            for i,s in enumerate(items,1):
                print(i,s.name,"·",s.path,s.member)
            if args.list:
                return
        if gui:
            selected=choose(items)
            if selected is None:
                path=subprocess.run(["kdialog","--getopenfilename",str(Path.home()),"*.glb *.vrm *.fbx *.blend *.zip"],text=True,capture_output=True).stdout.strip()
                if not path:
                    return
                found=scan([Path(path)])
                selected=found[0] if len(found)==1 else choose(found)
                if selected is None:
                    raise ValueError("В архиве не найден GLB")
            if shutil.which("zenity"):
                progress=subprocess.Popen(["zenity","--progress","--pulsate","--auto-close","--no-cancel","--width=440","--title=KSW · "+selected.name],stdin=subprocess.PIPE,text=True)
        else:
            if not items:
                raise ValueError("Добавьте GLB в Characters или укажите папку с моделями")
            key=args.build or ("1" if len(items)==1 else input("Номер персонажа: ").strip())
            matches=[s for i,s in enumerate(items,1) if str(i)==key or s.name.casefold()==key.casefold()]
            if len(matches)!=1:
                raise ValueError("Выберите персонажа по номеру из --list")
            selected=matches[0]
        def report(text):
            print(text,flush=True)
            if progress and progress.poll() is None:
                print("# "+text.replace("\n"," "),file=progress.stdin,flush=True)
        out,n=build(selected,args.out.resolve(),report)
        text=f"{selected.name}  ·  Анимаций — {n}\n{out}\n\nНа Android откройте «+» и выберите ZIP без распаковки."
        print(text)
        if gui:
            if progress:
                progress.stdin.close()
            subprocess.run(["kdialog","--title","Шейдер готов","--msgbox",text])
            subprocess.run(["xdg-open",str(out.parent)])
    except Exception as ex:
        if gui:
            subprocess.run(["kdialog","--error",str(ex)])
        raise
    finally:
        if progress and not progress.stdin.closed:
            progress.stdin.close()


if __name__=="__main__":
    main()
