#version 150
// 五条悟领域 · 无量空处（全新空间着色器 v2 - 精确平面穿交无步进环纹版）
// - 地面：纯黑水面 + 动态同心水波纹 + 黑洞阶段微弱银白波光倒影
// - 开启/减速阶段（Stage=0）：背景绝对纯黑（900 条彩色长条由顶点批处理飞向正南 +Z）
// - 黑洞阶段（Stage=1）：背景切为 360° 无缝星空图片，正南（+Z）生成带炽白吸积盘的 3D 引力偏折黑洞

uniform sampler2D Sampler0; // textures/effect/gojo_void_starfield.png
uniform mat4 InverseViewProjection;
uniform vec3 CamPos;
uniform vec3 AnchorPos;     // y = 纯黑水波纹地板高度
uniform vec3 PlayerPos;     // 本地玩家脚底坐标（脚下扩散水波纹）
uniform float VoidTime;     // 领域时间（秒）
uniform float Stage;        // 0 = 纯黑阶段，1 = 黑洞 + 星空阶段
uniform float Flash;        // 黑洞诞生瞬间的白光奇点爆发（1 -> 0）
uniform float PlayerSpeed;  // 本地玩家移速（增强脚下水波）

in vec2 uv;
out vec4 fragColor;

const float PI = 3.14159265359;
const float TAU = 6.28318530718;

// ------------------------------------------------------------ 工具噪声（无接缝）
float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

vec2 hash22(vec2 p) {
    float n = hash21(p);
    return vec2(n, hash21(p + n * 17.31 + 3.17));
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm2(vec2 p) {
    float s = 0.0;
    float a = 0.5;
    mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        s += a * vnoise(p);
        p = rot * p * 2.05 + vec2(13.7, 9.2);
        a *= 0.5;
    }
    return s;
}

// ------------------------------------------------------------ 星空背景采样（Sampler0）
vec3 sampleStarfield(vec3 dir) {
    vec3 d = normalize(dir);
    float u = atan(d.z, d.x) / TAU + 0.5;
    float v = 0.5 - asin(clamp(d.y, -1.0, 1.0)) / PI;
    vec3 col = texture(Sampler0, vec2(u, v)).rgb;
    float lum = max(col.r, max(col.g, col.b));
    float seed = dot(floor(d * 84.0), vec3(12.9898, 78.233, 37.719));
    float tw = 0.90 + 0.14 * sin(VoidTime * 2.5 + seed);
    col *= mix(1.0, tw, smoothstep(0.30, 0.82, lum));
    return col;
}

// ------------------------------------------------------------ 吸积盘着色（精确平面穿交，绝对零步进条纹）
vec4 evaluateWhiteDisk(vec3 hitPos, vec3 dRight, vec3 diskFwd, float rInner, float rOuter) {
    float px = dot(hitPos, dRight);
    float pz = dot(hitPos, diskFwd);
    float rr = length(vec2(px, pz));
    if (rr <= rInner || rr >= rOuter) return vec4(0.0);

    float k = clamp((rr - rInner) / (rOuter - rInner), 0.0, 1.0);
    float ang = atan(pz, px);

    // 差速角向旋转（内快外慢）+ 缓慢径向内流（两者独立控制）
    float omega = 1.45 / pow(max(rr, 0.7), 0.72);
    float rotA = ang + VoidTime * omega;
    float rIn = rr + VoidTime * 0.24;

    // 使用旋转单位圆采样无缝 2D FBM，彻底杜绝 atan 经度接缝
    float c1 = cos(VoidTime * 0.42), s1 = sin(VoidTime * 0.42);
    vec2 pRot1 = vec2(px * c1 - pz * s1, px * s1 + pz * c1);
    float c2 = cos(VoidTime * 0.85), s2 = sin(VoidTime * 0.85);
    vec2 pRot2 = vec2(px * c2 - pz * s2, px * s2 + pz * c2);

    float cloud = fbm2(pRot1 * 1.9 + vec2(rIn * 0.45, -rIn * 0.35));
    float wisps = fbm2(pRot2 * 4.2 + vec2(-rIn * 0.65, rIn * 0.55));

    // 多层丝绸状旋臂 + 同心细亮环带（层次分明且丝滑如镜）
    float spiralA = 0.5 + 0.5 * sin(2.0 * rotA + rIn * 5.2 + cloud * 2.6);
    float spiralB = 0.5 + 0.5 * sin(3.0 * rotA - rIn * 7.8 + 1.4 - wisps * 2.2);
    float fineRings = 0.55 + 0.45 * sin(rIn * 16.0 + cloud * 3.0);
    float detail = mix(0.42, 1.35, spiralA * 0.46 + spiralB * 0.28 + fineRings * 0.26) * (0.58 + 0.72 * (cloud * 0.65 + wisps * 0.35));

    // 径向分布：内缘陡峭炽亮、中盘厚实璀璨、外缘丝滑轻盈淡出
    float innerEdge = smoothstep(0.0, 0.09, k);
    float outerEdge = pow(1.0 - smoothstep(0.14, 1.0, k), 1.65);
    float innerFlare = exp(-k * 5.2) * 1.25;
    float strength = innerEdge * outerEdge * (detail + innerFlare);

    // 柔和多普勒明暗立体感（左略亮右略柔，增强 3D 旋转质感）
    float doppler = 0.90 + 0.22 * clamp(-px / max(rr, 0.5), -1.0, 1.0);

    // 圣洁炽白吸积盘配色：内环极亮纯白 -> 中环冷银白 -> 外缘淡月白
    vec3 col = mix(vec3(1.00, 1.00, 1.00), vec3(0.94, 0.97, 1.00), smoothstep(0.08, 0.60, k));
    col = mix(col, vec3(0.76, 0.85, 0.98), smoothstep(0.58, 1.0, k));

    float opacity = clamp(strength * 0.92, 0.0, 0.96);
    vec3 emission = col * strength * doppler * 2.15;
    return vec4(emission, opacity);
}

