"""Standalone local GLB -> KSWM4 conversion. No source files are modified."""
import io
import json
import math
import re
import struct
import numpy as np
from PIL import Image
from export_pheony import read_accessor, write_model

IDENTITY = np.eye(4).T.flatten().tolist()


def check(ok, message):
    if not ok:
        raise ValueError(message)


def trs(node):
    if "matrix" not in node:
        return (node.get("translation", [0, 0, 0]), node.get("rotation", [0, 0, 0, 1]),
                node.get("scale", [1, 1, 1]))
    m = np.array(node["matrix"], dtype=float).reshape(4, 4).T
    scale = np.linalg.norm(m[:3, :3], axis=0)
    if np.linalg.det(m[:3,:3]) < 0:
        scale[0] *= -1
    check(np.min(abs(scale)) > 1e-9, "Нулевой масштаб узла")
    r = m[:3,:3] / scale
    # The eigenvector for the largest eigenvalue of Davenport's matrix.
    x, y, z = r
    a = np.array([[x[0]-y[1]-z[2], x[1]+y[0], x[2]+z[0], z[1]-y[2]],
                  [0, y[1]-x[0]-z[2], y[2]+z[1], x[2]-z[0]],
                  [0, 0, z[2]-x[0]-y[1], y[0]-x[1]],
                  [0, 0, 0, np.trace(r)]])
    return m[:3,3], np.linalg.eigh(a, UPLO="U")[1][:,-1], scale


def matrix(t, q, scale):
    x,y,z,w = q
    m = np.eye(4)
    m[:3,3] = t
    m[:3,:3] = np.array([
        [1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)],
        [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)],
        [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]]) * scale
    return m


def sample(times, values, grid, method, rotation):
    cubic = method == "CUBICSPLINE"
    check(method in ("LINEAR", "STEP", "CUBICSPLINE"), "Неподдерживаемая интерполяция")
    keys = values.reshape(len(times), 3 if cubic else 1, -1)
    v = keys[:, int(cubic)]
    if len(times) == 1:
        return v.copy()
    j = np.searchsorted(times, grid, side="right").clip(1,len(times)-1)
    dt = (times[j]-times[j-1])[:,None]
    check(np.all(dt > 0), "Нарушен порядок ключей")
    f = ((grid-times[j-1])[:,None]/dt).clip(0,1)
    left, right = v[j-1], v[j]
    if method == "STEP":
        return np.where(f < 1, left, right)
    if rotation:
        dot = (left*right).sum(axis=1, keepdims=True)
        right = right*np.where(dot<0,-1,1)
    linear = left*(1-f)+right*f
    if cubic:
        w = f*f*(3-2*f)
        out = left*(1-w)+right*w+dt*f*(1-f)*((1-f)*keys[j-1,2]-f*keys[j,0])
        if rotation:
            flip = (v[:-1]*v[1:]).sum(1)<0
            bad = flip.copy()
            bad[1:] |= flip[:-1]
            bad[:-1] |= flip[1:]
            out = np.where(bad[j-1,None],linear,out)
        return out
    if rotation:
        theta = np.arccos(abs(dot).clip(0,1))
        arc = (left*np.sin((1-f)*theta)+right*np.sin(f*theta))/np.maximum(np.sin(theta),1e-9)
        return np.where(theta<.001,linear,arc)
    return linear


def weapon_part(bones, weights, names, fallback):
    # Some body panels use a weapon atlas. With explicit weapon bones,
    # classify the geometry by skin influences instead of material name.
    if not any("Skn_" in s and "Wpn_" in s for s in names):
        return int(fallback)
    used = [names[i] for i in np.unique(bones[weights > 0])]
    if used and all(s.startswith("Skn_Wpn_Tape_") for s in used):
        return 1 | 8
    if any(s.startswith(("Skn_L_Wpn_", "Skn_R_Wpn_")) for s in used):
        return 1
    if any(s.startswith(("Bip001", "Ctr_", "Skn_")) for s in used):
        return 0
    return int(fallback)


