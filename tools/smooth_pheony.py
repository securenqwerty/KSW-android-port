"""Make a separate KSWM4 Pheony scene with filtered idle motion. Requires numpy."""
import argparse
import hashlib
import io
import json
import struct
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

import numpy as np
from glb_scene import weapon_part

IDLES = {"Idle_Loop", "MC_Idle_Loop", "Idle_AFK"}


def encode_rotation(q):
    # KSWM normalizes each quaternion after decoding. Pick a nearby integer
    # radius with the lowest directional error to reduce subpixel chatter.
    q = q / np.linalg.norm(q, axis=1, keepdims=True)
    best = np.rint(q * 32767)
    error = np.full(len(q), np.inf)
    for radius in range(32767, 32510, -8):
        candidate = np.rint(q * radius)
        diff = candidate - q * (candidate * q).sum(axis=1, keepdims=True)
        e = (diff * diff).sum(axis=1)
        take = e < error
        best[take] = candidate[take]
        error[take] = e[take]
    return best.astype("<i2")


def filter_track(v, rotation, loop):
    x = v.astype(float)
    if rotation:
        x /= np.linalg.norm(x, axis=1, keepdims=True)
        x[1:] *= np.cumprod(np.where((x[:-1]*x[1:]).sum(axis=1)<0, -1, 1))[:, None]
    # Symmetric binomial kernel, no time offset. The last loop key duplicates
    # the first and must not be counted twice in the periodic extension.
    if loop:
        body = x[:-1]
        sign = -1 if rotation and x[-1] @ x[0] < 0 else 1
        pad = np.concatenate((sign*body[-4:], body, sign*body[:5]))
    else:
        pad = np.pad(x, ((4,4),(0,0)), mode="edge")
    y = sum(w*pad[i:i+len(x)] for i,w in enumerate((1,8,28,56,70,56,28,8,1))) / 256
    if rotation:
        y = encode_rotation(y)
    else:
        y = y.astype("<f4")
    if not loop:
        y[[0,-1]] = v[[0,-1]]
    return y


def smooth(buf):
    f = io.BytesIO(buf)
    def unpack(fmt):
        return struct.unpack("<"+fmt, f.read(struct.calcsize("<"+fmt)))
    def name():
        return f.read(unpack("H")[0]).decode()
    magic,version,joints,mats,prims,textures,morphs,clips = unpack("4s7I")
    if (magic,version) != (b"KSWM",4):
        raise ValueError("Expected a KSWM4 scene")
    for _ in range(textures):
        name()
    bones = []
    for _ in range(joints):
        f.seek(108,1)
        bones.append(name())
    f.seek(mats*34,1)
    for _ in range(prims):
        offset = f.tell()
        _,flags,nv,ni = unpack("4I")
        if flags & 1:
            bones_idx = np.ndarray((nv,4),"<u2",buf,f.tell()+32,(48,2))
            weights = np.ndarray((nv,4),"u1",buf,f.tell()+40,(48,1))
            part = weapon_part(bones_idx, weights, bones, True)
            struct.pack_into("<I",buf,offset+4,(flags & ~9) | part)
        f.seek(nv*48+ni*2,1)
    for _ in range(morphs):
        f.seek(4,1)
        name()
        f.seek(unpack("I")[0]*28,1)
    changed = set()
    for _ in range(clips):
        clip = name()
        duration,channels,flags = unpack("fIB")
        for _ in range(channels):
            joint,path,n = unpack("HBI")
            pos = f.tell()
            f.seek(n*(12,8,12,4)[path],1)
            if clip not in IDLES or path > 1 or n < 10 or not bones[joint].startswith("Bip001"):
                continue
            if abs((n-1)/duration - 60) > .01:
                raise ValueError("Expected 60 Hz tracks")
            v = np.frombuffer(buf, "<i2" if path else "<f4", n*(4 if path else 3), pos).reshape(n,-1)
            v[:] = filter_track(v, path == 1, flags & 1)
            changed.add(clip)
    if changed != IDLES or f.tell() != len(buf):
        raise ValueError("Unexpected Pheony clip layout")
    return buf


def build(source, output):
    with ZipFile(source) as z:
        meta = json.loads(z.read("scene.json"))
        files = {}
        for key,expected in meta["files"].items():
            if Path(key).name != key or key == "scene.json" or z.getinfo(key).file_size > 128*1024**2:
                raise ValueError(key)
            data = z.read(key)
            if [len(data),hashlib.sha256(data).hexdigest()] != expected:
                raise ValueError(key)
            files[key] = data
    model = files["model.kswm"] = smooth(bytearray(files["model.kswm"]))
    meta["files"]["model.kswm"] = [len(model),hashlib.sha256(model).hexdigest()]
    # Match the two smoothstep curves during a lock/home switch.
    lines = files["scene.frag"].decode().splitlines(keepends=True)
    marker = "// @ksw-scene "
    for i,line in enumerate(lines):
        if line.startswith(marker):
            script = json.loads(line[len(marker):])
            script["defaults"].update(camTrans=0.75, crossfade=0.75)
            lines[i] = marker + json.dumps(script, separators=(",",":")) + "\n"
            break
    else:
        raise ValueError("Expected a Studio scene")
    shader = files["scene.frag"] = "".join(lines).encode()
    meta["files"]["scene.frag"] = [len(shader),hashlib.sha256(shader).hexdigest()]
    meta["name"] = "Pheony Flow"
    with ZipFile(output,"x",ZIP_DEFLATED,compresslevel=3) as z:
        z.writestr("scene.json", json.dumps(meta,ensure_ascii=False))
        for key,data in files.items():
            z.writestr(key,data)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source",type=Path)
    parser.add_argument("output",type=Path)
    args = parser.parse_args()
    build(args.source,args.output)
