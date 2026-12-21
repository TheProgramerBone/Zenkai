package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.skilltree.GodKi;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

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
        return GodKi.services(masterId());
    }
}
