package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.tick.OverlayMetersSystem;
import com.hmc.zenkai.feature.combat.ParryServer;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Dominio del Ultra Instinto: cuánto esquiva, cuánto aguanta el ojo y el parry automático. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltraInstinctGameTests {
    private UltraInstinctGameTests() {}

    private static void form(ServerPlayer sp, net.minecraft.resources.ResourceLocation id) {
        sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(id);
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 0.01; }

    /** Esquive de 40 a 90 % y ojo de cuatro veces más aguante con el Dominio lleno; con solo el interruptor, techo de 60 %. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dominionSetsDodgeAndEye(GameTestHelper helper) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(ZenkaiGameTestHelpers.raceChosenPlayer(helper));
        PlayerStateFlags f = att.flags();
        f.setUiDominion(0);
        helper.assertTrue(near(OverlayMetersSystem.dodgeChance(att, true), 40) && near(OverlayMetersSystem.eyeRelief(att), 1)
                && OverlayMetersSystem.counterChance(att) == 0, "Sin Dominio: 40 %, ojo normal y sin contraataque");
        f.setUiDominion(50);
        helper.assertTrue(near(OverlayMetersSystem.dodgeChance(att, true), 65) && near(OverlayMetersSystem.counterChance(att), 20), "Con 50");
        f.setUiDominion(100);
        helper.assertTrue(near(OverlayMetersSystem.dodgeChance(att, true), 90) && near(OverlayMetersSystem.dodgeChance(att, false), 60)
                && near(OverlayMetersSystem.counterChance(att), 50) && near(OverlayMetersSystem.eyeRelief(att), 0.25), "Con 100");
        PlayerStateFlags copy = new PlayerStateFlags();
        copy.load(f.save());
        helper.assertTrue(near(copy.getUiDominion(), 100), "El Dominio no se guarda");
        helper.succeed();
    }

    /** Solo enseñan los golpes pesados de quien pelea de verdad, y la Señal se queda en la mitad. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dominionGrowsOnlyAgainstRealFighters(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStateFlags f = PlayerStatsAttachment.get(sp).flags();
        var fighter = helper.spawnWithNoFreeWill(ModEntities.SAIBAMAN.get(), new BlockPos(1, 2, 1));
        var dummy = helper.spawnWithNoFreeWill(ModEntities.TRAINING_DUMMY.get(), new BlockPos(2, 2, 1));
        form(sp, FormIds.ULTRA_INSTINCT_SIGN);
        f.setUiDominion(10);
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, dummy, 3) == 0, "El muñeco no enseña");
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, fighter, 0.9) == 0, "Un golpe flojo no enseña");
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, fighter, 2) > 0, "Un golpe pesado enseña");
        f.setUiDominion(50);
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, fighter, 3) == 0, "La Señal llega hasta 50");
        form(sp, FormIds.ULTRA_INSTINCT);
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, fighter, 3) > 0, "El Dominado sigue subiendo");
        helper.succeed();
    }

    /** Abre al rival y arma el golpe sin devolver daño; contra un contraataque ya armado o un muñeco, nada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void autoParryOpensTheRivalWithoutLoops(GameTestHelper helper) {
        ServerPlayer a = ZenkaiGameTestHelpers.raceChosenPlayer(helper), b = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var fighter = helper.spawnWithNoFreeWill(ModEntities.SAIBAMAN.get(), new BlockPos(1, 2, 1));
        var dummy = helper.spawnWithNoFreeWill(ModEntities.TRAINING_DUMMY.get(), new BlockPos(2, 2, 1));
        var sources = helper.getLevel().damageSources();
        helper.assertTrue(!ParryServer.autoCounter(a, sources.mobAttack(dummy)), "Un muñeco no se abre");
        helper.assertTrue(!ParryServer.autoCounter(a, sources.explosion(null, fighter)), "Una explosión no se contraataca");
        float before = fighter.getHealth();
        helper.assertTrue(ParryServer.autoCounter(a, sources.mobAttack(fighter)), "Debe abrir al rival");
        helper.assertTrue(!StunState.isStunned(fighter) && fighter.getHealth() < before && fighter.getDeltaMovement().horizontalDistanceSqr() > 0,
                "Golpea flojo y empuja, sin aturdir");
        helper.assertTrue(ParryServer.isCountering(a), "Mientras dura el gesto no puede atacar");
        helper.assertTrue(!ParryServer.autoCounter(b, a.damageSources().source(com.hmc.zenkai.registry.ModDamageTypes.PARRY, a)),
                "A un contraataque no se le contesta con otro");
        var other = helper.spawnWithNoFreeWill(ModEntities.SAIBAMAN.get(), new BlockPos(1, 2, 2));
        float hp = other.getHealth();
        helper.assertTrue(ParryServer.autoParry(b, sources.mobAttack(other)) && StunState.isStunned(other) && other.getHealth() == hp
                && ParryServer.counterReady(b), "El parry automático aturde, no devuelve daño y arma el siguiente golpe");
        helper.succeed();
    }

    /** Un aturdimiento que llega dentro del propio golpe (el parry) no puede vaciar la meta a media función: tumbaba el servidor. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void parryDuringNpcStrikeDoesNotCrash(GameTestHelper helper) {
        var attacker = helper.spawnWithNoFreeWill(ModEntities.SAIBAMAN.get(), new BlockPos(1, 2, 1));
        var victim = helper.spawnWithNoFreeWill(ModEntities.SAIBAMAN.get(), new BlockPos(2, 2, 1));
        var goal = new com.hmc.zenkai.content.entity.ai.PhysicalAttackGoal<>(attacker, java.util.List.of(
                new com.hmc.zenkai.feature.combat.entity.EntityPhysicalAttack(
                        com.hmc.zenkai.feature.technique.PhysicalTechnique.HEAVY_BLOW, 20, 6.0, 1.0)), 1.0);
        attacker.goalSelectorView().addGoal(1, goal);
        var wrapped = attacker.goalSelectorView().getAvailableGoals().stream().filter(g -> g.getGoal() == goal).findFirst().orElseThrow();
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent> parry = e -> {
            if (e.getEntity() == victim) StunState.apply(attacker, 12);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(parry);
        try {
            attacker.setTarget(victim);
            helper.assertTrue(wrapped.canUse(), "La meta no arranca");
            wrapped.start();
            for (int i = 0; i < 100 && !StunState.isStunned(attacker); i++) wrapped.tick();
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(parry);
        }
        helper.assertTrue(StunState.isStunned(attacker), "El golpe no llegó a salir");
        // Un golpe esquivado o parado tampoco empuja.
        ParryServer.markAvoided(victim);
        var before = victim.getDeltaMovement();
        victim.knockback(1.0, 1.0, 0.0);
        helper.assertTrue(victim.getDeltaMovement().equals(before), "El golpe evitado no debe empujar");
        helper.succeed();
    }
}
