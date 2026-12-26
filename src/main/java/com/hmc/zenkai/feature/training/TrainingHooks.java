package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.weights.WeightSystem;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.registry.ModDimensions;
import net.minecraft.server.level.ServerPlayer;

/**
 * Funciones de entrenamiento TP (v1.0: combate).
 * Fuentes (las TRES pasan por grant(), así que fatiga, HTC y pesas se aplican una sola vez
 * y en un solo sitio):
 *  - Daño EFECTIVO infligido (post-defensa, capado por el pool restante de la víctima ->
 *    sin exploit de overkill). Gancho: CombatZenkaiHooks.onDamage. Sparring cuenta.
 *    TP_raw = daño × training.damage_tp_factor.
 *  - Golpes al aire (mano vacía): cuesta stamina (% del máx) y tiene rate-limit servidor.
 *    TP_raw = PL LIMPIO × training.air_tp_factor.
 *  - Jefes: aparte, por reparto y sin fatiga (grantFromBoss).
 *  - Matar entidades: EntityDeathRewardHandler entrega su reward aquí en vez de llamar
 *    addTP() a pelo, así los kills también rinden más con pesas y menos con fatiga.
 * Rendimiento decreciente por sesión: eficiencia m = H / (H + fatiga), fatiga = TP ganado
 * entrenando normalizado por tu PL. Decae con el tiempo real de juego (lazy decay al ganar,
 * sin tick handler). Piso training.min_efficiency para que nunca sea 0 exacto.
 * DIFERENCIA DE PODER: encima de la eficiencia, lo que ganas se escala por cuánto se te
 * parece el rival. Sin esto el reward escalaba con el PL de la víctima pero no con la
 * DISTANCIA, así que a PL 50.000 seguías cobrando lo mismo por un zombi — y como la fatiga
 * se normaliza por tu PL, ser fuerte hacía que farmear chusma fatigase MENOS. El incentivo
 * estaba literalmente invertido.
 * ORDEN DE MULTIPLICADORES: base = raw × eficiencia × diferencia de poder; luego HTC y pesas
 * MULTIPLICAN encima (se acumulan: HTC ×2 con pesas ×2,5 = ×5). La fatiga acumula la cantidad
 * BASE, o sea pre-HTC y pre-pesas -> las dos mejoran el rendimiento de la SESIÓN entera, no
 * solo su velocidad instantánea.
 * El PL que se usa aquí es SIEMPRE el limpio (getPowerLevelRaw): si fuera el penalizado,
 * ponerte pesas bajaría el TP de los golpes al aire y se comería el bono que acabas de ganar.
 */
public final class TrainingHooks {
    private TrainingHooks() {}

    /** TP por daño efectivo infligido a otra entidad. Llamar SOLO en servidor.
     *  @param victimPl PL de la víctima, para el factor de diferencia de poder. */
    public static int grantFromDamage(ServerPlayer sp, double effectiveDamage, long victimPl) {
        if (effectiveDamage <= 0) return 0;
        return grant(sp, effectiveDamage * ServerConfig.trainingDamageTpFactor(), victimPl, TrainingCategory.COMBAT);
    }

    /** TP por matar una entidad. El reward ya viene resuelto por EntityDeathRewardHandler.
     *  Devuelve el TP ENTERO concedido (0 si no llegó a sumar nada) — EntityDeathRewardHandler
     *  lo usa para el aviso de "Train with your shadow" (cuánto TP dejó el clon).
     *  @param victimPl PL de la víctima, para el factor de diferencia de poder. */
    public static int grantFromKill(ServerPlayer sp, int reward, long victimPl) {
        if (reward <= 0) return 0;
        return grant(sp, reward, victimPl, TrainingCategory.COMBAT);
    }

    // ── Jefes (BossRewards) ──────────────────────────────────────────────────
    /** Premio de la primera victoria contra cada tipo de jefe: múltiplo de la bolsa entera, y daño mínimo para cobrarlo. */
    public static final double BOSS_FIRST_MULT = 3.0, BOSS_FIRST_MIN_SHARE = 0.10;
    /** Repetir el mismo tipo paga desde esta parte y se recupera en {@link #BOSS_RECHARGE_TICKS} (20 min de juego). */
    public static final double BOSS_REPEAT_FLOOR = 0.60;
    public static final long BOSS_RECHARGE_TICKS = 24_000L;
    /** MIND permanente por la primera victoria contra cada tipo (hito: la mente es lo que más frena a cualquiera). */
    public static final int BOSS_FIRST_MIND = 10;

    /** TP entero concedido por un jefe: el normal y el de primera vez. */
    public record BossGrant(int normal, int first, int mind) {}

