"""Compile ordered steps to v1 graph nodes for Android Studio 0.14.x."""
import hashlib
import json
import struct
import sys
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED


def endpoints(data):
    pos = 0
    def unpack(fmt):
        nonlocal pos
        values = struct.unpack_from("<" + fmt, data, pos)
        pos += struct.calcsize("<" + fmt)
        return values

    def name():
        return unpack(str(unpack("H")[0]) + "s")[0].decode()

    magic, version, joints, mats, meshes, textures, morphs, count = unpack("4s7I")
    if magic != b"KSWM" or version != 4:
        raise ValueError("Expected KSWM4")
    for _ in range(textures):
        name()
    for _ in range(joints):
        pos += 108
        name()
    pos += mats * 34
    for _ in range(meshes):
        _, _, nv, ni = unpack("4I")
        pos += 48 * nv + 2 * ni
    for _ in range(morphs):
        pos += 4
        name()
        n = unpack("I")[0]
        pos += 28 * n
    result = {}
    for _ in range(count):
        clip = name()
        start = pos
        _, channels, flags = unpack("fIB")
        pose = bytearray(struct.pack("<fIB", 1., channels, flags | 1))
        for _ in range(channels):
            joint, path, n = unpack("HBI")
            size = (12, 8, 12, 4)[path]
            if not n:
                raise ValueError(clip)
            pos += n * size
            pose += struct.pack("<HBI", joint, path, 1)
            pose += data[pos-size:pos]
        result[clip] = (start, pos, pose)
    if pos != len(data) or len(result) != count:
        raise ValueError("Invalid track table")
    return result


def build(source, recipe, output):
    with ZipFile(source) as z:
        meta = json.loads(z.read("scene.json"))
        if meta["textures"] != [f"tex{i}.webp" for i in range(len(meta["textures"]))]:
            raise ValueError("Invalid texture names")
        files = {}
        for n in ["model.kswm", "scene.frag", "cover.png", *meta["textures"]]:
            if z.getinfo(n).file_size > (128 if n=="model.kswm" else 4)*1024**2:
                raise ValueError(n)
            files[n] = z.read(n)
    for key, data in files.items():
        if [len(data), hashlib.sha256(data).hexdigest()] != meta["files"][key]:
            raise ValueError(key)
    model = bytearray(files["model.kswm"])
    poses = endpoints(model)
    if list(poses) != meta["clips"]:
        raise ValueError("Clip list mismatch")
    text = files["scene.frag"].decode()
    marker = "// @ksw-scene "
    line = next(x for x in text.splitlines() if x.startswith(marker))
    rules = json.loads(line[len(marker):])
    config = json.loads(recipe.read_text())
    def add(label, payload):
        if label in meta["clips"] or len(model)+len(payload)+128 > 128*1024**2:
            raise ValueError("Duplicate step or KSWM size limit exceeded")
        encoded = label.encode()
        model.extend(struct.pack("<H", len(encoded)) + encoded + payload)
        meta["clips"].append(label)
        rules["entry"][label] = rules["exit"][label] = "-"

    for key, title in (("home","Дом"), ("lock","Экран")):
        if key not in config:
            continue
        steps = config[key]["steps"]
        repeat = config[key].get("repeatFrom",0)
        if not 1 <= len(steps) <= 64 or not 0 <= repeat <= len(steps):
            raise ValueError(key)
        labels = [f"{title} {i+1:02} · {clip[:60]}" for i,clip in enumerate(steps)]
        for label,clip in zip(labels,steps):
            start,end,_ = poses[clip]
            add(label,model[start:end])
        if repeat:
            final=labels[repeat-1]
        else:
            final=title+" · Стоп"
            add(final,poses[steps[-1]][2])
            rules["next"][final]=final
        for label,target in zip(labels,labels[1:]+[final]):
            rules["next"][label]=target if label!=target or rules["next"][steps[-1]]==steps[-1] else "-"
        defaults=rules["defaults"]
        defaults[key+"Clip"]=labels[0]
        defaults[key+"Steps"]=steps
        defaults[key+"LoopFrom"]=repeat-1
        defaults[key+"Sequence"]=True
        defaults[key+"Repeat"]=False
        defaults[key+"Random"]=False
        for suffix in ["Clip","Steps","LoopFrom","Sequence","Repeat","Random"]:
            meta.get("settings",{}).pop(key+suffix,None)
    struct.pack_into("<I", model, 28, len(meta["clips"]))
    shader = text.replace(line, marker + json.dumps(rules, ensure_ascii=False, separators=(",", ":"))).encode()
    if len(shader) > 16384 or len(meta["clips"]) > 512 or len(model) > 128*1024**2:
        raise ValueError("Scene exceeds player limits")
    files.update({"model.kswm": model, "scene.frag": shader})
    meta["name"] = config.get("name", "Custom sequence")
    meta["files"] = {n: [len(b), hashlib.sha256(b).hexdigest()] for n, b in files.items()}
    with ZipFile(output, "x", ZIP_DEFLATED, compresslevel=3) as z:
        z.writestr("scene.json", json.dumps(meta, ensure_ascii=False))
        for name, data in files.items():
            z.writestr(name, data)
    print(len(meta["clips"]) - len(poses), "extra steps,", len(shader), "shader bytes")


if __name__ == "__main__":
    build(Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]))
