package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.action.ActionReject;
import com.hmc.zenkai.feature.action.ActionResolver;
import com.hmc.zenkai.feature.combat.AttackSlowdown;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.combat.ComboTracker;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fase 1 del plan de auditorías (combate cuerpo a cuerpo), la parte de SERVIDOR. El búfer de entrada (P1.1) es de
 * cliente y no se puede probar aquí.
 *  - P1.2: un golpe ligero del combo conserva solo {@link ComboTracker#LIGHT_HIT_KNOCKBACK} del empuje.
 *  - P1.3: la ralentización se pone al golpear y se QUITA al pasar el golpe o al salir del modo combate.
 *  - P1.4: la evasiva rompe un aturdimiento normal, no la sujeción invisible de la escena de despertar, y la recarga
 *    impide repetirla al momento.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CombatPhase1GameTests {
    private CombatPhase1GameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void lightComboHitBarelyPushes(GameTestHelper helper) {
        Zombie a = still(helper, new Vec3(1.5, 2.0, 1.5));
        Zombie b = still(helper, new Vec3(4.5, 2.0, 1.5));
        a.knockback(0.4, -1.0, 0.0);
        ComboTracker.markLightHit(b);
        b.knockback(0.4, -1.0, 0.0);
        double full = a.getDeltaMovement().x, light = b.getDeltaMovement().x;
        a.discard();
        b.discard();
        helper.assertTrue(full > 0.1, "el empuje normal no movió al zombi: " + full);
        double ratio = light / full;
        helper.assertTrue(Math.abs(ratio - ComboTracker.LIGHT_HIT_KNOCKBACK) < 0.05,
                "el golpe ligero empuja " + ratio + " del normal (esperado " + ComboTracker.LIGHT_HIT_KNOCKBACK + ")");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void attackSlowdownNeverSticks(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper);
        var speed = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        AttackSlowdown.update(sp);
        helper.assertTrue(speed.getModifier(AttackSlowdown.ID) == null, "ralentizado sin haber golpeado");

        AttackSlowdown.noteStrike(sp);
        AttackSlowdown.update(sp);
        helper.assertTrue(speed.getModifier(AttackSlowdown.ID) != null, "golpear no ralentiza");

        // Salir del modo combate a mitad de golpe: fuera en el siguiente tick.
        ZenkaiGameTestHelpers.invokeHandler(() -> CombatModeServerState.update(sp, false));
        AttackSlowdown.update(sp);
        helper.assertTrue(speed.getModifier(AttackSlowdown.ID) == null, "la ralentización sigue puesta fuera de combate");

        // Y pasado el golpe, aunque siga en combate.
        ZenkaiGameTestHelpers.invokeHandler(() -> CombatModeServerState.update(sp, true));
        AttackSlowdown.noteStrike(sp);
        helper.runAfterDelay(AttackSlowdown.STRIKE_TICKS + 1, () -> {
            AttackSlowdown.update(sp);
            boolean stuck = speed.getModifier(AttackSlowdown.ID) != null;
            sp.discard();
            helper.assertTrue(!stuck, "la ralentización sigue puesta pasado el golpe");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void evadeBreaksAComboStun(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper);
        int applied = StunState.apply(sp, 40);
        helper.assertTrue(applied > 0, "no se pudo aturdir al jugador de prueba");

        // Aturdido, otra física no sale; la evasiva sí, y el aturdimiento se corta.
        var blocked = ActionResolver.firePhysical(sp, PhysicalTechnique.HEAVY_BLOW);
        helper.assertTrue(blocked.reject() == ActionReject.STUNNED,
                "aturdido, el Heavy Blow debería rechazarse por STUNNED y dio " + blocked.reject());
        var out = fire(sp, PhysicalTechnique.EVADE);
        helper.assertTrue(out == ActionReject.OK, "la evasiva aturdido se rechazó: " + out);
        helper.assertTrue(!StunState.isStunned(sp), "la evasiva no rompió el aturdimiento");

        // Recarga: repetirla enseguida se rechaza con su motivo. Se corta solo el movimiento en curso (clear() borraría
        // también las recargas, que es justo lo que se mide).
        PhysicalCombatServer.cancelActive(sp);
        com.hmc.zenkai.feature.action.ActionStateServer.clear(sp);
        StunState.apply(sp, 40);
        var again = fire(sp, PhysicalTechnique.EVADE);
        helper.assertTrue(again == ActionReject.ON_COOLDOWN,
                "repetir la evasiva enseguida debería dar ON_COOLDOWN y dio " + again);
        cleanup(sp);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void evadeDoesNotBreakTheAwakeningHold(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper);
        StunState.hold(sp, 60, false);   // sujeción invisible de la escena de despertar
        var out = fire(sp, PhysicalTechnique.EVADE);
        boolean still = StunState.isStunned(sp);
        cleanup(sp);
        helper.assertTrue(out == ActionReject.STUNNED, "la evasiva rompió la escena de despertar (resultado " + out + ")");
        helper.assertTrue(still, "la sujeción de la escena se cortó");
        helper.succeed();
    }

    // ── utilidades ───────────────────────────────────────────────────────────

    /** Jugador en modo combate, con la evasiva y el Heavy Blow aprendidos y la estamina llena. */
    private static ServerPlayer fighter(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        sp.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.techniques().unlock(PhysicalTechnique.EVADE);
        att.techniques().unlock(PhysicalTechnique.HEAVY_BLOW);
        att.addStamina(1_000_000);
        ZenkaiGameTestHelpers.invokeHandler(() -> CombatModeServerState.update(sp, true));
        return sp;
    }

    private static ActionReject fire(ServerPlayer sp, PhysicalTechnique t) {
        ActionReject[] r = {ActionReject.OK};
        ZenkaiGameTestHelpers.invokeHandler(() -> r[0] = ActionResolver.firePhysical(sp, t).reject());
        return r[0];
    }

    private static Zombie still(GameTestHelper helper, Vec3 rel) {
        Zombie z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, rel);
        var kb = z.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.setBaseValue(0.0);
        z.setDeltaMovement(Vec3.ZERO);
        return z;
    }

    private static void cleanup(ServerPlayer sp) {
        PhysicalCombatServer.clear(sp.getUUID());
        StunState.release(sp, false);
        sp.discard();
    }
}
