package com.hmc.zenkai.feature.barrier;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.menu.BarrierGeneratorMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * C2S: añade o quita un tipo de mob de la lista «no expulsar» del generador de barrera. No lleva posición a propósito:
 * solo actúa sobre el menú que el jugador tiene ABIERTO (y abrirlo ya pasó el candado de la máquina).
 */
public record BarrierAllowPacket(ResourceLocation entity, boolean add) implements CustomPacketPayload {

    public static final Type<BarrierAllowPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "barrier_allow"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BarrierAllowPacket> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, BarrierAllowPacket::entity,
            ByteBufCodecs.BOOL, BarrierAllowPacket::add,
            BarrierAllowPacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(BarrierAllowPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player().containerMenu instanceof BarrierGeneratorMenu menu && menu.stillValid(ctx.player())) {
                menu.allow(pkt.entity(), pkt.add());
            }
        });
    }
}
