"""Build the four EAS custom turrets from real block models, audit offline, then install on request."""
from __future__ import annotations
import argparse
import collections
import copy
import hashlib
import json
import math
from pathlib import Path
import shutil
import sys
import time
import uuid
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from eas_voxel_assets import Assets,remove_internal_faces,rotation,write_mesh

PROJECT=Path(__file__).resolve().parents[1]
EBL=PROJECT.parents[1]/'EBL'
INSTANCE=EBL/'.minecraft/versions/1.21.1-NeoForge_21.1.231'
sys.path.insert(0,str(EBL/'_xir_work'))
import nbtlib
from render_builtin_geckolib_reference import render
OUT=PROJECT/'output/eas_custom_turrets_2026-12-04'
STAGE=OUT/'final_assets_clean'
FONT='C:/Windows/Fonts/msyh.ttc'
PART_GROUP={'base':'root','housing':'turret'}
DESIGNS=[
 dict(id='eas_small_cannon',name='EAS 小型双管炮',weapon='projectile',base_y=1,
      anchor=[2.5,.5,4.5],yaw=[2.5,1.5,4.5],pitch=[2.5,3.5,7.5],
      rear=[[1.5,3.5,7.5],[3.5,3.5,7.5]],muzzles=[[1.5,3.5,12.02],[3.5,3.5,12.02]],
      cooldown=40,interval=10,scale=.72,radius=.14,shell='eas_shell_small'),
 dict(id='eas_medium_4cannon',name='EAS 中型四联炮',weapon='projectile',base_y=1,
      anchor=[3.5,.5,4.5],yaw=[3.5,1.5,4.5],pitch=[3.5,3.5,5.5],
      rear=[[2.5,2.5,5.5],[4.5,2.5,5.5],[2.5,4.5,5.5],[4.5,4.5,5.5]],
      muzzles=[[2.5,2.5,11.02],[4.5,2.5,11.02],[2.5,4.5,11.02],[4.5,4.5,11.02]],
      cooldown=80,interval=5,scale=1.22,radius=.32,shell='eas_shell_medium'),
 dict(id='eas_small_laser_cannon',name='EAS 小型激光炮',weapon='energy',base_y=1,
      anchor=[2.5,.5,4.5],yaw=[2.5,1.5,4.5],pitch=[2.5,3.5,7.5],
      rear=[[2.5,3.5,7.5]],muzzles=[[2.5,3.5,13.02]],
      cooldown=40,interval=1,scale=.72,radius=.14),
 dict(id='eas_medium_laser_cannon',name='EAS 中型激光炮',weapon='energy',base_y=1,
      anchor=[5.5,.5,6.5],yaw=[5.5,1.5,6.5],pitch=[5.5,4.5,10.5],
      rear=[[5.5,4.5,10.5]],muzzles=[[5.5,4.5,16.52]],
      cooldown=80,interval=1,scale=1.22,radius=.32)
]

def signed(argb):return argb if argb<2**31 else argb-2**32
def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def bone(name,parent='',model='',pivot=(0,0,0),fx=''):
    return dict(id=name,parent=parent,model=model,texture='',position=[0,0,0],pivot=list(pivot),
                rotation=[0,0,0],scale=[1,1,1],pointFx=dict(fx=fx,scale=1,rotation=[0,0,0]))

def read_structure(path):
    root,_=nbtlib.load(str(path));palette=root['palette']
    assert not root['entities']
    blocks={tuple(block['pos']):dict(state=palette[block['state']],nbt=block.get('nbt',{}))
            for block in root['blocks'] if palette[block['state']]['Name']!='minecraft:air'}
    return root,blocks