// ------------------------------------------------------------ 正南（+Z）白吸积盘黑洞（3D 引力偏折）
vec3 renderBlackHoleSky(vec3 ray, float stageMask, float flash) {
    // 固定于世界坐标正南（+Z，F3 = South），仰角 ~13.8° 完整悬于纯黑水波纹地平线上方
    vec3 holeDir = normalize(vec3(0.0, 0.245, 1.0));
    vec3 worldUp = vec3(0.0, 1.0, 0.0);
    vec3 bRight = normalize(cross(worldUp, holeDir));
    vec3 bUp = normalize(cross(holeDir, bRight));

    // 盘面略带 -6° 横滚与 14.5° 倾角：前景白带横穿漆黑视界，背面弯折为上下两道雪白弧光
    float roll = -0.105;
    float cr = cos(roll), sr = sin(roll);
    vec3 dRight = bRight * cr + bUp * sr;
    vec3 dUp0 = -bRight * sr + bUp * cr;

    float tilt = 0.255; // ~14.6 deg
    float ct = cos(tilt), st = sin(tilt);
    vec3 diskNormal = normalize(dUp0 * ct - holeDir * st);
    vec3 diskFwd = normalize(cross(dRight, diskNormal));

    float cosToHole = dot(ray, holeDir);
    vec3 skyBase = sampleStarfield(ray) * stageMask;

    // 黑洞诞生瞬间的纯白奇点闪光与水平星芒
    if (flash > 0.001) {
        float burstCone = pow(max(0.0, cosToHole), 9.0);
        float tightCore = pow(max(0.0, cosToHole), 110.0);
        float lx = abs(dot(ray, dRight));
        float ly = abs(dot(ray, dUp0));
        float crossStreak = exp(-ly * 52.0) * exp(-lx * 3.2) * smoothstep(0.55, 0.99, cosToHole);
        skyBase += vec3(0.96, 0.98, 1.00) * (burstCone * 0.45 + tightCore * 1.55 + crossStreak * 1.35) * flash;
    }

    // 包围锥外直接采样星空，节省绝大多数像素算力
    if (stageMask <= 0.001 || cosToHole < 0.70) {
        return skyBase;
    }

    const float HOLE_DIST = 6.3;
    const float R_CORE = 0.64;
    const float R_INNER = 0.86;
    const float R_OUTER = 3.35;

    vec3 p = -holeDir * HOLE_DIST;
    vec3 d = ray;

    vec3 accum = vec3(0.0);
    float trans = 1.0;
    float minDist = 1e6;
    bool swallowed = false;

    // 96 步精细变步长引力积分 + 精确平面穿交 + 精确线段最近距
    for (int i = 0; i < 96; i++) {
        float r2 = max(dot(p, p), 1e-4);
        float r = sqrt(r2);

        if (r > HOLE_DIST + 5.2 && dot(p, d) > 0.0) {
            break;
        }

        // 近视界超细步长保证弯折弧线绝对圆滑
        float stepLen = clamp(r * 0.095, 0.028, 0.26);

        // 引力偏折（弯曲背景星空并弯折背面吸积盘）
        float pull = 1.46 * R_CORE * R_CORE / max(r2 * r, 1e-4);
        vec3 dNext = normalize(d - (p / r) * pull * stepLen);
        vec3 pNext = p + normalize(d + dNext) * stepLen;

        // 线段 [p, pNext] 到暗核球心的精确解析最近距（彻底杜绝同心圆阶梯伪影）
        vec3 seg = pNext - p;
        float segLen2 = max(dot(seg, seg), 1e-8);
        float tClosest = clamp(-dot(p, seg) / segLen2, 0.0, 1.0);
        float segMinDist = length(p + seg * tClosest);
        bool hitCoreNow = (segMinDist < R_CORE);

        // 精确检测射线是否穿过吸积盘赤道面 y=0
        float hPrev = dot(p, diskNormal);
        float hCur = dot(pNext, diskNormal);
        if (hPrev * hCur <= 0.0 && abs(hPrev - hCur) > 1e-7) {
            float tCross = clamp(hPrev / (hPrev - hCur), 0.0, 1.0);
            // 若命中暗核，只接受发生在撞入暗核之前的前景盘穿交
            if (!hitCoreNow || tCross <= tClosest) {
                vec3 hitPos = mix(p, pNext, tCross);
                vec4 diskSample = evaluateWhiteDisk(hitPos, dRight, diskFwd, R_INNER, R_OUTER);
                if (diskSample.a > 0.001) {
                    accum += trans * diskSample.rgb;
                    trans *= (1.0 - diskSample.a);
                }
            }
        }

        minDist = min(minDist, segMinDist);
        if (hitCoreNow) {
            swallowed = true;
            break;
        }

        p = pNext;
        d = dNext;
        if (trans < 0.01) break;
    }

    // 暗核被吞噬：后景彻底归零（绝对纯黑事件视界），仅保留之前累加的前景白色吸积盘！
    // 未被吞噬：用引力偏折后的最终方向 d 采样真实扭曲星空 + 锐利纯白光子环 + 柔和圣白外晕！
    vec3 col = accum;
    if (!swallowed) {
        vec3 bentSky = sampleStarfield(d);
        col += bentSky * trans;

        // 视界外侧极锐利的纯白光子环（使用连续解析 minDist，绝对平滑无阶梯）
        float margin = max(0.0, minDist - R_CORE);
        float photonRing = exp(-pow(margin / (R_CORE * 0.055), 2.0));
        float softHalo = exp(-margin / (R_CORE * 0.42)) * 0.34;
        float outerAura = exp(-margin / (R_CORE * 1.45)) * 0.12;
        vec3 ringAndHalo = vec3(1.00, 1.00, 1.00) * photonRing * 1.85
                         + vec3(0.92, 0.96, 1.00) * softHalo
                         + vec3(0.80, 0.88, 1.00) * outerAura;
        col += ringAndHalo * (0.25 + 0.75 * trans);
    }

    // 细腻 Filmic 高光映射：保持吸积盘炽亮纯白且能看清螺旋丝缕，暗核绝对纯黑（0,0,0）
    col = col / (vec3(1.0) + col * 0.30);

    float coneBlend = smoothstep(0.70, 0.79, cosToHole);
    return mix(skyBase, col, coneBlend * stageMask);
}

