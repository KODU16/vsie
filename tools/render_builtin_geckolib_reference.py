"""Render the seventeen built-in GeckoLib weapons, turrets and thrusters without launching Minecraft."""
from __future__ import annotations
import copy
import hashlib
import html
import json
import math
from pathlib import Path
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from inspect_vehicle_seat_geometry import vertices, FACES

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'src/main/resources/assets/vsie'
OUT=ROOT/'output/builtin_geckolib_reference_2026-12-04'
FONT='C:/Windows/Fonts/msyh.ttc'
BG=(28,34,43)
GROUPS={
 '推进器':['basic_thruster','medium_thruster','large_thruster','basic_vector_thruster'],
 '固定武器':['infra_knife_accelerator','electro_magnet_rail_accelerator','arc_emitter',
             'cenix_plasma_cannon','electro_magnet_rail_cannon','basic_missile_launcher','verticle_launching_slot'],
 '炮塔':['basic_ciws','small_laser_turret','medium_laser_turret','particle_turret',
         'heavy_electromagnet_turret','heavy_laser_turret']
}
VIEWS=[('iso_front','前侧等距',(-.8,.55,-1)),('iso_rear','后侧等距',(.8,.5,1)),
       ('front','模型 −Z 正视',(0,0,-1)),('side','模型 +X 侧视',(1,0,0)),
       ('rear','模型 +Z 背视',(0,0,1)),('top','俯视',(0,1,0))]

def font(size):
    return ImageFont.truetype(FONT,size)

def uv_faces(cube):
    """Expand Bedrock box UVs to the same explicit face representation used by per-face cubes."""
    uv=cube.get('uv')
    if isinstance(uv,dict):
        return uv
    if not isinstance(uv,list):
        return {}
    u,v=uv
    x,y,z=cube['size']
    return {
      'west':{'uv':[u,v+z],'uv_size':[z,y]},
      'north':{'uv':[u+z,v+z],'uv_size':[x,y]},
      'east':{'uv':[u+z+x,v+z],'uv_size':[z,y]},
      'south':{'uv':[u+2*z+x,v+z],'uv_size':[x,y]},
      'up':{'uv':[u+z,v],'uv_size':[x,z]},
      'down':{'uv':[u+z+x,v+z],'uv_size':[x,-z]}
    }

def records_for(model):
    """Bake authored bone ancestry, cube pivots, rotations and mirrored UVs into textured quads."""
    bones={b['name']:b for b in model['bones']}
    records=[]
    for bone in model['bones']:
        for i,cube in enumerate(bone.get('cubes',[])):
            points=vertices(cube,bone,bones)
            for face,uv in uv_faces(cube).items():
                if face not in FACES:
                    continue
                poly=points[FACES[face]]
                if np.linalg.norm(np.cross(poly[1]-poly[0],poly[2]-poly[0]))<1e-8:
                    continue
                u,v=uv['uv']
                w,h=uv.get('uv_size',[cube['size'][0],cube['size'][1]])
                coords=np.array([[u,v+h],[u+w,v+h],[u+w,v],[u,v]],float)
                if face in ('up','down'):
                    coords=coords[[2,3,0,1]]
                if cube.get('mirror',bone.get('mirror',False)):
                    coords=coords[[1,0,3,2]]
                rotation=uv.get('uv_rotation',0)
                if rotation:
                    coords=np.roll(coords,int(rotation/90),axis=0)
                records.append(dict(points=poly,uv=coords,bone=bone['name'],face=face))
    return records

