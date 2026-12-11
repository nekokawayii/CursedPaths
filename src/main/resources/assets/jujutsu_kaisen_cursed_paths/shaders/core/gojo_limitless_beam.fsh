#version 150

uniform vec4 ColorModulator;
uniform float EffectTime;
uniform float EffectMode;

in vec4 vColor;
in vec2 vUv;

out vec4 fragColor;

void main() {
    // vUv.x = 沿光束/光环/缎带长度方向 [0..1]；vUv.y = 宽度方向 [0..1]（0.5 为中心亮芯）
    float edge = 1.0 - abs(vUv.y * 2.0 - 1.0);
    float core = pow(clamp(edge, 0.0, 1.0), 1.8);
    float hotCore = pow(clamp(edge, 0.0, 1.0), 5.0);

    float flowSpeed = EffectMode > 0.5 ? 14.0 : 8.5;
    float streak = 0.78 + 0.22 * sin(vUv.x * 28.0 - EffectTime * flowSpeed + sin(vUv.y * 9.0) * 1.4);
    float pulse = 0.90 + 0.10 * sin(vUv.x * 14.0 - EffectTime * (flowSpeed * 0.7));

    vec3 hotTint = mix(vColor.rgb, vec3(1.0), 0.55);
    vec3 col = clamp(vColor.rgb * streak * 1.10 + hotTint * hotCore * 0.42, 0.0, 1.0);
    float alpha = clamp(vColor.a * core * pulse * ColorModulator.a, 0.0, 0.96);
    if (alpha < 0.004) discard;
    fragColor = vec4(col * ColorModulator.rgb, alpha);
}
