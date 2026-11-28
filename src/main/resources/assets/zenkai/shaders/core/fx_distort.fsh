#version 150

// Refracción y calor (PostFx.distort, P4.5 del plan de auditorías, 2026-11-27). El campo de calor es el glow DIFUMINADO del
// bloom (kiScene ya borroso: ki y aura, con su oclusión resuelta): alrededor del ki grande y de las auras altas el aire tiembla.
// Desplazamiento = gradiente del campo (la imagen se "dobla" hacia fuera del ki, como una lente) + ruido animado dentro del
// campo (el temblor del calor). Tope duro MaxOffset (fracción de pantalla). Cero sobre el propio ki (máscara de kiScene sin
// difuminar) y la HUD no llega aquí (se compone antes del GUI). La fuerza global la decide la CPU (calor del frame).

uniform sampler2D Sampler0;    // copia de la escena
uniform sampler2D GlowSampler; // glow difuminado (resolución reducida, filtro lineal)
uniform sampler2D MaskSampler; // kiScene sin difuminar
uniform sampler2D DepthSampler; // depth principal
uniform sampler2D SilSampler;   // campo del contorno de silueta (P4.10): R = cobertura del cuerpo cercano, A = calor de esa ranura
uniform float SilStrength;      // 0 = sin calor pegado a la silueta
uniform mat4 InvViewProj;
uniform float NearCut;          // distancia (bloques) de la cámara a la fuente de calor más cercana
uniform vec2 GlowTexel;
uniform float Strength;
uniform float MaxOffset;
uniform float Time;
uniform float Aspect;

in vec2 texCoord;
out vec4 fragColor;

// Distancia en bloques del píxel a la cámara (cielo = muy lejos).
float dist(vec2 uv) {
    float d = texture(DepthSampler, uv).r;
    if (d >= 1.0) return 1.0e4;
    vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
    return length(p.xyz / p.w);
}

float field(vec2 uv) {
    vec3 g = texture(GlowSampler, uv).rgb;
    return clamp(max(g.r, max(g.g, g.b)), 0.0, 2.0);
}

void main() {
    vec2 dx = vec2(GlowTexel.x * 2.0, 0.0);
    vec2 dy = vec2(0.0, GlowTexel.y * 2.0);
    float h = field(texCoord);
    vec2 grad = vec2(field(texCoord + dx) - field(texCoord - dx), field(texCoord + dy) - field(texCoord - dy));
    float inside = smoothstep(0.04, 0.5, h);
    // Ruido de calor: dos ondas cruzadas que suben (el aire caliente asciende), sin textura.
    vec2 q = vec2(texCoord.x * Aspect, texCoord.y);
    vec2 n = vec2(sin(q.y * 95.0 - Time * 9.0 + sin(q.x * 37.0 + Time * 2.3) * 1.7),
                  cos(q.x * 83.0 + Time * 5.0 + sin(q.y * 41.0 - Time * 3.1) * 1.5));
    vec2 off = (grad * 0.5 + n * 0.5 * inside) * Strength * MaxOffset;
    // Calor pegado a la silueta (P4.10): una franja de aire que tiembla JUSTO fuera del cuerpo (cobertura baja del campo del
    // contorno), nunca encima del cuerpo (cobertura alta). El ruido es el mismo de arriba con la fase corrida, y empuja un poco
    // hacia arriba: el aire caliente sube.
    if (SilStrength > 0.0) {
        vec4 sil = texture(SilSampler, texCoord);
        float ring = smoothstep(0.01, 0.12, sil.r) * (1.0 - smoothstep(0.32, 0.55, sil.r)) * sil.a;
        vec2 n2 = vec2(n.y, n.x) * vec2(1.0, 0.6) + vec2(0.0, 0.35);
        off += n2 * ring * SilStrength * MaxOffset;
    }
    float len = length(off);
    if (len > MaxOffset) off *= MaxOffset / len;
    off *= 1.0 - clamp(texture(MaskSampler, texCoord).a * 2.0, 0.0, 1.0);
    // Nada por delante del aire caliente (el jugador en 3ª persona delante de la Genki Dama no tiembla) y nada a través de
    // un borde de profundidad (no se arrastran píxeles del cuerpo al fondo ni al revés). Medido con el tope exagerado.
    float here = dist(texCoord);
    off *= smoothstep(NearCut - 1.0, NearCut + 0.5, here);
    if (abs(dist(texCoord + off) - here) > 0.75) off = vec2(0.0);
    fragColor = vec4(texture(Sampler0, texCoord + off).rgb, 1.0);
}
