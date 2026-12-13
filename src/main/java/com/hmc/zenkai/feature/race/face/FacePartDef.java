package com.hmc.zenkai.feature.race.face;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hmc.zenkai.feature.Race;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Un rasgo facial del catálogo (ojos, cejas, nariz, boca). Definido en datapack
 * (data/&lt;ns&gt;/zenkai_face_parts/&lt;categoría&gt;/&lt;nombre&gt;.json) y sincronizado al cliente.
 *
 * El id es &lt;ns&gt;:&lt;categoría&gt;/&lt;nombre&gt; y es la ÚNICA identidad del rasgo: lo que se guarda
 * en el jugador, lo que viaja por red y lo que usan las reglas por raza. Ni la posición en una
 * lista ni el nombre del PNG significan nada (antes eyeIndex=3 era "el 3er eyes_N.png que
 * encuentre cada cliente": borrar un PNG cambiaba la cara de cualquier jugador guardado, y un
 * resource pack hacía que el mismo número fuera distinto en cada cliente).
 *
 * @param races      razas que pueden elegirlo (el JSON sin "races" = cualquiera)
 * @param defaultFor razas para las que es la opción inicial al reconciliar
 * @param layers     capas en orden de pintado (la última queda encima), ver {@link FaceLayer}
 * @param variants   capas de EXPRESIÓN (2026-11-01): para cada expresión ({@code blink}, {@code hurt}, {@code tired},
 *                   {@code charge}, {@code dead}, {@code stun}, {@code strain}, {@code shout}; ver FaceExpression) las capas con que se dibuja ESTE rasgo en lugar de las normales
 *                   (p. ej. un ojo con su {@code blink.png}). Sin variante, {@code FaceExpression} usa un rasgo
 *                   genérico (ojo cerrado, ojos apretados, boca de grito...). Mismas reglas de capas que {@link #layers}.
 * @param raceLayers capas ALTERNATIVAS por raza: el mismo rasgo dibujado distinto en una raza
 *                   (mismo id y nombre: el jugador no pierde su elección al cambiar de raza ni
 *                   ve duplicados en la lista). Raza ausente = {@link #layers}. Como cualquier
 *                   capa, se pintan en la cara CANÓNICA (16,16)-(31,31): DÓNDE cae la cara en
 *                   cada modelo ya no se resuelve aquí sino en {@link FaceRegions} (desde el
 *                   2026-10-01; antes la boca arcosiana era un PNG aparte movido a (16,48)).
 */
public record FacePartDef(ResourceLocation id, FaceCategory category, int sort,
                          Set<Race> races, Set<Race> defaultFor, List<FaceLayer> layers,
                          Map<Race, List<FaceLayer>> raceLayers, Map<String, List<FaceLayer>> variants) {

    /** Constructor sin variantes (rasgos de siempre). */
    public FacePartDef(ResourceLocation id, FaceCategory category, int sort, Set<Race> races, Set<Race> defaultFor,
                       List<FaceLayer> layers, Map<Race, List<FaceLayer>> raceLayers) {
        this(id, category, sort, races, defaultFor, layers, raceLayers, Map.of());
    }

    /** Capas de la expresión {@code key} de este rasgo, o null si no trae variante propia. */
    public List<FaceLayer> variant(String key) {
        return variants.get(key);
    }

    /** Capas con las que se dibuja este rasgo en esta raza. */
    public List<FaceLayer> layersFor(Race race) {
        return raceLayers.getOrDefault(race, layers);
    }

    /** Cada capa es una pasada de render por jugador: tope para que un JSON no dispare el coste. */
    public static final int MAX_LAYERS = 8;

    /** Una ceja (categoría EYEBROWS) nunca es elegible en una raza sin cejas (RaceFaceTraits). */
    public boolean allows(Race race) {
        if (category == FaceCategory.EYEBROWS && !RaceFaceTraits.hasEyebrows(race)) return false;
        return races.contains(race);
    }

    public boolean isDefaultFor(Race race) {
        return defaultFor.contains(race);
    }

    /** face_part.&lt;ns&gt;.&lt;categoría&gt;.&lt;nombre&gt; — un addon trae sus propias traducciones. */
    public String translationKey() {
        return "face_part." + id.getNamespace() + "." + id.getPath().replace('/', '.');
    }

    /** Nombre para la GUI. Sin traducción, el nombre del archivo en vez de la clave cruda. */
    public Component displayName() {
        String path = id.getPath();
        String fallback = path.substring(path.lastIndexOf('/') + 1).replace('_', ' ');
        return Component.translatableWithFallback(translationKey(), fallback);
    }

    // ── JSON ─────────────────────────────────────────────────────────────────

    /**
     * Lee la definición. Formato:
     * <pre>
     * "layers": [ {"texture": "ns:textures/....png", "color": "none|skin|eye|eye_left|eye_right|hair|#RRGGBB",
     *              "eyebrow": true (opcional: ceja, oculta en razas sin cejas)}, ... ]
     *   o el atajo de una sola capa:  "texture": "ns:textures/....png"  (color = el de la categoría)
     * "sort", "races", "exclude_races", "default_for"  — ver FaceCatalogManager
     * </pre>
     * Lanza excepción si el JSON no es válido (el cargador la registra y salta el archivo).
     */
    public static FacePartDef parse(ResourceLocation id, FaceCategory category, JsonObject o,
                                    Consumer<Component> warn) {
        Set<Race> races = readRaceList(o, "races", true, warn);
        races.removeAll(readRaceList(o, "exclude_races", false, warn));
        Set<Race> defaultFor = readRaceList(o, "default_for", false, warn);

        List<FaceLayer> layers;
        if (o.has("layers")) {
            layers = readLayers(GsonHelper.getAsJsonArray(o, "layers"), category, id, warn);
        } else if (o.has("texture")) {
            layers = List.of(new FaceLayer(ResourceLocation.parse(GsonHelper.getAsString(o, "texture")),
                    category.defaultColor(), 0));
        } else {
            layers = List.of();
        }
        if (layers.isEmpty()) throw new IllegalArgumentException("sin \"layers\" ni \"texture\"");

        // "race_layers": {"<raza>": [ ...capas... ]} — ver el javadoc del record.
        Map<Race, List<FaceLayer>> raceLayers = new EnumMap<>(Race.class);
        if (o.has("race_layers")) {
            JsonObject rl = GsonHelper.getAsJsonObject(o, "race_layers");
            for (String key : rl.keySet()) {
                Race race;
                try {
                    race = Race.valueOf(key.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    warn.accept(Component.translatable("datareport.zenkai.unknown_race_in", key, "race_layers"));
                    continue;
                }
                List<FaceLayer> alt = readLayers(GsonHelper.getAsJsonArray(rl, key), category, id, warn);
                if (alt.isEmpty()) throw new IllegalArgumentException("race_layers." + key + " vacío");
                raceLayers.put(race, alt);
            }
        }
        // "variants": {"blink": [ ...capas... ], "hurt": [...]} — ver el javadoc del record.
        Map<String, List<FaceLayer>> variants = new java.util.LinkedHashMap<>();
        if (o.has("variants")) {
            JsonObject vo = GsonHelper.getAsJsonObject(o, "variants");
            for (String key : vo.keySet()) {
                List<FaceLayer> v = readLayers(GsonHelper.getAsJsonArray(vo, key), category, id, warn);
                if (!v.isEmpty()) variants.put(key, v);
            }
        }
        return new FacePartDef(id, category, GsonHelper.getAsInt(o, "sort", 1000),
                races, defaultFor, layers, Map.copyOf(raceLayers), Map.copyOf(variants));
    }

    private static List<FaceLayer> readLayers(JsonArray arr, FaceCategory category, ResourceLocation id,
                                              Consumer<Component> warn) {
        List<FaceLayer> layers = new ArrayList<>();
        for (JsonElement el : arr) {
            JsonObject l = el.getAsJsonObject();
            ResourceLocation tex = ResourceLocation.parse(GsonHelper.getAsString(l, "texture"));
            layers.add(FaceLayer.Color.parse(tex, GsonHelper.getAsString(l, "color", null),
                    category.defaultColor()).withEyebrow(GsonHelper.getAsBoolean(l, "eyebrow", false)));
        }
        if (layers.size() > MAX_LAYERS) {
            warn.accept(Component.translatable("datareport.zenkai.layers_cut", id.toString(), layers.size(), MAX_LAYERS));
            layers = layers.subList(0, MAX_LAYERS);
        }
        return List.copyOf(layers);
    }

    private static Set<Race> readRaceList(JsonObject o, String key, boolean absentMeansAll,
                                          Consumer<Component> warn) {
        if (!o.has(key)) return absentMeansAll ? EnumSet.allOf(Race.class) : EnumSet.noneOf(Race.class);
        EnumSet<Race> out = EnumSet.noneOf(Race.class);
        JsonArray arr = GsonHelper.getAsJsonArray(o, key);
        for (var el : arr) {
            String s = el.getAsString().toUpperCase(Locale.ROOT);
            try {
                out.add(Race.valueOf(s));
            } catch (IllegalArgumentException e) {
                warn.accept(Component.translatable("datareport.zenkai.unknown_race_in", s, key));
            }
        }
        return out;
    }

    // ── Red ──────────────────────────────────────────────────────────────────

    public static final StreamCodec<FriendlyByteBuf, FacePartDef> STREAM_CODEC =
            StreamCodec.of(FacePartDef::write, FacePartDef::read);

    private static final StreamCodec<FriendlyByteBuf, List<FaceLayer>> LAYERS_CODEC =
            FaceLayer.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_LAYERS));

    private static void write(FriendlyByteBuf buf, FacePartDef d) {
        buf.writeResourceLocation(d.id);
        buf.writeEnum(d.category);
        buf.writeVarInt(d.sort);
        writeRaces(buf, d.races);
        writeRaces(buf, d.defaultFor);
        LAYERS_CODEC.encode(buf, d.layers);
        buf.writeVarInt(d.raceLayers.size());
        for (var e : d.raceLayers.entrySet()) {
            buf.writeEnum(e.getKey());
            LAYERS_CODEC.encode(buf, e.getValue());
        }
        buf.writeVarInt(d.variants.size());
        for (var e : d.variants.entrySet()) {
            buf.writeUtf(e.getKey(), 32);
            LAYERS_CODEC.encode(buf, e.getValue());
        }
    }

    private static FacePartDef read(FriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        FaceCategory category = buf.readEnum(FaceCategory.class);
        int sort = buf.readVarInt();
        Set<Race> races = readRaces(buf);
        Set<Race> defaultFor = readRaces(buf);
        List<FaceLayer> layers = List.copyOf(LAYERS_CODEC.decode(buf));
        int n = buf.readVarInt();
        if (n > Race.values().length) throw new IllegalArgumentException("race_layers: " + n + " entradas");
        Map<Race, List<FaceLayer>> raceLayers = new EnumMap<>(Race.class);
        for (int i = 0; i < n; i++) {
            Race race = buf.readEnum(Race.class);
            raceLayers.put(race, List.copyOf(LAYERS_CODEC.decode(buf)));
        }
        int nv = buf.readVarInt();
        if (nv > 16) throw new IllegalArgumentException("variants: " + nv + " entradas");
        Map<String, List<FaceLayer>> variants = new java.util.LinkedHashMap<>();
        for (int i = 0; i < nv; i++) {
            String key = buf.readUtf(32);
            variants.put(key, List.copyOf(LAYERS_CODEC.decode(buf)));
        }
        return new FacePartDef(id, category, sort, races, defaultFor, layers, Map.copyOf(raceLayers), Map.copyOf(variants));
    }

    /** Bitmask por ordinal: 5 razas caben de sobra en un varint. */
    private static void writeRaces(FriendlyByteBuf buf, Set<Race> set) {
        int mask = 0;
        for (Race r : set) mask |= 1 << r.ordinal();
        buf.writeVarInt(mask);
    }

    private static Set<Race> readRaces(FriendlyByteBuf buf) {
        int mask = buf.readVarInt();
        EnumSet<Race> out = EnumSet.noneOf(Race.class);
        for (Race r : Race.values()) if ((mask & (1 << r.ordinal())) != 0) out.add(r);
        return out;
    }
}
