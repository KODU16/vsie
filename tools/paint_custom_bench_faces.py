"""Paint each bench face in native texels using its physical position and original UVs."""
import argparse
import base64
import json
from pathlib import Path
from datetime import datetime
import numpy as np
from PIL import Image, ImageDraw, ImageFont

# Names follow geometry, independent of the differing element order in the two source files.
PARTS = {
    (1, 0, 1): 'lower_housing',
    (9, 1, 0): 'inner_rail_plate',
    (12, 1, 0): 'outer_rail_plate',
    (1, 11, 1): 'worktop_housing',
    (2, 4, 1): 'left_support',
    (2, 5, 15): 'grille_lower',
    (2, 7, 15): 'grille_middle',
    (2, 9, 15): 'grille_upper',
    (5, 4, 2): 'blue_module_lower',
    (11, 4, 3): 'rail_spacer',
    (5, 8, 2): 'blue_module_upper',
}
P = {
    'white': (209, 221, 227), 'white_hi': (228, 235, 238),
    'white_shade': (184, 201, 210), 'seam': (130, 151, 164),
    'metal': (114, 132, 146), 'metal_hi': (147, 165, 178),
    'metal_shade': (89, 106, 120), 'dark': (53, 62, 73),
    'dark_hi': (70, 82, 94), 'recess': (35, 43, 53),
    'blue': (115, 181, 207), 'blue_hi': (157, 211, 229),
    'blue_shade': (76, 138, 170), 'pad': (176, 195, 206),
}


def xyz(element, face, a, b):
    """Map UV-local fractions to Java block face coordinates; V points down on vertical faces."""
    x0, y0, z0 = element['from']; x1, y1, z1 = element['to']
    return {
        'north': (x1-a*(x1-x0), y1-b*(y1-y0), z0),
        'south': (x0+a*(x1-x0), y1-b*(y1-y0), z1),
        'west': (x0, y1-b*(y1-y0), z0+a*(z1-z0)),
        'east': (x1, y1-b*(y1-y0), z1-a*(z1-z0)),
        'up': (x0+a*(x1-x0), y1, z0+b*(z1-z0)),
        'down': (x0+a*(x1-x0), y0, z1-b*(z1-z0)),
    }[face]


