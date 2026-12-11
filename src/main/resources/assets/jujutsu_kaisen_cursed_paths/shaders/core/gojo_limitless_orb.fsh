#version 150

uniform vec4 ColorModulator;
uniform float EffectTime;
uniform float EffectMode;
uniform float EffectProgress;

in vec3 vNormal;
in vec3 vViewNormal;
in vec3 vViewPos;
in vec2 vUv;
in float vAlpha;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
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
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        v += amp * noise(p);
        p = p * 2.04 + vec2(1.7, 9.2);
        amp *= 0.5;
    }
    return v;
}

float hash31(vec3 p) {
    p = fract(p * vec3(443.8975, 397.2973, 491.1871));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash31(i + vec3(0,0,0)), n100 = hash31(i + vec3(1,0,0));
    float n010 = hash31(i + vec3(0,1,0)), n110 = hash31(i + vec3(1,1,0));
    float n001 = hash31(i + vec3(0,0,1)), n101 = hash31(i + vec3(1,0,1));
    float n011 = hash31(i + vec3(0,1,1)), n111 = hash31(i + vec3(1,1,1));
    float nx00 = mix(n000, n100, f.x), nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x), nx11 = mix(n011, n111, f.x);
    return mix(mix(nx00, nx10, f.y), mix(nx01, nx11, f.y), f.z);
}

float fbm3(vec3 p) {
    float v = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        v += amp * noise3(p);
        p = p * 2.08 + vec3(1.7, 9.2, 4.3);
        amp *= 0.5;
    }
    return v;
}

