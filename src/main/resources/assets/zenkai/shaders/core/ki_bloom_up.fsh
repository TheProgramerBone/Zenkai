#version 150

// Bloom ANCHO (BloomStyle.WIDE, P4.4 2026-11-27): subida de un nivel, filtro de tienda dual-Kawase de 8 lecturas alrededor
// del texel. Se dibuja con mezcla ADITIVA sobre el nivel de arriba (que guarda su propia bajada): cada nivel suma su glow,
// el ancho sale de la cadena y no de un núcleo de blur grande. Weight escala la aportación del nivel.

uniform sampler2D Sampler0;
uniform vec2 TexelSize; // 1/ancho, 1/alto del ORIGEN (el nivel más pequeño)
uniform float Weight;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 h = TexelSize;
    vec4 s = texture(Sampler0, texCoord + vec2(-h.x * 2.0, 0.0));
    s += texture(Sampler0, texCoord + vec2(-h.x, h.y)) * 2.0;
    s += texture(Sampler0, texCoord + vec2(0.0, h.y * 2.0));
    s += texture(Sampler0, texCoord + vec2(h.x, h.y)) * 2.0;
    s += texture(Sampler0, texCoord + vec2(h.x * 2.0, 0.0));
    s += texture(Sampler0, texCoord + vec2(h.x, -h.y)) * 2.0;
    s += texture(Sampler0, texCoord + vec2(0.0, -h.y * 2.0));
    s += texture(Sampler0, texCoord + vec2(-h.x, -h.y)) * 2.0;
    fragColor = s / 12.0 * Weight;
}
