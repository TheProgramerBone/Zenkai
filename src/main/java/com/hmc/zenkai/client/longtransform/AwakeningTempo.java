package com.hmc.zenkai.client.longtransform;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.longtransform.AwakeningCurves;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Tiempo y sonido del despertar por furia PROPIO. El reloj del juego no se toca (frenarlo desincroniza con el servidor): solo se
 * frenan las partículas ({@code ParticleTempoMixin}) y el reloj de las auras ({@code AuraClock}). El volumen tampoco toca las
 * opciones del jugador: {@code SoundDuckMixin} multiplica lo que calcula el motor. Si la escena se corta, vuelve solo en medio segundo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class AwakeningTempo {
    private AwakeningTempo() {}

    /** Nunca 0: el motor PARA un sonido a volumen 0 en vez de callarlo, y la música no volvería. */
    private static final float FLOOR = 0.001f;
    private static final float RECOVER = 0.1f;

    private static float speed = 1f;
    /** Fracción del tick de partículas ya recorrida, y si en este tick toca avanzarlas. */
    private static float phase;
    private static boolean step = true;
    /** Ticks que el reloj de las auras lleva de retraso (se queda: volver atrás sería un salto en el fuego). */
    private static double lag;

    private static volatile float surroundings = 1f, weather = 1f, rest = 1f;
    private static boolean soundDirty;

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { reset(); return; }
        if (mc.isPaused()) return;
        lag += 1f - speed;
        phase += speed;
        step = phase >= 0.999f;
        if (step) phase = Math.max(0f, phase - 1f);
        // Este tick acaba de empezar: la edad que se verá hasta el siguiente es la próxima.
        float age = LongTransformScene.awakeningAge() + 1f;
        speed = age > 0f && mc.screen == null && LongTransformScene.awakeningFull() ? AwakeningCurves.speed(age) : 1f;
        if (speed >= 1f) phase = 0f;
        if (age > 0f) {
            volumes(AwakeningCurves.surroundings(age), AwakeningCurves.weather(age), AwakeningCurves.breathVolume(age));
        } else if (surroundings < 1f || weather < 1f || rest < 1f) {
            volumes(Math.min(1f, surroundings + RECOVER), Math.min(1f, weather + RECOVER), Math.min(1f, rest + RECOVER));
        }
    }

    private static void volumes(float around, float sky, float other) {
        if (around == surroundings && sky == weather && other == rest) return;
        surroundings = around;
        weather = sky;
        rest = other;
        soundDirty = true;
    }

    private static void reset() {
        speed = 1f;
        phase = 0f;
        step = true;
        lag = 0;
        volumes(1f, 1f, 1f);
    }

    /** Cuánto frena ahora mismo lo que se simula por fotograma (1 = normal). */
    public static float speed() { return speed; }

    /** Retraso en ticks del reloj de las auras en este fotograma. */
    public static double lag(float partial) { return lag + (1f - speed) * partial; }

    /** ¿Avanzan las partículas en este tick? */
    public static boolean particleStep() { return step; }

    /** Parcial con el que se pintan: recorre despacio el mismo tick mientras dura el respiro. */
    public static float particlePartial(float partial) {
        return speed >= 1f ? partial : Math.min(1f, phase + partial * speed);
    }

    /** Factor de volumen de una categoría. */
    public static float volume(SoundSource source) {
        float f = switch (source) {
            case MUSIC, RECORDS, AMBIENT, BLOCKS, HOSTILE, NEUTRAL -> surroundings;
            case WEATHER -> weather;
            case PLAYERS -> rest;
            default -> 1f;   // MASTER (interfaz) y VOICE
        };
        return Math.max(FLOOR, f);
    }

    /** ¿Hay que recalcular el volumen de lo que ya suena? Se consume. */
    public static boolean consumeSoundDirty() {
        boolean d = soundDirty;
        soundDirty = false;
        return d;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { reset(); }
}
