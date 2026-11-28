#version 150

// Humo y polvo (KiSmoke, P4.9). Cada nube es un disco de ruido pixelado:
// - REJILLA DE PÍXELES: la esquina se encaja en celdas de tamaño fijo en el mundo (grid, del vertex) antes de nada, así el humo se ve hecho de píxeles
//   grandes como el resto del arte (nada de degradado suave).
// - DISOLUCIÓN POR UMBRAL: densidad = disco + ruido; el píxel existe si la densidad supera un umbral que sube con la edad. La nube
//   se deshace en píxeles sueltos en vez de volverse transparente por igual.
// - BORDE OSCURO: la franja de densidad justo por encima del umbral sale más oscura (EdgeDark), contorno de viñeta.
// - FUNDIDO CONTRA LA GEOMETRÍA: con el depth de la escena, cerca de una superficie el umbral sube y la opacidad baja: el humo
//   se deshace contra el suelo en vez de cortarse en una línea recta. Cerca de la cámara también se aparta.
// Salida en alfa PREMULTIPLICADO (ONE, ONE_MINUS_SRC_ALPHA), como el ki.

uniform sampler2D DepthSampler;
uniform vec2 ScreenSize;
uniform vec2 DepthParams;   // (m22, m32) de la proyección: profundidad lineal = m32 / (z_ndc + m22)
uniform float SoftRange;
uniform float EdgeDark;

in vec2 corner;
in vec3 litColor;
in float opacity;
flat in vec4 params;
flat in float grid;
in float viewDepth;

out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float linearDepth(float d) {
    return DepthParams.y / ((d * 2.0 - 1.0) + DepthParams.x);
}

void main() {
    float age = params.x;
    float seed = params.y;
    float kind = params.z;   // 0 humo, 1 polvo, 2 brasa
    float roll = params.w;

    // Encaje en la rejilla de píxeles.
    vec2 cell = floor((corner * 0.5 + 0.5) * grid);
    vec2 g = (cell + 0.5) / grid * 2.0 - 1.0;
    float r = length(g);
    if (r > 1.0) discard;

    // Ruido girado por la semilla de cada nube: ninguna se parece a la de al lado.
    vec2 q = vec2(g.x * cos(roll) - g.y * sin(roll), g.x * sin(roll) + g.y * cos(roll));
    float n = noise(q * 2.3 + seed * 37.0) * 0.65 + noise(q * 4.7 - seed * 11.0) * 0.35;
    float body = 1.0 - r * r;
    float dens = kind > 1.5 ? body : body * 0.7 + n * 0.55 - 0.1;

    // Umbral: nace casi lleno (la nube se abre ya formada) y desde la mitad de su vida se va comiendo en píxeles.
    float thr = mix(0.12, 0.92, smoothstep(0.35, 1.0, age));
    // Recién nacida, el borde también entra con el umbral alto: aparece de dentro afuera, sin pop.
    thr = max(thr, 0.6 * (1.0 - smoothstep(0.0, 0.08, age)));

    // Fundido contra la escena (y contra la cámara).
    float scene = linearDepth(texture(DepthSampler, gl_FragCoord.xy / ScreenSize).r);
    float gap = scene - viewDepth;
    if (gap <= 0.0) discard;
    float soft = clamp(gap / SoftRange, 0.0, 1.0);
    soft *= clamp((viewDepth - 0.4) / 1.6, 0.0, 1.0);
    // Brasas (P4.10): son puntos, no nubes que tocan el suelo. Con el fundido nacían pegadas al cuerpo del jugador (a menos de
    // SoftRange de él) y se deshacían antes de verse (capturas del 2026-11-27: solo se veían las del Oozaru, más lejos de su
    // cuerpo). Solo se apartan de la cámara.
    if (kind > 1.5) soft = clamp((viewDepth - 0.4) / 1.6, 0.0, 1.0);
    thr += (1.0 - soft) * 0.55;

    if (dens < thr) discard;

    // Borde de viñeta: la franja justo por encima del umbral, más oscura. Brasas sin borde.
    float rim = (dens - thr) < 0.09 && kind < 1.5 ? EdgeDark : 1.0;
    // Opacidad en dos escalones (núcleo y orla), nunca un degradado continuo.
    float a = opacity * (dens - thr > 0.22 ? 1.0 : 0.7) * mix(0.55, 1.0, soft);
    vec3 col = litColor * rim;
    // Brasas (P4.10): titilan a saltos (dos niveles, ~14 veces por segundo de su vida) y el centro va más claro, como un
    // ascua; sin degradado.
    if (kind > 1.5) {
        col *= (hash(vec2(seed * 91.0, floor(age * 14.0))) > 0.45 ? 1.15 : 0.7) * (r < 0.45 ? 1.35 : 1.0);
    }
    fragColor = vec4(col * a, a);
}