// ------------------------------------------------------------ 纯黑水面波纹高度场（清晰同心涟漪 + 微波）
float waterHeight(vec2 wp, float t, float detailAtten, out float crestHighlight) {
    float h = 0.0;
    float crest = 0.0;

    // 1) 全域周期性随机水滴同心涟漪（3x3 邻域无边界截断）
    const float CELL = 7.5;
    vec2 cellId = floor(wp / CELL);
    for (int oz = -1; oz <= 1; oz++) {
        for (int ox = -1; ox <= 1; ox++) {
            vec2 id = cellId + vec2(float(ox), float(oz));
            vec2 rnd = hash22(id + vec2(17.1, 31.7));
            float phase = hash21(id + vec2(91.3, 5.7));
            float period = 3.2 + rnd.x * 2.2;
            float age = fract(t / period + phase);
            vec2 dropCenter = (id + 0.16 + rnd * 0.68) * CELL;
            float radius = age * 6.2;
            float fade = smoothstep(0.0, 0.08, age) * pow(1.0 - age, 1.55);
            float d = length(wp - dropCenter);
            float diff = d - radius;
            float env = exp(-(diff * diff) * 1.15) * fade;
            float s = sin(diff * 5.4);
            h += s * env * 0.055;
            crest += max(0.0, s) * env * 0.58;
        }
    }

    // 2) 本地玩家脚下持续扩散的同心涟漪（走动时波幅增强）
    vec2 pRel = wp - PlayerPos.xz;
    float pDist = length(pRel);
    if (pDist < 18.0) {
        float moveBoost = 1.0 + clamp(PlayerSpeed * 3.2, 0.0, 1.4);
        for (int k = 0; k < 2; k++) {
            float age = fract(t * 0.42 + float(k) * 0.5);
            float rad = 0.35 + age * 11.5;
            float fade = smoothstep(0.0, 0.08, age) * pow(1.0 - age, 1.35);
            float diff = pDist - rad;
            float env = exp(-(diff * diff) * 1.25) * fade * moveBoost;
            float s = sin(diff * 6.2);
            h += s * env * 0.075;
            crest += max(0.0, s) * env * 0.85;
        }
    }

    // 3) 细腻四向交织微澜
    float w1 = sin(wp.x * 1.35 + wp.y * 0.95 - t * 2.1);
    float w2 = sin(wp.x * -0.88 + wp.y * 1.62 - t * 1.7 + 1.3);
    float w3 = sin(wp.x * 2.40 - wp.y * 1.85 + t * 2.6 + 2.7);
    float w4 = sin(wp.y * 3.10 + wp.x * 0.60 - t * 3.2);
    h += (w1 * 0.36 + w2 * 0.32 + w3 * 0.18 + w4 * 0.14) * 0.022;

    crestHighlight = crest * detailAtten;
    return h * detailAtten;
}