def paint(part, face, pos):
    """Use world-aligned details so thin edges and adjacent faces describe the same component."""
    x, y, z = (int(np.floor(v+1e-7)) for v in pos)
    if part in ('lower_housing', 'worktop_housing'):
        upper = part == 'worktop_housing'
        if face == 'up':
            c = 'white'
            if upper:
                # The usable work area is left of the two raised rail plates (X < 9).
                if 2 <= x <= 7 and 3 <= z <= 12:
                    c = 'seam' if x in (2, 7) or z in (3, 12) else 'pad'
                    if x in (3, 6) and z in (4, 11): c = 'blue_hi'
                    if x in (4, 5) and z in (6, 9): c = 'white_shade'
                if 3 <= x <= 6 and z == 14: c = 'dark_hi'
                if x == 1 or z == 1: c = 'white_hi'
            else:
                # Open shelf floor: a recessed guide runs beside the module stack.
                if x == 8 and 3 <= z <= 13: c = 'metal'
                if z in (2, 14) and 4 <= x <= 8: c = 'white_shade'
            return P[c]
        if face == 'down':
            # Hidden base and visible cavity ceiling have separate finishes.
            if not upper: return P['dark_hi' if z in (2, 14) else 'dark']
            return P['metal' if x in (2, 14) or z in (2, 14) else 'white_shade']
        local_y = y - (11 if upper else 0)
        c = ('metal_shade', 'white_shade', 'white', 'white_hi')[local_y]
        along = x if face in ('north', 'south') else z
        # Short blue identification bands wrap the left end, rather than covering every face.
        if upper and local_y == 2:
            if face in ('north', 'south') and 1 <= x <= 5: c = 'blue'
            if face == 'west' and (1 <= z <= 3 or 13 <= z <= 15): c = 'blue'
        if not upper and local_y == 1 and along in (4, 12): c = 'seam'
        if local_y == 1 and along in (2, 14): c = 'metal_shade'
        return P[c]

    if part in ('inner_rail_plate', 'outer_rail_plate'):
        outer = part == 'outer_rail_plate'
        if face in ('up', 'down'):
            # Two-texel rail ends use a continuous longitudinal highlight, no square bolt border.
            if face == 'down': return P['recess']
            left = 12 if outer else 9
            return P['metal' if x == left else 'dark_hi']
        if face in ('north', 'south'):
            c = 'dark_hi'
            if y in (1, 15): c = 'metal'
            if y in (4, 11): c = 'recess'
            if y == 10: c = 'blue_shade'
            return P[c]
        # Features are aligned to actual exposed cavity Y=4..11; covered areas remain plain.
        c = 'dark'
        if z in (0, 14): c = 'dark_hi'
        if y in (4, 10) and 2 <= z <= 13: c = 'recess'
        outside = (outer and face == 'east') or (not outer and face == 'west')
        if outside:
            if outer:
                # Exterior service cover with one narrow vent and a small status bar.
                if 4 <= z <= 11 and 5 <= y <= 9: c = 'white_shade'
                if 5 <= z <= 10 and 6 <= y <= 8: c = 'white'
                if 6 <= z <= 9 and y == 7: c = 'dark_hi'
                if 5 <= z <= 7 and y == 9: c = 'blue'
                if z in (4, 11) and y == 5: c = 'metal_shade'
            else:
                # Inner face remains a dark machine support around the blue modules.
                if 4 <= z <= 11 and y == 8: c = 'recess'
                if 4 <= z <= 10 and y == 9: c = 'metal_shade'
                if 3 <= z <= 5 and y == 6: c = 'blue_shade'
        return P[c]

    if part == 'left_support':
        if face in ('up', 'down'): return P['dark_hi' if face == 'up' else 'recess']
        if face in ('north', 'south'):
            return P['metal' if y in (4, 10) else 'dark_hi']
        c = 'dark'
        if y in (4, 10): c = 'metal_shade'
        if face == 'west':
            # Recessed side hatch: only the exposed middle face receives the cover.
            if 4 <= z <= 11 and 6 <= y <= 8: c = 'dark_hi'
            if 5 <= z <= 10 and y == 8: c = 'metal_shade'
            if 4 <= z <= 6 and y == 6: c = 'blue'
        elif y == 5 and 3 <= z <= 12: c = 'recess'
        return P[c]

    if part.startswith('grille_'):
        # Each bar is one texel thick: shade by real face orientation, never draw a fake frame.
        c = {'up': 'metal_hi', 'down': 'metal_shade', 'north': 'dark_hi',
             'south': 'metal', 'east': 'dark_hi', 'west': 'dark_hi'}[face]
        if face in ('up', 'south') and x in (2, 13): c = 'metal_shade'
        return P[c]

    if part.startswith('blue_module_'):
        low = 4 if part.endswith('lower') else 8
        if face in ('north', 'south'):
            # Terminal end caps, with a single central connection instead of an oversized panel.
            c = 'dark_hi'
            if x == 6 and y == low+1: c = 'blue_hi'
            return P[c]
        c = 'blue'
        if face == 'up': c = 'blue_hi'
        if face == 'down': c = 'blue_shade'
        if face in ('east', 'west'):
            if y == low: c = 'blue_shade'
            if y == low+2: c = 'blue_hi'
        if z in (2, 14): c = 'metal_shade'
        if z in (3, 13) and face == 'up': c = 'white_shade'
        return P[c]

    if part == 'rail_spacer':
        if face in ('north', 'south'): return P['dark_hi']
        if face in ('up', 'down'): return P['metal_hi' if face == 'up' else 'metal_shade']
        c = 'metal'
        if y in (4, 10): c = 'metal_shade'
        if y == 7 and 5 <= z <= 12: c = 'recess'
        if y == 8 and 5 <= z <= 7: c = 'blue_shade'
        return P[c]
    raise ValueError(part)


def inspect(model, exported):
    """Match by geometric bounds, since Blockbench's exported element order is different."""
    by_bounds = {(tuple(e['from']), tuple(e['to'])): e for e in exported['elements']}
    assert exported['texture_size'] == [128, 128]
    assert model['resolution'] == {'width': 128, 'height': 128}
    occupancy = np.zeros((128, 128), dtype=np.uint8)
    lines = ['# 工作台逐面 UV 对照', '', '纹理尺寸：128×128。UV 为原始像素坐标；JSON UV ×8 与此一致。', '',
             '| 部件 | 模型边界 from → to | 面 | UV（像素） |', '|---|---|---|---|']
    faces = []
    for e in model['elements']:
        part = PARTS[tuple(e['from'])]
        other = by_bounds[(tuple(e['from']), tuple(e['to']))]
        for face, f in e['faces'].items():
            assert not f.get('rotation', 0) and not other['faces'][face].get('rotation', 0)
            assert np.allclose(np.array(other['faces'][face]['uv'])*8, f['uv'])
            u, v, a, b = f['uv']; assert all(float(t).is_integer() for t in (u,v,a,b))
            u,v,a,b = map(int,(u,v,a,b)); assert a>u and b>v
            occupancy[v:b,u:a] += 1
            faces.append((e, part, face, (u,v,a,b)))
            lines.append(f"| {part} | {e['from']} → {e['to']} | {face} | {(u,v,a,b)} |")
    assert len(faces) == 66 and occupancy.max() == 1
    return faces, '\n'.join(lines)+'\n'


