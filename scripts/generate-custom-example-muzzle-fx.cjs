// Derive independent muzzle flashes from the actual heavy electromagnetic turret's arc_spark FX.
const fs=require('node:fs'),path=require('node:path'),zlib=require('node:zlib'),crypto=require('node:crypto');
const {decode,encode}=require('./photon-nbt.cjs');
const root=path.resolve(__dirname,'..');
const variants=[
 {id:'custom_double_frost_fire',duration:4,life:10,rate:8,speed:7.5,radius:.5,angle:14,color:[.24,.72,1]},
 {id:'custom_triple_amber_fire',duration:5,life:11,rate:12,speed:8,radius:.5,angle:18,color:[1,.57,.16]},
 {id:'custom_weapon_violet_fire',duration:4,life:9,rate:9,speed:9,radius:.5,angle:10,color:[.67,.30,1]}
];
const floats=values=>({type:9,value:{child:5,items:values.map(Math.fround)}});
for(const v of variants) {
 const runtime=decode(fs.readFileSync(path.join(root,'src/main/resources/assets/vsie/fx/arc_spark.fx')));
 const emitter=runtime.value.fxData.value.fxObjects.value.items[0].data.value;
 emitter.name.value=v.id;
 const hash=crypto.createHash('sha256').update(v.id).digest('hex');
 emitter.transform.value.id.value=hash.slice(0,8)+'-'+hash.slice(8,12)+'-4'+hash.slice(13,16)+'-a'+hash.slice(17,20)+'-'+hash.slice(20,32);
 const c=emitter.config.value;
 // Normalize the cone base to one block across; each muzzle binding supplies its measured world width.
 c.duration.value=v.duration;c.looping.value=0;
 c.startLifetime.value.data.value.number.value=v.life;
 c.startSpeed.value.data.value.number.value=Math.fround(v.speed);
 c.emission.value.emissionRate.value.data.value.number.value=v.rate;
 c.shape.value.shape.value.data.value.radius.value=Math.fround(v.radius);
 c.shape.value.shape.value.data.value.angle.value=v.angle;
 // Tint at birth and tint trail vertices explicitly; lifetime curves control opacity without bleaching the hue.
 const argb=(0xff000000 | (Math.round(v.color[0]*255)<<16) | (Math.round(v.color[1]*255)<<8) | Math.round(v.color[2]*255));
 c.startColor.value.data.value.number.value=argb;
 const gradient=c.colorOverLifetime.value.color.value.data.value.gradientColor.value;
 gradient.rgb=floats([0,1,1,1,1,1,1,1]);
 gradient.a=floats([0,1,.65,.85,1,0]);
 c.trails.value.inheritParticleColor.value=0;
 const trail=c.trails.value.config.value.colorOverTrail.value.data.value.gradientColor.value;
 trail.rgb=floats([0,...v.color,1,...v.color]);
 trail.a=floats([0,0,.25,.65,1,1]);
 const trailLife=c.trails.value.colorOverLifetime.value.data.value.gradientColor.value;
 trailLife.rgb=floats([0,1,1,1,1,1,1,1]);
 trailLife.a=floats([0,1,.75,.8,1,0]);
 c.trails.value.araConfig.value.initialColor.value=argb;
 c.trails.value.config.value.time.value=12;
 const project=decode(fs.readFileSync(path.join(root,'artifacts/photon/heavy_electromagnetic_condensation.fxproj')));
 // Preserve Photon project metadata; replace only its actual FX graph with the native muzzle emitter.
 project.value.data.value.fx={type:10,value:structuredClone(runtime.value)};
 const bytes=encode(runtime),exported=zlib.gzipSync(bytes);
 fs.writeFileSync(path.join(root,'artifacts/photon',v.id+'.fxproj'),encode(project));
 fs.writeFileSync(path.join(root,'artifacts/photon',v.id+'.fx'),exported);
 fs.writeFileSync(path.join(root,'src/main/resources/assets/vsie/fx',v.id+'.fx'),exported);
 console.log(v.id+': native arc_spark muzzle flash exported');
}
