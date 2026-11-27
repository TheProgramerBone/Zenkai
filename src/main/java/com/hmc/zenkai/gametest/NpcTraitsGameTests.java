package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.combat.entity.NpcTraitDef;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Rasgos de combate de los NPC (NpcTraits, 2026-11-27). Los rasgos se avanzan A MANO (traits().tick) contra un zombi quieto: el
 * mob de prueba no tiene IA (spawnWithNoFreeWill) y así el número de ticks es exacto.
 *  - Regenerar: por debajo del umbral recupera vida; un golpe fuerte lo corta; solo una vez por pelea.
 *  - Autodetonarse: aviso, carrera, se pega y muere al detonar (el proyectil EXPLOSION va pegado a él).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NpcTraitsGameTests {
    private NpcTraitsGameTests() {}

    private static final NpcTraitDef REGEN = new NpcTraitDef(0.0, false, 30, 40, 40, 0, 0.0, 0);
    private static final NpcTraitDef DESTRUCT = new NpcTraitDef(0.0, false, 0, 0, 0, 30, 1.0, 1);

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void regenerationHealsOnceAndAHardHitBreaksIt(GameTestHelper helper) {
        ZenkaiDefaultMob mob = helper.spawnWithNoFreeWill(ModEntities.NAMEKIAN_WARRIOR.get(), new Vec3(2.5, 2.0, 2.5));
        Zombie target = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(2.5, 2.0, 6.5));
        mob.setTarget(target);
        EntityStats st = ZenkaiStats.entityStats(mob);
        helper.assertTrue(st != null && st.getBodyMax() > 0, "el namekiano no tiene stats");
        int max = st.getBodyMax();
        st.addBody(-(st.getBody() - max / 5));   // 20 %
        int before = st.getBody();

        for (int i = 0; i < 45; i++) mob.traits().tick(REGEN);
        int after = st.getBody();
        helper.assertTrue(after - before >= max * 0.35, "no regeneró lo esperado: " + before + " -> " + after + " de " + max);
        helper.assertFalse(mob.traits().busy(), "sigue regenerando tras su duración");

        // Solo una vez: vuelve a bajar y no regenera.
        st.addBody(-(st.getBody() - max / 5));
        int again = st.getBody();
        for (int i = 0; i < 45; i++) mob.traits().tick(REGEN);
        helper.assertTrue(st.getBody() == again, "regeneró dos veces en la misma pelea");

        // Otro namekiano: un golpe fuerte a mitad corta la regeneración.
        ZenkaiDefaultMob mob2 = helper.spawnWithNoFreeWill(ModEntities.NAMEKIAN_WARRIOR.get(), new Vec3(4.5, 2.0, 2.5));
        mob2.setTarget(target);
        EntityStats st2 = ZenkaiStats.entityStats(mob2);
        st2.addBody(-(st2.getBody() - st2.getBodyMax() / 5));
        mob2.traits().tick(REGEN);
        helper.assertTrue(mob2.traits().busy(), "no empezó a regenerar");
        mob2.traits().onHurt(mob2.getMaxHealth() * 0.1f);
        helper.assertFalse(mob2.traits().busy(), "un golpe del 10 % no cortó la regeneración");

        mob.discard();
        mob2.discard();
        target.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void selfDestructRushesGluesAndDies(GameTestHelper helper) {
        ZenkaiDefaultMob mob = helper.spawnWithNoFreeWill(ModEntities.SAIBAMAN.get(), new Vec3(2.5, 2.0, 2.5));
        Zombie target = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(2.5, 2.0, 7.5));
        mob.setTarget(target);
        EntityStats st = ZenkaiStats.entityStats(mob);
        helper.assertTrue(st != null && st.getBodyMax() > 0, "el Saibaman no tiene stats");
        st.addBody(-(st.getBody() - st.getBodyMax() / 10));   // 10 %

        boolean wasBusy = false, wasInvulnerable = false;
        for (int i = 0; i < 160 && mob.isAlive(); i++) {
            mob.traits().tick(DESTRUCT);
            mob.move(net.minecraft.world.entity.MoverType.SELF, mob.getDeltaMovement());
            wasBusy |= mob.traits().busy();
            wasInvulnerable |= mob.traits().invulnerable();
        }
        helper.assertTrue(wasBusy, "nunca empezó la autodetonación");
        helper.assertTrue(wasInvulnerable, "nunca llegó a pegarse a su objetivo");
        helper.assertFalse(mob.isAlive(), "no murió al detonar");
        target.discard();
        helper.succeed();
    }
}
