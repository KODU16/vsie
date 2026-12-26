"""Build both mining heads from the installed EAS schematics."""
import json
import numpy as np
from PIL import Image
import export_eas_turrets as e

e.STAGE=e.PROJECT/'output/mining_turrets'
assets=e.Assets(e.INSTANCE)
# Simulated ships nested in Aeronautics. GTCEu builds the two tinted material variants at runtime.
import io,zipfile
from PIL import ImageChops
for archive in assets.archives:
    for member in archive.namelist():
        if 'simulated.simulated-neoforge' in member and member.endswith('.jar'):
            nested=zipfile.ZipFile(io.BytesIO(archive.read(member)))
            assets.files.update({p:nested for p in nested.namelist() if p.startswith('assets/')})
for key,kind,color in [('magnetic_steel_block','block',(128,128,145)),('stainless_steel_frame','frame_gt',(200,200,220))]:
    texture='gtceu:block/material_sets/dull/'+kind
    _,tile=assets.texture(texture,{})
    assets.tiles['gtceu:'+key]=ImageChops.multiply(tile.convert('RGBA'),Image.new('RGBA',tile.size,(*color,255)))
    assets.json_cache[f'assets/gtceu/blockstates/{key}.json']={'variants':{'':{'model':'gtceu:block/'+key}}}
    assets.json_cache[f'assets/gtceu/models/block/{key}.json']={'parent':'minecraft:block/cube_all','textures':{'all':'gtceu:'+key}}
for heavy in (False,True):
    name='eas_'+('heavy' if heavy else 'medium')+'_mining_turret'
    root,blocks=e.read_structure(e.INSTANCE/'schematics'/(name+'.nbt'))
    x,z=(5.5,6.5) if heavy else (3.5,5.5)
    # Full-length grey rails pivot inside the white separators. Medium starts at the rear white bulkhead.
    rails=[2,4,6,8] if heavy else [3]
    groups={k:{} for k in ['base','housing','barrel']}
    for p,data in blocks.items():
        i,j,k=p
        if heavy:
            moving=i in rails and j>=2
        else:
            moving=(1<=i<=5 and ((j==3 and k>=2) or (j==4 and k>2))) or (j==2 and k==7 and i in (2,4))
        groups['base' if j<1 else 'barrel' if moving else 'housing'][p]=data
    design=dict(id=name,name='EAS '+('重型' if heavy else '中型')+'采矿炮塔',weapon='energy',
        anchor=[x,.5,z],yaw=[x,1.5,z],pitch=[x,3.5,1.5 if heavy else 3.5],
        muzzles=[[i+.5,3.5,14.02 if heavy else 13.02] for i in rails],cooldown=1,interval=1,scale=1,radius=.24)
    paths={};parts={};atlases=[]
    for key,group in groups.items():
        faces=[f for p,v in group.items() for f in assets.block_faces(p,v['state'],v['nbt'])]
        faces=e.remove_internal_faces(faces,{p:v['state'] for p,v in group.items()})
        package=name+'_'+key
        atlas,records=e.write_mesh(e.STAGE/'AeroIE_custom/turret'/package,package,faces,assets)
        for record in records:record['uv']+=np.array([0,sum(a.height for a in atlases)])
        parts[key]=records;atlases.append(atlas)
        paths[key]=package+'/'+package+'.obj'
    d=e.config_for(design,paths,'')
    d.update(turretType='heavyturret',weaponType='mining_turret',fortuneLevel=10 if heavy else 5,
             hudShortName='H-MIN' if heavy else 'M-MIN',energyPerTick=72 if heavy else 18)
    dest=e.STAGE/'AeroIE_custom/turret'/name/(name+'.turret.json')
    dest.parent.mkdir(parents=True,exist_ok=True)
    dest.write_text(json.dumps(d,ensure_ascii=False,indent=2),encoding='utf8')
    e.write_fx(design)
    combined=Image.new('RGBA',(max(a.width for a in atlases),sum(a.height for a in atlases)))
    offset=0
    for atlas in atlases:combined.paste(atlas,(0,offset));offset+=atlas.height
    for angle in (0,25,65,-20):
        img,_=e.render(e.pose_records(parts,design,pitch=angle),np.array(combined),combined.size,(.85,.55,1),size=380)
        img.save(e.STAGE/f'{name}_{angle}.png')
    print(name,len(blocks),[len(g) for g in groups.values()])
