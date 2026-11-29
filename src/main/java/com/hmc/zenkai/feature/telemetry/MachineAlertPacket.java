package com.hmc.zenkai.feature.telemetry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * S2C: aviso de telemetría de una máquina del jugador (P6.3). Viaja el tipo, el nombre (Component traducible), la posición,
 * la dimensión y cuántos avisos se callaron antes por el tope ({@code suppressed}); el cliente compone el texto en su idioma.
 */
public record MachineAlertPacket(int alert, Component machine, BlockPos pos, ResourceLocation dimension, int suppressed)
        implements CustomPacketPayload {

    public static final Type<MachineAlertPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "machine_alert"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MachineAlertPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.alert());
                ComponentSerialization.STREAM_CODEC.encode(buf, p.machine());
                buf.writeBlockPos(p.pos());
                buf.writeResourceLocation(p.dimension());
                buf.writeVarInt(p.suppressed());
            },
            buf -> new MachineAlertPacket(buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf),
                    buf.readBlockPos(), buf.readResourceLocation(), buf.readVarInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public MachineTelemetry.Alert kind() { return MachineTelemetry.Alert.byId(alert); }

    public static void handle(MachineAlertPacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.telemetry.ClientTelemetry.alert(p));
    }
}
