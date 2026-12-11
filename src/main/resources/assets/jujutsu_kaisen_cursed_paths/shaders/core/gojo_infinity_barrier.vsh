#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec3 vNormal;
out vec3 vWorldRel;
out vec2 vUv;
out float vAlphaMul;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vNormal = normalize(Color.rgb * 2.0 - 1.0);
    vWorldRel = Position;
    vUv = UV0;
    vAlphaMul = Color.a;
}
