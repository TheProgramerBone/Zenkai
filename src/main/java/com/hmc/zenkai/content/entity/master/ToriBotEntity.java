package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.ItemFavors;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.MasterService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * Tori-Bot. No es un maestro canónico de la serie con su propio templo o planeta — es el
 * catch-all de "cosas sin maestro adecuado" entre Kami/Korin/King Kai: enseña
 * instant_transmission y potential_unlock, mecánicas exóticas de final de partida que ningún
 * personaje concreto del elenco principal enseña en el manga/anime. Por eso, a diferencia de
 * los otros tres, su MasterDef (zenkai_masters/toribot.json) no filtra por alineamiento: es una
 * máquina, no juzga.
 */
public class ToriBotEntity extends ZenkaiMasterEntity {

    public ToriBotEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    /** Mitad de tamaño (atributo SCALE, no el modelo): también encoge su hitbox y su retrato. */
    public static final double SCALE = 0.5;

    public static net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder createAttributes() {
        return ZenkaiMasterEntity.createAttributes()
                .add(net.minecraft.world.entity.ai.attributes.Attributes.SCALE, SCALE);
    }

    /** Un Tori-Bot guardado antes del cambio trae SCALE 1.0 en su NBT y pisaría el valor del registro. */
    @Override
    public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        var scale = this.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
        if (scale != null) scale.setBaseValue(SCALE);
    }

    @Override
    public String masterId() { return "toribot"; }

    /** Lo divino lo enseñan Whis y Bills; él enseña la receta del postre que los trae. */
    @Override
    protected List<MasterService> services() {
        List<MasterService> all = new ArrayList<>(com.hmc.zenkai.feature.skilltree.GodKi.services(masterId()));   // vacío salvo datapack
        all.add(new com.hmc.zenkai.feature.master.SimpleMasterService(masterId(), "delicacy",
                sp -> sp.getRecipeBook().contains(com.hmc.zenkai.feature.master.DivineVisit.RECIPE)
                        ? Component.translatable("master.zenkai.toribot.service.delicacy.known") : null,
                (java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>) sp -> {
                    sp.awardRecipesByKey(List.of(com.hmc.zenkai.feature.master.DivineVisit.RECIPE));
                    MasterReply.say(sp, "toribot", Component.translatable("messages.zenkai.toribot.delicacy").withStyle(ChatFormatting.GREEN));
                }));
        // «Redibuja» el objeto de la mano y queda como nuevo.
        all.add(new com.hmc.zenkai.feature.master.ItemChoiceService(masterId(), "redraw",
                com.hmc.zenkai.feature.master.ItemChoiceService.VIEW_ITEMS,
                com.hmc.zenkai.config.ServerConfig::toriBotRedrawDays, sp -> null,
                (sp, stack) -> ItemFavors.needsRepair(stack), "master.zenkai.toribot.service.redraw.nothing",
                (sp, stack) -> {
                    ItemFavors.repair(stack);
                    MasterReply.say(sp, "toribot", Component.translatable("messages.zenkai.toribot.redraw", stack.getHoverName())
                            .withStyle(ChatFormatting.GREEN));
                }));
        return all;
    }
}
