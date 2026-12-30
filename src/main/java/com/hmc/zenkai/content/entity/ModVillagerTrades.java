package com.hmc.zenkai.content.entity;

import com.hmc.zenkai.content.entity.namek.NamekianJob;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ItemLike;

import java.util.Optional;

/**
 * Tradeos del namekiano.
 * La moneda es el CRISTAL DE NAMEK, no la esmeralda: la esmeralda no existe en Namek a
 * propósito, para que la economía del planeta sea suya y no un apéndice del overworld.
 * Convenciones:
 *  - buy(...)     = el jugador PAGA cristales y RECIBE algo.
 *  - sellFor(...) = el jugador ENTREGA material y RECIBE cristales.
 *  - priceMultiplier 0.05 = poca inflación; 0.0 = precio fijo, para lo que es clave.
 * Anclaje de precios: 1 diamante = 5 cristales. Lo demás cuelga de ahí. Vender carbón
 * rinde 0,06 cristales por unidad, así que comerciar nunca supera a minar; es un colchón
 * para cuando el jugador tiene de sobra de una cosa y le falta otra.
 */
public final class ModVillagerTrades {
    private ModVillagerTrades() {}

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static ItemLike currency() { return ModItems.NAMEK_CRYSTAL.get(); }

    /** Comprar: pagar `crystals` -> recibir `result` x`resultN`. */
    private static VillagerTrades.ItemListing buy(int crystals,
                                                  ItemLike result, int resultN,
                                                  int maxUses, int xp, float mult) {
        return (Entity e, RandomSource r) -> new MerchantOffer(
                new ItemCost(currency(), crystals),
                new ItemStack(result, resultN),
                maxUses, xp, mult);
    }

    /** Comprar con un segundo coste además de los cristales. */
    private static VillagerTrades.ItemListing buy2(int crystals,
                                                   ItemLike costB, int bN,
                                                   ItemLike result, int resultN,
                                                   int maxUses, int xp, float mult) {
        return (Entity e, RandomSource r) -> new MerchantOffer(
                new ItemCost(currency(), crystals),
                Optional.of(new ItemCost(costB, bN)),
                new ItemStack(result, resultN),
                maxUses, xp, mult);
    }

    /** Vender: entregar `give` x`giveN` -> recibir cristales. */
    private static VillagerTrades.ItemListing sellFor(ItemLike give, int giveN,
                                                      int crystals,
                                                      int maxUses, int xp, float mult) {
        return (Entity e, RandomSource r) -> new MerchantOffer(
                new ItemCost(give, giveN),
                new ItemStack(currency().asItem(), crystals),
                maxUses, xp, mult);
    }

    /** Entregar `give` x`giveN` -> recibir algo que no son cristales. */
    private static VillagerTrades.ItemListing barter(ItemLike give, int giveN, ItemLike result, int maxUses, int xp, float mult) {
        return (Entity e, RandomSource r) -> new MerchantOffer(
                new ItemCost(give, giveN), new ItemStack(result), maxUses, xp, mult);
    }

    // ── Tradeos por nivel ─────────────────────────────────────────────────────

    /**
     * Criterio (2026-12-15): lo que el jugador COMPRA es lo que no sale de minar en Namek (katchin, agua curativa, flora propia y
     * piezas terminadas); lo que VENDE es el sobrante de minar (lapis, cobre, hierro, redstone, oro). El carbón ya no se compra:
     * ninguna receta del mod lo usa.
     */

    /** Nivel 1 — Novato: lo barato, para que la primera aldea ya sirva de algo. */
    public static final VillagerTrades.ItemListing[] LEVEL_1 = {
            buy(2, ModBlocks.AJISA_SAPLING.get(), 1, 16, 2, 0.05f),
            buy(2, ModBlocks.NAMEKIAN_SAND.get(), 8, 16, 2, 0.05f),
            buy(1, ModItems.NAMEK_BERRY.get(), 4, 16, 2, 0.05f),
            sellFor(Items.LAPIS_LAZULI, 12, 2, 16, 2, 0.05f),
            sellFor(ModItems.NAMEK_FISH.get(), 4, 1, 16, 2, 0.05f),
    };

