// Regenerate the runtime FX and editable project from a typed Photon TrailEmitter template.
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');
const assert = require('node:assert/strict');
const {decode, encode, plain} = require('./photon-nbt.cjs');
const root = path.resolve(__dirname, '..');
const project = decode(fs.readFileSync(path.join(root, 'artifacts/photon/aeroie_projectile_trail.fxproj')));
const fx = project.value.data.value.fx;
const objects = fx.value.fxData.value.fxObjects.value.items;
const data = objects[0].data.value;
const config = data.config.value;
data.name.value = 'aeroie_heavy_electromagnetic_condensation';
data.transform.value.id.value = 'eb988125-0545-4a93-b0e8-b53ffdd60e33';
config.time.value = 80;
config.duration.value = 80;
config.minVertexDistance.value = 0.25;
const tag = (type, value) => ({type, value});
const floatList = values => tag(9, {child: 5, items: values.map(Math.fround)});
// Photon indexes trails from the oldest tail (0) to the newest head (1).
// The final quarter of an 80-tick history is the soft dissolution zone, after 60 ticks retained.
config.widthOverTrail = tag(10, {
    type: tag(8, 'curve'), data: tag(10, {
        min: tag(5, 0), max: tag(5, 2), lower: tag(5, Math.fround(0.18)), upper: tag(5, Math.fround(1.2)),
        xAxis: tag(8, 'trail'), yAxis: tag(8, 'width'), lockControlPoint: tag(1, 1),
        curves: tag(9, {child: 9, items: [floatList([0,1,1/3,2/3,2/3,1/3,1,0]).value]})
    })
});
config.colorOverTrail = tag(10, {
    type: tag(8, 'gradient'), data: tag(10, {gradientColor: tag(10, {
        rgb: floatList([0,1,1,1,1,1,1,1]),
        a: floatList([0,0,0.125,0.225,0.25,0.45,1,0.9])
    })})
});
// Native TrailEmitter curves/materials only: the exported FX requires no special Java aging hook.
const pass = config.renderer.value.materials.value.payload.value.items[0];
pass.material = {type: 10, value: {
    type: {type: 8, value: 'custom_shader'},
    data: {type: 10, value: {shaderLocation: {type: 8, value: 'vsie:heavy_electromagnetic_wake'}}}
}};
pass.depthTest.value = 1;
pass.depthMask.value = 0;
pass.cull.value = 0;
const runtime = {type: 10, name: '', value: fx.value};
const runtimeBytes = encode(runtime);
assert.deepEqual(plain(decode(runtimeBytes)), plain(runtime));
assert.equal(objects.length, 1);
assert.equal(config.startDelay.value, 0);
assert.equal(config.looping.value, 1);
assert.equal(config.smoothInterpolation.value, 0);
const runtimePath = path.join(root, 'src/main/resources/assets/vsie/fx/heavy_electromagnetic_bullet.fx');
const exportedFxPath = path.join(root, 'artifacts/photon/heavy_electromagnetic_condensation.fx');
const projectPath = path.join(root, 'artifacts/photon/heavy_electromagnetic_condensation.fxproj');
const shaderPath = path.join(root, 'src/main/resources/assets/vsie/shaders/core/heavy_electromagnetic_wake');
const shader = JSON.parse(fs.readFileSync(shaderPath + '.json', 'utf8'));
assert(shader.samplers.some(s => s.name === 'SamplerSceneColor'));
assert(fs.readFileSync(shaderPath + '.fsh', 'utf8').includes('texture(SamplerSceneColor'));
// Check mode validates checked-in binary assets without rewriting them.
if (process.argv.includes('--check')) {
    assert.deepEqual(encode(decode(fs.readFileSync(runtimePath))), runtimeBytes);
    assert.deepEqual(fs.readFileSync(exportedFxPath), fs.readFileSync(runtimePath));
    assert.deepEqual(fs.readFileSync(projectPath), encode(project));
    console.log('Runtime FX, editable project, and refractive shader references agree.');
} else {
    fs.writeFileSync(runtimePath, zlib.gzipSync(runtimeBytes));
    fs.writeFileSync(exportedFxPath, fs.readFileSync(runtimePath));
    fs.writeFileSync(projectPath, encode(project));
    console.log('Generated a native TrailEmitter: 80-tick history, oldest quarter fading out.');
}
