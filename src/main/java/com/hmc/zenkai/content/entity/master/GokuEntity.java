package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.LastDeath;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.master.MasterService;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.List;

/** Son Goku: Kamehameha, Kaioken, Transmisión Instantánea y la Genki Dama. Una vez al día te lleva al sitio de tu última muerte. */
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
        return List.of(SimpleMasterService.every(masterId(), "last_death", 1, "master.zenkai.service.wait",
                LastDeath::lock, LastDeath::travel));
    }
}
