#!/usr/bin/env python3
"""Export Avatar_Female_Size02_Pheony.glb to compact KSWM binary + WebP textures."""
import io
import json
from animation_tracks import load_tracks
import numpy as np
import struct
import sys
from pathlib import Path
from PIL import Image

OUT_DIR = Path(__file__).resolve().parents[1] / "packs/Pheony/Models"
OUT_MODEL = OUT_DIR / "pheony.kswm"

COMP_FMT = {
    5120: ("b", 1),
    5121: ("B", 1),
    5122: ("h", 2),
    5123: ("H", 2),
    5125: ("I", 4),
    5126: ("f", 4),
}
TYPE_CNT = {
    "SCALAR": 1,
    "VEC2": 2,
    "VEC3": 3,
    "VEC4": 4,
    "MAT4": 16,
}


def read_accessor(data, blob, acc_idx):
    acc = data["accessors"][acc_idx]
    fmt_c, comp_sz = COMP_FMT[acc["componentType"]]
    cnt = TYPE_CNT[acc["type"]]
    n = acc["count"]
    out = []
    if "bufferView" in acc:
        bv = data["bufferViews"][acc["bufferView"]]
        stride = bv.get("byteStride", cnt * comp_sz)
        base = bv.get("byteOffset", 0) + acc.get("byteOffset", 0)
        if stride == cnt * comp_sz:
            raw = struct.unpack_from(f"<{n * cnt}{fmt_c}", blob, base)
            for i in range(n):
                out.append(raw[i * cnt : (i + 1) * cnt])
        else:
            for i in range(n):
                out.append(struct.unpack_from(f"<{cnt}{fmt_c}", blob, base + i * stride))
    else:
        zero = tuple([0.0 if fmt_c == "f" else 0] * cnt)
        out = [zero] * n
    if "sparse" in acc:
        sp = acc["sparse"]
        scnt = sp["count"]
        idx_sp = sp["indices"]
        idx_bv = data["bufferViews"][idx_sp["bufferView"]]
        ifmt, isz = COMP_FMT[idx_sp["componentType"]]
        ibase = idx_bv.get("byteOffset", 0) + idx_sp.get("byteOffset", 0)
        sidxs = struct.unpack_from(f"<{scnt}{ifmt}", blob, ibase)
        val_sp = sp["values"]
        val_bv = data["bufferViews"][val_sp["bufferView"]]
        vbase = val_bv.get("byteOffset", 0) + val_sp.get("byteOffset", 0)
        svals = struct.unpack_from(f"<{scnt * cnt}{fmt_c}", blob, vbase)
        for k, vi in enumerate(sidxs):
            out[vi] = svals[k * cnt : (k + 1) * cnt]
    return out, acc["componentType"], acc.get("normalized", False)


def norm_val(v, ctype, normalized):
    if not normalized:
        return float(v)
    if ctype == 5121:
        return v / 255.0
    if ctype == 5123:
        return v / 65535.0
    if ctype == 5120:
        return max(-1.0, v / 127.0)
    if ctype == 5122:
        return max(-1.0, v / 32767.0)
    return float(v)


