package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.worldgen.NamekGrotto;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;

/** La cueva inundada de Namek: su red de grutas y lo que talla en la roca. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekGrottoGameTests {
    private NamekGrottoGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekGrottoLinksEveryRoom(GameTestHelper helper) {
        for (long seed = 1; seed <= 20; seed++) {
            var layout = NamekGrotto.layout(seed, 0, 0, 0);
            var reached = new HashSet<NamekGrotto.Room>();
            reached.add(layout.rooms().getFirst());
            for (int i = 0; i < layout.rooms().size(); i++) {
                for (var link : layout.links()) {
                    if (reached.contains(link.from())) reached.add(link.to());
                    if (reached.contains(link.to())) reached.add(link.from());
                }
            }
            helper.assertTrue(reached.size() == 12, "Semilla " + seed + ": grutas sueltas, solo " + reached.size());
        }
        helper.succeed();
    }

    /** En seco sale una rampa caminable que asoma; bajo el mar, una sima que acaba en el lecho. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekGrottoHasEntrances(GameTestHelper helper) {
        for (long seed = 1; seed <= 20; seed++) {
            var base = NamekGrotto.layout(seed, 0, 0, 20);
            var dry = NamekGrotto.withEntrances(base, 0, 0, 63, (x, z) -> 70);
            helper.assertTrue(dry.shafts().isEmpty() && !dry.tubes().isEmpty(), "Semilla " + seed + ": en tierra faltan rampas");
            int mouths = 0;
            for (var tube : dry.tubes()) {
                double run = Math.hypot(tube.x2() - tube.x1(), tube.z2() - tube.z1());
                helper.assertTrue(tube.y2() - tube.y1() <= run * 0.7 + 0.01, "Semilla " + seed + ": rampa demasiado empinada");
                helper.assertTrue(Math.hypot(tube.x2(), tube.z2()) <= 168, "Semilla " + seed + ": la rampa se sale de la mancha");
                if (tube.y2() >= 70) mouths++;
            }
            helper.assertTrue(mouths == 3, "Semilla " + seed + ": asoman " + mouths + " rampas");
            var sea = NamekGrotto.withEntrances(base, 0, 0, 63, (x, z) -> 45);
            helper.assertTrue(sea.shafts().size() == 3 && sea.shafts().stream().allMatch(s -> s.top() == 45),
                    "Semilla " + seed + ": bajo el mar faltan simas");
        }
        helper.succeed();
    }

    /** En roca maciza talla la gruta central con agua, aire y orilla, y el agua no queda con ningún costado abierto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void namekGrottoCarvesAContainedPool(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        var layout = NamekGrotto.layout(4242L, base.getX(), base.getZ(), 215);
        int r = 28;
        BlockPos min = new BlockPos(base.getX() - r, 200, base.getZ() - r);
        BlockPos max = new BlockPos(base.getX() + r - 1, 236, base.getZ() + r - 1);
        try {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) level.setBlock(p, ModBlocks.NAMEKIAN_STONE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            NamekGrotto.apply(level, layout, min.getX(), min.getZ(), max.getX(), max.getZ());
            int water = 0, air = 0, shore = 0;
            for (BlockPos p : BlockPos.betweenClosed(min.offset(1, 1, 1), max.offset(-1, -1, -1))) {
                var state = level.getBlockState(p);
                if (state.is(Blocks.WATER)) {
                    water++;
                    for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                        helper.assertTrue(!level.getBlockState(p.relative(d)).isAir(), "Agua con un costado al aire en " + p);
                    }
                } else if (state.isAir()) {
                    air++;
                    helper.assertTrue(p.getY() > 215, "Aire bajo el nivel del agua en " + p);
                } else if (p.getY() == 215 && state.is(ModBlocks.NAMEKIAN_SAND.get()) && level.getBlockState(p.above()).isAir()) {
                    shore++;
                }
            }
            helper.assertTrue(water > 2000 && air > 2000 && shore > 100, "Gruta pobre: agua " + water + ", aire " + air + ", orilla " + shore);
        } finally {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }
}