def render(records,texture,logical_size,view,size=1000):
    """Orthographic triangle rasterization uses a depth buffer and alpha-tested original pixels."""
    camera=np.array(view,float);camera/=np.linalg.norm(camera)
    axis=np.array([0,0,-1] if abs(camera[1])>.999 else [0,1,0])
    right=np.cross(axis,camera);right/=np.linalg.norm(right)
    up=np.cross(camera,right)
    matrix=np.array([right,-up,camera]).T
    positions=np.concatenate([r['points'] for r in records])
    projected=positions@matrix
    lo,hi=projected[:,:2].min(0),projected[:,:2].max(0)
    extent=np.maximum(hi-lo,1e-3)
    scale=float(np.min((size-100)/extent))
    center=(lo+hi)/2
    image=np.full((size,size,3),BG,np.uint8)
    depth=np.full((size,size),-np.inf)
    light=np.array([-.45,.8,-.45]);light/=np.linalg.norm(light)
    logical=np.array(logical_size,float)
    texscale=np.array([texture.shape[1],texture.shape[0]])/logical
    for record in records:
        points=record['points']
        screen=points@matrix
        screen[:,:2]=(screen[:,:2]-center)*scale+size/2
        coords=record['uv']*texscale
        normal=-np.cross(points[1]-points[0],points[2]-points[0])
        normal/=np.linalg.norm(normal)
        shade=.68+.32*max(0,float(normal@light))
        for indices in ((0,1,2),(0,2,3)):
            tri=screen[list(indices)];uv=coords[list(indices)]
            x0,y0=np.maximum(0,np.floor(tri[:,:2].min(0))).astype(int)
            x1,y1=np.minimum(size-1,np.ceil(tri[:,:2].max(0))).astype(int)
            if x0>x1 or y0>y1:
                continue
            a,b,c=tri
            den=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
            if abs(den)<1e-8:
                continue
            yy,xx=np.mgrid[y0:y1+1,x0:x1+1]
            xx=xx+.5;yy=yy+.5
            wa=((b[1]-c[1])*(xx-c[0])+(c[0]-b[0])*(yy-c[1]))/den
            wb=((c[1]-a[1])*(xx-c[0])+(a[0]-c[0])*(yy-c[1]))/den
            wc=1-wa-wb
            z=wa*a[2]+wb*b[2]+wc*c[2]
            mask=(wa>=-1e-6)&(wb>=-1e-6)&(wc>=-1e-6)&(z>depth[y0:y1+1,x0:x1+1])
            tu=np.clip(np.floor(wa*uv[0,0]+wb*uv[1,0]+wc*uv[2,0]).astype(int),0,texture.shape[1]-1)
            tv=np.clip(np.floor(wa*uv[0,1]+wb*uv[1,1]+wc*uv[2,1]).astype(int),0,texture.shape[0]-1)
            colors=texture[tv,tu]
            mask &= colors[:,:,3]>128
            image[y0:y1+1,x0:x1+1][mask]=np.clip(colors[:,:,:3][mask]*shade,0,255).astype(np.uint8)
            depth[y0:y1+1,x0:x1+1][mask]=z[mask]
    coverage=int(np.isfinite(depth).sum())
    assert coverage>50,('empty rendered view',view,coverage)
    return Image.fromarray(image),coverage

def relative(path):
    return path.relative_to(ROOT).as_posix()

