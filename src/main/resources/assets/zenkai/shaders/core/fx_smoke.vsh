#version 150

// Humo y polvo de Zenkai (KiSmoke, P4.9 del plan de auditorías, 2026-11-27). UN dibujo instanciado para el conjunto de nubes:
// Position es la esquina del quad (-1..1), el resto llega POR INSTANCIA (divisor 1):
//   InstA = (posición relativa a la cámara, medio lado en bloques)   InstB = (color base rgb, opacidad)
//   InstC = (edad 0..1, semilla, tipo, giro)                          InstD = (luz de bloque 0..15, luz de cielo 0..15, emisivo, -)
// La luz se calcula AQUÍ, una vez por nube (las cuatro esquinas dan lo mismo): mapa de luz de vanilla (de noche y en cuevas el
// polvo se oscurece como cualquier partícula) + tinte de las cuatro luces de ki del frame (KiLights, las mismas cápsulas que
// fx_ki_lights): el humo junto a un Kamehameha sale azulado.

in vec3 Position;
in vec4 InstA;
in vec4 InstB;
in vec4 InstC;
in vec4 InstD;

uniform sampler2D Sampler2;
uniform mat4 ViewMat;
uniform mat4 ProjMat2;
uniform vec4 LightA0; uniform vec4 LightA1; uniform vec4 LightA2; uniform vec4 LightA3;
uniform vec4 LightB0; uniform vec4 LightB1; uniform vec4 LightB2; uniform vec4 LightB3;
uniform vec4 LightC0; uniform vec4 LightC1; uniform vec4 LightC2; uniform vec4 LightC3;
uniform float TintGain;
uniform float PixelSize;

out vec2 corner;
out vec3 litColor;
out float opacity;
flat out vec4 params;
flat out float grid;
out float viewDepth;

vec3 kiLight(vec3 p, vec4 A, vec4 B, vec4 C) {
    if (A.w <= 0.0 || B.w <= 0.0) return vec3(0.0);
    vec3 ab = B.xyz - A.xyz;
    float l2 = dot(ab, ab);
    float t = l2 < 1e-6 ? 0.0 : clamp(dot(p - A.xyz, ab) / l2, 0.0, 1.0);
    float d = length(A.xyz + ab * t - p);
    if (d >= A.w) return vec3(0.0);
    float att = 1.0 - d / A.w;
    return C.rgb * (B.w * att * att);
}

void main() {
    vec3 center = InstA.xyz;
    float halfSize = InstA.w;
    vec2 c = Position.xy;

    // Quad SIN girar: la rejilla de píxeles del fragment tiene que ir alineada con la pantalla (pixel art); el giro de InstC.w
    // solo rota el ruido.
    vec4 view = ViewMat * vec4(center, 1.0);
    view.xy += c * halfSize;
    gl_Position = ProjMat2 * view;
    viewDepth = -view.z;

    vec3 tint = kiLight(center, LightA0, LightB0, LightC0) + kiLight(center, LightA1, LightB1, LightC1)
              + kiLight(center, LightA2, LightB2, LightC2) + kiLight(center, LightA3, LightB3, LightC3);
    tint = min(tint, vec3(2.0)) * TintGain;
    vec3 lm = texelFetch(Sampler2, ivec2(clamp(InstD.xy, 0.0, 15.0)), 0).rgb;
    vec3 base = InstB.rgb;
    // Emisivo (brasas): ignora el mapa de luz. Lo demás: luz del mundo + la luz del ki que le llega, y un poco de la propia
    // luz del ki «encima» para que el humo gris junto a una fuente fuerte coja su color aunque sea oscuro.
    vec3 lit = mix(base * (lm + tint) + tint * 0.12, base, InstD.z);
    litColor = lit;
    opacity = InstB.a;
    params = InstC;
    corner = c;
    // Píxel de tamaño FIJO en el mundo (PixelSize bloques, 1/8 = dos texels de bloque): con un número fijo de celdas por nube,
    // una nube grande de cerca se veía con píxeles de un tercio de bloque (capturas del 2026-11-27).
    grid = clamp(2.0 * halfSize / max(PixelSize, 0.01), 4.0, 64.0);
}
