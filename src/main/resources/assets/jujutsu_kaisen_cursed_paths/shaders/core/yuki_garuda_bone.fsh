#version 150

in vec4 vColor;
in vec2 vUv;
in vec3 vViewPos;

uniform vec4 ColorModulator;
uniform float EffectTime;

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

void main() {
    float vLen2 = dot(vViewPos, vViewPos);
    vec3 V = vLen2 > 1e-6 ? (-vViewPos * inversesqrt(vLen2)) : vec3(0.0, 0.0, 1.0);
    vec3 dpdx = dFdx(vViewPos);
    vec3 dpdy = dFdy(vViewPos);
    vec3 cr = cross(dpdx, dpdy);
    float crLen2 = dot(cr, cr);
    vec3 N = crLen2 > 1e-10 ? (cr * inversesqrt(crLen2)) : vec3(0.0, 1.0, 0.0);
    if (dot(N, V) < 0.0) N = -N;

    float ndv = clamp(dot(N, V), 0.0, 1.0);
    float oneMinus = 1.0 - ndv;
    float fresnel = oneMinus * oneMinus;

    vec3 Lkey = normalize(vec3(0.42, 0.78, 0.46));
    vec3 Lfill = normalize(vec3(-0.55, -0.45, 0.35));
    float diffKey = clamp(dot(N, Lkey), 0.0, 1.0);
    float diffFill = clamp(dot(N, Lfill), 0.0, 1.0);
    vec3 hVec = Lkey + V;
    float hLen2 = dot(hVec, hVec);
    vec3 H = hLen2 > 1e-6 ? (hVec * inversesqrt(hLen2)) : Lkey;
    float spec = pow(max(clamp(dot(N, H), 0.0, 1.0), 1e-4), 32.0);

    float segPhase = fract(vUv.x * 16.0);
    float ribRidge = sin(segPhase * 3.14159);
    float jointGroove = 1.0 - smoothstep(0.0, 0.14, segPhase) * smoothstep(1.0, 0.86, segPhase);
    float boneGrain = noise2(vec2(vUv.x * 26.0, vUv.y * 12.0)) * 0.10;

    vec3 ivory = vec3(0.98, 0.95, 0.87);
    vec3 boneShadow = vec3(0.46, 0.41, 0.34);
    vec3 massGold = vec3(1.0, 0.74, 0.20);
    vec3 specWhite = vec3(1.0, 0.98, 0.88);

    float shade = clamp(0.32 + diffKey * 0.68 + ribRidge * 0.22 - boneGrain, 0.0, 1.0);
    vec3 col = mix(boneShadow, ivory, shade);
    col += massGold * diffFill * 0.22;

    float veinPulse = 0.65 + 0.35 * sin(EffectTime * 10.0 - vUv.x * 20.0);
    col = mix(col, massGold * (1.25 + 0.45 * veinPulse), jointGroove * 0.90);
    col += massGold * fresnel * 1.15;
    col += specWhite * spec * 0.65;

    float alpha = vColor.a * ColorModulator.a;
    if (any(isnan(col)) || any(isinf(col)) || isnan(alpha) || isinf(alpha) || alpha < 0.02) discard;
    fragColor = vec4(clamp(col * vColor.rgb * ColorModulator.rgb, 0.0, 4.0), clamp(alpha, 0.0, 1.0));
}
