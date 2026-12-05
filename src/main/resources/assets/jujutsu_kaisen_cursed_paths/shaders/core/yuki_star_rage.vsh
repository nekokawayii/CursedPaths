#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float EffectTime;
uniform float EffectProgress;
uniform float EffectMode;
uniform vec3 OriginPos;

out vec4 vColor;
out vec2 vUv;
out vec3 vViewPos;

void main() {
    vec3 p = Position;
    vec3 local = p - OriginPos;
    float dist = length(local);
    vec3 radDir = dist > 0.0001 ? (local / dist) : vec3(0.0, 1.0, 0.0);

    // Mode 0: 3D 马赫空爆锥壳高频冲击涟漪
    if (EffectMode < 0.5) {
        float wave = sin(UV0.y * 18.0 - EffectTime * 22.0) * sin(UV0.x * 12.56637 + EffectTime * 8.0);
        p += radDir * (wave * 0.055 * (1.0 - EffectProgress * 0.5));
    }
    // Mode 4: 天崩重轰蓄势奇点脉动
    else if (EffectMode > 3.5 && EffectMode < 4.5) {
        float throb = sin(EffectTime * 32.0 + local.y * 5.0 + local.x * 5.0) * 0.045;
        p += radDir * throb;
    }
    // Mode 5: 天崩重轰空间破碎撕裂抖动
    else if (EffectMode > 4.5 && EffectMode < 5.5) {
        float shatter = sin(UV0.x * 25.1327 + EffectTime * 24.0) * cos(UV0.y * 14.0 - EffectTime * 18.0);
        p += radDir * (shatter * 0.095 * (1.0 - EffectProgress * 0.4));
    }

    vec4 mvPos = ModelViewMat * vec4(p, 1.0);
    gl_Position = ProjMat * mvPos;
    vColor = Color;
    vUv = UV0;
    vViewPos = mvPos.xyz;
}
