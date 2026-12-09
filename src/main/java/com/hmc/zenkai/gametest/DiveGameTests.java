package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.action.ActionPhase;
import com.hmc.zenkai.feature.action.ActionReject;
import com.hmc.zenkai.feature.action.ActionResolver;
import com.hmc.zenkai.feature.action.ActionState;
import com.hmc.zenkai.feature.action.ActionStateServer;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * PICADO en tres tiempos (rework 2026-12-08). El tiempo se avanza A MANO, como en CombatTimelineGameTests: el jugador de
 * prueba no tiene conexión que lo tickee ni que lo mueva, así que la caída se mide por la velocidad que le impone el
 * servidor y el aterrizaje se fuerza posándolo.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DiveGameTests {
    private DiveGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void diveRewardsTheDrop(GameTestHelper helper) {
        double min = ServerConfig.diveMinHeight(), full = ServerConfig.diveFullDrop();
        double base = PhysicalTechnique.DIVE.dmgMult() / 2.2;
        near(helper, PhysicalCombatServer.diveDamageMult(min), 1.5 * base, "daño a la altura mínima");
        near(helper, PhysicalCombatServer.diveDamageMult(full), 4.0 * base, "daño a la altura máxima");
        near(helper, PhysicalCombatServer.diveDamageMult(full * 3), 4.0 * base, "daño más allá del tope");
        near(helper, PhysicalCombatServer.diveRadius(min), 2.0, "radio a la altura mínima");
        near(helper, PhysicalCombatServer.diveRadius(full), 7.0, "radio a la altura máxima");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void diveWindsUpAcceleratesAndLands(GameTestHelper helper) {
        ServerPlayer sp = diver(helper, 20.0);
        ZenkaiGameTestHelpers.invokeHandler(() -> PhysicalCombatServer.execute(sp, PhysicalTechnique.DIVE, 0));

        for (int i = 1; i <= ServerConfig.diveWindupTicks(); i++) {
            tick(sp);
            helper.assertTrue(sp.getDeltaMovement().lengthSqr() < 1.0e-6, "se movió durante el armado (tick " + i + ")");
        }
        tick(sp);
        Vec3 first = sp.getDeltaMovement();
        helper.assertTrue(first.y < 0, "no empezó a caer tras el armado: " + first);
        tick(sp);
        helper.assertTrue(sp.getDeltaMovement().length() > first.length(), "la caída no acelera");

        land(sp, helper);
        tick(sp);
        helper.assertTrue(!PhysicalCombatServer.isBusy(sp.getUUID()), "sigue en picado ya en el suelo");
        ActionState st = ActionStateServer.get(sp);
        helper.assertTrue(st.phase() == ActionPhase.INSTANT && st.payload() == PhysicalTechnique.DIVE.ordinal(),
                "al aterrizar debe quedar la pose de aterrizaje, hay " + st);
        done(sp);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void grabPlusDiveCarriesAndSlams(GameTestHelper helper) {
        ServerPlayer sp = grappler(helper);
        Zombie rival = rival(helper);
        helper.assertTrue(fire(sp, PhysicalTechnique.GRAB) == ActionReject.OK, "no salió el agarre");
        helper.assertTrue(PhysicalCombatServer.isHolding(sp), "no sujeta a nadie");

        ActionReject combo = fire(sp, PhysicalTechnique.DIVE);
        helper.assertTrue(combo == ActionReject.OK, "con alguien sujeto el picado se rechazó: " + combo);
        helper.assertTrue(PhysicalCombatServer.isHeld(rival), "al empezar el picado soltó al rival");
        helper.assertTrue(ActionStateServer.get(sp).visual() == ActionState.VISUAL_DIVE_CARRY,
                "los demás no verían el clip de acarreo");
        for (int i = 0; i < ServerConfig.diveCarryWindupTicks() + 2; i++) tick(sp);
        helper.assertTrue(rival.distanceTo(sp) < 2.0F, "el rival no baja con él: a " + rival.distanceTo(sp));

        float before = rival.getHealth();
        land(sp, helper);
        tick(sp);
        helper.assertTrue(rival.getHealth() < before, "el estampido no hizo daño");
        helper.assertTrue(!PhysicalCombatServer.isHeld(rival), "sigue sujeto tras el impacto");
        helper.assertTrue(StunState.isStunned(rival), "no quedó aturdido");
        rival.discard();
        done(sp);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void diveWorksFromTheGroundAndJumpsFirst(GameTestHelper helper) {
        ServerPlayer sp = grappler(helper);
        sp.getAbilities().flying = false;
        Vec3 floor = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        sp.moveTo(floor.x, floor.y, floor.z, 0.0F, 0.0F);
        sp.setOnGround(true);
        helper.assertTrue(fire(sp, PhysicalTechnique.DIVE) == ActionReject.OK, "el picado pidió vuelo o altura");
        tick(sp);
        helper.assertTrue(sp.getDeltaMovement().y > 0.2, "no salta antes de caer: " + sp.getDeltaMovement());
        done(sp);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void diveHitsTheRivalUnderTheCrosshair(GameTestHelper helper) {
        ServerPlayer sp = grappler(helper);
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new Vec3(2.5, 8.0, 12.5));   // la plantilla tiene una capa de barreras a 8 bloques: el suelo real
        var hp = z.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(1000.0);
        z.setHealth(1000.0F);
        // Mira al centro del rival: ni fijado ni nada, solo la mirada.
        Vec3 to = z.getBoundingBox().getCenter().subtract(sp.getEyePosition());
        sp.setYRot((float) (Math.atan2(-to.x, to.z) * 180.0 / Math.PI));
        sp.setXRot((float) -(Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * 180.0 / Math.PI));
        helper.assertTrue(fire(sp, PhysicalTechnique.DIVE) == ActionReject.OK, "no salió el picado");
        for (int i = 0; i < ServerConfig.diveWindupTicks() + 1; i++) tick(sp);

        double horizontal = Double.MAX_VALUE;
        for (int i = 0; i < 40 && ActionStateServer.get(sp).phase() != com.hmc.zenkai.feature.action.ActionPhase.INSTANT; i++) {
            Vec3 d = sp.getDeltaMovement();
            sp.moveTo(sp.getX() + d.x, sp.getY() + d.y, sp.getZ() + d.z, sp.getYRot(), sp.getXRot());
            sp.setOnGround(false);
            tick(sp);
        }
        horizontal = Math.sqrt(Math.pow(sp.getX() - z.getX(), 2) + Math.pow(sp.getZ() - z.getZ(), 2));
        helper.assertTrue(ActionStateServer.get(sp).phase() == com.hmc.zenkai.feature.action.ActionPhase.INSTANT, "el picado no llegó a impactar: yo=" + sp.position() + " rival=" + z.position());
        helper.assertTrue(horizontal < 2.5, "cayó lejos del rival: " + horizontal + " bloques");
        helper.assertTrue(z.getHealth() < 1000.0F, "el picado cayó encima pero NO hizo daño: vida=" + z.getHealth());
        z.discard();
        done(sp);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void comboFromTheGroundJumpsFirst(GameTestHelper helper) {
        ServerPlayer sp = grappler(helper);
        // Sin volar y a ras de suelo: el combo no debe pedir ni vuelo ni altura.
        sp.getAbilities().flying = false;
        Vec3 floor = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        sp.moveTo(floor.x, floor.y, floor.z, 0.0F, 0.0F);
        sp.setOnGround(true);
        Zombie rival = ZenkaiGameTestHelpers.zombie(helper, new Vec3(2.5, 2.0, 4.5));
        helper.assertTrue(fire(sp, PhysicalTechnique.GRAB) == ActionReject.OK, "no salió el agarre");
        helper.assertTrue(fire(sp, PhysicalTechnique.DIVE) == ActionReject.OK, "el combo pidió vuelo o altura");

        tick(sp);
        helper.assertTrue(sp.getDeltaMovement().y > 0.2, "no sube con el rival: " + sp.getDeltaMovement());
        helper.assertTrue(PhysicalCombatServer.isHeld(rival), "soltó al rival al saltar");
        rival.discard();
        done(sp);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void carriedPlayerCanStillBreakFree(GameTestHelper helper) {
        ServerPlayer sp = grappler(helper);
        ServerPlayer victim = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        victim.moveTo(sp.getX(), sp.getY(), sp.getZ() + 2.0, 180.0F, 0.0F);
        helper.assertTrue(fire(sp, PhysicalTechnique.GRAB) == ActionReject.OK, "no salió el agarre");
        helper.assertTrue(fire(sp, PhysicalTechnique.DIVE) == ActionReject.OK, "no salió el combo");

        // Evasiva y Transmisión Instantánea pasan por aquí.
        boolean[] freed = {false};
        ZenkaiGameTestHelpers.invokeHandler(() -> freed[0] = PhysicalCombatServer.releaseHeld(victim));
        helper.assertTrue(freed[0], "no se pudo zafar a media caída");
        helper.assertTrue(!PhysicalCombatServer.isHeld(victim) && !StunState.isStunned(victim), "sigue sujeto");
        helper.assertTrue(PhysicalCombatServer.isBusy(sp.getUUID()), "el picado del otro debía seguir");
        StunState.release(victim, false);
        victim.discard();
        done(sp);
        helper.succeed();
    }

    // ── utilidades ───────────────────────────────────────────────────────────

    /** Volando a 20 bloques, mirando a +Z, con Agarre y Picado aprendidos y la estamina llena. */
    private static ServerPlayer grappler(GameTestHelper helper) {
        ServerPlayer sp = diver(helper, 20.0);
        sp.setXRot(0.0F);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.techniques().unlock(PhysicalTechnique.GRAB);
        att.techniques().unlock(PhysicalTechnique.DIVE);
        att.addStamina(1_000_000);
        return sp;
    }

    private static Zombie rival(GameTestHelper helper) {
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new Vec3(2.5, 22.0, 4.5));
        var hp = z.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(1000.0);
        z.setHealth(1000.0F);
        return z;
    }

    private static ActionReject fire(ServerPlayer sp, PhysicalTechnique t) {
        ActionReject[] r = {ActionReject.OK};
        ZenkaiGameTestHelpers.invokeHandler(() -> r[0] = ActionResolver.firePhysical(sp, t).reject());
        return r[0];
    }

    private static ServerPlayer diver(GameTestHelper helper, double height) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0 + height, 2.5));
        sp.moveTo(at.x, at.y, at.z, 0.0F, 60.0F);
        sp.getAbilities().flying = true;
        sp.setOnGround(false);
        ZenkaiGameTestHelpers.invokeHandler(() -> CombatModeServerState.update(sp, true));
        return sp;
    }

    private static void land(ServerPlayer sp, GameTestHelper helper) {
        Vec3 floor = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        sp.moveTo(floor.x, floor.y, floor.z, sp.getYRot(), sp.getXRot());
        sp.setOnGround(true);
    }

    private static void tick(ServerPlayer sp) {
        ZenkaiGameTestHelpers.invokeHandler(() -> PhysicalCombatServer.onPlayerTick(new PlayerTickEvent.Post(sp)));
    }

    private static void done(ServerPlayer sp) {
        PhysicalCombatServer.clear(sp.getUUID());
        ActionStateServer.clear(sp);
        sp.discard();
    }

    private static void near(GameTestHelper helper, double got, double want, String what) {
        helper.assertTrue(Math.abs(got - want) < 1.0e-6, what + ": " + got + " (esperado " + want + ")");
    }
}
