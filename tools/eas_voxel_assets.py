"""Bake native blockstate/JSON geometry into textured OBJ faces for EAS schematic assemblies."""
from __future__ import annotations
import copy
import io
import json
import math
import zipfile
from pathlib import Path
import numpy as np
from PIL import Image

FACE = {
 'east':[(1,0,0),(1,1,0),(1,1,1),(1,0,1)],
 'west':[(0,0,1),(0,1,1),(0,1,0),(0,0,0)],
 'up':[(0,1,1),(1,1,1),(1,1,0),(0,1,0)],
 'down':[(0,0,0),(1,0,0),(1,0,1),(0,0,1)],
 'south':[(1,0,1),(1,1,1),(0,1,1),(0,0,1)],
 'north':[(0,0,0),(0,1,0),(1,1,0),(1,0,0)]
}
NORMAL={'east':(1,0,0),'west':(-1,0,0),'up':(0,1,0),'down':(0,-1,0),'south':(0,0,1),'north':(0,0,-1)}

def rotation(axis,degrees):
    angle=math.radians(degrees);c=math.cos(angle);s=math.sin(angle)
    if axis=='x':return np.array([[1,0,0],[0,c,-s],[0,s,c]])
    if axis=='y':return np.array([[c,0,s],[0,1,0],[-s,0,c]])
    return np.array([[c,-s,0],[s,c,0],[0,0,1]])

def default_uv(face,lo,hi):
    x,y,z=lo;X,Y,Z=hi
    return {'down':[x,16-Z,X,16-z],'up':[x,z,X,Z],
            'north':[16-X,16-Y,16-x,16-y],'south':[x,16-Y,X,16-y],
            'west':[z,16-Y,Z,16-y],'east':[16-Z,16-Y,16-z,16-y]}[face]

def matches(condition,props):
    if not condition:return True
    if 'OR' in condition:return any(matches(q,props) for q in condition['OR'])
    if 'AND' in condition:return all(matches(q,props) for q in condition['AND'])
    return all(str(props.get(k,'false')).lower() in str(v).split('|') for k,v in condition.items())