def partition(design,blocks):
    """Cut at the actual receiver/barrel root; leave rear heat sinks and the bearing on their proper groups."""
    groups={'base':{},'housing':{}}
    for i in range(len(design['rear'])):groups['barrel_'+str(i+1)]={}
    for pos,data in blocks.items():
        x,y,z=pos;name=data['state']['Name'];part='housing'
        if y<design['base_y']:part='base'
        elif design['weapon']=='projectile' and ('cannon_barrel' in name or 'cannon_chamber' in name):
            distances=[(x+.5-p[0])**2+(y+.5-p[1])**2 for p in design['rear']]
            index=int(np.argmin(distances))
            assert distances[index]<1e-8,(design['id'],pos)
            part='barrel_'+str(index+1)
        elif design['id']=='eas_small_laser_cannon' and z>=7:
            part='barrel_1'
        elif design['id']=='eas_medium_laser_cannon' and z>=10 and y>=3:
            part='barrel_1'
        groups[part][pos]=data
    assert sum(len(q) for q in groups.values())==len(blocks)
    assert all(groups.values())
    for i,rear in enumerate(design['rear'],1):
        group=groups['barrel_'+str(i)]
        first=min(p[2] for p in group)
        assert abs(first+.5-rear[2])<1e-8,(design['id'],first,rear)
    assert np.allclose(np.mean(design['rear'],axis=0),design['pitch'])
    return groups

def make_shell(name):
    """Author a closed cyan-accented round along local -Z, matching CustomProjectileRenderer's forward axis."""
    folder=STAGE/'AeroIE_custom/decoration/eas_ordnance'/name
    folder.mkdir(parents=True,exist_ok=True)
    texture=Image.new('RGBA',(64,16));d=ImageDraw.Draw(texture)
    colors=[(58,72,89),(82,164,199),(145,222,252),(228,248,255)]
    for i,color in enumerate(colors):
        d.rectangle((i*16,0,i*16+15,15),fill=color+(255,))
        d.line((i*16,2,i*16+15,2),fill=(239,249,255,255))
    texture.save(folder/(name+'.png'))
    (folder/(name+'.mtl')).write_text('newmtl shell\nKd 1 1 1\nmap_Kd '+name+'.png\n\nnewmtl glow\n# aeroie_emissive true\nKd 1 1 1\nmap_Kd '+name+'.png\n',encoding='utf-8')
    rings=[(.5,.14,0),(.35,.2,0),(-.28,.2,1),(-.5,.13,2),(-.65,.025,3)]
    vertices=[];faces=[]
    for z,radius,color in rings:
        for j in range(8):
            a=2*math.pi*j/8
            vertices.append([radius*math.cos(a),radius*math.sin(a),z])
    for i in range(4):
        for j in range(8):
            a=i*8+j;b=i*8+(j+1)%8;c=(i+1)*8+(j+1)%8;e=(i+1)*8+j
            faces.append(([a,e,c,b],rings[i][2]))
    # Flat end caps close both the base and the tiny nose ring.
    vertices.extend([[0,0,rings[0][0]],[0,0,rings[-1][0]]])
    for j in range(8):
        faces.append(([40,j,(j+1)%8],0))
        faces.append(([41,32+(j+1)%8,32+j],3))
    lines=[f'mtllib {name}.mtl\no {name}\n']
    records=[]
    for i,(indices,color) in enumerate(faces):
        points=[vertices[k] for k in indices]
        if len(points)==3:points.append(points[-1])
        uv=np.array([[color*16+1,15],[color*16+15,15],[color*16+15,1],[color*16+1,1]],float)
        for x,y,z in points:lines.append(f'v {x:.8f} {y:.8f} {z:.8f}\n')
        for u,v in uv:lines.append(f'vt {u/64:.8f} {1-v/16:.8f}\n')
        lines.append('usemtl '+('glow' if color>=2 else 'shell')+'\n')
        ids=[i*4+j+1 for j in range(4)]
        lines.append('f '+' '.join(f'{j}/{j}' for j in ids)+'\n')
        records.append(dict(points=np.array(points),uv=uv))
    (folder/(name+'.obj')).write_text(''.join(lines),encoding='utf-8')
    image,_=render(records,np.array(texture),texture.size,(.8,.6,-1),size=650)
    image.save(OUT/(name+'_preview.png'))
    return 'eas_ordnance/'+name+'/'+name+'.obj'