def render(model, atlas, view, size=560):
    """Depth-buffered Java-face preview with original UV orientation and native nearest sampling."""
    camera = np.array(view,dtype=float); camera /= np.linalg.norm(camera)
    right = np.cross([0,1,0],camera); right /= np.linalg.norm(right)
    up = np.cross(camera,right); matrix = np.array([right,-up,camera]).T
    all_points = []
    for e in model['elements']:
        for face in e['faces']:
            all_points.extend([xyz(e,face,a,b) for a,b in [(0,0),(1,0),(1,1),(0,1)]])
    projected = np.array(all_points) @ matrix
    lo=projected[:,:2].min(0);hi=projected[:,:2].max(0)
    center=(lo+hi)/2; scale=(size-80)/(hi-lo).max()
    canvas=np.full((size,size,3),(30,36,44),dtype=np.uint8); depth=np.full((size,size),-np.inf)
    tex=np.array(atlas); light=np.array([-0.45,0.85,-0.35]);light/=np.linalg.norm(light)
    normals={'north':(0,0,-1),'south':(0,0,1),'east':(1,0,0),'west':(-1,0,0),'up':(0,1,0),'down':(0,-1,0)}
    for e in model['elements']:
        for face,f in e['faces'].items():
            if np.dot(normals[face],camera)<=0: continue
            points=np.array([xyz(e,face,a,b) for a,b in [(0,0),(1,0),(1,1),(0,1)]])
            screen=points@matrix;screen[:,:2]=(screen[:,:2]-center)*scale+size/2
            u,v,a,b=f['uv'];uv=np.array([[u,v],[a,v],[a,b],[u,b]],dtype=float)
            shade=0.80+0.20*max(0,np.dot(normals[face],light))
            for indices in [(0,1,2),(0,2,3)]:
                tri=screen[list(indices)];uvs=uv[list(indices)]
                x0,y0=np.maximum(0,np.floor(tri[:,:2].min(0))).astype(int)
                x1,y1=np.minimum(size-1,np.ceil(tri[:,:2].max(0))).astype(int)
                if x0>x1 or y0>y1: continue
                aa,bb,cc=tri
                den=(bb[1]-cc[1])*(aa[0]-cc[0])+(cc[0]-bb[0])*(aa[1]-cc[1])
                if abs(den)<1e-8: continue
                yy,xx=np.mgrid[y0:y1+1,x0:x1+1];xx=xx+.5;yy=yy+.5
                wa=((bb[1]-cc[1])*(xx-cc[0])+(cc[0]-bb[0])*(yy-cc[1]))/den
                wb=((cc[1]-aa[1])*(xx-cc[0])+(aa[0]-cc[0])*(yy-cc[1]))/den;wc=1-wa-wb
                zz=wa*aa[2]+wb*bb[2]+wc*cc[2]
                mask=(wa>=-1e-6)&(wb>=-1e-6)&(wc>=-1e-6)&(zz>depth[y0:y1+1,x0:x1+1])
                uu=np.clip((wa*uvs[0,0]+wb*uvs[1,0]+wc*uvs[2,0]).astype(int),u,a-1)
                vv=np.clip((wa*uvs[0,1]+wb*uvs[1,1]+wc*uvs[2,1]).astype(int),v,b-1)
                colors=tex[vv,uu];mask &= colors[:,:,3]>128
                canvas[y0:y1+1,x0:x1+1][mask]=(colors[:,:,:3][mask]*shade).astype(np.uint8)
                depth[y0:y1+1,x0:x1+1][mask]=zz[mask]
    return Image.fromarray(canvas)


