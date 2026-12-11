#version 150

uniform vec4 ColorModulator;
uniform float EffectTime;
uniform float EffectMode;

in vec4 vColor;
in vec2 vUv;

out vec4 fragColor;

void main() {
    // vUv.x = 长度/环周 [0..1], vUv.y = 宽度 [0..1] (0.5 为最亮中轴)
    float edge = clamp(1.0 - abs(vUv.y * 2.0 - 1.0), 0.0, 1.0);
    float core = pow(edge, 1.65);
    float hot = pow(edge, 4.5);

    float speed = EffectMode < 0.5 ? 16.0 : (EffectMode < 1.5 ? 10.0 : 12.0);
    float wave = 0.72 + 0.28 * sin(vUv.x * 28.0 - EffectTime * speed + sin(vUv.y * 10.0) * 1.4);
    float crackle = 0.85 + 0.15 * sin(vUv.x * 54.0 + EffectTime * 22.0);

    vec3 col = vColor.rgb * wave * crackle + vec3(0.98, 0.99, 1.0) * hot * 0.90;
    float alpha = clamp(vColor.a * core * ColorModulator.a, 0.0, 0.98);
    if (alpha < 0.004) discard;
    fragColor = vec4(col * ColorModulator.rgb, alpha);
}