vec3 rotateStellar(vec3 n, float ang) {
    // 略微倾斜的恒星自转轴，让红矮星表面的白色斑纹沿立体球面不断旋转
    float ct = cos(0.38), st = sin(0.38);
    vec3 tilted = vec3(n.x * ct - n.y * st, n.x * st + n.y * ct, n.z);
    float ca = cos(ang), sa = sin(ang);
    return vec3(tilted.x * ca - tilted.z * sa, tilted.y, tilted.x * sa + tilted.z * ca);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(-vViewPos);
    float ndotv = clamp(abs(dot(normalize(vViewNormal), V)), 0.0, 1.0);
    float fresnel = pow(1.0 - ndotv, 1.85);

    vec3 col;
    float alpha;

    if (EffectMode < 0.5) {
        // Mode 0: 苍 —— 完全不透明的跳动蓝色火焰光球（实体火球本体 + 硬边不透明外焰火舌）
        vec3 fp = N * 3.2 + vec3(0.0, -EffectTime * 3.4, 0.0);
        float f1 = fbm3(fp + vec3(sin(EffectTime * 1.8), 0.0, cos(EffectTime * 1.5)));
        float f2 = fbm3(N * 6.2 + vec3(EffectTime * 2.3, -EffectTime * 4.2, -EffectTime * 1.6));
        float flameMask = clamp(f1 * 0.72 + f2 * 0.46 + max(0.0, N.y) * 0.12, 0.0, 1.0);
        float flicker = 0.97 + 0.03 * sin(EffectTime * 19.0 + f2 * 6.0);
        vec3 cobaltBlue = vec3(0.01, 0.20, 0.96);
        vec3 elecCyan = vec3(0.10, 0.88, 1.0);
        vec3 blindWhite = vec3(1.0, 1.0, 1.0);

        if (EffectProgress > 0.5) {
            // 外层跳动火舌：仅在火焰边缘剪裁出硬边不透明电蓝火舌，让中心刺眼白青火核毫无遮挡地耀眼透出
            float rimBias = smoothstep(0.78, 0.25, ndotv);
            float cut = flameMask * (0.45 + 0.72 * rimBias);
            if (cut < 0.54) discard;
            col = mix(cobaltBlue, elecCyan, smoothstep(0.54, 0.80, cut));
            col = mix(col, blindWhite, smoothstep(0.78, 0.96, cut) * 0.78) * flicker;
            alpha = 1.0;
        } else {
            // 实心不透明蓝色火焰主体：深钴蓝底焰 → 电青跳动火浪 → 极其刺眼白青核心
            col = mix(cobaltBlue, elecCyan, smoothstep(0.20, 0.62, flameMask));
            float hotCore = smoothstep(0.42, 0.86, ndotv * 0.90 + f1 * 0.30);
            col = mix(col, blindWhite, clamp(hotCore * 0.96 + smoothstep(0.76, 0.94, flameMask) * 0.45, 0.0, 1.0)) * flicker;
            col = mix(col, elecCyan, pow(fresnel, 2.2) * 0.50);
            alpha = 1.0;
        }
    } else if (EffectMode < 1.5) {
        // Mode 1: 赫 —— 完全不透明的极小红矮星：深邃高饱和猩红实体 + 清晰锐利不断旋转的纯白斑纹 + 灼热白红边缘
        vec3 rn = rotateStellar(N, EffectTime * 2.75);
        float gran = fbm3(rn * 5.2);
        float p1 = fbm3(rn * 8.4 + vec3(2.1, -1.4, 3.3));
        float p2 = fbm3(rn * 14.5 - vec3(1.2, 2.7, -1.9));
        float spots = smoothstep(0.55, 0.67, p1) * 0.96 + smoothstep(0.63, 0.74, p2) * 0.88;
        float vein = smoothstep(0.11, 0.02, abs(fbm3(rn * 6.8 + vec3(0.0, EffectTime * 0.45, 0.0)) * 2.0 - 1.0)) * 0.80;
        float whitePattern = clamp(spots + vein, 0.0, 1.0);

        vec3 dwarfDark = vec3(0.56, 0.005, 0.005);
        vec3 dwarfCrimson = vec3(1.0, 0.06, 0.02);
        vec3 brightWhite = vec3(1.0, 0.97, 0.95);

        col = mix(dwarfDark, dwarfCrimson, clamp(gran * 1.15 + ndotv * 0.25, 0.0, 1.0));
        float rim = pow(fresnel, 2.2) * 0.96;
        col = mix(col, brightWhite, clamp(whitePattern * 0.95 + rim, 0.0, 1.0));
        alpha = 1.0;
    } else if (EffectMode < 2.5) {
        // Mode 2: 茈 —— 完全不透明的苍赫结合光球（苍之跳动火焰 × 赫之旋转白斑与电离撕裂）
        vec3 fp = N * 3.2 + vec3(0.0, -EffectTime * 2.9, 0.0);
        float f1 = fbm3(fp + vec3(cos(EffectTime * 1.7), 0.0, sin(EffectTime * 1.5)));
        float f2 = fbm3(N * 6.4 + vec3(-EffectTime * 2.2, -EffectTime * 3.5, EffectTime * 1.7));
        float flameMask = clamp(f1 * 0.70 + f2 * 0.48 + max(0.0, N.y) * 0.10, 0.0, 1.0);

        vec3 rn = rotateStellar(N, EffectTime * 2.6);
        float spots = smoothstep(0.56, 0.69, fbm3(rn * 8.0 + vec3(1.5, -2.0, 2.5))) * 0.85;
        float arc = smoothstep(0.10, 0.015, abs(fbm3(N * 9.0 + vec3(EffectTime * 2.8, -EffectTime * 2.2, 0.0)) * 2.0 - 1.0));

        vec3 deepViolet = vec3(0.24, 0.01, 0.76);
        vec3 neonMagenta = vec3(0.84, 0.12, 1.0);
        vec3 blueEdge = vec3(0.06, 0.68, 1.0);
        vec3 redEdge = vec3(1.0, 0.08, 0.22);
        vec3 blindWhite = vec3(1.0, 0.96, 1.0);

        if (EffectProgress > 0.5) {
            // 外层跳动紫青红火舌：硬边不透明剪裁
            float cut = clamp(flameMask - (1.0 - ndotv) * 0.18 + arc * 0.25, 0.0, 1.0);
            if (cut < 0.48) discard;
            col = mix(deepViolet, neonMagenta, smoothstep(0.48, 0.80, cut));
            float dual = sin(N.x * 5.0 + N.y * 4.0 + EffectTime * 2.8);
            col = mix(col, blueEdge, smoothstep(0.55, 0.98, dual) * 0.38);
            col = mix(col, redEdge, smoothstep(0.55, 0.98, -dual) * 0.34);
            col = mix(col, blindWhite, clamp(arc * 0.85 + smoothstep(0.80, 0.96, cut) * 0.55, 0.0, 1.0));
            alpha = 1.0;
        } else {
            // 实心不透明茈本体：紫洋红火焰主体 + 赫的旋转白斑 + 极其刺眼白紫核心 + 电弧撕裂纹
            col = mix(deepViolet, neonMagenta, smoothstep(0.22, 0.72, flameMask));
            float dual = sin(N.x * 5.0 + N.y * 4.0 + EffectTime * 2.8);
            col = mix(col, blueEdge, smoothstep(0.62, 0.98, dual) * 0.28);
            col = mix(col, redEdge, smoothstep(0.62, 0.98, -dual) * 0.24);
            float hotCore = smoothstep(0.52, 0.94, ndotv * 0.85 + f1 * 0.30);
            col = mix(col, blindWhite, clamp(hotCore * 0.92 + spots * 0.72 + arc * 0.85 + pow(fresnel, 2.2) * 0.55, 0.0, 1.0));
            alpha = 1.0;
        }
    } else if (EffectMode < 3.5) {
        // Mode 3: 爆发/无限制茈膨胀冲击球壳（保留半透明空间穹顶质感）
        float wave = fbm3(N * 5.0 + vec3(EffectTime * 1.4, -EffectTime * 1.2, 0.0));
        float rift = smoothstep(0.14, 0.015, abs(fbm3(N * 9.5 + vec3(-EffectTime * 2.4, EffectTime * 2.0, 0.0)) * 2.0 - 1.0));
        float dualBand = sin((N.x * 4.0 + N.y * 3.0) * 3.14159 - EffectTime * 3.2);
        vec3 voidPurple = vec3(0.46, 0.08, 0.96);
        vec3 blueResidual = vec3(0.12, 0.74, 1.0);
        vec3 redResidual = vec3(1.0, 0.12, 0.24);
        vec3 blindWhite = vec3(1.0, 0.97, 1.0);

        col = mix(voidPurple, vec3(0.92, 0.26, 1.0), wave);
        col = mix(col, blueResidual, smoothstep(0.45, 0.95, dualBand) * 0.36);
        col = mix(col, redResidual, smoothstep(0.45, 0.95, -dualBand) * 0.36);
        float flash = clamp(1.0 - EffectProgress * 2.4, 0.0, 1.0);
        col = mix(col, blindWhite, clamp(flash * 0.75 + rift * 0.80 + pow(fresnel, 1.8) * 0.75, 0.0, 1.0));
        alpha = clamp((0.34 + fresnel * 0.68 + rift * 0.35 + flash * 0.35) * vAlpha, 0.0, 0.94);
    } else {
        // Mode 4: 完全不透明紫白旋转矮星核（用于咏唱/蓄力）
        vec3 rn = rotateStellar(N, EffectTime * 2.8);
        float spots = smoothstep(0.55, 0.69, fbm3(rn * 7.8 + vec3(1.5, -2.0, 2.5))) * 0.94
                    + smoothstep(0.62, 0.76, fbm3(rn * 13.0 - vec3(2.0, 1.3, 0.8))) * 0.75;
        vec3 coreViolet = vec3(0.56, 0.06, 0.96);
        vec3 blindWhite = vec3(1.0, 0.96, 1.0);
        col = mix(coreViolet, blindWhite, clamp(spots * 0.92 + smoothstep(0.70, 0.98, ndotv) * 0.55 + pow(fresnel, 2.0) * 0.85, 0.0, 1.0));
        alpha = 1.0;
    }

    alpha = clamp(alpha * ColorModulator.a, 0.0, 1.0);
    if (alpha < 0.004) discard;
    fragColor = vec4(col * ColorModulator.rgb, alpha);
}
