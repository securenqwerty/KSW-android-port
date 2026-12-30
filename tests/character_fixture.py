"""Create an original, textureless two-clip robot with a non-Pheony hierarchy."""
import json
import struct
import sys
from zipfile import ZipFile

blob = bytearray()
data = dict(asset={"version":"2.0"},scene=0,scenes=[{"nodes":[0]}],nodes=[],materials=[],
            meshes=[],animations=[],accessors=[],bufferViews=[])


def array(values, kind, fmt="f"):
    blob.extend(bytes(-len(blob)%4))
    buf=struct.pack("<"+fmt*len(values),*values)
    i=len(data["accessors"])
    data["bufferViews"].append(dict(buffer=0,byteOffset=len(blob),byteLength=len(buf)))
    data["accessors"].append(dict(bufferView=i,componentType=5126 if fmt=="f" else 5123,
                                  count=len(values)//{"SCALAR":1,"VEC3":3,"VEC4":4}[kind],type=kind))
    blob.extend(buf)
    return i


corners=array([v for k in range(8) for v in ((k&1)-.5,((k>>1)&1)-.5,((k>>2)&1)-.5)],"VEC3")
indices=array([0,2,3,0,3,1,4,5,7,4,7,6,0,1,5,0,5,4,1,3,7,1,7,5,2,6,7,2,7,3,0,4,6,0,6,2],"SCALAR","H")
for i,col in enumerate(([.03,.08,.15,1],[.20,.88,.75,1],[1,.60,.16,1],[.78,.95,1,1])):
    data["materials"].append({"pbrMetallicRoughness":{"baseColorFactor":col}})
    data["meshes"].append({"primitives":[dict(attributes={"POSITION":corners},indices=indices,material=i)]})
nodes=data["nodes"]
nodes.extend([dict(name="Base",children=[1]),dict(name="Head",translation=[0,1.25,0],children=[])])
def part(parent,mat,t,s):
    nodes[parent]["children"].append(len(nodes))
    nodes.append(dict(mesh=mat,translation=t,scale=s))
part(0,1,[0,.69,0],[.59,.57,.36])
part(0,0,[0,.72,.19],[.32,.20,.04])
part(0,2,[0,.72,.22],[.18,.05,.03])
part(1,1,[0,0,0],[.82,.51,.48])
part(1,0,[0,0,.25],[.70,.37,.04])
part(1,0,[0,.34,0],[.04,.20,.04])
part(1,2,[0,.46,0],[.12,.12,.12])
for side in (-1,1):
    part(1,3,[side*.16,0,.28],[.07,.16,.02])
    part(1,2,[side*.45,0,0],[.09,.22,.22])
    part(0,0,[side*.16,.24,0],[.16,.33,.18])
    part(0,2,[side*.16,.08,.06],[.25,.16,.31])
    part(0,0,[side*.40,.72,0],[.14,.42,.17])
    part(0,2,[side*.40,.46,0],[.19,.15,.21])
times=array([0,.5,1,1.5,2],"SCALAR")
for i,name in enumerate(["Idle_Loop","Look_Loop"]):
    keys=array([v for n in [0,1,0,-1,0] for v in [0,n*.20*i,n*.10*(1-i),1]],"VEC4")
    data["animations"].append(dict(name=name,samplers=[dict(input=times,output=keys)],
                                    channels=[dict(sampler=0,target=dict(node=1,path="rotation"))]))
data["buffers"]=[dict(byteLength=len(blob))]
doc=json.dumps(data).encode()
doc+=b" "*(-len(doc)%4)
glb=struct.pack("<4s4I",b"glTF",2,len(doc)+len(blob)+28,len(doc),0x4e4f534a)+doc+struct.pack("<II",len(blob),0x4e4942)+blob
with ZipFile(sys.argv[1],"w") as archive:
    archive.writestr("Characters/Mint.glb",glb)
