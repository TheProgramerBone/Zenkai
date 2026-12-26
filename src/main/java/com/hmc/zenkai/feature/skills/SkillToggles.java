package com.hmc.zenkai.feature.skills;

import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Registro central de los INTERRUPTORES de habilidad (Ki Fist, Ki Infuse, las armas de ki,
 * Potential Unlock). Un interruptor no es un nivel: es "tengo la habilidad y ahora mismo la
 * quiero encendida". El estado vive en {@link com.hmc.zenkai.feature.player.PlayerSkills}
 * (dentro del attachment de stats), así que persiste, se copia al morir y viaja al cliente
 * por el sync de stats de siempre: no hace falta packet de sincronización propio.
 *
 * ÚNICO LECTOR: {@link #isOn(Player, String)}. Nadie debe leer el bit crudo del attachment,
 * porque isOn valida ADEMÁS que el interruptor siga siendo legítimo (habilidad revocada,
 * prerrequisito perdido, respec). Así un bit obsoleto en el NBT no puede activar nada:
 * el guard está en el punto de lectura, que es por donde pasa cada uno de los consumidores,
 * en vez de repartido por cada sitio que quiera consultar el estado.
 *
 * Añadir un interruptor nuevo = una línea en el bloque static. Ni la rueda, ni el packet,
 * ni el guardado se enteran.
 */
public final class SkillToggles {
    private SkillToggles() {}

    /** Categorías de la rueda. El valor es la clave de lang: wheel.zenkai.&lt;categoría&gt;. */
    public static final String CAT_KI_WEAPONS = "ki_weapons";

    /** Armas de ki de la MANO PRINCIPAL, por orden de rueda. */
    public static final java.util.List<String> KI_MAIN_WEAPONS = java.util.List.of(
            SkillEffects.KI_SWORD, SkillEffects.KI_AXE,
            SkillEffects.KI_MACE, SkillEffects.KI_SCYTHE, SkillEffects.KI_HAMMER);

    /**
     * @param id            id del interruptor (coincide con el id de habilidad si la tiene)
     * @param needsOwnSkill true si exige tener ESA habilidad a nivel > 0. Las armas de ki no:
     *                      no se compran, se desbloquean por tener otras dos.
     * @param requires      habilidades que además hay que tener (nivel > 0)
     * @param conflicts     interruptores que se apagan solos al encender este. La espada y la
     *                      guadaña compiten por la misma mano, así que encender una apaga la
     *                      otra en vez de dejar un estado imposible que alguien tenga que
     *                      resolver más tarde.
     * @param category      subcategoría de la rueda, o null para colgar de la raíz
     * @param enabled       false deja el interruptor FUERA DE JUEGO por completo: no aparece
     *                      en la rueda, isOn devuelve false y lo que dependiera de él se
     *                      apaga solo. Es el interruptor maestro para aparcar una habilidad
     *                      a medio terminar sin arrancar su código ni tocar los guardados.
     */
    public record Toggle(String id, boolean needsOwnSkill, Set<String> requires,
                         Set<String> conflicts, @Nullable String category, boolean enabled,
                         boolean defaultOn) {
        /** Interruptor normal: arranca apagado. */
        public Toggle(String id, boolean needsOwnSkill, Set<String> requires,
                      Set<String> conflicts, @Nullable String category, boolean enabled) {
            this(id, needsOwnSkill, requires, conflicts, category, enabled, false);
        }
    }

    private static final Map<String, Toggle> REGISTRY = new LinkedHashMap<>();

    private static void register(Toggle t) { REGISTRY.put(t.id(), t); }

    static {
        register(new Toggle(SkillEffects.KI_INFUSE, true, Set.of(), Set.of(), null, true));
        register(new Toggle(SkillEffects.KI_FIST,   true, Set.of(), Set.of(), null, true));

        // Las armas de ki son habilidades de 1 nivel, baratas (TP y MND pocos), que se compran en la
        // pestaña Habilidades y exigen Ki Infuse + Ki Fist (SkillBuyPacket.purchase lee `requires`).
        // Comprarlas es distinto de usarlas: el interruptor las apaga sin olvidarlas. Van agrupadas en su propia rama de la rueda porque son variantes de una misma
        // cosa, no dos interruptores independientes.
        Set<String> weaponReq = Set.of(SkillEffects.KI_FIST, SkillEffects.KI_INFUSE);
        // Activadas el 2026-10-13, con el render ya hecho como capa del jugador (KiWeaponLayer).
        // Las de mano principal compiten por la misma mano: encender una apaga las demás.
        for (String w : KI_MAIN_WEAPONS) {
            Set<String> others = new java.util.LinkedHashSet<>(KI_MAIN_WEAPONS);
            others.remove(w);
            register(new Toggle(w, true, weaponReq, others, CAT_KI_WEAPONS, true));
        }
        // El escudo va en la mano secundaria: no compite con ninguna y convive con todas, también las de
        // dos manos (ver KiWeaponServer.activeOffhand).
        register(new Toggle(SkillEffects.KI_SHIELD, true, weaponReq, Set.of(), CAT_KI_WEAPONS, true));

        // Potential Unlock YA NO es un interruptor: Mystic es una forma propia que se elige en la
        // rueda y se carga con la tecla de transformar, como cualquier otra (ver PotentialUnlock).

        // Overlay (0.3.0): puede convivir con Kaioken y con
        // cualquier Transformación primaria — vendidos por Tori-Bot como habilidad aparte de su
        // propia Transformación completa (FormDef ultra_instinct_sign/ultra_ego, sin relación
        // de código con este interruptor). Entre SÍ son mutuamente excluyentes (decisión de
        // diseño explícita del usuario, 2026-09-29, que sustituye a la anterior de dejarlos
        // coexistir): encender uno apaga el otro vía `conflicts`, y OverlayMetersSystem lo
        // vuelve a imponer cada tick por si un estado guardado ya venía con los dos.
        register(new Toggle(SkillEffects.ULTRA_INSTINCT, true, Set.of(),
                Set.of(SkillEffects.ULTRA_EGO), null, true));
        register(new Toggle(SkillEffects.ULTRA_EGO, true, Set.of(),
                Set.of(SkillEffects.ULTRA_INSTINCT), null, true));

        // Gigante Namekiano (2026-10-21): estado comprable en el árbol, no una forma de la cadena.
        // Convive con cualquier forma (Piccolo se hace gigante también con el naranja).
        register(new Toggle(SkillEffects.NAMEK_GIANT, true, Set.of(), Set.of(), null, true));

        // Saciedad del Majin: ENCENDIDA por defecto. Apagarla esconde el grado entero (poder, PL visible, aspecto y Reforma) sin
        // perderlo; pedido del usuario, 2026-12-25: quien quiera pasar desapercibido. La lee MajinSatiety.activeGrade.
        register(new Toggle(com.hmc.zenkai.feature.race.MajinSatiety.SKILL, true, Set.of(), Set.of(), null, true, true));

        // Paso rápido: ENCENDIDO por defecto (defaultOn). Quien ya lo tenía comprado conserva el
        // comportamiento de siempre (el doble toque es Paso rápido); apagarlo en la rueda devuelve
        // el dash normal. Lo lee DashServer.tryDash.
        register(new Toggle(SkillEffects.QUICK_STEP, true, Set.of(), Set.of(), null, true, true));
    }

    /** En orden de registro (orden en la rueda). */
    public static Collection<Toggle> all() { return REGISTRY.values(); }

    public static Toggle get(String id) { return REGISTRY.get(id); }

    public static boolean isToggleable(String id) { return REGISTRY.containsKey(id); }

    /** ¿Este jugador tiene derecho a este interruptor? (habilidad + prerrequisitos) */
    public static boolean available(Player p, String id) {
        if (p == null) return false;
        Toggle t = REGISTRY.get(id);
        if (t == null || !t.enabled()) return false;
        if (t.needsOwnSkill() && SkillEffects.level(p, id) <= 0) return false;
        // El Gigante es SOLO del Namekiano: la skill (namek_giant) no lleva raza en su JSON, así que un
        // jugador de otra raza que la tuviera (comando, guardado viejo, cambio de raza) veía el interruptor
        // en la rueda y ganaba tamaño y stats. Este es el único lector (isOn/flip/rueda), así que basta aquí.
        if (SkillEffects.NAMEK_GIANT.equals(id)
                && PlayerStatsAttachment.get(p).getRace() != com.hmc.zenkai.feature.Race.NAMEKIAN) return false;
        if (com.hmc.zenkai.feature.race.MajinSatiety.SKILL.equals(id)
                && PlayerStatsAttachment.get(p).getRace() != com.hmc.zenkai.feature.Race.MAJIN) return false;
        for (String req : t.requires()) {
            if (SkillEffects.level(p, req) <= 0) return false;
        }
        return true;
    }

    /** EL lector. false si el interruptor ya no es legítimo, aunque el bit siga guardado. */
    public static boolean isOn(Player p, String id) {
        if (!available(p, id)) return false;
        return rawState(PlayerStatsAttachment.get(p), REGISTRY.get(id));
    }

    /**
     * Un interruptor {@code defaultOn} guarda el bit al REVÉS (presente = apagado a mano), para que
     * un guardado sin ese bit —jugador antiguo, respawn, {@code clearToggles}— siga encendido.
     */
    private static boolean rawState(PlayerStatsAttachment att, Toggle t) {
        boolean bit = att.skills().isToggleOn(t.id());
        return t.defaultOn() ? !bit : bit;
    }

    private static void writeState(PlayerStatsAttachment att, Toggle t, boolean on) {
        att.skills().setToggle(t.id(), t.defaultOn() ? !on : on);
    }

    /**
     * Servidor: alterna y sincroniza. Punto de entrada ÚNICO — lo llaman la rueda
     * (WheelSelectPacket) y SkillTogglePacket (teclas), para que la validación no se
     * duplique en dos sitios y se descuadre.
     * @return true si el interruptor cambió de estado.
     */
    public static boolean flip(ServerPlayer sp, String id) {
        if (!available(sp, id)) return false;

        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        Toggle t = REGISTRY.get(id);
        boolean now = !rawState(att, t);
        // Un arma de ki que se alterna (rueda o tecla) queda en la rueda: apagarla ya no la hace desaparecer. Cubre los
        // guardados de antes del 2026-12-01, que solo tenían el interruptor (ver inWheel).
        if (usesWheelList(id)) att.skills().setToggle(WHEEL_PREFIX + id, true);
        writeState(att, t, now);
        // Alternar el Paso rápido (tecla o árbol) es pedir un dash: se olvida el «sin paso».
        if (SkillEffects.QUICK_STEP.equals(id)) att.skills().setToggle(DASH_OFF, false);

        // Al encender, apagar lo que no puede convivir con esto.
        if (now) {
            for (String other : t.conflicts()) {
                Toggle o = REGISTRY.get(other);
                if (o != null) writeState(att, o, false);
            }
        }

        PlayerLifeCycle.sync(sp);   // stats, no forma: los interruptores viven en PlayerSkills

        sp.displayClientMessage(Component.translatable(
                now ? "message.zenkai.toggle_on" : "message.zenkai.toggle_off",
                Component.translatable("skill.zenkai." + id)), true);
        return true;
    }

    // ── Modo del doble toque (rueda) ─────────────────────────────────────────

    /** Marca «sin paso»: el doble toque no hace nada. Vive en el mismo conjunto que los interruptores. */
    private static final String DASH_OFF = "dash/off";

    public enum StepMode { QUICK, NORMAL, OFF }

    public static StepMode stepMode(Player p) {
        if (PlayerStatsAttachment.get(p).skills().isToggleOn(DASH_OFF)) return StepMode.OFF;
        return isOn(p, SkillEffects.QUICK_STEP) ? StepMode.QUICK : StepMode.NORMAL;
    }

    /**
     * Servidor: fija el modo del doble toque. QUICK exige tener la habilidad (un cliente modificado no la gana así).
     * @return true si cambió.
     */
    public static boolean setStepMode(ServerPlayer sp, StepMode mode) {
        if (mode == StepMode.QUICK && !available(sp, SkillEffects.QUICK_STEP)) return false;
        if (stepMode(sp) == mode) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.skills().setToggle(DASH_OFF, mode == StepMode.OFF);
        if (mode != StepMode.OFF) writeState(att, REGISTRY.get(SkillEffects.QUICK_STEP), mode == StepMode.QUICK);
        PlayerLifeCycle.sync(sp);
        sp.displayClientMessage(Component.translatable("message.zenkai.step_mode",
                Component.translatable("wheel.zenkai.step." + mode.name().toLowerCase(java.util.Locale.ROOT))), true);
        return true;
    }

    // ── Armas de ki en la RUEDA (2026-12-01) ─────────────────────────────────
    // Pedido del usuario: apagar un arma desde la rueda la hacía DESAPARECER de la rueda (solo salían las encendidas) y
    // había que volver al árbol para encenderla otra vez. Ahora hay dos cosas separadas, como ocultar transformaciones:
    //  - EN LA RUEDA (se elige en el árbol, «Mis habilidades»): hasta MAX_WHEEL_MAIN armas de mano principal más el escudo.
    //    Ocultar no bloquea nada: el arma sigue siendo tuya.
    //  - ENCENDIDA (se alterna en la rueda o con tecla): la de siempre, con sus conflictos de mano.
    // La marca vive en el MISMO conjunto de interruptores de PlayerSkills con el prefijo WHEEL_PREFIX: persiste, se copia al
    // morir y viaja con el sync de stats sin packet nuevo. SkillTogglePacket con "wheel/<id>" la alterna.

    /** Prefijo de la marca «en la rueda» dentro del conjunto de interruptores. */
    public static final String WHEEL_PREFIX = "wheel/";
    /** Armas de mano principal que caben a la vez en la rueda (el escudo va aparte). */
    public static final int MAX_WHEEL_MAIN = 2;

    /** ¿Este interruptor se elige para la rueda desde el árbol? Hoy, las armas de ki. */
    public static boolean usesWheelList(String id) {
        Toggle t = REGISTRY.get(id);
        return t != null && CAT_KI_WEAPONS.equals(t.category());
    }

    /**
     * ¿Sale en la rueda? Marcada en el árbol, o encendida sin marca (guardados de antes del 2026-12-01: quien la tenía
     * encendida la sigue viendo, y al apagarla desde la rueda la marca se pone, ver {@link #flip}).
     */
    public static boolean inWheel(Player p, String id) {
        if (!available(p, id)) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        return att.skills().isToggleOn(WHEEL_PREFIX + id) || rawState(att, REGISTRY.get(id));
    }

    /**
     * Servidor: mete o saca un arma de la rueda (clic en el árbol). Sacarla también la APAGA: un arma oculta y encendida
     * no se podría apagar desde ningún sitio. Con la rueda llena de armas de mano principal no entra otra: aviso.
     * @return true si cambió.
     */
    public static boolean flipWheel(ServerPlayer sp, String id) {
        if (!usesWheelList(id) || !available(sp, id)) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        boolean show = !inWheel(sp, id);
        if (show && KI_MAIN_WEAPONS.contains(id)) {
            int shown = 0;
            for (String w : KI_MAIN_WEAPONS) if (inWheel(sp, w)) shown++;
            if (shown >= MAX_WHEEL_MAIN) {
                sp.displayClientMessage(Component.translatable("message.zenkai.ki_weapon_wheel_full", MAX_WHEEL_MAIN), true);
                return false;
            }
        }
        att.skills().setToggle(WHEEL_PREFIX + id, show);
        if (!show) writeState(att, REGISTRY.get(id), false);
        PlayerLifeCycle.sync(sp);
        sp.displayClientMessage(Component.translatable(
                show ? "message.zenkai.ki_weapon_wheel_shown" : "message.zenkai.ki_weapon_wheel_hidden",
                Component.translatable("skill.zenkai." + id)), true);
        return true;
    }

    /** Fija un estado concreto (muerte, comandos). No valida: es para apagar, no para dar. */
    public static void set(ServerPlayer sp, String id, boolean on) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        Toggle t = REGISTRY.get(id);
        if (t == null || rawState(att, t) == on) return;
        writeState(att, t, on);
        PlayerLifeCycle.sync(sp);
    }
}