class Assets:
    """Resolve parent elements before child textures, including static GTCEu machine variants."""
    def __init__(self,instance):
        self.files={};self.archives=[];self.json_cache={};self.model_cache={};self.tiles={}
        self.audit_models=set();self.audit_textures=set()
        jars=[instance/'1.21.1-NeoForge_21.1.231.jar',*sorted((instance/'mods').glob('*.jar'))]
        for jar in jars:
            archive=zipfile.ZipFile(jar);self.archives.append(archive)
            for name in archive.namelist():
                if name.startswith('assets/'):self.files.setdefault(name,archive)

    def document(self,namespace,path):
        resource=f'assets/{namespace}/{path}.json'
        if resource not in self.json_cache:
            archive=self.files.get(resource)
            if archive is None:raise FileNotFoundError(resource)
            self.json_cache[resource]=json.loads(archive.read(resource))
        return copy.deepcopy(self.json_cache[resource])

    def model(self,identifier,props,chain=()):
        if ':' not in identifier:identifier='minecraft:'+identifier
        key=identifier,tuple(sorted(props.items()))
        if key in self.model_cache:return copy.deepcopy(self.model_cache[key])
        if identifier in chain:raise ValueError('Model inheritance loop '+identifier)
        ns,path=identifier.split(':',1)
        document=self.document(ns,'models/'+path)
        self.audit_models.add(identifier)
        # Custom machine models contain their actual authored elements in an inline static variant.
        if document.get('loader')=='gtceu:machine':
            variants=document.get('variants',{})
            selected=None
            for when,value in variants.items():
                needed={} if not when else dict(q.split('=',1) for q in when.split(','))
                if matches(needed,props):
                    selected=value['model'];break
            if selected is None:raise ValueError('No GTCEu static variant '+identifier)
            document=selected
        result={'textures':{},'elements':[]}
        if document.get('parent'):
            parent=document['parent']
            if ':' not in parent:parent='minecraft:'+parent
            result=self.model(parent,props,chain+(identifier,))
        result['textures'].update(document.get('textures',{}))
        if 'elements' in document:result['elements']=copy.deepcopy(document['elements'])
        self.model_cache[key]=copy.deepcopy(result)
        return result

    def selections(self,state,nbt):
        ns,name=state['Name'].split(':',1)
        props={k:str(v) for k,v in state.get('Properties',{}).items()}
        for k in ('active','hpca_part_damaged'):
            props.setdefault(k,'false')
        document=self.document(ns,'blockstates/'+name)
        result=[]
        if 'variants' in document:
            candidates=[]
            for when,choices in document['variants'].items():
                needed={} if not when else dict(q.split('=',1) for q in when.split(','))
                if matches(needed,props):
                    choice=choices[0] if isinstance(choices,list) else choices
                    candidates.append((len(needed),choice))
            if not candidates:raise ValueError('No blockstate variant '+state['Name'])
            result=[max(candidates,key=lambda item:item[0])[1]]
        elif 'multipart' in document:
            for part in document['multipart']:
                if matches(part.get('when',{}),props):
                    choice=part['apply'];result.append(choice[0] if isinstance(choice,list) else choice)
        else:raise ValueError('Unsupported blockstate '+state['Name'])
        if not result:raise ValueError('Empty blockstate '+state['Name'])
        return props,result

    def texture(self,identifier,refs):
        seen=set()
        while identifier.startswith('#'):
            name=identifier[1:]
            if name in seen or name not in refs:raise ValueError('Unresolved texture '+identifier)
            seen.add(name);identifier=refs[name]
        if ':' not in identifier:identifier='minecraft:'+identifier
        if identifier not in self.tiles:
            ns,path=identifier.split(':',1);resource=f'assets/{ns}/textures/{path}.png'
            archive=self.files.get(resource)
            if archive is None:raise FileNotFoundError(resource)
            image=Image.open(io.BytesIO(archive.read(resource))).convert('RGBA')
            # Select frame zero of animated block atlases instead of compressing the whole strip.
            if resource+'.mcmeta' in self.files and image.height>image.width:
                meta=json.loads(self.files[resource+'.mcmeta'].read(resource+'.mcmeta')).get('animation',{})
                edge=meta.get('height',image.width)
                frames=meta.get('frames',[0]);first=frames[0] if frames else 0
                first=first.get('index',0) if isinstance(first,dict) else first
                image=image.crop((0,first*edge,image.width,first*edge+edge))
            self.tiles[identifier]=image
        self.audit_textures.add(identifier)
        return identifier,self.tiles[identifier]

    def block_faces(self,pos,state,nbt):
        props,selections=self.selections(state,nbt)
        faces=[]
        for selected in selections:
            model=self.model(selected['model'],props)
            transform=(rotation('y',-selected.get('y',0)) @ rotation('x',-selected.get('x',0))
                       @ rotation('z',-selected.get('gtceu:z',selected.get('z',0))))
            for element in model['elements']:
                lo=np.array(element['from'],float);hi=np.array(element['to'],float)
                for direction,definition in element.get('faces',{}).items():
                    points=lo+np.array(FACE[direction],float)*(hi-lo)
                    if 'rotation' in element:
                        r=element['rotation'];origin=np.array(r['origin'],float)
                        points-=origin
                        if r.get('rescale'):
                            axis='xyz'.index(r['axis']);factor=1/math.cos(math.radians(r['angle']))
                            factors=np.full(3,factor);factors[axis]=1;points*=factors
                        points=points@rotation(r['axis'],r['angle']).T+origin
                    points=((points-8)@transform.T+8)/16+np.array(pos)
                    normal=np.cross(points[1]-points[0],points[2]-points[0])
                    if np.linalg.norm(normal)<1e-10:continue
                    normal/=np.linalg.norm(normal)
                    uv=definition.get('uv',default_uv(direction,lo,hi));u,v,U,V=uv
                    if direction in ('up','down'):
                        coords=np.array([[u,V],[U,V],[U,v],[u,v]],float)
                    else:
                        coords=np.array([[u,V],[u,v],[U,v],[U,V]],float)
                    coords=np.roll(coords,definition.get('rotation',0)//90,axis=0)
                    texture,tile=self.texture(definition['texture'],model['textures'])
                    if tile.getchannel('A').getextrema()[1]==0:continue
                    emissive=(not element.get('shade',True) or element.get('neoforge_data',{}).get('block_light',0)>=15
                              or state['Name'].endswith('light_blue_lamp') and props.get('lit')=='true')
                    cull=definition.get('cullface')
                    world_cull=None
                    if cull:
                        axis=transform@np.array(NORMAL[cull],float)
                        if np.max(np.abs(axis-np.round(axis)))<1e-6:world_cull=tuple(np.round(axis).astype(int))
                    faces.append(dict(points=points,uv=coords,texture=texture,emissive=emissive,
                                      cull=world_cull,source=tuple(pos),state=state['Name']))
        if not faces:raise ValueError('No visual model faces for '+state['Name'])
        return faces

def remove_internal_faces(faces,part):
    """Only cull within one rigid component, preserving every moving-component joint surface."""
    full=set()
    for pos,state in part.items():
        name=state['Name']
        if name.startswith('railways:') or name in ('mekanism:superheating_element','gtceu:light_blue_lamp'):
            full.add(pos)
    result=[]
    for face in faces:
        cull=face['cull']
        if cull and tuple(a+b for a,b in zip(face['source'],cull)) in full:continue
        result.append(face)
    return result

def write_mesh(folder,name,faces,assets):
    folder.mkdir(parents=True,exist_ok=True)
    textures=list(dict.fromkeys(face['texture'] for face in faces))
    edge=max(max(assets.tiles[t].size) for t in textures)
    columns=min(8,max(1,len(textures)));pitch=edge+4;rows=math.ceil(len(textures)/columns)
    atlas=Image.new('RGBA',(columns*pitch,rows*pitch),(0,0,0,0))
    origins={}
    for i,texture in enumerate(textures):
        x=(i%columns)*pitch+2;y=(i//columns)*pitch+2
        tile=assets.tiles[texture].resize((edge,edge),Image.Resampling.NEAREST)
        atlas.alpha_composite(tile,(x,y));origins[texture]=(x,y)
        # Extruded edge texels avoid dark seams under bilinear mip filtering.
        atlas.paste(tile.crop((0,0,1,edge)).resize((2,edge)),(x-2,y))
        atlas.paste(tile.crop((edge-1,0,edge,edge)).resize((2,edge)),(x+edge,y))
        atlas.paste(tile.crop((0,0,edge,1)).resize((edge,2)),(x,y-2))
        atlas.paste(tile.crop((0,edge-1,edge,edge)).resize((edge,2)),(x,y+edge))
    atlas.save(folder/(name+'.png'))
    mtl=f'newmtl atlas\nKa 1 1 1\nKd 1 1 1\nmap_Kd {name}.png\n\nnewmtl atlas_emissive\n# aeroie_emissive true\nKa 1 1 1\nKd 1 1 1\nmap_Kd {name}.png\n'
    (folder/(name+'.mtl')).write_text(mtl,encoding='utf-8')
    lines=[f'# EAS block-model bake: 1 block = 1 OBJ unit.\nmtllib {name}.mtl\no {name}\n']
    records=[]
    for i,face in enumerate(faces):
        points=face['points'];uv=face['uv'];tx,ty=origins[face['texture']]
        atlas_uv=uv/16*edge+[tx,ty]
        for x,y,z in points:lines.append(f'v {x:.8f} {y:.8f} {z:.8f}\n')
        for u,v in atlas_uv:lines.append(f'vt {u/atlas.width:.9f} {1-v/atlas.height:.9f}\n')
        n=np.cross(points[1]-points[0],points[2]-points[0]);n/=np.linalg.norm(n)
        for _ in range(4):lines.append(f'vn {n[0]:.8f} {n[1]:.8f} {n[2]:.8f}\n')
        lines.append('usemtl '+('atlas_emissive' if face['emissive'] else 'atlas')+'\n')
        ids=[i*4+j+1 for j in range(4)]
        lines.append('f '+' '.join(f'{j}/{j}/{j}' for j in ids)+'\n')
        records.append(dict(points=points.copy(),uv=atlas_uv.copy(),emissive=face['emissive']))
    (folder/(name+'.obj')).write_text(''.join(lines),encoding='utf-8')
    return atlas,records

