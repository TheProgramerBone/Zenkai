package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.AllDragonBalls.AllDragonBallsEntity;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity.Phase;
import com.hmc.zenkai.feature.wishes.WishFinalizer;
import com.hmc.zenkai.feature.wishes.WishSessions;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Las escenas de Shenlong no pueden abrir un hueco en los deseos: a medio nacer, conceder o irse no atiende a nadie. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShenlongPhaseGameTests {
    private ShenlongPhaseGameTests() {}

    private static ShenLongEntity dragon(GameTestHelper helper, ServerPlayer player, int wishes) {
        ShenLongEntity d = ModEntities.SHENLONG.get().create(helper.getLevel());
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
        d.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        player.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5);
        d.setWishesRemaining(wishes);
        helper.getLevel().addFreshEntity(d);
        return d;
    }

    /** A mano y seguidos: tickCount lo sube el nivel, no tick(). */
    private static void run(ShenLongEntity d, int ticks) {
        for (int i = 0; i < ticks && !d.isRemoved(); i++) { d.tickCount++; d.tick(); }
    }

    private static boolean attends(ShenLongEntity d, ServerPlayer p) {
        WishSessions.close(p);
        d.interact(p, InteractionHand.MAIN_HAND);
        return WishSessions.dragonOf(p) == d;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void shenlongOnlyAttendsWhenIdle(GameTestHelper helper) {
        ServerPlayer p = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ShenLongEntity d = dragon(helper, p, 2);
        d.beginEmerge();
        helper.assertFalse(attends(d, p), "saliendo de las esferas no atiende");
        run(d, Phase.EMERGE.ticks);
        helper.assertTrue(d.getPhase() == Phase.IDLE && attends(d, p), "ya colocado, atiende");

        WishFinalizer.finalizeWish(p);
        helper.assertTrue(d.getPhase() == Phase.GRANT && d.getWishesRemaining() == 1, "concede y descuenta uno");
        helper.assertFalse(attends(d, p), "concediendo no atiende");
        run(d, Phase.GRANT.ticks);
        helper.assertTrue(d.getPhase() == Phase.IDLE && attends(d, p), "con deseos en el pool vuelve a atender");

        WishFinalizer.finalizeWish(p);
        run(d, Phase.GRANT.ticks);
        helper.assertTrue(d.getPhase() == Phase.DEPART && !d.isRemoved(), "sin deseos, se marcha");
        helper.assertFalse(attends(d, p), "marchándose no atiende");
        run(d, Phase.DEPART.ticks);
        helper.assertTrue(d.isRemoved(), "y desaparece");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void shenlongSavedMidWishStillLeaves(GameTestHelper helper) {
        ServerPlayer p = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ShenLongEntity d = dragon(helper, p, 1);
        attends(d, p);
        WishFinalizer.finalizeWish(p);
        CompoundTag tag = new CompoundTag();
        d.addAdditionalSaveData(tag);
        d.discard();

        ShenLongEntity loaded = dragon(helper, p, 1);
        loaded.readAdditionalSaveData(tag);
        run(loaded, Phase.GRANT.ticks + Phase.DEPART.ticks + 2);
        helper.assertTrue(loaded.isRemoved(), "un mundo cerrado a medio conceder no deja un dragón eterno");
        helper.succeed();
    }

    /** En un solo tick y dejando la hora como estaba: el reloj del mundo lo comparten las demás pruebas. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void skyReturnsToItsHour(GameTestHelper helper) {
        var level = helper.getLevel();
        long before = level.getDayTime();
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
        try {
            var sky = placed(level, at);
            level.setDayTime(48000 + 5000);
            sky.darkenSky(level);
            helper.assertTrue(level.getDayTime() == 48000 + 13000, "se hace de noche");
            level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            helper.assertTrue(level.getDayTime() == 48000 + 5000, "vuelve la misma hora del mismo día");

            sky = placed(level, at);
            sky.darkenSky(level);
            level.setDayTime(72000);
            sky.returnAllSky(level);
            helper.assertTrue(level.getDayTime() == 72000, "si alguien durmió, su mañana no se toca");

            // Día 100: la dificultad local y la luna dependen del reloj total, no solo de la hora.
            long day100 = 100 * 24000L + 5000;
            level.setDayTime(day100 + 15);
            float difficulty = localDifficulty(level, at), moon = level.getMoonBrightness();
            level.setDayTime(day100);
            sky.darkenSky(level);
            level.setDayTime(level.getDayTime() + 15);   // lo jugado con el dragón fuera
            sky.startAnimation(level);
            sky.clearSky(level);
            sky.returnAllSky(level);
            helper.assertTrue(level.getDayTime() == day100 + 15, "vuelve la hora de antes MÁS lo jugado");
            helper.assertTrue(localDifficulty(level, at) == difficulty && level.getMoonBrightness() == moon,
                    "misma dificultad local y misma luna que sin invocar");

            // Alguien duerme a mitad de aclararse (el tick de juego no avanza aquí: se retrasa el inicio por NBT).
            sky = placed(level, at);
            level.setDayTime(day100);
            sky.darkenSky(level);
            CompoundTag tag = sky.saveWithoutMetadata(level.registryAccess());
            tag.putBoolean("isAnimating", true);
            tag.putLong("animationStartTick", level.getGameTime() - 30);
            sky.loadWithComponents(tag, level.registryAccess());
            sky.clearSky(level);
            helper.assertTrue(level.getDayTime() < day100 + 8000 && level.getDayTime() > day100, "a medio aclararse");
            long morning = 101 * 24000L;
            level.setDayTime(morning);
            sky.clearSky(level);
            sky.returnAllSky(level);
            helper.assertTrue(level.getDayTime() == morning, "dormir a mitad no pierde el día ganado");

            level.setDayTime(48000 + 15000);
            sky.darkenSky(level);
            sky.returnAllSky(level);
            helper.assertTrue(level.getDayTime() == 48000 + 15000, "invocado de noche, la hora no cambia");
        } finally {
            level.setDayTime(before);
        }
        helper.succeed();
    }

    private static float localDifficulty(net.minecraft.server.level.ServerLevel level, BlockPos at) {
        return new net.minecraft.world.DifficultyInstance(net.minecraft.world.Difficulty.HARD, level.getDayTime(),
                level.getChunkAt(at).getInhabitedTime(), level.getMoonBrightness()).getEffectiveDifficulty();
    }

    private static AllDragonBallsEntity placed(net.minecraft.server.level.ServerLevel level, BlockPos at) {
        level.setBlock(at, ModBlocks.ALL_DRAGON_BALLS.get().defaultBlockState(), 3);
        return (AllDragonBallsEntity) level.getBlockEntity(at);
    }
}