    /** Nivel 2 — Aprendiz: la hierba medicinal, la flora y los metales básicos. */
    public static final VillagerTrades.ItemListing[] LEVEL_2 = {
            buy(3, ModItems.NAMEKIAN_HERB_SEEDS.get(), 2, 12, 5, 0.05f),
            buy(2, ModBlocks.NAMEK_LAMP_MUSHROOM.get(), 4, 12, 5, 0.05f),
            sellFor(ModBlocks.NAMEK_PEARL_EGGS.get(), 4, 1, 12, 5, 0.05f),
            sellFor(Items.RAW_IRON, 12, 3, 12, 5, 0.05f),
            sellFor(Items.RAW_COPPER, 16, 2, 12, 5, 0.05f),
            sellFor(Items.REDSTONE, 16, 2, 12, 5, 0.05f),
    };

    /** Nivel 3 — Oficial: material de construcción de templos y el agua curativa. */
    public static final VillagerTrades.ItemListing[] LEVEL_3 = {
            buy(4, ModBlocks.SACRED_STONE_BLOCK.get(), 8, 12, 10, 0.05f),
            buy(4, ModItems.HEALING_WATER_BUCKET.get(), 1, 8, 10, 0.05f),
            sellFor(Items.RAW_GOLD, 8, 4, 12, 10, 0.05f),
    };

    /** Nivel 4 — Experto: las variantes trabajadas, el katchin (no sale de Namek) y el diamante. */
    public static final VillagerTrades.ItemListing[] LEVEL_4 = {
            buy(5, ModBlocks.POLISHED_SACRED_STONE.get(), 8, 8, 15, 0.05f),
            buy(6, ModBlocks.SACRED_STONE_BRICKS.get(), 8, 8, 15, 0.05f),
            buy(10, ModBlocks.NAMEKIAN_LAMP.get(), 1, 8, 15, 0.05f),
            buy(10, ModItems.KATCHIN_INGOT.get(), 1, 4, 15, 0.05f),
            sellFor(Items.DIAMOND, 2, 10, 8, 15, 0.05f),
            barter(ModBlocks.NAMEK_PEARL_EGGS.get(), 8, ModItems.ENERGY_CRYSTAL.get(), 4, 15, 0.0f),
    };

    /**
     * Nivel 5 — Maestro. Precio fijo (mult 0.0) en los dos: son la meta del comercio y no
     * deben moverse por reputación ni por demanda.
     */
    public static final VillagerTrades.ItemListing[] LEVEL_5 = {
            buy(48, ModItems.ENERGY_CRYSTAL.get(), 1, 4, 30, 0.0f),
            buy(48, ModItems.SCOUTER_RADAR_UPGRADE.get(), 1, 2, 30, 0.0f),
    };

    // ── Oficios (2026-12-20): cinco niveles por oficio, como los aldeanos de vanilla ──────────────────────────────
    // Reglas: el namekiano nunca vende lo que se mina barato; lo que compra es sobrante de minar; un solo objeto «firma»
    // por oficio en el nivel 5, a precio fijo. Sin oficio (sin bloque de trabajo cerca) solo ofrece LEVEL_1.

