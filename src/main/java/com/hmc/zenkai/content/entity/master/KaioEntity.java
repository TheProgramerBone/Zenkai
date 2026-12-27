package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.dialogue.DialogueService;
import com.hmc.zenkai.feature.master.KaioStructures;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.List;

/** Kaiosama. Enseña kaioken, ki_control, meditation y la Genki Dama. Vive en el Otherworld, así que su PL requerido puede
 *  ser alto: llegar hasta él ya es la mitad del filtro. Da las muñequeras con peso UNA vez por jugador,
 *  localiza una estructura por semana y cuenta chistes. */
public class KaioEntity extends ZenkaiMasterEntity {

    public static final int JOKES = 4;

    public KaioEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "kaio"; }

    /** Quien los ha oído todos se lleva algo de Mente, una vez. */
    private static void hearJoke(net.minecraft.server.level.ServerPlayer sp, int joke) {
        var heard = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        heard.addMilestone("kaio_joke_" + joke);
        for (int i = 0; i < JOKES; i++) if (!heard.hasMilestone("kaio_joke_" + i)) return;
        com.hmc.zenkai.feature.master.MasterGifts.grantMind(sp, "kaio_jokes", 5);
    }

    @Override
    protected List<MasterService> services() {
        return List.of(SimpleMasterService.once(masterId(), "wristbands",
                // Antes daba muñequeras y capa juntas: quien las tiene de entonces ya las recibió. La capa espera a su maestro, Piccolo.
                sp -> PlayerStatsAttachment.get(sp).hasReceivedKaioWeights()
                        ? Component.translatable("master.zenkai.service.already") : null,
                sp -> {
                    SimpleMasterService.give(sp, ModItems.WEIGHTED_STRAPS.get().getDefaultInstance());
                    MasterReply.say(sp, "kaio", Component.translatable("messages.zenkai.kaio.wristbands").withStyle(ChatFormatting.GREEN));
                }), new SimpleMasterService(masterId(), KaioStructures.SERVICE, KaioStructures::lock,
                        sp -> { KaioStructures.open(sp, this.getId()); }),
                // Repasar lo ya pedido: sin coste ni plazo.
                new SimpleMasterService(masterId(), KaioStructures.RECALL, KaioStructures::recallLock,
                        sp -> { KaioStructures.openRecall(sp, this.getId()); }),
                new SimpleMasterService(masterId(), "joke", sp -> null, sp -> {
                        int joke = this.random.nextInt(JOKES);
                        com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp,
                                com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.KAIO_JOKE_ + joke);
                        hearJoke(sp, joke);
                        DialogueService.open(sp, this, List.of(
                        Component.translatable("dialogue.zenkai.master.kaio.joke." + joke),
                        Component.translatable("dialogue.zenkai.master.kaio.joke.end")), List.of(DialogueService.leave())); }));
    }
}