def config_for(design,paths,shell):
    small='small' in design['id'];energy=design['weapon']=='energy'
    fxbase='eas_custom/'+design['id']
    bones=[bone('root',pivot=design['anchor']),bone('turret','root',pivot=design['yaw']),
           bone('cannon','turret',pivot=design['pitch']),bone('long_cannon','cannon')]
    for part,model in paths.items():
        bones.append(bone(part+'_mesh',PART_GROUP.get(part,'long_cannon'),model=model))
    for i,muzzle in enumerate(design['muzzles'],1):
        bones.append(bone('firepoint'+str(i),'long_cannon',pivot=muzzle,fx=fxbase+'_muzzle'))
    projectile=dict(source='default',resourceType='decoration',name='',assetSource='obj',
                    geckoModel='',geckoTexture='',bones=[],offset=[0,0,0],rotation=[0,0,0])
    if not energy:
        projectile.update(source='obj',name='EAS 浅蓝炮弹',bones=[bone('shell',model=shell)])
    return dict(formatVersion=1,id=design['id'],componentId='aeroie_custom:'+str(uuid.uuid5(uuid.NAMESPACE_URL,'aeroie/eas/'+design['id'])),
       deviceType='turret',name=design['name'],description='Original EAS NBT block geometry, OBJ assembly at 1:1 scale.',
       assetSource='obj',geckoModel='',geckoTexture='',turretType='turret',placementOriginBone='',
       crafting=dict(iconPng='',iconName='',ingredients=[dict(item='minecraft:iron_ingot',count=1)]),
       hudShortName=('S-CAN' if small else 'M-CAN') if not energy else ('S-LAS' if small else 'M-LAS'),
       fireCooldownTicks=design['cooldown'],firepointIntervalTicks=design['interval'],
       rotationSpeedDegreesPerTick=3.5,weaponType=design['weapon'],firepointCount=len(design['muzzles']),
       flamepointCount=0,trailpointCount=0,fireSound='',workSound='',fireAnimation='',fireAnimationName='',
       energyPerTick=8 if small else 18,laserColor=signed(0xFF9EDDFF),laserRadius=design['radius'],
       ammoItemId='vsie:electro_magnet_shell',projectileScale=design['scale'],projectileDamage=16 if small else 25,
       projectileExplosionRadius=0,projectileBallisticsRevision=1,projectileLifetimeTicks=60,
       projectileSpeedBlocksPerSecond=800,projectilePenetrationSeconds=0,
       projectileFx=dict(fx=fxbase+'_trail' if not energy else '',scale=.65 if small else 1.1,rotation=[0,0,0]),
       projectileModel=projectile,bones=bones)

def write_fx(design):
    """Clone the installed light-blue preset and remove its hard-coded shader from projectile ribbons."""
    small='small' in design['id']
    original='eas_lb_muzzle.fx' if small else 'eas_lb_muzzle_heavy.fx'
    folder=STAGE/'AeroIE/fx/eas_custom';folder.mkdir(parents=True,exist_ok=True)
    target=folder/(design['id']+'_muzzle.fx')
    shutil.copy2(INSTANCE/'AeroIE/fx'/original,target)
    if design['weapon']=='projectile':
        trail,_=nbtlib.load(str(INSTANCE/'AeroIE/fx/eas_lb_trail.fx'))
        for obj in trail['fxData']['fxObjects']:
            payload=obj['data']['config']['renderer']['materials']['payload']
            payload[:]=[p for p in payload if p['material']['type']=='texture']
            assert payload
        nbtlib.save(trail,str(folder/(design['id']+'_trail.fx')),'gzip','')
    return target

def transform_point(point,design,pitch=0,yaw=0,gun=False):
    p=np.array(point,float)
    if gun:
        pivot=np.array(design['pitch'])
        p=(p-pivot)@rotation('x',-pitch).T+pivot
    center=np.array(design['yaw'])
    return (p-center)@rotation('y',yaw).T+center

def pose_records(parts,design,pitch=0,yaw=0):
    records=[]
    for part,faces in parts.items():
        for face in faces:
            q=dict(face);points=face['points']
            if part!='base':
                points=np.array([transform_point(p,design,pitch,yaw,part.startswith('barrel')) for p in points])
            q['points']=points
            records.append(q)
    return records