def main():
    if len(sys.argv) not in (3,4):
        sys.exit("export_pheony.py model.glb AnimationClip [cache-dir]")
    glb_path = Path(sys.argv[1])
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    with open(glb_path, "rb") as f:
        magic, version, length = struct.unpack("<4sII", f.read(12))
        assert magic == b"glTF" and version == 2, f"Bad GLB: {magic} v{version}"
        json_len, json_type = struct.unpack("<II", f.read(8))
        data = json.loads(f.read(json_len))
        bin_len, bin_type = struct.unpack("<II", f.read(8))
        blob = f.read(bin_len)

    # 1. Export images as compact crisp WebP textures
    tex_paths = []
    for i, img in enumerate(data["images"]):
        bv = data["bufferViews"][img["bufferView"]]
        off = bv.get("byteOffset", 0)
        raw = blob[off : off + bv["byteLength"]]
        im = Image.open(io.BytesIO(raw))
        name = img.get("name", f"tex_{i}")
        is_normal = name.endswith("_N")
        # Keep diffuse textures sharp (1024x1024), normal maps 512x512
        target_sz = 512 if is_normal else 1024
        if im.width > target_sz or im.height > target_sz:
            im = im.resize((target_sz, target_sz), Image.Resampling.LANCZOS)
        # Preserve alpha channel if present and actually used
        has_alpha = False
        if im.mode == "RGBA":
            extrema = im.getchannel("A").getextrema()
            has_alpha = extrema[0] < 250
        if not has_alpha and im.mode != "RGB":
            im = im.convert("RGB")
        out_name = f"{name}.webp"
        out_file = OUT_DIR / out_name
        im.save(out_file, "WEBP", quality=88 if is_normal else 90, method=6)
        tex_paths.append(f"Models/{out_name}")
        print(f"Texture {i}: {out_name} {im.size} alpha={has_alpha} {out_file.stat().st_size/1024:.1f} KB")

    # 2. Build joint hierarchy (folding any non-joint ancestor transforms into root joints!)
    nodes = data["nodes"]
    skin = data["skins"][0]
    joint_nodes = skin["joints"]
    joint_set = set(joint_nodes)
    node_to_joint = {ni: ji for ji, ni in enumerate(joint_nodes)}
    node_parent = {}
    for ni, n in enumerate(nodes):
        for ch in n.get("children", []):
            node_parent[ch] = ni

    def q_mul(a, b):
        ax, ay, az, aw = a
        bx, by, bz, bw = b
        return (
            aw * bx + ax * bw + ay * bz - az * by,
            aw * by - ax * bz + ay * bw + az * bx,
            aw * bz + ax * by - ay * bx + az * bw,
            aw * bw - ax * bx - ay * by - az * bz,
        )

    def q_rot(q, v):
        x, y, z, w = q
        vx, vy, vz = v
        # v' = q * (v,0) * q_conj
        t = q_mul(q, (vx, vy, vz, 0.0))
        r = q_mul(t, (-x, -y, -z, w))
        return (r[0], r[1], r[2])

    def node_trs(ni):
        n = nodes[ni]
        t = tuple(n.get("translation", [0.0, 0.0, 0.0]))
        r = tuple(n.get("rotation", [0.0, 0.0, 0.0, 1.0]))
        s = tuple(n.get("scale", [1.0, 1.0, 1.0]))
        return t, r, s

    def combine_trs(parent_trs, child_trs):
        pt, pr, ps = parent_trs
        ct, cr, cs = child_trs
        st = (ct[0] * ps[0], ct[1] * ps[1], ct[2] * ps[2])
        rt = q_rot(pr, st)
        return (
            (pt[0] + rt[0], pt[1] + rt[1], pt[2] + rt[2]),
            q_mul(pr, cr),
            (ps[0] * cs[0], ps[1] * cs[1], ps[2] * cs[2]),
        )

    def trs_with_nonjoint_ancestors(ni):
        chain = [ni]
        p = node_parent.get(ni)
        while p is not None and p not in joint_set:
            chain.append(p)
            p = node_parent.get(p)
        chain.reverse()
        cur = node_trs(chain[0])
        for nxt in chain[1:]:
            cur = combine_trs(cur, node_trs(nxt))
        return cur

    ibm_list, _, _ = read_accessor(data, blob, skin["inverseBindMatrices"])
    joints = []
    for ji, ni in enumerate(joint_nodes):
        n = nodes[ni]
        pni = node_parent.get(ni)
        pji = node_to_joint.get(pni, -1) if pni is not None else -1
        if pji == -1:
            t, r, s = trs_with_nonjoint_ancestors(ni)
        else:
            t, r, s = node_trs(ni)
        joints.append((pji, list(t), list(r), list(s), ibm_list[ji], n.get("name", f"joint_{ji}")))

    # Sanity check topological order (parents before children)
    non_topo = sum(1 for ji, j in enumerate(joints) if j[0] >= ji)
    print(f"Joints: {len(joints)}, non-topo parents: {non_topo}")

    # 3. Materials
    def tex_to_img(tinfo):
        if not tinfo:
            return -1
        return data["textures"][tinfo["index"]]["source"]

    materials = []
    for m in data["materials"]:
        name = m.get("name", "")
        pbr = m.get("pbrMetallicRoughness", {})
        bc_tex = tex_to_img(pbr.get("baseColorTexture"))
        n_tex = tex_to_img(m.get("normalTexture"))
        bc_fac = pbr.get("baseColorFactor", [1.0, 1.0, 1.0, 1.0])
        rough = float(pbr.get("roughnessFactor", 0.65))
        metal = float(pbr.get("metallicFactor", 0.0))
        am = m.get("alphaMode", "OPAQUE")
        alpha_mode = 0
        if am == "MASK":
            alpha_mode = 1
        elif am == "BLEND":
            alpha_mode = 2
        elif "Eyebrow" in name or "Eye" in name:
            alpha_mode = 2
        flags = 0
        if m.get("doubleSided", False):
            flags |= 1
        if "Face" in name:
            flags |= 2
        if "Hair" in name:
            flags |= 4
        if "Weapon" in name or "Line" in name:
            flags |= 8
        if "Eye" in name and "Eyebrow" not in name:
            flags |= 16
        if "Eyebrow" in name:
            flags |= 32
        materials.append((bc_tex, n_tex, bc_fac, rough, metal, alpha_mode, flags, name))

    # 4. Primitives & Morph Targets
    primitives = []
    morphs = []
    total_verts = 0
    total_tris = 0
    for mi, mesh in enumerate(data["meshes"]):
        mname = mesh.get("name", "")
        tnames = mesh.get("extras", {}).get("targetNames", [])
        is_weapon_mesh = "Weapon" in mname
        is_face_mesh = "Face" in mname
        is_eyebrow_mesh = "Eyebrow" in mname
        for prim in mesh["primitives"]:
            mat_idx = prim.get("material", 0)
            attrs = prim["attributes"]
            pos_list, _, _ = read_accessor(data, blob, attrs["POSITION"])
            nrm_list, _, _ = read_accessor(data, blob, attrs["NORMAL"])
            uv_list, _, _ = read_accessor(data, blob, attrs["TEXCOORD_0"])
            jnt_list, _, _ = read_accessor(data, blob, attrs["JOINTS_0"])
            wgt_list, wtype, wnorm = read_accessor(data, blob, attrs["WEIGHTS_0"])
            if "COLOR_0" in attrs:
                col_list, ctype, cnorm = read_accessor(data, blob, attrs["COLOR_0"])
            else:
                col_list, ctype, cnorm = None, 0, False
            idx_list, _, _ = read_accessor(data, blob, prim["indices"])
            indices = [int(x[0]) for x in idx_list]
            nverts = len(pos_list)
            assert nverts < 65536, f"Prim too large: {nverts}"
            verts_buf = bytearray()
            for vi in range(nverts):
                px, py, pz = pos_list[vi]
                nx, ny, nz = nrm_list[vi]
                u, v = uv_list[vi]
                j0, j1, j2, j3 = (int(x) for x in jnt_list[vi])
                wf = [norm_val(x, wtype, wnorm) for x in wgt_list[vi]]
                ws = sum(wf)
                if ws > 1e-6:
                    wf = [x / ws for x in wf]
                else:
                    wf = [1.0, 0.0, 0.0, 0.0]
                    j0 = 0
                wb = [max(0, min(255, int(round(x * 255.0)))) for x in wf]
                # Ensure weights sum to 255
                diff = 255 - sum(wb)
                if diff != 0:
                    mx_i = max(range(4), key=lambda k: wb[k])
                    wb[mx_i] = max(0, min(255, wb[mx_i] + diff))
                if col_list is not None:
                    cv = [norm_val(x, ctype, cnorm) for x in col_list[vi]]
                    if len(cv) == 3:
                        cv.append(1.0)
                    cb = [max(0, min(255, int(round(x * 255.0)))) for x in cv]
                else:
                    cb = [255, 255, 255, 255]
                verts_buf += struct.pack(
                    "<3f3f2f4H4B4B",
                    px, py, pz,
                    nx, ny, nz,
                    u, v,
                    j0, j1, j2, j3,
                    wb[0], wb[1], wb[2], wb[3],
                    cb[0], cb[1], cb[2], cb[3],
                )
            pflags = 0
            if is_weapon_mesh or "Weapon" in materials[mat_idx][7] or "Line" in materials[mat_idx][7]:
                pflags |= 1
            if "Line" in materials[mat_idx][7]:
                pflags |= 8
            if is_face_mesh:
                pflags |= 2
            if is_eyebrow_mesh:
                pflags |= 4
            prim_idx = len(primitives)
            primitives.append((mat_idx, pflags, nverts, verts_buf, indices))
            total_verts += nverts
            total_tris += len(indices) // 3

            # Preserve all animated facial targets (sparse deltas!)
            targets = prim.get("targets", [])
            for ti, tgt in enumerate(targets):
                tname = tnames[ti] if ti < len(tnames) else f"target_{ti}"
                dp_list, _, _ = read_accessor(data, blob, tgt["POSITION"])
                dn_list = read_accessor(data, blob, tgt["NORMAL"])[0] if "NORMAL" in tgt else None
                deltas = []
                for vi in range(nverts):
                    dx, dy, dz = dp_list[vi]
                    if abs(dx) > 1e-5 or abs(dy) > 1e-5 or abs(dz) > 1e-5:
                        if dn_list:
                            nx, ny, nz = dn_list[vi]
                        else:
                            nx = ny = nz = 0.0
                        deltas.append((vi, dx, dy, dz, nx, ny, nz))
                if deltas:
                    morphs.append((prim_idx, tname, deltas))

    print(f"Primitives: {len(primitives)}, verts={total_verts}, tris={total_tris}, morphs={len(morphs)}")

    # Bake glTF Hermite splines at the source frame rate. Constant channels
    # need one sample. Rotation components use signed normalized 16-bit values.
    def floats(idx):
        a = data["accessors"][idx]
        view = data["bufferViews"][a["bufferView"]]
        assert a["componentType"] == 5126 and "byteStride" not in view
        return np.frombuffer(blob, "<f4", a["count"] * TYPE_CNT[a["type"]],
                             view.get("byteOffset", 0) + a.get("byteOffset", 0))

    def sample(sampler, grid):
        assert sampler["interpolation"] == "CUBICSPLINE"
        times = floats(sampler["input"])
        keys = floats(sampler["output"]).reshape(len(times), 3, -1)
        if len(times) == 1:
            return keys[:, 1]
        i = np.searchsorted(times, grid).clip(1, len(times)-1)
        dt = (times[i] - times[i-1])[:, None]
        t = ((grid - times[i-1])[:, None] / dt).clip(0, 1)
        w = t*t*(3-2*t)
        result = ((1-w)*keys[i-1, 1] + w*keys[i, 1] +
                dt*t*(1-t)*((1-t)*keys[i-1, 2] - t*keys[i, 0]))

        return result

    grips = [i for i, j in enumerate(joints) if j[-1] in ("Skn_L_Wpn_01", "Skn_R_Wpn_01")]
    tape_bones = [i for i, j in enumerate(joints) if j[-1].startswith("Skn_Wpn_Tape_")]
    assert len(grips)==2 and len(tape_bones)==8
    animations = {a["name"]: a for a in data["animations"]}
    clips = []
    for name in animations:
        if name.endswith(("_Face", "_Face_1")):
            continue
        raw = load_tracks(sys.argv[2], name, joints, sys.argv[3] if len(sys.argv)>3 else None)
        frames = int(raw["frames"])
        duration = frames / 60
        # Blender frame one is Unity time zero. Only sample the facial curves
        # from GLB; transform tracks come directly from the 60 Hz Unity data.
        grid = (np.arange(frames+1) + 1) / 60
        channels = []
        loop = bool(raw["loop"])
        weapon = all("t"+str(i) in raw for i in grips)
        tape = weapon and all("t"+str(i) in raw and
                              np.linalg.norm(raw["t"+str(i)], axis=1).max() < 2.4
                              for i in tape_bones)
        flags = int(loop) | (2 if weapon else 0) | (4 if tape else 0)

        def append(index, code, values):
            if not np.isfinite(values).all():
                raise ValueError((name, index, code))
            if code == 1:
                # Pick a continuous quaternion hemisphere before filtering.
                sign = np.where((values[:-1]*values[1:]).sum(1)<0, -1, 1)
                values[1:] *= np.cumprod(sign)[:, None]
            if len(values)>1 and loop:
                # Correct small end-pose differences across a short tail,
                # preserving the velocity of the next period.
                n = min(10, frames//3)
                target = values[0]
                if code == 1 and target @ values[-1] < 0:
                    target = -target
                ramp = np.linspace(0,1,n+1)
                ramp = (ramp*ramp*(3-2*ramp)).reshape((-1,)+(1,)*(values.ndim-1))
                values[-n-1:] += ramp * (target-values[-1])
            if code == 1:
                values /= np.linalg.norm(values,axis=1,keepdims=True)
                values = np.rint(values * 32767).astype("<i2")
            else:
                values = values.astype("<f4")
            if np.all(values == values[0]):
                values = values[:1]
            channels.append((index, code, len(values), values.tobytes()))

        for ji, joint in enumerate(joints):
            if ji in tape_bones and not tape:
                continue
            for key, code in (("t",0),("r",1),("s",2)):
                v = raw.get(key+str(ji))
                if v is None:
                    continue
                if code == 0:
                    if ji == 0:
                        # In-place locomotion. Preserve sway, discard travel.
                        v[:,[0,2]] = 0
                    elif "Wpn" not in joint[-1] and np.max(abs(v-joint[1])) > .5:
                        continue
                    if np.max(abs(v-joint[1]))<.0001:
                        continue
                if code == 2 and np.max(abs(v-1))<.0001:
                    continue
                append(ji,code,v)
        for a in (animations[name+"_Face"], animations[name+"_Face_1"]):
            for ch in a["channels"]:
                node = ch["target"]["node"]
                assert ch["target"]["path"]=="weights"
                v = sample(a["samplers"][ch["sampler"]], grid)
                names = data["meshes"][nodes[node]["mesh"]]["extras"]["targetNames"]
                assert len(names) == v.shape[1]
                for mi, (_, key, _) in enumerate(morphs):
                    if key in names and np.any(v[:, names.index(key)]):
                        append(mi, 3, v[:, names.index(key)].copy())
        clips.append((name, duration, flags, channels))

    print(f"Clips with facial tracks: {len(clips)}")
    (OUT_DIR / "animations.json").write_text(json.dumps([c[0] for c in clips], indent=2))

    write_model(OUT_MODEL, joints, materials, primitives, tex_paths, morphs, clips)


def write_model(output, joints, materials, primitives, tex_paths, morphs, clips, version=3):
    # 6. Write KSWM binary
    buf = bytearray()
    buf += struct.pack(
        "<4s7I",
        b"KSWM",
        version,
        len(joints),
        len(materials),
        len(primitives),
        len(tex_paths),
        len(morphs),
        len(clips),
    )
    # Textures
    for tp in tex_paths:
        tb = tp.encode("utf-8")
        buf += struct.pack("<H", len(tb)) + tb
    # Joints
    for pji, t, r, s, ibm, name in joints:
        nb = name.encode("utf-8")
        buf += struct.pack("<i3f4f3f16fH", pji, *t, *r, *s, *ibm, len(nb)) + nb
    # Materials
    for bc_tex, n_tex, bc_fac, rough, metal, am, flags, name in materials:
        buf += struct.pack("<ii4fffBB", bc_tex, n_tex, *bc_fac, rough, metal, am, flags)
    # Primitives
    for mat_idx, pflags, nverts, vbuf, indices in primitives:
        buf += struct.pack("<iIII", mat_idx, pflags, nverts, len(indices))
        buf += vbuf
        buf += struct.pack(f"<{len(indices)}H", *indices)
    # Morphs
    for prim_idx, tname, deltas in morphs:
        nb = tname.encode("utf-8")
        buf += struct.pack("<IH", prim_idx, len(nb)) + nb
        buf += struct.pack("<I", len(deltas))
        for vi, dx, dy, dz, nx, ny, nz in deltas:
            buf += struct.pack("<I6f", vi, dx, dy, dz, nx, ny, nz)
    # Clips
    for aname, dur, flags, channels in clips:
        nb = aname.encode("utf-8")
        buf += struct.pack("<H", len(nb)) + nb
        buf += struct.pack("<fIB", dur, len(channels), flags)
        for ji, pcode, count, payload in channels:
            buf += struct.pack("<HBI", ji, pcode, count)
            buf += payload

    output.write_bytes(buf)
    print(f"Wrote {output} ({len(buf)/1024/1024:.2f} MB)")


if __name__ == "__main__":
    main()
