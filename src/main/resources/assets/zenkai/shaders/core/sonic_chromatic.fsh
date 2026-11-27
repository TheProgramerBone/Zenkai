#version 150

// Aberración cromática radial del estampido sónico (SonicChromaticFx, P2.8 del plan de auditorías): el rojo se desplaza
// hacia fuera y el azul hacia dentro, más cuanto más lejos del centro de la pantalla. Strength 0..1 (se apaga en < 1 s).

uniform sampler2D Sampler0; // copia de la escena
uniform float Strength;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 d = texCoord - vec2(0.5);
    vec2 off = d * (Strength * 0.025);
    float r = texture(Sampler0, texCoord + off).r;
    vec4 base = texture(Sampler0, texCoord);
    float b = texture(Sampler0, texCoord - off).b;
    fragColor = vec4(r, base.g, b, 1.0);
}
