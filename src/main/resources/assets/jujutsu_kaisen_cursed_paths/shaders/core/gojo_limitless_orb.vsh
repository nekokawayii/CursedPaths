#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float EffectTime;
uniform float EffectMode;

out vec3 vNormal;
out vec3 vViewNormal;
out vec3 vViewPos;
out vec2 vUv;
out float vAlpha;

void main() {
    vec3 n = normalize(Color.rgb * 2.0 - 1.0);
    vec3 pos = Position;
    // 苍（Mode 0）与茈（Mode 2）：平滑火焰状跳动顶点位移（限幅避免内凹折痕）
    if (EffectMode < 0.5 || (EffectMode >= 1.5 && EffectMode < 2.5)) {
        float t = EffectTime * 4.6;
        float w1 = sin(n.x * 5.2 + t * 1.4 + n.y * 2.8) * cos(n.z * 5.0 - t * 1.2);
        float w2 = sin(n.y * 8.2 - t * 2.6 + n.x * 4.2) * 0.55;
        float w3 = cos((n.x - n.z) * 6.8 + t * 2.0) * 0.30;
        float raw = max(0.0, n.y * 0.40 + 0.60) * (w1 * 0.14 + w2 * 0.10 + w3 * 0.06);
        float lick = clamp(raw, -0.08, 0.28);
        float amp = EffectMode < 0.5 ? 1.15 : 0.95;
        pos *= (1.0 + lick * amp);
        pos.y += max(0.0, lick) * length(Position) * (EffectMode < 0.5 ? 0.24 : 0.16);
    }
    vec4 mvPos = ModelViewMat * vec4(pos, 1.0);
    gl_Position = ProjMat * mvPos;
    vNormal = n;
    vViewNormal = normalize(mat3(ModelViewMat) * n);
    vViewPos = mvPos.xyz;
    vUv = UV0;
    vAlpha = Color.a;
}
