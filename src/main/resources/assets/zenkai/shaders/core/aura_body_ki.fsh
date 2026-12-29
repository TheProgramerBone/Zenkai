#version 150

// CUERPO "KI" (niveles MORTAL y SUPER, Místico y Beast; 2026-12-20): hasta dos capas de puntas que suben.
// TODO lo que distingue un aura es un número (claves ki_* del estilo): así un creador hace la suya sin código.
//   A = (puntas por altura, largo, afilado, curvatura)      B = (opacidad interior, filo, rayas, blanco)
//   C = (ancho 1, alto 1, ancho 2, alto 2; ancho 2 = 0 -> una sola capa)
//   D = (puntas 2, largo 2, interior 2, filo 2)             E = (blanco 2, subida, pulso, pulsos por segundo)
//   F = (perfil, movimiento, contorno atenuado, huecos)     G = (ondas de presión, cintas, ráfagas, asimetría)
// Perfil: 0 llama, 1 ancha e irregular, 2 columna, 3 cúpula. Movimiento: 0 puntas, 1 ondas, 2 bocanadas, 3 quebradas.
//   Colors = (rgb capa 1, rgb capa 2): 0 = los de la forma (exterior / interior).
// "blanco" > 0 aclara el interior; < 0 lo oscurece (auras malignas).
// Maqueta: Notas: banco/activo/auras-anime-2026-12/maqueta/niveles.py. Salida premultiplicada.

in vec2 vP;
in float vFront;
in float vTop;
in float vDist;

uniform vec4 ColorModulator;
uniform float ZenkaiFireTime;
uniform vec4 ZenkaiShellCoreColor;
uniform vec4 ZenkaiShellOuterColor;
uniform vec4 ZenkaiKiA;
uniform vec4 ZenkaiKiB;
uniform vec4 ZenkaiKiC;
uniform vec4 ZenkaiKiD;
uniform vec4 ZenkaiKiE;
uniform vec4 ZenkaiKiColors;
uniform vec4 ZenkaiKiF;
uniform vec4 ZenkaiKiG;
uniform vec4 ZenkaiKiH;   // (capas fundidas 0..1, columna serena 0..1)
// Reacción (AuraDynamics): x = temblor del borde (Kaioken), y = calor del corazón y las puntas (turbo, nacimiento, latido).
uniform vec2 ZenkaiAuraReact;
uniform float ZenkaiOrtho;
uniform float ZenkaiBloomMode;
uniform vec2 ZenkaiShellBloom;

out vec4 fragColor;

// Coordenadas de la corona (las pone main): radio en semianchos y ángulo alrededor del eje.
float ringR = 0.0;
float ringA = 0.0;

