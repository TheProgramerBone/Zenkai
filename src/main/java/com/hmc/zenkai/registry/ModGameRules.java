package com.hmc.zenkai.registry;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;

/**
 * Gamerules del mod. Cada una en true por defecto — el mod funciona completo
 * sin tocar nada. Los admins pueden desactivar partes con /gamerule.
 */
public final class ModGameRules {

    private ModGameRules() {}

    // ── Claves ───────────────────────────────────────────────────────────────

    /** Si false, el servidor rechaza el packet de elección de raza. */
    public static final GameRules.Key<GameRules.BooleanValue> ALLOW_RACE_SELECTION =
            GameRules.register("zenkai_allowRaceSelection", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    /** Si false, CombatZenkaiHooks no se activa aunque el jugador tenga raza. */
    public static final GameRules.Key<GameRules.BooleanValue> ENABLE_RACE_BOOSTS =
            GameRules.register("zenkai_enableRaceBoosts", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    /** Si false, los Ki Blasts no aplican daño al impactar. */
    public static final GameRules.Key<GameRules.BooleanValue> ENABLE_KI_DAMAGE =
            GameRules.register("zenkai_enableKiDamage", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    /** Si false, el bloque de las 7 esferas no invoca a Shenlong. */
    public static final GameRules.Key<GameRules.BooleanValue> ENABLE_SHENLONG_SUMMON =
            GameRules.register("zenkai_enableSummon", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));
    
    public static final GameRules.Key<GameRules.BooleanValue> ENABLE_OTHERWORLD =
            GameRules.register("zenkai_enableOtherworld", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    public static final GameRules.Key<GameRules.BooleanValue> ENABLE_STRUCTURE_PROTECTION =
            GameRules.register("zenkai_enableStructureProtection", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    public static final GameRules.Key<GameRules.BooleanValue> KEEP_STRUCTURE_NPCS =
            GameRules.register("zenkai_keepStructureNpcs", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    /** Si false, una cámara de contención de ki que explota por sobrecarga no rompe bloques
     *  (sigue dañando). Interruptor de funcionalidad; la potencia va en ServerConfig. */
    public static final GameRules.Key<GameRules.BooleanValue> KI_OVERLOAD_GRIEFING =
            GameRules.register("zenkai_kiOverloadGriefing", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    /** Si false, las técnicas explosivas no rompen bloques (solo daño/partículas). */
    public static final GameRules.Key<GameRules.BooleanValue> ENABLE_KI_GRIEFING =
            GameRules.register("zenkai_enableKiGriefing", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    /**
     * Si false NO hay cuerpos de jugador: los objetos y la XP quedan como en vanilla (o en manos de un mod de tumbas). Excepción:
     * con la muerte permanente encendida (ServerConfig permadeath.enabled) los cuerpos se crean igual, porque sus salidas (el deseo
     * que reabsorbe el cuerpo, la visita de Uranai Baba) los necesitan; entonces qué guardan lo decide permadeath.body_items_mode.
     */
    public static final GameRules.Key<GameRules.BooleanValue> ENABLE_PLAYER_BODIES =
            GameRules.register("zenkai_enablePlayerBodies", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    /** Si false, la cámara de gravedad no drena vida a quien lleva más del doble de lo que
     *  aguanta (sigue frenando y dando TP). El drenaje nunca mata: se para en 1. */
    public static final GameRules.Key<GameRules.BooleanValue> GRAVITY_DAMAGE =
            GameRules.register("zenkai_gravityDamage", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    /**
     * Si false, los comandos que borran (personaje, mascotas, cuerpos, estructura forzada, árbol) se ejecutan SIN el botón
     * «[Confirmar]» de {@code ConfirmCommands}. Para pruebas y servidores con bloques de comandos, donde nadie puede pulsar el
     * botón (pedido del usuario, 2026-11-29). Encendida por defecto: en una partida normal la confirmación protege de un error.
     */
    public static final GameRules.Key<GameRules.BooleanValue> CONFIRM_DESTRUCTIVE_COMMANDS =
            GameRules.register("zenkai_confirmDestructiveCommands", GameRules.Category.MISC,
                    GameRules.BooleanValue.create(true));

    // ── Init ─────────────────────────────────────────────────────────────────
    public static void init() {
        // Fuerza la carga estática de las claves antes de arrancar el servidor.
    }

    // ── Helpers de lectura ────────────────────────────────────────────────────

    public static boolean allowRaceSelection(MinecraftServer server) {
        return server.getGameRules().getBoolean(ALLOW_RACE_SELECTION);
    }

    public static boolean enableRaceBoosts(MinecraftServer server) {
        return server.getGameRules().getBoolean(ENABLE_RACE_BOOSTS);
    }

    public static boolean enableKiDamage(MinecraftServer server) {
        return server.getGameRules().getBoolean(ENABLE_KI_DAMAGE);
    }

    public static boolean enableShenlongSummon(MinecraftServer server) {
        return server.getGameRules().getBoolean(ENABLE_SHENLONG_SUMMON);
    }

    public static boolean enableOtherworld(MinecraftServer server) {
        return server.getGameRules().getBoolean(ENABLE_OTHERWORLD);
    }

    public static boolean enableStructureProtection(MinecraftServer server) {
        return !server.getGameRules().getBoolean(ENABLE_STRUCTURE_PROTECTION);
    }

    public static boolean keepStructureNpcs(MinecraftServer server) {
        return !server.getGameRules().getBoolean(KEEP_STRUCTURE_NPCS);
    }

    /** ¿La explosión de una cámara de contención sobrecargada rompe bloques? El daño es aparte. */
    public static boolean kiOverloadGriefing(MinecraftServer server) {
        return server.getGameRules().getBoolean(KI_OVERLOAD_GRIEFING);
    }

    /** ¿La cámara de gravedad drena vida pasado el doble de la capacidad? */
    public static boolean gravityDamage(MinecraftServer server) {
        return server.getGameRules().getBoolean(GRAVITY_DAMAGE);
    }

    public static boolean enableKiGriefing(MinecraftServer server) {
        return server.getGameRules().getBoolean(ENABLE_KI_GRIEFING);
    }
}