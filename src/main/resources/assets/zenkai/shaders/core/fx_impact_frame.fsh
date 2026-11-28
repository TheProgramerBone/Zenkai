#version 150

// Fotograma de impacto (PostFx, P4.7 del plan de auditorías, 2026-11-27): 2-3 ticks de pantalla en blanco y negro de alto
// contraste. Idea de DragonMineZ: UMBRAL ADAPTATIVO — la luminancia se normaliza por el brillo máximo de 9 puntos de la imagen,
// así el corte cae en el mismo sitio en una cueva oscura que en la nieve a mediodía (sin eso, de noche salía negro entero y de
// día blanco entero).
//   Mode  0 intenso (dos tonos con una franja gris fina), 1 suave (mezclado con la escena, sin negro absoluto),
//         2 invertido (paleta negativa: accesibilidad, idea de DMZ).
//   Style 0 normal (negro/blanco), 1 Black Flash (negro / rojo / blanco rosado, referencia de Jujutsu Kaisen).

uniform sampler2D Sampler0; // copia de la escena
uniform float Mode;
uniform float Style;
uniform float Contrast; // 1 = de fábrica; más alto, franja gris más estrecha

in vec2 texCoord;
out vec4 fragColor;

float lum(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }

void main() {
    float peak = 0.0;
    float mean = 0.0;
    for (int i = 0; i < 3; i++) {
        for (int j = 0; j < 3; j++) {
            vec2 p = vec2(0.2 + 0.3 * float(i), 0.2 + 0.3 * float(j));
            float s = lum(texture(Sampler0, p).rgb);
            peak = max(peak, s);
            mean += s / 9.0;
        }
    }
    vec3 scene = texture(Sampler0, texCoord).rgb;
    // Luminancia DESENFOCADA (caja 3x3 a 6 px): sin esto la textura de la hierba o la piedra cruza el corte píxel a píxel y
    // sale ruido blanco y negro en vez de zonas planas de viñeta (capturas 2026-11-27).
    vec2 px = 6.0 / vec2(textureSize(Sampler0, 0));
    float lb = 0.0;
    for (int i = -1; i <= 1; i++) {
        for (int j = -1; j <= 1; j++) {
            lb += lum(texture(Sampler0, texCoord + vec2(float(i), float(j)) * px).rgb);
        }
    }
    float l = (lb / 9.0) / max(peak, 0.12);
    // Corte en el brillo MEDIO relativo al máximo (capturas 2026-11-27: con un corte fijo en 0,42 del máximo, cielo, pared y
    // hierba salían blancos; con la media, lo que está por debajo de la media de la escena pasa a negro).
    float cut = clamp(mean / max(peak, 0.12), 0.3, 0.85);

    float band = 0.12 / max(Contrast, 0.1);
    float q;
    if (l < cut - band) q = 0.0;
    else if (l < cut + band) q = 0.5;
    else q = 1.0;

    if (Mode > 1.5) q = 1.0 - q;

    vec3 col;
    if (Style > 0.5) {
        vec3 black = vec3(0.02, 0.0, 0.0);
        vec3 red = vec3(0.82, 0.06, 0.10);
        vec3 pale = vec3(1.0, 0.86, 0.86);
        col = q < 0.25 ? black : (q < 0.75 ? red : pale);
    } else {
        col = vec3(q);
    }

    if (Mode > 0.5 && Mode < 1.5) {
        col = max(col, vec3(0.18));
        col = mix(scene, col, 0.4);
    }
    fragColor = vec4(col, 1.0);
}
