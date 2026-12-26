"""Build and audit an offline review gallery for the four installed EAS custom turrets."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT=Path(__file__).resolve().parents[1]
EBL=ROOT.parents[1]/'EBL'
INSTANCE=EBL/'.minecraft/versions/1.21.1-NeoForge_21.1.231'
OUTPUT=ROOT/'output/eas_custom_turrets_2026-12-04'
IDS=['eas_small_cannon','eas_medium_4cannon','eas_small_laser_cannon','eas_medium_laser_cannon']
FONT='C:/Windows/Fonts/msyh.ttc'


def main():
    reports=[]
    card=Image.new('RGB',(2200,1680),(24,30,39));draw=ImageDraw.Draw(card)
    title=ImageFont.truetype(FONT,42);heading=ImageFont.truetype(FONT,27);body=ImageFont.truetype(FONT,21)
    draw.text((48,28),'EAS Custom Turret · OBJ Assembly Review',font=title,fill=(231,239,246))
    for i,device in enumerate(IDS):
        col,row=i%2,i//2;x=40+col*1090;y=105+row*780
        config=INSTANCE/'AeroIE_custom/turret'/device/(device+'.turret.json')
        definition=json.loads(config.read_text(encoding='utf-8'))
        image=Image.open(OUTPUT/(device+'_preview.png')).convert('RGB');image.thumbnail((1000,620),Image.Resampling.LANCZOS)
        draw.text((x+20,y),definition['name'],font=heading,fill=(145,213,238))
        card.paste(image,(x+15,y+48))
        detail=(f"{'Energy' if definition['weaponType']=='energy' else 'Projectile'} | {definition['firepointCount']} muzzle(s) | "
                f"cooldown {definition['fireCooldownTicks']/20:g}s | ")
        if definition['weaponType']=='projectile':
            detail+=f"speed {definition['projectileSpeedBlocksPerSecond']:g} blocks/s | scale {definition['projectileScale']:g}"
        else:
            detail+=f"beam radius {definition['laserRadius']:g}"
        draw.text((x+20,y+690),detail,font=body,fill=(211,224,232))
        parts=[]
        for bone in definition['bones']:
            if not bone['model']:continue
            obj=INSTANCE/'AeroIE_custom/turret'/bone['model']
            assert obj.is_file() and obj.with_suffix('.mtl').is_file() and obj.with_suffix('.png').is_file()
            data=obj.read_text(encoding='utf-8');assert data.count('\nv ')>=3 and '\nf ' in data
            parts.append(bone['id'])
        assert len(parts)==3,parts
        points=[b for b in definition['bones'] if b['id'].startswith('firepoint')]
        assert len(points)==definition['firepointCount']
        assert all(p['parent']=='long_cannon' for p in points)
        if definition['weaponType']=='projectile':
            assert definition['projectileSpeedBlocksPerSecond']==800
            assert (INSTANCE/'AeroIE/fx'/(definition['projectileFx']['fx']+'.fx')).is_file()
        assert all((INSTANCE/'AeroIE/fx'/(p['pointFx']['fx']+'.fx')).is_file() for p in points)
        reports.append(dict(id=device,name=definition['name'],objBones=parts,firepoints=definition['firepointCount'],
            firepointIntervalTicks=definition['firepointIntervalTicks'],cooldownTicks=definition['fireCooldownTicks'],
            projectileSpeedBlocksPerSecond=definition['projectileSpeedBlocksPerSecond'] if definition['weaponType']=='projectile' else None,
            projectileScale=definition['projectileScale'] if definition['weaponType']=='projectile' else None,
            laserRadius=definition['laserRadius'] if definition['weaponType']=='energy' else None,
            definitionSha256=hashlib.sha256(config.read_bytes()).hexdigest()))
    card.save(OUTPUT/'EAS_turret_review.png')
    (OUTPUT/'final_configuration.json').write_text(json.dumps(reports,ensure_ascii=False,indent=2),encoding='utf-8')
    print(json.dumps(dict(devices=len(reports),overview=str(OUTPUT/'EAS_turret_review.png'),
        verification=str(OUTPUT/'final_configuration.json'),runtimeGameTested=False),ensure_ascii=False))


if __name__=='__main__':main()
