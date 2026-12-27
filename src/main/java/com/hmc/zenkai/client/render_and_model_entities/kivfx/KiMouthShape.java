package com.hmc.zenkai.client.render_and_model_entities.kivfx;

import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * SILUETA de un haz en las manos: lo que hace que se reconozca en gris, sin su color. Kamehameha y Galick Gun se eligieron en la
 * maqueta del 2026-12-22 (Notas: banco/cerrado/2026-12-choque-ki/maqueta-siluetas-ki); el resto sigue la misma idea y las referencias.
 */
public enum KiMouthShape {
    /** Kamehameha: la cúpula ES de llamas, que nacen en las manos y se peinan hacia delante (kamehameha_1). */
    FLAMES(Body.DOME, 2.2f, 0.9f),
    /** Galick Gun: esfera lisa con cuello suave. */
    NECK(Body.DOME, 2.5f, 1.7f),
    /** Onda: la hermana pequeña de la esfera con cuello. */
    BEAD(Body.DOME, 1.8f, 1.1f),
    /** Lazer: gota alargada. */
    DROP(Body.DOME, 3.2f, 4.5f),
    /** Final Flash: campana que se abre desde las palmas y se asienta en el chorro (finalflash_2). */
    BELL(Body.BELL, 0.95f, 4f),
    /** Makankosappo: estrella de púas en el dedo, de la que sale un haz fino (spiral_1). */
    STAR(Body.THIN, 1.7f, 8f),
    /** Death Beam: aguja que nace casi sin grosor. */
    NEEDLE(Body.THIN, 0.8f, 26f);

    private enum Body { DOME, BELL, THIN }

    private final Body body;
    /** Radio de la bola y largo del cuello (o de la apertura): en radios del chorro; el cuello de una cúpula, en radios de ella. */
    private final float dome, neck;

    KiMouthShape(Body body, float dome, float neck) {
        this.body = body;
        this.dome = dome;
        this.neck = neck;
    }

    /** Radio de la bola con la cámara encima, en radios del chorro. */
    private static final float SMALL = 1.1f;
    /** Cuánto se adelanta el centro, en radios de la cúpula: las manos quedan en su espalda, no dentro. */
    private static final float FORWARD = 0.85f;
    /** Parte del haz que puede ocupar la cúpula: recién disparado, crece con él. */
    private static final float MAX_OF_LENGTH = 0.3f;
    /** Distancia de la cámara, en radios de la cúpula, entre la que encoge del todo y la que la deja entera. */
    private static final float NEAR = 1.4f, FAR = 3.2f;

    private static final float BELL_START = 0.45f, BELL_WIDE = 1.35f, THIN_START = 0.3f;

    public static @Nullable KiMouthShape of(@Nullable KiTechniqueType type) {
        if (type == null) return null;
        return switch (type) {
            case KAMEHAMEHA -> FLAMES;
            case GALICK_GUN, MASENKO -> NECK;
            case WAVE -> BEAD;
            case LAZER -> DROP;
            case FINAL_FLASH -> BELL;
            case SPIRAL, MAKANKOSAPPO -> STAR;
            case DEATH_BEAM -> NEEDLE;
            default -> null;
        };
    }

