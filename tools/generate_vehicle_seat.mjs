// Geometry and pixel-accurate atlas are built together so editable UVs always match the packaged model.
import { spawnSync } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
if (!process.argv[2]) throw new Error('Pass the source control_seat.geo directory.');
const result=spawnSync(process.argv[3]||process.env.AEROIE_PYTHON||'python',
    [path.join(root,'tools/build_vehicle_seat.py'),process.argv[2]],{encoding:'utf8'});
if (result.status!==0) throw new Error(result.stderr||String(result.error));
console.log(result.stdout.trim());
