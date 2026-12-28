package com.hmc.zenkai.event.tick;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skills.SkillToggles;
import com.hmc.zenkai.feature.skills.UiDodgeAnimPacket;
import com.hmc.zenkai.feature.skills.UiDodgeChoice;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Mecánicas propias de Ultra Instinct (barra de calor + esquive automático) y Ultra Ego, más la
 * exclusión mutua UI/UE. "Activo" = el interruptor (SkillToggles) O la transformación completa
 * correspondiente. Los números salen de ServerConfig (ultra_instinct.* / ultra_ego.*).
 *
 * Ultra Ego (skill de 10 niveles, la forma se desbloquea en el 5):
 *  - Niveles 1-10: PERFORACIÓN de defensa de las técnicas FÍSICAS, lineal hasta
 *    ultra_ego.max_armor_penetration en el 10 (uePenetration).
 *  - Niveles 5-10: el daño recibido llena una barra que da un BONO DE ESTADÍSTICAS (no un
 *    multiplicador de daño) cuyo techo sube con el nivel (ueStatBonus). Antes del 5 la barra no
 *    actúa: el jugador aún no tiene la forma.
 */
public final class OverlayMetersSystem {
    private OverlayMetersSystem() {}

    private static final Map<UUID, Long> DODGE_COOLDOWN = new HashMap<>();
    private static final long DODGE_COOLDOWN_TICKS = 10L;
    /** Contador de esquives por jugador: reparte la secuencia cuando no se sabe con qué golpean (UiDodgeChoice). */
    private static final Map<UUID, Integer> DODGE_NEXT = new HashMap<>();
    /** Último tick en que cada jugador animó un esquive, y separación mínima entre dos animaciones seguidas. */
    private static final Map<UUID, Long> DODGE_ANIM_TICK = new HashMap<>();
    private static final long DODGE_ANIM_GAP_TICKS = 3L;
    /** Jugadores en forma UI con la barra de calor agotada (sin esquive hasta enfriarse). */
    private static final java.util.Set<UUID> EXHAUSTED = new java.util.HashSet<>();

    public static boolean isUiForm(ResourceLocation f) {
        return FormIds.ULTRA_INSTINCT_SIGN.equals(f) || FormIds.ULTRA_INSTINCT.equals(f);
    }

    public static boolean isUeForm(ResourceLocation f) { return FormIds.ULTRA_EGO.equals(f); }

    private static ResourceLocation formOf(Player p) {
        return p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
    }

    private static boolean uiActive(Player p, ResourceLocation form) {
        return isUiForm(form) || SkillToggles.isOn(p, SkillEffects.ULTRA_INSTINCT);
    }

    private static boolean ueActive(Player p, ResourceLocation form) {
        return isUeForm(form) || SkillToggles.isOn(p, SkillEffects.ULTRA_EGO);
    }

    /** Desde este Dominio el esquive es «Dominado» y puede contraatacar. */
    public static final double DOMINION_MASTERED = 50.0;
    /** Dominio que da esquivar un golpe de peso 1 (el puñetazo de alguien tan fuerte como tú). */
    private static final double DOMINION_PER_DODGE = 0.04;
    /** Parry automático: probabilidad (%) con Dominio 50 y 100, y ticks entre dos. */
    private static final double COUNTER_CHANCE_MIN = 20.0, COUNTER_CHANCE_MAX = 50.0;
    private static final long COUNTER_COOLDOWN_TICKS = 60L;
    /** Parry automático: probabilidad (%) con Dominio 50 y 100, y ticks entre dos. Se sortea si no hubo contraataque. */
    private static final double AUTO_PARRY_CHANCE_MIN = 20.0, AUTO_PARRY_CHANCE_MAX = 40.0;
    private static final long AUTO_PARRY_COOLDOWN_TICKS = 60L;
    private static final Map<UUID, Long> AUTO_PARRY_READY = new HashMap<>();
    /** Ki máximo que puede costar un esquive (fracción de la reserva). */
    private static final double DODGE_COST_CAP = 0.12;
    private static final Map<UUID, Long> COUNTER_READY = new HashMap<>();

