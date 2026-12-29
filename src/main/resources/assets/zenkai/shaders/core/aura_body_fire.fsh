#version 150

// CUERPO "CAMPO DE FUEGO" (ver el vsh). La forma llega en uniforms (claves fire_* de la familia o del
// estilo). ZenkaiFire = (paleta, colores de la forma, opacidad del interior, pulso).
// Paletas: 0 God (fuego blanco por dentro), 1 Golden fija, 2 Blue fija (lenguas), 3 campo con los
// colores de la forma, 4 lenguas con los colores de la forma, 5 campo oscuro (negro con borde vivo).
// Golden y Blue pasan a los colores de la forma con ZenkaiFire.y = 1 (Kaioken).
// Salida PREMULTIPLICADA, como el resto de cuerpos. La maqueta de la que salen los números está en
// Notas: banco/activo/auras-anime-2026-12/maqueta/campo_de_fuego.py.

in vec2 vP;
in float vFront;
in float vTop;
in float vDist;

uniform vec4 ColorModulator;
uniform float GameTime;
uniform float ZenkaiFireTime;          // segundos x ritmo, integrados en Java (sin saltos al cambiar el ritmo)
uniform vec4 ZenkaiShellCoreColor;    // tono interior de la forma
uniform vec4 ZenkaiShellOuterColor;   // tono exterior de la forma
uniform vec4 ZenkaiFire;
uniform vec4 ZenkaiFireShape;   // deformación, amplitud, escala x, escala y
uniform vec4 ZenkaiFireEdge;    // subida, crestas, jirones, largo de lengua
// Reacción (AuraDynamics): x = temblor del borde (Kaioken), y = calor del corazón y las puntas (turbo, nacimiento, latido).
uniform vec2 ZenkaiAuraReact;
uniform float ZenkaiOrtho;
uniform float ZenkaiBloomMode;
uniform vec2 ZenkaiShellBloom;

out vec4 fragColor;

// smoothstep que admite a > b (rampa al revés); el de GLSL no lo define.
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

