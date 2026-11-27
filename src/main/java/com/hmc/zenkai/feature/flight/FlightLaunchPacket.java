package com.hmc.zenkai.feature.flight;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C, solo al propio jugador: «lánzate hacia arriba a {@code vy} bloques/tick durante {@code ticks}» (despegue explosivo). Lo sostiene
 * el motor de vuelo del cliente (FlightMotor.launch), que es quien mueve al jugador volando; un impulso de servidor con hurtMarked se
 * trataba como golpe recibido y el vuelo de vanilla se comía la subida en 3-4 ticks (ver ExplosiveTakeoff).
 */
public record FlightLaunchPacket(float vy, int ticks) implements CustomPacketPayload {

    public static final Type<FlightLaunchPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "flight_launch"));

    public static final StreamCodec<FriendlyByteBuf, FlightLaunchPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeFloat(p.vy());
                buf.writeVarInt(p.ticks());
            },
            buf -> new FlightLaunchPacket(buf.readFloat(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(FlightLaunchPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.fly.FlightMotor.launch(
                Math.max(0f, Math.min(4f, pkt.vy())), Math.max(1, Math.min(60, pkt.ticks()))));
    }
}
