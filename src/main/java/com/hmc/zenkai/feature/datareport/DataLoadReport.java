package com.hmc.zenkai.feature.datareport;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Informe de errores de datos (P8.3, idea de {@code JsonLoadReport} de DragonMineZ): cada cargador de datapack de Zenkai
 * le cuenta aquí los archivos que no pudo leer y los avisos de contenido, con archivo, línea y columna cuando el fallo
 * es de sintaxis (Gson los trae en el mensaje). {@link DataReportEvents} avisa a los ops al entrar y tras un
 * {@code /reload} que cambie el informe; {@code /zenkai debug datareport} lo lista.
 *
 * <p>Clase común (sin tipos de cliente): la usan los cargadores del servidor. Las entradas se guardan POR FUENTE porque
 * los {@code prepare()} de los cargadores corren en paralelo: cada cargador vacía solo lo suyo con {@link #begin} al
 * empezar, así un «borrar el conjunto» al principio de la recarga no se cruzaría con un cargador que ya escribió.
 *
 * <p>En una partida local el cliente y el servidor comparten esta clase estática: el código que corre en los dos lados
 * (p. ej. el re-parseo del skill tree en el cliente) NO debe reportar desde el lado cliente o duplicaría entradas.
 */
public final class DataLoadReport {
    private DataLoadReport() {}

    public enum Severity { ERROR, WARNING }

    /**
     * Una entrada. {@code line}/{@code column} valen 0 cuando el fallo no es de sintaxis (un campo que falta o con el tipo
     * equivocado: Gson no da posición). {@code pack} es el datapack de origen o null si no se conoce.
     */
    public record Entry(Severity severity, String source, String file, @Nullable String pack,
                        int line, int column, Component message) {
        /** Identidad estable para la huella: no depende del idioma (clave y argumentos, no el texto traducido). */
        String fingerprintKey() {
            return severity + "|" + source + "|" + file + "|" + pack + "|" + line + ":" + column + "|" + stableText(message);
        }
    }

    /** Tope de entradas por fuente: un datapack roto entero no debe inundar el chat ni la memoria. */
    static final int MAX_PER_SOURCE = 100;

    private static final Map<String, List<Entry>> BY_SOURCE = new LinkedHashMap<>();
    private static final Map<String, Integer> DROPPED = new LinkedHashMap<>();

    /** «... at line 7 column 12 path $.x» de las excepciones de Gson. */
    private static final Pattern LINE_COL = Pattern.compile("line (\\d+) column (\\d+)");
    private static final Pattern LINE_COL_TEXT = Pattern.compile("\\s*at line \\d+ column \\d+");
    /** Gson 2.10+ añade un enlace de ayuda al final del mensaje: ruido para un autor de datapacks. */
    private static final Pattern GSON_HELP = Pattern.compile("\\s*See https?://\\S+\\s*$");

    /**
     * Archivo que el hilo está leyendo ahora: los avisos que salen de funciones de parseo que no conocen el archivo
     * (pasan el JSON, no la ruta) se apuntan a él. Cada {@code prepare()} corre entero en un hilo, así que basta un
     * ThreadLocal.
     */
    private static final ThreadLocal<ResourceLocation> CURRENT = new ThreadLocal<>();

    /** Lo llama cada cargador al empezar su {@code prepare()}: vacía las entradas de esa fuente. */
    public static synchronized void begin(String source) {
        BY_SOURCE.remove(source);
        DROPPED.remove(source);
        CURRENT.remove();
    }

    /** Marca el archivo en curso (ver {@link #CURRENT}); null lo olvida. */
    public static void at(@Nullable ResourceLocation file) {
        if (file == null) CURRENT.remove(); else CURRENT.set(file);
    }

    private static String fileOrCurrent(@Nullable ResourceLocation file) {
        ResourceLocation f = file != null ? file : CURRENT.get();
        return f == null ? "" : String.valueOf(f);
    }

    /** Un archivo que no se pudo leer: escribe la línea de log de siempre y lo apunta. */
    public static void fail(Logger log, String source, ResourceLocation file, Throwable ex) {
        fail(log, source, file, null, ex);
    }

    public static void fail(Logger log, String source, ResourceLocation file, @Nullable String pack, Throwable ex) {
        String raw = rootMessage(ex);
        int line = 0, col = 0;
        Matcher m = LINE_COL.matcher(raw);
        if (m.find()) {
            line = safeInt(m.group(1));
            col = safeInt(m.group(2));
        }
        log.error("[Zenkai] Error de datos en {}{}: {}", file, pack == null ? "" : " (" + pack + ")", raw);
        // La línea y la columna ya salen aparte en la lista: dentro del mensaje se repetían («... at line 3 column 14 path $.x»).
        String shown = line > 0 ? LINE_COL_TEXT.matcher(raw).replaceAll("").replaceAll("\\s{2,}", " ").strip() : raw;
        add(new Entry(Severity.ERROR, source, String.valueOf(file), pack, line, col, Component.literal(shown)));
    }

    /** Un aviso de contenido (el archivo se leyó pero algo se ignoró): traducible, con su clave de lang. */
    public static void warn(Logger log, String source, @Nullable ResourceLocation file, Component message) {
        String f = fileOrCurrent(file);
        log.warn("[Zenkai] Aviso de datos en {}: {}", f, message.getString());
        add(new Entry(Severity.WARNING, source, f, null, 0, 0, message));
    }

    /** Un error de contenido que no viene de una excepción (p. ej. una referencia rota entre archivos). */
    public static void error(Logger log, String source, @Nullable ResourceLocation file, Component message) {
        String f = fileOrCurrent(file);
        log.error("[Zenkai] Error de datos en {}: {}", f, message.getString());
        add(new Entry(Severity.ERROR, source, f, null, 0, 0, message));
    }

    private static synchronized void add(Entry e) {
        List<Entry> list = BY_SOURCE.computeIfAbsent(e.source(), k -> new ArrayList<>());
        if (list.size() >= MAX_PER_SOURCE) {
            DROPPED.merge(e.source(), 1, Integer::sum);
            return;
        }
        list.add(e);
    }

    /** Copia ordenada (errores primero, luego por archivo) para mostrarla. */
    public static synchronized List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        for (List<Entry> l : BY_SOURCE.values()) out.addAll(l);
        out.sort(Comparator.comparing(Entry::severity).thenComparing(Entry::file).thenComparingInt(Entry::line));
        return out;
    }

    public static synchronized int count(Severity s) {
        int n = 0;
        for (List<Entry> l : BY_SOURCE.values()) for (Entry e : l) if (e.severity() == s) n++;
        return n;
    }

    /** Entradas que no cupieron por el tope de cada fuente. */
    public static synchronized int dropped() {
        int n = 0;
        for (int d : DROPPED.values()) n += d;
        return n;
    }

    public static synchronized boolean isEmpty() {
        for (List<Entry> l : BY_SOURCE.values()) if (!l.isEmpty()) return false;
        return true;
    }

    /** Huella del informe: igual si y solo si el conjunto de entradas es el mismo (el orden de carga no cuenta). */
    public static synchronized String fingerprint() {
        List<String> keys = new ArrayList<>();
        for (List<Entry> l : BY_SOURCE.values()) for (Entry e : l) keys.add(e.fingerprintKey());
        keys.sort(null);
        return Integer.toHexString(keys.hashCode()) + ":" + keys.size();
    }

    /** Solo para gametests: vacía el informe entero. */
    public static synchronized void clearForTests() {
        BY_SOURCE.clear();
        DROPPED.clear();
    }

    static String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) cur = cur.getCause();
        String msg = cur.getMessage();
        if (msg == null || msg.isBlank()) msg = cur.getClass().getSimpleName();
        return GSON_HELP.matcher(msg.strip()).replaceAll("");
    }

    private static int safeInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    private static String stableText(Component c) {
        if (c.getContents() instanceof TranslatableContents tc) {
            return tc.getKey() + Arrays.toString(Arrays.stream(tc.getArgs())
                    .map(a -> a instanceof Component ac ? stableText(ac) : String.valueOf(a)).toArray());
        }
        return c.getString();
    }
}
