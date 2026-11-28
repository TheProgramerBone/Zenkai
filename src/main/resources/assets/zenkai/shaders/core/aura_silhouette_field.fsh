#version 150

// CAMPO COMPARTIDO del contorno de silueta (SilhouetteFlameRenderer, P4.10 del plan de auditorías, 2026-11-27). Hasta P4.10 se
// calculaba un campo POR JUGADOR a pantalla completa (~0,28 ms cada uno); ahora una sola pasada, recortada a la unión de los
// rectángulos de pantalla de los jugadores, sirve a los N.
//
// Por píxel: para cada ranura cuyo rectángulo lo contiene (Sampler4, fila = ranura), la fracción de la máscara de ESA ranura en
// una ventana de 7x7 muestras que cubre su grosor (la misma cuenta de antes, con el grosor de cada uno). Se queda la ranura con
// más cobertura. Salida:
//   R = cobertura / 49, G = suma de distancias / 49 (G/R = distancia media del cuerpo cercano, también tras el filtrado lineal),
//   B = id de la ranura (se lee SIN filtrar con texelFetch; también dentro del rectángulo con cobertura 0, para que la llama
//       sepa de quién es el hueco de al lado del halo), A = calor de la ranura (refracción pegada al cuerpo, PostFx).
// Media resolución por defecto (menos con FPS bajos): el filtrado lineal al leerlo después ya lo suaviza.

uniform sampler2D Sampler0; // máscara: R = ranura, G = distancia, A = cubierto
uniform sampler2D Sampler4; // ranuras: 5 texels por fila (rect, inner+alfa, outer+grosor, up+largo+velocidad, huella+calor+contorno+id)
uniform vec2 MaskTexel;
uniform float SlotCount;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    int n = int(SlotCount + 0.5);
    float bestSum = 0.0;
    float bestDist = 0.0;
    float bestId = 0.0;
    float bestHeat = 0.0;
    for (int i = 0; i < 8; i++) {
        if (i >= n) break;
        vec4 rect = texelFetch(Sampler4, ivec2(0, i), 0);
        if (texCoord.x < rect.x || texCoord.y < rect.y || texCoord.x > rect.z || texCoord.y > rect.w) continue;
        vec4 e = texelFetch(Sampler4, ivec2(4, i), 0);
        float id = e.w;
        float stride = e.x / 3.0;
        float sum = 0.0;
        float dist = 0.0;
        for (int y = -3; y <= 3; y++) {
            for (int x = -3; x <= 3; x++) {
                vec4 m = texture(Sampler0, texCoord + vec2(float(x), float(y)) * stride * MaskTexel);
                if (m.a > 0.5 && abs(m.r - id) < 0.03) {
                    sum += 1.0;
                    dist += m.g;
                }
            }
        }
        if (bestId == 0.0 || sum > bestSum) {
            bestSum = sum;
            bestDist = dist;
            bestId = id;
            bestHeat = e.y;
        }
    }
    fragColor = vec4(bestSum / 49.0, bestDist / 49.0, bestId, bestHeat);
}
