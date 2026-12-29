package com.hmc.zenkai.client.aura.silhouette;

import com.hmc.zenkai.client.aura.AuraClientState;
import com.hmc.zenkai.client.fx.KiSmoke;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.hmc.zenkai.config.ClientConfig;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * BRASAS Y CENIZA ascendentes del aura (P4.10 b del plan de auditorías, 2026-11-27): el sub-bloque {@code silhouette.embers}
 * del estilo siembra nubes del humo propio
 * ({@link KiSmoke}): brasas {@code EMBER} (emisivas, pequeñas, titilan y suben) y copos de ceniza {@code SMOKE} gris oscuro que
 * suben más despacio. Un único dibujo instanciado para el conjunto, como el resto del humo. Reparto por canon (2026-11-27,
 * aprobado por el usuario): Legendarios (y al máximo, el doble), Beast y Beast forzando, SSJ4 (pocas), Oozaru y Súper Oozaru,
 * Ultra Ego (polvo morado del Hakai) y Kid Buu (vapor blanco); el Kaioken suma las suyas a cualquier forma. SSJ3 NO (su aura es
 * bioelectricidad) y las formas de calma (UI, Blue, Rosé, Místico) tampoco. God ya lleva brasas propias como motas.
 *
 * <p>Las siembra {@code SilhouetteFlameRenderer} desde el Pre del render de cada jugador (ya sabe su estilo y que está a la
 * vista, y no corre en el pase de sombras de Iris ni en el retrato del HUD). Nacen DENTRO de la caja del cuerpo y nunca por encima
 * de la cabeza: el humo sobre la placa del nombre y el halo del Otherworld es una trampa ya pagada (2026-11-01).
 *
 * <p>Interruptores: {@code fx.aura_embers} y {@code fx.smoke}; {@code fx.quality} solo quita (tasa ×1 / ×0,5 / ×0,25 / nada,
 * además del tope de nubes de {@link KiSmoke}). Calibración: {@code /zkvfx set fx.ember_rate}.
 */
public final class SilhouetteEmbers {
    private SilhouetteEmbers() {}

    /** Más lejos no se siembra: a esa distancia una brasa es menos de un píxel. */
    private static final double MAX_DIST = 48.0;
    /** Tope de brasas nuevas por jugador y frame (un tirón de frame no suelta una nube de golpe). */
    private static final int MAX_PER_FRAME = 6;

    private static final RandomSource RNG = RandomSource.create();
    /** Por jugador: {fracción acumulada}; y el último nanoTime. */
    private static final Map<Integer, float[]> CARRY = new HashMap<>();
    private static final Map<Integer, Long> LAST = new HashMap<>();

    static void clear() {
        CARRY.clear();
        LAST.clear();
    }

    /** Siembra las brasas de este frame para {@code p} (las del estilo de su forma). */
    static void emit(AbstractClientPlayer p, SilhouetteFlameSpec spec, float partialTick, double distSq) {
        emit(p, spec, partialTick, distSq, p.getId(), 1f, false);
    }

    /**
     * @param key    clave del acumulador (la forma y el Kaioken de un mismo jugador llevan cada uno el suyo).
     * @param mult   multiplicador de la tasa (Kaioken: su intensidad 0..1).
     * @param always siembra aunque el aura no esté encendida (el Kaioken calienta el cuerpo mientras dura).
     */
    static void emit(AbstractClientPlayer p, SilhouetteFlameSpec spec, float partialTick, double distSq, int key, float mult,
                     boolean always) {
        SilhouetteFlameSpec.Embers em = spec.embers();
        if (em == null || !allowed() || distSq > MAX_DIST * MAX_DIST) {
            LAST.remove(key);
            return;
        }
        long now = System.nanoTime();
        Long last = LAST.put(key, now);
        if (last == null) return;
        float dt = Math.min(0.1f, (now - last) / 1.0e9f) * com.hmc.zenkai.client.longtransform.AwakeningTempo.speed();
        float on = always || AuraClientState.isAuraActive(p) ? 1f : em.idle();
        if (on <= 0f || mult <= 0f) return;
        float scale = scale(p);
        float rate = em.rate() * on * mult * quality() * scale * tune();
        float[] carry = CARRY.computeIfAbsent(key, k -> new float[1]);
        carry[0] += rate * dt;
        int n = Math.min(MAX_PER_FRAME, (int) carry[0]);
        if (n <= 0) return;
        carry[0] -= n;
        if (CARRY.size() > 64) { CARRY.clear(); LAST.clear(); }
        spawn(p, em, partialTick, n, 1f);
    }

