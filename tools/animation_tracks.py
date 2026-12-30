"""Read the sampled Unity curves from an OpenZenless AnimationClip directory."""
from pathlib import Path
import re
import zlib
import numpy as np


def read_clip(path, joints):
    # OpenZenless exports both readable paths and Unity's CRC32 path IDs.
    names = []
    ids = {}
    for i, joint in enumerate(joints):
        parent = joint[0]
        names.append((names[parent] + "/" if parent >= 0 else "") + joint[-1])
        for prefix in ("Bone_Root/", "", "Root/", "Root/Bone_Root/", "Model/"):
            key = (prefix + names[-1]).encode()
            ids[key] = ids[f"path_{zlib.crc32(key)}".encode()] = i
    buf = path.read_bytes()
    def field(key):
        return float(re.search(rb"  m_" + key + rb": ([^\n]+)", buf[-100000:])[1])
    fps = int(re.search(rb"  m_SampleRate: (\d+)", buf)[1])
    assert fps == 60 and field(b"StartTime") == 0
    frames = round(field(b"StopTime") * fps)
    result = {"loop": bool(field(b"LoopTime")), "frames": frames}
    for curve, code, width in [(b"Rotation", "r", 4), (b"Position", "t", 3), (b"Scale", "s", 3)]:
        start = buf.index(b"  m_" + curve + b"Curves:")
        end = buf.index(b"\n  m_", start + 1)
        block = buf[start:end]
        for part in block.split(b"  - curve:")[1:]:
            joint = ids.get(part.rsplit(b"    path: ", 1)[-1].strip())
            if joint is None:
                continue
            keys = re.findall(rb"        time: ([^\n]+)\s+value: \{([^}]+)\}", part)
            times = np.array([k[0] for k in keys], dtype=float)
            assert len(keys) >= frames+1 and np.allclose(times*fps, np.arange(len(keys)),atol=.001), (path,joint,curve)
            flat = b",".join(k[1] for k in keys[:frames+1])
            for axis in (b"x: ", b"y: ", b"z: ", b"w: "):
                flat = flat.replace(axis, b"")
            v = np.fromstring(flat, dtype=np.float32, sep=",").reshape(frames+1,width)
            if code == "r":
                v[:,1:3] *= -1
                norm = np.linalg.norm(v,axis=1,keepdims=True)
                assert np.allclose(norm,1,atol=.005), (path,joint,norm.min(),norm.max())
                v /= norm
            if code == "t":
                v[:,0] *= -1
            result[code+str(joint)] = v
    assert "r0" in result
    return result


def load_tracks(folder, name, joints, cache=None):
    path = Path(folder) / ("Avatar_Female_Size02_Pheony_Ani_" + name + ".anim")
    if not cache:
        return read_clip(path,joints)
    output = Path(cache) / (name+".npz")
    if not output.exists() or output.stat().st_mtime < max(path.stat().st_mtime,Path(__file__).stat().st_mtime):
        output.parent.mkdir(parents=True, exist_ok=True)
        np.savez(output, **read_clip(path,joints))
    with np.load(output) as file:
        return dict(file)
