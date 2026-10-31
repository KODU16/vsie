#version 150

uniform sampler2D SamplerSceneColor;
uniform vec4 ColorModulator;
uniform vec4 U_ViewPort;

in vec2 texCoord0;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    // A soft white center and much weaker refractive rim share one low-cost trail draw.
    float across = texCoord0.y * 2.0 - 1.0;
    float envelope = 1.0 - smoothstep(0.55, 1.0, abs(across));
    float ripple = sin(texCoord0.x * 73.0 + across * 9.0);
    float smoke = exp(-across * across * 9.0) * (0.93 + 0.07 * ripple);
    float rim = envelope * (1.0 - smoke);
    float alpha = vertexColor.a * ColorModulator.a * max(smoke, rim * 0.15);
    if (alpha < 0.001) discard;

    vec3 scene = vec3(1.0);
    ivec2 sceneSize = textureSize(SamplerSceneColor, 0);
    if (sceneSize.x > 0 && sceneSize.y > 0) {
        vec2 viewport = max(U_ViewPort.zw, vec2(1.0));
        vec2 uv = (gl_FragCoord.xy - U_ViewPort.xy) / viewport;
        // Subpixel displacement, fading with the wake, avoids a strong glass-tube appearance.
        vec2 offset = vec2(ripple, cos(texCoord0.x * 61.0 - across * 7.0));
        offset *= 0.75 * envelope * vertexColor.a / viewport;
        scene = texture(SamplerSceneColor, clamp(uv + offset, vec2(0.001), vec2(0.999))).rgb;
    }
    fragColor = vec4(mix(scene, vec3(1.0), smoothstep(0.0, 0.4, smoke)), alpha);
}
