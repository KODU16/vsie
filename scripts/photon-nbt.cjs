// Lossless typed NBT codec for regenerating Photon assets offline, without launching Minecraft.
const fs = require('node:fs');
const zlib = require('node:zlib');
function decode(buffer) {
    if (buffer[0] === 31 && buffer[1] === 139) buffer = zlib.gunzipSync(buffer);
    let p = 0;
    const number = (method, size) => { const v = buffer[method](p); p += size; return v; };
    const string = () => { const n = number('readUInt16BE', 2); const s = buffer.toString('utf8', p, p + n); p += n; return s; };
    function payload(type) {
        if (type === 1) return number('readInt8', 1);
        if (type === 2) return number('readInt16BE', 2);
        if (type === 3) return number('readInt32BE', 4);
        if (type === 4) return number('readBigInt64BE', 8);
        if (type === 5) return number('readFloatBE', 4);
        if (type === 6) return number('readDoubleBE', 8);
        if (type === 8) return string();
        if (type === 9) { const child = number('readUInt8', 1), n = number('readInt32BE', 4); return {child, items: Array.from({length: n}, () => payload(child))}; }
        if (type === 10) { const result = {}; for (;;) { const t = number('readUInt8', 1); if (!t) return result; const name = string(); result[name] = {type: t, value: payload(t)}; } }
        if ([7, 11, 12].includes(type)) { const n = number('readInt32BE', 4); return Array.from({length: n}, () => payload({7: 1, 11: 3, 12: 4}[type])); }
        throw new Error('Unsupported tag ' + type);
    }
    const type = number('readUInt8', 1), name = string(), value = payload(type);
    if (p !== buffer.length) throw new Error('Trailing NBT bytes');
    return {type, name, value};
}
function encode(root) {
    const parts = [];
    function number(method, size, v) { const b = Buffer.alloc(size); b[method](v); parts.push(b); }
    function string(v) { const b = Buffer.from(v, 'utf8'); number('writeUInt16BE', 2, b.length); parts.push(b); }
    function payload(type, v) {
        const scalar = {1: ['writeInt8', 1], 2: ['writeInt16BE', 2], 3: ['writeInt32BE', 4], 4: ['writeBigInt64BE', 8], 5: ['writeFloatBE', 4], 6: ['writeDoubleBE', 8]};
        if (scalar[type]) return number(...scalar[type], v);
        if (type === 8) return string(v);
        if (type === 9) { number('writeUInt8', 1, v.child); number('writeInt32BE', 4, v.items.length); for (const item of v.items) payload(v.child, item); return; }
        if (type === 10) { for (const [k, tag] of Object.entries(v)) { number('writeUInt8', 1, tag.type); string(k); payload(tag.type, tag.value); } number('writeUInt8', 1, 0); return; }
        if ([7, 11, 12].includes(type)) { number('writeInt32BE', 4, v.length); for (const item of v) payload({7: 1, 11: 3, 12: 4}[type], item); return; }
        throw new Error('Unsupported tag ' + type);
    }
    number('writeUInt8', 1, root.type); string(root.name ?? ''); payload(root.type, root.value);
    return Buffer.concat(parts);
}
function plain(tag) {
    if (tag.type === 10) return Object.fromEntries(Object.entries(tag.value).map(([k, v]) => [k, plain(v)]));
    if (tag.type === 9) return tag.value.items.map(v => plain({type: tag.value.child, value: v}));
    return tag.value;
}
module.exports = {decode, encode, plain};
if (require.main === module) console.log(JSON.stringify(plain(decode(fs.readFileSync(process.argv[2]))), (_, v) => typeof v === 'bigint' ? String(v) : v, 2));
