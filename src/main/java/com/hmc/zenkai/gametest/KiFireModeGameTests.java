package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ai.KiAttackGoal;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.action.ActionPhase;
import com.hmc.zenkai.feature.action.ActionReject;
import com.hmc.zenkai.feature.action.ActionResolver;
import com.hmc.zenkai.feature.action.ActionState;
import com.hmc.zenkai.feature.action.ActionStateServer;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.combat.entity.EntityKiAttack;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiFireMode;
import com.hmc.zenkai.feature.technique.KiStreamServer;
import com.hmc.zenkai.feature.technique.KiTechnique;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Blast de un toque y Ráfaga sostenida (2026-12-22). */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KiFireModeGameTests {
    private KiFireModeGameTests() {}

    private static ServerPlayer fighter(GameTestHelper helper, KiTechniqueType type) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        CombatModeServerState.update(sp, true);
        KiCombatServer.resetCooldowns(sp.getUUID());
        ActionStateServer.clear(sp);
        att.techniques().unlock(type);
        att.techniques().addSlot(new KiTechnique("t", type, 0xFFFFFF, 1, TechniqueEffect.NONE, null, null, 1));
        att.addEnergy(1_000_000);
        return sp;
    }

    private static int slot(ServerPlayer sp) { return PlayerStatsAttachment.get(sp).techniques().slotCount() - 1; }

    private static List<KiProjectileEntity> shots(Entity owner) {
        return owner.level().getEntitiesOfClass(KiProjectileEntity.class, owner.getBoundingBox().inflate(64), p -> p.getOwner() == owner && !p.isRemoved());
    }

    private static void tap(GameTestHelper helper, ServerPlayer sp, ActionReject want, int visual) {
        var got = ActionResolver.releaseKi(sp, slot(sp)).reject();
        helper.assertTrue(got == want, "toque: " + got + ", se esperaba " + want);
        if (want == ActionReject.OK) helper.assertTrue(ActionStateServer.get(sp).visual() == visual, "mano " + ActionStateServer.get(sp).visual());
        shots(sp).forEach(Entity::discard);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void blastFiresThreeTapsWithoutCharging(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper, KiTechniqueType.BLAST);
        helper.assertTrue(ActionResolver.startKiCharge(sp, slot(sp)).reject() == ActionReject.NO_CHARGE, "un toque no se carga");
        tap(helper, sp, ActionReject.OK, 1);
        tap(helper, sp, ActionReject.ON_COOLDOWN, 0);
        helper.runAfterDelay(4, () -> tap(helper, sp, ActionReject.OK, 2));
        helper.runAfterDelay(8, () -> tap(helper, sp, ActionReject.OK, 1));
        helper.runAfterDelay(12, () -> tap(helper, sp, ActionReject.ON_COOLDOWN, 0));
        helper.runAfterDelay(24, () -> {
            tap(helper, sp, ActionReject.OK, ActionStateServer.get(sp).isNone() ? 1 : 2);
            CombatModeServerState.update(sp, false);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void burstStreamsUntilTheKiRunsOut(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper, KiTechniqueType.BURST);
        var att = PlayerStatsAttachment.get(sp);
        var speed = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        double walk = speed.getValue();
        helper.assertTrue(ActionResolver.startKiCharge(sp, slot(sp)).reject() == ActionReject.OK, "no empezó");
        ActionState st = ActionStateServer.get(sp);
        helper.assertTrue(KiStreamServer.isStream(st) && speed.getValue() < walk, "chorro abierto y más lento");

        int first = KiCombatServer.chargeTicksFor(KiTechniqueType.BURST, 1), before = att.getEnergy();
        for (int i = 1; i < first + 5 * KiFireMode.STREAM_TICKS; i++) KiStreamServer.tick(sp, att, st, st.startTick() + i);
        helper.assertTrue(shots(sp).size() == 5, "bolas: " + shots(sp).size());
        helper.assertTrue(att.getEnergy() < before, "cada bola cobra");
        shots(sp).forEach(Entity::discard);

        // Sin ki se corta solo, devuelve la velocidad y empieza a enfriar.
        ActionState old = new ActionState(st.type(), st.phase(), st.startTick() - first - 3L, st.payload(), st.visual());
        ActionStateServer.set(sp, old);
        KiStreamServer.begun(sp);
        KiCombatServer.resetCooldowns(sp.getUUID());
        att.addEnergy(-att.getEnergy());
        KiStreamServer.tick(sp, att, old, old.startTick() + first);
        helper.assertTrue(ActionStateServer.get(sp).phase() == ActionPhase.RELEASING, "sin ki se acaba");
        helper.assertTrue(speed.getValue() == walk, "la velocidad no volvió");
        helper.assertTrue(!KiCombatServer.isReady(sp, slot(sp)), "enfría al acabar");
        helper.assertTrue(shots(sp).isEmpty(), "sin ki no sale nada");
        CombatModeServerState.update(sp, false);
        helper.succeed();
    }

    /** Sin maestría, a tamaño 1 y a 12 bloques, el chorro acierta casi siempre a un blanco de una persona; con maestría, siempre. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void burstGoesWhereTheCrosshairPoints(GameTestHelper helper) {
        helper.assertTrue(com.hmc.zenkai.feature.technique.KiFirePacket.streamSpread(0) > 5 * com.hmc.zenkai.feature.technique.KiFirePacket.streamSpread(100),
                "la maestría no cierra el chorro");
        double[] rate = new double[2];
        for (int master = 0; master < 2; master++) {
            ServerPlayer sp = fighter(helper, KiTechniqueType.BURST);
            Vec3 at = helper.absoluteVec(new Vec3(2.5, 30.0, 2.5));
            sp.moveTo(at.x, at.y, at.z, 0f, 0f);
            var target = ZenkaiGameTestHelpers.zombie(helper, new Vec3(2.5, 30.0, 2.5));
            target.setPos(at.add(0, 0, 12));
            Vec3 to = target.getBoundingBox().getCenter().subtract(sp.getEyePosition());
            sp.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.z)));
            var att = PlayerStatsAttachment.get(sp);
            if (master == 1) att.addTechniqueMastery(KiTechniqueType.BURST.name(), 100f);
            ActionResolver.startKiCharge(sp, slot(sp));
            ActionState st = ActionStateServer.get(sp);
            int first = KiCombatServer.chargeTicksFor(KiTechniqueType.BURST, 1), hits = 0, n = 0;
            double height = 0.0;
            for (int i = 0; n < 200 && i < 3000; i++) {
                att.addEnergy(1_000_000);
                KiStreamServer.tick(sp, att, st, st.startTick() + first + i);
                for (KiProjectileEntity k : shots(sp)) {
                    n++;
                    Vec3 c = k.position().add(0, k.getBbHeight() * 0.5, 0);
                    Vec3 v = k.getDeltaMovement();
                    height += c.y + v.y / v.z * (target.getZ() - c.z) - target.getBoundingBox().getCenter().y;
                    if (target.getBoundingBox().inflate(k.getBbWidth() * 0.5).clip(c, c.add(k.getDeltaMovement().normalize().scale(16))).isPresent()) hits++;
                    k.discard();
                }
            }
            rate[master] = hits / (double) n;
            helper.assertTrue(Math.abs(height / n) < 0.3, "el chorro pasa a " + height / n + " bloques de donde apunta la mira");
            target.discard();
            CombatModeServerState.update(sp, false);
            ActionStateServer.clear(sp);
        }
        Zenkai.LOGGER.info("[rafaga] aciertos a 12 bloques: sin maestria {}, con maestria {}", rate[0], rate[1]);
        helper.assertTrue(rate[0] > 0.6, "sin maestría acierta " + rate[0]);
        helper.assertTrue(rate[1] > 0.98, "con maestría acierta " + rate[1]);
        helper.succeed();
    }

    /** Cualquier ataque que viaja llega al punto de la mira, salga de la mano que salga, y el de un NPC, al pecho. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyShotGoesWhereTheCrosshairPoints(GameTestHelper helper) {
        for (KiTechniqueType type : KiTechniqueType.values()) {
            if (!type.travels() || type.defensive() || type.fireMode() == KiFireMode.STREAM || type == KiTechniqueType.SPIRIT_BOMB) continue;
            ServerPlayer sp = fighter(helper, type);
            Vec3 at = helper.absoluteVec(new Vec3(2.5, 30.0, 2.5));
            sp.moveTo(at.x, at.y, at.z, 0f, 0f);
            var target = ZenkaiGameTestHelpers.zombie(helper, new Vec3(2.5, 30.0, 2.5));
            target.setPos(at.add(0, 0, 8));
            KiTechnique tech = PlayerStatsAttachment.get(sp).techniques().slot(slot(sp));
            com.hmc.zenkai.feature.technique.KiFirePacket.execute(sp, PlayerStatsAttachment.get(sp), tech, slot(sp), 1.0, 1.0, 0, TechniqueEffect.NONE);
            var mine = shots(sp);
            helper.assertTrue(!mine.isEmpty(), type + ": no salió nada");
            double off = heightAt(mine.get(0), target) - sp.getEyeY();
            helper.assertTrue(Math.abs(off) < 0.1, type + ": pasa a " + off + " bloques de la mira");
            mine.forEach(Entity::discard);

            KiProjectileEntity npc = com.hmc.zenkai.content.entity.ai.NpcKiFire.fire(target, type, 1, 0xFFFFFF, -1, 1.0, 100,
                    com.hmc.zenkai.feature.technique.TechniquePosition.RIGHT_HAND, com.hmc.zenkai.feature.technique.KiAim.chest(sp), 0.0);
            double chest = heightAt(npc, sp) - sp.getY();
            helper.assertTrue(chest > 1.1 && chest < 1.5, type + ": el NPC tira a " + chest + " bloques del suelo");
            npc.discard();
            target.discard();
            CombatModeServerState.update(sp, false);
            ActionStateServer.clear(sp);
        }
        helper.succeed();
    }

    /** Una esfera grande que sale de encima de la cabeza llega a un rival a la misma altura sin estallar en el suelo que roza. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bigBallReachesALevelTarget(GameTestHelper helper) {
        for (KiTechniqueType type : new KiTechniqueType[]{KiTechniqueType.SUPERNOVA, KiTechniqueType.DEATH_BALL, KiTechniqueType.BIG_BLAST}) {
            ServerPlayer sp = fighter(helper, type);
            Vec3 at = helper.absoluteVec(new Vec3(2.5, 30.0, 2.5));
            var floor = net.minecraft.core.BlockPos.containing(at).below();
            var tiles = net.minecraft.core.BlockPos.betweenClosedStream(floor.offset(-2, 0, 0), floor.offset(2, 0, 16)).map(net.minecraft.core.BlockPos::immutable).toList();
            tiles.forEach(p -> helper.getLevel().setBlock(p, net.minecraft.world.level.block.Blocks.BEDROCK.defaultBlockState(), 2));
            sp.moveTo(at.x, at.y, at.z, 0f, 2f);
            var target = ZenkaiGameTestHelpers.zombie(helper, new Vec3(2.5, 30.0, 2.5));
            target.setPos(at.add(0, 0, 12));
            KiTechnique tech = PlayerStatsAttachment.get(sp).techniques().slot(slot(sp));
            com.hmc.zenkai.feature.technique.KiFirePacket.execute(sp, PlayerStatsAttachment.get(sp), tech, slot(sp), 1.0, 1.0, 0, TechniqueEffect.NONE);
            var mine = shots(sp);
            helper.assertTrue(!mine.isEmpty(), type + ": no salió nada");
            KiProjectileEntity ball = mine.get(0);
            for (int i = 0; i < 60 && !ball.isRemoved(); i++) ball.tick();
            double gap = target.getZ() - ball.getZ();
            tiles.forEach(p -> helper.getLevel().setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2));
            ball.discard();
            target.discard();
            // Fuera del sitio: la bola siguiente nacería encima de este jugador.
            sp.moveTo(at.x + 40, at.y, at.z);
            helper.assertTrue(gap < 3.5, type + ": estalla a " + gap + " bloques del rival");
            CombatModeServerState.update(sp, false);
            ActionStateServer.clear(sp);
        }
        helper.succeed();
    }

    /** Altura a la que pasará el proyectil cuando llegue a la cara más cercana (jugador) o al centro (NPC) del blanco. */
    private static double heightAt(KiProjectileEntity k, Entity target) {
        Vec3 c = k.getBoundingBox().getCenter(), v = k.getDeltaMovement();
        double z = target.getZ() - (target instanceof ServerPlayer ? 0.0 : target.getBbWidth() * 0.5);
        return c.y + v.y / v.z * (z - c.z);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void npcFiresTheWholeVolley(GameTestHelper helper) {
        var target = ZenkaiGameTestHelpers.zombie(helper, new Vec3(4.5, 2.0, 2.5));
        for (KiTechniqueType type : new KiTechniqueType[]{KiTechniqueType.BLAST, KiTechniqueType.BURST}) {
            var mob = helper.spawnWithNoFreeWill(ModEntities.ANGEL.get(), new Vec3(1.5, 2.0, 2.5));
            mob.setTarget(target);
            var goal = new KiAttackGoal<>(mob, List.of(new EntityKiAttack(type, 1, 0xFFFFFF, 100, 32, 1.0)), 1.0);
            helper.assertTrue(goal.canUse(), "el NPC no pudo empezar");
            goal.start();
            for (int i = 0; i < 300 && goal.canContinueToUse(); i++) goal.tick();
            goal.stop();
            int want = type == KiTechniqueType.BLAST ? type.charges() : KiFireMode.NPC_STREAM_SHOTS;
            int got = helper.getLevel().getEntitiesOfClass(KiProjectileEntity.class, new AABB(mob.blockPosition()).inflate(8), p -> p.getOwner() == mob).size();
            shots(mob).forEach(Entity::discard);
            helper.assertTrue(got == want, type + ": " + got + " tiros, se esperaban " + want);
            helper.assertTrue(!goal.canUse(), "tras la salva enfría");
            mob.discard();
        }
        target.discard();
        helper.succeed();
    }

    /** Dos tiros seguidos entran los dos: la invulnerabilidad de vainilla se comía el segundo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chainedShotsAllLand(GameTestHelper helper) {
        var target = ZenkaiGameTestHelpers.zombie(helper, new Vec3(3.5, 2.0, 2.5));
        target.setNoAi(true);
        Vec3 at = target.getBoundingBox().getCenter();
        for (int i = 0; i < 2; i++) {
            KiProjectileEntity k = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), helper.getLevel());
            k.configure(null, KiTechniqueType.BLAST, 0xFFFFFF, 1, 3.0, 40, TechniqueEffect.NONE);
            k.setPos(at.x - 1.5 - i * 1.0, at.y - k.getBbHeight() * 0.5, at.z);
            k.setDeltaMovement(new Vec3(1.0, 0, 0));
            helper.getLevel().addFreshEntity(k);
        }
        float[] seen = {target.getHealth(), 0};
        helper.onEachTick(() -> {
            if (target.getHealth() < seen[0] - 0.01f) { seen[0] = target.getHealth(); seen[1]++; }
        });
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(seen[1] == 2, "golpes que entraron: " + (int) seen[1]);
            target.discard();
            helper.succeed();
        });
    }
}
