package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** C2S: el AGARRADOR pega a quien sujeta. Igual que GrabEscapePressPacket, solo dice en qué intento y cuándo; juzga el servidor. */
public record GrabSqueezePacket(int checkIndex, float elapsedTicks) implements CustomPacketPayload {

    public static final Type<GrabSqueezePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "grab_squeeze"));

    public static final StreamCodec<FriendlyByteBuf, GrabSqueezePacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.checkIndex());
                buf.writeFloat(p.elapsedTicks());
            },
            buf -> new GrabSqueezePacket(buf.readVarInt(), buf.readFloat()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(GrabSqueezePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) PhysicalCombatServer.onSqueeze(sp, pkt.checkIndex(), pkt.elapsedTicks());
        });
    }
}
