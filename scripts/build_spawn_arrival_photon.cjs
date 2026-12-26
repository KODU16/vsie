// Regenerates small color variants from the verified Photon shield ripple resource.
const fs = require('node:fs');
const zlib = require('node:zlib');
const path = require('node:path');
const codec = require('./photon-nbt.cjs');
const directory = path.resolve(__dirname, '../src/main/resources/assets/vsie/fx');
const source = codec.decode(fs.readFileSync(path.join(directory, 'shield_hit.fx')));
const tag = (object, key) => object && object[key];
const scalar = (object, key, value) => { if (tag(object, key)) object[key].value.number = value; };
const setScalar = (object, key, value) => { if (tag(object, key)) object[key].value = value; };
for (const [team, color, delay] of [
  ['friendly', -8006657, 0],
  ['enemy', -8716288, 0],
]) {
  for (const kind of ['beam', 'ring']) {
    const root = structuredClone(source);
    const data = root.value.fxData.value;
    const objects = data.fxObjects.value.items;
    const keep = objects[0];
    data.fxObjects.value.items = [keep];
    const emitter = keep.data.value;
    emitter.name.value = 'spawn_arrival_' + kind + '_' + team;
    const config = emitter.config.value;
    config.duration.value = 2;
    const start = config.startColor.value.data.value.number;
    if (start) start.value = color;
    const colorLife = config.colorOverLifetime.value._enable;
    colorLife.value = 0;
    config.trails.value._enable.value = 0;
    config.maxParticles.value = 64;
    // The server now dispatches each phase at its real event time.
    config.startDelay.value.data.value.number.value = 0;
    const name = 'spawn_entry_' + kind + '_' + team;
    const destination = path.join(directory, name + '.fx');
    fs.writeFileSync(destination, zlib.gzipSync(codec.encode(root), { level: 9 }));
    console.log(name + '.fx');
  }
}
