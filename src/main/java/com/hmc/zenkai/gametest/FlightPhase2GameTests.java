package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.flight.ExplosiveTakeoff;
import com.hmc.zenkai.feature.flight.FlightHitbox;
import com.hmc.zenkai.registry.ModGameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fase 2 del plan de auditorías (vuelo nuevo), la parte de SERVIDOR. El motor de vuelo, la pose, los sonidos, los anillos,
 * el roll y la aberración son de cliente y se prueban en juego.
 *  - P2.3: la hitbox sigue a la inclinación (erguido en hover, tumbado a fondo en horizontal, de pie volando en vertical) y
 *    NO crece si no cabe (frenar en un túnel de 1 × 1).
 *  - P2.9: el despegue explosivo (doble salto cargando ki) solo sale cargando ki (sin enfriamiento: se repite si hay ki); lanza hacia
 *    arriba; sin la gamerule no toca bloques; con ella levanta escombros con tope y sin soltar objetos.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FlightPhase2GameTests {
    private FlightPhase2GameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void hitboxFollowsLeanAndOnlyGrowsIfItFits(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 3.0, 2.5));
        sp.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        sp.getAbilities().flying = true;

        helper.assertTrue(FlightHitbox.targetHeight(sp, 0.0) == FlightHitbox.STANDING, "en hover no va erguido");
        helper.assertTrue(Math.abs(FlightHitbox.targetHeight(sp, 1.0) - FlightHitbox.PRONE) < 1e-3, "a fondo en horizontal no va tumbado");
        sp.setXRot(-90f);
        helper.assertTrue(FlightHitbox.targetHeight(sp, 1.0) == FlightHitbox.STANDING, "volando en vertical no va de pie");
        sp.setXRot(0f);

        // Tumbado a fondo, con techo a 1 bloque (túnel de 1 × 1): al frenar NO crece.
        FlightHitbox.tick(sp, 1.0);
        helper.assertTrue(sp.getBbHeight() < 0.7f, "la caja no se tumbó: " + sp.getBbHeight());
        BlockPos ceiling = BlockPos.containing(at.x, at.y + 1.0, at.z);
        helper.getLevel().setBlockAndUpdate(ceiling, Blocks.STONE.defaultBlockState());
        FlightHitbox.tick(sp, 0.0);
        // Hueco libre de 1 bloque: puede crecer HASTA 1,0 (cabe), nunca más (se metería en el techo).
        boolean stayedSmall = sp.getBbHeight() <= 1.0f + 1.0e-3f;
        // Sin techo, vuelve a crecer.
        helper.getLevel().setBlockAndUpdate(ceiling, Blocks.AIR.defaultBlockState());
        FlightHitbox.tick(sp, 0.0);
        float grown = sp.getBbHeight();
        sp.getAbilities().flying = false;
        FlightHitbox.tick(sp, 0.0);
        sp.discard();
        helper.assertTrue(stayedSmall, "la caja creció bajo el techo (asfixia)");
        helper.assertTrue(Math.abs(grown - FlightHitbox.STANDING) < 1e-3, "sin techo no volvió a crecer: " + grown);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void explosiveTakeoffNeedsKiChargeAndHasNoCooldown(GameTestHelper helper) {
        var rules = helper.getLevel().getGameRules();
        boolean before = rules.getBoolean(ModGameRules.ENABLE_KI_GRIEFING);
        rules.getRule(ModGameRules.ENABLE_KI_GRIEFING).set(false, helper.getLevel().getServer());
        ServerPlayer sp = launcher(helper);
        var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp);
        att.addKi(1.0e9);
        boolean[] r = new boolean[3];
        ZenkaiGameTestHelpers.invokeHandler(() -> r[0] = ExplosiveTakeoff.tryOnTakeoff(sp));
        att.setChargingKi(true);
        ZenkaiGameTestHelpers.invokeHandler(() -> r[1] = ExplosiveTakeoff.tryOnTakeoff(sp));
        ZenkaiGameTestHelpers.invokeHandler(() -> r[2] = ExplosiveTakeoff.tryOnTakeoff(sp));
        att.setChargingKi(false);
        rules.getRule(ModGameRules.ENABLE_KI_GRIEFING).set(before, helper.getLevel().getServer());
        sp.discard();
        helper.assertTrue(!r[0], "despegó explosivo sin estar cargando ki");
        helper.assertTrue(r[1], "cargando ki y con ki de sobra no salió el despegue explosivo");
        helper.assertTrue(r[2], "el despegue explosivo no se puede repetir seguido (no tiene enfriamiento: solo cuesta ki)");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void explosiveTakeoffWithoutGriefingTouchesNoBlocks(GameTestHelper helper) {
        var rules = helper.getLevel().getGameRules();
        boolean before = rules.getBoolean(ModGameRules.ENABLE_KI_GRIEFING);
        rules.getRule(ModGameRules.ENABLE_KI_GRIEFING).set(false, helper.getLevel().getServer());
        ServerPlayer sp = launcher(helper);
        int dirtBefore = countDirt(helper);
        double vy = takeoff(sp);
        int dirtAfter = countDirt(helper);
        rules.getRule(ModGameRules.ENABLE_KI_GRIEFING).set(before, helper.getLevel().getServer());
        sp.discard();
        helper.assertTrue(vy >= 0.85, "el despegue no lanza hacia arriba (vy " + vy + ")");
        helper.assertTrue(dirtAfter == dirtBefore, "sin la gamerule se arrancaron bloques: " + dirtBefore + " -> " + dirtAfter);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void explosiveTakeoffDebrisIsCappedAndDropsNothing(GameTestHelper helper) {
        var rules = helper.getLevel().getGameRules();
        boolean before = rules.getBoolean(ModGameRules.ENABLE_KI_GRIEFING);
        rules.getRule(ModGameRules.ENABLE_KI_GRIEFING).set(true, helper.getLevel().getServer());
        ServerPlayer sp = launcher(helper);
        int dirtBefore = countDirt(helper);
        takeoff(sp);
        int removed = dirtBefore - countDirt(helper);
        AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(8);
        int falling = helper.getLevel().getEntitiesOfClass(FallingBlockEntity.class, area).size();
        boolean anyDrops = helper.getLevel().getEntitiesOfClass(FallingBlockEntity.class, area).stream().anyMatch(f -> f.dropItem);
        int items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).size();
        rules.getRule(ModGameRules.ENABLE_KI_GRIEFING).set(before, helper.getLevel().getServer());
        helper.getLevel().getEntitiesOfClass(FallingBlockEntity.class, area).forEach(net.minecraft.world.entity.Entity::discard);
        sp.discard();
        helper.assertTrue(removed > 0, "con la gamerule no saltó ningún escombro");
        helper.assertTrue(removed <= 8, "se arrancaron " + removed + " bloques (tope 8)");
        helper.assertTrue(falling == removed, "escombros (" + falling + ") distintos de bloques arrancados (" + removed + ")");
        helper.assertTrue(!anyDrops && items == 0, "algún escombro suelta objeto");
        helper.succeed();
    }

    // ── utilidades ───────────────────────────────────────────────────────────

    /** Suelo de tierra de 5 × 5 en y = 1 y el jugador de pie encima, en modo combate. */
    private static ServerPlayer launcher(GameTestHelper helper) {
        for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) {
            helper.setBlock(new BlockPos(x, 1, z), Blocks.DIRT.defaultBlockState());
            helper.setBlock(new BlockPos(x, 2, z), Blocks.AIR.defaultBlockState());
            helper.setBlock(new BlockPos(x, 3, z), Blocks.AIR.defaultBlockState());
        }
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        sp.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        ZenkaiGameTestHelpers.invokeHandler(() -> CombatModeServerState.update(sp, true));
        return sp;
    }

    private static int countDirt(GameTestHelper helper) {
        int n = 0;
        for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) {
            if (helper.getBlockState(new BlockPos(x, 1, z)).is(Blocks.DIRT)) n++;
        }
        return n;
    }

    /** El efecto del despegue explosivo (sin coste ni enfriamiento). Devuelve la velocidad vertical resultante. */
    private static double takeoff(ServerPlayer sp) {
        ZenkaiGameTestHelpers.invokeHandler(() -> ExplosiveTakeoff.burst(sp));
        return sp.getDeltaMovement().y;
    }

    /**
     * P2.10 (2026-11-27): la velocidad escala con las estadísticas. Un recién creado vale 1,0 (nada cambia para el principiante), más
     * poder -> más techo, el tope de config manda y sin bono de habilidad no hay nada que multiplicar (en tierra sin Run: vainilla).
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void speedScalesWithStatsButKeepsTheCap(GameTestHelper helper) {
        // Funciones puras.
        helper.assertTrue(com.hmc.zenkai.feature.combat.PowerLevel.speedFactor(1.0, 0.25) == 1.0, "ratio 1 no da 1,0");
        helper.assertTrue(com.hmc.zenkai.feature.combat.PowerLevel.speedFactor(0.2, 0.25) == 1.0, "un ratio < 1 penaliza");
        double x10 = com.hmc.zenkai.feature.combat.PowerLevel.speedFactor(10.0, 0.25);
        double x1000 = com.hmc.zenkai.feature.combat.PowerLevel.speedFactor(1000.0, 0.25);
        helper.assertTrue(Math.abs(x10 - 1.25) < 1e-9, "x10 de poder no da +0,25: " + x10);
        helper.assertTrue(x1000 > x10, "no es creciente");
        helper.assertTrue(com.hmc.zenkai.feature.combat.PowerLevel.speedRatio(50L, 100L) == 1.0, "el ratio no se acota a 1");
        helper.assertTrue(com.hmc.zenkai.feature.skills.SkillEffects.ceiling(1.0, 5.0, 15.0) == 1.0, "sin bono de habilidad se multiplicó");
        helper.assertTrue(com.hmc.zenkai.feature.skills.SkillEffects.ceiling(2.0, 1.0, 15.0) == 2.0, "con factor 1,0 cambió el techo");
        helper.assertTrue(com.hmc.zenkai.feature.skills.SkillEffects.ceiling(2.0, 3.0, 15.0) == 6.0, "habilidad x stats no multiplica");
        helper.assertTrue(com.hmc.zenkai.feature.skills.SkillEffects.ceiling(4.0, 9.0, 15.0) == 15.0, "el tope de config no manda");

        // Con un jugador real: la forma (statMultiplier) sube el poder y, con él, el factor.
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        com.hmc.zenkai.feature.player.PlayerStatsAttachment att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp);
        double fresh = att.getFlyMultiplier();
        helper.assertTrue(fresh >= 1.0 && fresh < 1.3, "un recién creado no parte cerca de 1,0: " + fresh);
        att.setStatMultiplier(100.0);
        double boosted = att.getFlyMultiplier();
        double boostedRun = att.getMoveMultiplier();
        att.setStatMultiplier(1.0);
        sp.discard();
        helper.assertTrue(boosted > fresh + 0.1, "más poder no acelera el vuelo: " + fresh + " -> " + boosted);
        helper.assertTrue(boostedRun > 1.1, "más poder no acelera la carrera: " + boostedRun);
        helper.succeed();
    }

    /**
     * P2.10 en los NPC: la MISMA regla que el jugador. El factor sale de su PL y respeta los topes de config; en tierra el bono solo
     * existe mientras tiene objetivo (como el jugador solo gana velocidad al esprintar) y se retira al perderlo.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void npcsFollowTheSameSpeedRule(GameTestHelper helper) {
        var angel = helper.spawnWithNoFreeWill(com.hmc.zenkai.registry.ModEntities.ANGEL.get(), new Vec3(2.5, 3.0, 2.5));
        var zombie = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.ZOMBIE, new Vec3(6.5, 2.0, 2.5));
        double fly = com.hmc.zenkai.feature.combat.entity.NpcSpeed.flyFactor(angel);
        double run = com.hmc.zenkai.feature.combat.entity.NpcSpeed.runFactor(angel);
        helper.assertTrue(fly >= 1.0 && fly <= com.hmc.zenkai.config.ServerConfig.flyMultiplierCap(), "factor de vuelo fuera de rango: " + fly);
        helper.assertTrue(run >= 1.0 && run <= com.hmc.zenkai.config.ServerConfig.speedMultiplierCap(), "factor de carrera fuera de rango: " + run);
        helper.assertTrue(com.hmc.zenkai.feature.combat.entity.NpcSpeed.flyFactor(angel) >= com.hmc.zenkai.feature.combat.entity.NpcSpeed.flyFactor(zombie),
                "un ángel (PL alto) no es al menos tan rápido como un zombi");

        var attr = angel.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        double base = attr.getValue();
        com.hmc.zenkai.feature.combat.entity.NpcSpeed.tickGround(angel);
        helper.assertTrue(Math.abs(attr.getValue() - base) < 1e-9, "sin objetivo no debe haber bono de carrera");
        angel.setTarget(zombie);
        com.hmc.zenkai.feature.combat.entity.NpcSpeed.tickGround(angel);
        double fighting = attr.getValue();
        helper.assertTrue(run <= 1.001 ? Math.abs(fighting - base) < 1e-9 : fighting > base, "con objetivo el bono no coincide con el factor " + run);
        angel.setTarget(null);
        com.hmc.zenkai.feature.combat.entity.NpcSpeed.tickGround(angel);
        helper.assertTrue(Math.abs(attr.getValue() - base) < 1e-9, "al perder el objetivo el bono no se retiró");
        angel.discard();
        zombie.discard();
        helper.succeed();
    }
}