    private static double dominion(PlayerStatsAttachment att) { return att.flags().getUiDominion() / 100.0; }

    /** El ojo con Dominio se llena a la mitad de velocidad y aguanta el doble: con Dominio 100, la cuarta parte de calor. */
    public static double eyeRelief(PlayerStatsAttachment att) {
        double d = dominion(att);
        return (1.0 - 0.5 * d) / (1.0 + d);
    }

    /** Probabilidad (%) de esquivar un golpe de peso 1 con esta forma puesta: de 40 a 90 según el Dominio. */
    public static double dodgeChance(PlayerStatsAttachment att, boolean wearingForm) {
        double base = ServerConfig.uiDodgeChance();
        double chance = base + Math.max(0.0, ServerConfig.uiDodgeChanceMax() - base) * dominion(att);
        // Solo el interruptor (sin la forma): techo propio, para que transformarse siga mereciendo la pena.
        return wearingForm ? chance : Math.min(chance, TOGGLE_CHANCE_CAP);
    }

    /** Probabilidad (%) de contraatacar solo un golpe cuerpo a cuerpo; 0 por debajo del Dominado. */
    public static double counterChance(PlayerStatsAttachment att) {
        return mastered(att, COUNTER_CHANCE_MIN, COUNTER_CHANCE_MAX);
    }

    /** Probabilidad (%) de pararlo solo si no hubo contraataque; 0 por debajo del Dominado. */
    public static double autoParryChance(PlayerStatsAttachment att) {
        return mastered(att, AUTO_PARRY_CHANCE_MIN, AUTO_PARRY_CHANCE_MAX);
    }

    private static double mastered(PlayerStatsAttachment att, double min, double max) {
        double d = att.flags().getUiDominion();
        if (d < DOMINION_MASTERED) return 0.0;
        return min + (max - min) * (d - DOMINION_MASTERED) / (100.0 - DOMINION_MASTERED);
    }

    /** ¿Enseña algo esquivar a este atacante? Jugadores y NPC de combate; ni muñecos ni mobs corrientes. */
    private static boolean teaches(Entity attacker) {
        if (attacker instanceof ServerPlayer) return true;
        return attacker instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob
                && !attacker.getTags().contains(com.hmc.zenkai.content.entity.misc.ShadowCloneEntity.DEBUG_DUMMY_TAG);
    }

    /** Suma Dominio por un golpe PESADO esquivado. Con la Señal o el interruptor se llega a la mitad; el resto pide el Dominado. */
    public static double gainDominion(ServerPlayer sp, Entity attacker, double weight) {
        PlayerStateFlags f = PlayerStatsAttachment.get(sp).flags();
        double before = f.getUiDominion();
        double cap = FormIds.ULTRA_INSTINCT.equals(formOf(sp)) ? 100.0 : DOMINION_MASTERED;
        if (weight < 1.0 || before >= cap || !teaches(attacker)) return 0.0;
        f.setUiDominion(Math.min(cap, before + DOMINION_PER_DODGE * weight));
        if (before < DOMINION_MASTERED && f.getUiDominion() >= DOMINION_MASTERED) {
            sp.displayClientMessage(Component.translatable("message.zenkai.ui_dominion"), true);
        }
        return f.getUiDominion() - before;
    }

    /**
     * Reflejos con la forma puesta, ANTES del esquive y sin gastar ki ni calor (decisión del usuario, 2026-12-28): primero el
     * contraataque, después el parry y solo si fallan los dos, el esquive. Cada uno con su espera.
     * @return "counter", "parry" o null.
     */
    private static String tryReflex(ServerPlayer sp, PlayerStatsAttachment att, net.minecraft.world.damagesource.DamageSource source, long now) {
        if (!isUiForm(formOf(sp)) || com.hmc.zenkai.feature.combat.ParryServer.isCountering(sp)) return null;
        if (now >= COUNTER_READY.getOrDefault(sp.getUUID(), 0L) && sp.getRandom().nextDouble() * 100.0 < counterChance(att)
                && com.hmc.zenkai.feature.combat.ParryServer.autoCounter(sp, source)) {
            COUNTER_READY.put(sp.getUUID(), now + COUNTER_COOLDOWN_TICKS);
            return "counter";
        }
        if (now >= AUTO_PARRY_READY.getOrDefault(sp.getUUID(), 0L) && sp.getRandom().nextDouble() * 100.0 < autoParryChance(att)
                && com.hmc.zenkai.feature.combat.ParryServer.autoParry(sp, source)) {
            AUTO_PARRY_READY.put(sp.getUUID(), now + AUTO_PARRY_COOLDOWN_TICKS);
            return "parry";
        }
        return null;
    }

