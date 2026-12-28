package com.hmc.zenkai.feature.notice;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * S2C: aviso de error para el {@code ZenkaiNotice} del cliente (P6.1). Viaja el Component entero (traducible con sus
 * argumentos): el cliente lo traduce a su idioma y usa la clave de traducción para contar repeticiones.
 */
public record NoticePacket(Component message, boolean good) implements CustomPacketPayload {

    public static final Type<NoticePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "notice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NoticePacket> STREAM_CODEC =
            StreamCodec.composite(ComponentSerialization.STREAM_CODEC, NoticePacket::message,
                    net.minecraft.network.codec.ByteBufCodecs.BOOL, NoticePacket::good, NoticePacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** Lo que llama el servidor en vez de {@code displayClientMessage(msg, true)} para un rechazo. */
    public static void send(ServerPlayer sp, Component message) {
        PacketDistributor.sendToPlayer(sp, new NoticePacket(message, false));
    }

    /** Lo mismo para algo conseguido (una postura desbloqueada): franja dorada y estrella. */
    public static void sendGood(ServerPlayer sp, Component message) {
        PacketDistributor.sendToPlayer(sp, new NoticePacket(message, true));
    }

    public static void send(ServerPlayer sp, String langKey, Object... args) {
        send(sp, Component.translatable(langKey, args));
    }

    /** Para código que corre en los dos lados (quickMoveStack, interacciones): solo avisa el servidor, o contaría doble. */
    public static void send(net.minecraft.world.entity.player.Player p, Component message) {
        if (p instanceof ServerPlayer sp) send(sp, message);
    }

    public static void handle(NoticePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (pkt.good()) com.hmc.zenkai.client.overlay.ZenkaiNotice.unlock(pkt.message());
            else com.hmc.zenkai.client.overlay.ZenkaiNotice.show(pkt.message());
        });
    }
}
