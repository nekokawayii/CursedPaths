#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float EffectTime;
uniform vec3 OriginPos;

out vec4 vColor;
out vec2 vUv;
out vec3 vViewPos;

void main() {
    vec3 p = Position;
    vec3 local = p - OriginPos;
    float dist = length(local);
    vec3 radDir = dist > 0.0001 ? (local / dist) : vec3(0.0, 1.0, 0.0);
    // 假想质量灌注时的轻微骨节脉动
    float pulse = sin(UV0.x * 37.699 - EffectTime * 12.0) * 0.022;
    p += radDir * pulse;

    vec4 mvPos = ModelViewMat * vec4(p, 1.0);
    gl_Position = ProjMat * mvPos;
    vColor = Color;
    vUv = UV0;
    vViewPos = mvPos.xyz;
}
