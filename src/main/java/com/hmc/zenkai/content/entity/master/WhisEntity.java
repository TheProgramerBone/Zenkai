package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.skilltree.GodKi;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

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
        return GodKi.services(masterId());
    }
}