    private static final VillagerTrades.ItemListing[][] FARMER = {
            { sellFor(ModItems.NAMEKIAN_HERB.get(), 16, 1, 16, 2, 0.05f), buy(1, ModItems.NAMEK_BERRY.get(), 4, 16, 2, 0.05f),
              sellFor(ModItems.NAMEK_BERRY.get(), 24, 1, 16, 2, 0.05f) },
            { buy(3, ModItems.NAMEKIAN_HERB_SEEDS.get(), 2, 12, 5, 0.05f), buy(2, ModBlocks.NAMEK_LAMP_MUSHROOM.get(), 4, 12, 5, 0.05f),
              sellFor(ModItems.NAMEK_FROG_LEGS.get(), 6, 2, 12, 5, 0.05f) },
            { buy(4, ModItems.HEALING_WATER_BUCKET.get(), 1, 8, 10, 0.05f), sellFor(ModItems.NAMEKIAN_HERB.get(), 24, 3, 12, 10, 0.05f),
              buy(6, ModItems.NAMEK_LIVER_STEW.get(), 1, 8, 10, 0.05f) },
            { buy(3, ModBlocks.NAMEK_SPIRAL_FERN.get(), 2, 12, 15, 0.05f), buy(3, ModBlocks.NAMEK_BELLFLOWER.get(), 2, 12, 15, 0.05f),
              buy(3, ModBlocks.NAMEK_BLUE_RUSH.get(), 2, 12, 15, 0.05f) },
            { buy(20, ModBlocks.AJISA_SAPLING.get(), 1, 2, 30, 0.0f) },
    };

    private static final VillagerTrades.ItemListing[][] BUILDER = {
            { sellFor(ModBlocks.NAMEKIAN_GRAVEL.get(), 16, 1, 16, 2, 0.05f), buy(2, ModBlocks.NAMEKIAN_SAND.get(), 8, 16, 2, 0.05f),
              buy(2, ModItems.AJISA_SIGN.get(), 3, 12, 2, 0.05f), buy(2, ModItems.MIRE_SIGN.get(), 3, 12, 2, 0.05f) },
            { buy(4, ModBlocks.SACRED_STONE_BLOCK.get(), 8, 12, 5, 0.05f), sellFor(ModBlocks.NAMEKIAN_COBBLESTONE.get(), 32, 2, 12, 5, 0.05f),
              buy(4, ModItems.AJISA_BOAT.get(), 1, 8, 5, 0.05f), buy(4, ModItems.MIRE_BOAT.get(), 1, 8, 5, 0.05f),
              sellFor(ModItems.NAMEK_CRAB_SHELL.get(), 4, 2, 12, 5, 0.05f) },
            { buy(5, ModBlocks.POLISHED_SACRED_STONE.get(), 8, 8, 10, 0.05f), buy(4, ModBlocks.AJISA_DOOR.get(), 1, 8, 10, 0.05f),
              buy(4, ModBlocks.MIRE_DOOR.get(), 1, 8, 10, 0.05f),
              buy(4, ModBlocks.NAMEK_NACRE.get(), 8, 12, 10, 0.05f), sellFor(ModItems.NAMEK_HIDE.get(), 4, 3, 12, 10, 0.05f) },
            { buy(6, ModBlocks.SACRED_STONE_BRICKS.get(), 8, 8, 15, 0.05f), buy(10, ModBlocks.NAMEKIAN_LAMP.get(), 1, 8, 15, 0.05f) },
            { buy(48, ModItems.CAPSULE_IRON.get(), 1, 2, 30, 0.0f) },
    };

    private static final VillagerTrades.ItemListing[][] MINER = {
            { sellFor(Items.RAW_COPPER, 16, 2, 16, 2, 0.05f), sellFor(Items.RAW_IRON, 12, 3, 16, 2, 0.05f) },
            { sellFor(Items.LAPIS_LAZULI, 12, 2, 12, 5, 0.05f), sellFor(Items.REDSTONE, 16, 2, 12, 5, 0.05f) },
            { buy(10, ModItems.KATCHIN_INGOT.get(), 1, 4, 10, 0.05f), sellFor(Items.RAW_GOLD, 8, 4, 12, 10, 0.05f),
              buy(6, ModBlocks.NAMEK_PEARL_LAMP.get(), 2, 8, 10, 0.05f) },
            { sellFor(Items.DIAMOND, 2, 10, 8, 15, 0.05f), buy(48, ModItems.ENERGY_CRYSTAL.get(), 1, 4, 15, 0.05f),
              barter(ModBlocks.NAMEK_PEARL_EGGS.get(), 8, ModItems.ENERGY_CRYSTAL.get(), 4, 15, 0.0f),
              sellFor(ModItems.NAMEK_GIANT_CLAW.get(), 1, 8, 8, 15, 0.05f) },
            // Antes vendía el BLOQUE de cristal energético (9 cristales) por 36: casi 6 veces más barato que comprarlos sueltos. Un
            // precio justo (9 x 48) no cabe en una ranura (tope de 64), así que el nivel 5 da la plantilla de atributo del diseño.
            { buy(48, ModItems.AUGMENT_TEMPLATE.get(), 1, 2, 30, 0.0f) },
    };

