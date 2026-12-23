package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectCategory;

import com.hmc.zenkai.feature.skilltree.GodKi;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Ángel y maestro de Bills. Enseña el Ultra Instinto y da la audiencia del ki divino.
 *  De momento no tiene lugar en el mundo: solo sale con su huevo (su planeta es una fase propia). */
public class WhisEntity extends ZenkaiMasterEntity {

    public WhisEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "whis"; }

    /** Con el pelo, que sobresale de la caja (tools/gen_dioses.py). */
    @Override
    public float portraitHeight() { return 2.7f; }

    @Override
    protected List<MasterService> services() {
        List<MasterService> all = new ArrayList<>(GodKi.services(masterId()));
        all.add(SimpleMasterService.daily(masterId(), "rewind", sp -> null, sp -> {
            // Tres minutos atrás: cuerpo, energía y ki enteros, sin efectos dañinos.
            var st = PlayerStatsAttachment.get(sp);
            st.setBody(st.getBodyMax());
            st.addStamina(st.getStaminaMax());
            st.addKi(st.getKiPool());
            for (var fx : List.copyOf(sp.getActiveEffects())) {
                if (fx.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) sp.removeEffect(fx.getEffect());
            }
            PlayerLifeCycle.sync(sp);
            MasterReply.say(sp, Component.translatable("messages.zenkai.whis.rewind").withStyle(ChatFormatting.GREEN));
        }));
        return all;
    }
}
