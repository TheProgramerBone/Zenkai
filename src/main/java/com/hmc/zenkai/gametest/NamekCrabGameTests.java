package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.mojang.authlib.GameProfile;
import com.hmc.zenkai.content.entity.namek.NamekCrabEntity;
import com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity;
import com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity.Attack;
import com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity.State;
import com.hmc.zenkai.feature.nest.NamekNestSystem;
import com.hmc.zenkai.feature.nest.NamekNests;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.worldgen.NamekNest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.List;
import java.util.UUID;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Cangrejos de cueva de Namek: tope del nido, qué huevo los enfurece, y la madre (qué la levanta, cuántas hay y cuándo vuelve). */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekCrabGameTests {
    private NamekCrabGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void namekCrabsComeOutOfTheNestUpToTheCap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        var ch = new NamekNest.Chamber(base.getX(), 190, base.getZ(), 5959L);
        int r = 30;
        BlockPos min = new BlockPos(ch.x() - r, ch.floor() - 12, ch.z() - r);
        BlockPos max = new BlockPos(ch.x() + r - 1, ch.floor() + 28, ch.z() + r - 1);
        try {
            fill(level, min, max, ModBlocks.NAMEKIAN_STONE.get().defaultBlockState());
            NamekNest.apply(level, ch, min.getX(), min.getZ(), max.getX(), max.getZ(), false);
            for (BlockPos p : NamekNest.burrowSpots(ch)) {
                helper.assertTrue(level.getBlockState(p.above()).isAir(), "El punto de salida no está dentro de una madriguera: " + p);
            }
            // Cada salida prueba sitios al azar y puede no encontrar hueco; el nido reintenta en la siguiente ronda, y aquí igual.
            int out = 0;
            for (int round = 0; round < 5 && out < NamekNestSystem.MAX_CRABS; round++) {
                out += NamekNestSystem.fill(level, ch, NamekNestSystem.MAX_CRABS - out);
            }
            helper.assertTrue(out == NamekNestSystem.MAX_CRABS, "Salieron " + out + " cangrejos y debían salir " + NamekNestSystem.MAX_CRABS);
            helper.assertTrue(NamekNestSystem.fill(level, ch, 3) == 0, "El nido pasó de su tope");
        } finally {
            NamekNestSystem.crabsOf(level, ch).forEach(NamekCrabEntity::discard);
            fill(level, min, max, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekCrabsOnlyMindTheirOwnEggs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = helper.absolutePos(new BlockPos(5, 2, 5));
        var ch = new NamekNest.Chamber(floor.getX(), floor.getY(), floor.getZ(), 77L);
        NamekCrabEntity crab = helper.spawn(ModEntities.NAMEK_CRAB.get(), new BlockPos(3, 3, 3));
        LivingEntity thief = helper.spawn(EntityType.ZOMBIE, new BlockPos(7, 3, 7));
        crab.setNoAi(true);
        crab.setNest(NamekNestSystem.center(ch));
        try {
            BlockPos egg = NamekNest.eggSpots(ch).get(0);
            helper.assertTrue(NamekNestSystem.onEggRemoved(level, ch, egg.east(40), thief) == 0, "Un huevo colocado fuera del montón los enfureció");
            helper.assertTrue(crab.getTarget() == null, "El cangrejo ya tenía objetivo sin que se rompiera su huevo");
            helper.assertTrue(NamekNestSystem.onEggRemoved(level, ch, egg, thief) == 1, "Romper un huevo del nido no avisó al cangrejo");
            helper.assertTrue(crab.getTarget() == thief, "El cangrejo no va a por quien rompió el huevo");
            crab.setNest(floor.above(90));
            helper.assertTrue(NamekNestSystem.onEggRemoved(level, ch, egg, thief) == 0, "Contestó un cangrejo de otro nido");
        } finally {
            crab.discard();
            thief.discard();
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekCrabMotherWakesOnlyForHerOwnEggs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = helper.absolutePos(new BlockPos(5, 2, 5));
        var ch = new NamekNest.Chamber(floor.getX(), floor.getY(), floor.getZ(), 78L);
        NamekCrabMotherEntity mother = helper.spawn(ModEntities.NAMEK_CRAB_MOTHER.get(), new BlockPos(5, 3, 5));
        LivingEntity thief = helper.spawn(EntityType.ZOMBIE, new BlockPos(8, 3, 8));
        mother.setNoAi(true);
        mother.setNest(NamekNestSystem.center(ch), mother.blockPosition());
        try {
            helper.assertTrue(mother.state() == State.BURIED, "La madre no nace enterrada");
            helper.assertTrue(mother.isInvulnerableTo(level.damageSources().generic()), "Enterrada se le puede pegar");
            helper.assertTrue(!mother.isPickable(), "Enterrada se le puede apuntar y tapa los huevos");
            BlockPos egg = NamekNest.eggSpots(ch).get(0);
            NamekNestSystem.onEggRemoved(level, ch, egg.east(40), thief);
            helper.assertTrue(mother.state() == State.BURIED, "La levantó un huevo que no es de su montón");
            NamekNestSystem.onEggRemoved(level, ch, egg, thief);
            helper.assertTrue(mother.state() == State.RISING, "Romper un huevo del nido no la levantó");
            var eggState = ModBlocks.NAMEK_PEARL_EGGS.get().defaultBlockState();
            helper.assertTrue(eggState.getCollisionShape(level, floor, CollisionContext.of(mother)).isEmpty(), "Los huevos le estorban a la madre");
            helper.assertTrue(!eggState.getCollisionShape(level, floor, CollisionContext.of(thief)).isEmpty(), "Los huevos dejaron de ser sólidos para los demás");
        } finally {
            mother.discard();
            thief.discard();
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void namekCrabMotherIsOnePerNestAndReturnsOnlyWithEggs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        var ch = new NamekNest.Chamber(base.getX(), 190, base.getZ(), 6060L);
        int r = 30;
        BlockPos min = new BlockPos(ch.x() - r, ch.floor() - 12, ch.z() - r);
        BlockPos max = new BlockPos(ch.x() + r - 1, ch.floor() + 28, ch.z() + r - 1);
        NamekNests nests = NamekNests.get(level);
        BlockPos key = NamekNestSystem.center(ch);
        nests.forget(ch);
        try {
            fill(level, min, max, ModBlocks.NAMEKIAN_STONE.get().defaultBlockState());
            NamekNest.apply(level, ch, min.getX(), min.getZ(), max.getX(), max.getZ(), false);
            List<BlockPos> eggs = NamekNest.eggSpots(ch);
            long now = 1000;

            nests.tick(level, ch, now);
            NamekCrabMotherEntity first = nests.motherOf(level, ch);
            helper.assertTrue(first != null, "Un nido con huevos no recibió a su madre");
            nests.tick(level, ch, now + 20);
            helper.assertTrue(mothers(level, key).size() == 1, "El nido tiene más de una madre");

            for (int i = 0; i < 3; i++) level.setBlock(eggs.get(i), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            long before = eggCount(level, eggs);
            nests.tick(level, ch, now + 2 * NamekNests.EGG_TICKS);
            helper.assertTrue(eggCount(level, eggs) == before + 2, "En dos días debía poner dos huevos y puso " + (eggCount(level, eggs) - before));

            nests.onMotherDied(key, first.getUUID(), now);
            first.discard();
            nests.tick(level, ch, now + 100);
            helper.assertTrue(nests.motherOf(level, ch) == null, "Reapareció antes de los cinco días");
            nests.tick(level, ch, now + NamekNests.RESPAWN_TICKS);
            NamekCrabMotherEntity second = nests.motherOf(level, ch);
            helper.assertTrue(second != null, "No llegó otra madre pasados cinco días");
            helper.assertTrue(nests.isUsurped(key, first.getUUID()) && !nests.isUsurped(key, second.getUUID()), "El registro no distingue a la madre vigente");

            nests.onMotherDied(key, second.getUUID(), now);
            second.discard();
            eggs.forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL));
            nests.tick(level, ch, now + 2 * NamekNests.RESPAWN_TICKS);
            helper.assertTrue(nests.motherOf(level, ch) == null, "Llegó una madre a un nido sin huevos");
        } finally {
            mothers(level, key).forEach(NamekCrabMotherEntity::discard);
            nests.forget(ch);
            fill(level, min, max, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /** La pelea entera con la IA encendida, contra un husk quieto: levantarse, pegar, enterrarse y salir, y retirarse curada. */
    // Lote propio: busca jugadores a 32 bloques y el simulado de una prueba vecina no la dejaba dormirse.
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "crab_mother_sleep", timeoutTicks = 1200)
    public static void namekCrabMotherFightsBurrowsAndGoesBackToSleep(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        NamekCrabMotherEntity mother = helper.spawn(ModEntities.NAMEK_CRAB_MOTHER.get(), at);
        mother.setNest(null, mother.blockPosition());
        LivingEntity[] dummy = {stillHusk(helper)};
        mother.wake(dummy[0]);
        mother.forceAttack(Attack.PINCH);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(mother.state() == State.COMBAT, "No terminó de levantarse"))
                .thenWaitUntil(() -> helper.assertTrue(hurtOrDead(dummy[0]), "El pinzazo no hizo daño"))
                .thenExecute(() -> {
                    dummy[0].discard();
                    dummy[0] = stillHusk(helper);
                    mother.wake(dummy[0]);
                    mother.forceAttack(Attack.BURROW);
                })
                .thenWaitUntil(() -> helper.assertTrue(mother.state() == State.UNDERGROUND, "No llegó a meterse bajo tierra"))
                .thenExecute(() -> {
                    helper.assertTrue(mother.isInvisible(), "Bajo tierra se la sigue viendo");
                    helper.assertTrue(!mother.isPickable(), "Bajo tierra se le puede apuntar");
                })
                .thenWaitUntil(() -> helper.assertTrue(mother.state() == State.COMBAT, "No volvió a salir"))
                .thenExecute(() -> {
                    helper.assertTrue(!mother.isInvisible(), "Salió pero sigue invisible");
                    dummy[0].discard();
                    mother.setHealth(mother.getMaxHealth() * 0.7f);
                })
                .thenWaitUntil(() -> helper.assertTrue(mother.state() == State.BURIED, "Sin nadie a quien pegar no volvió a enterrarse"))
                .thenExecute(() -> {
                    helper.assertTrue(mother.getHealth() >= mother.getMaxHealth() * 0.99f, "Se enterró sin curarse");
                    mother.discard();
                })
                .thenSucceed();
    }

    /** Las tres salidas del agarre que no dependen del skill check: estampar, recibir daño y que ella desaparezca. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 800)
    public static void namekCrabMotherAlwaysLetsGoOfAGrabbedPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var victim = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "CrabGrabTest"));
        victim.setGameMode(GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 7));
        victim.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180f, 0f);
        NamekCrabMotherEntity mother = helper.spawn(ModEntities.NAMEK_CRAB_MOTHER.get(), new BlockPos(4, 1, 4));
        mother.setNest(null, mother.blockPosition());
        mother.wake(victim);
        mother.forceAttack(Attack.GRAB);
        long[] since = {0};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(PhysicalCombatServer.isMobHolding(mother), "No llegó a agarrar"))
                .thenExecute(() -> since[0] = helper.getTick())
                .thenWaitUntil(() -> helper.assertTrue(!PhysicalCombatServer.isMobHolding(mother), "Nunca soltó para estampar"))
                .thenExecute(() -> helper.assertTrue(helper.getTick() - since[0] >= 45, "Soltó antes de tiempo sin que le pegaran"))
                // Pasado el estampado, otro agarre: este se rompe a golpes.
                .thenIdle(60)
                .thenExecute(() -> mother.forceAttack(Attack.GRAB))
                .thenWaitUntil(() -> helper.assertTrue(PhysicalCombatServer.isMobHolding(mother), "No agarró la segunda vez"))
                .thenExecute(() -> {
                    since[0] = helper.getTick();
                    mother.setHealth(mother.getHealth() - mother.getMaxHealth() * 0.15f);
                })
                .thenWaitUntil(() -> helper.assertTrue(!PhysicalCombatServer.isMobHolding(mother), "No soltó al recibir daño"))
                .thenExecute(() -> helper.assertTrue(helper.getTick() - since[0] < 10, "Tardó demasiado en soltar tras el daño"))
                .thenIdle(60)
                .thenExecute(() -> mother.forceAttack(Attack.GRAB))
                .thenWaitUntil(() -> helper.assertTrue(PhysicalCombatServer.isMobHolding(mother), "No agarró la tercera vez"))
                .thenExecute(() -> {
                    mother.discard();
                    helper.assertTrue(!PhysicalCombatServer.isMobHolding(mother), "Desapareció y el jugador se quedó agarrado");
                    helper.assertTrue(!PhysicalCombatServer.isHeld(victim), "La víctima sigue marcada como sujeta");
                    PhysicalCombatServer.clear(victim.getUUID());
                })
                .thenSucceed();
    }

    private static LivingEntity stillHusk(GameTestHelper helper) {
        var husk = helper.spawn(EntityType.HUSK, new BlockPos(4, 1, 7));
        husk.setNoAi(true);
        return husk;
    }

    private static boolean hurtOrDead(LivingEntity e) {
        return !e.isAlive() || e.getHealth() < e.getMaxHealth();
    }

    private static List<NamekCrabMotherEntity> mothers(ServerLevel level, BlockPos nest) {
        return level.getEntitiesOfClass(NamekCrabMotherEntity.class, new AABB(nest).inflate(40),
                m -> m.isAlive() && nest.equals(m.nest()));
    }

    private static long eggCount(ServerLevel level, List<BlockPos> eggs) {
        return eggs.stream().filter(p -> level.getBlockState(p).is(ModBlocks.NAMEK_PEARL_EGGS.get())).count();
    }

    private static void fill(ServerLevel level, BlockPos min, BlockPos max, BlockState state) {
        for (BlockPos p : BlockPos.betweenClosed(min, max)) {
            level.setBlock(p, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }
}
