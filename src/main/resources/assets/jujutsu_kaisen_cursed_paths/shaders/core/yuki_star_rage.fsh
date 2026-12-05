#version 150

in vec4 vColor;
in vec2 vUv;
in vec3 vViewPos;

uniform vec4 ColorModulator;
uniform float EffectTime;
uniform float EffectProgress;
uniform float EffectMode;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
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
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        v += amp * noise2(p);
        p = p * 2.07 + vec2(13.7, -7.3);
        amp *= 0.5;
    }
    return v;
}

float safePow(float x, float p) {
    return pow(max(x, 1e-4), p);
}

float crackEdge(vec2 p) {
    vec2 n = floor(p);
    vec2 f = fract(p);
    float md1 = 8.0;
    float md2 = 8.0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 o = vec2(hash21(n + g), hash21(n + g + vec2(17.1, 31.7)));
            vec2 r = g + 0.5 + 0.36 * sin(EffectTime * 2.2 + 6.2831 * o) - f;
            float d = dot(r, r);
            if (d < md1) {
                md2 = md1;
                md1 = d;
            } else if (d < md2) {
                md2 = d;
            }
        }
    }
    return sqrt(max(md2, 0.0)) - sqrt(max(md1, 0.0));
}

void main() {
    float vLen2 = dot(vViewPos, vViewPos);
    vec3 V = vLen2 > 1e-6 ? (-vViewPos * inversesqrt(vLen2)) : vec3(0.0, 0.0, 1.0);
    vec3 dpdx = dFdx(vViewPos);
    vec3 dpdy = dFdy(vViewPos);
    vec3 cr = cross(dpdx, dpdy);
    float crLen2 = dot(cr, cr);
    vec3 N = crLen2 > 1e-10 ? (cr * inversesqrt(crLen2)) : vec3(0.0, 1.0, 0.0);

    float ndv = clamp(abs(dot(N, V)), 0.0, 1.0);
    float oneMinus = clamp(1.0 - ndv, 0.0, 1.0);
    float fresnel = safePow(oneMinus, 2.2);

    vec3 baseCol = vColor.rgb;
    float alpha = vColor.a;
    vec3 outCol = baseCol;

    // Mode 0: 3D 假想质量空爆锥 / 空气压缩环面（真加法辉光）
    if (EffectMode < 0.5) {
        float flow = fbm(vec2(vUv.x * 8.0, vUv.y * 5.0 - EffectTime * 5.5));
        float streaks = safePow(fbm(vec2(vUv.x * 18.0, vUv.y * 2.4 - EffectTime * 9.0)), 2.2);
        float frontShock = exp(-pow((vUv.y - 0.16) * 5.6, 2.0));
        float endFade = smoothstep(0.0, 0.12, vUv.y) * smoothstep(1.0, 0.10, vUv.y);
        float rim = fresnel * 1.65 + 0.16;

        vec3 amberDeep = vec3(1.0, 0.44, 0.08);
        vec3 goldHot = vec3(1.0, 0.84, 0.38);
        vec3 whiteCore = vec3(1.0, 0.98, 0.92);
        outCol = mix(amberDeep, goldHot, clamp(flow * 1.1 + fresnel * 0.65, 0.0, 1.0));
        outCol = mix(outCol, whiteCore, clamp(frontShock * 0.9 + streaks * 0.75 + fresnel * 0.4, 0.0, 1.0));
        outCol *= baseCol;
        alpha *= endFade * clamp(rim * (0.42 + 0.75 * flow) + frontShock * 0.65 + streaks * 0.45, 0.0, 1.0);
    }
    // Mode 2: 3D 裂空弧刃 / 质量能量流带
    else if (EffectMode < 2.5) {
        float flow = fbm(vec2(vUv.x * 6.5 - EffectTime * 6.5, vUv.y * 5.0));
        float bladeEdge = smoothstep(0.58, 0.96, vUv.y);
        float edgeMask = smoothstep(0.0, 0.14, vUv.y) * smoothstep(1.0, 0.86, vUv.y);
        float lengthMask = smoothstep(0.0, 0.10, vUv.x) * smoothstep(1.0, 0.76, vUv.x);
        float dissolve = smoothstep(EffectProgress * 0.70, EffectProgress * 0.70 + 0.36, flow + bladeEdge * 0.6);

        vec3 amber = vec3(1.0, 0.52, 0.12);
        vec3 gold = vec3(1.0, 0.86, 0.42);
        vec3 white = vec3(1.0, 0.99, 0.92);
        outCol = mix(amber, gold, clamp(flow * 1.15, 0.0, 1.0));
        outCol = mix(outCol, white, clamp(bladeEdge * 0.95 + fresnel * 0.3, 0.0, 1.0));
        outCol *= baseCol;
        alpha *= edgeMask * lengthMask * dissolve * 0.88;
    }
    // Mode 3: 3D 假想质量星轨环面与透明重力场
    else if (EffectMode < 3.5) {
        float angleFlow = vUv.x * 12.0 - EffectTime * 3.8;
        float bands = 0.5 + 0.5 * sin(angleFlow * 3.14159);
        float n = fbm(vec2(vUv.x * 8.0 - EffectTime * 2.4, vUv.y * 6.0));
        float starTick = safePow(max(0.0, sin(vUv.x * 62.8318 + EffectTime * 5.5)), 10.0);

        vec3 deepGold = vec3(1.0, 0.50, 0.10);
        vec3 starGold = vec3(1.0, 0.84, 0.38);
        vec3 starWhite = vec3(1.0, 0.98, 0.90);
        outCol = mix(deepGold, starGold, clamp(n * 0.75 + bands * 0.45, 0.0, 1.0));
        outCol = mix(outCol, starWhite, clamp(fresnel * 0.85 + starTick * 0.7, 0.0, 1.0));
        outCol *= baseCol;
        alpha *= clamp(0.14 + fresnel * 1.05 + starTick * 0.45 + n * 0.18, 0.0, 0.95);
    }
    // Mode 4: 3D 天崩重轰奇点蓄势（发光紫金能量漩涡）
    else if (EffectMode < 4.5) {
        float swirl = fbm(vec2(vUv.x * 9.0 + EffectTime * 5.0, vUv.y * 9.0 - EffectTime * 6.5));
        float rim = safePow(oneMinus, 1.7);
        vec3 coreWhite = vec3(1.0, 0.99, 0.94);
        vec3 hotGold = vec3(1.0, 0.72, 0.18);
        vec3 voidViolet = vec3(0.62, 0.28, 1.0);
        outCol = mix(coreWhite, hotGold, smoothstep(0.12, 0.48, rim + swirl * 0.2));
        outCol = mix(outCol, voidViolet, smoothstep(0.45, 0.85, rim));
        outCol += vec3(1.0, 0.92, 0.65) * safePow(rim, 3.2) * 1.6;
        outCol *= baseCol;
        alpha *= clamp(0.24 + rim * 0.95 + swirl * 0.25, 0.0, 0.95);
    }
    // Mode 5: 3D 空间破碎裂纹与裂地重轰波
    else if (EffectMode < 5.5) {
        float cEdge = crackEdge(vec2(vUv.x * 9.5, vUv.y * 6.5 - EffectTime * 2.4));
        float crackLine = 1.0 - smoothstep(0.015, 0.12, cEdge);
        float plasma = fbm(vec2(vUv.x * 10.0, vUv.y * 8.0 - EffectTime * 7.2));
        float waveMask = smoothstep(0.0, 0.10, vUv.y) * smoothstep(1.0, 0.08, vUv.y);
        float fr2 = fresnel * fresnel;

        vec3 crimson = vec3(1.0, 0.24, 0.08);
        vec3 gold = vec3(1.0, 0.78, 0.26);
        vec3 white = vec3(1.0, 0.99, 0.95);

        outCol = mix(crimson, gold, clamp(plasma * 1.1 + fresnel * 0.5, 0.0, 1.0));
        outCol = mix(outCol, white, clamp(crackLine * 1.0 + fr2 * 0.85, 0.0, 1.0));
        outCol *= baseCol;
        alpha *= waveMask * clamp(0.18 + fresnel * 0.92 + crackLine * 0.95 + plasma * 0.22, 0.0, 0.98);
    }
    // Mode 6: 3D 黑洞吸积螺旋流与双色坍缩球壳
    else {
        float spiral = fbm(vec2(vUv.x * 9.0 - EffectTime * 5.2, vUv.y * 7.0 - EffectTime * 4.2));
        float bands = 0.5 + 0.5 * sin(vUv.x * 18.8495 - EffectTime * 9.0 + spiral * 4.0);
        float fr2 = fresnel * fresnel;
        vec3 iceCyan = vec3(0.42, 0.90, 1.0);
        vec3 accOrange = vec3(1.0, 0.50, 0.12);
        vec3 hotWhite = vec3(0.95, 0.99, 1.0);
        outCol = mix(accOrange, iceCyan, clamp(vUv.y * 0.85 + bands * 0.35, 0.0, 1.0));
        outCol = mix(outCol, hotWhite, clamp(fr2 * 0.95 + bands * 0.25, 0.0, 1.0));
        outCol *= baseCol;
        alpha *= clamp(0.18 + fresnel * 0.95 + spiral * 0.42, 0.0, 0.92);
    }

    alpha *= ColorModulator.a;
    if (any(isnan(outCol)) || any(isinf(outCol)) || isnan(alpha) || isinf(alpha) || alpha < 0.01) discard;
    fragColor = vec4(clamp(outCol * ColorModulator.rgb, 0.0, 4.0), clamp(alpha, 0.0, 1.0));
}
