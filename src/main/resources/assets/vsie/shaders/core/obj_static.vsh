#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 ObjPose;
uniform mat3 ObjNormal;
uniform vec2 ObjLight;
uniform int FogShape;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
out float vertexDistance;
out vec4 vertexColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;

void main() {
    // Match the native entity shader after moving CPU pose/light work into per-draw uniforms.
    vec4 position = ObjPose * vec4(Position, 1.0);
    gl_Position = ProjMat * ModelViewMat * position;
    vertexDistance = fog_distance(position.xyz, FogShape);
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction,
                                     normalize(ObjNormal * Normal), Color);
    ivec2 light = UV2.x > 0 ? UV2 : ivec2(ObjLight);
    lightMapColor = texelFetch(Sampler2, light / 16, 0);
    overlayColor = texelFetch(Sampler1, UV1, 0);
    texCoord0 = UV0;
}
