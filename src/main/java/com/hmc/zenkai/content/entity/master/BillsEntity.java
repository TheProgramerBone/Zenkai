package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import com.hmc.zenkai.feature.skilltree.GodKi;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Dios de la Destrucción. Enseña el Ultra Ego y da la audiencia del ki divino.
 *  De momento no tiene lugar en el mundo: solo sale con su huevo (su planeta es una fase propia). */
public class BillsEntity extends ZenkaiMasterEntity {

    /** TP por punto de hambre de la ofrenda: un filete (8) da 200. */
    private static final int TP_PER_NUTRITION = 25;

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
                        ? Component.translatable("master.zenkai.bills.service.offering.need_food") : null,
                sp -> {
                    var food = sp.getMainHandItem();
                    int tp = Math.max(1, food.getFoodProperties(sp).nutrition()) * TP_PER_NUTRITION;
                    food.shrink(1);
                    PlayerStatsAttachment.get(sp).addTP(tp);
                    PlayerLifeCycle.sync(sp);
                    MasterReply.say(sp, Component.translatable("messages.zenkai.bills.offering", ZenkaiNumbers.screen(tp))
                            .withStyle(ChatFormatting.GREEN));
                }));
        return all;
    }
}
