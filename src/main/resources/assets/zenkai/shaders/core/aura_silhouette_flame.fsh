#version 150

// LLAMA del contorno de silueta (SilhouetteFlameRenderer, 2026-10-26, referencia smoke.png del usuario): lenguas finas pegadas
// al borde REAL del jugador que lamen hacia arriba, en dos bandas duras (interior clara pegada al cuerpo, exterior del color de
// fuera). Sin degradado continuo, como el resto del aura.
//
// P4.10 (2026-11-27): UNA pasada para los N jugadores (antes, una a pantalla completa por jugador). Los parámetros de cada
// ranura llegan en Sampler4 (fila = ranura) y el campo es el compartido (B = id de la ranura dueña de ese texel). Por píxel se
// prueban las ranuras cuyo rectángulo lo contiene, de la ÚLTIMA a la primera (antes la última se pintaba encima), y gana la
// primera que dibuja. La cuenta de cada ranura es la de antes, línea a línea: el look aprobado no cambia.
//
// El "arriba" es el del jugador EN PANTALLA (Up), no el de la pantalla: con la cámara inclinada las lenguas siguen saliendo
// hacia su cabeza. Las coordenadas del ruido van en unidades de grosor, así el dibujo no cambia con la distancia.
//
// OCLUSIÓN (2026-10-26): la pasada va sin test de depth, así que fuera del cuerpo se compara a mano la escena (Sampler3, depth
// copiado a R32F) con la distancia del cuerpo cercano que propaga el campo (G/R): si lo de la escena está claramente MÁS CERCA,
// algo tapa ese trozo del contorno y no se pinta. La línea clara de DENTRO tampoco se pinta en un corte con algo que tapa (el
// borde de arriba de un bloque delante de las piernas): solo donde al lado hay borde de verdad (lo de detrás del jugador).
//
// DEPTH (2026-10-26): la llama ESCRIBE depth (el del cuerpo cercano, nunca más lejos que la escena). Lo translúcido, las
// partículas y las entidades de bloque se dibujan DESPUÉS de esta pasada: sin depth, lo que estaba DETRÁS del jugador (agua,
// cristal, partículas) se pintaba encima de las lenguas. Lo que está delante sigue pasando el test y la tiñe, como al cuerpo.

uniform sampler2D Sampler0; // máscara: R = ranura, G = distancia, A = cubierto
uniform sampler2D Sampler1; // campo compartido (R cobertura, G distancias, B id, A calor)
uniform sampler2D Sampler2; // aura_noise.png
uniform sampler2D Sampler3; // depth de la escena (R32F)
uniform sampler2D Sampler4; // ranuras (ver aura_silhouette_field.fsh)
uniform vec2 ProjParams;    // m22 y m32 de la proyección
uniform float Occlusion;    // 1 = descartar lo tapado (0 solo para comparar en el arnés)
uniform float WriteDepth;   // 1 = escribir el depth del cuerpo (0 solo para comparar en el arnés)
uniform vec2 ScreenSize;
uniform float Time;
uniform float SlotCount;

in vec2 texCoord;
out vec4 fragColor;

float noiseR(vec2 uv) { return texture(Sampler2, fract(uv)).r; }
float noiseG(vec2 uv) { return texture(Sampler2, fract(uv)).g; }

// Campo de la ranura id en uv: el filtrado lineal de siempre, pero 0 si ese texel es de otra ranura (o de ninguna).
vec4 fieldOf(vec2 uv, float id) {
    ivec2 sz = textureSize(Sampler1, 0);
    ivec2 t = clamp(ivec2(uv * vec2(sz)), ivec2(0), sz - 1);
    if (abs(texelFetch(Sampler1, t, 0).b - id) > 0.03) return vec4(0.0);
    return texture(Sampler1, uv);
}

// Distancia del cuerpo cercano según el campo (muestra con más cobertura de las dos); 1e4 si no hay.
float bodyDist(vec4 a, vec4 b) {
    vec4 f = a.r >= b.r ? a : b;
    return f.r > 0.001 ? f.g / f.r : 1.0e4;
}

// Lo de la escena está delante del contorno: margen de medio bloque, las lenguas tienen volumen y el suelo justo delante de
// los pies no debe comérselas.
float linearAt(vec2 uv) {
    return ProjParams.y / ((texture(Sampler3, uv).r * 2.0 - 1.0) + ProjParams.x);
}

