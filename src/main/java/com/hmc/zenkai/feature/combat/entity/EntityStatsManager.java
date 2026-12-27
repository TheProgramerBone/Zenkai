package com.hmc.zenkai.feature.combat.entity;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.hmc.zenkai.feature.datareport.DataLoadReport;
import net.minecraft.network.chat.Component;

/**
 * Carga los planos de stats de entidad desde datapack (data/&lt;ns&gt;/zenkai_entities/*.json)
 * y los guarda por EntityType id. Se auto-registra como reload listener (recarga con /reload).
 * FASE 1: solo carga y almacena. Nadie los consume aún (eso es Fase 2: spawn + attachment).
 * Acceso: {@link #get(ResourceLocation)} con el id del EntityType (p. ej. zenkai:saibaman).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class EntityStatsManager {
    private EntityStatsManager() {}

    private static final Logger LOGGER = LoggerFactory.getLogger("Zenkai-EntityStats");

    /** Fuente en el informe de errores de datos (P8.3). */

    private static final String SRC = "zenkai_entities";
    private static final String FOLDER = "zenkai_entities";

    /** entityType id -> definición. Inmutable tras cada recarga. */
    private static volatile Map<ResourceLocation, EntityStatDef> DEFS = Map.of();

    public static EntityStatDef get(ResourceLocation entityTypeId) {
        return DEFS.get(entityTypeId);
    }

    /** Vuelo de combate por NPC ({@code moveset.air_combat}); fuera del record EntityStatDef para no tocar su aridad ni sus
     *  constructores. Se rellena en prepare() (fuera del hilo principal) y se publica en apply(). */
    private static volatile Map<ResourceLocation, AirCombatParams> AIR = Map.of();
    private static final Map<ResourceLocation, AirCombatParams> PENDING_AIR = new java.util.concurrent.ConcurrentHashMap<>();

    /** Carácter del vuelo de combate de una entidad ({@link AirCombatParams#DEFAULT} si su ficha no lo declara). */
    public static AirCombatParams airCombat(ResourceLocation entityTypeId) {
        return AIR.getOrDefault(entityTypeId, AirCombatParams.DEFAULT);
    }

    /** Voladores DE COMBATE ({@code moveset.combat_flight}): andan, despegan cuando su objetivo está en el aire y aterrizan al
     *  acabar (Saibaman, guerrero namekiano). Distinto de {@code can_fly}, que vuela siempre (ángel, Sombra). Mismo motivo que
     *  AIR para vivir fuera del record. */
    private static volatile java.util.Set<ResourceLocation> COMBAT_FLYERS = java.util.Set.of();
    private static final java.util.Set<ResourceLocation> PENDING_COMBAT_FLYERS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Rasgos de combate ({@link NpcTraitDef}: ki infuse, parry, regenerar, autodetonarse). */
    private static volatile Map<ResourceLocation, NpcTraitDef> TRAITS = Map.of();
    private static final Map<ResourceLocation, NpcTraitDef> PENDING_TRAITS = new java.util.concurrent.ConcurrentHashMap<>();

    private static volatile Map<ResourceLocation, com.hmc.zenkai.feature.combat.KiResistance> KI_RESISTANCE = Map.of();
    private static final Map<ResourceLocation, com.hmc.zenkai.feature.combat.KiResistance> PENDING_KI_RESISTANCE =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** PL que marca quien esconde su poder ({@code hidden_power_level}) hasta su primera transformación; 0 = no lo esconde. */
    private static volatile Map<ResourceLocation, Long> HIDDEN_PL = Map.of();
    private static final Map<ResourceLocation, Long> PENDING_HIDDEN_PL = new java.util.concurrent.ConcurrentHashMap<>();

    public static long hiddenPowerLevel(ResourceLocation entityTypeId) {
        return HIDDEN_PL.getOrDefault(entityTypeId, 0L);
    }

    /** La que declara su ficha, o null si no declara ninguna. */
    @org.jetbrains.annotations.Nullable
    public static com.hmc.zenkai.feature.combat.KiResistance kiResistance(ResourceLocation entityTypeId) {
        return KI_RESISTANCE.get(entityTypeId);
    }

    public static NpcTraitDef traits(ResourceLocation entityTypeId) {
        return TRAITS.getOrDefault(entityTypeId, NpcTraitDef.NONE);
    }

    public static boolean combatFlight(ResourceLocation entityTypeId) {
        return COMBAT_FLYERS.contains(entityTypeId);
    }

    public static boolean has(ResourceLocation entityTypeId) {
        return DEFS.containsKey(entityTypeId);
    }

    public static Map<ResourceLocation, EntityStatDef> all() {
        return DEFS;
    }

    // ── Registro del reload listener (game bus) ──────────────────────────────
    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new Loader());
    }

    // ── Listener: prepara (off-thread) y aplica (main thread) ────────────────
    private static final class Loader extends SimplePreparableReloadListener<Map<ResourceLocation, EntityStatDef>> {

        @Override
        protected @NotNull Map<ResourceLocation, EntityStatDef> prepare(ResourceManager rm, @NotNull ProfilerFiller profiler) {
            DataLoadReport.begin(SRC);
            Map<ResourceLocation, EntityStatDef> out = new HashMap<>();
            PENDING_AIR.clear();
            PENDING_COMBAT_FLYERS.clear();
            PENDING_TRAITS.clear();
            PENDING_KI_RESISTANCE.clear();
            PENDING_HIDDEN_PL.clear();
            var found = rm.listResources(FOLDER, loc -> loc.getPath().endsWith(".json"));
            for (var entry : found.entrySet()) {
                ResourceLocation file = entry.getKey();
                Resource resource = entry.getValue();
                DataLoadReport.at(file);
                try (BufferedReader reader = resource.openAsReader()) {
                    JsonElement root = JsonParser.parseReader(reader);
                    EntityStatDef def = parse(root.getAsJsonObject());
                    out.put(def.entity(), def);
                } catch (Exception ex) {
                    DataLoadReport.fail(LOGGER, SRC, file, resource.sourcePackId(), ex);
                }
            }
            return out;
        }

        @Override
        protected void apply(Map<ResourceLocation, EntityStatDef> object, ResourceManager rm, ProfilerFiller profiler) {
            DEFS = Map.copyOf(object);
            AIR = Map.copyOf(PENDING_AIR);
            COMBAT_FLYERS = java.util.Set.copyOf(PENDING_COMBAT_FLYERS);
            TRAITS = Map.copyOf(PENDING_TRAITS);
            KI_RESISTANCE = Map.copyOf(PENDING_KI_RESISTANCE);
            HIDDEN_PL = Map.copyOf(PENDING_HIDDEN_PL);
            LOGGER.info("[Zenkai] Stats de entidad cargados: {} definición(es).", DEFS.size());
        }
    }

    // ── Parseo JSON -> EntityStatDef ─────────────────────────────────────────
    private static EntityStatDef parse(JsonObject o) {
        ResourceLocation entity = ResourceLocation.parse(o.get("entity").getAsString());
        long powerLevel = o.get("power_level").getAsLong();
        boolean displayOnly = o.has("display_only") && o.get("display_only").getAsBoolean();
        String archetype = o.has("archetype") ? o.get("archetype").getAsString() : "balanced";
        Integer alignment = o.has("alignment")
                ? Mth.clamp(o.get("alignment").getAsInt(), -100, 100)
                : null;

        EnumMap<ZenkaiAttributes, EntityStatDef.AttrOverride> attrOv = new EnumMap<>(ZenkaiAttributes.class);
        double bodyMult = 1.0, kiMult = 1.0;

        if (o.has("overrides") && o.get("overrides").isJsonObject()) {
            JsonObject ov = o.getAsJsonObject("overrides");
            if (ov.has("body_mult")) bodyMult = ov.get("body_mult").getAsDouble();
            if (ov.has("ki_mult"))   kiMult   = ov.get("ki_mult").getAsDouble();

            if (ov.has("attributes") && ov.get("attributes").isJsonObject()) {
                JsonObject attrs = ov.getAsJsonObject("attributes");
                for (var e : attrs.entrySet()) {
                    ZenkaiAttributes key;
                    try {
                        key = ZenkaiAttributes.fromString(e.getKey());
                    } catch (Exception ex) {
                        DataLoadReport.warn(LOGGER, SRC, null, Component.translatable("datareport.zenkai.unknown_value", "overrides.attributes", e.getKey()));
                        continue;
                    }
                    attrOv.put(key, parseOverride(e.getValue().getAsString()));
                }
            }
        }

        if (o.has("ki_resistance") && o.get("ki_resistance").isJsonObject()) {
            PENDING_KI_RESISTANCE.put(entity, com.hmc.zenkai.feature.combat.KiResistance.parse(o.getAsJsonObject("ki_resistance")));
        }

        if (o.has("hidden_power_level")) PENDING_HIDDEN_PL.put(entity, Math.max(1L, o.get("hidden_power_level").getAsLong()));

        // moveset
        List<EntityKiAttack> kiAttacks = new ArrayList<>();
        List<EntityPhysicalAttack> physicalAttacks = new ArrayList<>();
        boolean melee = true;
        boolean canFly = false;
        boolean canBlock = false;
        if (o.has("moveset") && o.get("moveset").isJsonObject()) {
            JsonObject ms = o.getAsJsonObject("moveset");
            if (ms.has("melee")) melee = ms.get("melee").getAsBoolean();
            if (ms.has("can_fly")) canFly = ms.get("can_fly").getAsBoolean();
            if (ms.has("can_block")) canBlock = ms.get("can_block").getAsBoolean();
            if (ms.has("combat_flight") && ms.get("combat_flight").getAsBoolean()) PENDING_COMBAT_FLYERS.add(entity);
            NpcTraitDef traits = NpcTraitDef.parse(ms);
            if (traits != null) PENDING_TRAITS.put(entity, traits);
            if (ms.has("air_combat") && ms.get("air_combat").isJsonObject()) {
                JsonObject ac = ms.getAsJsonObject("air_combat");
                AirCombatParams d = AirCombatParams.DEFAULT;
                PENDING_AIR.put(entity, new AirCombatParams(
                        ac.has("orbit_radius") ? ac.get("orbit_radius").getAsDouble() : d.orbitRadius(),
                        ac.has("aggression") ? ac.get("aggression").getAsDouble() : d.aggression(),
                        ac.has("combo_hits") ? ac.get("combo_hits").getAsInt() : d.comboHits(),
                        ac.has("ki_preference") ? ac.get("ki_preference").getAsDouble() : d.kiPreference(),
                        ac.has("speed") ? ac.get("speed").getAsDouble() : d.speed()).clamped());
            }
            if (ms.has("ki_attacks") && ms.get("ki_attacks").isJsonArray()) {
                for (JsonElement el : ms.getAsJsonArray("ki_attacks")) {
                    if (!el.isJsonObject()) continue;
                    EntityKiAttack atk = parseKiAttack(el.getAsJsonObject(), entity);
                    if (atk != null && atk.valid()) kiAttacks.add(atk);
                }
            }
            if (ms.has("physical_attacks") && ms.get("physical_attacks").isJsonArray()) {
                for (JsonElement el : ms.getAsJsonArray("physical_attacks")) {
                    if (!el.isJsonObject()) continue;
                    EntityPhysicalAttack atk = parsePhysicalAttack(el.getAsJsonObject(), entity);
                    if (atk != null && atk.valid()) physicalAttacks.add(atk);
                }
            }
        }

        // rewards
        String rewardTp = "auto";
        if (o.has("rewards") && o.get("rewards").isJsonObject()) {
            JsonObject rw = o.getAsJsonObject("rewards");
            if (rw.has("tp")) rewardTp = rw.get("tp").getAsString();
        }

        // "transformations" (lista) o el "transformation" (objeto) de la primera versión.
        List<EntityTransformation> transformations = new ArrayList<>();
        JsonElement tf = o.has("transformations") ? o.get("transformations") : o.get("transformation");
        if (tf != null) {
            List<JsonObject> raw = new ArrayList<>();
            if (tf.isJsonArray()) {
                for (JsonElement el : tf.getAsJsonArray()) if (el.isJsonObject()) raw.add(el.getAsJsonObject());
            } else if (tf.isJsonObject()) {
                raw.add(tf.getAsJsonObject());
            }
            for (JsonObject t : raw) {
                EntityTransformation parsed = new EntityTransformation(
                        t.has("at_health_pct") ? t.get("at_health_pct").getAsDouble() : 50.0,
                        t.has("power_mult") ? t.get("power_mult").getAsDouble() : 1.5,
                        t.has("duration_ticks") ? t.get("duration_ticks").getAsInt()
                                : EntityTransformation.DEFAULT_DURATION_TICKS,
                        t.has("heal_pct") ? t.get("heal_pct").getAsDouble() : 0.0);
                if (parsed.valid()) transformations.add(parsed);
                else LOGGER.warn("[Zenkai] fase de transformación inválida en {} (at_health_pct 0..100, power_mult >= 1, heal_pct 0..100)", entity);
            }
            // Se dispararán en el orden de la lista: umbral de mayor a menor.
            transformations.sort(java.util.Comparator.comparingDouble(EntityTransformation::atHealthPct).reversed());
        }

        return new EntityStatDef(entity, powerLevel, displayOnly, archetype, alignment,
                attrOv, bodyMult, kiMult, kiAttacks, melee, rewardTp, physicalAttacks, canFly, canBlock,
                List.copyOf(transformations));
    }

    /** "+20%" / "-10%" -> relativo; "250" -> absoluto. */
    private static EntityStatDef.AttrOverride parseOverride(String raw) {
        String s = raw.trim();
        if (s.endsWith("%")) {
            double v = Double.parseDouble(s.substring(0, s.length() - 1).replace("+", "").trim());
            return new EntityStatDef.AttrOverride(true, v);
        }
        return new EntityStatDef.AttrOverride(false, Double.parseDouble(s.replace("+", "").trim()));
    }

    /** Una entrada de ki_attacks del JSON. null si el tipo no existe (se descarta con aviso). */
    private static EntityKiAttack parseKiAttack(JsonObject a, ResourceLocation entity) {
        String typeName = a.has("type") ? a.get("type").getAsString() : "";
        KiTechniqueType type = KiTechniqueType.byName(typeName.toUpperCase(java.util.Locale.ROOT));
        if (type == null) {
            DataLoadReport.warn(LOGGER, SRC, null, Component.translatable("datareport.zenkai.unknown_value", "ki_attacks", typeName));
            return null;
        }
        int size = a.has("size") ? a.get("size").getAsInt() : 1;
        int rgb = a.has("rgb")
                ? Integer.decode(a.get("rgb").getAsString()) & 0xFFFFFF
                : type.defaultRgb();
        // P3.3 (2026-11-29): con "tier", lo que no venga escrito sale del tier (-1 / NaN); sin tier, los valores de siempre.
        NpcTier tier = parseTier(a, entity);
        SkillRole role = parseRole(a, entity);
        int cooldown = a.has("cooldown") ? a.get("cooldown").getAsInt() : (tier != null ? -1 : 60);
        double range = a.has("range") ? a.get("range").getAsDouble() : 16.0;
        double dmgMult = a.has("damage_mult") ? a.get("damage_mult").getAsDouble() : (tier != null ? Double.NaN : 1.0);
        // Opcionales (2026-11-28): clip de ki del jugador que reproduce (1..9) y de dónde sale la técnica.
        int animSet = a.has("anim_set") ? a.get("anim_set").getAsInt() : 0;
        com.hmc.zenkai.feature.technique.TechniquePosition position = null;
        if (a.has("position")) {
            String pos = a.get("position").getAsString();
            position = com.hmc.zenkai.feature.technique.TechniquePosition.byName(pos);
            if (position == null) LOGGER.warn("[Zenkai] Posición de ki '{}' desconocida en {} (se usa la de la animación)", pos, entity);
        }
        int chargeTicks = a.has("charge_ticks") ? Math.max(0, a.get("charge_ticks").getAsInt()) : 0;
        return new EntityKiAttack(type, size, rgb, cooldown, range, dmgMult, animSet, position, chargeTicks, tier, role);
    }

    /** Una entrada de physical_attacks del JSON. null si el tipo no existe (se descarta con aviso). */
    private static EntityPhysicalAttack parsePhysicalAttack(JsonObject a, ResourceLocation entity) {
        String typeName = a.has("type") ? a.get("type").getAsString() : "";
        PhysicalTechnique type = PhysicalTechnique.byName(typeName);
        if (type == null) {
            DataLoadReport.warn(LOGGER, SRC, null, Component.translatable("datareport.zenkai.unknown_value", "physical_attacks", typeName));
            return null;
        }
        NpcTier tier = parseTier(a, entity);
        SkillRole role = parseRole(a, entity);
        int cooldown = a.has("cooldown") ? a.get("cooldown").getAsInt() : (tier != null ? -1 : 60);
        double range = a.has("range") ? a.get("range").getAsDouble() : 3.0;
        double dmgMult = a.has("damage_mult") ? a.get("damage_mult").getAsDouble() : (tier != null ? Double.NaN : 1.0);
        boolean launch = a.has("launch") && a.get("launch").getAsBoolean();
        return new EntityPhysicalAttack(type, cooldown, range, dmgMult, tier, role, launch);
    }

    private static NpcTier parseTier(JsonObject a, ResourceLocation entity) {
        if (!a.has("tier")) return null;
        NpcTier t = NpcTier.byName(a.get("tier").getAsString());
        if (t == null) LOGGER.warn("[Zenkai] Tier '{}' desconocido en {} (weak/medium/strong); se ignora", a.get("tier"), entity);
        return t;
    }

    private static SkillRole parseRole(JsonObject a, ResourceLocation entity) {
        if (!a.has("role")) return null;
        SkillRole r = SkillRole.byName(a.get("role").getAsString());
        if (r == null) LOGGER.warn("[Zenkai] Rol '{}' desconocido en {}; se usa el de la técnica", a.get("role"), entity);
        return r;
    }
}