vec3 renderBlackWaterFloor(vec3 ray, float stageMask, float flash) {
    float floorY = min(AnchorPos.y - 0.02, CamPos.y - 0.18);
    float tFloor = (floorY - CamPos.y) / ray.y;
    vec3 hitRel = ray * tFloor;
    float horizDist = length(hitRel.xz);
    vec2 wp = CamPos.xz + hitRel.xz;

    float detailAtten = 1.0 / (1.0 + horizDist * 0.048);
    float farFade = exp(-horizDist * 0.012);

    float eps = 0.07 + horizDist * 0.0025;
    float crestC, crestX, crestZ;
    float hC = waterHeight(wp, VoidTime, detailAtten, crestC);
    float hX = waterHeight(wp + vec2(eps, 0.0), VoidTime, detailAtten, crestX);
    float hZ = waterHeight(wp + vec2(0.0, eps), VoidTime, detailAtten, crestZ);

    vec3 normal = normalize(vec3((hC - hX) / eps * 1.65, 1.0, (hC - hZ) / eps * 1.65));
    float slope = length(normal.xz);

    // 地面基底：纯黑色
    vec3 color = vec3(0.002, 0.003, 0.005);

    float fresnel = pow(1.0 - clamp(-ray.y, 0.0, 1.0), 3.0);

    // 纯黑水面上的清冷水波纹高光
    float rippleLine = smoothstep(0.032, 0.23, slope) * (0.22 + 0.52 * fresnel);
    float ringGlow = clamp(crestC, 0.0, 1.25) * (0.22 + 0.30 * fresnel);
    vec3 rippleTint = mix(vec3(0.64, 0.74, 0.90), vec3(0.88, 0.94, 1.00), stageMask);
    color += rippleTint * (rippleLine * 0.44 + ringGlow * 0.36) * farFade;

    // 阶段 2：漆黑水波微微映出星空与正南白吸积盘的粼粼波光倒影
    if (stageMask > 0.001) {
        vec3 refl = reflect(ray, normal);
        refl.y = max(refl.y, 0.015);
        refl = normalize(refl);

        vec3 skyRefl = sampleStarfield(refl);
        vec3 holeDir = normalize(vec3(0.0, 0.245, 1.0));
        float toHole = max(0.0, dot(refl, holeDir));
        float diskGlint = pow(toHole, 16.0) * 0.42 + pow(toHole, 80.0) * 0.65;
        float coreDip = 1.0 - 0.72 * pow(toHole, 220.0);
        vec3 bhRefl = vec3(0.95, 0.98, 1.00) * diskGlint * coreDip;

        float reflStrength = (0.11 + 0.30 * fresnel) * stageMask * farFade;
        color += (skyRefl * 0.34 + bhRefl * (0.60 + 1.9 * slope)) * reflStrength;
    }

    if (flash > 0.001) {
        float southGlow = pow(max(0.0, dot(normalize(vec3(ray.x, 0.0, ray.z)), vec3(0.0, 0.0, 1.0))), 6.0);
        color += vec3(0.88, 0.94, 1.0) * (0.16 + 0.68 * slope) * southGlow * flash * farFade;
    }

    float horizonBlend = smoothstep(0.0, 0.025, -ray.y);
    vec3 horizonBg = stageMask > 0.001 ? renderBlackHoleSky(normalize(vec3(ray.x, 0.003, ray.z)), stageMask, flash) : vec3(0.0);
    return mix(horizonBg, color, horizonBlend);
}

void main() {
    vec4 nearP = InverseViewProjection * vec4(uv * 2.0 - 1.0, -1.0, 1.0);
    vec4 farP = InverseViewProjection * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec3 ray = normalize(farP.xyz / farP.w - nearP.xyz / nearP.w);

    vec3 outColor;
    if (ray.y < -0.0005) {
        outColor = renderBlackWaterFloor(ray, Stage, Flash);
    } else {
        outColor = renderBlackHoleSky(ray, Stage, Flash);
    }
    fragColor = vec4(clamp(outColor, 0.0, 1.0), 1.0);
}