def main():
    p=argparse.ArgumentParser();p.add_argument('model',type=Path);p.add_argument('exported',type=Path)
    p.add_argument('output',type=Path);p.add_argument('--write',action='store_true');args=p.parse_args()
    raw=args.model.read_text(encoding='utf-8-sig');model=json.loads(raw)
    exported=json.loads(args.exported.read_text(encoding='utf-8-sig'))
    faces,table=inspect(model,exported);args.output.mkdir(parents=True,exist_ok=True)
    atlas=Image.new('RGBA',(128,128),(0,0,0,0))
    for e,part,face,(u,v,a,b) in faces:
        for yy in range(b-v):
            for xx in range(a-u):
                pos=xyz(e,face,(xx+.5)/(a-u),(yy+.5)/(b-v))
                atlas.putpixel((u+xx,v+yy),paint(part,face,pos)+(255,))
    texture=args.output/'aeroie_custom_crafting_bench.png';atlas.save(texture)
    notes = '''
## 部件与绘制依据

- lower_housing：底座。侧面按实际高度画承重底边、灰白壳体和固定点；上面画模块导槽，底面保留深灰。
- worktop_housing：上盖及工作台面。工作区位于 X=2..8、Z=3..13，避开 X=9..14 的抬高侧板；上盖蓝色短条在左端侧面连接。
- inner_rail_plate / outer_rail_plate：两块贯穿机身的高侧板。顶面是两像素宽的长条，立面细节集中在 Y=4..11 的外露范围；外侧放检修盖，内侧保留结构槽。
- left_support：左侧支撑板。外面画浅凹检修区，里面画模块支承槽，上下接触面采用不同明暗。
- grille_lower / grille_middle / grille_upper：前方三根一像素厚横条。只按顶面、正面、底面区分金属明暗，两端画连接位置。
- blue_module_lower / blue_module_upper：内部上下两块蓝色模块。顶面浅蓝、底面深蓝、长侧面分层；前后端是深灰接口，沿 Z 两端布置固定箍。
- rail_spacer：两块高侧板之间的间隔件。上下接触面为金属色，两侧画横向凹槽与小指示条。

所有细节直接写入原始面 UV 所指向的像素；没有缩放、裁切或采样生成图片。模型几何和 UV 不变。
'''
    (args.output/'face-uv-map.md').write_text(table+notes,encoding='utf-8')
    # Provide four opposite views so no exterior side escapes inspection.
    preview=Image.new('RGB',(1120,1120),(30,36,44))
    for i,view in enumerate([(-.9,.7,.9),(.9,.7,-.9),(.9,.7,.9),(-.9,1.5,-.9)]):
        preview.paste(render(model,atlas,view),(560*(i%2),560*(i//2)))
    preview.save(args.output/'bench-preview.png')
    preview.crop((0,0,1120,560)).save(args.output/'bench-preview-main.png')
    # Number every UV face without changing the production atlas.
    key=atlas.resize((1024,1024),Image.Resampling.NEAREST).convert('RGB');draw=ImageDraw.Draw(key)
    for i,(_,_,_,(u,v,a,b)) in enumerate(faces,1):
        draw.rectangle((u*8,v*8,a*8-1,b*8-1),outline=(220,110,70))
        if a-u>=7 and b-v>=3:draw.text((u*8+2,v*8+2),str(i),fill=(250,220,80))
    key.save(args.output/'uv-face-key.png')
    if args.write:
        backup=args.output/('before-face-repaint-'+datetime.now().strftime('%Y%m%d-%H%M%S'))
        backup.mkdir();(backup/args.model.name).write_bytes(args.model.read_bytes())
        adjacent=args.model.with_suffix('.png')
        if adjacent.exists():(backup/adjacent.name).write_bytes(adjacent.read_bytes())
        # Only texture data and its relative path change; geometry, face UVs and UUIDs stay byte-identical.
        old=model['textures'][0]['source'];new='data:image/png;base64,'+base64.b64encode(texture.read_bytes()).decode()
        result=raw.replace(json.dumps(old),json.dumps(new))
        old_path=model['textures'][0]['relative_path']
        result=result.replace(json.dumps(old_path),json.dumps(adjacent.name))
        saved=json.loads(result);assert saved['elements']==model['elements'] and saved['outliner']==model['outliner']
        args.model.write_text(result,encoding='utf-8');adjacent.write_bytes(texture.read_bytes())
    print('Validated: 11 bounds-matched parts, 66 distinct UV faces, original JSON UV x8, 128x128 RGBA.')
    print(args.output.resolve())


if __name__=='__main__':
    main()
