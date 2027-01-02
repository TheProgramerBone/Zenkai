package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;

/**
 * La vida de las cuevas normales de Namek (las que no son inundada ni nido): manchas de plantas, charcos, lianas y liquen
 * con tramos de roca desnuda entre ellas, y de vez en cuando un hallazgo (costillar, campamento, altar, conchas).
 * <p>
 * Nada excava: solo se viste la piedra namek y se ocupa aire bajo tierra. Como {@link NamekGrotto}, el ambiente depende solo
 * de la semilla y la posición, así que cada chunk pinta lo suyo.
 */
public final class NamekCaveLife {
    private NamekCaveLife() {}

    public enum Finding { RIBCAGE, CAMP, ALTAR, SHELLS }

    public static final ResourceKey<LootTable> CAMP_LOOT = loot("chests/namek_cave_camp");
    public static final ResourceKey<LootTable> ALTAR_LOOT = loot("chests/namek_cave_altar");

    /** Roca que debe quedar entre la cueva y el suelo de arriba para vestirla. */
    public static final int COVER = 8;
    /** Por encima de este valor de ruido hay mancha (pocas: las cuevas normales son sobre todo roca). */
    private static final double PATCH = 0.60;
    /** Lado de la celda en la que cabe una mata. */
    private static final int CLUMP = 6;
    /** Fracción de chunks que prueban a poner un hallazgo. */
    private static final double FINDING_CHANCE = 1.0 / 30;

