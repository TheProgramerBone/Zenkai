package com.hmc.zenkai.feature.technique;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Números de una técnica. Viven en datapack:
 *   data/&lt;ns&gt;/zenkai_techniques/ki/&lt;id&gt;.json
 *   data/&lt;ns&gt;/zenkai_techniques/physical/&lt;id&gt;.json
 * y se sincronizan al cliente con TechniqueSyncPacket (ver TechniqueManager).
 * El id es el nombre del enum en minúsculas. Los enums (KiTechniqueType /
 * PhysicalTechnique) siguen siendo la IDENTIDAD: nombre = clave NBT, ordinal = celda
 * del atlas de íconos, y la estela sigue codificada ahí (es visual, no balance).
 * SIN JSON = TÉCNICA DESACTIVADA: no se puede desbloquear, ni guardar, ni disparar,
 * y no aparece en las pantallas. Los getters del enum devuelven valores neutros y
 * los costes devuelven Integer.MAX_VALUE para que nada sea "asequible" por accidente.
 * Campos según kind (los que no aplican quedan a 0):
 *  - KI:       damage_mult, ki_cost_mult, charge_ticks, cooldown_ticks, speed, count,
 *              defensive, default_rgb, breaks_blocks (rompe bloques al detonar, con la gamerule
 *              zenkai_enableKiGriefing; lo llevan las técnicas firma de maestro), charges (tiros seguidos, cada uno
 *              vuelve en cooldown_ticks), clash_mode (ver ClashMode)
 *  - PHYSICAL: damage_mult, stamina_pct, cooldown_ticks, range, weapon_requirement
 *              ("" = manos vacías, "none", "sword"; ver WeaponRequirement)
 * Comunes: tp_cost (coste de desbloqueo), mind_req (MND mínimo para desbloquear), master
 *          (id de maestro; "" = desbloqueable normal, ver abajo),
 *          anim_ticks (duración del ESTADO VISUAL sincronizado; ver abajo).
 * anim_ticks NO es duración de gameplay: el daño, el coste y el cooldown no dependen de esto. Solo dice
 * cuánto se mantiene el ActionState para que los demás jugadores vean la animación completa. El TICK del
 * golpe de una física lo marca su clip ({@code zenkai_timeline.contact}, ver AnimTimeline), no este campo.
 *
 * TÉCNICA FIRMA (cimiento para "el maestro X enseña la técnica Y", ver conversación de
 * diseño): con {@code master} puesto, el tipo/técnica sigue siendo EXACTAMENTE el mismo
 * código (mismo KiTechniqueType o PhysicalTechnique, mismo KiVfxProfile, mismo proyectil) pero
 * dos cosas cambian:
 *  1) {@link KiTechniqueType#master()}/{@link PhysicalTechnique#master()} != "" bloquea el
 *     desbloqueo genérico por TP (TechniquePacket/PhysicalTechniquePacket.handleUnlock): solo
 *     se puede desbloquear delante de ESE maestro, mismo embudo (MasterManager.check) que ya
 *     usa SkillDef.master() para el nivel 1 de una habilidad con maestro.
 *  2) Para ki, el COLOR de la instancia queda fijo a {@code default_rgb} — TechniquePacket.
 *     handleSave lo fuerza igual que ya fuerza el TIPO en modo edición. El resto (nombre,
 *     tamaño, efecto, sonidos, animSet) sigue siendo elección normal del jugador.
 * Para una técnica de verdad más fuerte que las genéricas del mismo tipo (más daño, más
 * radio de explosión que cualquier size 5...) hace falta además su PROPIO KiTechniqueType/
 * PhysicalTechnique (nuevo valor de enum — el atlas de icono fijo por ordinal desapareció con
 * el campo {@code icon} de abajo, pero el ENUM en sí sigue siendo Java cerrado a propósito,
 * decisión explícita de 0.3.0) apuntando a este mismo id de maestro: el número base de ESE
 * tipo puede partir ya por encima de lo que cualquier size 1..5 del tipo genérico alcanza
 * (mismo patrón que EXPLOSION/BIG_BLAST, ver git history).
 *
 * TÉCNICA INNATA DE RAZA ({@code innate_race}, solo físicas; "" = ninguna): el id de una {@link com.hmc.zenkai.feature.Race}
 * en minúsculas ("majin"). Esa raza la TIENE desde el principio (InnateTechniques la desbloquea sola, sin TP), las demás ni la ven
 * en la lista ni pueden desbloquearla (PhysicalTechniquePacket lo vuelve a validar). Hoy: la absorción del Majin.
 *
 * RAZA REQUERIDA ({@code required_race}, solo físicas; "" = ninguna): como {@code innate_race} limita la técnica a una raza
 * (las demás ni la ven ni pueden aprenderla), pero NO la regala: se compra normal (con su {@code master} si lo tiene). Es lo que
 * usa la Luna Falsa: solo la aprende un Saiyan, y se la enseña Tori-Bot.
 *
 * FORMA de una técnica ki (0.3.0, Notas: archivo/2026-10-22-pendientes-resto-previo/verificar-y-deuda.md §2):
 * lo que antes eran 6 switch exhaustivos de {@link KiTechniqueType} ahora son datos aquí —
 * {@code travels}, {@code projectileSizeBase/Step}, {@code explosionRadiusMult}, {@code aoeFactor},
 * {@code aoeEdgeFalloff}, {@code chargeShowsRealSize}, {@code animOverride}, {@code allowedEffects}
 * — más {@code icon}, una textura propia opcional que sustituye el PNG por defecto
 * ({@code technique_ki/<id>.png}/{@code technique_physical/<id>.png}) cuando no está vacía. El ENUM sigue
 * siendo la identidad (nombre = clave NBT); estos campos son solo su FORMA, ahora editable por
 * datapack sin tocar switches Java.
 * {@code animOverride}: "" = sin imponer (el jugador elige set); si no, nombre de
 * {@link TechniqueAnimOverride} en minúsculas ("barrier"/"explosion"/"spirit_bomb").
 * {@code allowedEffects}: "" = comportamiento por defecto (todos menos FRAGMENTATION, el mismo
 * default que tenía el switch); "none" = ninguno (antes BARRIER); lista separada por comas de
 * nombres de {@link TechniqueEffect} en cualquier otro caso (antes DISK/BURST/EXPLOSION).
 */
