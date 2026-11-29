package com.hmc.zenkai.feature.action;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiempos de un clip de PAL declarados DENTRO del propio {@code .animation.json}: el bloque
 * {@code "zenkai_timeline"} junto a {@code animation_length}, en SEGUNDOS como el resto del archivo.
 * <pre>
 * "zenkai.phys_heavy_blow": {
 *     "animation_length": 0.4583,
 *     "zenkai_timeline": { "contact": 0.23 },
 *     "bones": { ... }
 * }
 * </pre>
 * Claves: {@code contact} (número, o lista para un clip con varios golpes: el corte cruzado), {@code release}
 * (cuando sale lo que se lanza: la hoja de luz) y {@code end} (fin del gesto si no coincide con la duración del
 * clip). Cualquiera puede faltar.
 *
 * POR QUÉ EN EL CLIP Y NO EN EL JSON DE LA TÉCNICA: el momento del contacto es una propiedad de la animación. Si
 * vive aparte, retocar el clip en Blockbench deja el número viejo y el daño vuelve a salir antes o después del puño
 * sin ningún aviso (lo que pasaba con el switch de constantes copiadas que sustituyó {@code anim_ticks}). Así el
 * que mueve el fotograma ve el número al lado. Los {@code tools/gen_*_animations.py} lo escriben al generar.
 *
 * SE LEE DEL CLASSPATH, no del gestor de recursos: el servidor dedicado no carga assets, pero el jar del mod los
 * lleva dentro y los dos lados leen el MISMO archivo. Consecuencia buscada: un resource pack que cambie el clip en
 * un cliente no mueve el daño del servidor (el servidor manda). PAL ignora la clave: solo lee las suyas.
 *
 * Sin bloque, o con el archivo ausente, {@link #of} devuelve vacío y cada llamante usa su comportamiento de antes
 * ({@code anim_ticks} o el golpe en el mismo tick).
 */
public final class AnimTimeline {

    /** Tiempos en TICKS (redondeados desde los segundos del archivo). {@code contacts} viene ordenado y nunca vacío
     *  si {@link #hasContact()}; {@code release}/{@code end} valen -1 si no se declararon. {@code lengthTicks} es la
     *  duración del clip, para validar que los tiempos caen dentro. */
    public record Ticks(int[] contacts, int release, int end, int lengthTicks) {
        public boolean hasContact() { return contacts.length > 0; }
        public int contact() { return contacts.length > 0 ? contacts[0] : -1; }
        /** Momento en que sale lo lanzado: {@code release}, o el contacto si no hay. */
        public int releaseOrContact() { return release >= 0 ? release : contact(); }
    }

    private AnimTimeline() {}

    private static final String ROOT = "/assets/" + Zenkai.MOD_ID + "/player_animations/";
    private static final Map<String, Optional<Ticks>> CACHE = new ConcurrentHashMap<>();

    /** Tiempos del clip {@code player_animations/<file>.animation.json} (sin extensión), o vacío. */
    public static Optional<Ticks> of(String file) {
        return CACHE.computeIfAbsent(file, AnimTimeline::load);
    }

    /** Clip de una técnica física: el mismo nombre que arma ZenkaiPalAnimations ({@code phys_<enum>}). */
    public static Optional<Ticks> of(PhysicalTechnique t) {
        return of("phys_" + t.name().toLowerCase(Locale.ROOT));
    }

    private static final Map<String, Integer> LENGTHS = new ConcurrentHashMap<>();

    /**
     * Duración en ticks de la animación {@code animKey} dentro de {@code player_animations/<file>.animation.json}, o -1. Para
     * clips sin {@code zenkai_timeline} (los de ki): la carga de ki de los NPC necesita saber cuánto dura el clip de carga del
     * jugador para no soltar antes de llegar al bucle de mantener (2026-11-29).
     */
    public static int lengthTicks(String file, String animKey) {
        return LENGTHS.computeIfAbsent(file + "#" + animKey, k -> {
            try (InputStream in = AnimTimeline.class.getResourceAsStream(ROOT + file + ".animation.json")) {
                if (in == null) return -1;
                JsonObject anims = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonObject("animations");
                if (anims == null || !anims.has(animKey)) return -1;
                JsonObject anim = anims.getAsJsonObject(animKey);
                return anim.has("animation_length") ? toTicks(anim.get("animation_length").getAsDouble()) : -1;
            } catch (Exception ex) {
                return -1;
            }
        });
    }

    /** Para gametests y para recargar tras regenerar clips en un run de desarrollo. */
    public static void clearCache() { CACHE.clear(); LENGTHS.clear(); }

    private static Optional<Ticks> load(String file) {
        String path = ROOT + file + ".animation.json";
        try (InputStream in = AnimTimeline.class.getResourceAsStream(path)) {
            if (in == null) return Optional.empty();
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject anims = root.getAsJsonObject("animations");
            if (anims == null) return Optional.empty();
            for (Map.Entry<String, JsonElement> e : anims.entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject anim = e.getValue().getAsJsonObject();
                if (!anim.has("zenkai_timeline")) continue;
                return Optional.of(parse(anim, anim.getAsJsonObject("zenkai_timeline")));
            }
            return Optional.empty();
        } catch (Exception ex) {
            // Un bloque mal escrito no puede tumbar el combate: se avisa y el clip queda sin tiempos (comportamiento
            // de antes). El gametest de cronología es el que lo caza en el build.
            Zenkai.LOGGER.warn("[Zenkai] zenkai_timeline ilegible en {}: {}", path, ex.toString());
            return Optional.empty();
        }
    }

    private static Ticks parse(JsonObject anim, JsonObject tl) {
        int length = anim.has("animation_length") ? toTicks(anim.get("animation_length").getAsDouble()) : -1;
        int[] contacts;
        JsonElement c = tl.get("contact");
        if (c == null) {
            contacts = new int[0];
        } else if (c.isJsonArray()) {
            JsonArray arr = c.getAsJsonArray();
            contacts = new int[arr.size()];
            for (int i = 0; i < arr.size(); i++) contacts[i] = toTicks(arr.get(i).getAsDouble());
            Arrays.sort(contacts);
        } else {
            contacts = new int[]{toTicks(c.getAsDouble())};
        }
        int release = tl.has("release") ? toTicks(tl.get("release").getAsDouble()) : -1;
        int end = tl.has("end") ? toTicks(tl.get("end").getAsDouble()) : -1;
        return new Ticks(contacts, release, end, length);
    }

    /** Segundos del archivo a ticks del juego. */
    public static int toTicks(double seconds) {
        return (int) Math.round(seconds * 20.0);
    }
}
