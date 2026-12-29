package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.content.item.FoodEnergyHandler;
import com.hmc.zenkai.event.tick.TickCtx;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.training.HtcStay;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModStructureSegments;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Reglas sacadas de la auditoría con el canon (2026-12-27): Kaioken, estancia y clima de la Habitación, granjeros namekianos. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CanonRulesGameTests {
    private CanonRulesGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kaiokenTiersByLevelAndShareOverForms(GameTestHelper helper) {
        int[] levels = {1, 3, 5, 8, 10};
        KaiokenTier[] tiers = {KaiokenTier.X2, KaiokenTier.X3, KaiokenTier.X4, KaiokenTier.X10, KaiokenTier.X20};
        for (int i = 0; i < tiers.length; i++) {
            helper.assertTrue(KaiokenTier.highestFor(levels[i]) == tiers[i], "Nivel " + levels[i] + " debe dar " + tiers[i]);
        }
        helper.assertTrue(KaiokenTier.highestFor(7) == KaiokenTier.X4, "El x10 no llega antes del nivel 8");
        double alone = KaiokenTier.X20.bonus(0), over = KaiokenTier.X20.bonus(10);
        helper.assertTrue(over > alone && over < alone * 11, "Sobre una forma crece, pero no multiplica entero");
        helper.succeed();
    }

    private static TickCtx ctx(net.minecraft.server.level.ServerPlayer sp) {
        return new TickCtx(sp, PlayerStatsAttachment.get(sp), sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()), PlayerVisualAttachment.get(sp));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chamberStayRunsOutAndRefills(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var flags = PlayerStatsAttachment.get(sp).flags();
        long full = HtcStay.left(sp), now = helper.getLevel().getGameTime();
        helper.assertTrue(full == 24000L && HtcStay.refreshIn(sp) == 0L, "De nuevas, un día entero");
        HtcStay.tick(ctx(sp));
        helper.assertTrue(HtcStay.left(sp) == full && HtcStay.tpMult(sp) == 1.0, "Fuera ni corre ni da nada");
        flags.setHtcStay(10_000L, now + 40_000L);
        helper.assertTrue(HtcStay.left(sp) == 14_000L, "Descuenta lo gastado");
        var copy = PlayerStatsAttachment.get(sp).flags().save();
        helper.assertTrue(copy.getLong("htcUsed") == 10_000L, "Se guarda");
        flags.setHtcStay(24_000L, now + 40_000L);
        helper.assertTrue(HtcStay.left(sp) == 0L && HtcStay.refreshIn(sp) == 40_000L, "Agotada");
        flags.setHtcStay(24_000L, now - 1L);
        helper.assertTrue(HtcStay.left(sp) == full, "Dos días después, llena otra vez");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chamberWeatherAlternatesAndSparesHouseAndRaces(GameTestHelper helper) {
        java.util.List<HtcStay.Weather> seen = new java.util.ArrayList<>();
        for (long t = 0; t < 4800; t += 10) {
            var w = HtcStay.weatherAt(t);
            if (seen.isEmpty() || seen.getLast() != w) seen.add(w);
        }
        helper.assertTrue(seen.equals(java.util.List.of(HtcStay.Weather.CALM, HtcStay.Weather.HEAT, HtcStay.Weather.CALM, HtcStay.Weather.COLD)), "Orden: " + seen);
        helper.assertTrue(HtcStay.nearHouse(ModStructureSegments.HTC_ENTRANCE) && !HtcStay.nearHouse(new BlockPos(400, 64, 0)), "La casa es refugio y el blanco no");
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var st = PlayerStatsAttachment.get(sp);
        st.setRace(Race.HUMAN);
        helper.assertTrue(!HtcStay.resists(sp, HtcStay.Weather.HEAT) && !HtcStay.resists(sp, HtcStay.Weather.COLD), "Humano: ninguno");
        st.setRace(Race.NAMEKIAN);
        helper.assertTrue(HtcStay.resists(sp, HtcStay.Weather.HEAT) && !HtcStay.resists(sp, HtcStay.Weather.COLD), "Namekiano: calor");
        st.setRace(Race.ARCOSIAN);
        helper.assertTrue(HtcStay.resists(sp, HtcStay.Weather.HEAT) && HtcStay.resists(sp, HtcStay.Weather.COLD), "Arcosiano: los dos");
        helper.succeed();
    }

    private static NamekianEntity farmer(GameTestHelper helper, BlockPos at) {
        NamekianEntity n = helper.spawn(ModEntities.NAMEKIAN.get(), at);
        var tag = new CompoundTag();
        n.addAdditionalSaveData(tag);
        tag.putString("NamekJob", "farmer");
        tag.putInt("NamekJobXp", 5);
        n.readAdditionalSaveData(tag);
        return n;
    }

    /** Coge lo que cae, planta con lo suyo, guarda el inventario y composta solo lo que le sobra. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void farmerCarriesPlantsAndHarvests(GameTestHelper helper) {
        BlockPos soil = new BlockPos(4, 2, 4), crop = soil.above();
        for (int x = 3; x < 6; x++) for (int z = 3; z < 6; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        for (int x = 3; x < 6; x++) for (int z = 3; z < 6; z++) helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
        // Cercado: sin borde, el granjero salía de paseo antes de recoger y se caía de la plataforma.
        for (int x = 2; x <= 6; x++) for (int z = 2; z <= 6; z++) for (int y = 2; y <= 4; y++) {
            if (x < 3 || x > 5 || z < 3 || z > 5) helper.setBlock(new BlockPos(x, y, z), Blocks.GLASS);
        }
        helper.setBlock(soil, Blocks.FARMLAND);
        helper.setBlock(crop, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        NamekianEntity n = farmer(helper, new BlockPos(4, 3, 5));
        helper.assertTrue(n.wantsToPickUp(new ItemStack(Items.WHEAT_SEEDS)) && n.wantsToPickUp(new ItemStack(Items.WHEAT)), "Recoge semillas y cosecha");
        helper.assertTrue(!n.wantsToPickUp(new ItemStack(Items.DIAMOND)), "Lo demás no");
        n.getInventory().addItem(new ItemStack(Items.WHEAT_SEEDS, 3));
        helper.succeedWhen(() -> {
            var st = helper.getBlockState(crop);
            helper.assertTrue(st.is(Blocks.WHEAT) && st.getValue(CropBlock.AGE) < 7, "Cosecha y replanta");
            helper.assertTrue(n.getInventory().hasAnyMatching(s -> s.is(Items.WHEAT)), "Y se guarda el trigo");
            var tag = new CompoundTag();
            n.addAdditionalSaveData(tag);
            helper.assertTrue(!tag.getList("Inventory", 10).isEmpty(), "El inventario se guarda con él");
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekianWaterIsAMeal(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ItemStack water = net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER);
        for (Race race : new Race[]{Race.HUMAN, Race.NAMEKIAN}) {
            PlayerStatsAttachment.get(sp).setRace(race);
            sp.getFoodData().setFoodLevel(8);
            net.neoforged.neoforge.event.EventHooks.onItemUseFinish(sp, water.copy(), 0, ItemStack.EMPTY);
            helper.assertTrue(sp.getFoodData().getFoodLevel() == (race == Race.NAMEKIAN ? 13 : 8), race + ": " + sp.getFoodData().getFoodLevel());
        }
        helper.succeed();
    }

    /** Lo que marca el guerrero mientras se guarda lo suyo, y cada dragón con su propia espera. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void warriorHidesHisPowerAndDragonsWaitApart(GameTestHelper helper) {
        var w = helper.spawnWithNoFreeWill(ModEntities.NAMEKIAN_WARRIOR.get(), 1, 2, 1);
        long shown = w.getData(ZenkaiDataAttachments.ENTITY_STATS.get()).getShownApparentPowerLevel();
        helper.assertTrue(shown == 1000L, "Marca " + shown);
        var st = PlayerStatsAttachment.get(ZenkaiGameTestHelpers.raceChosenPlayer(helper));
        var kinds = com.hmc.zenkai.api.wish.DragonKind.values();
        st.clearWishCooldowns();
        st.setLastWishTick(kinds[0], 500L);
        helper.assertTrue(st.getLastWishTick(kinds[0]) == 500L && st.getLastWishTick(kinds[1]) != 500L, "Cuentas separadas");
        helper.succeed();
    }
}
