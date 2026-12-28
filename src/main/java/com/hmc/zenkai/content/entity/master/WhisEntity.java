package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.master.WhisWard;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import com.hmc.zenkai.feature.skilltree.GodKi;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Ángel y maestro de Bills. Enseña el Ultra Instinto y da la audiencia del ki divino.
 *  De momento no tiene lugar en el mundo: viene de visita ({@link com.hmc.zenkai.feature.master.DivineVisit}) o con su huevo. */
public class WhisEntity extends ZenkaiMasterEntity {

    /** Días entre dos salvaguardas. Cada una dura uno: con el mismo plazo sería un tótem gratis permanente. */
    private static final int WARD_DAYS = 3;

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
        all.add(com.hmc.zenkai.feature.master.SimpleMasterService.daily(masterId(), "sparring",
                com.hmc.zenkai.feature.training.MasterSparring::whyNot,
                sp -> com.hmc.zenkai.feature.training.MasterSparring.start(sp, this)));
        all.add(SimpleMasterService.every(masterId(), "ward", WARD_DAYS, "master.zenkai.service.wait", sp -> null, sp -> {
            WhisWard.grant(sp);
            MasterReply.say(sp, "whis", Component.translatable("messages.zenkai.whis.ward").withStyle(ChatFormatting.GREEN));
            return true;
        }));
        return all;
    }
}
