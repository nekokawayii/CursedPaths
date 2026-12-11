#version 150

uniform vec4 ColorModulator;
uniform float Time;
uniform vec3 CameraDir;

in vec3 vNormal;
in vec3 vWorldRel;
in vec2 vUv;
in float vAlphaMul;

out vec4 fragColor;

float hexGrid(vec2 p) {
    p *= vec2(1.0, 1.73205);
    vec2 r = vec2(1.0, 1.73205);
    vec2 h = r * 0.5;
    vec2 a = mod(p, r) - h;
    vec2 b = mod(p - h, r) - h;
    vec2 g = dot(a, a) < dot(b, b) ? a : b;
    float d = max(abs(g.x), dot(abs(g), normalize(r)));
    return smoothstep(0.42, 0.495, d);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(-vWorldRel);
    float ndotv = abs(dot(N, V));
    float fresnel = pow(clamp(1.0 - ndotv, 0.0, 1.0), 2.4);

    // 沿球面流动的空间波纹与细密六边形折痕
    float ripple = 0.5 + 0.5 * sin(vUv.y * 28.0 - Time * 2.4 + sin(vUv.x * 12.56637 + Time * 1.1) * 0.8);
    float scan = smoothstep(0.75, 1.0, ripple);
    float hex = hexGrid(vec2(vUv.x * 14.0 + Time * 0.08, vUv.y * 7.0 - Time * 0.05));

    // 淡冰蓝 -> 晶白的空间光泽
    vec3 deepCyan = vec3(0.32, 0.72, 1.0);
    vec3 pureWhite = vec3(0.88, 0.96, 1.0);
    vec3 col = mix(deepCyan, pureWhite, clamp(fresnel * 0.85 + scan * 0.28, 0.0, 1.0));
    col += vec3(0.35, 0.75, 1.0) * hex * (0.25 + 0.55 * fresnel);

    float baseAlpha = 0.045 + fresnel * 0.48 + hex * 0.14 * (0.35 + fresnel) + scan * 0.06;
    float alpha = clamp(baseAlpha * vAlphaMul * ColorModulator.a, 0.0, 0.78);
    if (alpha < 0.004) discard;
    fragColor = vec4(col * ColorModulator.rgb, alpha);
}
