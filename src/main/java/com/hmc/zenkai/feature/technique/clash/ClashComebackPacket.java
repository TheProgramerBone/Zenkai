package com.hmc.zenkai.feature.technique.clash;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** C2S: remontar (tecla de cargar ki durante un choque). Sin datos: si puede y cuánto cuesta lo decide ClashManager.comeback. */
public record ClashComebackPacket(int clashId) implements CustomPacketPayload {

    public static final Type<ClashComebackPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "clash_comeback"));

    public static final StreamCodec<FriendlyByteBuf, ClashComebackPacket> STREAM_CODEC =
            StreamCodec.of((buf, p) -> buf.writeVarInt(p.clashId()), buf -> new ClashComebackPacket(buf.readVarInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ClashComebackPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) ClashManager.comeback(sp, pkt.clashId());
        });
    }
}
