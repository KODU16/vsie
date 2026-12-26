"""Compose the release banner using original artwork and offline Minecraft asset renders."""
from pathlib import Path
import json
import numpy as np
from PIL import Image, ImageFilter, ImageDraw
ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'src/main/resources/assets/vsie'
OUT=ROOT/'output/banner-v1.1.0'
OUT.mkdir(parents=True,exist_ok=True)
BITS=np.array([(0,0,0),(1,0,0),(0,1,0),(1,1,0),(0,0,1),(1,0,1),(0,1,1),(1,1,1)])
FACES={'north':[1,0,2,3],'south':[4,5,7,6],'west':[0,4,6,2],'east':[5,1,3,7],'up':[6,7,3,2],'down':[0,1,5,4]}

def render(records,texture,size,view):
    # Orthographic textured triangles retain Minecraft pixels and correct depth.
    camera=np.array(view,dtype=float);camera/=np.linalg.norm(camera)
    right=np.cross([0,1,0],camera);right/=np.linalg.norm(right)
    up=np.cross(camera,right);basis=np.array([right,-up,camera]).T
    vertices=np.concatenate([r[0] for r in records]);p=vertices@basis
    lo=p[:,:2].min(0);hi=p[:,:2].max(0)
    scale=(size-28)/max(hi-lo);center=(lo+hi)/2
    image=np.zeros((size,size,4),dtype=np.uint8);depth=np.full((size,size),-np.inf)
    light=np.array([-0.4,0.9,-0.5]);light/=np.linalg.norm(light)
    for points,uv in records:
        screen=points@basis;screen[:,:2]=(screen[:,:2]-center)*scale+size/2
        normal=np.cross(points[1]-points[0],points[2]-points[0]).astype(float)
        if np.linalg.norm(normal)<1e-8:continue
        normal/=np.linalg.norm(normal)
        # Bright studio fill keeps front-facing items legible and preserves gentle side shading.
        shade=0.94+0.16*max(0,float(normal@light))
        for indices in [(0,1,2),(0,2,3)]:
            tri=screen[list(indices)];tex=uv[list(indices)]
            x0,y0=np.maximum(0,np.floor(tri[:,:2].min(0))).astype(int)
            x1,y1=np.minimum(size-1,np.ceil(tri[:,:2].max(0))).astype(int)
            if x0>x1 or y0>y1:continue
            a,b,c=tri;den=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
            if abs(den)<1e-8:continue
            yy,xx=np.mgrid[y0:y1+1,x0:x1+1];xx=xx+.5;yy=yy+.5
            wa=((b[1]-c[1])*(xx-c[0])+(c[0]-b[0])*(yy-c[1]))/den
            wb=((c[1]-a[1])*(xx-c[0])+(a[0]-c[0])*(yy-c[1]))/den;wc=1-wa-wb
            z=wa*a[2]+wb*b[2]+wc*c[2]
            mask=(wa>=-1e-5)&(wb>=-1e-5)&(wc>=-1e-5)&(z>depth[y0:y1+1,x0:x1+1])
            tu=np.clip((wa*tex[0,0]+wb*tex[1,0]+wc*tex[2,0]).astype(int),0,texture.shape[1]-1)
            tv=np.clip((wa*tex[0,1]+wb*tex[1,1]+wc*tex[2,1]).astype(int),0,texture.shape[0]-1)
            colors=texture[tv,tu];mask&=colors[:,:,3]>128
            target=image[y0:y1+1,x0:x1+1]
            # Lift midtones before lighting so dark metal details survive on the banner.
            lit=(colors[:,:,:3][mask]/255.0)**0.88*255.0*shade
            target[mask,:3]=np.clip(lit,0,255).astype(np.uint8)
            target[mask,3]=255;depth[y0:y1+1,x0:x1+1][mask]=z[mask]
    im=Image.fromarray(image);return im.crop(im.getbbox())

