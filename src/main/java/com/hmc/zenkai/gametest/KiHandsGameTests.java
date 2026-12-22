package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ai.KiAttackGoal;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.action.ActionReject;
import com.hmc.zenkai.feature.action.ActionResolver;
import com.hmc.zenkai.feature.action.ActionState;
import com.hmc.zenkai.feature.action.ActionStateServer;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.combat.GuardHands;
import com.hmc.zenkai.feature.combat.entity.EntityKiAttack;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiTechnique;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueAnimSet;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.feature.technique.TechniquePosition;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Regla de manos de las técnicas de ki (V4, 2026-12-22) y el disparo único de los NPC. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KiHandsGameTests {
    private KiHandsGameTests() {}

    private static final ItemStack SWORD = new ItemStack(Items.IRON_SWORD), TORCH = new ItemStack(Items.TORCH);

    private static void hold(ServerPlayer sp, ItemStack main, ItemStack off) {
        sp.setItemInHand(InteractionHand.MAIN_HAND, main.copy());
        sp.setItemInHand(InteractionHand.OFF_HAND, off.copy());
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void whatYouHoldDecidesHowTheKiComesOut(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var right = TechniquePosition.RIGHT_HAND;
        hold(sp, SWORD, TORCH);
        for (var p : List.of(TechniquePosition.MOUTH, TechniquePosition.FOREHEAD, TechniquePosition.EYES)) {
            helper.assertTrue(GuardHands.kiHands(sp, p) == GuardHands.KiHands.FREE, p + " no usa las manos");
        }
        helper.assertTrue(GuardHands.kiHands(sp, right) == GuardHands.KiHands.BUSY, "con las dos ocupadas, una mano no sale");
        helper.assertTrue(GuardHands.kiHands(sp, TechniquePosition.BOTH_HANDS) == GuardHands.KiHands.STOW, "a dos manos se guarda");
        hold(sp, SWORD, ItemStack.EMPTY);
        helper.assertTrue(GuardHands.kiHands(sp, right) == GuardHands.KiHands.OTHER, "con espada sale por la otra");
        hold(sp, ItemStack.EMPTY, TORCH);
        helper.assertTrue(GuardHands.kiHands(sp, right) == GuardHands.KiHands.FREE, "la antorcha en la secundaria no estorba");
        // Cada set de una mano tiene reflejo, y el reflejo cambia de mano; los demás se quedan igual.
        for (TechniqueAnimSet s : TechniqueAnimSet.values()) {
            int m = TechniqueAnimSet.mirror(s.number());
            var p = TechniqueAnimSet.positionOf(m);
            helper.assertTrue(s.position() == right ? p == TechniquePosition.LEFT_HAND
                    : s.position() == TechniquePosition.LEFT_HAND ? p == right : m == s.number(), "reflejo de " + s + " = " + m);
            String clip = "ki_attack_" + TechniqueAnimSet.base(m) + (TechniqueAnimSet.isMirrored(m) ? "_lefty" : "");
            helper.assertTrue(com.hmc.zenkai.feature.action.AnimTimeline.lengthTicks(clip, "zenkai." + clip + "_release") > 0,
                    "falta el clip " + clip);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void stowingCostsTicksAndTheOtherHandFires(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        CombatModeServerState.update(sp, true);
        att.techniques().unlock(KiTechniqueType.WAVE);
        att.techniques().addSlot(new KiTechnique("una", KiTechniqueType.WAVE, 0xFFFFFF, 1, TechniqueEffect.NONE, null, null, 4));
        att.techniques().addSlot(new KiTechnique("dos", KiTechniqueType.WAVE, 0xFFFFFF, 1, TechniqueEffect.NONE, null, null, 5));
        int one = att.techniques().slotCount() - 2, two = one + 1;
        int min = (int) Math.ceil(KiTechniqueType.MIN_CHARGE * KiCombatServer.chargeTicksFor(KiTechniqueType.WAVE, 1)) + 1;

        // Dos manos con espada: cargar lo justo no llega, porque los primeros ticks son guardarla.
        hold(sp, SWORD, ItemStack.EMPTY);
        fire(helper, sp, two, min, ActionReject.UNDERCHARGED);
        fire(helper, sp, two, min + GuardHands.STOW_TICKS, ActionReject.OK);
        helper.assertTrue(sp.getMainHandItem().is(Items.IRON_SWORD), "el inventario no se toca");

        // Una mano con espada: sale por la izquierda, sin espera.
        KiProjectileEntity k = fire(helper, sp, one, min, ActionReject.OK);
        Vec3 left = Vec3.directionFromRotation(0f, sp.getYRot() - 90f);
        helper.assertTrue(k.getBoundingBox().getCenter().subtract(sp.position()).dot(left) > 0.2, "no salió de la mano izquierda");
        k.discard();
        CombatModeServerState.update(sp, false);
        helper.succeed();
    }

    private static KiProjectileEntity fire(GameTestHelper helper, ServerPlayer sp, int slot, int ticks, ActionReject want) {
        KiCombatServer.resetCooldowns(sp.getUUID());
        ActionStateServer.clear(sp);
        PlayerStatsAttachment.get(sp).addEnergy(1_000_000);
        var started = ActionResolver.startKiCharge(sp, slot);
        helper.assertTrue(started.reject() == ActionReject.OK, "no empezó a cargar: " + started.reject());
        ActionState st = ActionStateServer.get(sp);
        ActionStateServer.set(sp, new ActionState(st.type(), st.phase(), st.startTick() - ticks, st.payload(), st.visual()));
        var got = ActionResolver.releaseKi(sp, slot).reject();
        helper.assertTrue(got == want, "slot " + slot + " a " + ticks + " ticks: " + got + ", se esperaba " + want);
        var shots = sp.level().getEntitiesOfClass(KiProjectileEntity.class, sp.getBoundingBox().inflate(6), p -> p.getOwner() == sp && !p.isRemoved());
        if (want != ActionReject.OK) return null;
        helper.assertTrue(shots.size() == 1, "proyectiles: " + shots.size());
        if (slot == PlayerStatsAttachment.get(sp).techniques().slotCount() - 1) shots.getFirst().discard();
        return shots.getFirst();
    }

    /** El selector sigue llamando a tick() después de disparar: antes cada ataque salía dos veces. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void npcFiresOncePerAttack(GameTestHelper helper) {
        var mob = helper.spawnWithNoFreeWill(ModEntities.ANGEL.get(), new Vec3(1.5, 2.0, 2.5));
        var target = ZenkaiGameTestHelpers.zombie(helper, new Vec3(4.5, 2.0, 2.5));
        mob.setTarget(target);
        var goal = new KiAttackGoal<>(mob, List.of(new EntityKiAttack(KiTechniqueType.WAVE, 1, 0xFFFFFF, 100, 32, 1.0)), 1.0);
        helper.assertTrue(goal.canUse(), "el NPC no pudo empezar");
        goal.start();
        for (int i = 0; i < 200; i++) goal.tick();
        goal.stop();
        var shots = helper.getLevel().getEntitiesOfClass(KiProjectileEntity.class, new AABB(mob.blockPosition()).inflate(6),
                p -> p.getOwner() == mob);
        shots.forEach(KiProjectileEntity::discard);
        helper.assertTrue(shots.size() == 1, "disparó " + shots.size() + " veces");
        helper.assertTrue(mob.isPlanted(), "tras soltar un haz se queda plantado");
        mob.discard();
        target.discard();
        helper.succeed();
    }
}
