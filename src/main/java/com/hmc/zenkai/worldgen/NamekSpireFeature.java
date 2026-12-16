package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Aguja de roca de Namek: columna alta y estrecha, con pie ancho, cintura fina, acanaladuras verticales y la cima plana con
 * hierba (la silueta de los pilares del anime, que también salen del mar). Solo se planta en suelo llano: ni en laderas ni
 * pegada a otra (la vecina cuenta como desnivel). Se descarta donde haya una estructura: las esferas de Namek se asientan con
 * la altura del terreno sin agujas y quedarían enterradas dentro.
 */
public class NamekSpireFeature extends Feature<NoneFeatureConfiguration> {

    /** Altura que asoma sobre el suelo, o sobre el agua si el pie está sumergido. */
    private static final int MIN_HEIGHT = 16;
    private static final int MAX_HEIGHT = 46;
    /** Desnivel máximo del suelo alrededor del pie. */
    private static final int MAX_SLOPE = 4;
    private static final int MIN_RADIUS = 3;
    private static final int MAX_RADIUS = 7;
    /** Radio de la cintura y de la cima respecto al de la base. */
    private static final double WAIST = 0.55;
    private static final double CAP = 0.85;
    private static final int CAP_LAYERS = 3;
    /** Desplazamiento lateral máximo del eje por bloque de altura. */
    private static final double MAX_LEAN = 0.08;
    /** Bloques que la base se hunde, para no quedar en el aire en una ladera. */
    private static final int SINK = 6;
    /** Alcance horizontal máximo (radio acanalado + inclinación), para buscar estructuras. */
    private static final int REACH = 15;
    /** Una de cada N agujas lleva racimos de cristal en su tercio alto, y una de cada M, una veta de oro a la vista. */
    private static final int CRYSTAL_ONE_IN = 4;
    private static final int GOLD_ONE_IN = 5;

    public NamekSpireFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        BlockPos origin = ctx.origin();
        RandomSource random = ctx.random();
        if (origin.getY() <= level.getMinBuildHeight() + SINK || nearStructure(level, origin)) return false;

        // Dos tiradas y la menor: muchas medianas y alguna que sobresale.
        int exposed = MIN_HEIGHT + Math.min(random.nextInt(MAX_HEIGHT - MIN_HEIGHT + 1),
                random.nextInt(MAX_HEIGHT - MIN_HEIGHT + 1));
        // Las altas, más gordas: una columna de 45 con radio 3 parece un palo.
        int radius = Math.clamp(exposed / 8 + random.nextInt(3), MIN_RADIUS, MAX_RADIUS);
        if (!flatGround(level, origin, radius + 3)) return false;
        int height = exposed + Math.max(0, ctx.chunkGenerator().getSeaLevel() - origin.getY());
        double leanX = (random.nextDouble() * 2 - 1) * MAX_LEAN;
        double leanZ = (random.nextDouble() * 2 - 1) * MAX_LEAN;
        int flutes = 3 + random.nextInt(4);
        double phase = random.nextDouble() * Math.PI * 2;

