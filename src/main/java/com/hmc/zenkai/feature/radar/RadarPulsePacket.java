package com.hmc.zenkai.feature.radar;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C, un pulso por segundo, solo a quien lleva el radar encendido en la mano: qué se ve. Los puntos y la flecha los mueve
 * el cliente en cada fotograma. Va en un paquete y no en el ítem porque un componente que cambia reenvía el stack entero a
 * cada jugador que lo ve.
 */
public record RadarPulsePacket(boolean searching, List<DragonBallTracker.Ball> balls) implements CustomPacketPayload {

    public static final Type<RadarPulsePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "radar_pulse"));

    public static final StreamCodec<FriendlyByteBuf, RadarPulsePacket> STREAM_CODEC =
            StreamCodec.of(RadarPulsePacket::encode, RadarPulsePacket::decode);

    private static void encode(FriendlyByteBuf buf, RadarPulsePacket pkt) {
        buf.writeBoolean(pkt.searching());
        buf.writeVarInt(pkt.balls().size());
        for (DragonBallTracker.Ball b : pkt.balls()) {
            buf.writeBlockPos(b.pos());
            buf.writeByte(b.stars() | (b.exact() ? 8 : 0) | (b.carried() ? 16 : 0));
        }
    }

    private static RadarPulsePacket decode(FriendlyByteBuf buf) {
        boolean searching = buf.readBoolean();
        int n = buf.readVarInt();
        List<DragonBallTracker.Ball> balls = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            BlockPos pos = buf.readBlockPos();
            int bits = buf.readByte();
            balls.add(new DragonBallTracker.Ball(pos, bits & 7, (bits & 8) != 0, (bits & 16) != 0));
        }
        return new RadarPulsePacket(searching, List.copyOf(balls));
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(RadarPulsePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.radar.RadarClientState.onPulse(pkt));
    }
}
