// Build three editable native Photon trails; shader geometry distinguishes them without extra emitters.
const fs=require('node:fs'),path=require('node:path'),zlib=require('node:zlib');
const {decode,encode}=require('./photon-nbt.cjs');
const root=path.resolve(__dirname,'..');
const tag=(type,value)=>({type,value});
const floats=values=>tag(9,{child:5,items:values.map(Math.fround)});
const variants=[
 {id:'custom_double_frost_wake',label:'Double turret - frost twin filament',ticks:40,low:.035,wide:.46,tint:'vec3(0.68, 0.89, 1.0)',mode:0},
 {id:'custom_triple_amber_wake',label:'Triple turret - amber braided condensation',ticks:54,low:.055,wide:.72,tint:'vec3(1.0, 0.84, 0.59)',mode:1},
 {id:'custom_weapon_violet_wake',label:'Electromagnetic weapon - violet needle',ticks:64,low:.02,wide:.30,tint:'vec3(0.83, 0.72, 1.0)',mode:2}
];
for(const v of variants) {
 const project=decode(fs.readFileSync(path.join(root,'artifacts/photon/heavy_electromagnetic_condensation.fxproj')));
 // Keep Photon's fx_project metadata discriminator intact so the project opens in its native editor.
 const fx=project.value.data.value.fx;
 const object=fx.value.fxData.value.fxObjects.value.items[0].data.value;
 object.name.value=v.id;
 // Stable IDs make regeneration reproducible while keeping the three projects independent.
 const idHash=require('node:crypto').createHash('sha256').update(v.id).digest('hex');
 object.transform.value.id.value=idHash.slice(0,8)+'-'+idHash.slice(8,12)+'-4'+idHash.slice(13,16)+'-a'+idHash.slice(17,20)+'-'+idHash.slice(20,32);
 const c=object.config.value;
 c.time.value=v.ticks;c.duration.value=v.ticks;c.minVertexDistance.value=.18;
 c.widthOverTrail.value.data.value.lower.value=Math.fround(v.low);
 c.widthOverTrail.value.data.value.upper.value=Math.fround(v.wide);
 // Tail fades smoothly; front stays white-bright rather than using an opaque luminous tube.
 c.colorOverTrail.value.data.value.gradientColor.value.a=floats([0,0,.12,.12,.35,.45,1,.82]);
 // Retain refraction, then draw a standard Photon texture pass for shader-pack compatible trail visibility.
 const spark=decode(fs.readFileSync(path.join(root,'src/main/resources/assets/vsie/fx/arc_spark.fx')));
 const nativePass=structuredClone(spark.value.fxData.value.fxObjects.value.items[0].data.value.config.value.trails.value.config.value.renderer.value.materials.value.payload.value.items[0]);
 nativePass.depthTest.value=1;nativePass.depthMask.value=0;nativePass.cull.value=0;
 c.renderer.value.materials.value.payload.value.items.push(nativePass);
 c.renderer.value.materials.value.uid.value=2;
 const palette=[[.24,.72,1],[1,.57,.16],[.67,.30,1]][v.mode];
 c.colorOverTrail.value.data.value.gradientColor.value.rgb=floats([0,...palette,1,...palette]);
 const pass=c.renderer.value.materials.value.payload.value.items[0];
 pass.material.value.data.value.shaderLocation.value='vsie:'+v.id;
 pass.depthTest.value=1;pass.depthMask.value=0;pass.cull.value=0;
 const bytes=encode({type:10,name:'',value:fx.value});
 const out=path.join(root,'artifacts/photon');
 fs.writeFileSync(path.join(out,v.id+'.fxproj'),encode(project));
 fs.writeFileSync(path.join(out,v.id+'.fx'),zlib.gzipSync(bytes));
 fs.writeFileSync(path.join(root,'src/main/resources/assets/vsie/fx',v.id+'.fx'),zlib.gzipSync(bytes));
 // Preserve the reference's depth-tested, softly refractive vapor with distinct transverse profiles.
 const profile=[
  'float filaments = exp(-pow(abs((across-0.25)*10.0),2.0)) + exp(-pow(abs((across+0.25)*10.0),2.0));\n    float smoke = max(core * 0.35, filaments * 0.68) + haze * 0.16;',
  'float braid = 0.32 + 0.045 * sin(texCoord0.x * 95.0);\n    float strands = exp(-pow(abs((across-braid)*9.0),2.0)) + exp(-pow(abs((across+braid)*9.0),2.0));\n    float smoke = max(core * 0.78, strands * 0.48) + haze * 0.14;',
  'float chevron = 0.88 + 0.12 * sin(texCoord0.x * 145.0 + abs(across) * 11.0);\n    float smoke = core * chevron + haze * 0.19;'
 ][v.mode].replaceAll('\\n','\n');
 const fragment='#version 150\n\nuniform sampler2D SamplerSceneColor;\nuniform vec4 ColorModulator;\nuniform vec4 U_ViewPort;\nin vec2 texCoord0;\nin vec4 vertexColor;\nout vec4 fragColor;\n\nvoid main() {\n    // '+v.label+': a narrow white filament inside colored condensation.\n    float across = texCoord0.y * 2.0 - 1.0;\n    float envelope = 1.0 - smoothstep(0.58,1.0,abs(across));\n    float core = exp(-across * across * 58.0);\n    float haze = exp(-across * across * 7.0);\n    '+profile+'\n    float ripple = sin(texCoord0.x * 73.0 + across * 9.0);\n    float alpha = vertexColor.a * ColorModulator.a * clamp(smoke,0.0,1.0) * envelope;\n    if (alpha < 0.001) discard;\n    vec3 scene = vec3(1.0);\n    ivec2 sceneSize = textureSize(SamplerSceneColor,0);\n    if (sceneSize.x > 0 && sceneSize.y > 0) {\n        vec2 viewport = max(U_ViewPort.zw,vec2(1.0));\n        vec2 uv = (gl_FragCoord.xy-U_ViewPort.xy)/viewport;\n        vec2 offset = vec2(ripple,cos(texCoord0.x*61.0-across*7.0));\n        offset *= 0.55 * envelope * vertexColor.a / viewport;\n        scene = texture(SamplerSceneColor,clamp(uv+offset,vec2(0.001),vec2(0.999))).rgb;\n    }\n    vec3 vapor = mix('+v.tint+',vec3(1.0),core*0.82);\n    fragColor = vec4(mix(scene,vapor,0.76+0.24*core),alpha);\n}\n';
 const shader=JSON.parse(fs.readFileSync(path.join(root,'src/main/resources/assets/vsie/shaders/core/heavy_electromagnetic_wake.json'),'utf8'));
 shader.fragment='vsie:'+v.id;
 const shaderDir=path.join(root,'src/main/resources/assets/vsie/shaders/core');
 fs.writeFileSync(path.join(shaderDir,v.id+'.json'),JSON.stringify(shader,null,2)+'\n');
 fs.writeFileSync(path.join(shaderDir,v.id+'.fsh'),fragment);
 console.log(v.id+': '+v.ticks+' ticks; editable project and exported FX generated');
}
