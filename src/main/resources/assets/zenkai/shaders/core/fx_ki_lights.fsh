#version 150

// Luz del ki sobre el mundo (PostFx.lights, P4.8 del plan de auditorías, 2026-11-27). Reconstruye la posición de cada píxel con
// el depth principal (relativa a la cámara: la vista es solo rotación) y suma la luz de hasta cuatro cápsulas (segmento A→B con
// alcance). Escribe SOLO la luz (rgb); PostFx la aplica después como escena·(1 + luz·Gain) + luz·Fill.
//   LightAn = (a.xyz relativo a cámara, alcance)   LightBn = (b.xyz, intensidad)   LightCn = (color rgb, 0)
// - Cielo (depth 1): sin luz.
// - Normal desde las derivadas de la posición: una cara de espaldas a la fuente no se ilumina (el reverso de una pared).
// - Máscara del propio ki (kiScene del bloom, si se dibujó este frame): el ki no se ilumina a sí mismo.

uniform sampler2D DepthSampler;
uniform sampler2D MaskSampler;
uniform mat4 InvViewProj;
uniform vec4 LightA0; uniform vec4 LightA1; uniform vec4 LightA2; uniform vec4 LightA3;
uniform vec4 LightB0; uniform vec4 LightB1; uniform vec4 LightB2; uniform vec4 LightB3;
uniform vec4 LightC0; uniform vec4 LightC1; uniform vec4 LightC2; uniform vec4 LightC3;
uniform float UseMask;

in vec2 texCoord;
out vec4 fragColor;

vec3 light(vec3 p, vec3 n, vec4 A, vec4 B, vec4 C) {
    if (A.w <= 0.0 || B.w <= 0.0) return vec3(0.0);
    vec3 ab = B.xyz - A.xyz;
    float l2 = dot(ab, ab);
    float t = l2 < 1e-6 ? 0.0 : clamp(dot(p - A.xyz, ab) / l2, 0.0, 1.0);
    vec3 L = A.xyz + ab * t - p;
    float d = length(L);
    if (d >= A.w) return vec3(0.0);
    float att = 1.0 - d / A.w;
    att *= att;
    // Lambert con un margen pequeño; muy cerca de la fuente (dentro de la bola/aura) se ilumina casi igual mire donde mire.
    // Fundido CONTINUO, nunca un corte en d = 0,5: desde P4.10 la luz del aura es una cápsula suelo→pecho que atraviesa el cuerpo
    // del propio jugador, y el corte duro dibujaba sobre él un cilindro claro de radio 0,5 con la tapa redonda en el pecho
    // (capturas del usuario, 2026-11-27).
    float lambert = clamp((dot(n, L / max(d, 1e-4)) + 0.15) / 1.15, 0.0, 1.0);
    float lam = mix(1.0, lambert, smoothstep(0.0, 0.6, d));
    return C.rgb * (B.w * att * lam);
}

void main() {
    float depth = texture(DepthSampler, texCoord).r;
    vec4 p4 = InvViewProj * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec3 p = p4.xyz / p4.w;
    vec3 n = cross(dFdx(p), dFdy(p));
    float nl = length(n);
    n = nl > 1e-8 ? n / nl : -normalize(p);
    if (dot(n, -p) < 0.0) n = -n;

    vec3 sum = light(p, n, LightA0, LightB0, LightC0)
             + light(p, n, LightA1, LightB1, LightC1)
             + light(p, n, LightA2, LightB2, LightC2)
             + light(p, n, LightA3, LightB3, LightC3);
    if (depth >= 1.0) sum = vec3(0.0);
    if (UseMask > 0.5) sum *= 1.0 - clamp(texture(MaskSampler, texCoord).a * 1.5, 0.0, 1.0);
    fragColor = vec4(min(sum, vec3(4.0)), 1.0);
}
