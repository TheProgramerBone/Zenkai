package com.hmc.zenkai.feature.notice;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * S2C: TP recién ganado, para el aviso dorado de arriba (petición del usuario, 2026-12-26; sustituye a las pantallas de
 * resultado). Sin {@code source} es una muerte normal: las seguidas se suman en una sola línea con el total. Con él, lo que
 * pagó una sesión entera (minijuego, sombra, oleadas, jefe, drones), que lleva su nombre y su propia línea.
 *
 * @param mind Mente permanente que vino con el premio (0 = nada).
 */
public record TpGainPacket(int tp, Optional<Component> source, int mind, boolean record) implements CustomPacketPayload {

    public static final Type<TpGainPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "tp_gain"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TpGainPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TpGainPacket::tp,
            ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC), TpGainPacket::source,
            ByteBufCodecs.VAR_INT, TpGainPacket::mind,
            ByteBufCodecs.BOOL, TpGainPacket::record,
            TpGainPacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void kill(ServerPlayer sp, int tp) {
        if (tp > 0) PacketDistributor.sendToPlayer(sp, new TpGainPacket(tp, Optional.empty(), 0, false));
    }

    public static void session(ServerPlayer sp, Component source, int tp, int mind, boolean record) {
        PacketDistributor.sendToPlayer(sp, new TpGainPacket(tp, Optional.of(source), mind, record));
    }

    public static void handle(TpGainPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.overlay.ZenkaiNotice.gain(pkt));
    }
}