def audit_pose(design,definition):
    """Check the actual render/server transform convention at neutral, pitched and side-mounted poses."""
    rear=np.array(design['rear'])
    for pitch in [-30,0,15,45,70]:
        moved=np.array([transform_point(p,design,pitch,0,True) for p in rear])
        assert np.allclose(moved.mean(axis=0),design['pitch'])
        for i in range(len(rear)):
            for j in range(len(rear)):
                assert abs(np.linalg.norm(moved[i]-moved[j])-np.linalg.norm(rear[i]-rear[j]))<1e-8
        for muzzle in design['muzzles']:
            rotated=transform_point(muzzle,design,pitch,0,True)
            delta=rotated-transform_point(design['pitch'],design,pitch,0,True)
            assert abs(np.linalg.norm(delta)-np.linalg.norm(np.array(muzzle)-design['pitch']))<1e-8
    # Native mountPose is T(blockCenter) * Mount * T(-rootAnchor), with a neutral +PI turret turn.
    anchor=np.array(design['anchor'])
    mounts=[np.eye(3),rotation('z',180),rotation('z',90),rotation('z',-90),rotation('x',90),rotation('x',270)]
    corners=np.array([[x,y,z] for x in range(3) for y in range(2) for z in range(3)],float)
    for mount in mounts:
        placed=(corners-anchor)@mount.T+.5
        assert np.allclose(placed,np.round(placed)),placed
    for b in definition['bones']:
        assert b['scale']==[1,1,1]
    return dict(pitch_angles_degrees=[-30,0,15,45,70],rigid_rear_cluster=True,grid_aligned_mounts=6)

def audit_files(stage,definitions):
    """Validate exact relative paths and the OBJ/MTL/PNG references consumed by AeroIE."""
    files=[];total_faces=0
    for obj in stage.rglob('*.obj'):
        vertices=[];uvs=[];normals=[];faces=0
        for line in obj.read_text(encoding='utf-8').splitlines():
            fields=line.split()
            if not fields:continue
            if fields[0]=='v':vertices.append(list(map(float,fields[1:4])))
            elif fields[0]=='vt':uvs.append(list(map(float,fields[1:3])))
            elif fields[0]=='vn':normals.append(list(map(float,fields[1:4])))
            elif fields[0]=='mtllib':assert (obj.parent/fields[1]).is_file()
            elif fields[0]=='f':
                faces+=1
                assert len(fields) in (4,5)
                for field in fields[1:]:
                    ids=field.split('/')
                    assert 1<=int(ids[0])<=len(vertices)
                    assert 1<=int(ids[1])<=len(uvs)
                    if len(ids)>2:assert 1<=int(ids[2])<=len(normals)
        assert faces and np.isfinite(np.array(vertices)).all()
        for line in obj.with_suffix('.mtl').read_text().splitlines():
            if line.startswith('map_Kd '):assert (obj.parent/line.split(maxsplit=1)[1]).is_file()
        files.append(str(obj.relative_to(stage)));total_faces+=faces
    for definition in definitions:
        byid={b['id']:b for b in definition['bones']}
        assert len(byid)==len(definition['bones'])
        for identifier,parent in [('root',''),('turret','root'),('cannon','turret'),('long_cannon','cannon')]:
            assert byid[identifier]['parent']==parent and not byid[identifier]['model']
        assert -2**31<=definition['laserColor']<2**31
        for b in definition['bones']:
            if b['model']:assert (stage/'AeroIE_custom/turret'/b['model']).is_file()
            fx=b['pointFx']['fx']
            if fx:assert (stage/'AeroIE/fx'/(fx+'.fx')).is_file()
        for i in range(1,definition['firepointCount']+1):assert byid['firepoint'+str(i)]['parent']=='long_cannon'
        if definition['weaponType']=='projectile':
            assert definition['projectileSpeedBlocksPerSecond']==800
            assert (stage/'AeroIE/fx'/(definition['projectileFx']['fx']+'.fx')).is_file()
            for b in definition['projectileModel']['bones']:
                assert (stage/'AeroIE_custom/decoration'/b['model']).is_file()
    return dict(obj_files=len(files),obj_faces=total_faces,all_resources_resolve=True)

