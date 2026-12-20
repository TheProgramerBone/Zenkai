#version 150

// CUERPO "KI" (niveles mortal y súper; mismas láminas que el campo de fuego; 2026-12-20, referencias
// .claude/referencias/imagenes/aura vfx/super_ep10-11 y el video del aura God).
// No deforma una malla cerrada: son dos láminas sobre el eje del cuerpo que giran hacia la cámara, y
// la llama entera la calcula el fsh por píxel. Así puede soltar jirones y romper el borde, cosa que
// una cáscara desplazada no puede.
//
// Position: x = -1..1 a lo ancho, y = 0..1 a lo alto del quad, z = capa (0 detrás del cuerpo, 1 delante).
// ZenkaiOrtho: 0 normal, 1 GUI (ortográfica), 2 cámara dentro (1ª persona propia).

in vec3 Position;
in vec4 Color;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 ZenkaiShellModelMat;
uniform vec3 ZenkaiShellSize;   // x = semiancho, y = altura (bloques, con el poder dentro)
uniform float ZenkaiOrtho;

out vec2 vP;          // coordenadas del campo: x en semianchos, y en alturas (0 = pies)
out float vFront;
out float vTop;       // 0 = vista lateral, 1 = mirando a lo largo del eje
out float vDist;

void main() {
    mat4 m = ModelViewMat * ZenkaiShellModelMat;
    vec3 base = (m * vec4(0.0, 0.0, 0.0, 1.0)).xyz;
    vec3 upV = (m * vec4(0.0, 1.0, 0.0, 0.0)).xyz;
    float s = length(upV);
    vec3 axis = upV / max(s, 0.0001);
    float W = ZenkaiShellSize.x * s;
    float H = ZenkaiShellSize.y * s;
    bool ortho = ZenkaiOrtho > 0.5 && ZenkaiOrtho < 1.5;
    bool inside = ZenkaiOrtho > 1.5;
    vec3 toCam = ortho ? vec3(0.0, 0.0, 1.0) : normalize(-(base + axis * H * 0.35));

    float top = 0.0;
    vec3 origin = base;
    vec3 up = axis;
    float len = H;
    if (inside) {
        // Cámara en el cuerpo: la lámina de cara queda perpendicular a la mirada horizontal.
        vec3 flat_ = toCam - axis * dot(toCam, axis);
        toCam = length(flat_) > 0.05 ? normalize(flat_) : normalize(vec3(0.0, 0.0, 1.0) - axis * axis.z);
    } else {
        // Vista cenital o volando hacia la cámara: el eje se ve de punta y la lámina sería una línea.
        // Se convierte en un óvalo de cara a la pantalla centrado a un tercio de la altura.
        top = smoothstep(0.62, 0.95, abs(dot(axis, toCam)));
        vec3 scrUp = vec3(0.0, 1.0, 0.0) - toCam * toCam.y;
        scrUp = length(scrUp) > 0.05 ? normalize(scrUp) : vec3(0.0, 0.0, -1.0);
        float flatLen = W * 2.1;
        origin = mix(base, base + axis * H * 0.3 - scrUp * flatLen * 0.45, top);
        up = normalize(mix(axis, scrUp, top));
        len = mix(H, flatLen, top);
    }
    vec3 right = cross(up, toCam);
    right = length(right) > 0.02 ? normalize(right) : vec3(1.0, 0.0, 0.0);

    float px = Position.x * 1.3;
    float py = mix(-0.16, 1.16, Position.y);
    vec3 pos = origin + up * (py * len) + right * (px * W);
    pos += toCam * ((Position.z > 0.5 ? 0.42 : -0.18) * s);
    if (inside) pos -= toCam * 1.15 * s;

    vP = vec2(px, py);
    vFront = Position.z;
    vTop = top;
    vDist = length(pos);
    gl_Position = ProjMat * vec4(pos, 1.0);
}