        BlockState stone = ModBlocks.NAMEKIAN_STONE.get().defaultBlockState();
        BlockState dirt = ModBlocks.NAMEKIAN_DIRT.get().defaultBlockState();
        BlockState grass = ModBlocks.NAMEKIAN_GRASS_BLOCK.get().defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int dy = -SINK; dy < height; dy++) {
            int y = origin.getY() + dy;
            if (y >= level.getMaxBuildHeight() - 1) break;
            double t = Math.max(0, dy) / (double) (height - 1);
            double factor = height - dy <= CAP_LAYERS ? CAP : 1.0 - (1.0 - WAIST) * Math.sin(t * Math.PI * 0.75);
            // Pie: los primeros bloques se abren, para que no parezca clavada en el suelo.
            if (dy < 5) factor += 0.07 * (5 - Math.max(0, dy));
            double r = radius * factor;
            double cx = origin.getX() + leanX * Math.max(0, dy);
            double cz = origin.getZ() + leanZ * Math.max(0, dy);
            int reach = (int) Math.ceil(r * 1.2) + 1;
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    int x = (int) Math.round(cx) + dx;
                    int z = (int) Math.round(cz) + dz;
                    double ox = x - cx, oz = z - cz;
                    double fluted = r * (1.0 + 0.18 * Math.sin(Math.atan2(oz, ox) * flutes + phase));
                    if (ox * ox + oz * oz > fluted * fluted) continue;
                    BlockState state = stone;
                    // Cima con suelo: la última capa hierba (si no está bajo el agua) y debajo tierra.
                    if (dy == height - 1) state = level.getFluidState(pos.set(x, y, z)).isEmpty() ? grass : stone;
                    else if (dy == height - 2) state = dirt;
                    level.setBlock(pos.set(x, y, z), state, Block.UPDATE_CLIENTS);
                }
            }
        }

        Axis axis = new Axis(origin, leanX, leanZ, height);
        if (random.nextInt(CRYSTAL_ONE_IN) == 0) addCrystals(level, random, axis);
        if (random.nextInt(GOLD_ONE_IN) == 0) addGoldVein(level, random, axis);
        return true;
    }

    /** Eje (inclinado) de una aguja ya levantada, para encontrar su cara exterior a una altura y en una dirección. */
    record Axis(BlockPos origin, double leanX, double leanZ, int height) {
        /** Último bloque de piedra namek saliendo del eje hacia {@code out}, a {@code dy} del pie, o {@code null}. */
        BlockPos face(WorldGenLevel level, int dy, Direction out, int lateral) {
            Direction side = out.getClockWise();
            BlockPos pos = new BlockPos((int) Math.round(origin.getX() + leanX * dy), origin.getY() + dy,
                    (int) Math.round(origin.getZ() + leanZ * dy)).relative(side, lateral);
            BlockPos last = null;
            for (int i = 0; i <= MAX_RADIUS + 3; i++) {
                if (level.getBlockState(pos).is(ModBlocks.NAMEKIAN_STONE.get())) last = pos;
                else if (last != null) return last;
                pos = pos.relative(out);
            }
            return null;
        }
    }

    /** 1-2 cristales germinales en la cara exterior del tercio alto, cada uno con su racimo ya crecido. */
    static void addCrystals(WorldGenLevel level, RandomSource random, Axis axis) {
        Direction out = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        int wanted = 1 + random.nextInt(NamekCrystalOutcropFeature.MAX_BUDDING);
        int base = axis.height * 2 / 3 + random.nextInt(Math.max(1, axis.height / 3 - CAP_LAYERS - 2));
        int placed = 0;
        for (int i = 0; i < wanted * 12 && placed < wanted; i++) {
            BlockPos stone = axis.face(level, base + random.nextInt(5) - 2, out, random.nextInt(3) - 1);
            if (stone == null || !level.isEmptyBlock(stone.relative(out))) continue;
            NamekCrystalOutcropFeature.placeBudding(level, stone, out);
            placed++;
        }
    }

    /** Franja de mena que sube por la cara exterior, zigzagueando un bloque a los lados. */
    static void addGoldVein(WorldGenLevel level, RandomSource random, Axis axis) {
        Direction out = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        int wanted = 4 + random.nextInt(4);
        int dy = axis.height / 2 + random.nextInt(Math.max(1, axis.height / 2 - wanted - CAP_LAYERS));
        int lateral = 0;
        for (int i = 0; i < wanted; i++, dy++) {
            BlockPos stone = axis.face(level, dy, out, lateral);
            if (stone != null) level.setBlock(stone, ModBlocks.NAMEKIAN_GOLD_ORE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            lateral = Math.clamp(lateral + random.nextInt(3) - 1, -1, 1);
        }
    }

    private static boolean flatGround(WorldGenLevel level, BlockPos origin, int ring) {
        int center = level.getHeight(Heightmap.Types.OCEAN_FLOOR, origin.getX(), origin.getZ());
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * i / 4;
            int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, origin.getX() + (int) Math.round(Math.cos(angle) * ring),
                    origin.getZ() + (int) Math.round(Math.sin(angle) * ring));
            if (Math.abs(y - center) > MAX_SLOPE) return false;
        }
        return true;
    }

    static boolean nearStructure(WorldGenLevel level, BlockPos origin) {
        if (!(level instanceof WorldGenRegion region)) return false;
        var structures = level.getLevel().structureManager().forWorldGenRegion(region);
        for (int dx = -REACH; dx <= REACH; dx += REACH) {
            for (int dz = -REACH; dz <= REACH; dz += REACH) {
                ChunkPos chunk = new ChunkPos(origin.offset(dx, 0, dz));
                if (!structures.startsForStructure(chunk, s -> true).isEmpty()) return true;
            }
        }
        return false;
    }
}