float sm(float a, float b, float x) {
    float t = clamp((x - a) / (b - a), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

float hash(vec2 p) {
    p = mod(p, 289.0);
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float fbm3(vec2 p) {
    return (vnoise(p) + 0.5 * vnoise(p * 2.03 + vec2(17.3, 9.1)) + 0.25 * vnoise(p * 4.12 + vec2(34.6, 18.2))) / 1.75;
}

float fbm4(vec2 p) {
    return (fbm3(p) * 1.75 + 0.125 * vnoise(p * 8.37 + vec2(51.9, 27.3))) / 1.875;
}

// Óvalo de Blue: más ancho abajo y con la base abierta.
float oval(float v) {
    if (v < -0.10) return 0.50;
    if (v < -0.04) return mix(0.50, 0.62, (v + 0.10) / 0.06);
    if (v < 0.04) return mix(0.62, 0.70, (v + 0.04) / 0.08);
    if (v < 0.18) return mix(0.70, 0.76, (v - 0.04) / 0.14);
    if (v < 0.40) return 0.76;
    if (v < 0.62) return mix(0.76, 0.68, (v - 0.40) / 0.22);
    if (v < 0.80) return mix(0.68, 0.55, (v - 0.62) / 0.18);
    if (v < 0.95) return mix(0.55, 0.34, (v - 0.80) / 0.15);
    if (v < 1.06) return mix(0.34, 0.10, (v - 0.95) / 0.11);
    return mix(0.10, 0.0, clamp((v - 1.06) / 0.06, 0.0, 1.0));
}

vec3 unpack(float c) {
    float r = floor(c / 65536.0);
    float g = floor((c - r * 65536.0) / 256.0);
    return vec3(r, g, c - r * 65536.0 - g * 256.0) / 255.0;
}

// Silueta base (semiancho relativo) según el perfil.
float profile(float v, float t, float seed) {
    int p = int(ZenkaiKiF.x + 0.5);
    float base = sm(-0.20, 0.06, v);
    if (p == 1) return oval(v) / 0.76 * (1.22 - 0.42 * sm(0.0, 1.0, v))
                     + (vnoise(vec2(v * 3.1 + seed, t * 0.8)) - 0.5) * 0.30 * base * sm(1.1, 0.8, v);
    if (p == 2) {
        float cap = max(v - 0.72, 0.0) / 0.44;
        return 0.92 * sqrt(max(1.0 - cap * cap, 0.0)) * mix(0.55, 1.0, sm(-0.15, 0.25, v)) * step(-0.12, v);
    }
    if (p == 3) {
        float d = (v - 0.40) / 0.72;
        return 1.12 * sqrt(max(1.0 - d * d, 0.0));
    }
    return oval(v) / 0.76;
}

// Un juego de puntas: sube cóncavo hasta la punta y corta corto por encima.
float spikes(float side, float vs, float Vc, float t, vec4 s, float seed) {
    float q = vs * s.x - t * s.w + side * 0.47 + seed * 0.31
            + (vnoise(vec2(vs * 2.3 - t * 0.9 + side * 31.0 + seed, 9.5)) - 0.5) * 1.3;
    float k = floor(q), f = q - k;
    float rnd = vnoise(vec2(mod(k, 256.0) * 7.31 + side * 53.0 + seed + 0.5, 3.5));
    float len = s.y * (0.20 + 1.25 * rnd * rnd) * sm(-0.02, 0.30, Vc) * (0.65 + 0.55 * sm(0.3, 0.95, Vc));
    int motion = int(ZenkaiKiF.y + 0.5);
    if (motion == 1) {   // ondas lisas: sin una sola punta
        float w = vs * s.x * 2.6 - t * s.w * 2.4 + side * 1.9 + seed + vnoise(vec2(vs * 2.0 - t, seed + side * 7.0)) * 2.5;
        return s.y * (0.30 + 0.30 * sin(w)) * sm(-0.02, 0.25, Vc);
    }
    if (motion == 2) {   // bocanadas redondas
        float b = vs * s.x - t * s.w * 0.55 + side * 0.5 + seed + vnoise(vec2(vs * 1.7 - t * 0.6, side * 13.0 + seed));
        float h = vnoise(vec2(mod(floor(b), 256.0) * 5.7 + side * 19.0 + seed, 8.5));
        return s.y * (0.35 + 0.9 * h) * pow(abs(sin(b * 3.14159265)), 0.55) * sm(-0.02, 0.25, Vc);
    }
    if (motion == 3) {   // quebradas: algunas largas de golpe y un diente encima
        len *= rnd > 0.62 ? 1.75 : 0.65;
        float g = fract(vs * s.x * 2.7 - t * s.w * 1.9 + side * 0.3);
        return len * (f < 0.86 ? pow(f / 0.86, s.z * 1.5) : clamp(1.0 - (f - 0.86) / 0.14, 0.0, 1.0))
             + s.y * 0.20 * (g < 0.75 ? g / 0.75 : (1.0 - g) / 0.25) * sm(0.0, 0.25, Vc);
    }
    return len * (f < 0.80 ? pow(f / 0.80, s.z) : pow(clamp(1.0 - (f - 0.80) / 0.20, 0.0, 1.0), 1.2));
}

// CORONA: la llama vista DE PUNTA (volando recto con la cámara detrás, o desde arriba); ver aura_body_fire.fsh. El vsh pone la
// lámina de cara a la pantalla y aquí las puntas salen del eje hacia fuera, con el movimiento y el largo del propio estilo.
const float PI2 = 6.2831853;

// Ruido en (ángulo, radio) sin costura: cerca de +PI se funde con el valor de -PI.
float ringNoise(float ang, float k, float y) {
    float w = sm(2.2, 3.14159265, ang);
    float n = vnoise(vec2(ang * k + 60.0, y));
    return w > 0.0 ? mix(n, vnoise(vec2((ang - PI2) * k + 60.0, y)), w) : n;
}

// Un juego de "count" puntas (entero: si no, el anillo no cierra) de paso y largo desiguales.
float crownSet(float over, float ang, float t, vec4 s, float count, float seed) {
    float sway = (vnoise(vec2(over * 3.0 - t * 1.4, seed)) - 0.5) * 0.9 * sm(-0.1, 0.4, over);
    float q = ang / PI2 * count + sway + (0.16 * sin(ang * 2.0 + seed) + 0.12 * sin(ang * 3.0 + seed * 1.7 + t * 0.35)) * count * 0.09;
    int motion = int(ZenkaiKiF.y + 0.5);
    if (motion == 1) return s.y * (0.10 + 1.0 * ringNoise(ang, 1.6, t * 0.9 + seed)) * (0.60 + 0.45 * sin(q * PI2 + 1.6 * sin(t * 0.9 + ang + seed)));   // ondas lisas
    float k = mod(floor(q), count), f = fract(q);
    float rnd = vnoise(vec2(k * 7.31 + seed, t * s.w * 0.55 + k * 3.7));
    if (motion == 2) return s.y * (0.35 + 0.9 * rnd) * pow(abs(sin(f * 3.14159265)), 0.55);          // bocanadas
    float peak = 0.38 + 0.24 * hash(vec2(k, seed));
    float shape = pow(f < peak ? f / peak : (1.0 - f) / (1.0 - peak), max(s.z, 0.6));
    float len = s.y * (0.20 + 1.25 * rnd * rnd);
    if (motion == 3) len *= rnd > 0.62 ? 1.75 : 0.65;                                                // quebradas
    return len * shape;
}

float crown(float over, float ang, float t, vec4 s, float seed) {
    float count = clamp(floor(s.x * 3.2 + 0.5), 9.0, 30.0);
    return max(crownSet(over, ang, t, s, count, seed + 3.5),
               crownSet(over, ang, t, vec4(s.x, s.y * 0.65, s.zw), floor(count * 1.5), seed + 19.5));
}

// Una capa entera: devuelve color y opacidad; "halo" sale por referencia.
vec4 layer(float X, float V, float t, vec3 base, float w, float h, vec4 s, float curl,
           float coreA, float line, float streak, float white, float seed, out float halo, out float rim, out float depth) {
    float Vc = V * 1.24 / max(h, 0.05);
    float wob = fbm3(vec2(X * 3.0 + seed, V * 3.0 - t * 1.6)) - 0.5;
    float x = X + wob * 0.06;
    float ax = abs(x);
    float core = profile(Vc, t, seed) * w;
    float o = max(ax - core + 0.08, 0.0);
    float vs = Vc - curl * o - 0.4 * o * o + wob * 0.04;
    float mez = sm(-0.16, 0.16, x);      // fundido entre lados: sin costura en la punta
    // Asimetría: cada lado crece y encoge por su cuenta.
    float eL = 1.0 + ZenkaiKiG.w * (vnoise(vec2(t * 1.3 + seed, 2.5)) - 0.5) * 1.8;
    float eR = 1.0 + ZenkaiKiG.w * (vnoise(vec2(t * 1.1 + seed + 9.0, 6.5)) - 0.5) * 1.8;
    float ext = mix(spikes(0.0, vs, Vc, t, s, seed) * eL, spikes(1.0, vs, Vc, t, s, seed) * eR, mez);
    float d = core + ext - ax;
    d -= max(-V - 0.02 - wob * 0.16, 0.0) * 2.2 + max(Vc - 1.14, 0.0) * 3.0;
    if (core <= 0.001) d = min(d, ext - 0.015);
    if (vTop > 0.0) {
        float over = ringR - w;
        d = mix(d, crown(over, ringA, t, s, seed) - over - sm(1.10, 1.28, ringR), vTop);
    }
    float body = sm(-0.012, 0.018, d) * mix(sm(-0.03, 0.17, V + wob * 0.10), 1.0, vTop);
    float soft = clamp(ZenkaiKiF.z, 0.0, 1.0);
    // Huecos que suben: la silueta se abre y el aura deja de rodear por completo.
    float hole = 1.0 - ZenkaiKiF.w * sm(0.46, 0.68, mix(vnoise(vec2(x * 2.6 + seed, V * 2.8 - t * 1.7)),
                                                      vTop > 0.0 ? ringNoise(ringA, 1.3, ringR * 2.8 - t * 1.7 + seed) : 0.0, vTop));
    body *= hole;
    float edgeK = sm(line * 1.7, line * 0.5, d) * (1.0 - soft * 0.85);
    float bright = sm(0.55, 0.95, sm(line * 1.7, line * 0.5, d)) * sm(line * 0.9, 0.0, d) * (1.0 - soft);
    float st = sm(0.58, 0.92, mix(vnoise(vec2(X * 26.0 + seed, V * 2.2 - t * 4.5)),
                                      vTop > 0.0 ? ringNoise(ringA, 9.0, ringR * 2.2 - t * 4.5 + seed) : 0.0, vTop)) * sm(0.0, 0.12, d);
    float a = body * clamp(coreA + edgeK * (0.92 - coreA) + st * streak, 0.0, 0.97);
    vec3 fill = white >= 0.0 ? mix(base, vec3(1.0), white) : base * (1.0 + white);
    // Borde más saturado que el tono base: sin él, de día las auras claras se perdían contra el cielo.
    vec3 edge = pow(max(base, vec3(0.0)), vec3(1.18)) * 0.96;
    vec3 hi = mix(base, vec3(1.0), 0.75);
    vec3 col = mix(fill, edge, edgeK);
    col = mix(col, hi, clamp(bright * 0.9 + st * 0.6, 0.0, 1.0));
    halo = sm(-0.20, 0.0, d) * mix(sm(-0.16, 0.04, V), 1.0, vTop) * (1.0 - body);
    rim = bright;
    depth = d;
    return vec4(col, a);
}

// Desplazamiento lateral del borde: dos ruidos finos y rápidos. Maqueta: Notas: banco/activo/fuego-reactivo-2026-12-29/.
float shiver(float along, float t) {
    if (ZenkaiAuraReact.x < 0.01) return 0.0;
    return ZenkaiAuraReact.x * (0.040 * (vnoise(vec2(along * 9.0, t * 15.0)) - 0.5) + 0.024 * (vnoise(vec2(along * 21.0 + 40.0, t * 20.0)) - 0.5));
}

void main() {
    float X = vP.x;
    float V = vP.y;
    float t = ZenkaiFireTime;
    float rise = ZenkaiKiE.y;
    // Centro en 0,45 y alto 2,1 semianchos: los mismos números con que el vsh coloca la lámina de punta.
    vec2 ringP = vec2(vP.x, (vP.y - 0.45) * 2.1);
    ringR = length(ringP) + shiver(ringP.x * 1.7 + ringP.y, t);
    X += shiver(V, t);
    ringA = atan(ringP.x, ringP.y);
    // Pulso: el volumen y la opacidad laten juntos (ritmo en latidos por segundo de fuego).
    float beat = ZenkaiKiE.z * sin(t * ZenkaiKiE.w * 6.2831853);
    X /= 1.0 + 0.07 * beat;
    ringR /= 1.0 + 0.07 * beat;
    vec3 c1 = ZenkaiKiColors.x > 0.5 ? unpack(ZenkaiKiColors.x) : ZenkaiShellOuterColor.rgb;
    bool own2 = ZenkaiKiColors.y > 0.5;
    vec3 c2 = own2 ? unpack(ZenkaiKiColors.y) : ZenkaiShellCoreColor.rgb;
    // Formas de un solo tono: la capa de dentro se aclara para que las dos coronas se distingan.
    if (!own2 && ZenkaiKiColors.x < 0.5 && distance(c1, c2) < 0.10) c2 = mix(c2, vec3(1.0), 0.25);

    float halo = 0.0, rim = 0.0, d1 = 0.0;
    float veil = clamp(ZenkaiKiH.y, 0.0, 1.0);
    // La columna de Ultra Instinto sustituye a las dos capas de puntas.
    vec4 l = veil > 0.01 ? vec4(c1, 0.0) : layer(X, V, t, c1, ZenkaiKiC.x, ZenkaiKiC.y, vec4(ZenkaiKiA.xyz, rise), ZenkaiKiA.w,
                   ZenkaiKiB.x, ZenkaiKiB.y, ZenkaiKiB.z, ZenkaiKiB.w, 0.0, halo, rim, d1);
    vec3 col = l.rgb;
    float a = l.a;
    float emitRim = rim;
    vec3 haloCol = pow(max(c1, vec3(0.0)), vec3(1.18)) * 0.96;
    if (ZenkaiKiC.z > 0.01 && veil <= 0.01) {
        float halo2, rim2, d2;
        vec4 m = layer(X, V, t, c2, ZenkaiKiC.z, ZenkaiKiC.w, vec4(ZenkaiKiD.xy, ZenkaiKiA.z, rise * 1.25), ZenkaiKiA.w,
                       ZenkaiKiD.z, ZenkaiKiD.w, ZenkaiKiB.z, ZenkaiKiE.x, 7.0, halo2, rim2, d2);
        float na = m.a + a * (1.0 - m.a);
        vec3 apart = (m.rgb * m.a + col * a * (1.0 - m.a)) / max(na, 0.0001);
        // FUNDIDAS: la capa de dentro no dibuja filo propio; es un tono que se difumina hacia el borde de la de fuera.
        float blend = clamp(ZenkaiKiH.x, 0.0, 1.0);
        float g = sm(-0.14, 0.24, d2);
        float white2 = ZenkaiKiE.x;
        vec3 glowC = white2 >= 0.0 ? mix(c2, vec3(1.0), white2) : c2 * (1.0 + white2);
        vec3 fused = mix(col, glowC, g * 0.80);
        float fa = a + (1.0 - a) * g * ZenkaiKiD.z * 0.55;
        col = mix(apart, fused, blend);
        a = mix(na, fa, blend);
        emitRim = max(emitRim, rim2 * m.a * (1.0 - blend));
    }

    a = clamp(a * (1.0 + 0.35 * beat), 0.0, 0.97);
    vec3 hot = mix(c2, vec3(1.0), 0.65);
    // Calor: corazón de la llama y filo de las puntas.
    float heat = clamp(ZenkaiAuraReact.y, 0.0, 1.0) * max(emitRim, 0.30 * sm(0.10, 0.45, d1)) * (1.0 - veil);
    col = mix(col, hot, heat);
    emitRim = max(emitRim, heat * 0.8);

    // COLUMNA serena (Ultra Instinto, 2026-12-29): borde añil difuso, interior cian lechoso y vetas largas que suben. Solo
    // degradados: con umbrales duros y ruido fino se leía como ruido (queja del usuario).
    // Maqueta: Notas: banco/activo/ultra-instinto-2026-12-29/maqueta_ui.py (opción B).
    if (veil > 0.01) {
        float reach = max(ZenkaiKiA.y, 0.2);
        // Con Kaioken llegan los colores de la forma y el interior casi blanco se comía el rojo.
        if (ZenkaiKiColors.x < 0.5) c2 = mix(c1, c2, 0.45);
        float Vt = V / mix(1.0, reach, 0.6);
        float sway = (vnoise(vec2(V * 2.4 - t * 0.8, 3.5)) - 0.5) * 0.11;
        float r = abs(X + sway) / (0.80 - 0.09 * sm(0.45, 0.95, V));
        float env = sm(1.10, 0.42, r) * sm(-0.09, 0.14, V) * sm(1.14, 0.50, Vt);
        float m = (vnoise(vec2(X * 4.0, V * 2.85 - t * 1.5)) + 0.5 * vnoise(vec2(X * 8.1 + 17.3, V * 5.8 - t * 3.0 + 9.1))) / 1.5;
        float m2 = vnoise(vec2(X * 8.8 + 7.0, V * 4.5 - t * 2.4));
        float vio = vnoise(vec2(X * 3.3 + 30.0, V * 2.7 - t * 1.1));
        float fleck = vnoise(vec2(X * 14.3 + 50.0, V * 6.6 - t * 3.6));
        if (vTop > 0.0) {
            // De punta las vetas salen del eje hacia fuera.
            env = mix(env, sm(1.15, 0.45, ringR / mix(1.0, reach, 0.6)), vTop);
            m = mix(m, ringNoise(ringA, 2.4, ringR * 2.2 - t * 1.5), vTop);
            m2 = mix(m2, ringNoise(ringA, 5.0, ringR * 3.2 - t * 2.4 + 20.0), vTop);
            vio = mix(vio, ringNoise(ringA, 1.9, ringR * 2.0 - t * 1.1 + 40.0), vTop);
            fleck = mix(fleck, ringNoise(ringA, 8.0, ringR * 4.6 - t * 3.6 + 60.0), vTop);
        }
        float h = clamp(env * (0.58 + 0.80 * (m - 0.5) + 0.25 * (m2 - 0.5)), 0.0, 1.0);
        // Rampa continua: capa 1 (borde) -> capa 2 -> blanco.
        vec3 vc = mix(c1, mix(c1, c2, 0.4), sm(0.0, 0.30, h));
        vc = mix(vc, c2, sm(0.26, 0.58, h));
        vc = mix(vc, vec3(1.0), 0.65 * sm(0.55, 0.95, h));
        // Violeta sacado del color del borde, según lo saturado que sea: en Señal casi no se nota.
        float sat = max(c1.r, max(c1.g, c1.b)) - min(c1.r, min(c1.g, c1.b));
        vec3 violet = clamp(c1 + vec3(0.47, 0.12, 0.16) * sat * 1.5, 0.0, 1.0);
        vc = mix(vc, violet, 0.45 * sm(0.50, 0.78, vio) * env);
        float spark = sm(0.62, 1.0, fleck) * env;
        col = mix(vc, vec3(1.0), 0.60 * spark);
        // El centro pesa menos: sobre la cabeza no debe quedar un bloque macizo.
        a = env * (0.70 + 0.45 * h) * veil * clamp(1.0 + 0.35 * beat, 0.0, 1.3);
        halo = 0.0;
        emitRim = 0.55 * h + 0.45 * spark;
    }

    // Ondas de presión: arcos que suben desde los pies y se abren.
    if (ZenkaiKiG.x > 0.01) {
        for (int i = 0; i < 2; i++) {
            float p = fract(t * 0.55 + float(i) * 0.5);
            float wide = 0.50 + 0.60 * p;
            float u = clamp(X / wide, -1.0, 1.0);
            // Media elipse de frente (el centro baja, los extremos suben): un aro que rodea, no una barra.
            float dy = V - (p * 0.95 - 0.13 * sqrt(1.0 - u * u));
            float ring = sm(0.022, 0.003, abs(dy)) * sm(1.0, 0.75, abs(u)) * sm(0.15, 0.55, abs(u) + p)
                       * (1.0 - p) * sm(-0.02, 0.06, V);
            // De punta el aro que sube se ve como un círculo que se abre.
            if (vTop > 0.0) ring = mix(ring, sm(0.040, 0.006, abs(ringR - (0.30 + 0.85 * p))) * (1.0 - p) * sm(0.0, 0.2, p), vTop);
            float ra = ring * ZenkaiKiG.x * 0.65;
            col = mix(col, hot, ra / max(a + ra * (1.0 - a), 0.001));
            a = a + ra * (1.0 - a);
            emitRim = max(emitRim, ra);
        }
    }
    // Cintas sinuosas que ascienden.
    if (ZenkaiKiG.y > 0.01) {
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float side = mod(k, 2.0) * 2.0 - 1.0;
            float xr = side * (0.30 + 0.09 * k) + 0.20 * sin(V * (5.0 + k) - t * (2.6 + 0.4 * k) + k * 2.1);
            float span = sm(0.0, 0.25, V - 0.05 * k) * sm(1.08, 0.62, V + 0.05 * k);
            float flow = sm(0.25, 0.75, vnoise(vec2(k * 11.0, V * 2.4 - t * (1.8 + 0.2 * k))));
            float ra = sm(0.045, 0.006, abs(X - xr)) * span * flow * ZenkaiKiG.y * (1.0 - vTop);
            col = mix(col, hot, ra / max(a + ra * (1.0 - a), 0.001));
            a = a + ra * (1.0 - a);
            emitRim = max(emitRim, ra * 0.6);
        }
    }
    // Ráfagas: esquirlas que rompen la silueta hacia fuera.
    if (ZenkaiKiG.z > 0.01) {
        vec2 q = vec2(X * 0.55, V - 0.42);
        float r = length(q);
        float ang = atan(q.y, q.x) * 7.0;
        float cell = floor(ang);
        float clock = t * 2.2 + hash(vec2(cell, 3.0));
        float alive = step(1.0 - 0.35 * ZenkaiKiG.z, hash(vec2(cell, floor(clock))));
        float front = 0.36 + fract(clock) * 0.42;
        float thin = sm(0.34, 0.04, abs(fract(ang) - 0.5));
        float ra = alive * thin * sm(front - 0.20, front - 0.05, r) * sm(front + 0.03, front - 0.02, r)
                 * mix(sm(-0.02, 0.10, V), 1.0, vTop) * (1.0 - fract(clock));
        col = mix(col, mix(c1, hot, 0.5), ra / max(a + ra * (1.0 - a), 0.001));
        a = a + ra * (1.0 - a);
        emitRim = max(emitRim, ra);
    }

    if (vFront > 0.5) {
        a *= sm(0.22, -0.02, V) * (veil > 0.01 ? 0.18 : 0.70) * (1.0 - vTop);   // la columna serena no debe quemar las piernas
        halo = 0.0;
    }
    float glow = halo * halo * max(1.0 - a, 0.0) * 0.30;
    float alpha = a + glow;
    if (alpha < 0.004) discard;
    col = (col * a + haloCol * glow) / alpha;
    float emit = mix(0.25, 0.08 + 0.30 * emitRim, a / alpha);

    // De punta el centro se abre para que se vea el cuerpo, y el conjunto pesa menos.
    alpha *= mix(1.0, 0.80 * mix(0.35, 1.0, sm(0.12, 0.50, ringR)), vTop);
    if (ZenkaiOrtho > 1.5) alpha *= sm(0.30, 0.80, abs(X)) * sm(0.55, 0.20, V);
    else if (ZenkaiOrtho < 0.5) alpha *= sm(0.6, 1.6, vDist);
    if (ZenkaiBloomMode > 0.5) alpha *= ZenkaiShellBloom.x * (0.20 + 0.45 * emit);

    alpha = clamp(alpha * ColorModulator.a * 1.25, 0.0, 0.97);
    fragColor = vec4(col * ColorModulator.rgb * alpha, alpha * (1.0 - clamp(emit, 0.0, 1.0)));
}
