package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import com.hmc.zenkai.feature.master.ItemFavors;
import com.hmc.zenkai.feature.master.MasterFavors;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.content.item.ScouterItem;
import com.hmc.zenkai.feature.sense.ScouterStacks;
import com.hmc.zenkai.feature.master.ItemChoiceService;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import com.hmc.zenkai.feature.master.MasterService;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Freezer: Rayo Mortal, Bola de la Muerte y Supernova. Jurarle lealtad mete en su ejército (y la primera vez da un scouter) a cambio de alineamiento; se puede renunciar.
 *  A los suyos les repara el scouter y les presta una nave. */
public class FreezerEntity extends ZenkaiMasterEntity {

    public FreezerEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "freezer"; }

    /** Alineamiento que cuesta jurar lealtad a Freezer. */
    private static final int OATH_ALIGNMENT = 15;

    private static @Nullable Component notMember(ServerPlayer sp) {
        return PlayerStatsAttachment.get(sp).isFriezaForce() ? null
                : Component.translatable("master.zenkai.freezer.service.resign.not_member");
    }

    @Override
    protected List<MasterService> services() {
        return List.of(
                new SimpleMasterService(masterId(), "oath",
                        sp -> PlayerStatsAttachment.get(sp).isFriezaForce()
                                ? Component.translatable("master.zenkai.freezer.service.oath.member") : null,
                        sp -> {
                            var att = PlayerStatsAttachment.get(sp);
                            att.setFriezaForce(true);
                            att.addAlignment(-OATH_ALIGNMENT);
                            PlayerLifeCycle.sync(sp);
                            // El scouter solo la primera vez: entrar y salir no puede fabricarlos.
                            String gift = SimpleMasterService.favor(masterId(), "scouter");
                            if (!MasterFavors.usedEver(sp, gift)) {
                                MasterFavors.mark(sp, gift);
                                SimpleMasterService.give(sp, new ItemStack(ModItems.SCOUTER.get()));
                            }
                            MasterReply.say(sp, Component.translatable("messages.zenkai.freezer.oath").withStyle(ChatFormatting.GREEN));
                        }),
                new SimpleMasterService(masterId(), "resign",
                        sp -> PlayerStatsAttachment.get(sp).isFriezaForce()
                                ? null : Component.translatable("master.zenkai.freezer.service.resign.not_member"),
                        sp -> {
                            PlayerStatsAttachment.get(sp).setFriezaForce(false);
                            PlayerLifeCycle.sync(sp);
                            MasterReply.say(sp, Component.translatable("messages.zenkai.freezer.resign").withStyle(ChatFormatting.YELLOW));
                        }),
                new ItemChoiceService(masterId(), "scouter_repair", ItemChoiceService.VIEW_ITEMS, () -> 0,
                        FreezerEntity::notMember,
                        (sp, stack) -> stack.getItem() instanceof ScouterItem && ScouterStacks.isBroken(stack),
                        "master.zenkai.freezer.service.scouter_repair.nothing",
                        (sp, stack) -> {
                            ItemFavors.repair(stack);
                            MasterReply.say(sp, Component.translatable("messages.zenkai.freezer.scouter_repair").withStyle(ChatFormatting.GREEN));
                        }),
                SimpleMasterService.daily(masterId(), "ship",
                        sp -> {
                            Component no = notMember(sp);
                            return no != null ? no : PlayerStatsAttachment.get(sp).isInOtherworld()
                                    ? Component.translatable("master.zenkai.freezer.service.ship.dead") : null;
                        },
                        sp -> {
                            var dest = SpacePodEntity.lend(sp);
                            MasterReply.say(sp, Component.translatable("messages.zenkai.freezer.ship",
                                    Component.translatable(dest.nameKey())).withStyle(ChatFormatting.GREEN));
                        }));
    }
}