def convert(path, folder, progress=print, raw_dir=None):
    with open(path,"rb") as f:
        magic,ver,total,n,kind=struct.unpack("<4s4I",f.read(20))
        check(magic==b"glTF" and ver==2 and kind==0x4E4F534A and n<64000000,"Ожидается GLB 2.0")
        data=json.loads(f.read(n))
        n,kind=struct.unpack("<II",f.read(8))
        check(kind==0x004E4942 and n<=1024**3,"Нужен встроенный буфер GLB до 1 ГБ")
        blob=f.read(n)
    def accessor(i):
        a=data["accessors"][i]
        bv=data["bufferViews"][a["bufferView"]] if "bufferView" in a else {}
        check(not bv.get("buffer",0) and a["count"]<=5000000,"Слишком большой или внешний буфер")
        if "sparse" not in a and bv:
            dtype={5120:"i1",5121:"u1",5122:"<i2",5123:"<u2",5125:"<u4",5126:"<f4"}[a["componentType"]]
            width={"SCALAR":1,"VEC2":2,"VEC3":3,"VEC4":4,"MAT4":16}[a["type"]]
            step=np.dtype(dtype).itemsize
            v=np.ndarray((a["count"],width),dtype,blob,bv.get("byteOffset",0)+a.get("byteOffset",0),
                         (bv.get("byteStride",width*step),step))
        else:
            v=np.asarray(read_accessor(data,blob,i)[0])
        if a.get("normalized"):
            v=np.maximum(-1,v/{5120:127,5121:255,5122:32767,5123:65535}[a["componentType"]])
        check(np.isfinite(v).all(),"Некорректные числа в модели")
        return v

    progress("Извлекаю текстуры и материалы")
    textures=[]
    images={}
    def texture(ref):
        if ref is None:
            return -1
        index=data["textures"][ref["index"]]["source"]
        if index in images:
            return images[index]
        image=data["images"][index]
        check("bufferView" in image,"Сохраните текстуры внутри GLB")
        view=data["bufferViews"][image["bufferView"]]
        off=view.get("byteOffset",0)
        im=Image.open(io.BytesIO(blob[off:off+view["byteLength"]]))
        check(im.width*im.height<=67108864 and len(textures)<32,"Превышен лимит текстур")
        edge=1024 if len(textures)<12 else 512
        im.thumbnail((edge,edge),Image.Resampling.LANCZOS)
        name=f"tex{len(textures)}.webp"
        im.convert("RGBA").save(folder/name,"WEBP",quality=93)
        images[index]=len(textures)
        textures.append(name)
        return images[index]
    materials=[]
    for mat in data.get("materials",[])+[{}]:
        pbr=mat.get("pbrMetallicRoughness",{})
        name=mat.get("name","").lower()
        flags=sum(flag for token,flag in (("face",2),("hair",4),("weapon",8),("eyebrow",32)) if token in name)
        if "eye" in name and not flags&32:
            flags |= 16
        materials.append((texture(pbr.get("baseColorTexture")),texture(mat.get("normalTexture")),
                          pbr.get("baseColorFactor",[1]*4),pbr.get("roughnessFactor",.7),
                          pbr.get("metallicFactor",0),{"MASK":1,"BLEND":2}.get(mat.get("alphaMode"),0),flags,name))

    # Keep non-bone ancestors in the hierarchy. Skinned mesh indices are
    # remapped through each skin's own joint list, including unsorted rigs.
    nodes=data["nodes"]
    parent={c:i for i,node in enumerate(nodes) for c in node.get("children",[])}
    order=[i for i in range(len(nodes)) if i not in parent]
    for i in order:
        order.extend(nodes[i].get("children",[]))
        check(len(order)<=len(nodes),"Циклический граф узлов")
    check(len(set(order))==len(nodes) and len(nodes)<2048,"Некорректная иерархия или больше 2047 узлов")
    rank={node:i+1 for i,node in enumerate(order)}
    joints=[(-1,[0]*3,[0,0,0,1],[1]*3,IDENTITY,"Scene")]
    world=[np.eye(4)]
    for i in order:
        p=rank.get(parent.get(i),0)
        t,q,s=trs(nodes[i])
        world.append(world[p]@matrix(t,q,s))
        joints.append((p,t,q,s,IDENTITY,nodes[i].get("name",str(i))))
    skins=[]
    binds={}
    for skin in data.get("skins",[]):
        ids=[rank[i] for i in skin["joints"]]
        matrices=accessor(skin["inverseBindMatrices"]) if "inverseBindMatrices" in skin else [IDENTITY]*len(ids)
        for i,ibm in zip(ids,matrices,strict=True):
            check(i not in binds or np.allclose(binds[i],ibm),"Разные привязки общей кости")
            binds[i]=ibm
            p,t,q,s,_,name=joints[i]
            joints[i]=(p,t,q,s,ibm,name)
        skins.append(np.array(ids))
    skin_mats=np.array([m@np.reshape(joints[i][4],(4,4)).T for i,m in enumerate(world)])
    primitives,morphs,points=[],[],[]
    morph_ids={}
    dtype=np.dtype([("pos","<f4",3),("norm","<f4",3),("uv","<f4",2),("bones","<u2",4),
                    ("weights","u1",4),("color","u1",4)])
    for node_id in order:
        node=nodes[node_id]
        if "mesh" not in node:
            continue
        mesh=data["meshes"][node["mesh"]]
        for primitive in mesh["primitives"]:
            check(primitive.get("mode",4)==4,"Поддерживаются треугольники")
            attrs=primitive["attributes"]
            pos=accessor(attrs["POSITION"])
            count=len(pos)
            ix=accessor(primitive["indices"]).ravel() if "indices" in primitive else np.arange(count)
            check(count and len(ix)%3==0 and len(ix) and ix.max()<count and ix.min()>=0,"Ошибочные индексы сетки")
            verts=np.zeros(count,dtype)
            verts["pos"]=pos
            if "NORMAL" in attrs:
                verts["norm"]=accessor(attrs["NORMAL"])
            else:
                a,b,c=ix.reshape(-1,3).T
                normal=np.cross(pos[b]-pos[a],pos[c]-pos[a])
                for idx in (a,b,c):
                    np.add.at(verts["norm"],idx,normal)
                verts["norm"]/=np.maximum(np.linalg.norm(verts["norm"],axis=1,keepdims=True),1e-8)
            if "TEXCOORD_0" in attrs:
                verts["uv"]=accessor(attrs["TEXCOORD_0"])
            verts["color"]=255
            if "skin" in node and "JOINTS_0" in attrs:
                verts["bones"]=skins[node["skin"]][accessor(attrs["JOINTS_0"])]
                weights=accessor(attrs["WEIGHTS_0"]).astype(float)
                weights[weights.sum(1)<1e-7]=[1,0,0,0]
                weights/=weights.sum(axis=1,keepdims=True)
                packed=np.rint(weights*255).astype(int)
                packed[np.arange(count),weights.argmax(1)]+=255-packed.sum(1)
                verts["weights"]=packed
            else:
                verts["bones"][:,0]=rank[node_id]
                verts["weights"][:,0]=255
            projected=np.zeros_like(pos,dtype=float)
            for slot in range(4):
                m=skin_mats[verts["bones"][:,slot]]
                projected+=(np.einsum("ijk,ik->ij",m[:,:3,:3],pos)+m[:,:3,3])*verts["weights"][:,slot,None]/255
            mat=primitive.get("material",len(materials)-1)
            weapon="weapon" in mesh.get("name","").lower() or bool(materials[mat][6]&8)
            weapon=weapon_part(verts["bones"],verts["weights"],[j[-1] for j in joints],weapon)
            if not weapon:
                points.append(projected)
            targets=[]
            for target in primitive.get("targets",[]):
                dp=accessor(target["POSITION"]) if "POSITION" in target else np.zeros_like(pos)
                dn=accessor(target["NORMAL"]) if "NORMAL" in target else np.zeros_like(pos)
                targets.append(np.column_stack([dp,dn]))
            # Split large primitives at triangle boundaries for GLES ushort indices.
            for start in range(0,len(ix),65535):
                ids,local=np.unique(ix[start:start+65535],return_inverse=True)
                pid=len(primitives)
                primitives.append((mat,int(weapon),len(ids),verts[ids].tobytes(),local.tolist()))
                for ti,delta in enumerate(targets):
                    values=delta[ids]
                    active=np.flatnonzero(np.any(abs(values)>1e-6,axis=1))
                    if not len(active):
                        continue
                    morph_ids.setdefault(node_id,[]).append((len(morphs),ti))
                    morphs.append((pid,str(ti),[(int(j),*values[j]) for j in active]))
    check(points and len(primitives)<=512 and sum(p[2] for p in primitives)<=600000,"Нет сеток или слишком сложная модель")
    pts=np.concatenate(points)
    lo,hi=pts.min(0),pts.max(0)
    size=1.58/max(hi[1]-lo[1],.001)
    center=np.array([(lo[0]+hi[0])/2,lo[1],(lo[2]+hi[2])/2])
    joints[0]=(-1,-center*size,[0,0,0,1],[size]*3,IDENTITY,"Scene")
    check(len(morphs)<=2048 and len(materials)<=256,"Слишком много материалов или морфов")
    progress("Собираю движения и мимику")
    animations={}
    for i,a in enumerate(data.get("animations",[])):
        name=a.get("name") or f"Motion {i+1}"
        if name in animations:
            name+=f" {i+1}"
        animations[name]=a
    groups={}
    for name,a in animations.items():
        base=re.sub(r"_Face(?:_\d+)?$","",name)
        groups.setdefault(base if base in animations else name,[]).append(a)
    if raw_dir and data.get("skins"):
        for name in sorted(raw_dir):
            if name:
                groups.setdefault(name, [])
    if not groups:
        groups["Rest"]=[]
    clips=[]
    # Optional sampled tracks from a matching local OpenZenless export.
    for name,group in groups.items():
        progress(f"Движения · {len(clips)+1} из {len(groups)} · {name}")
        samplers=[(a["samplers"][c["sampler"]],c["target"]) for a in group for c in a["channels"]]
        raw=None
        if raw_dir and name in raw_dir and data.get("skins"):
            from animation_tracks import read_clip
            skin=data["skins"][0]
            ids=[rank[i] for i in skin["joints"]]
            local={joint:index for index,joint in enumerate(ids)}
            bones=[(local.get(joints[j][0],-1),joints[j][-1]) for j in ids]
            if all(p<i for i,(p,_) in enumerate(bones)):
                try:
                    raw=read_clip(raw_dir[name],bones)
                except (ValueError, AssertionError, IndexError, TypeError, OSError):
                    progress(f"Не удалось прочитать {name}.anim, использую данные GLB")
            if not raw and not group:
                continue
        start=min((accessor(s["input"])[0,0] for s,_ in samplers),default=0.)
        end=max((accessor(s["input"])[-1,0] for s,_ in samplers),default=1.)
        duration=float(raw["frames"])/60 if raw else max(1/60,float(end-start))
        check(0<duration<=600 and len(name)<=128,"Неверная длина клипа или имени")
        grid=np.linspace(start,start+duration,round(duration*60)+1)
        loop=bool(raw["loop"]) if raw else "loop" in name.lower()
        channels=[]
        def append(index,code,v):
            v=np.array(v,dtype=float,copy=True)
            check(np.isfinite(v).all(),"Неверная дорожка "+name)
            if code==1:
                v[1:]*=np.cumprod(np.where((v[1:]*v[:-1]).sum(1)<0,-1,1))[:,None]
            if loop and len(v)>2:
                target=v[0]
                if code==1 and target@v[-1]<0:
                    target=-target
                n=min(len(v)//3,10)
                ramp=np.linspace(0,1,n+1).reshape((-1,)+(1,)*(v.ndim-1))
                v[-n-1:]+=ramp*ramp*(3-2*ramp)*(target-v[-1])
            if code==1:
                v/=np.maximum(np.linalg.norm(v,axis=1,keepdims=True),1e-10)
                v=np.rint(v*32767).astype("<i2")
            else:
                v=v.astype("<f4")
            if np.all(v==v[0]):
                v=v[:1]
            channels.append((index,code,len(v),v.tobytes()))
        if raw:
            # Keep the converted root for in-place motion. Raw child channels
            # restore weapon grips and scale curves omitted by Blender.
            for ji,joint in enumerate(ids):
                for code,letter in enumerate("trs"):
                    v=raw.get(letter+str(ji))
                    if v is None or (ji==0 and group) or "Wpn_Tape" in joints[joint][-1]:
                        continue
                    if code==0 and "Wpn" not in joints[joint][-1] and abs(v-joints[joint][1]).max()>.5:
                        continue
                    append(joint,code,v)
        for s,target in samplers:
            if "node" not in target:
                continue
            node=target["node"]
            path=target["path"]
            if raw and path!="weights" and rank[node] in local and local[rank[node]]!=0:
                continue
            value=sample(accessor(s["input"]).ravel(),accessor(s["output"]),grid,
                         s.get("interpolation","LINEAR"),path=="rotation")
            if path=="weights":
                for mi,ti in morph_ids.get(node,[]):
                    if np.any(value[:,ti]):
                        append(mi,3,value[:,ti])
            else:
                append(rank[node],{"translation":0,"rotation":1,"scale":2}[path],value)
        equipped=not raw or not any("Wpn_01" in joints[i][-1] for i in ids) or any("Wpn_01" in joints[i][-1] and "t"+str(k) in raw for k,i in enumerate(ids))
        clips.append((name,duration,int(loop)|(2 if equipped else 0),channels))
    clips.sort(key=lambda c: (c[0] not in ("Idle_Loop","MC_Idle_Loop"),"idle" not in c[0].lower()))
    check(clips,"Нет совместимых дорожек AnimationClip")
    check(len(clips)<=512,"Допустимо до 512 клипов")
    write_model(folder/"model.kswm",joints,materials,primitives,textures,morphs,clips,version=4)
    check((folder/"model.kswm").stat().st_size<=128*1024**2,"Модель превышает 128 МиБ")
    return [a[0] for a in clips],textures
