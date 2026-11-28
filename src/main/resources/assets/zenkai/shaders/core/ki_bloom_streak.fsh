#version 150

// Bloom ANCHO (BloomStyle.WIDE, P4.4 2026-11-27): estela HORIZONTAL fina (el destello de lente anamórfico del anime). Blur de
// un solo eje con 12 lecturas por lado y caída exponencial; se pasa dos veces con Step creciente para alargarla sin más
// lecturas. Solo lo más brillante deja estela: por debajo de Threshold no aporta.

uniform sampler2D Sampler0;
uniform vec2 TexelSize;
uniform float Step;
uniform float Threshold;

in vec2 texCoord;
out vec4 fragColor;

vec3 bright(vec3 c) {
    float peak = max(max(c.r, c.g), c.b);
    return c * clamp((peak - Threshold) / max(peak, 1e-4), 0.0, 1.0);
}

void main() {
    vec3 sum = bright(texture(Sampler0, texCoord).rgb);
    float total = 1.0;
    for (int i = 1; i <= 12; i++) {
        float wgt = exp(-float(i) * 0.22);
        vec2 off = vec2(TexelSize.x * Step * float(i), 0.0);
        sum += (bright(texture(Sampler0, texCoord + off).rgb) + bright(texture(Sampler0, texCoord - off).rgb)) * wgt;
        total += 2.0 * wgt;
    }
    fragColor = vec4(sum / total, 0.0);
}
