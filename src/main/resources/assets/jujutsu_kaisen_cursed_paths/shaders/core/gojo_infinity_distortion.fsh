#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec2 FrameSize;
uniform float Time;
uniform int FieldCount;
uniform vec4 Field0;
uniform vec4 Field1;
uniform vec4 Field2;
uniform vec4 Field3;

in vec2 uv;
out vec4 fragColor;

void main() {
    vec4 fields[4] = vec4[4](Field0, Field1, Field2, Field3);
    float aspect = FrameSize.x / max(1.0, FrameSize.y);

    vec2 offset = vec2(0.0);
    float chroma = 0.0;
    float rimGlow = 0.0;

    for (int i = 0; i < 4; i++) {
        if (i >= FieldCount) break;
        vec4 f = fields[i]; // xy = screen center, z = screen radius (y-normalized), w = strength
        if (f.z <= 0.002 || f.w <= 0.001) continue;

        vec2 delta = uv - f.xy;
        vec2 scaled = vec2(delta.x * aspect, delta.y);
        float r = length(scaled) / f.z;
        if (r >= 1.22 || r < 0.0005) continue;

        vec2 dir = scaled / max(0.0005, length(scaled));
        // 在球壳边界 (r ≈ 0.72..1.05) 产生最强的空间折射环，中心温和透视
        float ring = exp(-pow((r - 0.86) / 0.24, 2.0));
        float inner = smoothstep(1.05, 0.2, r) * 0.35;
        float wave = 0.82 + 0.18 * sin(r * 18.0 - Time * 3.0 + atan(dir.y, dir.x) * 3.0);
        float bend = (ring * 0.022 + inner * 0.006) * wave * f.w;

        // 切向微旋 + 径向折射
        vec2 tangent = vec2(-dir.y, dir.x);
        vec2 rawShift = (dir * bend + tangent * (bend * 0.16));
        offset += vec2(rawShift.x / aspect, rawShift.y);

        chroma += ring * 0.0032 * f.w;
        rimGlow += ring * 0.12 * f.w;
    }

    vec2 baseUv = clamp(uv - offset, vec2(0.001), vec2(0.999));
    vec3 col;
    if (chroma > 0.0002) {
        vec2 cOff = vec2(chroma / aspect, chroma * 0.45);
        float rCh = texture(Sampler0, clamp(baseUv + cOff, vec2(0.001), vec2(0.999))).r;
        float gCh = texture(Sampler0, baseUv).g;
        float bCh = texture(Sampler0, clamp(baseUv - cOff, vec2(0.001), vec2(0.999))).b;
        col = vec3(rCh, gCh, bCh);
    } else {
        col = texture(Sampler0, baseUv).rgb;
    }

    col += vec3(0.42, 0.80, 1.0) * rimGlow;
    fragColor = vec4(col, 1.0);
}
