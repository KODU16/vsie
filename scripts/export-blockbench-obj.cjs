// Bake newer Blockbench cube rotations into OBJ vertices for Minecraft 1.21.1.
const fs = require('node:fs');
const path = require('node:path');
const [input, output, name] = process.argv.slice(2);
if (!input || !output || !name) throw new Error('Usage: node export-blockbench-obj.cjs input.json output-directory name');
const model = JSON.parse(fs.readFileSync(input, 'utf8'));
const obj = [`# Baked Blockbench geometry: ${name}`, `mtllib ${name}.mtl`];
const mtl = [];
for (const [key, texture] of Object.entries(model.textures)) {
  if (key === 'particle') continue;
  mtl.push(`newmtl texture_${key}`, 'Kd 1 1 1', 'Ka 0 0 0', `map_Kd ${texture}`);
}
let index = 1;
const fmt = n => Number(n.toFixed(8));
function transform(point, rotation) {
  if (!rotation) return point;
  const origin = rotation.origin || [8, 8, 8];
  let p = point.map((v, i) => v - origin[i]);
  const angles = rotation.axis ? { [rotation.axis]: rotation.angle } : rotation;
  // Blockbench uses THREE Euler XYZ: apply Z, then Y, then X to vertices.
  for (const axis of ['z', 'y', 'x']) {
    const a = (angles[axis] || 0) * Math.PI / 180, c = Math.cos(a), s = Math.sin(a);
    const [x, y, z] = p;
    p = axis === 'x' ? [x, c*y-s*z, s*y+c*z] : axis === 'y' ? [c*x+s*z, y, -s*x+c*z] : [c*x-s*y, s*x+c*y, z];
  }
  if (rotation.rescale && rotation.axis) {
    const factor = 1 / Math.cos(rotation.angle * Math.PI / 180);
    p = p.map((v, i) => 'xyz'[i] === rotation.axis ? v : v * factor);
  }
  return p.map((v, i) => v + origin[i]);
}
for (const element of model.elements) {
  const [x0,y0,z0] = element.from, [x1,y1,z1] = element.to;
  // Order matches vanilla FaceInfo, including outward-facing quad winding.
  const faces = {
    down: [[x0,y0,z1],[x0,y0,z0],[x1,y0,z0],[x1,y0,z1]],
    up: [[x0,y1,z0],[x0,y1,z1],[x1,y1,z1],[x1,y1,z0]],
    north: [[x1,y1,z0],[x1,y0,z0],[x0,y0,z0],[x0,y1,z0]],
    south: [[x0,y1,z1],[x0,y0,z1],[x1,y0,z1],[x1,y1,z1]],
    west: [[x0,y1,z0],[x0,y0,z0],[x0,y0,z1],[x0,y1,z1]],
    east: [[x1,y1,z1],[x1,y0,z1],[x1,y0,z0],[x1,y1,z0]]
  };
  for (const [direction, face] of Object.entries(element.faces)) {
    const [u0,v0,u1,v1] = face.uv;
    const uv = [[u0,v0],[u0,v1],[u1,v1],[u1,v0]];
    const shift = (face.rotation || 0) / 90;
    obj.push(`usemtl texture_${face.texture.slice(1)}`);
    for (let i = 0; i < 4; i++) {
      obj.push('v ' + transform(faces[direction][i], element.rotation).map(v => fmt(v / 16)).join(' '));
      const [u,v] = uv[(i + shift) % 4];
      obj.push(`vt ${fmt(u/16)} ${fmt(v/16)}`);
    }
    obj.push('f ' + [0,1,2,3].map(i => `${index+i}/${index+i}`).join(' '));
    index += 4;
  }
}
fs.writeFileSync(path.join(output, name+'.obj'), obj.join('\n')+'\n');
fs.writeFileSync(path.join(output, name+'.mtl'), mtl.join('\n')+'\n');
fs.writeFileSync(path.join(output, name+'.json'), JSON.stringify({
  parent: 'minecraft:block/block', loader: 'neoforge:obj',
  model: `vsie:models/block/${name}.obj`, automatic_culling: false,
  flip_v: false, emissive_ambient: false, render_type: 'minecraft:cutout',
  textures: model.textures, ...(model.display ? {display: model.display} : {})
}, null, 2)+'\n');
console.log(`${name}: ${model.elements.length} cubes, ${(index-1)/4} quads`);
