package com.hmc.zenkai.feature.telemetry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * C2S: «estoy mirando esta máquina con el scouter puesto» (P6.3). El cliente lo manda cada pocos ticks mientras la mira;
 * el servidor valida (MachineReadouts.handleRequest) y contesta con un {@link MachineReadoutPacket}. La energía y el
 * fluido viven en el servidor y no viajan solos al cliente, por eso la lectura es a petición y no un sync continuo.
 */
public record MachineReadoutRequestPacket(BlockPos pos) implements CustomPacketPayload {

    public static final Type<MachineReadoutRequestPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "machine_readout_request"));

    public static final StreamCodec<FriendlyByteBuf, MachineReadoutRequestPacket> STREAM_CODEC =
            BlockPos.STREAM_CODEC.map(MachineReadoutRequestPacket::new, MachineReadoutRequestPacket::pos).cast();

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MachineReadoutRequestPacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) MachineReadouts.handleRequest(sp, p.pos());
        });
    }
}
