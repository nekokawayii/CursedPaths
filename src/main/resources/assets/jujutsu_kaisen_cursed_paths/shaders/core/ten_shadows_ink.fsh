#version 150

uniform vec4 ColorModulator;
uniform float EffectTime;
uniform float EffectMode;

in vec4 vColor;
in vec2 vUv;
in vec3 vPos;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 34.5);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash21(i), hash21(i + vec2(1.0, 0.0)), f.x),
        mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), f.x),
        f.y
    );
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * 2.06 + vec2(3.1, 7.4);
        a *= 0.5;
    }
    return v;
}

void main() {
    // Mode 0: 地面液态漆黑影渊潭 / 嵌合暗翳庭影海（vUv 是极坐标或平面坐标）
    // Mode 1: 垂直喷涌的立体漆黑影柱 / 暗影脊柱（vUv.y = 高度 [0..1]）
    float flow = fbm(vec2(vUv.x * 6.0 + EffectTime * 0.55, vUv.y * 6.0 - EffectTime * 0.95));
    float ripple = sin(length(vUv - vec2(0.5)) * 22.0 - EffectTime * 4.2 + flow * 3.2) * 0.5 + 0.5;
    float vein = smoothstep(0.68, 0.92, fbm(vec2(vUv.x * 11.0 - EffectTime * 0.7, vUv.y * 11.0 + EffectTime * 1.1)));

    vec3 abyss = vec3(0.015, 0.015, 0.032);
    vec3 indigoInk = vec3(0.08, 0.11, 0.24);
    vec3 rimGlow = vColor.rgb; // 允许外部控制冷蓝/幽紫/暗金影纹高亮色

    float alpha;
    vec3 col;
    if (EffectMode < 0.5) {
        // 圆形影渊液面：边缘有机锯齿波动 + 内层翻涌墨纹
        vec2 c = vUv * 2.0 - 1.0;
        float r = length(c) + (flow - 0.5) * 0.22;
        if (r > 1.02) discard;
        float edgeRim = smoothstep(0.66, 0.96, r) * (1.0 - smoothstep(0.95, 1.02, r));
        col = mix(abyss, indigoInk, flow * 0.75 + ripple * 0.25);
        col += rimGlow * (edgeRim * 1.15 + vein * 0.42);
        alpha = smoothstep(1.02, 0.84, r) * vColor.a;
    } else {
        // 立体影柱 / 影刺：底端浓黑厚重，向上翻涌渐隐带幽光脉络
        float hFade = smoothstep(1.0, 0.20, vUv.y) * smoothstep(0.0, 0.08, vUv.y);
        float streak = fbm(vec2(vUv.x * 10.0, vUv.y * 4.0 - EffectTime * 2.4));
        col = mix(abyss, indigoInk, streak * 0.8);
        col += rimGlow * (vein * 0.75 + smoothstep(0.72, 1.0, streak) * 0.45);
        alpha = hFade * (0.65 + 0.35 * streak) * vColor.a;
    }

    alpha = clamp(alpha * ColorModulator.a, 0.0, 0.96);
    if (alpha < 0.004) discard;
    fragColor = vec4(col * ColorModulator.rgb, alpha);
}