bool hidden(vec4 a, vec4 b) {
    if (Occlusion < 0.5) return false;
    return linearAt(texCoord) < bodyDist(a, b) - 0.5;
}

// Depth del fragmento: el del cuerpo a esa distancia, sin alejar nunca lo que ya hay en la escena.
float depthFor(float dist) {
    float scene = texture(Sampler3, texCoord).r;
    if (WriteDepth < 0.5 || dist > 1.0e3) return scene;
    float ndc = ProjParams.y / dist - ProjParams.x;
    return min(clamp(ndc * 0.5 + 0.5, 0.0, 1.0), scene);
}

// ¿Es este píxel del borde interior un borde DE VERDAD? Busca alrededor (hasta el grosor) un píxel que no sea del jugador y
// cuya escena NO esté delante de él: el fondo. Si solo hay cosas que lo tapan, es un corte (bloque, otra entidad) y no lleva línea.
bool realEdge(float bodyD, float id, float thickness) {
    if (Occlusion < 0.5) return true;
    for (int r = 1; r <= 3; r++) {
        float rad = thickness * 0.35 * float(r);
        for (int k = 0; k < 8; k++) {
            float a = float(k) * 0.785398;
            vec2 uv = texCoord + vec2(cos(a), sin(a)) * rad / ScreenSize;
            vec4 n = texture(Sampler0, uv);
            if (n.a > 0.5 && abs(n.r - id) < 0.03) continue;
            if (linearAt(uv) >= bodyD - 0.5) return true;
        }
    }
    return false;
}

