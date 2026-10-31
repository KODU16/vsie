"""Offline face audit and reference geometry helpers; never loads Minecraft."""
import json
import math
import sys
from collections import defaultdict
from pathlib import Path
import numpy as np

FACES = {'north':[0,1,3,2], 'south':[4,6,7,5], 'west':[0,2,6,4],
         'east':[1,5,7,3], 'down':[0,4,5,1], 'up':[2,3,7,6]}
BITS = np.array([(0,0,0),(1,0,0),(0,1,0),(1,1,0),(0,0,1),(1,0,1),(0,1,1),(1,1,1)])

def rotation(degrees):
    x,y,z = np.radians(degrees)
    sx,sy,sz = np.sin([x,y,z]); cx,cy,cz = np.cos([x,y,z])
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]]) @ np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]]) @ np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])

def vertices(cube, bone, bones):
    # Match Blockbench Bedrock import: X reflection and inverse X/Y Euler signs.
    origin = np.array(cube['origin'],dtype=float); size=np.array(cube['size'],dtype=float)
    origin[0] = -origin[0]-size[0]
    inflate=cube.get('inflate',bone.get('inflate',0))
    points=origin-inflate+BITS*(size+2*inflate)
    for obj in [cube]+ancestors(bone,bones):
        pivot=np.array(obj.get('pivot',[0,0,0]),dtype=float); pivot[0]*=-1
        angles=np.array(obj.get('rotation',[0,0,0]),dtype=float); angles[:2]*=-1
        points=(points-pivot) @ rotation(angles).T+pivot
    return points

def ancestors(bone,bones):
    result=[]
    while bone:
        result.append(bone); bone=bones.get(bone.get('parent'))
    return result

def face_records(model):
    bones={b['name']:b for b in model['bones']}; records=[]
    for bone in model['bones']:
        for index,cube in enumerate(bone.get('cubes',[])):
            points=vertices(cube,bone,bones)
            for face,indices in FACES.items():
                if face not in cube.get('uv',{}): continue
                polygon=points[indices]
                normal=np.cross(polygon[1]-polygon[0],polygon[2]-polygon[0]); length=np.linalg.norm(normal)
                if length<1e-8: continue
                normal/=length
                if normal[np.argmax(np.abs(normal))]<0: normal=-normal
                distance=float(normal @ polygon[0])
                records.append(dict(bone=bone['name'],index=index,face=face,points=polygon,
                    normal=normal,distance=distance,uv=cube['uv'][face]))
    return records

def area(poly):
    if len(poly)<3: return 0
    return abs(sum(np.cross(poly[(i+1)%len(poly)],poly[i]) for i in range(len(poly)))/2)

def intersection(a,b):
    # Convex clipping catches rotated rim overlaps as well as axis-aligned panel overlaps.
    signed=sum(np.cross(b[(i+1)%len(b)],b[i]) for i in range(len(b)))
    if signed>0: b=b[::-1]
    output=list(a)
    for i in range(len(b)):
        p,q=b[i],b[(i+1)%len(b)]; edge=q-p; source=output; output=[]
        if not source: break
        for j,end in enumerate(source):
            start=source[j-1]; ds=float(np.cross(edge,start-p)); de=float(np.cross(edge,end-p))
            inside_s=ds>=-1e-7; inside_e=de>=-1e-7
            if inside_s!=inside_e: output.append(start+(end-start)*ds/(ds-de))
            if inside_e: output.append(end)
    return area(output)

def audit(model):
    buckets=defaultdict(list); hits=[]
    for record in face_records(model):
        key=tuple(np.round(record['normal'],5))+(round(record['distance'],5),)
        buckets[key].append(record)
    for records in buckets.values():
        for i,a in enumerate(records):
            axis=int(np.argmax(np.abs(a['normal'])))
            for b in records[:i]:
                if not (a['bone'].startswith('vehicle_') or b['bone'].startswith('vehicle_')): continue
                if a['bone']==b['bone'] and a['index']==b['index']: continue
                overlap=intersection(np.delete(a['points'],axis,1),np.delete(b['points'],axis,1))
                if overlap>1e-4: hits.append((a['bone'],a['index'],a['face'],b['bone'],b['index'],b['face'],round(overlap,5)))
    return hits

if __name__=='__main__':
    model=json.loads(Path(sys.argv[1]).read_text(encoding='utf-8'))['minecraft:geometry'][0]
    hits=audit(model)
    print(json.dumps({'overlappingCoplanarFaces':len(hits),'examples':hits[:30]},indent=2))
