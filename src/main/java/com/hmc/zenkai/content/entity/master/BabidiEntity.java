package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.effect.MajinEffect;
import com.hmc.zenkai.feature.alignment.AlignmentTier;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import com.hmc.zenkai.feature.master.MasterService;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.List;

/** Babidi: meditación, control e infusión de ki. Marca con la M a quien ya tiene el corazón malvado (MajinEffect). */
public class BabidiEntity extends ZenkaiMasterEntity {

    public BabidiEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "babidi"; }

    @Override
    protected List<MasterService> services() {
        return List.of(new SimpleMasterService(masterId(), "mark",
                sp -> MajinEffect.isActive(sp) ? Component.translatable("master.zenkai.service.already")
                        : MajinEffect.blockedByLegendary(sp) ? Component.translatable("master.zenkai.babidi.service.mark.legendary")
                        : AlignmentTier.of(PlayerStatsAttachment.get(sp).getAlignment()) != AlignmentTier.EVIL
                                ? Component.translatable("master.zenkai.babidi.service.mark.not_evil") : null,
                sp -> {
                    MajinEffect.setMark(sp, true);
                    com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.MAJIN_MARK);
                    MasterReply.say(sp, "babidi", Component.translatable("messages.zenkai.babidi.mark").withStyle(ChatFormatting.LIGHT_PURPLE));
                }));
    }
}
