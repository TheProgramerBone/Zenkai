package com.hmc.zenkai.feature.technique.clash;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * S2C: se cerró una ronda del choque y empieza a contar la siguiente. Lleva lo que se revela (los puntos de los dos lados, la parte
 * que viene de la potencia y el terreno resultante, del lado de quien lo recibe) y la barra nueva: {@code round}, su fase y cuánto
 * falta para que arranque.
 */
public record ClashRoundPacket(int clashId, int round, float seed, float startsIn, float ground,
                               int mine, int rival, int mineBonus, int rivalBonus) implements CustomPacketPayload {

    public static final Type<ClashRoundPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "clash_round"));

    public static final StreamCodec<FriendlyByteBuf, ClashRoundPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.clashId());
                buf.writeByte(p.round());
                buf.writeFloat(p.seed());
                buf.writeFloat(p.startsIn());
                buf.writeFloat(p.ground());
                buf.writeVarInt(p.mine());
                buf.writeVarInt(p.rival());
                buf.writeShort(p.mineBonus());
                buf.writeShort(p.rivalBonus());
            },
            buf -> new ClashRoundPacket(buf.readVarInt(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readVarInt(), buf.readVarInt(), buf.readShort(), buf.readShort()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ClashRoundPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.clash.ClashClientState.round(pkt));
    }
}
