package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.action.ActionReject;
import com.hmc.zenkai.feature.action.ActionResolver;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.combat.GrabRules;
import com.hmc.zenkai.feature.combat.HumanMeteor;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Agarre de dos: poder, aguante, apretón y arrollar (2026-12-22). */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GrabGameTests {
    private GrabGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void powerDecidesTheGrab(GameTestHelper helper) {
        helper.assertTrue(near(GrabRules.baseZone(1), 0.20) && near(GrabRules.baseZone(0.01), 0.14) && near(GrabRules.baseZone(100), 0.35), "zona por poder");
        helper.assertTrue(GrabRules.checksNeeded(1, 2) == 2 && GrabRules.checksNeeded(5, 2) == 1, "muy superior: un tirón");
        helper.assertTrue(GrabRules.mobHoldTicks(0.01) == 300 && GrabRules.mobHoldTicks(1) == 50 && GrabRules.mobHoldTicks(1000) == 15, "duración en mobs");
        helper.assertTrue(GrabRules.zone(1, GrabRules.SQUEEZE_HIT, 0) < 0.2, "apretón");
        helper.assertTrue(near(GrabRules.zone(1, 1, 1), 0.25) && near(GrabRules.zone(1, 1, 50), 0.35), "ayuda por fallar, con tope");
        for (double r : new double[]{1e-9, 1, 1e9}) for (int m = 0; m < 9; m++) for (double s : new double[]{0.7, 1, 1.3}) {
            double z = GrabRules.zone(r, s, m);
            helper.assertTrue(z >= 0.10 && z <= 0.45, "zona fuera de límites: " + z);
        }
        helper.succeed();
    }

    /** Sujetar cobra cada vez más, y sin aguante se suelta solo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "grab_stamina")
    public static void holdingCostsStaminaUntilItLetsGo(GameTestHelper helper) {
        ServerPlayer sp = grappler(helper);
        var att = PlayerStatsAttachment.get(sp);
        LivingEntity pig = weak(helper, 4.0);
        grab(helper, sp);
        int full = att.getStamina();
        for (int i = 0; i < 20; i++) tick(sp);
        int early = full - att.getStamina();
        helper.assertTrue(early > 0 && PhysicalCombatServer.isHolding(sp), "sujetar no cobró: " + early);
        att.addStamina(-att.getStamina());
        for (int i = 0; i < 11; i++) tick(sp);
        boolean gone = !PhysicalCombatServer.isHolding(sp) && !PhysicalCombatServer.isHeld(pig);
        pig.discard();
        done(sp);
        helper.assertTrue(gone, "sin aguante sigue sujetando");
        helper.assertTrue(GrabRules.holdCostPerSecond(200) > GrabRules.holdCostPerSecond(0)
                && GrabRules.holdCostPerSecond(1_000_000) <= 0.15, "el coste no crece o no tiene tope");
        helper.succeed();
    }

    /** Una sombra juega la barra sola, y acaba soltándose. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "grab_shadow", timeoutTicks = 700)
    public static void aGrabbedShadowPlaysTheBar(GameTestHelper helper) {
        ServerPlayer sp = grappler(helper);
        var shadow = ModEntities.SHADOW_CLONE.get().create(helper.getLevel());
        shadow.setNoAi(true);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 4.0));
        shadow.moveTo(at.x, at.y, at.z);
        helper.getLevel().addFreshEntity(shadow);
        grab(helper, sp);
        int[] ticks = {0, 0};
        helper.onEachTick(() -> {
            if (!PhysicalCombatServer.isHolding(sp)) return;
            ticks[0]++;
            PlayerStatsAttachment.get(sp).addStamina(1_000_000);
            com.hmc.zenkai.util.MinigameClock.skip(1.0);
            int state = PhysicalCombatServer.squeezeStateForTest(sp), index = state >> 1;
            if (index >= 0) PhysicalCombatServer.onSqueeze(sp, index, 1000f);
            // Primer intento: solo avisos del cliente, sin golpe. Desde el segundo, golpea de verdad.
            if (index >= 1) {
                sp.attack(shadow);
            }
            state = PhysicalCombatServer.squeezeStateForTest(sp);
            if (index == 0 && (state & 1) == 1) helper.fail("apretó sin golpear");
            if (index >= 1 && (state & 1) == 1) ticks[1]++;
            tick(sp);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ticks[0] > 5 && !PhysicalCombatServer.isHeld(shadow), "sigue sujeta tras " + ticks[0]);
            helper.assertTrue(ticks[1] > 0, "los golpes no aprietan");
            shadow.discard();
            done(sp);
        });
    }

    /** El lanzado atraviesa a los más débiles, cada uno cobra una vez, y llega más flojo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "meteor_bowl")
    public static void thrownRivalBowlsOverWeakerOnes(GameTestHelper helper) {
        LivingEntity attacker = strong(helper, 0.5, 0.5), thrown = strong(helper, 0.8, 2.5), pig = weak(helper, new Vec3(3.0, 2.0, 2.5));
        thrown.setNoGravity(true);
        int[] hits = {0, 0};
        double[] force = {1.0};
        Vec3 dir = helper.absoluteVec(new Vec3(1, 0, 0)).subtract(helper.absoluteVec(Vec3.ZERO));
        HumanMeteor.launch(thrown, attacker, dir, 8, (victim, other, f) -> {
            if (victim == null && other == pig) { hits[0]++; force[0] = f; }
            else if (other == pig) hits[1]++;
        });
        helper.runAfterDelay(15, () -> {
            pig.discard(); thrown.discard(); attacker.discard();
            helper.assertTrue(hits[0] == 1 && hits[1] == 0, "arrollado " + hits[0] + " veces, estrellado contra él " + hits[1]);
            helper.assertTrue(force[0] >= 0.6 && force[0] <= 1.0, "fuerza " + force[0]);
            helper.succeed();
        });
    }

    // ── utilidades ───────────────────────────────────────────────────────────

    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

    private static ServerPlayer grappler(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        sp.moveTo(at.x, at.y, at.z, 0f, 0f);
        ZenkaiGameTestHelpers.invokeHandler(() -> CombatModeServerState.update(sp, true));
        var att = PlayerStatsAttachment.get(sp);
        att.techniques().unlock(PhysicalTechnique.GRAB);
        att.addStamina(1_000_000);
        return sp;
    }

    private static void grab(GameTestHelper helper, ServerPlayer sp) {
        ActionReject[] r = {null};
        ZenkaiGameTestHelpers.invokeHandler(() -> r[0] = ActionResolver.firePhysical(sp, PhysicalTechnique.GRAB).reject());
        helper.assertTrue(r[0] == ActionReject.OK && PhysicalCombatServer.isHolding(sp), "no agarró: " + r[0]);
    }

    private static void tick(ServerPlayer sp) {
        ZenkaiGameTestHelpers.invokeHandler(() -> PhysicalCombatServer.onPlayerTick(new PlayerTickEvent.Post(sp)));
    }

    private static void done(ServerPlayer sp) {
        PhysicalCombatServer.clear(sp.getUUID());
        CombatModeServerState.update(sp, false);
        sp.discard();
    }

    private static LivingEntity weak(GameTestHelper helper, double z) { return weak(helper, new Vec3(2.5, 2.0, z)); }

    private static LivingEntity weak(GameTestHelper helper, Vec3 at) {
        return helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.PIG, at);
    }

    private static LivingEntity strong(GameTestHelper helper, double x, double z) {
        LivingEntity e = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.IRON_GOLEM, new Vec3(x, 2.0, z));
        var kb = e.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.setBaseValue(0.0);
        return e;
    }
}
