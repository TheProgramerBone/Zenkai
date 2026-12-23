package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import com.hmc.zenkai.feature.master.MasterService;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.List;

/** Freezer: Rayo Mortal, Bola de la Muerte y Supernova. A quien le jura lealtad le da un scouter, a cambio de alineamiento. */
public class FreezerEntity extends ZenkaiMasterEntity {

    public FreezerEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "freezer"; }

    /** Alineamiento que cuesta jurar lealtad a Freezer. */
    private static final int OATH_ALIGNMENT = 15;

    @Override
    protected List<MasterService> services() {
        return List.of(SimpleMasterService.once(masterId(), "oath", sp -> null,
                sp -> {
                    PlayerStatsAttachment.get(sp).addAlignment(-OATH_ALIGNMENT);
                    PlayerLifeCycle.sync(sp);
                    SimpleMasterService.give(sp, new ItemStack(ModItems.SCOUTER.get()));
                    MasterReply.say(sp, Component.translatable("messages.zenkai.freezer.oath").withStyle(ChatFormatting.GREEN));
                }));
    }
}