def install():
    """Back up replaced generated definitions, then install only verified staging files."""
    report=json.loads((OUT/'verified_build.json').read_text(encoding='utf-8'))
    assert report['status']=='verified_offline'
    for entry in report['files']:
        assert digest(STAGE/entry['path'])==entry['sha256'],entry['path']
    backup=EBL/'mod_backups'/('eas_custom_turrets_'+time.strftime('%Y%m%d_%H%M%S'))
    backup.mkdir(parents=True,exist_ok=False)
    replaced=[];created=[]
    # Publish definitions last, after all referenced geometry, texture and FX files exist.
    files=sorted((p for p in STAGE.rglob('*') if p.is_file()),
                 key=lambda p:(p.name.endswith('.turret.json'),p.as_posix()))
    try:
        for file in files:
            relative=file.relative_to(STAGE);dest=INSTANCE/relative
            if dest.exists():
                old=backup/relative;old.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(dest,old)
                replaced.append(str(relative))
            else:created.append(relative)
            dest.parent.mkdir(parents=True,exist_ok=True)
            shutil.copy2(file,dest)
            assert digest(dest)==digest(file)
    except Exception:
        for relative in replaced:
            shutil.copy2(backup/relative,INSTANCE/relative)
        for relative in created:
            target=INSTANCE/relative
            if target.is_file():target.unlink()
        raise
    installed=dict(status='installed',backup=str(backup),files=len(report['files']),replaced_files=replaced,
                   runtime_game_tested=False,build_report=str(OUT/'verified_build.json'))
    (OUT/'installation.json').write_text(json.dumps(installed,ensure_ascii=False,indent=2),encoding='utf-8')
    print('INSTALLED',json.dumps(installed,ensure_ascii=False),flush=True)

