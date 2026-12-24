package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import com.hmc.zenkai.feature.master.MasterService;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.List;

/** El Maestro Roshi: Kamehameha, agilidad y control del ki. Da los tirantes de entrenamiento, una vez por
 *  jugador, y una leche al día. */
public class RoshiEntity extends ZenkaiMasterEntity {

    public RoshiEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "roshi"; }

    /** Lo que sobresale de la caja (pelo, bastón o corona: tools/gen_maestros.py). */
    @Override
    public float portraitHeight() { return 1.7f; }

    @Override
    protected List<MasterService> services() {
        return List.of(SimpleMasterService.once(masterId(), "straps",
                // Kaiosama entregaba antes tirantes y capa juntos: quien los tiene de entonces no recibe otros.
                sp -> PlayerStatsAttachment.get(sp).hasReceivedKaioWeights()
                        ? Component.translatable("master.zenkai.service.already") : null,
                sp -> {
                    SimpleMasterService.give(sp, ModItems.WEIGHTED_STRAPS.get().getDefaultInstance());
                    MasterReply.say(sp, Component.translatable("messages.zenkai.roshi.straps").withStyle(ChatFormatting.GREEN));
                }), SimpleMasterService.daily(masterId(), "milk", sp -> null, sp -> {
                    SimpleMasterService.give(sp, ModItems.TURTLE_MILK.get().getDefaultInstance());
                    MasterReply.say(sp, Component.translatable("messages.zenkai.roshi.milk").withStyle(ChatFormatting.GREEN));
                }));
    }
}