    /** Maestría (0..1) de la forma Ultra Ego. */
    public static double ueMastery(Player p) {
        return Math.min(1.0, p.getData(ZenkaiDataAttachments.PLAYER_FORM.get())
                .getFormMastery(FormIds.ULTRA_EGO) / 100.0);
    }

    private static double ueMasteryFactor(Player p) {
        return 1.0 + ServerConfig.ueMasteryBonus() * ueMastery(p);
    }

    /** Nivel de Ultra Ego desde el que la forma existe y la barra de daño empieza a actuar. */
    public static final int UE_FORM_LEVEL = 5;

    /** Fracción de la defensa del objetivo que IGNORAN las técnicas físicas del jugador. En la
     *  forma Ultra Ego siempre está activa (da igual el interruptor); fuera de ella, solo con el
     *  interruptor encendido. Lineal: nivel/10 del máximo configurado. 0 sin la skill. */
    public static double uePenetration(Entity attacker) {
        if (!(attacker instanceof Player p)) return 0.0;
        int lvl = Math.min(10, SkillEffects.level(p, SkillEffects.ULTRA_EGO));
        if (lvl <= 0 || !ueActive(p, formOf(p))) return 0.0;
        // La maestría de la forma sube la perforación (tope 1.0: ignorar más que toda la defensa no existe).
        return Math.min(1.0, ServerConfig.uePenetrationMax() * lvl / 10.0 * ueMasteryFactor(p));
    }

    /** Bono ADITIVO de estadísticas de la barra de Ultra Ego, sumado en
     *  MasteryEffects.formStatFactor. 0 bajo el nivel 5 o con Ultra Ego inactivo. El techo
     *  interpola linealmente entre ultra_ego.max_stat_bonus_level5 y _level10; el bono es
     *  proporcional a lo llena que esté la barra. */
    public static double ueStatBonus(Player p) {
        int lvl = Math.min(10, SkillEffects.level(p, SkillEffects.ULTRA_EGO));
        if (lvl < UE_FORM_LEVEL || !ueActive(p, formOf(p))) return 0.0;
        double t = (lvl - UE_FORM_LEVEL) / (double) (10 - UE_FORM_LEVEL);
        double ceiling = ServerConfig.ueStatBonusLv5()
                + (ServerConfig.ueStatBonusLv10() - ServerConfig.ueStatBonusLv5()) * t;
        double fill = Math.min(1.0, PlayerStatsAttachment.get(p).getUeCharge() / 100.0);
        return ceiling * fill * ueMasteryFactor(p);
    }

