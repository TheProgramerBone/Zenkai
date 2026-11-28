#version 150

// Aplica la luz de fx_ki_lights sobre la escena. PostFx lo dibuja DOS veces con mezclas distintas: (DST_COLOR, ONE) con
// Scale = Gain → escena·(1 + luz·Gain), y «pantalla» (ONE_MINUS_DST_COLOR, ONE) con Scale = Fill → + luz·Fill·(1 − escena), para que tiña
// también lo casi negro sin quemar lo claro.
// Alfa 0: el alfa del framebuffer no se toca (la segunda mezcla lo sumaría).

uniform sampler2D Sampler0;
uniform float Scale;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    fragColor = vec4(texture(Sampler0, texCoord).rgb * Scale, 0.0);
}
