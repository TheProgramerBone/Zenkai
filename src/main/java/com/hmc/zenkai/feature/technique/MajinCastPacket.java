package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** S2C: un jugador carga, lanza o abandona una técnica del Majin (pose y apéndice, ver MajinCastClient). */
public record MajinCastPacket(int entityId, int tech, int state) implements CustomPacketPayload {

    public static final int CHARGE = 0, RELEASE = 1, CANCEL = 2;

    public static final Type<MajinCastPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "majin_cast"));

    public static final StreamCodec<FriendlyByteBuf, MajinCastPacket> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, MajinCastPacket::entityId,
                    ByteBufCodecs.VAR_INT, MajinCastPacket::tech,
                    ByteBufCodecs.VAR_INT, MajinCastPacket::state,
                    MajinCastPacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void send(ServerPlayer sp, PhysicalTechnique t, int state) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new MajinCastPacket(sp.getId(), t.ordinal(), state));
    }

    public static void handle(MajinCastPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.combat.MajinCastClient.onState(
                pkt.entityId(), PhysicalTechnique.byOrdinal(pkt.tech()), pkt.state()));
    }
}