// Perfil de lágrima de God/Golden: base abierta, lo más ancho a un tercio, punta arriba.
float tear(float v) {
    if (v < -0.12) return 0.0;
    if (v < -0.03) return mix(0.0, 0.55, (v + 0.12) / 0.09);
    if (v < 0.06) return mix(0.55, 0.80, (v + 0.03) / 0.09);
    if (v < 0.30) return mix(0.80, 1.0, (v - 0.06) / 0.24);
    if (v < 0.55) return mix(1.0, 0.90, (v - 0.30) / 0.25);
    if (v < 0.80) return mix(0.90, 0.62, (v - 0.55) / 0.25);
    if (v < 1.0) return mix(0.62, 0.22, (v - 0.80) / 0.20);
    return mix(0.22, 0.0, clamp((v - 1.0) / 0.15, 0.0, 1.0));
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

// Rampa de God (y de cualquier forma cuando mandan sus colores).
vec3 rampForm(float h, vec3 inner, vec3 outer) {
    vec3 deep = outer * 0.68;
    vec3 light = clamp(inner + vec3(0.05, 0.24, 0.08), 0.0, 1.0);
    vec3 core = mix(light, vec3(1.0), 0.72);
    if (h < 0.10) return mix(deep, outer, h / 0.10);
    if (h < 0.24) return mix(outer, mix(outer, inner, 0.08), (h - 0.10) / 0.14);
    if (h < 0.30) return mix(mix(outer, inner, 0.08), inner, (h - 0.24) / 0.06);
    if (h < 0.40) return mix(inner, light, (h - 0.30) / 0.10);
    if (h < 0.58) return mix(light, core, (h - 0.40) / 0.18);
    return core;
}

vec3 rgb(float r, float g, float b) { return vec3(r, g, b) / 255.0; }

vec3 rampGolden(float h) {
    if (h < 0.09) return mix(rgb(55., 0., 35.), rgb(105., 8., 28.), h / 0.09);
    if (h < 0.16) return mix(rgb(105., 8., 28.), rgb(225., 60., 0.), (h - 0.09) / 0.07);
    if (h < 0.26) return mix(rgb(225., 60., 0.), rgb(255., 150., 0.), (h - 0.16) / 0.10);
    if (h < 0.36) return mix(rgb(255., 150., 0.), rgb(255., 205., 0.), (h - 0.26) / 0.10);
    if (h < 0.48) return mix(rgb(255., 205., 0.), rgb(255., 232., 30.), (h - 0.36) / 0.12);
    if (h < 0.66) return mix(rgb(255., 232., 30.), rgb(255., 246., 120.), (h - 0.48) / 0.18);
    return mix(rgb(255., 246., 120.), rgb(255., 253., 205.), clamp((h - 0.66) / 0.34, 0.0, 1.0));
}

// God: los dos tonos FUNDIDOS. Sin los escalones de rampForm (el amarillo se leía como manchas sueltas sobre el
// rojo): transiciones anchas y solapadas, y el tono claro solo se insinúa en el corazón de la llama.
vec3 rampFused(float h, vec3 inner, vec3 outer) {
    vec3 col = mix(outer * 0.72, outer, sm(0.0, 0.16, h));
    col = mix(col, inner, sm(0.05, 1.05, h) * 0.85);
    return mix(col, mix(inner, vec3(1.0), 0.55), sm(0.55, 1.25, h) * 0.70);
}

// Colores de la forma tal cual (SSJ y demás): borde oscuro, color exterior, interior y centro claro.
vec3 rampSolid(float h, vec3 inner, vec3 outer) {
    vec3 light = mix(inner, vec3(1.0), 0.45);
    if (h < 0.10) return mix(outer * 0.62, outer, h / 0.10);
    if (h < 0.24) return mix(outer, mix(outer, inner, 0.35), (h - 0.10) / 0.14);
    if (h < 0.40) return mix(mix(outer, inner, 0.35), inner, (h - 0.24) / 0.16);
    return mix(inner, light, clamp((h - 0.40) / 0.40, 0.0, 1.0));
}

// Auras oscuras: filo vivo por fuera y el interior casi negro.
vec3 rampDark(float h, vec3 inner, vec3 outer) {
    vec3 core = outer * 0.10 + vec3(0.02, 0.0, 0.04);
    if (h < 0.08) return mix(outer * 0.55, inner, h / 0.08);
    if (h < 0.20) return mix(inner, outer, (h - 0.08) / 0.12);
    if (h < 0.46) return mix(outer, core, (h - 0.20) / 0.26);
    return core;
}

// Campo de calor = forma + ruido que sube + jirones sueltos.
float field(float X, float V, float t) {
    float warp = ZenkaiFireShape.x;
    float amp = ZenkaiFireShape.y;
    float sx = ZenkaiFireShape.z;
    float sy = ZenkaiFireShape.w;
    float rise = ZenkaiFireEdge.x;
    float ridge = ZenkaiFireEdge.y;
    float shreds = ZenkaiFireEdge.z;

    float v = clamp(V, 0.0, 1.2);
    float wx = (fbm4(vec2(X * 2.2 + 3.0, V * 2.2 - t * rise * 0.7)) - 0.5) * warp * 2.0;
    float wy = (fbm4(vec2(X * 2.2 + 11.0, V * 2.2 - t * rise * 0.7)) - 0.5) * warp * 2.0;
    float x = X + wx * (0.3 + v);
    float y = V + wy * 0.5;
    float base = clamp(1.0 - abs(x) / max(0.84 * tear(V), 0.001), -1.5, 1.0);
    float n = fbm4(vec2(x * sx + tanh(X * 4.0) * v * 0.8, y * sy - t * rise));
    if (ridge > 0.0) {
        float r = 1.0 - abs(2.0 * fbm3(vec2(x * sx * 0.8 + 5.0, y * sy * 0.8 - t * rise * 1.15)) - 1.0);
        n = mix(n, r * r, ridge);
    }
    float grow = 0.45 + 0.75 * sm(0.05, 0.75, v);
    float h = base * 0.68 + (n - 0.55) * amp * grow * 1.9;
    if (base > -0.75) {
        float sh = fbm3(vec2(x * 6.5, y * 4.5 - t * rise * 1.6));
        h += (sm(0.62, 0.80, sh) - 0.25) * shreds * 0.35 * sm(0.55, -0.15, base);
    }
    return h - sm(1.0, 1.15, V) - sm(-0.02, -0.12, V);
}

// Blue: un juego de lenguas en espina que suben por un lado.
vec2 tongues(float side, float vs, float V, float t) {
    float q = vs * 4.1 - t * 1.9 + side * 0.47 + (vnoise(vec2(vs * 2.3 - t * 0.9 + side * 31.0, 9.5)) - 0.5) * 1.25;
    float k = floor(q), f = q - k;
    float rnd = vnoise(vec2(mod(k, 256.0) * 7.31 + side * 53.0 + 0.5, 3.5));
    float len = (0.05 + 0.30 * rnd * rnd + 0.08 * rnd) * sm(-0.02, 0.22, V);
    float ext = len * (f < 0.76 ? pow(f / 0.76, 1.35) : pow(clamp(1.0 - (f - 0.76) / 0.24, 0.0, 1.0), 1.25))
              + 0.050 * sin(3.14159265 * f) * sm(0.05, 0.3, V);
    float q2 = vs * 9.3 - t * 3.1 + side * 0.2 + rnd * 0.6;
    float f2 = fract(q2);
    ext += 0.050 * (f2 < 0.7 ? pow(f2 / 0.7, 1.6) : clamp((1.0 - f2) / 0.3, 0.0, 1.0)) * sm(0.0, 0.25, V);
    float tip = sm(0.18, 0.80, f) * (1.0 - sm(0.84, 1.0, f));
    return vec2(ext, tip);
}

// CORONA (2026-12-29): la llama vista DE PUNTA, a lo largo del eje (volando recto con la cámara detrás, o desde arriba). El
// vsh gira la lámina de cara a la pantalla (vTop); con la llama de siempre ahí quedaba un óvalo DE PIE alrededor de un cuerpo
// tumbado. Aquí las lenguas salen del eje hacia fuera en cualquier dirección.
const float CROWN_R = 0.72;   // radio del cuerpo de la corona, en semianchos
const float PI2 = 6.2831853;

// Ruido en (ángulo, radio) sin costura: cerca de +PI se funde con el valor de -PI.
float ringNoise(float ang, float k, float y) {
    float w = sm(2.2, 3.14159265, ang);
    float n = fbm4(vec2(ang * k + 40.0, y));
    return w > 0.0 ? mix(n, fbm4(vec2((ang - PI2) * k + 40.0, y)), w) : n;
}

float crownField(float r, float ang, float t) {
    float rise = ZenkaiFireEdge.x;
    float bend = ang + (vnoise(vec2(r * 3.0 - t * rise * 0.6, 7.5)) - 0.5) * ZenkaiFireShape.x * 2.0;
    bend = mod(bend + PI2 * 0.5, PI2) - PI2 * 0.5;
    float n = ringNoise(bend, ZenkaiFireShape.z * 0.80, r * ZenkaiFireShape.w * 0.6 - t * rise * 0.8);
    float base = clamp(1.0 - r / CROWN_R, -1.5, 1.0);
    // El ruido manda en el filo y casi nada en el centro: con la misma fuerza en ambos la corona salía rota en pétalos.
    float bite = 0.35 + 1.15 * sm(0.25, 0.80, r);
    return base * 0.80 + 0.06 + (n - 0.50) * ZenkaiFireShape.y * bite - sm(1.0, 1.22, r);
}

// Dos juegos de lenguas casi rectas, de paso y largo desiguales: un solo juego parejo y curvado parecía una sierra circular.
vec2 crownSet(float r, float ang, float t, float count, float seed, float big) {
    float sway = (vnoise(vec2(r * 2.6 - t * 1.4, seed)) - 0.5) * 0.9 * sm(CROWN_R - 0.1, 1.2, r);
    float q = ang / PI2 * count + sway + (0.16 * sin(ang * 2.0 + seed) + 0.12 * sin(ang * 3.0 + seed * 1.7 + t * 0.35)) * count * 0.09;
    float k = mod(floor(q), count), f = fract(q);
    float rnd = vnoise(vec2(k * 7.31 + seed, t * 1.3 + k * 3.7));
    float peak = 0.38 + 0.24 * hash(vec2(k, seed));
    float shape = f < peak ? pow(f / peak, 1.45) : pow((1.0 - f) / (1.0 - peak), 1.45);
    return vec2((0.04 + big * rnd * rnd) * shape, shape);
}

// Lenguas alrededor: x = cuánto sobresale, y = punta.
vec2 crownTongues(float r, float ang, float t) {
    vec2 a = crownSet(r, ang, t, 14.0, 3.5, 0.40);
    vec2 b = crownSet(r, ang, t, 21.0, 19.5, 0.26);
    return a.x > b.x ? a : b;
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
    X += shiver(V, t);
    int mode = int(ZenkaiFire.x + 0.5);
    float derive = clamp(ZenkaiFire.y, 0.0, 1.0);
    vec3 inner = ZenkaiShellCoreColor.rgb;
    vec3 outer = ZenkaiShellOuterColor.rgb;
    // Formas de un solo tono: sin un borde más oscuro la llama quedaba de un color plano.
    if (ZenkaiFire.x > 2.5 && distance(inner, outer) < 0.10) outer = inner * vec3(0.80, 0.60, 0.72);

    vec3 col;
    float a;
    float halo;
    vec3 haloCol;
    float emit;
    float focus;          // dónde se nota el calor
    vec3 hot;

    bool tongue = mode == 2 || mode == 4;
    float innerDepth = 0.0;
    float coreA = clamp(ZenkaiFire.z, 0.0, 1.0);
    // Centro en 0,45 y alto 2,1 semianchos: los mismos números con que el vsh coloca la lámina de punta.
    vec2 ringP = vec2(vP.x, (vP.y - 0.45) * 2.1);
    float ringR = length(ringP) + shiver(ringP.x * 1.7 + ringP.y, t);
    float ringA = atan(ringP.x, ringP.y);

    if (tongue) {
        V *= 1.10;
        float wob = fbm3(vec2(X * 3.0 + 2.0, V * 3.0 - t * 1.6)) - 0.5;
        float x = X + wob * 0.07;
        float ax = abs(x);
        float core = oval(V);
        float out_ = ax - core;
        // El cizallado hace que la lengua suba al salir: punta curvada hacia arriba.
        float o = max(out_ + 0.06, 0.0);
        float vs = V - 0.50 * o - 0.55 * o * o + wob * 0.035;
        float blend_ = sm(-0.16, 0.16, x);          // fundido entre lados: sin costura en la punta
        vec2 both = mix(tongues(0.0, vs, V, t), tongues(1.0, vs, V, t), blend_);
        both.x *= ZenkaiFireEdge.w;
        float d = core + both.x - ax;
        d -= max(-V - 0.02 - wob * 0.16, 0.0) * 2.2 + max(V - 1.14, 0.0) * 3.0;
        float tipX = ax - core;
        if (vTop > 0.0) {
            vec2 ring = crownTongues(ringR, ringA, t);
            d = mix(d, CROWN_R + ring.x * ZenkaiFireEdge.w - ringR, vTop);
            both.y = mix(both.y, ring.y, vTop);
            tipX = mix(tipX, ringR - CROWN_R, vTop);
        }
        // Con Kaioken la llama roja ENVUELVE a la azul: la azul conserva sus colores y su silueta, y el rojo se le suma por fuera.
        bool kaio = ZenkaiFire.y > 1.5;
        a = sm(-0.038, 0.044, d + (kaio ? 0.17 : 0.0)) * mix(sm(-0.13, 0.05, V + wob * 0.12), 1.0, vTop);
        innerDepth = d;

        vec3 body = mix(rgb(74., 72., 236.), outer, derive);
        vec3 deep = mix(rgb(45., 34., 214.), outer * 0.65, derive);
        vec3 tipC = mix(rgb(55., 225., 255.), inner, derive);
        if (mode == 4) {
            body = inner;
            deep = outer;
            tipC = mix(inner, vec3(1.0), 0.55);
        }
        if (kaio) {
            body = mode == 4 ? inner : rgb(74., 72., 236.);
            deep = mode == 4 ? inner * 0.65 : rgb(45., 34., 214.);
            tipC = mode == 4 ? mix(inner, vec3(1.0), 0.55) : rgb(55., 225., 255.);
        }
        float tip = sm(-0.16, 0.10, tipX) * both.y * mix(sm(0.0, 0.16, ax), 1.0, vTop);
        float edge = 1.0 - sm(0.015, 0.13, d);
        col = body + (fbm3(vec2(X * 2.4, V * 1.8 - t * 1.3)) - 0.5) * vec3(0.12, 0.165, 0.135) * (mode == 2 ? 1.0 - derive : 0.6);
        col = mix(col, deep, edge * 0.75);
        col = mix(col, tipC, clamp(tip * 1.25, 0.0, 1.0));
        float up = sm(0.55, 0.95, vnoise(vec2(X * 9.0 + 4.0, V * 4.0 - t * 5.0)));
        col = mix(col, tipC, up * sm(0.18, 0.02, d) * sm(0.0, 0.03, d) * 0.35);
        float grain = vnoise(vec2(X * 100.0, V * 210.0 - t * 40.0));
        if (mode == 2) col += sm(0.90, 0.98, grain) * sm(0.03, 0.20, d) * 0.30;
        a *= mix(0.92, coreA, kaio ? sm(0.16, 0.36, d) : sm(0.03, 0.30, d));
        halo = sm(-0.22, 0.0, d) * mix(sm(-0.16, 0.04, V), 1.0, vTop);
        haloCol = deep;
        emit = 0.10 + 0.20 * clamp(tip, 0.0, 1.0);
        focus = clamp(tip * 1.25, 0.0, 1.0);
        hot = mix(tipC, vec3(1.0), 0.75);
    } else {
        bool golden = mode == 1;
        float h = vTop < 1.0 ? field(X, V, t) : 0.0;
        if (vTop > 0.0) h = mix(h, crownField(ringR, ringA, t), vTop);
        innerDepth = h;
        a = sm(0.0, golden ? 0.09 : 0.05, h);
        float hc = clamp(h, 0.0, 1.0);
        if (golden) col = mix(rampGolden(hc), rampForm(hc, inner, outer), derive);
        else if (mode == 3) col = rampSolid(hc, inner, outer);
        else if (mode == 5) col = rampDark(hc, inner, outer);
        else col = rampFused(h, inner, outer);
        a *= mix(1.0, coreA, sm(0.20, 0.65, h));
        halo = sm(-0.30, 0.0, h) * mix(sm(-0.12, 0.05, V), 1.0, vTop);
        haloCol = golden ? mix(rgb(190., 40., 10.), outer, derive) : outer;
        emit = mode == 5 ? 0.12 * sm(0.20, 0.02, h) : 0.10 + 0.22 * sm(0.30, 0.60, h);
        // El aura oscura no se vuelve blanca: se aviva su filo.
        focus = mode == 5 ? sm(0.24, 0.06, h) : sm(0.24, 0.55, h);
        hot = mode == 5 ? mix(outer, vec3(1.0), 0.45) : mix(inner, vec3(1.0), 0.85);

        if (ZenkaiFire.w > 0.5 && ZenkaiOrtho < 1.5) {
            // PULSO (video de referencia): cada pocos segundos una lágrima blanca sube y saltan tajos
            // del color exterior desde los pies. Dura poco a propósito.
            float cyc = GameTime * 1200.0 / 3.6;
            float p = fract(cyc) * 3.6 / 0.75;
            if (p < 1.0) {
                float fade = sm(0.0, 0.12, p) * sm(1.0, 0.45, p) * (1.0 - vTop);
                float tv = V - 0.10 * p;
                float wide = 0.46 * tear(tv * 1.02) * (1.0 - 0.22 * p);
                float white = sm(0.05, -0.03, abs(X + (vnoise(vec2(V * 5.0, t * 6.0)) - 0.5) * 0.10) - wide)
                            * sm(0.02, 0.25, V) * fade;
                vec2 d2 = vec2(X * 0.49, V - 0.08);
                float r = length(d2);
                float ang = atan(d2.y, d2.x) * 17.0;
                float pick = hash(vec2(floor(ang), floor(cyc)));
                float line = step(0.66, pick) * sm(0.5, 0.1, abs(fract(ang) - 0.5));
                float front = 0.20 + p * 0.75;
                float slash = line * sm(front - 0.30, front - 0.12, r) * sm(front + 0.04, front - 0.04, r)
                            * step(-0.02, V) * fade;
                col = mix(col, mix(rampForm(1.0, inner, outer), vec3(1.0), 0.6), white * 0.85);
                col = mix(col, mix(outer, vec3(1.0), 0.15), slash);
                a = max(a, max(white * 0.85, slash * 0.8));
                emit = max(emit, white * 0.45);
            }
        }
    }

    // KAIOKEN sobre una forma (derive = 2): DOS capas que se distinguen, el color de la forma por dentro y el rojo
    // envolviéndola, con un salto corto entre ambas en vez de la rampa continua.
    if (ZenkaiFire.y > 1.5 && distance(inner, outer) > 0.20) {
        if (tongue) {
            // La llama azul ya viene pintada: solo se le pone el rojo por fuera.
            col = mix(mix(outer * 0.80, outer, sm(-0.14, -0.04, innerDepth)), col, sm(-0.005, 0.045, innerDepth));
        } else {
            float depth = sm(0.34, 0.42, innerDepth);
            vec3 shell = mix(outer, outer * 0.70, sm(0.5, 0.0, depth));
            col = mix(shell, mix(inner, vec3(1.0), 0.20), depth);
        }
    }

    float heat = clamp(ZenkaiAuraReact.y, 0.0, 1.0) * focus;
    col = mix(col, hot, heat);
    emit += 0.14 * heat;

    // Lámina de delante: solo el pie de la llama, para que envuelva sin tapar al jugador.
    if (vFront > 0.5) {
        a *= sm(0.22, -0.02, V) * 0.70 * (1.0 - vTop);
        halo = 0.0;
    }
    float glow = halo * halo * max(coreA - a, 0.0) * (tongue ? 0.42 : 0.30);
    float alpha = a + glow;
    if (alpha < 0.004) discard;
    col = (col * a + haloCol * glow) / alpha;
    emit = mix(tongue ? 0.30 : (mode == 5 ? 0.0 : 0.08), emit, a / alpha);

    // De punta el centro se abre para que se vea el cuerpo, y el conjunto pesa menos.
    alpha *= mix(1.0, 0.80 * mix(0.35, 1.0, sm(0.12, 0.50, ringR)), vTop);
    if (ZenkaiOrtho > 1.5) {
        // Primera persona: solo los flancos bajos; el centro de la vista queda libre.
        alpha *= sm(0.30, 0.80, abs(X)) * sm(0.55, 0.20, V);
    } else if (ZenkaiOrtho < 0.5) {
        alpha *= sm(0.6, 1.6, vDist);
    }
    if (ZenkaiBloomMode > 0.5) alpha *= ZenkaiShellBloom.x * (0.20 + 0.45 * emit);

    alpha = clamp(alpha * ColorModulator.a * 1.25, 0.0, 0.97);
    fragColor = vec4(col * ColorModulator.rgb * alpha, alpha * (1.0 - clamp(emit, 0.0, 1.0)));
}