    /** Parte de la bolsa que paga un tipo de jefe {@code elapsed} ticks después de la última victoria (negativo = nunca). */
    public static double bossRecharge(long elapsed) {
        if (elapsed < 0L || elapsed >= BOSS_RECHARGE_TICKS) return 1.0;
        return BOSS_REPEAT_FLOOR + (1.0 - BOSS_REPEAT_FLOOR) * elapsed / BOSS_RECHARGE_TICKS;
    }

    /**
     * TP por un jefe. No pasa por {@link #grant}: una bolsa grande dispararía la fatiga y arruinaría el entrenamiento normal,
     * así que ni la lee ni la sube; lo que frena repetirlo es la recuperación por tipo. Pesas, gravedad, HTC, raza y Potencial
     * multiplican la parte normal, no el premio de primera vez.
     */
    public static BossGrant grantFromBoss(ServerPlayer sp, net.minecraft.resources.ResourceLocation type, double pot, double share) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen() || pot <= 0.0 || share <= 0.0) return new BossGrant(0, 0, 0);
        TrainingData td = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        String key = type.toString();
        long now = sp.level().getGameTime();
        long last = td.getBossLastWin(key);

        double granted = pot * Math.min(1.0, share) * bossRecharge(last < 0L ? -1L : now - last)
                * WeightSystem.tpFactor(sp)
                * com.hmc.zenkai.feature.race.RacePassives.tpGainMult(sp, TrainingCategory.COMBAT);
        if (sp.level().dimension() == ModDimensions.HTC_LEVEL) granted *= ServerConfig.trainingHtcMultiplier();
        if (potentialUnlockBonusApplies(sp)) granted *= ServerConfig.potentialUnlockTpMult();
        td.setBossLastWin(key, now);

        double first = 0.0;
        int mind = 0;
        if (share >= BOSS_FIRST_MIN_SHARE && !td.hasBossFirstWin(key)) {
            td.addBossFirstWin(key);
            first = pot * BOSS_FIRST_MULT;
            mind = BOSS_FIRST_MIND;
            att.flags().addEarnedMind(mind);
        }
        int normalTp = award(sp, att, (int) Math.round(granted));
        int firstTp = award(sp, att, (int) Math.round(first));
        if (normalTp + firstTp + mind > 0) {
            PlayerLifeCycle.syncIfServer(sp);
            feats(sp);
        }
        return new BossGrant(normalTp, firstTp, mind);
    }

    /** Entrega TP pasando por el gancho de addons (TPGainedEvent), que puede cambiarlo o anularlo. */
    private static int award(ServerPlayer sp, PlayerStatsAttachment att, int amount) {
        if (amount <= 0) return 0;
        var event = new com.hmc.zenkai.api.event.TPGainedEvent(sp, TrainingCategory.COMBAT.name().toLowerCase(java.util.Locale.ROOT), amount);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
        int tp = event.isCanceled() ? 0 : Math.max(0, event.amount());
        if (tp > 0) att.addTP(tp);
        return tp;
    }

    /** Golpe al aire con mano vacía (TrainingSwingPacket). Valida cooldown + stamina. */
    public static void grantFromSwing(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return;

        TrainingData td = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        long now = sp.level().getGameTime();
        if (now - td.getLastSwingTime() < ServerConfig.trainingAirMinTicks()) return;

        int cost = (int) Math.ceil(att.getStaminaMax() * ServerConfig.trainingAirStaminaCostPct());
        if (att.getStamina() < cost) return;
        att.consumeStamina(cost);
        td.setLastSwingTime(now);

        // victimPl 0 = sin objetivo. Golpear al aire no se castiga por diferencia de poder:
        // ya está limitado por estamina y por el cooldown del packet. Categoría COMBAT: es la
        // misma fatiga que sparring/matar/la sombra (ver TrainingCategory), no un cuarto pool.
        grant(sp, Math.max(1, att.getPowerLevelRaw()) * ServerConfig.trainingAirTpFactor(), 0L,
                TrainingCategory.COMBAT);
    }

    /** TP de un minijuego: {@code rawTp} sale de {@link MinigameRewards}. Devuelve el entero concedido. */
    public static int grantFromMeditation(ServerPlayer sp, double rawTp) {
        return grant(sp, rawTp, 0L, TrainingCategory.MEDITATION);
    }

    /** Actividad de un addon (ver {@code api/training/TrainingApi}): categoría ADDON, sin rival (victimPl 0). */
    public static int grantFromAddon(ServerPlayer sp, double rawTp) {
        return grant(sp, rawTp, 0L, TrainingCategory.ADDON);
    }

    /** Ronda de drones completada en la cámara de gravedad (categoría GRAVITY, sin rival: victimPl 0). */
    public static int grantFromGravityDrones(ServerPlayer sp, double rawTp) {
        return grant(sp, rawTp, 0L, TrainingCategory.GRAVITY);
    }

    /**
     * Una oleada superada. {@code efficiency} es la que había al EMPEZAR la prueba: con la del momento, las primeras oleadas
     * cansaban tanto que las difíciles, al final, pagaban menos.
     */
    public static int grantFromWave(ServerPlayer sp, double rawTp, double efficiency) {
        return grant(sp, rawTp, 0L, TrainingCategory.WAVES, efficiency, true);
    }

    public static int grantFromTargetPractice(ServerPlayer sp, double rawTp) {
        return grant(sp, rawTp, 0L, TrainingCategory.TARGET_PRACTICE);
    }

    /** Lo que multiplica al final, tras la fatiga y la diferencia de poder: HTC, pesas, raza y Potential Unlock. La comparten el
     *  pago y las estimaciones de pantalla, que antes la copiaban y se desajustaban. */
    private static double multipliers(ServerPlayer sp, TrainingCategory cat) {
        return (sp.level().dimension() == ModDimensions.HTC_LEVEL ? ServerConfig.trainingHtcMultiplier() : 1.0)
                * WeightSystem.tpFactor(sp)
                // Potencial del Humano (RacePassives): más TP por lo mismo, sin tocar la fatiga.
                * com.hmc.zenkai.feature.race.RacePassives.tpGainMult(sp, cat)
                // Potential Unlock: estás USANDO tu potencial, no entrenándolo. Cuenta la forma ACTIVA, nunca tenerla comprada;
                // y no toca la fatiga: quemas lo mismo y te llevas la mitad.
                * (potentialUnlockBonusApplies(sp) ? ServerConfig.potentialUnlockTpMult() : 1.0);
    }

    /** El PL del jugador y el de un mob no están en la misma escala (el suyo es 31-65 % pool de ki, el del mob un 10 %): un combate
     *  igualado da ~0,25 y no 1. Sin el divisor, un zombi calibrado para matarte en 8 golpes contaba como chusma. */
    private static double plFactor(long victimPl, long pl) {
        if (victimPl <= 0) return 1.0;
        return Math.max(ServerConfig.trainingPlRatioFloor(), Math.min(1.0, victimPl / (double) pl / ServerConfig.trainingPlRatioFull()));
    }

    /** Lo que se ganaría AHORA con {@code rawTp} en un minijuego, sin tocar fatiga ni TP. */
    public static int estimatePotential(ServerPlayer sp, double rawTp, TrainingCategory cat) {
        if (rawTp <= 0 || !PlayerStatsAttachment.get(sp).isRaceChosen()) return 0;
        return (int) Math.floor(rawTp * currentEfficiency(sp, cat) * multipliers(sp, cat));
    }

    /** Núcleo: decay de fatiga, eficiencia, diferencia de poder, HTC, pesas, carry y sync.
     *  Devuelve el TP ENTERO concedido en esta llamada (0 si no llegó a sumar nada, p. ej. se
     *  quedó cada cosa en el carry fraccional) — los llamadores de combate lo ignoran, los
     *  minijuegos de Training lo reportan al cliente.
     *  @param cat qué fatiga/carry usar — cada categoría es independiente, ver TrainingCategory. */
    private static int grant(ServerPlayer sp, double rawTp, long victimPl, TrainingCategory cat) {
        return grant(sp, rawTp, victimPl, cat, -1.0, true);
    }

    /** Un premio: se cobra entero, sin mirar la fatiga ni subirla. */
    public static int grantRested(ServerPlayer sp, double rawTp, TrainingCategory cat) {
        return grant(sp, rawTp, 0L, cat, 1.0, false);
    }

    /** Lo que daría {@link #grantRested}, sin darlo. */
    public static int estimateRested(ServerPlayer sp, double rawTp, TrainingCategory cat) {
        if (rawTp <= 0 || !PlayerStatsAttachment.get(sp).isRaceChosen()) return 0;
        return (int) Math.floor(rawTp * multipliers(sp, cat));
    }

    /** @param fixedEfficiency eficiencia impuesta, o negativa para la de la fatiga actual; {@code tires} = suma fatiga. */
    private static int grant(ServerPlayer sp, double rawTp, long victimPl, TrainingCategory cat, double fixedEfficiency,
                             boolean tires) {
        if (rawTp <= 0) return 0;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return 0;
        long pl = Math.max(1, att.getPowerLevelRaw());

        TrainingData td = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        long now = sp.level().getGameTime();

        // Lazy decay: minutos de juego desde el último evento, SOLO de esta categoría.
        if (td.getLastDecayTime(cat) > 0 && now > td.getLastDecayTime(cat)) {
            double minutes = (now - td.getLastDecayTime(cat)) / 1200.0;
            td.setFatigue(cat, td.getFatigue(cat) - ServerConfig.trainingFatigueDecayPerMinute() * minutes);
        }
        td.setLastDecayTime(cat, now);

        double h = ServerConfig.trainingFatigueHalfLife();
        double m = fixedEfficiency >= 0.0 ? fixedEfficiency
                : Math.max(ServerConfig.trainingMinEfficiency(), h / (h + td.getFatigue(cat)));

        double base = rawTp * m * plFactor(victimPl, pl);
        double granted = base * multipliers(sp, cat);

        double total = granted + td.getCarry(cat);
        int whole = (int) Math.floor(total);
        td.setCarry(cat, total - whole);
        // Fatiga sobre la cantidad BASE. Con el Descanso de la Tortuga (leche de Roshi) no se acumula.
        if (tires && !sp.hasEffect(com.hmc.zenkai.registry.ModEffects.TURTLE_REST)) td.setFatigue(cat, td.getFatigue(cat) + base / pl);

        if (whole > 0) {
            // Gancho de addons (TPGainedEvent): puede bonificar, recortar o anular; fatiga y carry ya van con el valor original.
            var tpEvent = new com.hmc.zenkai.api.event.TPGainedEvent(sp, cat.name().toLowerCase(java.util.Locale.ROOT), whole);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(tpEvent);
            whole = tpEvent.isCanceled() ? 0 : Math.max(0, tpEvent.amount());
        }
        if (whole > 0) {
            att.addTP(whole);
            PlayerLifeCycle.syncIfServer(sp);
            feats(sp);
        }
        return whole;
    }

    /** Desde esta g cuenta el logro de la cámara de gravedad. */
    private static final double FEAT_G = 100.0;

    /** Logros por entrenar cargado: con cada pesa y a ×100 en la cámara sin quedar aplastado. */
    private static void feats(ServerPlayer sp) {
        var milestone = com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get();
        for (var weight : WeightSystem.equippedWeights(sp)) {
            milestone.trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.TRAINED_WITH_
                    + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(weight.getItem()).getPath());
        }
        if (com.hmc.zenkai.feature.gravity.GravityFields.chamberG(sp) >= FEAT_G
                && !WeightSystem.isOverloaded(WeightSystem.computeLoad(sp))) {
            milestone.trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.GRAVITY_100);
        }
    }

    /** Lo que daría matar AHORA a una sombra de {@code victimPl} (selector de ShadowTrainingScreen), sin tocar nada. */
    public static int estimateCombatKillReward(ServerPlayer sp, double rawTp, long victimPl) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (rawTp <= 0 || !att.isRaceChosen()) return 0;
        return (int) Math.floor(rawTp * currentEfficiency(sp, TrainingCategory.COMBAT)
                * plFactor(victimPl, Math.max(1, att.getPowerLevelRaw())) * multipliers(sp, TrainingCategory.COMBAT));
    }

    /** Eficiencia por la fatiga de AHORA MISMO, con lo ya descansado pero sin guardarlo: es una consulta y no debe tocar nada. */
    public static double currentEfficiency(ServerPlayer sp, TrainingCategory cat) {
        TrainingData td = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        double h = ServerConfig.trainingFatigueHalfLife(), fatigue = td.getFatigue(cat);
        long last = td.getLastDecayTime(cat), now = sp.level().getGameTime();
        if (last > 0 && now > last) fatigue = Math.max(0.0, fatigue - ServerConfig.trainingFatigueDecayPerMinute() * (now - last) / 1200.0);
        return Math.max(ServerConfig.trainingMinEfficiency(), h / (h + fatigue));
    }

    /**
     * ¿Aplica el bono de `potentialUnlockTpMult()`? Pedido explícito del usuario (2026-09-09):
     * "que el potencial unlocked escale también con las divinas" — antes SOLO se activaba con la
     * forma literal `potential_unlock` (el "así despierta tu Kaiō-shin tu potencial" de Gohan).
     * Ahora también cuenta CUALQUIER forma `divineTier()` (human_god/namek_god/majin_god/
     * ssj_god/ssj_blue/ssj_rose — ver FormDef.divineTier(), el mismo flag mecánico que usaba
     * el aro de aura antiguo, borrado el 2026-10-26; no aura_type). Mismo multiplicador configurado para
     * las dos — no dos números distintos por ahora: separarlos es una decisión de balance que
     * todavía no se ha tomado, esto solo abre la puerta mecánica.
     */
    private static boolean potentialUnlockBonusApplies(ServerPlayer sp) {
        PlayerFormAttachment formAtt = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        if (FormIds.POTENTIAL_UNLOCK.equals(formAtt.getFormId())) return true;
        FormDef def = formAtt.activeDef();
        return def != null && def.hasDivineEnergy();
    }
}