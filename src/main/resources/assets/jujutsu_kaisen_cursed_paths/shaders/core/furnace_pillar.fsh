#version 150

uniform vec4 ColorModulator;
uniform float EffectTime;
uniform float EffectMode;

in vec4 vColor;
in vec2 vUv;

out vec4 fragColor;

// 轻量 2D 哈希与值噪声，保证无缝圆周流动且高性能
float hash21(vec2 p) {
    p = fract(p * vec2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float amp = 0.55;
    for (int i = 0; i < 3; i++) {
        v += amp * noise2(p);
        p = p * 2.07 + vec2(1.7, -2.3);
        amp *= 0.5;
    }
    return v;
}

void main() {
    if (EffectMode < 0.5) {
        // 模式 0：冲天核爆主火柱（vUv.x = 圆周角度 0..1，vUv.y = 归一化高度 0..1）
        float ang = vUv.x * 6.2831853;
        vec2 cyl = vec2(cos(ang) * 2.2 + sin(ang * 2.0) * 0.6, vUv.y * 7.5 - EffectTime * 2.4);
        float turb = fbm(cyl);
        float streak = 0.5 + 0.5 * sin(ang * 6.0 + turb * 4.5 - EffectTime * 3.8);

        // 底部炽白光穹 + 向上炽烈金橙火焰 + 顶部柔和羽化入云霄
        float bottomDome = exp(-vUv.y * 4.2);
        float topFade = smoothstep(1.0, 0.78, vUv.y);
        float baseFade = smoothstep(0.0, 0.03, vUv.y);

        float heat = clamp(0.45 + 0.55 * turb + 0.25 * streak + 0.45 * bottomDome, 0.0, 1.25);
        vec3 deepRed = vec3(0.85, 0.14, 0.03);
        vec3 orange  = vec3(1.00, 0.46, 0.08);
        vec3 gold    = vec3(1.00, 0.84, 0.30);
        vec3 white   = vec3(1.00, 0.99, 0.92);

        vec3 col = mix(deepRed, orange, smoothstep(0.25, 0.65, heat));
        col = mix(col, gold, smoothstep(0.58, 0.92, heat));
        col = mix(col, white, smoothstep(0.88, 1.18, heat) * (0.45 + 0.55 * bottomDome));
        col *= vColor.rgb;

        float alpha = vColor.a * (0.58 + 0.42 * turb) * topFade * baseFade * ColorModulator.a;
        alpha = clamp(alpha, 0.0, 0.96);
        if (alpha < 0.004) discard;
        fragColor = vec4(col * ColorModulator.rgb, alpha);
    } else if (EffectMode < 1.5) {
        // 模式 1：粗壮橙红翻卷焰带 / 火焰触手（vUv.x = 长度 0..1，vUv.y = 宽度 0..1）
        float wobble = 0.14 * sin(vUv.x * 16.0 - EffectTime * 7.5) + 0.08 * sin(vUv.x * 31.0 - EffectTime * 12.0);
        float edgeDist = abs((vUv.y + wobble * (0.35 + 0.65 * vUv.x)) * 2.0 - 1.0);
        float shape = clamp(1.0 - edgeDist, 0.0, 1.0);
        float n = fbm(vec2(vUv.x * 6.5 - EffectTime * 3.6, vUv.y * 3.0));

        float body = smoothstep(0.05, 0.55, shape * (0.68 + 0.55 * n));
        float tipFade = smoothstep(0.0, 0.08, vUv.x) * smoothstep(1.0, 0.62, vUv.x);

        vec3 rootGold = vec3(1.00, 0.82, 0.28);
        vec3 midOrange = vec3(1.00, 0.36, 0.06);
        vec3 tipRed = vec3(0.88, 0.10, 0.03);
        vec3 col = mix(rootGold, midOrange, smoothstep(0.05, 0.45, vUv.x));
        col = mix(col, tipRed, smoothstep(0.45, 0.95, vUv.x));
        col += vec3(1.0, 0.95, 0.72) * pow(max(shape, 1e-4), 3.8) * (1.0 - vUv.x * 0.65) * 0.55;
        col *= vColor.rgb;

        float alpha = clamp(vColor.a * body * tipFade * ColorModulator.a, 0.0, 0.96);
        if (alpha < 0.004) discard;
        fragColor = vec4(col * ColorModulator.rgb, alpha);
    } else {
        // 模式 2：锐利纤细橙金色弧形丝线 & 爆发火花流（vUv.x = 长度 0..1，vUv.y = 截面 0..1）
        float edge = clamp(1.0 - abs(vUv.y * 2.0 - 1.0), 0.0, 1.0);
        float halo = pow(max(edge, 1e-4), 1.45);
        float core = pow(max(edge, 1e-4), 5.2);

        float pulse = 0.78 + 0.22 * sin(vUv.x * 24.0 - EffectTime * 15.0);
        float endFade = smoothstep(0.0, 0.05, vUv.x) * smoothstep(1.0, 0.80, vUv.x);

        vec3 col = vColor.rgb * halo * pulse + vec3(1.0, 0.98, 0.84) * core * 1.15;
        float alpha = clamp(vColor.a * (halo * 0.85 + core * 0.45) * endFade * ColorModulator.a, 0.0, 0.99);
        if (alpha < 0.004) discard;
        fragColor = vec4(col * ColorModulator.rgb, alpha);
    }
}
