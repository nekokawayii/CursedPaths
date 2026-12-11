#version 150

uniform vec4 ColorModulator;
uniform float ShrineTime;
uniform float ShrineExpand;
uniform float ShrineStyle;
uniform float ShrineBurst;

in vec3 vDir;
in vec4 vColor;
in vec2 vUv;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float amp = 0.5;
    mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        v += amp * noise(p);
        p = rot * p * 2.04 + vec2(11.3, 7.7);
        amp *= 0.5;
    }
    return v;
}

void main() {
    vec3 dir = normalize(vDir);
    float elev = clamp(dir.y, -1.0, 1.0);
    float up = clamp(elev, 0.0, 1.0);
    float az = atan(dir.z, dir.x);
    float t = ShrineTime;

    // 球面云层坐标：地平线宽展、天顶汇聚成深红漩涡
    float polarR = acos(clamp(dir.y, -1.0, 1.0)); // 0=天顶, PI/2=地平线
    vec2 swirlUv = vec2(
        cos(az + 0.14 * t - polarR * 1.45),
        sin(az + 0.14 * t - polarR * 1.45)
    ) * (0.8 + polarR * 1.65);

    float c1 = fbm(swirlUv * 1.35 + vec2(t * 0.09, -t * 0.06));
    float c2 = fbm(swirlUv * 2.80 - vec2(t * 0.15, t * 0.11) + c1 * 1.35);
    float storm = clamp(c1 * 0.55 + c2 * 0.55, 0.0, 1.0);

    // 基础色调：按 r470 约定伏魔御厨子始终以血红为基调；燃烧加炽橙余烬，灵魂带冷青微光，虚空更深黑压迫
    vec3 zenithCol = vec3(0.030, 0.003, 0.008);
    vec3 midCol    = vec3(0.320, 0.018, 0.042);
    vec3 horizCol  = vec3(0.680, 0.055, 0.075);
    vec3 accentCol = vec3(1.000, 0.240, 0.180);

    if (ShrineStyle > 0.5 && ShrineStyle < 1.5) {
        // 燃烧御厨子：焦黑天顶 + 炽红橙火云
        zenithCol = vec3(0.040, 0.005, 0.005);
        midCol    = vec3(0.420, 0.032, 0.020);
        horizCol  = vec3(0.880, 0.160, 0.045);
        accentCol = vec3(1.000, 0.560, 0.160);
    } else if (ShrineStyle >= 1.5 && ShrineStyle < 2.5) {
        // 灵魂御厨子：深绯底色 + 寒青电脉
        zenithCol = vec3(0.022, 0.006, 0.018);
        midCol    = vec3(0.240, 0.024, 0.058);
        horizCol  = vec3(0.480, 0.055, 0.110);
        accentCol = vec3(0.360, 0.850, 1.000);
    } else if (ShrineStyle >= 2.5) {
        // 虚空御厨子：压暗深血黑
        zenithCol = vec3(0.014, 0.002, 0.006);
        midCol    = vec3(0.210, 0.010, 0.028);
        horizCol  = vec3(0.490, 0.032, 0.058);
        accentCol = vec3(0.950, 0.150, 0.260);
    }

    float horizonBand = exp(-abs(elev) * 4.2);
    float upperGlow = smoothstep(0.0, 0.85, storm) * (1.0 - up * 0.65);

    vec3 col = mix(horizCol, midCol, smoothstep(0.0, 0.42, up));
    col = mix(col, zenithCol, smoothstep(0.32, 0.96, up));
    col += midCol * upperGlow * 0.65;
    col += accentCol * pow(horizonBand, 1.7) * (0.35 + 0.45 * storm);

    // 下半球（地平线以下）深沉血雾底色，防视线看穿地缝露出蓝天
    if (elev < 0.0) {
        float down = clamp(-elev * 2.5, 0.0, 1.0);
        col = mix(col, zenithCol * 0.9 + horizCol * 0.16, down);
    }

    // 天顶凶煞日蚀冠环 + 放射杀意光束（平视微抬与仰望皆可见其压迫轮环）
    float eclipseRing = exp(-pow((polarR - 0.56) * 11.5, 2.0));
    float outerRing   = exp(-pow((polarR - 0.98) * 10.5, 2.0));
    float innerVoid   = smoothstep(0.46, 0.12, polarR);
    float spokes = pow(0.5 + 0.5 * cos(az * 12.0 + t * 0.45 + storm * 2.4), 5.0);
    float fineSpokes = pow(0.5 + 0.5 * cos(az * 24.0 - t * 0.62), 9.0);
    col = mix(col, vec3(0.01, 0.001, 0.003), innerVoid * 0.85);
    col += accentCol * eclipseRing * (0.68 + 0.45 * storm) * (0.72 + 0.28 * sin(t * 2.4));
    col += mix(horizCol, accentCol, 0.55) * outerRing * (0.36 + 0.48 * spokes);
    col += accentCol * fineSpokes * smoothstep(0.30, 1.10, polarR) * smoothstep(1.48, 0.58, polarR) * 0.24;

    // 苍穹偶发高空斩痕裂隙（随时间在云层间一闪而逝）
    float slot = floor(t * 2.6);
    float slotFrac = fract(t * 2.6);
    float slashEnv = smoothstep(0.0, 0.12, slotFrac) * (1.0 - smoothstep(0.22, 0.95, slotFrac));
    float sAng = hash21(vec2(slot, 1.7)) * 6.28318;
    float sTilt = (hash21(vec2(slot, 5.3)) - 0.5) * 1.1;
    vec3 sNormal = normalize(vec3(cos(sAng), sTilt, sin(sAng)));
    float sPlane = abs(dot(dir, sNormal));
    float sLine = smoothstep(0.014, 0.0015, sPlane) * smoothstep(0.02, 0.25, elev);
    float sCore = smoothstep(0.0045, 0.0005, sPlane) * smoothstep(0.02, 0.25, elev);
    col += accentCol * sLine * slashEnv * 0.85 + vec3(1.0, 0.92, 0.90) * sCore * slashEnv * 1.25;

    // 展开爆裂瞬间的全天幕冲击波纹（ShrineBurst: 1 -> 0）
    if (ShrineBurst > 0.001) {
        float wavePos = (1.0 - ShrineBurst) * 2.4;
        float waveBand = exp(-pow((polarR - wavePos) * 7.5, 2.0));
        col += mix(accentCol, vec3(1.0, 0.92, 0.90), 0.65) * waveBand * ShrineBurst * 1.45;
        col += vec3(0.45, 0.04, 0.06) * ShrineBurst * 0.45;
    }

    // 结印期渐降压迫 / 收尾退散：从天顶向下吞噬整个天空
    float sweepFront = mix(-0.35, 1.05, clamp(ShrineExpand, 0.0, 1.0));
    float reveal = smoothstep(sweepFront - 0.28, sweepFront + 0.05, 1.0 - polarR / 3.14159 + storm * 0.14);
    float alpha = clamp(ShrineExpand * 0.96, 0.0, 0.96) * mix(0.28, 1.0, reveal) * vColor.a;

    if (alpha < 0.004) discard;
    fragColor = vec4(col, alpha) * ColorModulator;
}
