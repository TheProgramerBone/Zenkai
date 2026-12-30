package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekJellyfishEntity;
import com.hmc.zenkai.content.entity.namek.NamekNautilusEntity;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.worldgen.NamekNest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Mobs de cueva de Namek (nautilo de techo y medusa) y la concha enterrada del nido. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekCaveMobGameTests {
    private NamekCaveMobGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekNautilusHangsAndAnyHitKnocksItDown(GameTestHelper helper) {
        NamekNautilusEntity nautilus = helper.spawn(ModEntities.NAMEK_NAUTILUS.get(), new BlockPos(3, 6, 3));
        try {
            nautilus.hang();
            helper.assertTrue(nautilus.isHanging() && nautilus.isLit() && nautilus.isNoGravity(), "No queda colgado y encendido");
            nautilus.hurt(helper.getLevel().damageSources().generic(), 1F);
            helper.assertTrue(!nautilus.isHanging() && !nautilus.isLit() && !nautilus.isNoGravity(), "Un golpe no lo tira");
            helper.assertTrue(!nautilus.isStunned(), "Un golpe que no es de ki no aturde");
        } finally {
            nautilus.discard();
        }
        helper.succeed();
    }

    /** Sin techo encima, un colgado se cae solo: es lo que pasa cuando le pican el bloque. Con cielo: si no, el marco del test pone barreras encima. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 60, skyAccess = true)
    public static void namekNautilusFallsWithoutCeiling(GameTestHelper helper) {
        NamekNautilusEntity nautilus = helper.spawn(ModEntities.NAMEK_NAUTILUS.get(), new BlockPos(3, 6, 3));
        nautilus.hang();
        helper.succeedWhen(() -> helper.assertTrue(!nautilus.isHanging(), "Sigue colgado del aire"));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekJellyfishGoesIntoAGlassBottle(GameTestHelper helper) {
        NamekJellyfishEntity jelly = helper.spawn(ModEntities.NAMEK_JELLYFISH.get(), new BlockPos(3, 3, 3));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
        jelly.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(jelly.isRemoved(), "La medusa sigue suelta");
        helper.assertTrue(player.getMainHandItem().is(ModBlocks.NAMEK_JELLYFISH_JAR.get().asItem()), "No quedó el frasco en la mano");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekNautilusGrabsAndAKiHitFreesTheVictim(GameTestHelper helper) {
        NamekNautilusEntity nautilus = helper.spawn(ModEntities.NAMEK_NAUTILUS.get(), new BlockPos(3, 2, 3));
        var victim = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(5, 2, 3));
        try {
            nautilus.grab(victim);
            nautilus.tick();
            helper.assertTrue(nautilus.isGrabbing() && nautilus.distanceTo(victim) < 1.5, "No se pega a su víctima");
            var ki = helper.getLevel().damageSources().source(com.hmc.zenkai.registry.ModDamageTypes.KI_BLAST);
            nautilus.hurt(ki, 1F);
            helper.assertTrue(!nautilus.isGrabbing() && nautilus.isStunned(), "Un golpe de ki no lo despega y aturde");
        } finally {
            nautilus.discard();
            victim.discard();
        }
        helper.succeed();
    }

    /** El farol enciende un bloque de luz invisible, y ese bloque se va solo cuando deja de haber farol. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 60, skyAccess = true)
    public static void namekNautilusLureLightGoesAway(GameTestHelper helper) {
        NamekNautilusEntity nautilus = helper.spawn(ModEntities.NAMEK_NAUTILUS.get(), new BlockPos(3, 6, 3));
        nautilus.setNoAi(true);
        nautilus.hang();
        var box = new net.minecraft.world.phys.AABB(nautilus.blockPosition()).inflate(2);
        java.util.function.BooleanSupplier lit = () -> BlockPos.betweenClosedStream(box)
                .anyMatch(p -> helper.getLevel().getBlockState(p).is(ModBlocks.NAMEK_LURE_LIGHT.get()));
        helper.assertTrue(lit.getAsBoolean(), "Colgado no ilumina");
        nautilus.discard();
        helper.succeedWhen(() -> helper.assertTrue(!lit.getAsBoolean(), "La luz se quedó huérfana"));
    }

    /** El nido trae conchas enterradas, con su block entity (el evento de NeoForge) y algo dentro para el pincel. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void namekNestBuriesShellsForTheBrush(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        var ch = new NamekNest.Chamber(base.getX(), 230, base.getZ(), 4242L);
        int r = 30;
        BlockPos min = new BlockPos(ch.x() - r, ch.floor() - 12, ch.z() - r);
        BlockPos max = new BlockPos(ch.x() + r - 1, ch.floor() + 28, ch.z() + r - 1);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        try {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) level.setBlock(p, ModBlocks.NAMEKIAN_STONE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            NamekNest.apply(level, ch, min.getX(), min.getZ(), max.getX(), max.getZ(), false);
            int found = 0;
            BrushableBlockEntity first = null;
            for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                if (!level.getBlockState(p).is(ModBlocks.NAMEK_BURIED_SHELL.get())) continue;
                found++;
                if (first == null && level.getBlockEntity(p) instanceof BrushableBlockEntity be) first = be;
            }
            helper.assertTrue(found >= 2 && first != null, "Pocas conchas enterradas: " + found);
            first.unpackLootTable(player);
            helper.assertTrue(!first.getItem().isEmpty(), "La concha no lleva nada dentro");
        } finally {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }
}
