package com.hmc.zenkai.feature.pose;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C: postura de OTRO jugador (-1 = ninguna). */
public record PoseSyncPacket(int entityId, int pose) implements CustomPacketPayload {
    public static final Type<PoseSyncPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "pose_sync"));

    public static final StreamCodec<FriendlyByteBuf, PoseSyncPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PoseSyncPacket::entityId,
            ByteBufCodecs.VAR_INT, PoseSyncPacket::pose,
            PoseSyncPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PoseSyncPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.PoseClientState.onSync(pkt.entityId(), pkt.pose()));
    }
}
