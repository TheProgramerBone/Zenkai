package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.compat.IrisCompat;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Fuentes de luz del ki de ESTE frame (P4.8, {@code PostFx.lights}). Quien dibuja ki (proyectil, bola de carga, aura) llama a
 * {@link #add} mientras renderiza; {@link PostFx} elige las {@link #MAX} que más aportan cerca de la cámara y las aplica en una
 * pasada de pantalla en AFTER_LEVEL. La lista se vacía al empezar cada frame: una luz no sobrevive a su ki (si la entidad
 * desaparece, no hay quien la añada el frame siguiente).
 *
 * <p>Cada luz es una CÁPSULA (segmento {@code a→b} con radio de alcance): un haz ilumina a lo largo de su cuerpo, no solo en
 * la cabeza. Una bola es una cápsula de largo cero.
 *
 * <p>Las luces de prueba de {@code /zkvfx light} viven aparte con su caducidad en el reloj de {@link PostFx}.
 *
 * <p>Aquí vive también el CALOR del frame (P4.5, refracción): el máximo 0..1 que declaran el ki grande (bola de diámetro ≥ 2,
 * carga grande) y las auras de formas altas. Decide en CPU cuánto deforma {@code PostFx.distort}: el campo difuminado del bloom
 * existe alrededor de cualquier ki, y sin esta puerta una ráfaga pequeña también haría temblar la imagen.
 */
public final class KiLights {
    private KiLights() {}

    /** Luces aplicadas a la vez (cuatro grupos de uniforms en el shader). */
    public static final int MAX = 4;

    /** {@code a}/{@code b} en coordenadas de MUNDO; color 0..1; radio en bloques; intensidad ~0..2. */
    public record Light(Vec3 a, Vec3 b, float r, float g, float bl, float radius, float intensity) {
        /** Distancia de la cámara al segmento (0 si la cámara está dentro del alcance de la cápsula: se resta el radio). */
        double score(Vec3 cam) {
            Vec3 ab = b.subtract(a);
            double l2 = ab.lengthSqr();
            double t = l2 < 1.0e-8 ? 0.0 : Math.max(0.0, Math.min(1.0, cam.subtract(a).dot(ab) / l2));
            double d = cam.distanceTo(a.add(ab.scale(t)));
            // Las más cercanas primero; a igual distancia, la más fuerte (radio × intensidad).
            return Math.max(0.0, d - radius) - radius * intensity * 0.25;
        }
    }

    private static final List<Light> FRAME = new ArrayList<>();
    private static final List<Light> TEST = new ArrayList<>();
    private static final List<Double> TEST_UNTIL = new ArrayList<>();
    private static float heat;
    /** Fuentes de calor del frame: (x, y, z, radio). Para el corte de cercanía de la refracción. */
    private static final List<double[]> HEAT_SOURCES = new ArrayList<>();
    private static float forcedHeat;
    private static double forcedUntil = -1.0;

    /**
     * Declara calor 0..1 este frame (se queda el máximo) en {@code at} con {@code radius} (bloques). La posición sirve para
     * que nada MÁS CERCA de la cámara que la fuente (el propio jugador en 3ª persona delante de una Genki Dama) se deforme:
     * medido en capturas con el tope exagerado, sin ese corte los hombros del jugador temblaban.
     */
    public static void heat(float h, Vec3 at, float radius) {
        if (h <= 0.02f || IrisCompat.renderingShadowPass()) return;
        if (h > heat) heat = Math.min(1f, h);
        if (HEAT_SOURCES.size() < 32) HEAT_SOURCES.add(new double[]{at.x, at.y, at.z, radius});
    }

    /**
     * Solo la POSICIÓN de una fuente de calor (P4.10, calor pegado a la silueta): cuenta para el corte de cercanía de la
     * refracción sin subir el calor global del glow (ese lo declaran el ki grande y las auras fuertes con {@link #heat}).
     */
    public static void heatSource(Vec3 at, float radius) {
        if (IrisCompat.renderingShadowPass()) return;
        if (HEAT_SOURCES.size() < 32) HEAT_SOURCES.add(new double[]{at.x, at.y, at.z, radius});
    }

    /** Distancia de la cámara a la superficie de la fuente de calor más cercana (0 si la cámara está dentro). */
    public static float nearestHeatDistance(Vec3 cam) {
        double best = Double.MAX_VALUE;
        for (double[] h : HEAT_SOURCES) {
            double d = Math.sqrt((h[0] - cam.x) * (h[0] - cam.x) + (h[1] - cam.y) * (h[1] - cam.y) + (h[2] - cam.z) * (h[2] - cam.z)) - h[3];
            best = Math.min(best, d);
        }
        return best == Double.MAX_VALUE ? 0f : (float) Math.max(0.0, best);
    }

    /** Calor que se aplica este frame: el declarado o el forzado por {@code /zkvfx heat}, el mayor. */
    public static float heatThisFrame(double clock) {
        return clock < forcedUntil ? Math.max(heat, forcedHeat) : heat;
    }

    /** Solo {@code /zkvfx heat}: fuerza un calor mínimo durante {@code seconds} para ver la refracción con cualquier ki. */
    public static void forceHeat(float h, double seconds) {
        forcedHeat = Math.max(0f, Math.min(1f, h));
        forcedUntil = PostFx.clock() + seconds;
    }

    /** Luz puntual (bola, carga, aura). */
    public static void add(Vec3 at, int rgb, float radius, float intensity) {
        add(at, at, rgb, radius, intensity);
    }

    /** Luz en segmento (haz). Fuera del pase de sombras de Iris, que vuelve a llamar a los renderers. */
    public static void add(Vec3 a, Vec3 b, int rgb, float radius, float intensity) {
        if (intensity <= 0.01f || radius <= 0.1f || IrisCompat.renderingShadowPass()) return;
        FRAME.add(new Light(a, b, ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f,
                radius, intensity));
    }

    /** Solo {@code /zkvfx light}: una luz fija que dura {@code seconds} del reloj de los efectos. */
    public static void addTest(Vec3 at, int rgb, float radius, float intensity, double seconds) {
        TEST.add(new Light(at, at, ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f,
                radius, intensity));
        TEST_UNTIL.add(PostFx.clock() + seconds);
    }

    /** Las {@link #MAX} que se aplican este frame, de más a menos cercana. */
    static List<Light> pick(Vec3 cam, double clock) {
        for (int i = TEST.size() - 1; i >= 0; i--) {
            if (clock >= TEST_UNTIL.get(i)) { TEST.remove(i); TEST_UNTIL.remove(i); }
        }
        if (FRAME.isEmpty() && TEST.isEmpty()) return List.of();
        List<Light> all = new ArrayList<>(FRAME.size() + TEST.size());
        all.addAll(FRAME);
        all.addAll(TEST);
        if (all.size() > MAX) {
            all.sort(Comparator.comparingDouble(l -> l.score(cam)));
            return all.subList(0, MAX);
        }
        return all;
    }

    static boolean any() { return !FRAME.isEmpty() || !TEST.isEmpty(); }

    /** Principio de frame: las luces de ki se vuelven a declarar cada frame. */
    static void beginFrame() { FRAME.clear(); heat = 0f; HEAT_SOURCES.clear(); }

    static void clearAll() { FRAME.clear(); TEST.clear(); TEST_UNTIL.clear(); heat = 0f; HEAT_SOURCES.clear(); forcedUntil = -1.0; }
}
