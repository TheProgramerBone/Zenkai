package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import com.hmc.zenkai.feature.master.MasterService;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.List;

/** Son Goku: Kamehameha, Kaioken, Transmisión Instantánea y la Genki Dama. Comparte su ki una vez al día. */
public class GokuEntity extends ZenkaiMasterEntity {

    public GokuEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "goku"; }

    /** Lo que sobresale de la caja (pelo, bastón o corona: tools/gen_maestros.py). */
    @Override
    public float portraitHeight() { return 2.4f; }

    @Override
    protected List<MasterService> services() {
        return List.of(SimpleMasterService.daily(masterId(), "share_ki",
                sp -> {
                    var st = PlayerStatsAttachment.get(sp);
                    return st.getKiCurrent() >= st.getKiPool()
                            ? Component.translatable("master.zenkai.goku.service.share_ki.full") : null;
                },
                sp -> {
                    var st = PlayerStatsAttachment.get(sp);
                    st.addKi(st.getKiPool());
                    PlayerLifeCycle.sync(sp);
                    MasterReply.say(sp, Component.translatable("messages.zenkai.goku.share_ki").withStyle(ChatFormatting.GREEN));
                }));
    }
}
