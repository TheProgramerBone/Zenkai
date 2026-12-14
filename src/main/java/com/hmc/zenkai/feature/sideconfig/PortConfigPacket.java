package com.hmc.zenkai.feature.sideconfig;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C: los puertos de una máquina. Va por packet propio para no tocar las etiquetas de sincronía, distintas en cada
 * block entity (torreta, barrera y cámaras leen etiquetas parciales).
 */
public record PortConfigPacket(BlockPos pos, CompoundTag config) implements CustomPacketPayload {

    public static final Type<PortConfigPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "port_config"));

    public static final StreamCodec<FriendlyByteBuf, PortConfigPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeBlockPos(p.pos());
                buf.writeNbt(p.config());
            },
            buf -> new PortConfigPacket(buf.readBlockPos(), buf.readNbt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PortConfigPacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (p.config() != null && ctx.player().level().getBlockEntity(p.pos()) instanceof PortMachine m) {
                m.ownPorts().read(p.config());
            }
        });
    }
}
