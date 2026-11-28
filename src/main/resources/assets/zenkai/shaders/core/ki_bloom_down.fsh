#version 150

// Bloom ANCHO (BloomStyle.WIDE, P4.4 2026-11-27): bajada de un nivel de la cadena de mips, filtro dual-Kawase (centro x4 más
// las cuatro esquinas a medio texel: 5 lecturas bilineales que cubren 16 texeles del origen). En la PRIMERA bajada (Karis = 1)
// cada lectura pesa 1/(1+luma): una fuente diminuta y muy brillante (una chispa) no domina el promedio y el glow no
// parpadea al moverse medio píxel.

uniform sampler2D Sampler0;
uniform vec2 TexelSize; // 1/ancho, 1/alto del ORIGEN
uniform float Karis;

in vec2 texCoord;
out vec4 fragColor;

float w(vec3 c) {
    return Karis > 0.5 ? 1.0 / (1.0 + max(max(c.r, c.g), c.b)) : 1.0;
}

void main() {
    vec2 h = TexelSize * 0.5;
    vec4 c0 = texture(Sampler0, texCoord);
    vec4 c1 = texture(Sampler0, texCoord + vec2(-h.x, -h.y));
    vec4 c2 = texture(Sampler0, texCoord + vec2( h.x, -h.y));
    vec4 c3 = texture(Sampler0, texCoord + vec2(-h.x,  h.y));
    vec4 c4 = texture(Sampler0, texCoord + vec2( h.x,  h.y));
    float w0 = 4.0 * w(c0.rgb), w1 = w(c1.rgb), w2 = w(c2.rgb), w3 = w(c3.rgb), w4 = w(c4.rgb);
    fragColor = (c0 * w0 + c1 * w1 + c2 * w2 + c3 * w3 + c4 * w4) / (w0 + w1 + w2 + w3 + w4);
}
