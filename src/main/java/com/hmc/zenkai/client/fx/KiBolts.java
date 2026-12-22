package com.hmc.zenkai.client.fx;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Rayos con ramas: guía tenue, encendido y un segundo pulso con otras ramas. Parpadean poco a propósito y nunca iluminan la pantalla. */
public final class KiBolts {
    private KiBolts() {}

    private static final int SEGMENTS = 9;
    private static final float LIFE = 0.34f, GUIDE = 0.05f, SECOND = 0.17f;

    private record Path(Vec3[] pts, float width) {}

    /** {@code count} rayos desde {@code at}, en el plano perpendicular a {@code axis}, alternando los dos colores. */
    public static void burst(Vec3 at, Vec3 axis, float radius, int count, int rgbA, int rgbB) {
        if (com.hmc.zenkai.config.ClientConfig.fxQuality() == EffectsQuality.OFF) return;
        RandomSource rng = RandomSource.create();
        Vec3[] uv = SoftFx.basis(axis);
        double turn = rng.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            double ang = turn + (i + rng.nextDouble() * 0.6) * Math.PI * 2 / count;
            Vec3 dir = uv[0].scale(Math.cos(ang)).add(uv[1].scale(Math.sin(ang))).add(axis.scale((rng.nextDouble() - 0.5) * 0.7)).normalize();
            bolt(at.add(dir.scale(radius * 0.25)), dir, radius * (0.8f + rng.nextFloat() * 0.5f), i % 2 == 0 ? rgbA : rgbB, rng);
        }
    }

    public static void bolt(Vec3 from, Vec3 dir, float len, int rgb, RandomSource rng) {
        List<Path> first = tree(from, dir, len, rng), second = tree(from, dir, len, rng);
        float[] c = SoftFx.rgb(rgb), core = SoftFx.pale(c, 0.85f);
        SoftFx.add(from, len * 0.5f, 0.0, LIFE, (b, age) -> {
            List<Path> tree = age < SECOND ? first : second;
            float a = age < GUIDE ? 0.25f : age < SECOND ? 1f - 0.5f * (age - GUIDE) / (SECOND - GUIDE)
                    : 0.85f * (1f - (age - SECOND) / (LIFE - SECOND));
            for (Path p : tree) {
                int n = p.pts().length;
                float[] wide = new float[n], thin = new float[n], al = new float[n];
                for (int i = 0; i < n; i++) {
                    float t = i / (float) (n - 1);
                    wide[i] = p.width() * (1f - 0.7f * t);
                    thin[i] = wide[i] * 0.4f;
                    al[i] = a * (1f - t * t * 0.8f);
                }
                b.ribbon(p.pts(), wide, c, al);
                b.ribbon(p.pts(), thin, core, al);
            }
        });
    }

    /** Un tronco y dos o tres ramas que salen de su mitad. */
    private static List<Path> tree(Vec3 from, Vec3 dir, float len, RandomSource rng) {
        List<Path> out = new ArrayList<>();
        float width = Mth.clamp(len * 0.045f, 0.05f, 0.22f);
        Vec3[] trunk = zigzag(from, dir, len, SEGMENTS, rng);
        out.add(new Path(trunk, width));
        int branches = 2 + rng.nextInt(2);
        for (int i = 0; i < branches; i++) {
            int at = 2 + rng.nextInt(SEGMENTS - 4);
            Vec3 d = dir.add(unit(rng).scale(0.9)).normalize();
            out.add(new Path(zigzag(trunk[at], d, len * (0.25f + rng.nextFloat() * 0.25f), 4, rng), width * 0.55f));
        }
        return out;
    }

    private static Vec3[] zigzag(Vec3 from, Vec3 dir, float len, int segments, RandomSource rng) {
        Vec3[] pts = new Vec3[segments + 1];
        pts[0] = from;
        for (int i = 1; i <= segments; i++) {
            pts[i] = from.add(dir.scale(len * i / segments)).add(unit(rng).scale(len / segments * 0.55));
        }
        return pts;
    }

    private static Vec3 unit(RandomSource rng) {
        double z = rng.nextDouble() * 2 - 1, a = rng.nextDouble() * Math.PI * 2, s = Math.sqrt(1 - z * z);
        return new Vec3(s * Math.cos(a), s * Math.sin(a), z);
    }
}
