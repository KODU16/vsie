"""Build detailed vehicle-seat geometry and a packed atlas while preserving the supplied seat body."""
import json
import math
import sys
from pathlib import Path
from PIL import Image
import numpy as np
from inspect_vehicle_seat_geometry import vertices, FACES

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'src/main/resources/assets/vsie'
SOURCE=Path(sys.argv[1])
geometry=json.loads((SOURCE/'control_seat.geo.json').read_text(encoding='utf-8'))
model=geometry['minecraft:geometry'][0]
model['description']['identifier']='geometry.vehicle_control_seat'
atlas=Image.open(SOURCE/'textureseatB(灰白浅蓝).png').convert('RGBA')
# The authored seat occupies the upper atlas. Reserve separate, padded face islands below it.
for bone in model['bones']:
    for cube in bone.get('cubes',[]):
        for face in cube.get('uv',{}).values():
            if max(face['uv'][1],face['uv'][1]+face['uv_size'][1])>=240:
                raise ValueError('The source atlas now uses the reserved UV area.')
if atlas.crop((0,240,484,512)).getbbox():
    raise ValueError('Reserved atlas pixels are no longer empty.')
materials={'white':(186,200,209),'metal':(137,153,167),'dark':(43,43,52),
           'rubber':(37,40,48),'blue':(120,174,202),'screen':(27,47,62)}
cursor_x=2; cursor_y=244; row_height=0; serial=0

