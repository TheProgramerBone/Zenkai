package com.hmc.zenkai.feature.technique.clash;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** S2C, a cualquiera que lo vea: alguien remontó en un choque. Solo efectos; el terreno nuevo llega en el roster. */
public record ClashSurgePacket(int entityId, int orbId, int rgb) implements CustomPacketPayload {

    public static final Type<ClashSurgePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "clash_surge"));

    public static final StreamCodec<FriendlyByteBuf, ClashSurgePacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeVarInt(p.entityId()); buf.writeVarInt(p.orbId()); buf.writeInt(p.rgb()); },
            buf -> new ClashSurgePacket(buf.readVarInt(), buf.readVarInt(), buf.readInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ClashSurgePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.clash.ClashSurgeFx.play(pkt));
    }
}
