package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.forms.FalseMoon;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import com.hmc.zenkai.feature.master.MasterService;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.List;

/** Vegeta: Galick Gun, Final Flash y combate cuerpo a cuerpo. A un Saiyan le lanza una luna falsa (la que usó contra Goku);
 *  a cualquiera le da un Frasco de Orgullo al día. */
public class VegetaEntity extends ZenkaiMasterEntity {

    public VegetaEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "vegeta"; }

    /** Lo que sobresale de la caja (pelo, bastón o corona: tools/gen_maestros.py). */
    @Override
    public float portraitHeight() { return 2.5f; }

    @Override
    protected List<MasterService> services() {
        return List.of(SimpleMasterService.daily(masterId(), "moon",
                sp -> FalseMoon.canCast(sp) ? null : Component.translatable("master.zenkai.vegeta.service.moon.locked"),
                sp -> {
                    // De su mano alzada; por un camino sin él delante, de la vista del jugador.
                    if (this.distanceToSqr(sp) < 256) FalseMoon.cast(sp, this.position().add(0, 2.3, 0));
                    else FalseMoon.cast(sp);
                    MasterReply.say(sp, "vegeta", Component.translatable("messages.zenkai.vegeta.moon").withStyle(ChatFormatting.GREEN));
                }), SimpleMasterService.daily(masterId(), "pride", sp -> null, sp -> {
                    SimpleMasterService.give(sp, com.hmc.zenkai.registry.ModItems.PRIDE_FLASK.get().getDefaultInstance());
                    MasterReply.say(sp, "vegeta", Component.translatable("messages.zenkai.vegeta.pride").withStyle(ChatFormatting.GREEN));
                }));
    }
}