    public static void tick(TickCtx c) {
        if (!(c.p() instanceof ServerPlayer sp)) return;
        PlayerStatsAttachment att = c.att();
        ResourceLocation form = c.form().getFormId();

        // Exclusión mutua: la transformación completa manda sobre el interruptor contrario; si
        // solo hay interruptores, se conserva UI (estado guardado con los dos = dato viejo).
        boolean uiOn = SkillToggles.isOn(sp, SkillEffects.ULTRA_INSTINCT);
        boolean ueOn = SkillToggles.isOn(sp, SkillEffects.ULTRA_EGO);
        if (isUiForm(form) && ueOn) SkillToggles.set(sp, SkillEffects.ULTRA_EGO, false);
        else if (isUeForm(form) && uiOn) SkillToggles.set(sp, SkillEffects.ULTRA_INSTINCT, false);
        else if (uiOn && ueOn) SkillToggles.set(sp, SkillEffects.ULTRA_EGO, false);

        // Calor: sube mientras UI esté activo, sea la FORMA o el INTERRUPTOR de la técnica (antes solo la forma: en base o en otra
        // forma la técnica no calentaba nunca y era estrictamente mejor que transformarse). Al llegar a 100% no se pierde nada: el
        // jugador queda "agotado" (sin esquive, ver tryDodge) y la barra se enfría hasta ultra_instinct.heat_recover_percent.
        double heat = att.getUiHeat();
        if (uiActive(sp, form)) {
            if (EXHAUSTED.contains(sp.getUUID()) || heat >= 100.0) {
                EXHAUSTED.add(sp.getUUID());   // heat >= 100 tras reconectar: la marca no persiste
                heat -= ServerConfig.uiHeatCool() / 20.0;
                if (heat <= ServerConfig.uiHeatRecover()) {
                    EXHAUSTED.remove(sp.getUUID());
                    sp.displayClientMessage(Component.translatable("message.zenkai.ui_recovered"), true);
                }
            } else {
                int lvl = Math.max(1, SkillEffects.level(sp, SkillEffects.ULTRA_INSTINCT));
                double slow = Math.max(0.1, 1.0 - ServerConfig.uiHeatSlow() * (lvl - 1));
                heat += ServerConfig.uiHeatRate() * slow * eyeRelief(att) / 20.0;
                if (heat >= 100.0) {
                    heat = 100.0;
                    EXHAUSTED.add(sp.getUUID());
                    sp.displayClientMessage(Component.translatable("message.zenkai.ui_overheat"), true);
                }
            }
        } else {
            EXHAUSTED.remove(sp.getUUID());
            if (heat > 0.0) heat -= ServerConfig.uiHeatCool() / 20.0;
        }
        heat = Math.max(0.0, heat);
        if (heat != att.getUiHeat()) att.setUiHeat(heat);

        double ue = att.getUeCharge();
        if (ue > 0.0) att.setUeCharge(ue - ServerConfig.ueDecay() / 20.0);
    }