    /** 0 con la cámara encima, 1 desde donde la silueta se ve entera. */
    public float far(float tubeRadius, double camDistance) {
        float t = Mth.clamp((float) (camDistance / Math.max(1.0e-3, tubeRadius * Math.max(1f, dome)) - NEAR) / (FAR - NEAR), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** Radio de la bola. Con la cámara pegada baja a la pequeña: a tamaño entero tapaba la pantalla de quien dispara. */
    public float radius(float tubeRadius, double length, float far) {
        float full = tubeRadius * dome, small = tubeRadius * Math.min(SMALL, dome);
        return Math.min(small + (full - small) * far, Math.max(small, (float) length * MAX_OF_LENGTH));
    }

    public float centerAt(float domeRadius, float far) { return body == Body.DOME ? domeRadius * FORWARD * far : 0f; }

    /** Hasta dónde llega la silueta, desde la raíz. */
    public float reach(float tubeRadius, float domeRadius) {
        return body == Body.DOME ? domeRadius * (FORWARD + 0.7f + neck) : tubeRadius * neck * (body == Body.BELL ? 2.2f : 1f);
    }

    /** MUL del radio del chorro a {@code s} bloques de la raíz. En una cúpula, dentro no asoma y al salir nace con su anchura. */
    public float swell(float s, float tubeRadius, float domeRadius) {
        float open = tubeRadius * neck;
        if (body == Body.THIN) return Mth.lerp(smooth(s / open), THIN_START, 1f);
        if (body == Body.BELL) {
            return s < open ? Mth.lerp(smooth(s / open), BELL_START, BELL_WIDE) : Mth.lerp(smooth((s - open) / (open * 1.2f)), BELL_WIDE, 1f);
        }
        float leave = domeRadius * (FORWARD + 0.7f), wide = Math.max(1f, domeRadius * 0.71f / tubeRadius);
        if (s < leave) {
            float u = Mth.clamp(s / leave, 0f, 1f);
            return Mth.lerp(u * u * u * u, 1f, wide);
        }
        float u = Mth.clamp((s - leave) / (domeRadius * neck), 0f, 1f);
        float k = 1f - u;
        return 1f + (wide - 1f) * k * k * (1f + 2f * u) * (1f - 0.35f * u);
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** Puntos extra cerca de la raíz: los anillos del haz van cada 0,8 bloques y el cuello salía a tramos rectos. */
    public static List<Vec3> densify(List<Vec3> pts, float reach, float step) {
        List<Vec3> out = new ArrayList<>();
        out.add(pts.get(0));
        double s = 0, next = step;
        for (int i = 1; i < pts.size(); i++) {
            Vec3 p = pts.get(i - 1), q = pts.get(i);
            double len = p.distanceTo(q);
            while (next < reach && next < s + len - step * 0.5) {
                out.add(p.lerp(q, (next - s) / len));
                next += step;
            }
            out.add(q);
            s += len;
            if (next <= s) next = s + step;
        }
        return out;
    }

    // ── Lenguas ────────────────────────────────────────────────────────────

    /** Lenguas a la vez, anillos de cada una y vueltas por tick. */
    private int tongues() { return switch (this) { case FLAMES -> 20; case BELL -> 10; case STAR -> 14; default -> 0; }; }

    private static final int TONGUE_RINGS = 12;
    /** Tramos de la malla: cortos, porque la energía se ordena cuadro a cuadro y los largos dejaban muescas donde se cruzan dos lenguas.
     *  Pocos, porque se pagan caros: 34 lenguas de 24 tramos y 8 caras costaban 7 ms de CPU por Kamehameha. */
    private static final float TONGUE_STEPS = 14f;
    private static final float TONGUE_SPEED = 0.04f;

    /** Una lengua de este fotograma: camino, grosor y alfa. */
    private record Tongue(KiVfxGeometry.TubePath path, float width, float alpha) {}

    /**
     * Las lenguas de fuego (o púas) de la silueta. En la cúpula nacen pegadas a las manos, recorren su superficie y se despegan hacia
     * delante: se ve de dónde sale la energía. Dos capas: la misma cáscara de energía del haz y un corazón claro.
     *
     * @param pose   en el centro de la bola, con ejes de mundo
     * @param axis   hacia dónde sale el haz
     * @param toCam  cámara respecto al centro
     */
    public void flames(MultiBufferSource.BufferSource buffer, KiVfxProfile p, PoseStack pose, Vec3 axis, Vec3 toCam, float domeRadius,
                       float animT, boolean frozen, float r, float g, float b, float alpha) {
        if (tongues() == 0 || alpha <= 0.01f) return;
        List<Tongue> all = build(axis, domeRadius, animT);
        boolean bloom = KiVfxFrameQueue.bloomPass();
        if (!bloom && KiVfxRenderTypes.available()) {
            RenderType shell = KiVfxRenderTypes.energy(p);
            KiVfxRenderTypes.setupEnergy(p, frozen, 1f);
            VertexConsumer vc = buffer.getBuffer(shell);
            for (Tongue t : all) {
                KiVfxGeometry.emitSweptTube(vc, pose.last(), t.path, t.width, 1f, r, g, b, alpha * t.alpha, false, 0f, 0f, 1f, 6);
            }
            buffer.endBatch(shell);
        }
        RenderType glow = KiVfxRenderTypes.glow(KiVfxRenderTypes.HALO_TEXTURE);
        VertexConsumer vc = buffer.getBuffer(glow);
        float hr = r + (1f - r) * 0.7f, hg = g + (1f - g) * 0.7f, hb = b + (1f - b) * 0.7f;
        KiVfxGeometry.softEdgeOn(toCam.x, toCam.y, toCam.z, 0.8f);
        try {
            for (Tongue t : all) {
                KiVfxGeometry.emitSweptTube(vc, pose.last(), t.path, t.width * 0.55f, 1f, hr, hg, hb, alpha * t.alpha * (bloom ? 0.25f : 0.6f), true, 0f, 0f, 1f, 4);
            }
        } finally {
            KiVfxGeometry.softEdgeOff();
        }
        buffer.endBatch(glow);
    }

    private List<Tongue> build(Vec3 axis, float dome, float animT) {
        Vec3 side = axis.cross(Math.abs(axis.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), up = side.cross(axis);
        int n = tongues();
        List<Tongue> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            float turn = i * 0.618034f + animT * TONGUE_SPEED * (0.8f + 0.4f * ((i * 7 % n) / (float) n));
            int lap = Mth.floor(turn);
            float u = turn - lap, life = Mth.sin((float) Math.PI * u), grow = (float) Math.pow(life, 0.6);
            if (grow < 0.05f) continue;
            // Cada vuelta sale por otro sitio, para que no se note el ciclo.
            double around = 2 * Math.PI * (((i * 7 % n) + 0.37 * lap) / n);
            Vec3 rad = side.scale(Math.cos(around)).add(up.scale(Math.sin(around)));
            float vary = (i * 5 % 7) / 6f;
            float along, theta, peel, width;
            switch (this) {
                case STAR -> { theta = 2.0f - 1.0f * vary; peel = theta; along = dome * (2.4f + 2.6f * (i * 3 % 5) / 4f) * grow; width = dome * 0.42f; }
                case BELL -> { theta = 1.5f; peel = 1.2f; along = dome * (3.0f + 2.5f * vary) * grow; width = dome * 0.34f; }
                default -> { theta = Mth.lerp(u, 2.95f, 1.75f); peel = 1.45f - 0.45f * vary; along = dome * (2.5f + 1.0f * vary) * (0.35f + 0.65f * grow); width = dome * 0.46f; }
            }
            double step = along / (TONGUE_RINGS - 1), at = theta, x = Math.cos(theta) * dome * 0.88, y = Math.sin(theta) * dome * 0.88;
            double lean = this == STAR ? theta - 0.35 : 0;
            List<Vec3> pts = new ArrayList<>(TONGUE_RINGS);
            for (int k = 0; k < TONGUE_RINGS; k++) {
                pts.add(axis.scale(x).add(rad.scale(y)));
                if (this != STAR) {
                    // Pegada a la superficie hasta despegarse; después se va tumbando hacia el haz.
                    if (at > peel) { at -= step / (dome * 0.88); lean = Math.min(1.5, at - Math.PI / 2); lean = Math.max(lean, this == BELL ? 0.30 : 0.16); }
                    else lean *= 0.86;
                }
                x += Math.cos(lean) * step;
                y += Math.sin(lean) * step;
            }
            KiVfxGeometry.TubePath tp = KiVfxGeometry.tubePath(pts, 0f, along / TONGUE_STEPS);
            if (tp == null) continue;
            // Hoja: nace cerrada (por detrás se veía el tubo abierto), engorda pronto y acaba en punta.
            tp.withRadiusProfile((s, len) -> Math.min(1f, s / len / 0.25f) * (float) Math.pow(Math.max(0f, 1f - s / len), 0.8));
            out.add(new Tongue(tp, width * (0.55f + 0.45f * grow), Math.min(1f, life * 1.8f)));
        }
        return out;
    }

    // ── Primera persona ────────────────────────────────────────────────────

    /** Radio máximo del haz por bloque de distancia a la cámara: lo que ocupa en pantalla quien lo dispara. */
    private static final float OWN_VIEW = 0.15f;

    /** Tope del radio a {@code s} bloques de la raíz visto desde {@code camDistance}: el haz nace fino en las manos y se abre a lo lejos. */
    public static float ownViewCap(float s, double camDistance) { return OWN_VIEW * (float) Math.hypot(camDistance, s); }

    /** Tope del radio de una bola del haz (la cabeza recién salida) en los ojos de quien dispara. */
    public static float ownBallCap(double camDistance) { return 0.3f * (float) camDistance; }

    /** Tramo en el que ese tope manda. */
    public static float ownViewReach(float tubeRadius) { return Math.min(16f, tubeRadius / OWN_VIEW * 1.6f); }
}