    private static ResourceKey<LootTable> loot(String path) {
        return ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path));
    }

    /**
     * Viste un chunk. {@code ground} da la Y del terreno en cada columna (solo se toca lo que queda {@link #COVER} por debajo) y
     * {@code taken} marca lo que es de otro, como la cámara del nido.
     */
    public static void apply(WorldGenLevel level, long seed, int minX, int minZ, IntBinaryOperator ground,
                             Predicate<BlockPos> taken) {
        finding(level, seed, minX, minZ, ground, taken);
        var pos = new BlockPos.MutableBlockPos();
        int bottom = level.getMinBuildHeight() + 5;
        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                int top = ground.applyAsInt(x, z) - COVER;
                for (int y = bottom; y <= top; y++) {
                    if (noise(seed, x / 18.0, y / 10.0, z / 18.0) < PATCH) continue;
                    pos.set(x, y, z);
                    if (level.getBlockState(pos).isAir() && !taken.test(pos) && !caveBiome(level, pos)) {
                        dress(level, seed, pos.immutable());
                    }
                }
            }
        }
    }

    /** Las cuevas con bioma propio ya tienen su decoración. */
    private static boolean caveBiome(WorldGenLevel level, BlockPos pos) {
        var biome = level.getBiome(pos);
        return biome.is(ModBiomes.NAMEK_FLOODED_CAVE) || biome.is(ModBiomes.NAMEK_NEST_CAVE) || biome.is(ModBiomes.NAMEK_ROOT_CAVE);
    }

    private static boolean stone(WorldGenLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(ModBlocks.NAMEKIAN_STONE.get());
    }

    /** Lo que le toca a una celda de aire dentro de una mancha. */
    private static void dress(WorldGenLevel level, long seed, BlockPos pos) {
        double roll = unit(mix(seed ^ pos.asLong()));
        BlockPos below = pos.below(), above = pos.above();
        if (stone(level, below)) {
            // Matas de una sola especie con césped alrededor; celda a celda salía confeti.
            int cx = Math.floorDiv(pos.getX(), CLUMP), cz = Math.floorDiv(pos.getZ(), CLUMP);
            long h = mix(seed + 3 ^ (cx * 341873128712L + cz * 132897987541L));
            double away = Math.hypot(pos.getX() - cx * CLUMP - 1.5 - 3 * unit(mix(h + 1)), pos.getZ() - cz * CLUMP - 1.5 - 3 * unit(mix(h + 2)));
            double radius = 1.4 + 1.4 * unit(mix(h + 3)), kind = unit(mix(h + 4));
            if (kind < 0.85 && away < radius && roll < (kind < 0.70 ? 0.62 : 0.30)) {
                if (kind < 0.40) plant(level, pos, ModBlocks.NAMEK_SPIRAL_FERN.get());
                else if (kind < 0.70) plant(level, pos, ModBlocks.NAMEK_DEW_TUFT.get());
                else set(level, pos, ModBlocks.NAMEK_LAMP_MUSHROOM.get().defaultBlockState());
            } else if (kind < 0.70 && away < radius + 1 && roll < 0.8) {
                set(level, below, ModBlocks.NAMEKIAN_GRASS_BLOCK.get().defaultBlockState());
            } else if (noise(seed + 5, pos.getX() / 7.0, pos.getY() / 4.0, pos.getZ() / 7.0) > 0.64 && holds(level, below)) {
                set(level, below, Blocks.WATER.defaultBlockState());
            } else if (roll < 0.08) lichen(level, pos);
        } else if (stone(level, above)) {
            if (roll < 0.10) vine(level, pos, 1 + (int) (roll * 1000) % 3);
            else if (roll < 0.17) lichen(level, pos);
        } else if (roll < 0.10) {
            lichen(level, pos);
        }
    }

    /** Las plantas bajas piden tierra: se pone césped namek debajo, que además es el tapiz de la mancha. */
    private static void plant(WorldGenLevel level, BlockPos pos, Block plant) {
        set(level, pos.below(), ModBlocks.NAMEKIAN_GRASS_BLOCK.get().defaultBlockState());
        set(level, pos, plant.defaultBlockState());
    }

    /** ¿Aguanta un charco este bloque sin derramarse? Fondo y costados macizos o con agua. */
    static boolean holds(WorldGenLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            if (d == Direction.UP) continue;
            BlockPos side = pos.relative(d);
            BlockState state = level.getBlockState(side);
            boolean water = d != Direction.DOWN && state.is(Blocks.WATER);
            if (!water && !state.isCollisionShapeFullBlock(level, side)) return false;
        }
        return true;
    }

    private static void lichen(WorldGenLevel level, BlockPos pos) {
        BlockState state = ModBlocks.NAMEK_ROCK_LICHEN.get().defaultBlockState();
        boolean any = false;
        for (Direction d : Direction.values()) {
            if (!stone(level, pos.relative(d))) continue;
            state = state.setValue(MultifaceBlock.getFaceProperty(d), true);
            any = true;
        }
        if (any) set(level, pos, state);
    }

    /** Moho colgante, sin llegar nunca al suelo: quedan dos bloques libres por debajo de la punta. */
    private static void vine(WorldGenLevel level, BlockPos top, int length) {
        int free = 0;
        while (free < length + 2 && level.getBlockState(top.below(free)).isAir()) free++;
        int n = Math.min(length, free - 2);
        for (int i = 0; i < n; i++) {
            // La punta nace vieja: si no, crecería hasta cerrar los dos bloques libres.
            set(level, top.below(i), i == n - 1 ? ModBlocks.NAMEK_MOSS_VINES.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.GrowingPlantHeadBlock.AGE, 25) : ModBlocks.NAMEK_MOSS_VINES_PLANT.get().defaultBlockState());
        }
    }

    // ── Hallazgos ────────────────────────────────────────────────────────────

    /** Como mucho uno por chunk: sortea, y prueba unos cuantos suelos de cueva hasta que quepa. */
    private static void finding(WorldGenLevel level, long seed, int minX, int minZ, IntBinaryOperator ground,
                                Predicate<BlockPos> taken) {
        long h = mix(seed ^ mix(((long) minX << 32) ^ (minZ & 0xFFFFFFFFL)));
        if (unit(h) >= FINDING_CHANCE) return;
        List<BlockPos> floors = new ArrayList<>();
        var pos = new BlockPos.MutableBlockPos();
        for (int x = minX + 2; x < minX + 14; x++) {
            for (int z = minZ + 2; z < minZ + 14; z++) {
                int top = ground.applyAsInt(x, z) - COVER;
                for (int y = level.getMinBuildHeight() + 5; y <= top; y++) {
                    pos.set(x, y, z);
                    if (level.getBlockState(pos).isAir() && stone(level, pos.below()) && !taken.test(pos) && !caveBiome(level, pos)) {
                        floors.add(pos.immutable());
                    }
                }
            }
        }
        if (floors.isEmpty()) return;
        Finding kind = Finding.values()[(int) Math.floorMod(mix(h + 1), (long) Finding.values().length)];
        for (int i = 0; i < 24; i++) {
            BlockPos at = floors.get((int) Math.floorMod(mix(h + 10 + i), (long) floors.size()));
            if (place(level, kind, at, mix(h + 2))) return;
        }
    }

    /**
     * Intenta poner un hallazgo con su centro en {@code at} (la celda de aire sobre el suelo). Devuelve false, sin tocar nada,
     * si ahí no cabe.
     */
    public static boolean place(WorldGenLevel level, Finding kind, BlockPos at, long h) {
        // «along» es el eje largo y «side» el de fondo.
        Direction along = Direction.from2DDataValue((int) Math.floorMod(h, 4L));
        Direction side = along.getClockWise();
        return switch (kind) {
            case RIBCAGE -> ribcage(level, at, along, side);
            case CAMP -> camp(level, at, along, side);
            case ALTAR -> altar(level, at, along, side);
            case SHELLS -> shells(level, at, h);
        };
    }

    private static BlockPos at(BlockPos origin, Direction along, int a, Direction side, int s, int up) {
        return origin.relative(along, a).relative(side, s).above(up);
    }

    /** ¿Hay sitio? Casi todo aire en la caja y suelo debajo en buena parte de la planta. */
    private static boolean fits(WorldGenLevel level, BlockPos origin, Direction along, Direction side,
                                int a0, int a1, int s0, int s1, int height, double air, double support) {
        int open = 0, cells = 0, held = 0, columns = 0;
        for (int a = a0; a <= a1; a++) {
            for (int s = s0; s <= s1; s++) {
                columns++;
                if (level.getBlockState(at(origin, along, a, side, s, -1)).isSolid()) held++;
                for (int y = 0; y < height; y++) {
                    cells++;
                    if (level.getBlockState(at(origin, along, a, side, s, y)).isAir()) open++;
                }
            }
        }
        return open >= air * cells && held >= support * columns;
    }

    private static void intoAir(WorldGenLevel level, BlockPos pos, BlockState state) {
        if (level.getBlockState(pos).isAir()) set(level, pos, state);
    }

    /** Baja desde {@code top} rellenando el aire: un poste o una costilla que llega al suelo aunque sea irregular. */
    private static void down(WorldGenLevel level, BlockPos top, BlockState state, int max) {
        for (int i = 0; i < max && level.getBlockState(top.below(i)).isAir(); i++) set(level, top.below(i), state);
    }

    private static BlockState bone(Direction.Axis axis) {
        return Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
    }

    /** Espinazo a lo largo con la cola que baja, costillas curvas cada dos bloques y el cráneo en un extremo. */
    private static boolean ribcage(WorldGenLevel level, BlockPos origin, Direction along, Direction side) {
        if (!fits(level, origin, along, side, -4, 5, -3, 3, 5, 0.65, 0.6)) return false;
        BlockState spine = bone(along.getAxis()), arm = bone(side.getAxis()), leg = bone(Direction.Axis.Y);
        for (int a = -4; a <= 3; a++) intoAir(level, at(origin, along, a, side, 0, 4), spine);
        intoAir(level, at(origin, along, -5, side, 0, 3), spine);
        intoAir(level, at(origin, along, -6, side, 0, 2), spine);
        for (int a = -4; a <= 2; a += 2) {
            for (int s = -1; s <= 1; s += 2) {
                intoAir(level, at(origin, along, a, side, s, 4), arm);
                intoAir(level, at(origin, along, a, side, 2 * s, 3), arm);
                if (a == -4) {
                    // El último par es más corto: queda colgando.
                    down(level, at(origin, along, a, side, 2 * s, 2), leg, 2);
                    continue;
                }
                intoAir(level, at(origin, along, a, side, 3 * s, 2), arm);
                intoAir(level, at(origin, along, a, side, 3 * s, 1), leg);
                // La punta vuelve hacia dentro; si el suelo está más abajo, baja hasta tocarlo.
                down(level, at(origin, along, a, side, 2 * s, 0), arm, 4);
            }
        }
        // Cráneo: caja de 3×3×2 con dos cuencas en la frente, y el hocico por delante.
        for (int s = -1; s <= 1; s++) {
            for (int a = 4; a <= 5; a++) {
                down(level, at(origin, along, a, side, s, 0), leg, 3);
                for (int y = 1; y < 3; y++) {
                    if (a == 5 && y == 1 && s != 0) continue;
                    intoAir(level, at(origin, along, a, side, s, y), spine);
                }
            }
        }
        intoAir(level, at(origin, along, 6, side, 0, 0), spine);
        return true;
    }

    /** Refugio abandonado: tarima, dos postes con tejado de hojas, mesa, cofre y una lámpara. */
    private static boolean camp(WorldGenLevel level, BlockPos origin, Direction along, Direction side) {
        if (!fits(level, origin, along, side, -2, 2, -2, 1, 4, 0.75, 0.75)) return false;
        BlockState planks = ModBlocks.AJISA_PLANKS.get().defaultBlockState();
        for (int a = -2; a <= 2; a++) {
            for (int s = -2; s <= 1; s++) {
                BlockPos floor = at(origin, along, a, side, s, -1);
                // Faltan tablas: lleva mucho tiempo vacío.
                if (stone(level, floor) && Math.floorMod(mix(floor.asLong()), 5L) != 0) set(level, floor, planks);
            }
        }
        BlockState log = ModBlocks.AJISA_LOG.get().defaultBlockState();
        for (int a = -2; a <= 2; a += 4) down(level, at(origin, along, a, side, -2, 2), log, 5);
        BlockState leaves = ModBlocks.AJISA_LEAVES.get().defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int a = -2; a <= 2; a++) {
            intoAir(level, at(origin, along, a, side, -2, 3), leaves);
            intoAir(level, at(origin, along, a, side, -1, 3), leaves);
            if (a != 2) intoAir(level, at(origin, along, a, side, 0, 2), leaves);
        }
        chest(level, at(origin, along, -1, side, -1, 0), side, CAMP_LOOT);
        intoAir(level, at(origin, along, 0, side, -1, 0), Blocks.CRAFTING_TABLE.defaultBlockState());
        intoAir(level, at(origin, along, 1, side, -1, 0), ModBlocks.NAMEKIAN_LAMP.get().defaultBlockState());
        return true;
    }

    /** Tarima de nácar, dos pilares con lámpara perla y el cofre sobre el pedestal. */
    private static boolean altar(WorldGenLevel level, BlockPos origin, Direction along, Direction side) {
        if (!fits(level, origin, along, side, -2, 2, -1, 1, 4, 0.8, 0.8)) return false;
        BlockState nacre = ModBlocks.NAMEK_POLISHED_NACRE.get().defaultBlockState();
        for (int a = -2; a <= 2; a++) {
            for (int s = -1; s <= 1; s++) down(level, at(origin, along, a, side, s, -1), nacre, 3);
        }
        for (int a = -2; a <= 2; a++) {
            for (int s = -1; s <= 0; s++) set(level, at(origin, along, a, side, s, -1), nacre);
        }
        for (int a = -2; a <= 2; a += 4) {
            intoAir(level, at(origin, along, a, side, -1, 0), nacre);
            intoAir(level, at(origin, along, a, side, -1, 1), nacre);
            intoAir(level, at(origin, along, a, side, -1, 2), ModBlocks.NAMEK_PEARL_LAMP.get().defaultBlockState());
        }
        intoAir(level, at(origin, along, 0, side, -1, 0), nacre);
        chest(level, at(origin, along, 0, side, -1, 1), side, ALTAR_LOOT);
        return true;
    }

    private static void chest(WorldGenLevel level, BlockPos pos, Direction facing, ResourceKey<LootTable> loot) {
        if (!level.getBlockState(pos).isAir()) return;
        set(level, pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing));
        RandomizableContainer.setBlockEntityLootTable(level, level.getRandom(), pos, loot);
    }

    /** Un puñado de conchas enterradas a ras de suelo. */
    private static boolean shells(WorldGenLevel level, BlockPos origin, long h) {
        int placed = 0;
        for (int i = 0; i < 12 && placed < 4; i++) {
            long r = mix(h + i);
            BlockPos column = origin.offset((int) Math.floorMod(r, 5L) - 2, 0, (int) Math.floorMod(r >> 8, 5L) - 2);
            for (int dy = 2; dy >= -2; dy--) {
                BlockPos floor = column.above(dy - 1);
                if (!stone(level, floor) || !level.getBlockState(floor.above()).isAir()) continue;
                set(level, floor, ModBlocks.NAMEK_BURIED_SHELL.get().defaultBlockState());
                if (level.getBlockEntity(floor) instanceof BrushableBlockEntity brushable) {
                    brushable.setLootTable(NamekNest.BURIED_SHELL_LOOT, r);
                }
                placed++;
                break;
            }
        }
        return placed > 0;
    }

    private static void set(WorldGenLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    /** Ruido de valores suave en [0,1]. */
    private static double noise(long seed, double x, double y, double z) {
        int ix = Mth.floor(x), iy = Mth.floor(y), iz = Mth.floor(z);
        double fx = Mth.smoothstep(x - ix), fy = Mth.smoothstep(y - iy), fz = Mth.smoothstep(z - iz);
        return Mth.lerp3(fx, fy, fz,
                corner(seed, ix, iy, iz), corner(seed, ix + 1, iy, iz), corner(seed, ix, iy + 1, iz), corner(seed, ix + 1, iy + 1, iz),
                corner(seed, ix, iy, iz + 1), corner(seed, ix + 1, iy, iz + 1), corner(seed, ix, iy + 1, iz + 1), corner(seed, ix + 1, iy + 1, iz + 1));
    }

    private static double corner(long seed, int x, int y, int z) {
        return unit(mix(seed ^ (x * 341873128712L + y * 42317861L + z * 132897987541L)));
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    private static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
