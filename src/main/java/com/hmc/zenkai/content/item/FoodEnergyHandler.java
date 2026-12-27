package com.hmc.zenkai.content.item;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;

/**
 * La comida repone ki y estamina además de hambre: cada punto de nutrición devuelve un
 * % del pool máximo (config regen.food.*). Es la vía rápida de recuperación ahora que el
 * regen pasivo es lento y que cargar ki con C exige la habilidad Meditación.
 * Se aplica a CUALQUIER item con el componente FOOD, incluidos los de otros mods.
 * El senzu pasa por aquí también, pero SenzuBean ya rellena los pools al máximo, así que
 * lo que sume este handler queda clampeado y no cambia nada.
 * Para poder comer con la barra de hambre llena, ver AlwaysEdibleHandler.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class FoodEnergyHandler {
    private FoodEnergyHandler() {}

    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;

        ItemStack stack = event.getItem();
        if (com.hmc.zenkai.feature.race.RacePassives.is(sp, com.hmc.zenkai.feature.Race.NAMEKIAN) && isWater(stack)) {
            nourish(sp, WATER_NUTRITION);
            sp.getFoodData().eat(WATER_NUTRITION, WATER_SATURATION);
            return;
        }
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null || food.nutrition() <= 0) return;

        nourish(sp, food.nutrition());
    }

    /** Canon: los namekianos viven de agua. Alimenta como un pan (decisión del usuario, 2026-12-27); la comida les vale igual. */
    private static final int WATER_NUTRITION = 5;
    private static final float WATER_SATURATION = 0.6f;

    private static boolean isWater(ItemStack stack) {
        var potion = stack.get(DataComponents.POTION_CONTENTS);
        return stack.is(net.minecraft.world.item.Items.POTION) && potion != null
                && potion.is(net.minecraft.world.item.alchemy.Potions.WATER);
    }

    private static void nourish(ServerPlayer sp, int nutrition) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return;

        int ki = (int) Math.round(att.getEnergyMax()
                * (ServerConfig.foodKiPercentPerNutrition() / 100.0) * nutrition);
        int stamina = (int) Math.round(att.getStaminaMax()
                * (ServerConfig.foodStaminaPercentPerNutrition() / 100.0) * nutrition);

        if (ki <= 0 && stamina <= 0) return;

        if (ki > 0) att.addEnergy(ki);
        if (stamina > 0) att.addStamina(stamina);
        PlayerLifeCycle.syncIfServer(sp);
    }
}