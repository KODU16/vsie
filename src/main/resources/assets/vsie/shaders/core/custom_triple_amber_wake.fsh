#version 150

uniform sampler2D SamplerSceneColor;
uniform vec4 ColorModulator;
uniform vec4 U_ViewPort;
in vec2 texCoord0;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    // Triple turret - amber braided condensation: a narrow white filament inside colored condensation.
    float across = texCoord0.y * 2.0 - 1.0;
    float envelope = 1.0 - smoothstep(0.58,1.0,abs(across));
    float core = exp(-across * across * 58.0);
    float haze = exp(-across * across * 7.0);
    float braid = 0.32 + 0.045 * sin(texCoord0.x * 95.0);
    float strands = exp(-pow(abs((across-braid)*9.0),2.0)) + exp(-pow(abs((across+braid)*9.0),2.0));
    float smoke = max(core * 0.78, strands * 0.48) + haze * 0.14;
    float ripple = sin(texCoord0.x * 73.0 + across * 9.0);
    float alpha = vertexColor.a * ColorModulator.a * clamp(smoke,0.0,1.0) * envelope;
    if (alpha < 0.001) discard;
    vec3 scene = vec3(1.0);
    ivec2 sceneSize = textureSize(SamplerSceneColor,0);
    if (sceneSize.x > 0 && sceneSize.y > 0) {
        vec2 viewport = max(U_ViewPort.zw,vec2(1.0));
        vec2 uv = (gl_FragCoord.xy-U_ViewPort.xy)/viewport;
        vec2 offset = vec2(ripple,cos(texCoord0.x*61.0-across*7.0));
        offset *= 0.55 * envelope * vertexColor.a / viewport;
        scene = texture(SamplerSceneColor,clamp(uv+offset,vec2(0.001),vec2(0.999))).rgb;
    }
    vec3 vapor = mix(vec3(1.0, 0.84, 0.59),vec3(1.0),core*0.82);
    fragColor = vec4(mix(scene,vapor,0.76+0.24*core),alpha);
}
