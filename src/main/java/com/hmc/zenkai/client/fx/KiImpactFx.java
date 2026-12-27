package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.feature.technique.KiTechniqueType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Cómo revienta cada familia de ki, encima del destello común: lo que perfora sale por detrás, la ola se abre contra el blanco, la
 * masa se hunde antes de expandirse y el corte deja una línea. Y el estallido en las manos de quien lanza un haz.
 */
public final class KiImpactFx {
    private KiImpactFx() {}

    private enum Family { PIERCE, WAVE, MASS, CUT, NONE }

    private static Family of(KiTechniqueType t) {
        return switch (t) {
            case LAZER, SPIRAL, DEATH_BEAM, MAKANKOSAPPO -> Family.PIERCE;
            case WAVE, KAMEHAMEHA, FINAL_FLASH, GALICK_GUN, MASENKO -> Family.WAVE;
            case BIG_BLAST, SPIRIT_BOMB, DEATH_BALL, SUPERNOVA -> Family.MASS;
            case DISK -> Family.CUT;
            default -> Family.NONE;
        };
    }

    /** {@code scorch}: el golpe no rompió bloques, así que deja marca. */
    public static void impact(Vec3 at, Vec3 dir, float radius, float ground, KiTechniqueType type, int rgb, boolean scorch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float r = Mth.clamp(radius, 1f, 9f);
        float[] c = SoftFx.rgb(rgb);
        int seed = mc.level.random.nextInt();
        Vec3 fwd = dir.lengthSqr() < 1.0e-6 ? new Vec3(0, -1, 0) : dir.normalize();
        Family family = of(type);
        switch (family) {
            case PIERCE -> pierce(at, fwd, r, c, seed);
            case WAVE -> wave(at.subtract(fwd.scale(0.35)), fwd, r, c, seed);
            case MASS -> mass(at, r, c, seed);
            case CUT -> cut(at, fwd, r, c);
            case NONE -> { }
        }
        // {@code ground}: lo que se nota en el terreno (0 contra una criatura o en el aire).
        if (scorch && ground >= 0.6f) ScorchFx.impact(at, ground, rgb);
        if (ground >= GroundWaveFx.MIN_RADIUS) {
            GroundWaveFx.start(at, ground, rgb, family == Family.MASS ? MASS_HOLD : 0.0);
            KiBolts.burst(at, new Vec3(0, 1, 0), r, 5, rgb, rgb);
        }
    }

    /** La masa se hunde, calla un instante y entonces se expande: aquí empieza la expansión, en segundos. */
    private static final float MASS_SINK = 0.16f, MASS_HOLD = 0.24f;

    private static void pierce(Vec3 at, Vec3 fwd, float r, float[] c, int seed) {
        Vec3[] uv = SoftFx.basis(fwd);
        SoftFx.add(at, r, 0.0, 0.32f, (b, age) -> {
            float t = age / 0.32f, out = ease(t), a = 1f - t;
            b.tongue(at.add(fwd.scale(r * 0.8 * t)), fwd, r * 2.4f * out, r * 0.2f * (1f - 0.6f * t), c, a);
            for (int i = 0; i < 6; i++) {
                Vec3 d = fwd.add(around(uv, (i + SoftFx.hash(seed, i)) / 6f).scale(0.35 + 0.3 * SoftFx.hash(seed, i + 9))).normalize();
                b.tongue(at, d, r * (0.8f + SoftFx.hash(seed, i + 20)) * out, r * 0.08f, c, a * 0.8f);
            }
            b.ring(at, uv[0], uv[1], r * 0.7f * out, r * 0.16f * a, SoftFx.pale(c, 0.5f), a * 0.8f);
        });
    }

    private static void wave(Vec3 at, Vec3 fwd, float r, float[] c, int seed) {
        Vec3[] uv = SoftFx.basis(fwd);
        SoftFx.add(at, r, 0.0, 0.5f, (b, age) -> {
            float t = age / 0.5f, out = ease(t), a = (1f - t) * (1f - t * 0.4f);
            for (int i = 0; i < 14; i++) {
                float h = SoftFx.hash(seed, i);
                Vec3 side = around(uv, (i + h * 0.7f) / 14f);
                // Se abre contra el blanco y se dobla hacia atrás.
                Vec3 d = side.subtract(fwd.scale(0.15 + 0.45 * t + 0.25 * h)).normalize();
                b.tongue(at.add(side.scale(r * 0.25 * out)), d, r * (0.7f + 0.6f * h) * out, r * 0.2f * (1f - 0.5f * t), c, a * 0.85f);
            }
            b.ring(at, uv[0], uv[1], r * 1.05f * out, r * 0.3f * (1f - 0.7f * t), SoftFx.pale(c, 0.4f), a * 0.9f);
            b.ring(at.subtract(fwd.scale(r * 0.3 * out)), uv[0], uv[1], r * 0.65f * out, r * 0.2f * (1f - t), c, a * 0.6f);
        });
    }