def bench():
    # Read the actual Java block model, including its per-face texture coordinates.
    model=json.loads((ASSETS/'models/block/aeroie_custom_crafting_bench.json').read_text())
    texture=np.array(Image.open(ASSETS/'textures/block/aeroie_custom_crafting_bench.png').convert('RGBA'))
    records=[]
    for e in model['elements']:
        points=np.array(e['from'])+BITS*(np.array(e['to'])-e['from'])
        rotation=e.get('rotation',{});angle=np.radians(rotation.get('angle',0))
        if angle:
            axis='xyz'.index(rotation['axis']);other=[i for i in range(3) if i!=axis]
            pivot=np.array(rotation.get('origin',[8,8,8]));m=np.eye(3)
            i,j=other;m[i,i]=m[j,j]=np.cos(angle);m[i,j]=-np.sin(angle);m[j,i]=np.sin(angle)
            points=(points-pivot)@m.T+pivot
        for face,info in e['faces'].items():
            u,v,u1,v1=np.array(info['uv'])*texture.shape[0]/16
            uv=np.array([[u,v1],[u1,v1],[u1,v],[u,v]])
            uv=np.roll(uv,info.get('rotation',0)//90,axis=0)
            records.append((points[FACES[face]],uv))
    return render(records,texture,750,(-.8,.58,-1))

def item(name,view):
    # Give the genuine inventory sprite the thin edge used by Minecraft item rendering.
    tex=np.array(Image.open(ASSETS/'textures/item'/f'{name}.png').convert('RGBA'))
    h,w=tex.shape[:2];records=[]
    for y in range(h):
        for x in range(w):
            if tex[y,x,3]<128:continue
            p=np.array([x,h-y-1,0])+BITS*np.array([1,1,.75])
            for face in FACES:
                uv=np.tile([x+.5,y+.5],(4,1))
                records.append((p[FACES[face]],uv))
    return render(records,tex,430,view)

def outline(im,width=4):
    # A narrow black silhouette matches the supplied logo without adding a background.
    pad=width+3;result=Image.new('RGBA',(im.width+pad*2,im.height+pad*2))
    alpha=Image.new('L',result.size);alpha.paste(im.getchannel('A'),(pad,pad))
    rim=alpha.filter(ImageFilter.MaxFilter(width*2+1))
    black=Image.new('RGBA',result.size,(8,12,18,255));black.putalpha(rim)
    black.alpha_composite(im,(pad,pad));return black

def fit(im,box):
    im=im.copy();im.thumbnail(box,Image.Resampling.LANCZOS);return im

def put(canvas,im,cx,cy,box,angle=0):
    im=fit(im,box)
    if angle:im=im.rotate(angle,Image.Resampling.BICUBIC,expand=True)
    im=outline(im,3)
    canvas.alpha_composite(im,(round(cx-im.width/2),round(cy-im.height/2)))

def version():
    # Use the original bitmap font table; nearest-neighbor scaling preserves fixed pixels.
    data=json.loads((OUT/'minecraft-default-font.json').read_text())
    provider=next(p for p in data['providers'] if p.get('file')=='minecraft:font/ascii.png')
    atlas=Image.open(OUT/'minecraft-ascii.png').convert('RGBA');cell=atlas.width//16
    chars=''.join(provider['chars']);glyphs=[]
    for char in 'v1.1.0':
        index=chars.index(char);x=index%16*cell;y=index//16*cell
        g=atlas.crop((x,y,x+cell,y+cell));bbox=g.getbbox()
        glyphs.append(g.crop((0,0,bbox[2],cell)))
    width=sum(g.width+1 for g in glyphs)-1
    mask=Image.new('L',(width,cell));cursor=0
    for g in glyphs:mask.paste(g.getchannel('A'),(cursor,0));cursor+=g.width+1
    mask=mask.crop(mask.getbbox()).resize((width*22,7*22),Image.Resampling.NEAREST)
    text=Image.new('RGBA',mask.size,(224,246,255,255));text.putalpha(mask)
    text=outline(text,8)
    # A flat dark-red pixel frame extends 48 pixels beyond each end of the version.
    px,py=48,24
    panel=Image.new('RGBA',(text.width+px*2,text.height+py*2))
    draw=ImageDraw.Draw(panel);w,h=panel.size;cut=12
    corners=[(cut,0),(w-cut-1,0),(w-1,cut),(w-1,h-cut-1),
             (w-cut-1,h-1),(cut,h-1),(0,h-cut-1),(0,cut)]
    draw.polygon(corners,fill='#671b27',outline='#170c12',width=6)
    inset=[(cut+3,7),(w-cut-4,7),(w-8,cut+3),(w-8,h-cut-4),
           (w-cut-4,h-8),(cut+3,h-8),(7,h-cut-4),(7,cut+3)]
    draw.line(inset+[inset[0]],fill='#a23b49',width=4)
    panel.alpha_composite(text,(px,py))
    return panel

def main():
    original=Image.open(ROOT.parent/'vsie介绍/aeronautics_interstellar_transparent.png').convert('RGBA')
    canvas=Image.new('RGBA',(2440,1060))
    canvas.alpha_composite(original,(133,0))
    workbench=bench();workbench.save(OUT/'custom-crafting-bench-render.png')
    terminal=item('custom_turret_terminal',(-.27,.12,1))
    placer=item('custom_turret_placer',(.3,.15,1))
    weapon=item('custom_weapon',(-.3,.15,1))
    thruster=item('custom_thruster',(.35,.12,1))
    structure=item('world_obj_tool',(-.32,.15,1))
    # Added devices flank the centered version, leaving all original lettering readable.
    put(canvas,workbench,620,805,(400,350),-5)
    put(canvas,terminal,1904,790,(220,235),-12)
    put(canvas,placer,2101,721,(160,175),8)
    put(canvas,weapon,300,730,(148,164),12)
    put(canvas,thruster,214,492,(130,145),-16)
    put(canvas,structure,1805,960,(110,116),12)
    v=version();canvas.alpha_composite(v,((canvas.width-v.width)//2,771))
    canvas.save(OUT/'aeronautics_interstellar_v1.1.0_transparent.png')
    # Export an opaque preview separately, keeping the delivery PNG truly transparent.
    bg=Image.new('RGBA',canvas.size,(37,43,54,255));bg.alpha_composite(canvas)
    bg.convert('RGB').save(OUT/'aeronautics_interstellar_v1.1.0_dark.png')
    preview=bg.copy();preview.thumbnail((1600,1000),Image.Resampling.LANCZOS)
    preview.convert('RGB').save(OUT/'preview.jpg',quality=95)
    print(json.dumps({'size':canvas.size,'alpha':canvas.getchannel('A').getextrema(),'output':str(OUT)},ensure_ascii=False))
if __name__=='__main__':main()

