package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** C2S: empezar el Tiro al blanco con lo elegido en su pantalla ({@link TargetPractice} acota y valida). */
public record StartTargetPracticePacket(int seconds, float difficulty) implements CustomPacketPayload {

    public static final Type<StartTargetPracticePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "start_target_practice"));

    public static final StreamCodec<FriendlyByteBuf, StartTargetPracticePacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, StartTargetPracticePacket::seconds,
            ByteBufCodecs.FLOAT, StartTargetPracticePacket::difficulty,
            StartTargetPracticePacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(StartTargetPracticePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) TargetPractice.start(sp, pkt.seconds(), pkt.difficulty());
        });
    }
}