public record TechniqueDef(String id, Kind kind, int tpCost, int mindReq, String master,
                           double damageMult, double kiCostMult, double staminaPct,
                           int chargeTicks, int cooldownTicks, double speed,
                           int count, boolean defensive, int defaultRgb, double range, int animTicks,
                           int animSet, String chargeSound, String releaseSound, String defaultRgb2,
                           boolean travels, double projectileSizeBase, double projectileSizeStep,
                           double explosionRadiusMult, double aoeFactor, double aoeEdgeFalloff,
                           boolean chargeShowsRealSize, String animOverride, String allowedEffects,
                           String icon, String weaponRequirement, boolean breaksBlocks, String innateRace,
                           String requiredRace, int charges, String clashMode, String fireMode) {

    public enum Kind {
        KI, PHYSICAL;

        /** Nombre de la subcarpeta del datapack. */
        public String folder() { return name().toLowerCase(Locale.ROOT); }

        public static Kind byFolder(String s) {
            for (Kind k : values()) if (k.folder().equals(s)) return k;
            return null;
        }
    }

    /** Largo máximo de {@code master}: es una LISTA de ids separados por coma ("roshi,goku,cell"). */
    public static final int MASTERS_MAX = 256;

    /** ¿Está {@code masterId} en la lista {@code masters} de una técnica? */
    public static boolean taughtBy(String masters, String masterId) {
        if (masters.isEmpty() || masterId == null || masterId.isEmpty()) return false;
        for (String id : masters.split(",")) if (id.equals(masterId)) return true;
        return false;
    }

    /** Nombres traducidos de los maestros de una técnica, separados por comas. */
    public static net.minecraft.network.chat.Component masterNames(String masters) {
        var out = net.minecraft.network.chat.Component.empty();
        String sep = "";
        for (String id : masters.split(",")) {
            if (id.isEmpty()) continue;
            out.append(sep).append(net.minecraft.network.chat.Component.translatable("master.zenkai." + id));
            sep = ", ";
        }
        return out;
    }

    private static volatile Map<String, TechniqueDef> REGISTRY = Map.of();

    private static String key(Kind kind, String id) { return kind.name() + "/" + id; }

    /** Reemplaza el snapshot completo (reload del server o sync al cliente). */
    public static void replaceAll(Map<String, TechniqueDef> defs) {
        Map<String, TechniqueDef> m = new LinkedHashMap<>();
        for (TechniqueDef d : defs.values()) m.put(key(d.kind(), d.id()), d);
        REGISTRY = Collections.unmodifiableMap(m);
    }

    /** null si la técnica no está definida en ningún datapack (= desactivada). */
    public static TechniqueDef get(Kind kind, String id) { return REGISTRY.get(key(kind, id)); }

    public static java.util.Collection<TechniqueDef> all() { return REGISTRY.values(); }

    // StreamCodec manual: 29 campos, muy por encima de lo que cubre composite.
    public static final StreamCodec<FriendlyByteBuf, TechniqueDef> STREAM_CODEC = StreamCodec.of(
            (buf, d) -> {
                buf.writeUtf(d.id());
                buf.writeVarInt(d.kind().ordinal());
                buf.writeVarInt(d.tpCost());
                buf.writeVarInt(d.mindReq());
                buf.writeUtf(d.master(), MASTERS_MAX);
                buf.writeDouble(d.damageMult());
                buf.writeDouble(d.kiCostMult());
                buf.writeDouble(d.staminaPct());
                buf.writeVarInt(d.chargeTicks());
                buf.writeVarInt(d.cooldownTicks());
                buf.writeDouble(d.speed());
                buf.writeVarInt(d.count());
                buf.writeBoolean(d.defensive());
                buf.writeInt(d.defaultRgb());
                buf.writeDouble(d.range());
                buf.writeVarInt(d.animTicks());
                buf.writeVarInt(d.animSet());
                buf.writeUtf(d.chargeSound(), 64);
                buf.writeUtf(d.releaseSound(), 64);
                buf.writeUtf(d.defaultRgb2(), 64);
                buf.writeBoolean(d.travels());
                buf.writeDouble(d.projectileSizeBase());
                buf.writeDouble(d.projectileSizeStep());
                buf.writeDouble(d.explosionRadiusMult());
                buf.writeDouble(d.aoeFactor());
                buf.writeDouble(d.aoeEdgeFalloff());
                buf.writeBoolean(d.chargeShowsRealSize());
                buf.writeUtf(d.animOverride(), 64);
                buf.writeUtf(d.allowedEffects(), 256);
                buf.writeUtf(d.icon(), 256);
                buf.writeUtf(d.weaponRequirement(), 64);
                buf.writeBoolean(d.breaksBlocks());
                buf.writeUtf(d.innateRace(), 64);
                buf.writeUtf(d.requiredRace(), 64);
                buf.writeVarInt(d.charges());
                buf.writeUtf(d.clashMode(), 64);
                buf.writeUtf(d.fireMode(), 64);
            },
            buf -> {
                String id = buf.readUtf();
                int k = buf.readVarInt();
                Kind kind = (k >= 0 && k < Kind.values().length) ? Kind.values()[k] : Kind.KI;
                return new TechniqueDef(id, kind,
                        buf.readVarInt(), buf.readVarInt(), buf.readUtf(MASTERS_MAX),
                        buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readVarInt(), buf.readVarInt(),
                        buf.readDouble(), buf.readVarInt(), buf.readBoolean(),
                        buf.readInt(), buf.readDouble(), buf.readVarInt(),
                        buf.readVarInt(), buf.readUtf(64), buf.readUtf(64), buf.readUtf(64),
                        buf.readBoolean(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readBoolean(), buf.readUtf(64), buf.readUtf(256), buf.readUtf(256),
                        buf.readUtf(64), buf.readBoolean(), buf.readUtf(64), buf.readUtf(64),
                        buf.readVarInt(), buf.readUtf(64), buf.readUtf(64));
            });
}