// La cuenta de una ranura (la de antes de P4.10, con sus parámetros de Sampler4). false = esta ranura no dibuja aquí.
bool shade(int i, vec4 m, out vec4 color, out float depth) {
    color = vec4(0.0);
    depth = 1.0;
    vec4 rect = texelFetch(Sampler4, ivec2(0, i), 0);
    if (texCoord.x < rect.x || texCoord.y < rect.y || texCoord.x > rect.z || texCoord.y > rect.w) return false;
    vec4 e = texelFetch(Sampler4, ivec2(4, i), 0);
    if (e.z < 0.5) return false; // ranura solo de calor: sin contorno
    vec4 cIn = texelFetch(Sampler4, ivec2(1, i), 0);
    vec4 cOut = texelFetch(Sampler4, ivec2(2, i), 0);
    vec4 look = texelFetch(Sampler4, ivec2(3, i), 0);
    float id = e.w;
    vec3 inner = cIn.rgb;
    vec3 outer = cOut.rgb;
    float thickness = cOut.a;
    vec2 up = look.xy;
    float reach = look.z;
    float speed = look.w;
    float alphaK = cIn.a;

    vec2 frag = texCoord * ScreenSize;
    bool self = m.a > 0.5 && abs(m.r - id) < 0.03;
    vec4 nearS = fieldOf(texCoord, id);
    float near = nearS.r;

    vec2 side = vec2(up.y, -up.x);
    vec2 p = vec2(dot(frag, side), dot(frag, up)) / thickness;
    float rise = Time * 2.6 * speed;

    // HALO LISO (estilo con "mid" y "far"; Ultra Instinto, 2026-12-29): degradado continuo del blanco pegado al cuerpo a los tonos
    // de fuera, sin lenguas, motas ni cortes. El usuario veía ruido en las cuatro bandas dentadas de antes.
    vec4 cMid = texelFetch(Sampler4, ivec2(5, i), 0);
    if (cMid.a > 0.5) {
        vec3 far = texelFetch(Sampler4, ivec2(6, i), 0).rgb;
        float breath = 0.94 + 0.06 * sin(Time * 2.2 * speed);
        if (self) {
            float line = smoothstep(0.70, 0.50, near);
            if (line < 0.02 || !realEdge(m.g, id, thickness)) return false;
            depth = depthFor(m.g);
            color = vec4(inner, alphaK * 0.75 * line * breath);
            return true;
        }
        // El campo son 7x7 muestras y sale a escalones: se promedia alrededor para que el degradado no los enseñe.
        vec4 sumS = nearS * 2.0;
        for (int k = 0; k < 8; k++) {
            float ang = float(k) * 0.785398;
            sumS += fieldOf((frag + vec2(cos(ang), sin(ang)) * thickness * (k % 2 == 0 ? 0.30 : 0.16)) / ScreenSize, id);
        }
        vec4 haloAvg = sumS / 10.0;
        float g = clamp(haloAvg.r * 2.0, 0.0, 1.0);
        if (g < 0.01 || hidden(haloAvg, haloAvg)) return false;
        vec3 c = mix(far, outer, smoothstep(0.0, 0.22, g));
        c = mix(c, cMid.rgb, smoothstep(0.18, 0.46, g));
        c = mix(c, inner, smoothstep(0.42, 0.74, g));
        float k = alphaK * g * g * smoothstep(0.0, 0.50, g) * breath;
        // Lo translúcido no escribe el depth del cuerpo: la columna se dibuja después y quedaba recortada en un anillo oscuro.
        depth = k > 0.80 ? depthFor(bodyDist(haloAvg, haloAvg)) : texture(Sampler3, texCoord).r;
        color = vec4(c, k);
        return true;
    }

    if (self) {
        // Sobre el cuerpo: solo una línea clara justo en el borde (la de la referencia), que tiembla.
        float flick = noiseG(vec2(p.x * 0.21, (p.y - rise * 1.3) * 0.09));
        float rim = 1.0 - step(0.62 + 0.18 * flick, near);
        if (rim < 0.5 || !realEdge(m.g, id, thickness)) return false;
        depth = depthFor(m.g);
        color = vec4(inner, alphaK * 0.9);
        return true;
    }

    // Fuera: el campo leído DESPLAZADO hacia abajo saca lenguas hacia arriba. Un ruido grande decide dónde hay lengua larga
    // (pocas y altas, como smoke.png) y uno fino rompe el borde para que no sea un halo liso.
    float big = noiseR(vec2(p.x * 0.13, (p.y - rise) * 0.035));
    float fine = noiseG(vec2(p.x * 0.33 + 0.37, (p.y - rise * 1.6) * 0.15));
    float tongue = smoothstep(0.42, 0.92, big);
    float lick = (0.35 + 4.2 * tongue * tongue) * reach;
    float sway = noiseG(vec2(p.x * 0.05 + 0.5, (p.y - rise * 0.6) * 0.04)) - 0.5;
    vec2 shifted = frag - (up * lick + side * sway * 0.8 * lick) * thickness;
    vec4 liftedS = fieldOf(shifted / ScreenSize, id);
    float lifted = liftedS.r;
    float density = max(lifted, near) - fine * 0.30 * (1.0 - near);

    // Motas de vapor (clip del Legendario): puntos sueltos que suben junto al contorno.
    vec2 cell = floor(vec2(p.x * 0.9, (p.y - rise * 1.1) * 0.9));
    float h = fract(sin(dot(cell, vec2(127.1, 311.7))) * 43758.5453);
    vec2 inCell = fract(vec2(p.x * 0.9, (p.y - rise * 1.1) * 0.9)) - 0.5;
    vec4 haloS = fieldOf((frag - up * 1.5 * thickness) / ScreenSize, id);
    float halo = haloS.r;
    bool mote = h > 0.93 && dot(inCell, inCell) < 0.06 && halo > 0.02 && density < 0.10;
    if (mote) {
        if (hidden(nearS, haloS)) return false;
        depth = depthFor(bodyDist(nearS, haloS));
        color = vec4(mix(outer, inner, step(0.97, h)), alphaK * 0.9);
        return true;
    }

    if (density < 0.10 || hidden(nearS, liftedS)) return false;
    depth = depthFor(bodyDist(nearS, liftedS));
    // Banda interior FINA (smoke.png: una línea amarilla pegada al cuerpo; el resto, lenguas verdes).
    color = density > 0.48 ? vec4(inner, alphaK) : vec4(outer, alphaK * 0.85);
    return true;
}

void main() {
    vec4 m = texture(Sampler0, texCoord);
    int n = int(SlotCount + 0.5);
    for (int i = 7; i >= 0; i--) {
        if (i >= n) continue;
        vec4 color;
        float depth;
        if (shade(i, m, color, depth)) {
            gl_FragDepth = depth;
            fragColor = color;
            return;
        }
    }
    discard;
}
