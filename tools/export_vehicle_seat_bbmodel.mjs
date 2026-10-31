// Follow Blockbench's Bedrock codec: mirror X coordinates and X/Y rotation, reverse top/bottom UVs.
import fs from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const output = process.argv[2];
if (!output) throw new Error('Pass the output directory.');
const assets = path.join(root,'src/main/resources/assets/vsie');
const geoPath = path.join(assets,'geo/block/vehicle_control_seat.geo.json');
const geometry = JSON.parse(await fs.readFile(geoPath,'utf8'))['minecraft:geometry'][0];
const texture = await fs.readFile(path.join(assets,'textures/block/control_seat/vehicle_gray_white_light_blue.png'));
const flipPoint = ([x,y,z]=[0,0,0]) => [-x,y,z];
const flipRotation = ([x,y,z]=[0,0,0]) => [-x,-y,z];
const groups = new Map();
const elements = [];
for (const [i,bone] of geometry.bones.entries()) groups.set(bone.name,{
    name:bone.name,uuid:crypto.randomUUID(),origin:flipPoint(bone.pivot),rotation:flipRotation(bone.rotation),
    export:true,locked:false,visibility:true,autouv:0,isOpen:true,color:i%8,children:[]
});
for (const bone of geometry.bones) {
    const group = groups.get(bone.name);
    for (const [i,cube] of (bone.cubes??[]).entries()) {
        const from = [-(cube.origin[0]+cube.size[0]),cube.origin[1],cube.origin[2]];
        const faces = {};
        for (const face of ['north','east','south','west','up','down']) {
            const source = cube.uv?.[face];
            if (!source) { faces[face]={uv:[0,0,0,0],texture:null}; continue; }
            const [x,y] = source.uv, [w,h] = source.uv_size;
            faces[face] = {uv:face==='up'||face==='down' ? [x+w,y+h,x,y] : [x,y,x+w,y+h],texture:0};
            if (source.uv_rotation) faces[face].rotation=source.uv_rotation;
        }
        const element = {name:bone.name+'_'+(i+1),type:'cube',uuid:crypto.randomUUID(),
            from,to:from.map((v,axis)=>v+cube.size[axis]),origin:flipPoint(cube.pivot),
            rotation:flipRotation(cube.rotation),inflate:cube.inflate??bone.inflate??0,
            box_uv:false,autouv:0,shade:true,export:true,locked:false,visibility:true,
            mirror_uv:cube.mirror??bone.mirror??false,faces};
        elements.push(element);
        group.children.push(element.uuid);
    }
}
const outliner = [];
for (const bone of geometry.bones) {
    const group = groups.get(bone.name);
    if (bone.parent && groups.has(bone.parent)) groups.get(bone.parent).children.push(group);
    else outliner.push(group);
}
const description = geometry.description;
const model = {meta:{format_version:'4.10',model_format:'geckolib_model',box_uv:false},
    name:'vehicle_control_seat',model_identifier:'vehicle_control_seat',geckolib_modid:'vsie',
    geckolib_model_type:'Block',resolution:{width:description.texture_width,height:description.texture_height},
    visible_box:[description.visible_bounds_width,description.visible_bounds_height,description.visible_bounds_offset?.[1]??0],
    elements,outliner,textures:[{name:'vehicle_gray_white_light_blue.png',id:'0',uuid:crypto.randomUUID(),
        width:description.texture_width,height:description.texture_height,
        uv_width:description.texture_width,uv_height:description.texture_height,
        mode:'bitmap',internal:true,saved:true,visible:true,render_mode:'default',render_sides:'auto',
        source:'data:image/png;base64,'+texture.toString('base64')}],animations:[]};
await fs.mkdir(output,{recursive:true});
await fs.writeFile(path.join(output,'vehicle_control_seat.bbmodel'),JSON.stringify(model,null,2)+'\n');
await fs.writeFile(path.join(output,'vehicle_gray_white_light_blue.png'),texture);
await fs.copyFile(geoPath,path.join(output,'vehicle_control_seat.geo.json'));
console.log('Exported '+elements.length+' editable cubes in '+groups.size+' groups, with embedded texture.');
