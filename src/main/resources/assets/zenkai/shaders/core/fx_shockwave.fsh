#version 150

// Onda de choque en pantalla (PostFx, P4.6 del plan de auditorías, 2026-11-27): hasta cuatro anillos de distorsión a la vez.
// Cada WaveN = (centro x, centro y en UV, radio, fuerza); el radio y el grosor van en unidades del ALTO de la pantalla (la x se
// corrige con Aspect para que el anillo sea redondo). El frente del anillo separa un poco rojo y azul (aberración integrada,
// sin pasada extra). Fuerza 0 = esa onda no existe. La oclusión y el «de espaldas» se resuelven en CPU (PostFx), no con el depth:
// así se ve igual con shaderpack.

uniform sampler2D Sampler0; // copia de la escena
uniform vec4 Wave0;
uniform vec4 Wave1;
uniform vec4 Wave2;
uniform vec4 Wave3;
uniform vec4 Thickness;
uniform float Aspect;

in vec2 texCoord;
out vec4 fragColor;

const float PI = 3.14159265;

vec2 ring(vec2 uv, vec4 w, float thick) {
    if (w.w <= 0.0 || thick <= 0.0) return vec2(0.0);
    vec2 d = uv - w.xy;
    d.x *= Aspect;
    float dist = length(d);
    float x = (dist - w.z) / thick;
    if (abs(x) >= 1.0 || dist < 1e-5) return vec2(0.0);
    // Perfil: empuja hacia fuera por delante del frente y hacia dentro por detrás, con caída suave a los lados.
    float prof = sin(x * PI) * (1.0 - x * x);
    vec2 off = (d / dist) * prof * w.w * thick;
    off.x /= Aspect;
    return off;
}

void main() {
    vec2 off = ring(texCoord, Wave0, Thickness.x)
             + ring(texCoord, Wave1, Thickness.y)
             + ring(texCoord, Wave2, Thickness.z)
             + ring(texCoord, Wave3, Thickness.w);
    vec2 uv = texCoord - off;
    float r = texture(Sampler0, uv - off * 0.25).r;
    vec4 base = texture(Sampler0, uv);
    float b = texture(Sampler0, uv + off * 0.25).b;
    fragColor = vec4(r, base.g, b, 1.0);
}
