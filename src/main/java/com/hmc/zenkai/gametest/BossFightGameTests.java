package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.PowerLevel;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.BossFight;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.training.TrainingData;
import com.hmc.zenkai.feature.training.TrainingHooks;
import com.hmc.zenkai.feature.weights.WeightSystem;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Jefes: ficha automática, escalado por participantes, reparto del TP, primera vez y recuperación; y la fuerza física. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BossFightGameTests {
    private BossFightGameTests() {}

    private static final ResourceLocation TYPE = ResourceLocation.withDefaultNamespace("warden");

    private static LivingEntity boss(GameTestHelper helper) {
        return helper.spawnWithNoFreeWill(EntityType.WARDEN, new Vec3(2.5, 2.0, 2.5));
    }

    /** Iguala la forma entera y de lo entrenado una parte: algo menos (o, a quien va por debajo, un poco más) que el rival. */
    private static boolean follows(double got, double want) { return got >= want * 0.6 && got <= want * 1.12; }

    private static boolean near(double a, double b, double tolerance) { return Math.abs(a - b) <= tolerance; }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bossesHaveMoreLifeThanAttack(GameTestHelper helper) {
        LivingEntity warden = boss(helper);
        EntityStats st = ZenkaiStats.entityStats(warden);
        helper.assertTrue(BossFight.isBoss(warden) && st != null, "el warden debe ser jefe con stats");
        double hp = warden.getMaxHealth();
        helper.assertTrue(near(st.getBodyMax(), hp * 25 + 10, 2), "cuerpo " + st.getBodyMax());
        helper.assertTrue(near(st.computeMeleeFinal(), hp, 1), "un ataque declarado alto se topa a la vida: " + st.computeMeleeFinal());
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void scaleFollowsTheFighters(GameTestHelper helper) {
        LivingEntity warden = boss(helper);
        EntityStats st = ZenkaiStats.entityStats(warden);
        double base = st.baseStrength(), attack = st.computeMeleeFinal(), guard = st.computeDefenseFinal();
        int body = st.getBodyMax();
        UUID weak = UUID.randomUUID(), strong = UUID.randomUUID();

        st.fight().join(warden, weak, base / 4, base / 4);
        helper.assertTrue(!st.isScaled() && st.getBodyMax() == body, "un rival débil no baja al jefe de su ficha");

        st.addBody(-body / 2);
        st.fight().join(warden, strong, base * 3, base * 3);
        helper.assertTrue(near(st.computeMeleeFinal(), attack, 1), "el ataque sigue al más débil");
        helper.assertTrue(follows(st.computeDefenseFinal(), guard * 3) && st.computeDefenseFinal() > guard, "la defensa sigue al más fuerte: " + st.computeDefenseFinal() / guard);
        double rise = st.computeDefenseFinal() / guard;
        helper.assertTrue(near(st.getBodyMax(), body * rise * 1.6, body * 0.01), "vida como la defensa y ×1,6 por el segundo: " + st.getBodyMax());
        helper.assertTrue(near(st.getBody() / (double) st.getBodyMax(), 0.5, 0.01), "conserva el % de vida");
        helper.assertTrue(near(st.baseStrength(), base, base * 0.01), "la fuerza de la ficha no cambia al escalar");

        // Guardar y cargar a media pelea conserva cuerpo y escala.
        EntityStats loaded = new EntityStats();
        loaded.load(st.save());
        helper.assertTrue(loaded.getBody() == st.getBody() && loaded.getBodyMax() == st.getBodyMax(), "guardar recorta el cuerpo");

        st.fight().expire(st, warden.level().getGameTime() + BossFight.LEAVE_TICKS + 1);
        helper.assertTrue(!st.isScaled() && st.getBodyMax() == body, "sin rivales vuelve a su ficha");

        st.fight().join(warden, strong, base, base * 5000);
        helper.assertTrue(near(st.computeMeleeFinal(), attack * BossFight.MAX_SCALE, 2), "el tope es ×" + BossFight.MAX_SCALE);
        helper.succeed();
    }

    /** Transformarse a media pelea sube al jefe sin tocar su % de vida, y algo el TP; al volver a base baja despacio. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bossRisesWithTheHighestFormUsed(GameTestHelper helper) {
        LivingEntity warden = boss(helper);
        EntityStats st = ZenkaiStats.entityStats(warden);
        double base = st.baseStrength();
        UUID who = UUID.randomUUID();
        st.fight().join(warden, who, base * 2, base * 2);
        st.addBody(-st.getBodyMax() / 4);
        st.fight().record(who, 0.25);
        double pot = com.hmc.zenkai.feature.combat.entity.BossRewards.pot(warden, st, who);
        st.fight().join(warden, who, base * 2, base * 30);
        helper.assertTrue(follows(st.getPowerLevel(), base * 30), "no igualó la forma: " + st.getPowerLevel() / base);
        double peak = st.getPowerLevel();
        helper.assertTrue(near(st.getBody() / (double) st.getBodyMax(), 0.75, 0.01), "el % de vida saltó");
        helper.assertTrue(near(com.hmc.zenkai.feature.combat.entity.BossRewards.pot(warden, st, who), pot, pot * 0.02),
                "transformarse sin pegar no debe subir el TP");
        st.fight().record(who, 0.75);
        double mixed = 0.25 + 0.75 * BossFight.formPay(15);
        helper.assertTrue(near(com.hmc.zenkai.feature.combat.entity.BossRewards.pot(warden, st, who), pot * mixed, pot * 0.02),
                "el plus va por el daño hecho en cada forma");
        st.fight().join(warden, who, base * 2, base * 2);
        helper.assertTrue(near(st.getPowerLevel(), peak, base * 0.01), "volver a base no debe bajarlo en el acto");
        long now = warden.level().getGameTime();
        st.fight().fade(who, base * 2, now);
        helper.assertTrue(!st.fight().fade(who, base * 2, now + BossFight.FADE_AFTER - 1), "baja antes de tiempo");
        helper.assertTrue(st.fight().fade(who, base * 2, now + BossFight.FADE_AFTER), "no empieza a bajar");
        st.fight().settle(st);
        helper.assertTrue(st.getPowerLevel() < peak * 0.96 && st.getPowerLevel() > peak * 0.85, "debe bajar poco a poco: " + st.getPowerLevel() / base);
        for (int i = 0; i < 60; i++) st.fight().fade(who, base * 2, now + BossFight.FADE_AFTER + i);
        st.fight().settle(st);
        helper.assertTrue(near(st.getPowerLevel(), Math.max(base, peak / 15), base * 0.03), "debe acabar en su fuerza actual: " + st.getPowerLevel() / base);
        helper.assertTrue(near(st.getBody() / (double) st.getBodyMax(), 0.75, 0.01), "el % de vida saltó al bajar");
        helper.succeed();
    }

    /** Camino real: un jugador que sube su multiplicador (forma) y vuelve a pegar. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void realTransformationRaisesTheBoss(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        LivingEntity guardian = helper.spawnWithNoFreeWill(EntityType.ELDER_GUARDIAN, new Vec3(2.5, 2.0, 2.5));
        EntityStats st = ZenkaiStats.entityStats(guardian);
        double old = att.getStatMultiplier();
        try {
            int body = st.getBodyMax();
            BossFight.onHit(guardian, sp);
            helper.assertTrue(!st.isScaled(), "un recién creado no sube al jefe");
            att.setStatMultiplier(200.0);
            BossFight.onHit(guardian, sp);
            double reach = BossFight.currentStrength(sp);   // sin Ki Control, la mitad de lo que es
            helper.assertTrue(reach < att.getPowerLevelRaw() && st.isScaled() && st.getBodyMax() > body * 2
                    && follows(st.getPowerLevel(), reach), "marca " + st.getPowerLevel() + " contra " + reach);
        } finally {
            att.setStatMultiplier(old);
        }
        helper.succeed();
    }

    /** El Kaioken sube al jugador y no al jefe: es una apuesta (gasta vida) y debe seguir compensando. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kaiokenDoesNotRaiseTheBoss(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var form = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        LivingEntity guardian = helper.spawnWithNoFreeWill(EntityType.ELDER_GUARDIAN, new Vec3(2.5, 2.0, 2.5));
        EntityStats st = ZenkaiStats.entityStats(guardian);
        double old = att.getStatMultiplier();
        var oldTier = form.getKaioken();
        try {
            double plain = com.hmc.zenkai.feature.mastery.MasteryEffects.formStatFactor(sp);
            var tiers = com.hmc.zenkai.feature.forms.KaiokenTier.values();
            form.setKaioken(tiers[tiers.length - 1]);
            double boosted = com.hmc.zenkai.feature.mastery.MasteryEffects.formStatFactor(sp);
            helper.assertTrue(boosted > plain * 1.05, "el Kaioken no sube al jugador: " + boosted);
            // x200 encima para superar la ficha: con el Kaioken puesto debe contar solo la parte sin él.
            att.setStatMultiplier(200.0 * boosted);
            double expected = att.getPowerLevelWithStatMultiplier(200.0 * plain * BossFight.releaseShare(sp));
            BossFight.onHit(guardian, sp);
            double withKaioken = st.getBodyMax();
            helper.assertTrue(follows(st.getPowerLevel(), expected), "jefe " + st.getPowerLevel() + ", sin Kaioken " + expected);
            st.fight().expire(st, guardian.level().getGameTime() + BossFight.LEAVE_TICKS + 1);
            form.setKaioken(oldTier);
            att.setStatMultiplier(200.0 * plain);
            BossFight.onHit(guardian, sp);
            helper.assertTrue(near(withKaioken, st.getBodyMax(), withKaioken * 0.02), "el Kaioken endurece al jefe: " + withKaioken + " / " + st.getBodyMax());
        } finally {
            form.setKaioken(oldTier);
            att.setStatMultiplier(old);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void sharesFollowDamage(GameTestHelper helper) {
        BossFight fight = new BossFight();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        fight.record(a, 0.6);
        fight.record(b, 0.2);
        helper.assertTrue(near(fight.shares().get(a), 0.6, 1e-9), "lo que quitó otra cosa no se reparte");
        fight.record(a, 0.6);   // el jefe se curó: suman 1,4
        helper.assertTrue(near(fight.shares().get(a) + fight.shares().get(b), 1.0, 1e-9), "las partes no pasan de 1");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bossTpFirstWinAndRecharge(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        TrainingData td = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        double fatigue = td.getFatigue(com.hmc.zenkai.feature.training.TrainingCategory.COMBAT);
        int before = att.getTP();

        var graze = TrainingHooks.grantFromBoss(sp, TYPE, 1000, 0.05);
        helper.assertTrue(graze.first() == 0 && graze.normal() > 0, "con el 5 % del daño no hay premio de primera vez");
        td.setBossLastWin(TYPE.toString(), -1L);
        var first = TrainingHooks.grantFromBoss(sp, TYPE, 1000, 0.5);
        helper.assertTrue(first.first() == 3000, "primera vez = 3 bolsas: " + first.first());
        var again = TrainingHooks.grantFromBoss(sp, TYPE, 1000, 0.5);
        helper.assertTrue(again.first() == 0, "el premio es una sola vez");
        helper.assertTrue(first.mind() == TrainingHooks.BOSS_FIRST_MIND && again.mind() == 0
                && att.flags().getEarnedMind() == TrainingHooks.BOSS_FIRST_MIND, "la MIND del hito es una sola vez");
        helper.assertTrue(near(again.normal(), first.normal() * 0.60, 2), "repetir al momento paga el 60 %: " + again.normal());
        helper.assertTrue(att.getTP() - before == graze.normal() + first.normal() + 3000 + again.normal(), "el TP entregado no cuadra");
        helper.assertTrue(td.getFatigue(com.hmc.zenkai.feature.training.TrainingCategory.COMBAT) == fatigue, "un jefe no cansa");

        TrainingData loaded = new TrainingData();
        loaded.load(td.save());
        helper.assertTrue(loaded.hasBossFirstWin(TYPE.toString())
                && loaded.getBossLastWin(TYPE.toString()) == td.getBossLastWin(TYPE.toString()), "no se guarda la victoria");
        helper.assertTrue(near(TrainingHooks.bossRecharge(TrainingHooks.BOSS_RECHARGE_TICKS / 2), 0.8, 1e-9)
                && TrainingHooks.bossRecharge(TrainingHooks.BOSS_RECHARGE_TICKS) == 1.0, "la recuperación no es lineal hasta 20 min");
        helper.succeed();
    }

    /** Camino real: el golpe de un jugador lo apunta a la pelea, no da TP al momento y la muerte paga. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void realHitsJoinTheFightAndDeathPays(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        LivingEntity warden = boss(helper);
        EntityStats st = ZenkaiStats.entityStats(warden);
        int before = att.getTP();
        var source = sp.damageSources().source(com.hmc.zenkai.registry.ModDamageTypes.KI_BLAST, sp);
        warden.hurt(source, st.getBodyMax() / 2f);
        helper.assertTrue(st.fight().shares().containsKey(sp.getUUID()), "el golpe no anotó el daño");
        helper.assertTrue(att.getTP() == before, "el daño a un jefe no debe pagar al momento");
        warden.invulnerableTime = 0;
        warden.hurt(source, st.getBodyMax() * 50f);
        helper.assertTrue(warden.isDeadOrDying(), "el jefe no murió");
        helper.assertTrue(att.getTP() > before + 3000, "la muerte no pagó: " + (att.getTP() - before));
        helper.succeed();
    }

    /** Cada jefe etiquetado, también los de otros mods instalados: ficha dentro del margen y golpe real que lo apunta y escala. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyTaggedBossGetsASaneSheet(GameTestHelper helper) {
        for (var holder : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                .getTagOrEmpty(com.hmc.zenkai.registry.ModTags.EntityTypes.BOSSES)) {
            if (!(holder.value().create(helper.getLevel()) instanceof LivingEntity le)) continue;
            var id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(le.getType());
            var def = com.hmc.zenkai.feature.combat.entity.EntityStatsManager.get(id);
            if (def != null && def.powerLevel() > 0) continue;   // ficha propia
            EntityStats st = le.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
            st.applyVanilla(le);
            le.setData(ZenkaiDataAttachments.ENTITY_STATS.get(), st);
            double size = Math.max(120.0, le.getMaxHealth());
            Zenkai.LOGGER.info("[BOSS] {} vida {} cuerpo {} ataque {} defensa {} PL {}", id, le.getMaxHealth(), st.getBodyMax(),
                    st.computeMeleeFinal(), st.computeDefenseFinal(), st.getShownPowerLevel());
            helper.assertTrue(near(st.getBodyMax(), size * 25 + 10, 2), id + ": cuerpo " + st.getBodyMax());
            helper.assertTrue(st.computeMeleeFinal() >= size * 0.7 - 1 && st.computeMeleeFinal() <= size + 1, id + ": ataque " + st.computeMeleeFinal());
            double base = st.baseStrength();
            st.fight().join(le, UUID.randomUUID(), base * 2, base * 2);
            helper.assertTrue(st.isScaled() && follows(st.getPowerLevel(), base * 2), id + ": al doble de fuerza no la iguala: " + st.getPowerLevel() / base);
            le.discard();
        }
        helper.succeed();
    }

    /** El ki no ayuda a cargar peso; la fuerza y la constitución sí. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void weightsUsePhysicalPower(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.addTP(1_000_000);
        double base = WeightSystem.playerCapacity(att);
        var ctx = ZenkaiGameTestHelpers.fakeCtx(sp);
        ZenkaiGameTestHelpers.invokeHandler(() -> com.hmc.zenkai.feature.stats.SpendTpPacket.handle(
                new com.hmc.zenkai.feature.stats.SpendTpPacket(ZenkaiAttributes.SPIRIT.name(), 100), ctx));
        helper.assertTrue(near(WeightSystem.playerCapacity(att), base, 1e-6), "SPI no debe subir la carga");
        ZenkaiGameTestHelpers.invokeHandler(() -> com.hmc.zenkai.feature.stats.SpendTpPacket.handle(
                new com.hmc.zenkai.feature.stats.SpendTpPacket(ZenkaiAttributes.STRENGTH.name(), 100), ctx));
        helper.assertTrue(WeightSystem.playerCapacity(att) > base * 1.5, "STR debe subir la carga");

        // Humano equilibrado (coeficientes del simulador): física y total coinciden, así Kaiosama y la HTC no cambian.
        double n = 200, melee = n * 1.15 * 9.8, con = n * 32, def = n * 1.1 * 5.4, ki = n * 1.08 * 4;
        double ratio = PowerLevel.physical(melee, PowerLevel.playerBody(con)) / PowerLevel.compute(melee, con, def, ki, 0);
        helper.assertTrue(near(ratio, 1.0, 0.02), "física / total de un equilibrado = " + ratio);
        helper.succeed();
    }
}