def face_texture(w,h,material,role,face,seed):
    # Match the original seat: continuous, low-contrast shading in the part's own material color.
    # No colored flecks, corner bolts, bright badges, random noise or contrasting stripes.
    base=materials[material]; image=Image.new('RGBA',(w,h)); pixels=image.load()
    part_tone=(seed//97)%3-1
    face_tone={'up':2,'down':-2,'north':-1,'south':1,'east':-1,'west':0}[face]
    for y in range(h):
        ny=y/max(1,h-1)
        for x in range(w):
            nx=x/max(1,w-1)
            # Broad lighting changes replace isolated light/dark pixels; all channels shift together.
            gradient=round(3*(0.5-ny)+1.5*(0.5-nx))
            bevel=1 if (x==0 or y==0) else -1 if (x==w-1 or y==h-1) else 0
            value=max(-6,min(6,part_tone+face_tone+gradient+bevel))
            pixels[x,y]=tuple(max(0,min(255,c+value)) for c in base)+(255,)
    return image

def allocate(w,h,material,role,face,index):
    global cursor_x,cursor_y,row_height
    # Preserve the existing UV density and layout so editable models keep their current face mapping.
    w=max(1,round(w*2)); h=max(1,round(h*2))
    if cursor_x+w+2>480:
        cursor_x=2; cursor_y+=row_height+4; row_height=0
    if cursor_y+h+2>512: raise ValueError('Vehicle UV atlas overflow.')
    image=face_texture(w,h,material,role,face,index*97+len(face)*11)
    atlas.paste(image,(cursor_x,cursor_y))
    # Duplicate edge pixels into a one-texel gutter to avoid neighboring islands bleeding at a distance.
    atlas.paste(image.crop((0,0,w,1)),(cursor_x,cursor_y-1))
    atlas.paste(image.crop((0,h-1,w,h)),(cursor_x,cursor_y+h))
    atlas.paste(image.crop((0,0,1,h)),(cursor_x-1,cursor_y))
    atlas.paste(image.crop((w-1,0,w,h)),(cursor_x+w,cursor_y))
    uv={'uv':[cursor_x,cursor_y],'uv_size':[w,h]}
    cursor_x+=w+4; row_height=max(row_height,h)
    return uv

def cube(origin,size,material,role='',**extra):
    global serial
    serial+=1; sx,sy,sz=size
    dimensions={'north':(sx,sy),'south':(sx,sy),'east':(sz,sy),'west':(sz,sy),'up':(sx,sz),'down':(sx,sz)}
    # Deliberate sub-pixel relief separates interlocking shells/rim ends; avoid shared depth planes.
    result={'origin':origin,'size':size,'inflate':round(0.025+serial*0.0023,5),
            'uv':{face:allocate(w,h,material,role,face,serial) for face,(w,h) in dimensions.items()}}
    result.update(extra)
    return result

column=[]
for x in [-6,4]:
    column.append(cube([x,3,-18],[2,3,14],'metal','rail'))
    column.append(cube([x,6,-17],[2,1,12],'white','rail'))
    # Rear mounting shoes visually tie the new frame into the existing seat base.
    column.append(cube([x-0.4,2,-6],[3,2,3],'dark'))
column += [cube([-6,3,-20],[12,2,3],'dark','crossbar'),
           cube([-5,5,-20],[10,1,3],'white','crossbar'),
           cube([-3,6,-20],[6,2,4],'white'),
           cube([-2,8,-19],[4,6,3],'metal','column'),
           cube([-2.5,9,-19.7],[5,4,1],'white','vent'),
           cube([-3,14,-19],[6,2,4],'white','column'),
           cube([-1,15,-18],[2,3,2],'dark',pivot=[0,16,-17],rotation=[-15,0,0])]
for x,angle in [(-3,25),(2,-25)]:
    column.append(cube([x,6,-18],[1,5,2],'metal',pivot=[x+0.5,7,-17],rotation=[0,0,angle]))
model['bones'].append({'name':'vehicle_steering_column','pivot':[0,0,0],'cubes':column})

rim=[]
for i in range(12):
    rim.append(cube([-1.5,22,-18],[3,2,2],'rubber','marker' if i==0 else 'grip',
                    pivot=[0,18,-17],rotation=[0,0,i*30]))
model['bones'].append({'name':'vehicle_steering_wheel','pivot':[0,18,-17],'rotation':[-15,0,0],'cubes':rim})
controls=[]
for i in range(3):
    controls.append(cube([-0.5,13,-17.4],[1,5,1],'metal',pivot=[0,18,-17],rotation=[0,0,i*120]))
controls += [cube([-2,16,-18.6],[4,4,3],'dark'),
             cube([-2,16,-19.3],[4,4,1],'white','hub'),
             cube([-1,17,-20.1],[2,2,1],'blue','hub'),
             cube([-4,17,-18.2],[2,2,1],'white'),
             cube([2,17,-18.2],[2,2,1],'white'),
             cube([-3.5,17.4,-18.9],[1,1,1],'screen'),
             cube([2.5,17.4,-18.9],[1,1,1],'screen')]
# Controls had an identity local transform, so flattening them preserves the exact neutral pose.
# Only the wheel and its controls merge; the column and all source seat bones remain separate.
model['bones'][-1]['cubes'].extend(controls)
# Omit fully buried new faces instead of spending GPU work on internal mounting joints.
bones={b['name']:b for b in model['bones']}
volumes=[]
for bone in model['bones']:
    for index,part in enumerate(bone.get('cubes',[])):
        points=vertices(part,bone,bones)
        basis=np.stack((points[1]-points[0],points[2]-points[0],points[4]-points[0]),axis=1)
        if abs(np.linalg.det(basis))>1e-8:
            volumes.append(((bone['name'],index),np.linalg.inv(basis),points[0]))
removed_faces=0
for bone in model['bones']:
    if not bone['name'].startswith('vehicle_'): continue
    for index,part in enumerate(bone['cubes']):
        points=vertices(part,bone,bones)
        for face,indices in FACES.items():
            for key,inverse,origin in volumes:
                if key==(bone['name'],index): continue
                # Moving and stationary parts cannot occlude each other's faces permanently.
                if (key[0]=='vehicle_steering_wheel') != (bone['name']=='vehicle_steering_wheel'): continue
                local=(points[indices]-origin) @ inverse.T
                if np.all(local>1e-6) and np.all(local<1-1e-6):
                    part['uv'].pop(face,None);removed_faces+=1;break
# Texture-only maintenance must not overwrite an already edited or animated geometry file.
if '--texture-only' not in sys.argv:
    (ASSETS/'geo/block/vehicle_control_seat.geo.json').write_text(json.dumps(geometry,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
atlas.save(ASSETS/'textures/block/control_seat/vehicle_gray_white_light_blue.png')
print(json.dumps({'newCubes':serial,'totalCubes':sum(len(b.get('cubes',[])) for b in model['bones']),
                  'atlasBottom':cursor_y+row_height,'textureSize':atlas.size,'removedHiddenFaces':removed_faces}))
