package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.MasterFavors;
import com.hmc.zenkai.feature.master.MasterGifts;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import com.hmc.zenkai.feature.skilltree.GodKi;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Dios de la Destrucción. Enseña el Ultra Ego y da la audiencia del ki divino.
 *  De momento no tiene lugar en el mundo: solo sale con su huevo (su planeta es una fase propia). */
public class BillsEntity extends ZenkaiMasterEntity {

    public BillsEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "bills"; }

    /** Con las orejas, que sobresalen de la caja (tools/gen_dioses.py). */
    @Override
    public float portraitHeight() { return 2.6f; }

    @Override
    protected List<MasterService> services() {
        List<MasterService> all = new ArrayList<>(GodKi.services(masterId()));
        all.add(SimpleMasterService.daily(masterId(), "offering",
                sp -> sp.getMainHandItem().getFoodProperties(sp) == null
                        ? Component.translatable("master.zenkai.bills.service.offering.need_food") : MasterGifts.noRoom(sp),
                BillsEntity::taste));
        return all;
    }

    /** Se come una de la mano: más puntos cuanto mejor sea, y el doble si es la primera vez que la prueba. */
    private static void taste(ServerPlayer sp) {
        ItemStack stack = sp.getMainHandItem();
        var food = stack.getFoodProperties(sp);
        if (food == null) return;
        boolean first = MasterFavors.taste(sp, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        int points = MasterGifts.foodPoints(food) * (first ? 2 : 1);
        // El cuenco o la botella vuelven a su dueño.
        ItemStack container = food.usingConvertsTo().map(ItemStack::copy).orElseGet(stack::getCraftingRemainingItem);
        stack.shrink(1);
        if (!container.isEmpty()) SimpleMasterService.give(sp, container);
        int tp = MasterGifts.grantPoints(sp, points);
        MasterReply.say(sp, Component.translatable(first ? "messages.zenkai.bills.offering.new" : "messages.zenkai.bills.offering",
                ZenkaiNumbers.screen((long) points), ZenkaiNumbers.screen((long) tp)).withStyle(ChatFormatting.GREEN));
    }
}