    private static final VillagerTrades.ItemListing[][] SAGE = {
            { buy(2, ModItems.HEALING_WATER_BOTTLE.get(), 2, 16, 2, 0.05f), sellFor(ModBlocks.NAMEK_PEARL_EGGS.get(), 4, 1, 16, 2, 0.05f),
              sellFor(ModItems.NAMEK_LAMP_GLAND.get(), 4, 2, 16, 2, 0.05f) },
            { buy(4, ModItems.HEALING_WATER_BUCKET.get(), 1, 8, 5, 0.05f), sellFor(Items.DIAMOND, 1, 5, 8, 5, 0.05f),
              buy(5, ModBlocks.NAMEK_JELLYFISH_JAR.get(), 1, 8, 5, 0.05f) },
            { buy(30, ModItems.DRAGON_BALL_RADAR.get(), 1, 2, 10, 0.05f), sellFor(ModItems.NAMEK_SWIM_BLADDER.get(), 4, 2, 12, 10, 0.05f) },
            { buy(48, ModItems.ENERGY_CRYSTAL.get(), 1, 4, 15, 0.05f), buy(10, ModItems.KATCHIN_INGOT.get(), 1, 4, 15, 0.05f) },
            { buy(48, ModItems.SCOUTER_RADAR_UPGRADE.get(), 1, 2, 30, 0.0f) },
    };

    /** Ofertas que se AÑADEN al subir a {@code level} (1 a 5) con el oficio {@code job}. */
    public static VillagerTrades.ItemListing[] forJob(NamekianJob job, int level) {
        if (job == NamekianJob.NONE) return level == 1 ? LEVEL_1 : new VillagerTrades.ItemListing[0];
        VillagerTrades.ItemListing[][] table = switch (job) {
            case FARMER -> FARMER;
            case BUILDER -> BUILDER;
            case MINER -> MINER;
            case SAGE -> SAGE;
            default -> null;
        };
        return table == null || level < 1 || level > table.length ? new VillagerTrades.ItemListing[0] : table[level - 1];
    }

    // ── Utilidades de consumo ─────────────────────────────────────────────────

    public static VillagerTrades.ItemListing[] byLevel(int level) {
        return switch (level) {
            case 1 -> LEVEL_1;
            case 2 -> LEVEL_2;
            case 3 -> LEVEL_3;
            case 4 -> LEVEL_4;
            case 5 -> LEVEL_5;
            default -> new VillagerTrades.ItemListing[0];
        };
    }

    public static final VillagerTrades.ItemListing[] NAMEKIAN_TRADES = concat(
            LEVEL_1, LEVEL_2, LEVEL_3, LEVEL_4, LEVEL_5);

    private static VillagerTrades.ItemListing[] concat(VillagerTrades.ItemListing[]... arrays) {
        int n = 0;
        for (var a : arrays) n += a.length;
        VillagerTrades.ItemListing[] out = new VillagerTrades.ItemListing[n];
        int i = 0;
        for (var a : arrays) { System.arraycopy(a, 0, out, i, a.length); i += a.length; }
        return out;
    }
}