def main():
    sys.stdout.reconfigure(encoding='utf-8')
    OUT.mkdir(parents=True,exist_ok=True)
    translations=json.loads((ASSETS/'lang/zh_cn.json').read_text(encoding='utf-8'))
    manifest=[];groupcards={}
    for category,names in GROUPS.items():
        groupcards[category]=[]
        for name in names:
            modelpath=ASSETS/'geo/block'/f'{name}.geo.json'
            texturepath=ASSETS/'textures/block'/f'{name}.png'
            model=json.loads(modelpath.read_text(encoding='utf-8'))['minecraft:geometry'][0]
            records=records_for(model)
            assert records,(name,'no faces')
            texture=np.array(Image.open(texturepath).convert('RGBA'))
            description=model['description']
            logical=[description['texture_width'],description['texture_height']]
            title=translations.get('block.vsie.'+name,name)
            folder=OUT/name;folder.mkdir(exist_ok=True)
            preview=[]
            for slug,label,view in VIEWS:
                img,coverage=render(records,texture,logical,view)
                img.save(folder/(slug+'.png'))
                preview.append((label,img,slug,coverage))
            points=np.concatenate([r['points'] for r in records])
            dims=(points.max(0)-points.min(0))/16
            card=Image.new('RGB',(2400,1750),BG);draw=ImageDraw.Draw(card)
            draw.text((45,20),title,font=font(36),fill=(231,238,246))
            draw.text((45,77),'vsie:'+name,font=font(22),fill=(137,192,211))
            draw.text((45,114),'模型包围尺寸 X × Y × Z  '+ ' × '.join(f'{d:.2f}' for d in dims)+' 格',font=font(21),fill=(173,190,202))
            for i,(label,img,slug,coverage) in enumerate(preview):
                x=(i%3)*800;y=165+(i//3)*780
                small=img.resize((760,710),Image.Resampling.LANCZOS)
                card.paste(small,(x+20,y+36))
                draw.text((x+30,y+7),label,font=font(24),fill=(200,220,232))
            card.save(folder/'sheet.png')
            # Export source assets beside their views so another agent can inspect exact geometry and UVs.
            (folder/'source.geo.json').write_bytes(modelpath.read_bytes())
            (folder/'texture.png').write_bytes(texturepath.read_bytes())
            entry=dict(id='vsie:'+name,name=name,title=title,category=category,
                       model=relative(modelpath),texture=relative(texturepath),
                       model_sha256=hashlib.sha256(modelpath.read_bytes()).hexdigest(),
                       texture_sha256=hashlib.sha256(texturepath.read_bytes()).hexdigest(),
                       dimensions_blocks_xyz=[round(float(v),4) for v in dims],
                       bones=len(model['bones']),cubes=sum(len(b.get('cubes',[])) for b in model['bones']),
                       rendered_faces=len(records),texture_pixels=[texture.shape[1],texture.shape[0]],
                       pose='Authored geometry rest pose; no runtime aiming, firing, vector steering or animation',
                       views=[dict(file=name+'/'+slug+'.png',label=label,non_background_pixels=coverage) for label,img,slug,coverage in preview],
                       sheet=name+'/sheet.png')
            manifest.append(entry);groupcards[category].append((entry,preview[0][1],preview[1][1]))
            print(name,'faces',len(records),'size',[round(float(v),2) for v in dims],flush=True)
    for category,items in groupcards.items():
        columns=2;rows=math.ceil(len(items)/columns)
        board=Image.new('RGB',(2000,110+rows*620),BG);d=ImageDraw.Draw(board)
        d.text((40,25),'AeroIE / '+category,font=font(38),fill=(229,237,246))
        for i,(entry,front,rear) in enumerate(items):
            x=(i%columns)*1000;y=110+(i//columns)*620
            d.text((x+25,y+10),entry['title'],font=font(27),fill=(212,229,241))
            d.text((x+25,y+55),entry['name'],font=font(19),fill=(132,185,208))
            board.paste(front.resize((490,490)),(x,y+100))
            board.paste(rear.resize((490,490)),(x+500,y+100))
        board.save(OUT/(category+'_overview.png'))
    (OUT/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2),encoding='utf-8')
    sections=[]
    for category,names in GROUPS.items():
        cards=[]
        for e in manifest:
            if e['category']!=category:continue
            n=e['name']
            cards.append(f'<article><h3>{html.escape(e["title"])}</h3><p><code>{n}</code></p><a href="{n}/sheet.png"><img loading="lazy" src="{n}/iso_front.png"></a><p><a href="{n}/sheet.png">六视图</a> · <a href="{n}/source.geo.json">模型</a> · <a href="{n}/texture.png">贴图</a></p></article>')
        sections.append(f'<h2>{category}</h2><div class="grid">{"".join(cards)}</div>')
    page='<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>AeroIE 内置 GeckoLib 建模参考</title><style>body{background:#1c222b;color:#dce6ef;font:16px system-ui;margin:32px auto;max-width:1500px;padding:20px}a{color:#85c8e0}img{width:100%;height:auto}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(320px,1fr));gap:24px}article{background:#242e3a;padding:18px;border-radius:8px}h3{margin:0}code{font-size:13px}</style><h1>AeroIE 内置 GeckoLib 建模参考</h1><p>17 款。原始模型与贴图，静态作者姿态，正交离线渲染。每款独立适配画幅，跨款尺寸请查 manifest.json。16 模型单位为 1 格。各视图按模型坐标命名。</p>'+''.join(sections)+'</html>'
    (OUT/'index.html').write_text(page,encoding='utf-8')
    readme="""# AeroIE 内置 GeckoLib 建模参考

打开 index.html 浏览全部 17 款。每款目录提供六张 1000×1000 原图、一张 2400×1750 六视图、原始 source.geo.json 和 texture.png。三张 overview 为分类前后等距总览。manifest.json 提供资源路径、SHA-256、尺寸、骨骼数、立方体数及每张图的有效像素数。

本批覆盖 4 款推进器、7 款固定武器与 6 款炮塔。清单按现有 Java 模型路由核对。自定义设备锚点需要外部模型包，几何为空，未列入。electro_magnet_laser_cannon.geo.json 为未接入当前武器模型路由的旧资源，未列入。redstone_relay 为控制器，未列入武器参考。

## 姿态与比例

几何使用源文件的骨骼层级、cube pivot、作者旋转、inflate、box UV、per-face UV 和 mirror。图片展示作者静态姿态。游戏中的炮塔瞄准、重型炮塔附加半转、矢量推进器程序旋转、开盖、后坐与尾焰由运行时代码实现，图片未施加这些动画。正视及背视标签对应模型 −Z/+Z，不保证等同于设备在世界中的朝向。俯视为 +Y。

每张图单独自动适配画幅，图片大小不代表设备间的真实比例。manifest 的 dimensions_blocks_xyz 使用最终作者几何包围盒除以 16，贴图留白和 visible_bounds 均不参与该尺寸。

## 风格观察

参考时关注体块层级、机械连接、分段护罩、深色凹槽、喷口或炮口结构，以及原贴图上的像素高光与板缝。推进器以喷口、框架、外罩分层，炮塔以底座、回转体、俯仰结构和炮管分层，固定武器强调纵向导轨、线圈、散热和炮口识别。实际配色以各款原始贴图为依据。

新增模型应沿用项目骨骼命名和动态挂点接口。先阅读相应 Model、GeoRenderer、FirePointLayer 与动画文件，再选择具体实现，不从静态预览推断动态轴。

## 复现

在 VSIE 项目根目录运行 tools/render_builtin_geckolib_reference.py，Python 依赖 NumPy 和 Pillow。脚本复用 tools/inspect_vehicle_seat_geometry.py 的骨骼及立方体变换，不启动 Minecraft，不修改资源。输出固定到 output/builtin_geckolib_reference_2026-12-04，复跑会覆盖同名参考图。

离线渲染使用原始贴图和深度缓冲，光照为工作室近似，透明度采用阈值裁切。它用于形状、配色、UV 与细节参考，游戏中的发光层、实时透明混合、动态特效需另行参照运行时代码。
"""
    (OUT/'README.md').write_text(readme,encoding='utf-8')
    assert len(manifest)==17
    assert len(list(OUT.glob('*/sheet.png')))==17
    print('DONE',OUT,flush=True)

if __name__=='__main__':
    main()

