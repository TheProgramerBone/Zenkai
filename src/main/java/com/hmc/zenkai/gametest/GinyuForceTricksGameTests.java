package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.GinyuEntity;
import com.hmc.zenkai.content.entity.namek.GuldoEntity;
import com.hmc.zenkai.feature.combat.BodySwap;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.mastery.MasteryEffects;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** La parálisis de Guldo (sin daño mientras dura, se corta) y el Cambio de Ginyu (temporal, sin tocar nada del jugador). */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GinyuForceTricksGameTests {
    private GinyuForceTricksGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void frozenTakesNoDamageUntilThawed(GameTestHelper helper) {
        GuldoEntity guldo = helper.spawnWithNoFreeWill(ModEntities.GULDO.get(), new Vec3(1.5, 2, 1.5));
        LivingEntity victim = helper.spawnWithNoFreeWill(EntityType.COW, new Vec3(3.5, 2, 3.5));
        guldo.freeze(victim);
        helper.assertTrue(StunState.isStunned(victim) && GuldoEntity.isFrozen(victim), "Queda inmóvil");
        helper.assertTrue(!victim.hurt(helper.getLevel().damageSources().mobAttack(guldo), 3f), "Inmóvil no recibe daño");
        GuldoEntity.thaw(victim);
        helper.assertTrue(!StunState.isStunned(victim), "Al soltarla se mueve");
        helper.assertTrue(victim.hurt(helper.getLevel().damageSources().mobAttack(guldo), 3f), "y vuelve a recibir daño");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bodySwapWeakensThenRestores(GameTestHelper helper) {
        GinyuEntity ginyu = helper.spawnWithNoFreeWill(ModEntities.GINYU.get(), new Vec3(1.5, 2, 1.5));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 2, 3.5));
        sp.moveTo(at.x, at.y, at.z);
        long before = ZenkaiStats.entityStats(ginyu).getPowerLevel();
        double factor = MasteryEffects.formStatFactor(sp);
        helper.assertTrue(BodySwap.start(ginyu, sp), "El cambio empieza");
        helper.assertTrue(BodySwap.of(sp) == ginyu, "El jugador sabe con quién");
        helper.assertTrue(!BodySwap.start(ginyu, sp), "No se encadena");
        helper.assertTrue(MasteryEffects.formStatFactor(sp) <= factor, "Nunca sale ganando");
        helper.assertTrue(ZenkaiStats.entityStats(ginyu).getPowerLevel() < before, "Con el cuerpo de un novato, Ginyu pega menos");
        BodySwap.end(ginyu);
        helper.assertTrue(BodySwap.of(sp) == null && MasteryEffects.formStatFactor(sp) == factor, "El jugador recupera lo suyo");
        helper.assertTrue(ZenkaiStats.entityStats(ginyu).getPowerLevel() == before, "y Ginyu también");
        helper.succeed();
    }

    /** El brillo acompaña al cambio y se apaga solo: no puede quedarse encendido el rato que dura el cuerpo prestado. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 60)
    public static void swapGlowFadesByItself(GameTestHelper helper) {
        GinyuEntity ginyu = helper.spawnWithNoFreeWill(ModEntities.GINYU.get(), new Vec3(1.5, 2, 1.5));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 2, 3.5));
        sp.moveTo(at.x, at.y, at.z);
        helper.assertTrue(!ginyu.showsAura() && BodySwap.start(ginyu, sp) && ginyu.showsAura(), "Brilla al cambiar");
        helper.runAfterDelay(35, () -> {
            helper.assertTrue(!ginyu.showsAura() && ginyu.swapPartner() == sp.getId(), "Se apaga con el cambio aún en marcha");
            BodySwap.end(ginyu);
            helper.succeed();
        });
    }
}
