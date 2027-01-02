package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.worldgen.NamekCaveLife;
import com.hmc.zenkai.worldgen.NamekRootCave;
import com.hmc.zenkai.worldgen.NamekRootHall;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** La cueva de raíces de ajisa. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekRootCaveGameTests {
    private NamekRootCaveGameTests() {}

    /** Una sala tallada chunk a chunk: hueco amplio, raíces y una laguna que no se derrama, ni por dentro ni en las costuras. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void namekRootHallHoldsItsLagoon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        int y = 210, x0 = (base.getX() & ~15) - 16, z0 = (base.getZ() & ~15) - 16;
        BlockPos min = new BlockPos(x0, y, z0), max = new BlockPos(x0 + 47, y + 30, z0 + 47);
        int air = 0, water = 0, wood = 0;
        try {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) level.setBlock(p, ModBlocks.NAMEKIAN_STONE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            var hall = new NamekRootHall.Hall(x0 + 24, y + 8, z0 + 24, 15, 15, false, 77L, new NamekRootHall.Lagoon(x0 + 20, z0 + 24, 6, 3));
            var sites = java.util.List.of(NamekRootHall.alone(hall));
            for (int cx = 0; cx < 3; cx++) for (int cz = 0; cz < 3; cz++) NamekRootHall.apply(level, sites, x0 + cx * 16, z0 + cz * 16);
            for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                var state = level.getBlockState(p);
                if (state.isAir()) air++;
                if (state.is(ModBlocks.AJISA_ROOTWOOD.get())) wood++;
                if (!state.is(Blocks.WATER)) continue;
                water++;
                for (Direction d : Direction.values()) {
                    helper.assertTrue(d == Direction.UP || !level.getBlockState(p.relative(d)).isAir(), "La laguna se derrama en " + p + " hacia " + d);
                }
            }
        } finally {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        helper.assertTrue(air > 4000 && water > 80 && wood > 150, "Sala pobre: aire " + air + ", agua " + water + ", madera " + wood);
        helper.succeed();
    }

    /** La vaina se cuelga de un techo; apuntando al suelo no cabe y se come. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ajisaPodHangsOrGetsEaten(GameTestHelper helper) {
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, new net.minecraft.world.item.ItemStack(ModBlocks.AJISA_POD.get(), 2));
        player.getFoodData().setFoodLevel(10);
        BlockPos stone = helper.absolutePos(new BlockPos(2, 3, 2));
        helper.getLevel().setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        var center = net.minecraft.world.phys.Vec3.atCenterOf(stone);
        player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, hand,
                new net.minecraft.world.phys.BlockHitResult(center.add(0, 0.5, 0), Direction.UP, stone, false)));
        helper.assertTrue(helper.getLevel().getBlockState(stone.above()).isAir() && player.isUsingItem(), "Sobre el suelo no se pone a comerla");
        player.stopUsingItem();
        player.getMainHandItem().finishUsingItem(helper.getLevel(), player);
        helper.assertTrue(player.getFoodData().getFoodLevel() == 14 && player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION),
                "No alimenta o no deja ver a oscuras");
        player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, hand,
                new net.minecraft.world.phys.BlockHitResult(center.add(0, -0.5, 0), Direction.DOWN, stone, false)));
        helper.assertTrue(helper.getLevel().getBlockState(stone.below()).is(ModBlocks.AJISA_POD.get()), "No se cuelga del techo");
        helper.succeed();
    }

    /** En una sala y en un túnel salen raíces, vainas sostenidas y musgo, y el paso del túnel queda libre. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void namekRootCaveDressesWithoutBlockingTheWay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        int y = 150, x0 = base.getX() & ~15, z0 = base.getZ() & ~15;
        BlockPos min = new BlockPos(x0, y, z0), max = new BlockPos(x0 + 15, y + 17, z0 + 15);
        int wood = 0, root = 0, pod = 0, moss = 0;
        try {
            // height 14: sala; height 7 con 7 de ancho: túnel.
            for (int height : new int[]{14, 7}) {
                int half = height == 14 ? 7 : 3;
                for (long seed = 1; seed <= 6; seed++) {
                    for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                        boolean air = p.getY() >= y + 2 && p.getY() < y + 2 + height && Math.abs(p.getX() - (x0 + 7)) <= half;
                        level.setBlock(p, (air ? Blocks.AIR : ModBlocks.NAMEKIAN_STONE.get()).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    // Solo su sala: debajo, hasta el suelo del mundo de pruebas, hay un hueco enorme donde caerían las piezas.
                    NamekRootCave.apply(level, seed, x0, z0, (x, z) -> y + 2 + height + NamekCaveLife.COVER, p -> p.getY() >= y);
                    for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                        var state = level.getBlockState(p);
                        if (state.is(ModBlocks.AJISA_ROOTWOOD.get())) wood++;
                        if (state.is(ModBlocks.AJISA_ROOT.get())) root++;
                        if (state.is(ModBlocks.NAMEK_ROOT_MOSS.get())) moss++;
                        if (state.is(ModBlocks.AJISA_POD.get())) {
                            pod++;
                            helper.assertTrue(state.canSurvive(level, p), "Vaina sin sujeción en " + p);
                        }
                        if (height == 7 && Math.abs(p.getX() - (x0 + 7)) <= 1 && p.getY() >= y + 2 && p.getY() < y + 5) {
                            helper.assertTrue(!state.blocksMotion(), "El paso del túnel está tapado en " + p + ": " + state);
                        }
                    }
                }
            }
        } finally {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        helper.assertTrue(wood > 100 && root > 100 && pod > 10 && moss > 300,
                "Cueva pobre: madera " + wood + ", raíz " + root + ", vainas " + pod + ", musgo " + moss);
        helper.succeed();
    }
}