def main():
    sys.stdout.reconfigure(encoding='utf-8')
    parser=argparse.ArgumentParser();parser.add_argument('--install',action='store_true');args=parser.parse_args()
    if args.install:install();return
    OUT.mkdir(parents=True,exist_ok=True)
    if STAGE.exists():raise FileExistsError('Choose a fresh staging directory before rebuilding '+str(STAGE))
    STAGE.mkdir()
    assets=Assets(INSTANCE);definitions=[];reports=[];thumbnails=[]
    for design in DESIGNS:
        source=PROJECT/'tools/eas_sources'/(design['id']+'.nbt')
        original=INSTANCE/'schematics'/source.name
        assert original.read_bytes()==source.read_bytes(),'Source schematic changed: '+str(source)
        root,blocks=read_structure(source)
        source_count=len(blocks)
        # The author explicitly removed the four accidental plants below the medium laser turret.
        removed=[]
        if design['id']=='eas_medium_laser_cannon':
            removed=[dict(position=list(p),block=d['state']['Name']) for p,d in blocks.items()
                     if d['state']['Name']=='regions_unexplored:grass_sprouts']
            blocks={p:d for p,d in blocks.items() if d['state']['Name']!='regions_unexplored:grass_sprouts'}
            assert len(removed)==4,removed
        groups=partition(design,blocks)
        paths={};part_records={};atlases=[];details=[]
        for part,part_blocks in groups.items():
            faces=[]
            for pos,data in part_blocks.items():faces.extend(assets.block_faces(pos,data['state'],data['nbt']))
            faces=remove_internal_faces(faces,{p:d['state'] for p,d in part_blocks.items()})
            package=design['id']+'_'+part
            folder=STAGE/'AeroIE_custom/turret'/package
            atlas,records=write_mesh(folder,package,faces,assets)
            offset=sum(a.height for a in atlases)
            for record in records:record['uv']+=np.array([0,offset])
            atlases.append(atlas);part_records[part]=records
            paths[part]=package+'/'+package+'.obj'
            details.append(dict(part=part,blocks=len(part_blocks),faces=len(faces),model=paths[part]))
        combined=Image.new('RGBA',(max(a.width for a in atlases),sum(a.height for a in atlases)))
        offset=0
        for atlas in atlases:combined.paste(atlas,(0,offset));offset+=atlas.height
        shell=make_shell(design['shell']) if design['weapon']=='projectile' else ''
        definition=config_for(design,paths,shell);definitions.append(definition)
        file=STAGE/'AeroIE_custom/turret'/design['id']/(design['id']+'.turret.json')
        file.parent.mkdir(parents=True,exist_ok=True);file.write_text(json.dumps(definition,ensure_ascii=False,indent=2),encoding='utf-8')
        write_fx(design)
        neutral=pose_records(part_records,design)
        pitched=pose_records(part_records,design,pitch=35)
        folder=OUT/'previews'/design['id'];folder.mkdir(parents=True,exist_ok=True)
        images=[]
        for slug,label,records,view in [
            ('assembled','源结构装配',neutral,(.8,.5,1)),('rear','后侧装配',neutral,(-.8,.5,-1)),
            ('pitch_35','俯仰 +35°',pitched,(.9,.4,.9)),('side','侧视',neutral,(1,0,0))]:
            image,coverage=render(records,np.array(combined),combined.size,view,size=900)
            assert coverage>50;image.save(folder/(slug+'.png'));images.append((label,image))
        sheet=Image.new('RGB',(1900,2020),(28,34,43));d=ImageDraw.Draw(sheet)
        d.text((45,20),design['name'],font=ImageFont.truetype(FONT,38),fill=(224,239,249))
        d.text((45,78),'1 source block = 1 OBJ unit | barrel group pivot at its inner-end cell center',font=ImageFont.truetype(FONT,21),fill=(141,197,220))
        for i,(label,image) in enumerate(images):
            x=(i%2)*950;y=130+(i//2)*930
            d.text((x+30,y),label,font=ImageFont.truetype(FONT,26),fill=(161,213,234))
            sheet.paste(image,(x+20,y+40))
        sheet.save(folder/'sheet.png')
        thumbnails.append((design,images[0][1]))
        reports.append(dict(id=design['id'],source=str(source),source_sha256=digest(source),
           source_blocks=source_count,exported_blocks=len(blocks),removed_blocks=removed,
           source_size_xyz=list(root['size']),parts=details,
           root_anchor=design['anchor'],yaw_pivot=design['yaw'],pitch_pivot=design['pitch'],
           inner_end_centers=design['rear'],muzzles=design['muzzles'],source_scale=[1,1,1],
           pose_checks=audit_pose(design,definition),cooldown_ticks=design['cooldown'],
           firepoint_interval_ticks=design['interval'],projectile_scale=design['scale'] if design['weapon']=='projectile' else None,
           laser_radius=design['radius'] if design['weapon']=='energy' else None))
        print('BUILT',design['id'],'blocks',len(blocks),'parts',len(groups),'faces',sum(p['faces'] for p in details),flush=True)
    audits=audit_files(STAGE,definitions)
    files=[dict(path=p.relative_to(STAGE).as_posix(),sha256=digest(p)) for p in sorted(STAGE.rglob('*')) if p.is_file()]
    report=dict(status='verified_offline',devices=reports,audits=audits,files=files,
                model_resources=sorted(assets.audit_models),texture_resources=sorted(assets.audit_textures),
                runtime_game_tested=False)
    (OUT/'verified_build.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
    board=Image.new('RGB',(2000,2040),(28,34,43));d=ImageDraw.Draw(board)
    for i,(design,image) in enumerate(thumbnails):
        x=(i%2)*1000;y=(i//2)*1000
        d.text((x+35,y+20),design['name'],font=ImageFont.truetype(FONT,32),fill=(157,215,240))
        board.paste(image,(x+50,y+85))
    board.save(OUT/'EAS_textured_turrets.png')
    print('VERIFIED',OUT/'verified_build.json',flush=True)

if __name__=='__main__':main()

