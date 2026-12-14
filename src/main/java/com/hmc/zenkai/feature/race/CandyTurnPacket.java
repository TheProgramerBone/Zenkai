package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C: la entidad se está volviendo dulce durante {@code ticks} (0 = se cortó o ya terminó). Presentación pura: el
 * cliente la tiñe de chocolate y la encoge (client/fx/CandyTurnFx); quién muere y qué cae lo decide el servidor.
 */
public record CandyTurnPacket(int entityId, int ticks) implements CustomPacketPayload {

    public static final Type<CandyTurnPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "candy_turn"));

    public static final StreamCodec<FriendlyByteBuf, CandyTurnPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.entityId);
                buf.writeVarInt(p.ticks);
            },
            buf -> new CandyTurnPacket(buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CandyTurnPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.fx.CandyTurnFx.start(pkt.entityId(), pkt.ticks(), 1f));
    }
}