    /**
     * RÁFAGA al transformarse ({@code TransformFx}, P4.10): {@code silhouette.embers.burst} brasas y ceniza de golpe, más rápidas
     * y abiertas, solo en las formas violentas (las que llevan {@code burst}). {@code mul} = 1 en el estallido, más en el último
     * pulso de la secuencia larga.
     */
    public static void burst(AbstractClientPlayer p, float mul) {
        SilhouetteFlameSpec spec = SilhouetteFlameRenderer.specFor(p);
        if (spec == null || spec.embers() == null || spec.embers().burst() <= 0 || !allowed()) return;
        int n = Math.round(spec.embers().burst() * mul * quality() * Math.min(2f, scale(p)) * tune());
        if (n > 0) spawn(p, spec.embers(), 1f, Math.min(n, 300), 2.2f);
    }

    private static boolean allowed() {
        return ClientConfig.fxAuraEmbers() && KiSmoke.enabled();
    }

    private static float quality() {
        return switch (ClientConfig.fxQuality()) {
            case FULL -> 1f;
            case MEDIUM -> 0.5f;
            case LOW -> 0.25f;
            case OFF -> 0f;
        };
    }

    /** Oozaru x3: más cuerpo, más brasas y más grandes. */
    private static float scale(AbstractClientPlayer p) {
        return Math.max(0.5f, p.getBbHeight() / 1.8f);
    }

    private static float tune() {
        return KiVfxTuning.get(KiVfxTuning.Param.FX_EMBER_RATE, (com.hmc.zenkai.feature.technique.KiTechniqueType) null);
    }

    private static int rgb(float[] c) {
        return ((int) (Mth.clamp(c[0], 0f, 1f) * 255) << 16) | ((int) (Mth.clamp(c[1], 0f, 1f) * 255) << 8)
                | (int) (Mth.clamp(c[2], 0f, 1f) * 255);
    }

    /** {@code n} brasas/copos; {@code speed} > 1 = ráfaga (salen más rápido y más abiertas). */
    private static void spawn(AbstractClientPlayer p, SilhouetteFlameSpec.Embers em, float partialTick, int n, float speed) {
        int emberRgb = rgb(SilhouetteFlameSpec.resolve(em.color(), p));
        int ashRgb = rgb(SilhouetteFlameSpec.resolve(em.ashColor(), p));
        float scale = scale(p);
        Vec3 feet = p.getPosition(partialTick);
        Vec3 vel = p.getDeltaMovement().scale(20.0); // bloques/s: que sigan al jugador al moverse
        float r0 = p.getBbWidth() * 0.5f;
        float h = p.getBbHeight();
        for (int i = 0; i < n; i++) {
            boolean ash = RNG.nextFloat() < em.ash();
            // En un anillo alrededor del cuerpo (dentro, el propio cuerpo las taparía), más en la mitad de abajo (suben solas);
            // nunca por encima de los hombros (trampa del nombre y el halo).
            double y = feet.y + h * 0.82 * Math.pow(RNG.nextFloat(), 1.3);
            double ang = RNG.nextFloat() * Math.PI * 2.0;
            double rad = r0 + 0.05 + RNG.nextFloat() * em.spread() * scale;
            double cx = Math.cos(ang), cz = Math.sin(ang);
            float rise = em.rise() * (0.7f + RNG.nextFloat() * 0.6f) * (ash ? 0.55f : 1f) * (float) Math.sqrt(scale);
            float out = (speed - 1f) * (1.5f + RNG.nextFloat() * 2f) * (float) Math.sqrt(scale);
            Vec3 v = new Vec3(vel.x * 0.6 + (RNG.nextFloat() - 0.5f) * 0.5 + cx * out, rise * speed + vel.y * 0.3,
                    vel.z * 0.6 + (RNG.nextFloat() - 0.5f) * 0.5 + cz * out);
            float life = em.life() * (0.7f + RNG.nextFloat() * 0.6f) * (ash ? 1.4f : 1f);
            float size = em.size() * (0.7f + RNG.nextFloat() * 0.6f) * (ash ? 1.25f : 1f) * (float) Math.sqrt(scale);
            Vec3 at = new Vec3(feet.x + cx * rad, y, feet.z + cz * rad);
            if (ash) {
                // Después de la cola de ki como las brasas: dentro del aura translúcida quedaría tapada.
                KiSmoke.spawn(KiSmoke.SMOKE, at, v, size, 1.1f, life, ashRgb, 0.9f, 0.55f, 0.25f, true);
            } else {
                KiSmoke.spawn(KiSmoke.EMBER, at, v, size, 0.5f, life, emberRgb, 1f, 0.6f, 0.5f);
            }
        }
    }
}
