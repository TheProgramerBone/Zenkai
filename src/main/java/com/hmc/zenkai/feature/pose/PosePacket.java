package com.hmc.zenkai.feature.pose;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** C2S: me pongo en la postura {@code pose} (ordinal de {@link CombatPose}); -1 = la dejo. */
public record PosePacket(int pose) implements CustomPacketPayload {
    public static final Type<PosePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "pose"));

    public static final StreamCodec<FriendlyByteBuf, PosePacket> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, PosePacket::pose, PosePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PosePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) PoseServerState.set(sp, pkt.pose());
        });
    }
}
