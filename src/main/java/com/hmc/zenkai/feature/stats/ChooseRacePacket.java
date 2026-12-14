package com.hmc.zenkai.feature.stats;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.api.event.RaceChosenEvent;
import com.hmc.zenkai.feature.advancement.ZenkaiTriggers;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.FaceBans;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Locale;


public record ChooseRacePacket(Race race) implements CustomPacketPayload {

    public static final Type<ChooseRacePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "choose_race"));

    public static final StreamCodec<FriendlyByteBuf, ChooseRacePacket> STREAM_CODEC =
            StreamCodec.of(ChooseRacePacket::encode, ChooseRacePacket::decode);

    public static void encode(FriendlyByteBuf buf, ChooseRacePacket pkt) {
        buf.writeEnum(pkt.race());
    }

    public static ChooseRacePacket decode(FriendlyByteBuf buf) {
        return new ChooseRacePacket(buf.readEnum(Race.class));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ChooseRacePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;

            // Gamerule: si la selección de raza está desactivada, rechazar silenciosamente
            // y notificar al jugador.
            if (!ModGameRules.allowRaceSelection(sp.server)) {
                sp.displayClientMessage(
                        Component.translatable("messages.zenkai.race_selection_disabled"),
                        true
                );
                return;
            }
            // Razas vetadas (ServerConfig banned_races): un cliente modificado no puede elegirlas.
            if (com.hmc.zenkai.config.ServerConfig.isRaceBanned(pkt.race())) return;
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            PlayerVisualAttachment.get(sp).onRaceChanged(att.getRace(), pkt.race());
            att.setRace(pkt.race());
            att.setRaceChosen(true);
            att.setStyleChosen(false);
            // Los índices de ojos/boca/nariz guardados pueden estar baneados para la raza nueva.
            FaceBans.reconcile(pkt.race(), PlayerVisualAttachment.get(sp));
            NeoForge.EVENT_BUS.post(new RaceChosenEvent(sp, pkt.race()));
            ZenkaiTriggers.RACE_CHOSEN.get().trigger(sp,
                    pkt.race().name().toLowerCase(Locale.ROOT), null);

            PlayerLifeCycle.sync(sp);
            PlayerLifeCycle.syncVisualToTrackersAndSelf(sp);
        });
    }
}