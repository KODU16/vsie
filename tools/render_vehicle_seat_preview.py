"""Depth-buffered offline textured preview. Does not start Minecraft or load a mod JAR."""
import json
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw
from inspect_vehicle_seat_geometry import face_records

root=Path(__file__).resolve().parents[1]
assets=root/'src/main/resources/assets/vsie'
model=json.loads((assets/'geo/block/vehicle_control_seat.geo.json').read_text(encoding='utf-8'))['minecraft:geometry'][0]
texture=np.array(Image.open(assets/'textures/block/control_seat/vehicle_gray_white_light_blue.png').convert('RGBA'))
records=face_records(model)

def render(records,size,view,zoom=None):
    camera=np.array(view,dtype=float); camera/=np.linalg.norm(camera)
    right=np.cross([0,1,0],camera);right/=np.linalg.norm(right)
    up=np.cross(camera,right)
    vertices=np.concatenate([r['points'] for r in records]); p=vertices @ np.array([right,-up,camera]).T
    lo=p[:,:2].min(0);hi=p[:,:2].max(0)
    scale=min((size-60)/(hi-lo))
    center=(lo+hi)/2
    if zoom:
        point,scale=zoom;center=np.array(point) @ np.array([right,-up]).T
    image=np.full((size,size,3),(31,37,46),dtype=np.uint8)
    depth=np.full((size,size),-np.inf)
    light=np.array([-0.4,0.85,0.3]);light/=np.linalg.norm(light)
    for r in records:
        points=r['points']; screen=points @ np.array([right,-up,camera]).T
        screen[:,:2]=(screen[:,:2]-center)*scale+size/2
        uv=r['uv'];u,v=uv['uv'];w,h=uv['uv_size']
        coords=np.array([[u,v+h],[u+w,v+h],[u+w,v],[u,v]],dtype=float)
        if r['face'] in ('up','down'): coords=coords[[2,3,0,1]]
        normal=-np.cross(points[1]-points[0],points[2]-points[0]);normal/=np.linalg.norm(normal)
        # A soft studio light makes the original palette and added pixel bevels easy to compare.
        shade=0.72+0.28*max(0,float(normal@light))
        for indices in [(0,1,2),(0,2,3)]:
            triangle=screen[list(indices)];uvs=coords[list(indices)]
            x0,y0=np.maximum(0,np.floor(triangle[:,:2].min(0))).astype(int)
            x1,y1=np.minimum(size-1,np.ceil(triangle[:,:2].max(0))).astype(int)
            if x0>x1 or y0>y1:continue
            a,b,c=triangle
            denominator=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
            if abs(denominator)<1e-8:continue
            yy,xx=np.mgrid[y0:y1+1,x0:x1+1];xx=xx+0.5;yy=yy+0.5
            wa=((b[1]-c[1])*(xx-c[0])+(c[0]-b[0])*(yy-c[1]))/denominator
            wb=((c[1]-a[1])*(xx-c[0])+(a[0]-c[0])*(yy-c[1]))/denominator
            wc=1-wa-wb
            z=wa*a[2]+wb*b[2]+wc*c[2]
            mask=(wa>=-1e-5)&(wb>=-1e-5)&(wc>=-1e-5)&(z>depth[y0:y1+1,x0:x1+1])
            tu=np.clip((wa*uvs[0,0]+wb*uvs[1,0]+wc*uvs[2,0]).astype(int),0,texture.shape[1]-1)
            tv=np.clip((wa*uvs[0,1]+wb*uvs[1,1]+wc*uvs[2,1]).astype(int),0,texture.shape[0]-1)
            colors=texture[tv,tu];mask &= colors[:,:,3]>128
            image[y0:y1+1,x0:x1+1][mask]=np.clip(colors[:,:,:3][mask]*shade,0,255).astype(np.uint8)
            depth[y0:y1+1,x0:x1+1][mask]=z[mask]
    return Image.fromarray(image)

image=Image.new('RGB',(1800,900),(31,37,46))
image.paste(render(records,900,(-0.8,0.5,-0.8)),(0,0))
image.paste(render([r for r in records if r['bone'].startswith('vehicle_')],900,(0.7,0.4,0.9)),(900,0))
output=Path(sys.argv[1]);output.parent.mkdir(parents=True,exist_ok=True);image.save(output)
print(output)
