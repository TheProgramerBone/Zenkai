package com.hmc.zenkai.client.fx;

import com.google.gson.JsonObject;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.util.FxStats;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Contador de coste por etapa de los VFX (P4.0 de {@code .claude/archivo/2026-12-07-plan-auditorias-mods.md}, 2026-11-27): GPU con
 * consultas {@code GL_TIME_ELAPSED}, CPU con {@code System.nanoTime} y el frame entero con dos {@code GL_TIMESTAMP}.
 *
 * <p>═══ SOLO DESARROLLO ═══ Lo arma el puente ({@code client/dev/DevBridge}, operación {@code gpu_profile}), que ya depende de
 * {@code run/zenkai_bridge.txt} y de no estar en producción. Desarmado, cada gancho es un {@code if (!armed) return;}: en juego
 * normal no crea consultas ni toca GL. Apagar el puente lo desarma y borra las consultas.
 *
 * <p>═══ POR QUÉ ASÍ ═══
 * <ul>
 *   <li>Las consultas {@code GL_TIME_ELAPSED} NO se pueden anidar (GL da error si se abre otra del mismo tipo). Por eso cada
 *       etapa es un tramo secuencial: la cola de ki se mide TAREA a TAREA y se suma a su categoría, nunca con un tramo exterior
 *       que la envuelva. Un {@code begin} con otro tramo abierto se ignora y se cuenta en {@code nested} (señal de gancho mal
 *       puesto).</li>
 *   <li>El resultado de una consulta llega frames después; leerlo enseguida bloquea la CPU hasta que la GPU acaba (distorsiona
 *       lo medido). Se guardan los frames en vuelo y se leen solo cuando {@code GL_QUERY_RESULT_AVAILABLE}; con más de
 *       {@link #MAX_IN_FLIGHT} se fuerza la lectura del más viejo para no crecer sin límite.</li>
 *   <li>El tiempo GPU de un tramo incluye lo que el propio tramo obliga a dibujar (un {@code endBatch}); el de CPU incluye la
 *       preparación de vértices. Los dos juntos dicen si una etapa es cara por la GPU o por la CPU.</li>
 * </ul>
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class GpuProfiler {
    private GpuProfiler() {}

    /** Etapas medidas. La clave es la que sale en el JSON del banco. */
    public enum Stage {
        KI_WORLD("ki_world"),
        AURA_WORLD("aura_world"),
        KI_BLOOM_DRAW("ki_bloom_draw"),
        AURA_BLOOM_DRAW("aura_bloom_draw"),
        BLOOM_BLUR("bloom_blur"),
        BLOOM_COMPOSITE("bloom_composite"),
        SIL_CAPTURE("sil_capture"),
        SIL_DEPTH_COPY("sil_depth_copy"),
        SIL_FIELD("sil_field"),
        SIL_COMPOSE("sil_compose"),
        POST_FX("post_fx"),
        KI_LIGHTS("ki_lights"),
        DISTORT("distort"),
        SMOKE("smoke"),
        TURRET_HEAD("turret_head"),
        BARRIER_DOME("barrier_dome");

        public final String key;
        Stage(String key) { this.key = key; }
    }

    private static final int STAGES = Stage.values().length;
    private static final int MAX_IN_FLIGHT = 6;

    /** Consultas de un frame: pares (etapa, id) en orden, más los dos sellos de tiempo del frame. */
    private static final class Frame {
        final List<int[]> queries = new ArrayList<>();
        final long[] cpuNs = new long[STAGES];
        final int[] calls = new int[STAGES];
        int tsStart, tsEnd;
        long frameNs;
    }

    private static boolean armed;
    private static boolean gpu = true;
    private static Frame current;
    private static final ArrayDeque<Frame> IN_FLIGHT = new ArrayDeque<>();
    /** Dos pools separados A PROPÓSITO: un objeto de consulta queda ligado al primer tipo con que se usa, y reutilizar uno de
     *  {@code GL_TIMESTAMP} como {@code GL_TIME_ELAPSED} da error de GL y devuelve sellos de tiempo como si fueran duraciones
     *  (primera medición del 2026-11-27: etapas de 10^12 ms y el contador inflando el frame un 48 %). */
    private static final ArrayDeque<Integer> POOL = new ArrayDeque<>();
    private static final ArrayDeque<Integer> TS_POOL = new ArrayDeque<>();
    private static final List<Integer> ALL_IDS = new ArrayList<>();

    private static Stage open;
    private static long openCpu;
    private static int nested;
    private static long lastFrameStart;

    // Medición en curso
    private static int warmupLeft, framesLeft;
    private static Consumer<JsonObject> onDone;
    private static FxStats.Series[] gpuMs, cpuMs, callsS;
    private static FxStats.Series frameCpuMs, frameGpuMs;

    public static boolean armed() { return armed; }

    /** Categoría de una tarea de la cola de ki (mundo/bloom × ki/aura). */
    public static Stage queueStage(boolean bloom, boolean aura) {
        return bloom ? (aura ? Stage.AURA_BLOOM_DRAW : Stage.KI_BLOOM_DRAW) : (aura ? Stage.AURA_WORLD : Stage.KI_WORLD);
    }

    // ------------------------------------------------------------------ tramos

    /** Etapa con la consulta de GL abierta. Las tareas de la cola de ki van una tras otra sin otro trabajo de GL entre medias:
     *  varias seguidas de la misma categoría comparten UNA consulta (se cierra al cambiar de etapa o con {@link #flush}). Con
     *  una consulta por tarea (~90 por frame en el escenario p40) el propio contador subía el frame un 16 %. */
    private static Stage glOpen;

    private static boolean lazy(Stage s) {
        return s == Stage.KI_WORLD || s == Stage.AURA_WORLD || s == Stage.KI_BLOOM_DRAW || s == Stage.AURA_BLOOM_DRAW;
    }

    public static void begin(Stage s) {
        if (!armed || current == null) return;
        if (open != null) { nested++; return; }
        open = s;
        if (gpu && glOpen != s) {
            flush();
            int id = query();
            GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, id);
            current.queries.add(new int[]{s.ordinal(), id});
            glOpen = s;
        }
        openCpu = System.nanoTime();
    }

    public static void end(Stage s) {
        if (!armed || current == null || open != s) return;
        current.cpuNs[s.ordinal()] += System.nanoTime() - openCpu;
        current.calls[s.ordinal()]++;
        open = null;
        if (!lazy(s)) flush();
    }

    /** Cierra la consulta de GL que siga abierta (al acabar la cola de ki, al cambiar de frame o al desarmar). */
    public static void flush() {
        if (glOpen == null) return;
        GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
        glOpen = null;
    }

    private static int timestampQuery() {
        Integer id = TS_POOL.poll();
        if (id != null) return id;
        int fresh = GL15.glGenQueries();
        ALL_IDS.add(fresh);
        return fresh;
    }

    private static int query() {
        Integer id = POOL.poll();
        if (id != null) return id;
        int fresh = GL15.glGenQueries();
        ALL_IDS.add(fresh);
        return fresh;
    }

    // ------------------------------------------------------------------ frames

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onFrameStart(RenderFrameEvent.Pre e) {
        if (!armed) return;
        long now = System.nanoTime();
        if (current != null) {
            if (open != null) { open = null; nested++; }
            flush();
            current.frameNs = now - lastFrameStart;
            IN_FLIGHT.add(current);
        }
        lastFrameStart = now;
        collect(false);
        while (IN_FLIGHT.size() > MAX_IN_FLIGHT) collect(true);
        current = new Frame();
        if (gpu) {
            current.tsStart = timestampQuery();
            GL33.glQueryCounter(current.tsStart, GL33.GL_TIMESTAMP);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFrameEnd(RenderFrameEvent.Post e) {
        if (!armed || current == null || !gpu) return;
        current.tsEnd = timestampQuery();
        GL33.glQueryCounter(current.tsEnd, GL33.GL_TIMESTAMP);
    }

    private static boolean available(int id) {
        return id == 0 || GL15.glGetQueryObjecti(id, GL15.GL_QUERY_RESULT_AVAILABLE) != 0;
    }

    /** Lee los frames en vuelo cuyas consultas ya acabaron (o el más viejo a la fuerza). */
    private static void collect(boolean force) {
        while (!IN_FLIGHT.isEmpty()) {
            Frame f = IN_FLIGHT.peek();
            if (gpu && !force) {
                // Solo el sello final: se emitió después de cualquier otra consulta del frame, y comprobar cada una
                // costaba más que medir.
                if (!available(f.tsEnd)) return;
            }
            IN_FLIGHT.poll();
            deliver(f);
            force = false;
        }
    }

    private static void deliver(Frame f) {
        long[] gpuNs = new long[STAGES];
        long frameGpu = 0;
        if (gpu) {
            for (int[] q : f.queries) {
                gpuNs[q[0]] += GL33.glGetQueryObjecti64(q[1], GL15.GL_QUERY_RESULT);
                POOL.add(q[1]);
            }
            if (f.tsStart != 0 && f.tsEnd != 0) {
                frameGpu = GL33.glGetQueryObjecti64(f.tsEnd, GL15.GL_QUERY_RESULT)
                        - GL33.glGetQueryObjecti64(f.tsStart, GL15.GL_QUERY_RESULT);
            }
            if (f.tsStart != 0) TS_POOL.add(f.tsStart);
            if (f.tsEnd != 0) TS_POOL.add(f.tsEnd);
        }
        if (onDone == null) return;
        if (warmupLeft > 0) { warmupLeft--; return; }
        for (int i = 0; i < STAGES; i++) {
            gpuMs[i].add(gpuNs[i] / 1.0e6);
            cpuMs[i].add(f.cpuNs[i] / 1.0e6);
            callsS[i].add(f.calls[i]);
        }
        frameCpuMs.add(f.frameNs / 1.0e6);
        frameGpuMs.add(frameGpu / 1.0e6);
        if (--framesLeft <= 0) finish();
    }

    // ------------------------------------------------------------------ medición

    /**
     * Arma el contador y mide {@code frames} frames tras {@code warmup}. {@code withGpu} false = solo tiempos de CPU y de frame,
     * sin una sola consulta GL: sirve para medir cuánto distorsiona el propio contador. Una medición en curso se sustituye.
     */
    public static void measure(int warmup, int frames, boolean withGpu, Consumer<JsonObject> done) {
        disarm();
        gpu = withGpu;
        warmupLeft = Math.max(0, warmup);
        framesLeft = Math.max(1, frames);
        onDone = done;
        gpuMs = new FxStats.Series[STAGES];
        cpuMs = new FxStats.Series[STAGES];
        callsS = new FxStats.Series[STAGES];
        for (int i = 0; i < STAGES; i++) {
            gpuMs[i] = new FxStats.Series();
            cpuMs[i] = new FxStats.Series();
            callsS[i] = new FxStats.Series();
        }
        frameCpuMs = new FxStats.Series();
        frameGpuMs = new FxStats.Series();
        nested = 0;
        armed = true;
    }

    private static void finish() {
        JsonObject r = new JsonObject();
        r.addProperty("frames", frameCpuMs.size());
        r.addProperty("gpu_queries", gpu);
        r.addProperty("nested_ignored", nested);
        JsonObject frame = new JsonObject();
        frame.addProperty("cpu_mean_ms", round(frameCpuMs.mean()));
        frame.addProperty("cpu_median_ms", round(frameCpuMs.median()));
        frame.addProperty("cpu_p95_ms", round(frameCpuMs.p95()));
        frame.addProperty("fps_from_mean", round(frameCpuMs.mean() > 0 ? 1000.0 / frameCpuMs.mean() : 0));
        if (gpu) {
            frame.addProperty("gpu_mean_ms", round(frameGpuMs.mean()));
            frame.addProperty("gpu_median_ms", round(frameGpuMs.median()));
            frame.addProperty("gpu_p95_ms", round(frameGpuMs.p95()));
        }
        r.add("frame", frame);
        JsonObject stages = new JsonObject();
        double gpuSum = 0, cpuSum = 0;
        for (Stage s : Stage.values()) {
            int i = s.ordinal();
            JsonObject o = new JsonObject();
            if (gpu) {
                o.addProperty("gpu_mean_ms", round(gpuMs[i].mean()));
                o.addProperty("gpu_median_ms", round(gpuMs[i].median()));
                o.addProperty("gpu_p95_ms", round(gpuMs[i].p95()));
                o.addProperty("gpu_max_ms", round(gpuMs[i].max()));
                gpuSum += gpuMs[i].mean();
            }
            o.addProperty("cpu_mean_ms", round(cpuMs[i].mean()));
            o.addProperty("calls_per_frame", round(callsS[i].mean()));
            cpuSum += cpuMs[i].mean();
            stages.add(s.key, o);
        }
        r.add("stages", stages);
        JsonObject total = new JsonObject();
        if (gpu) total.addProperty("gpu_mean_ms", round(gpuSum));
        total.addProperty("cpu_mean_ms", round(cpuSum));
        r.add("vfx_total", total);
        Consumer<JsonObject> cb = onDone;
        disarm();
        if (cb != null) cb.accept(r);
    }

    private static double round(double d) { return Math.round(d * 10000.0) / 10000.0; }

    /** Desarma y suelta cualquier consulta (al acabar, al apagar el puente o al salir). Seguro de llamar siempre. */
    public static void disarm() {
        if (gpu) flush();
        glOpen = null;
        open = null;
        armed = false;
        onDone = null;
        current = null;
        IN_FLIGHT.clear();
        POOL.clear();
        TS_POOL.clear();
        if (!ALL_IDS.isEmpty()) {
            for (int id : ALL_IDS) GL15.glDeleteQueries(id);
            ALL_IDS.clear();
        }
    }

    /** Resumen de una línea para el log. */
    public static String brief(JsonObject r) {
        JsonObject f = r.getAsJsonObject("frame");
        return String.format(Locale.ROOT, "frames=%d frame_cpu=%.3fms frame_gpu=%s vfx_gpu=%s",
                r.get("frames").getAsInt(), f.get("cpu_mean_ms").getAsDouble(),
                f.has("gpu_mean_ms") ? f.get("gpu_mean_ms").getAsString() + "ms" : "-",
                r.getAsJsonObject("vfx_total").has("gpu_mean_ms")
                        ? r.getAsJsonObject("vfx_total").get("gpu_mean_ms").getAsString() + "ms" : "-");
    }
}
