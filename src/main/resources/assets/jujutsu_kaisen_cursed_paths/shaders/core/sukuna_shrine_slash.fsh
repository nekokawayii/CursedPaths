#version 150

uniform vec4 ColorModulator;
uniform float EffectTime;
uniform float EffectProgress;
uniform float EffectMode;

in vec4 vColor;
in vec2 vUv;
in vec3 vLocal;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 34.5);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash21(i), hash21(i + vec2(1.0, 0.0)), u.x),
        mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

void main() {
    float t = EffectTime;
    float prog = clamp(EffectProgress, 0.0, 1.0);
    int mode = int(EffectMode + 0.5);

    if (mode == 0) {
        // Mode 0: 3D 凌厉斩刃（解·白炽电光锋刃 / 捌·猩红黑焰裂斩）
        // vUv.x = 沿刃长 0..1, vUv.y = 垂直刃宽 0..1 (0.5 为刀脊)
        float along = vUv.x;
        float across = abs(vUv.y - 0.5) * 2.0; // 0=中心脊线, 1=边缘

        // 纺锤形刀身轮廓：两端极尖锐，中段饱满有切削感
        float spindle = sin(along * 3.14159265);
        float tipShape = pow(max(0.0001, spindle), 0.55);

        // 刀锋高频锯齿能量脉动
        float jag = noise(vec2(along * 18.0 - t * 14.0, vUv.y * 6.0));
        float dist = across / max(0.04, tipShape);

        // 初闪阶段白炽高爆，中后段收缩为锐利血线
        float flash = 1.0 - smoothstep(0.0, 0.32, prog);
        float coreMask = smoothstep(0.36 + flash * 0.24, 0.04, dist);
        float bladeMask = smoothstep(0.95, 0.16, dist - (jag - 0.5) * 0.16);
        float rimGlow = smoothstep(1.0, 0.42, dist) * (1.0 - coreMask);

        // 沿刀身高速扫过的切割亮峰
        float sweepHead = smoothstep(0.28, 0.0, abs(along - min(1.0, prog * 2.4)));
        vec3 baseCol = vColor.rgb;
        vec3 hotCore = mix(baseCol, vec3(1.0, 0.96, 0.94), 0.72 + flash * 0.25);
        vec3 darkEdge = baseCol * 0.35 + vec3(0.08, 0.0, 0.01);

        vec3 col = mix(darkEdge, baseCol, clamp(bladeMask + jag * 0.25, 0.0, 1.0));
        col = mix(col, hotCore, clamp(coreMask + sweepHead * 0.55 * bladeMask, 0.0, 1.0));
        col += baseCol * rimGlow * (0.45 + flash * 0.55);

        float alpha = clamp(bladeMask * 0.92 + rimGlow * 0.42, 0.0, 1.0) * vColor.a;
        if (alpha < 0.01) discard;
        fragColor = vec4(col, alpha) * ColorModulator;
        return;
    }

    if (mode == 1) {
        // Mode 1: 地面血纹斩痕刻蚀 / 结印法阵预兆 / 震波地盘
        // vUv 位于 0..1，中心 (0.5, 0.5)
        vec2 p = vUv * 2.0 - 1.0;
        float r = length(p);
        if (r > 1.0) discard;
        float ang = atan(p.y, p.x);

        float n = noise(p * 6.5 + vec2(t * 0.4, -t * 0.3));
        // 交错地裂切痕（三条不同角度的直线刀口）
        float cut1 = exp(-abs(p.y * 0.92 + p.x * 0.39 + (n - 0.5) * 0.08) * 28.0);
        float cut2 = exp(-abs(p.y * 0.38 - p.x * 0.92 + (n - 0.5) * 0.08) * 32.0);
        float cut3 = exp(-abs(p.y * 0.71 - p.x * 0.71) * 36.0) * 0.65;
        float cuts = clamp(cut1 + cut2 + cut3, 0.0, 1.4);

        // 同心压迫波纹环
        float wave = exp(-pow((r - fract(t * 0.65)) * 11.0, 2.0)) * 0.65;
        float rimRing = exp(-pow((r - 0.86) * 14.0, 2.0)) * (0.55 + 0.45 * cos(ang * 16.0 - t * 3.0));
        float radialFade = smoothstep(1.0, 0.18, r);

        float intensity = (cuts * 0.95 + wave * 0.55 + rimRing * 0.70) * radialFade;
        vec3 col = mix(vColor.rgb * 0.5, vec3(1.0, 0.88, 0.84), smoothstep(0.55, 1.25, cuts));
        col += vColor.rgb * (wave + rimRing) * 0.9;

        float alpha = clamp(intensity * vColor.a, 0.0, 1.0);
        if (alpha < 0.01) discard;
        fragColor = vec4(col, alpha) * ColorModulator;
        return;
    }

    // Mode 2: 领域成形破土冲击穹壳 / 神龛贯天血柱能量流
    // vUv.x = 环向 0..1, vUv.y = 高度/展开方向 0..1
    float streak1 = noise(vec2(vUv.x * 22.0 + t * 2.2, vUv.y * 6.0 - t * 4.5));
    float streak2 = noise(vec2(vUv.x * 40.0 - t * 3.1, vUv.y * 12.0 - t * 7.0));
    float energy = pow(clamp(streak1 * 0.6 + streak2 * 0.55, 0.0, 1.0), 1.35);

    float band = sin(vUv.y * 3.14159265);
    float leadingEdge = exp(-pow((vUv.y - 0.25) * 6.5, 2.0));
    vec3 col = mix(vColor.rgb, vec3(1.0, 0.92, 0.88), clamp(energy * 0.65 + leadingEdge * 0.55, 0.0, 1.0));
    float alpha = clamp((energy * 0.85 + leadingEdge * 0.55) * pow(max(0.0, band), 0.65), 0.0, 1.0) * vColor.a;
    if (alpha < 0.01) discard;
    fragColor = vec4(col, alpha) * ColorModulator;
}