    private static void mass(Vec3 at, float r, float[] c, int seed) {
        final float sink = MASS_SINK, hold = MASS_HOLD, life = 0.95f;
        SoftFx.add(at, r, 0.0, life, (b, age) -> {
            Vec3 x = new Vec3(1, 0, 0), y = new Vec3(0, 1, 0), z = new Vec3(0, 0, 1);
            float[] light = SoftFx.pale(c, 0.5f);
            if (age < sink) {
                float t = age / sink;
                b.ring(at, x, z, r * (1.1f - 0.85f * t * t), r * 0.25f, light, 0.7f * t);
                return;
            }
            if (age < hold) return;
            float t = (age - hold) / (life - hold), out = ease(t), a = (1f - t) * (1f - t);
            for (int i = 0; i < 18; i++) {
                float h = SoftFx.hash(seed, i), up = SoftFx.hash(seed, i + 40) * 1.5f - 0.35f;
                double ang = (i + h) * Math.PI * 2 / 18;
                Vec3 d = new Vec3(Math.cos(ang), up, Math.sin(ang)).normalize();
                b.tongue(at.add(d.scale(r * 0.55 * out)), d, r * (0.6f + 0.7f * h) * out, r * 0.18f * (1f - 0.5f * t), c, a * 0.85f);
            }
            b.ring(at, x, z, r * 1.25f * out, r * 0.35f * (1f - 0.6f * t), light, a * 0.9f);
            b.ring(at, x, y, r * 0.95f * out, r * 0.18f * (1f - t), light, a * 0.35f);
            b.ring(at, z, y, r * 0.95f * out, r * 0.18f * (1f - t), light, a * 0.35f);
        });
    }

    private static void cut(Vec3 at, Vec3 fwd, float r, float[] c) {
        Vec3 side = SoftFx.basis(fwd)[0];
        SoftFx.add(at, r * 0.5f, 0.0, 0.28f, (b, age) -> {
            float t = age / 0.28f, out = ease(Math.min(1f, t * 1.6f)), a = 1f - t * t;
            float w = r * 0.09f * (1f - t);
            // Dos mitades desde el centro: la línea se abre de golpe y se afila hasta borrarse.
            b.tongue(at, side, r * 1.9f * out, w, c, a);
            b.tongue(at, side.scale(-1), r * 1.9f * out, w, c, a);
            b.tongue(at, fwd, r * 0.9f * out, w * 0.7f, c, a * 0.6f);
        });
    }

    // ── Boca del haz ─────────────────────────────────────────────────────────

    private static final float MUZZLE_TICKS = 9f;

    /** Lenguas peinadas hacia atrás y un aro en el origen, solo mientras sale el disparo. {@code age} en ticks. */
    public static void muzzle(int entityId, Entity owner, Vec3 at, Vec3 dir, float size, float age, int rgb, Vec3 cam) {
        if (age >= MUZZLE_TICKS || dir.lengthSqr() < 1.0e-6) return;
        Minecraft mc = Minecraft.getInstance();
        boolean own = owner == mc.player && mc.options.getCameraType().isFirstPerson();
        // En los ojos de quien dispara, las lenguas vienen hacia la cámara: pequeñas y tenues.
        float s = Mth.clamp(size, 0.3f, 4f) * (own ? 0.45f : 1f), op = own ? 0.3f : 0.9f;
        Vec3 fwd = dir.normalize();
        Vec3[] uv = SoftFx.basis(fwd);
        float[] c = SoftFx.rgb(rgb);
        SoftFx.paint(at, cam, age, 1f, (b, t0) -> {
            float t = t0 / MUZZLE_TICKS, up = Math.min(1f, t0 / 1.5f), a = up * (1f - t) * op;
            for (int i = 0; i < 9; i++) {
                float h = SoftFx.hash(entityId, i);
                Vec3 side = around(uv, (i + h * 0.6f) / 9f);
                Vec3 d = side.scale(0.9 - 0.35 * t).subtract(fwd.scale(0.45 + 0.6 * t)).normalize();
                b.tongue(at.add(side.scale(s * 0.3)), d, s * (0.9f + 0.7f * h) * up * (1f - 0.35f * t), s * 0.24f, c, a * 0.8f);
            }
            b.ring(at.add(fwd.scale(s * 0.25)), uv[0], uv[1], s * (0.45f + 0.65f * ease(t)), s * 0.2f * (1f - 0.6f * t), SoftFx.pale(c, 0.5f), a);
        });
    }

    /** El suelo se lleva el retroceso: polvo hacia atrás bajo los pies de quien dispara. */
    public static void recoilDust(Entity owner, Vec3 dir, float size) {
        Minecraft mc = Minecraft.getInstance();
        if (owner == null || !owner.onGround() || mc.level == null) return;
        var ground = owner.getBlockStateOn();
        if (ground.isAir()) return;
        var rnd = mc.level.random;
        int rgb = ground.getMapColor(mc.level, owner.getOnPos()).col, n = 3 + Math.round(Math.min(4f, size) * 2f);
        Vec3 back = new Vec3(-dir.x, 0, -dir.z);
        back = back.lengthSqr() < 1.0e-6 ? Vec3.ZERO : back.normalize();
        for (int i = 0; i < n; i++) {
            Vec3 v = back.scale(2.0 + rnd.nextDouble() * 2.5).add((rnd.nextDouble() - 0.5) * 2.4, 0.4 + rnd.nextDouble() * 0.6, (rnd.nextDouble() - 0.5) * 2.4);
            KiSmoke.spawn(KiSmoke.DUST, owner.position().add(back.scale(0.3)).add(0, 0.1, 0), v, 0.2f + rnd.nextFloat() * 0.15f, 2.4f,
                    0.8f + rnd.nextFloat() * 0.5f, rgb, 0.75f, 0.18f, 0.35f);
        }
    }

    private static Vec3 around(Vec3[] uv, float turn) {
        double a = turn * Math.PI * 2;
        return uv[0].scale(Math.cos(a)).add(uv[1].scale(Math.sin(a)));
    }

    private static float ease(float t) { float k = 1f - Mth.clamp(t, 0f, 1f); return 1f - k * k * k; }
}