    /** Esquive automático de UI. true = golpe anulado (el llamador pone el daño a 0). */
    public static boolean tryDodge(ServerPlayer sp, net.minecraft.world.damagesource.DamageSource source, float amount) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        ResourceLocation form = formOf(sp);
        if (!uiActive(sp, form)) return false;
        // Derribado, aturdido o atrapado en un choque de haces: el cuerpo no responde, no hay esquive.
        if (att.flags().isDowned() || com.hmc.zenkai.feature.combat.StunState.isStunned(sp)
                || com.hmc.zenkai.feature.action.ActionStateServer.get(sp).inClash()) return false;
        // Solo se esquiva a ALGUIEN que ataca. Caída, fuego, lava, ahogo, veneno y el daño de la propia explosión del jugador
        // no son un golpe que se «vea venir»: antes también se esquivaban (y cobraban ki y calor).
        Entity attacker = source.getEntity();
        if (attacker == null || attacker == sp) return false;
        int lvl = SkillEffects.level(sp, SkillEffects.ULTRA_INSTINCT);
        if (lvl <= 0) return false;
        // Barra de calor al máximo: sigue transformado pero ya no esquiva hasta enfriarse.
        if (EXHAUSTED.contains(sp.getUUID()) || att.getUiHeat() >= 100.0) return false;
        long now = sp.level().getGameTime();
        double weight = hitWeight(att, source, amount);
        // Curva suave: coste, calor y probabilidad usan la RAÍZ del peso (peso 3 -> 1,7; peso 0,35 -> 0,6). Con el peso entero un
        // golpe grande hundía al que tiene poco cuerpo (25 % y x3 de ki). La ráfaga de abajo sí mira el peso sin suavizar.
        double eff = Math.sqrt(weight);
        String reflex = tryReflex(sp, att, source, now);
        if (reflex != null) {
            gainDominion(sp, attacker, weight);
            PlayerLifeCycle.syncIfServer(sp);
            debug(sp, reflex, weight, eff, "counter".equals(reflex) ? counterChance(att) : autoParryChance(att), true);
            return true;
        }
        Long until = DODGE_COOLDOWN.get(sp.getUUID());
        if (until != null && now < until && weight <= BURST_MAX_WEIGHT) {
            // Golpe en ráfaga y NO desproporcionado: cubierto por el mismo esquive (ni sorteo ni coste), pero cada golpe se esquiva a
            // la vista con su propio gesto. Un golpe MUCHO más fuerte que el que se esquivó ya no se cuela gratis: hace su sorteo.
            Long anim = DODGE_ANIM_TICK.get(sp.getUUID());
            if (!com.hmc.zenkai.feature.combat.ParryServer.isCountering(sp) && (anim == null || now - anim >= DODGE_ANIM_GAP_TICKS)) {
                playDodge(sp, source, now);
            }
            debug(sp, "burst", weight, eff, 100.0, true);
            return true;
        }
        // No siempre esquiva: la probabilidad sale del Dominio (se sortea una vez por golpe suelto).
        double chance = dodgeChance(att, isUiForm(form));
        // Un golpe grande (haz, explosión) es más difícil de esquivar: la probabilidad baja con su peso, con un mínimo.
        if (eff > 1.0) chance = Math.max(Math.min(chance, CHANCE_FLOOR), chance / eff);
        // UI contra UI: los dos «ven» el golpe del otro, el duelo no se eterniza.
        if (attacker instanceof ServerPlayer ap && uiActive(ap, formOf(ap))) chance *= 0.5;
        if (sp.getRandom().nextDouble() * 100.0 >= chance) { debug(sp, "miss", weight, eff, chance, false); return false; }
        double factor = Math.max(0.1, 1.0 - ServerConfig.uiDodgeReduce() * (Math.min(lvl, 4) - 1));
        // Cada esquive gasta ki y calor en proporción a lo FUERTE que era el golpe, no a cuántos fueron: clicar sin parar
        // (jitterclick) no vacía el ojo con golpecitos, y uno enorme sí lo castiga.
        double cost = att.getKiPool() * Math.min(DODGE_COST_CAP, ServerConfig.uiDodgeCost() / 100.0 * factor * eff);
        if (att.getKiCurrent() < cost) { debug(sp, "no_ki", weight, eff, chance, false); return false; }
        att.addKi(-cost);
        DODGE_COOLDOWN.put(sp.getUUID(), now + DODGE_COOLDOWN_TICKS);
        // Cada esquive gasta concentración: sube el calor (la HUD lo enseña al revés, como lo que QUEDA). Al llegar al 100 %
        // pasa lo de siempre: sin esquive hasta enfriarse (tick).
        double heatNow = Math.min(100.0, att.getUiHeat() + ServerConfig.uiHeatPerDodge() * eff * eyeRelief(att));
        att.setUiHeat(heatNow);
        if (heatNow >= 100.0 && isUiForm(form) && EXHAUSTED.add(sp.getUUID())) {
            sp.displayClientMessage(Component.translatable("message.zenkai.ui_overheat"), true);
        }
        gainDominion(sp, attacker, weight);
        if (!com.hmc.zenkai.feature.combat.ParryServer.isCountering(sp)) playDodge(sp, source, now);
        PlayerLifeCycle.syncIfServer(sp);
        debug(sp, "dodge", weight, eff, chance, true);
        return true;
    }

    /** Jugadores que reciben en el chat el peso y la probabilidad de cada golpe con UI ({@code /zenkai debug uiweight}). */
    private static final java.util.Set<UUID> DEBUG_WEIGHT = new java.util.HashSet<>();

    /** Activa o apaga la traza del peso del golpe para este jugador. Devuelve el estado nuevo. */
    public static boolean toggleDebug(ServerPlayer sp, Boolean value) {
        boolean on = value != null ? value : !DEBUG_WEIGHT.contains(sp.getUUID());
        if (on) DEBUG_WEIGHT.add(sp.getUUID()); else DEBUG_WEIGHT.remove(sp.getUUID());
        return on;
    }

    private static void debug(ServerPlayer sp, String result, double weight, double eff, double chance, boolean dodged) {
        if (!DEBUG_WEIGHT.contains(sp.getUUID())) return;
        sp.sendSystemMessage(Component.translatable("command.zenkai.debug.uiweight.line",
                Component.translatable("command.zenkai.debug.uiweight." + result),
                String.format(java.util.Locale.ROOT, "%.2f", weight),
                String.format(java.util.Locale.ROOT, "%.2f", eff),
                String.format(java.util.Locale.ROOT, "%.0f", chance)));
    }

    /** Por encima de este peso, un golpe no entra en la cobertura de ráfaga del esquive anterior. */
    private static final double BURST_MAX_WEIGHT = 1.5;
    /** Probabilidad máxima (%) de esquivar con solo el interruptor, sin la forma. */
    private static final double TOGGLE_CHANCE_CAP = 60.0;
    /** Probabilidad mínima (%) contra un golpe enorme. */
    private static final double CHANCE_FLOOR = 25.0;

    private static final double HIT_WEIGHT_MIN = 0.35, HIT_WEIGHT_MAX = 3.0;

    /**
     * Fuerza relativa del golpe para el ojo: su daño contra el puñetazo de alguien TAN FUERTE como quien esquiva (que pesa 1),
     * acotado. Se mide contra el poder entero y no contra el cuerpo: así quien tiene poco cuerpo y mucho ataque no esquiva menos ni
     * paga más, y las formas de los dos lados ya van dentro. El daño es el de la técnica si es un haz de ki, y el mayor entre el aviso del evento y el cuerpo a cuerpo del atacante si no (en este
     * evento aún no está la fórmula final de Zenkai, es una estimación suficiente para repartir calor).
     */
    private static double hitWeight(PlayerStatsAttachment victim, net.minecraft.world.damagesource.DamageSource source, float amount) {
        double raw = amount;
        var direct = source.getDirectEntity();
        if (direct instanceof com.hmc.zenkai.content.entity.technique.KiProjectileEntity ki) {
            raw = Math.max(raw, ki.damage());
        } else if (source.getEntity() != null) {
            var st = com.hmc.zenkai.feature.combat.UnracedBaseline.combatStatsOf(source.getEntity());
            if (st != null) raw = Math.max(raw, st.computeMeleeFinal());
        }
        double equal = com.hmc.zenkai.feature.combat.PowerLevel.MELEE_PER_STRENGTH * com.hmc.zenkai.feature.combat.PowerLevel.compute(victim);
        return Math.max(HIT_WEIGHT_MIN, Math.min(HIT_WEIGHT_MAX, raw / Math.max(1.0, equal)));
    }

    /** El servidor elige el gesto según el golpe que llega (UiDodgeChoice) y lo manda, para que todos vean el mismo. */
    private static void playDodge(ServerPlayer sp, net.minecraft.world.damagesource.DamageSource source, long now) {
        int seq = DODGE_NEXT.merge(sp.getUUID(), 1, (old, one) -> old + 1) - 1;
        DODGE_ANIM_TICK.put(sp.getUUID(), now);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp,
                new UiDodgeAnimPacket(sp.getId(), UiDodgeChoice.pick(sp, source, seq)));
    }

    /** Alimenta la barra de Ultra Ego con el daño recibido (fracción del cuerpo perdido). No
     *  mata ni quita nada por sí sola: solo sube la barra. */
    public static void onDamaged(ServerPlayer victim, double bodyLost, int bodyMax) {
        if (bodyMax <= 0 || bodyLost <= 0 || !ueActive(victim, formOf(victim))) return;
        if (SkillEffects.level(victim, SkillEffects.ULTRA_EGO) < UE_FORM_LEVEL) return;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(victim);
        att.setUeCharge(att.getUeCharge() + bodyLost / bodyMax * 100.0 * ServerConfig.ueCharge());
    }

    public static void forget(UUID id) {
        COUNTER_READY.remove(id);
        DODGE_COOLDOWN.remove(id); DEBUG_WEIGHT.remove(id); EXHAUSTED.remove(id); DODGE_NEXT.remove(id); DODGE_ANIM_TICK.remove(id);
        UiDodgeChoice.forget(id);
    }
}
