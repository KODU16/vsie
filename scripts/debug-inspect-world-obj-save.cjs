// Read-only NBT/Sable storage inspector; never opens the save through Minecraft or writes to it.
const fs = require("node:fs"), path = require("node:path"), zlib = require("node:zlib");
const save = process.argv[2];
function parse(buffer) {
    let p = 0;
    const str = () => { const n = buffer.readUInt16BE(p); p += 2; const s = buffer.toString("utf8", p, p + n); p += n; return s; };
    const int = () => { const n = buffer.readInt32BE(p); p += 4; return n; };
    function value(type) {
        if (type === 1) return buffer.readInt8(p++);
        if (type === 2) { const n = buffer.readInt16BE(p); p += 2; return n; }
        if (type === 3) return int();
        if (type === 4) { const n = buffer.readBigInt64BE(p); p += 8; return n; }
        if (type === 5) { const n = buffer.readFloatBE(p); p += 4; return n; }
        if (type === 6) { const n = buffer.readDoubleBE(p); p += 8; return n; }
        if (type === 7) { const n = int(); const b = buffer.subarray(p, p + n); p += n; return b; }
        if (type === 8) return str();
        if (type === 9) { const t = buffer[p++], n = int(); return Array.from({length: n}, () => value(t)); }
        if (type === 10) { const o = {}; for (;;) { const t = buffer[p++]; if (!t) return o; const name = str(); o[name] = value(t); } }
        if (type === 11 || type === 12) { const n = int(); return Array.from({length: n}, () => value(type === 11 ? 3 : 4)); }
        throw new Error("Unknown NBT type " + type);
    }
    const type = buffer[p++]; str(); return value(type);
}
function inspect(root, location) {
    function visit(v, key) {
        if (!v || typeof v !== "object" || Buffer.isBuffer(v)) return;
        if (v.id === "vsie:world_obj") console.log("ANCHOR", location, key, v.x, v.y, v.z, "asset", v.Asset, "bones", v.Bones?.length);
        if (v.Name === "vsie:world_obj") console.log("PALETTE", location, key);
        if (v.Assets) console.log("ASSETS", location, v.Assets.length);
        for (const [k, child] of Object.entries(v)) visit(child, key + "/" + k);
    }
    visit(root, "");
}
const assetFile = path.join(save, "data", "aeroie_world_obj.dat");
inspect(parse(zlib.gunzipSync(fs.readFileSync(assetFile))), "aeroie_world_obj.dat");
for (const name of fs.readdirSync(path.join(save, "sublevels")).filter(n => n.endsWith(".slvls"))) {
    const file = fs.readFileSync(path.join(save, "sublevels", name));
    for (let i = 0; i < 1024; i++) {
        const span = file.readUInt32BE(i * 4); if (!span) continue;
        const offset = (span >>> 8) * 4096, size = file.readInt32BE(offset), type = file[offset + 4];
        if (type & 16) { console.log("EXTERNAL", name, i); continue; }
        inspect(parse(zlib.gunzipSync(file.subarray(offset + 5, offset + 4 + size))), name + ":" + i);
    }
}
