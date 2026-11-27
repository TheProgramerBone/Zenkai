package com.hmc.zenkai.feature.ki;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Cliente -> servidor: el ACELERADOR del motor de vuelo (0..100, ver client/fly/FlightMotor), enviado al cambiar 5 puntos
 * o al cruzar 0 y el umbral sónico. Desde la P2.1 (2026-11-26) la rampa vive en el cliente, que es quien mueve al jugador
 * (la posición es predicción de cliente con abilities.flying); antes esto era un bit «empujando» con el que el servidor
 * llevaba su propia rampa. El servidor lo usa para la hitbox según la inclinación, el turbo y la pose de los remotos. No
 * concede velocidad: el techo sigue en flyingSpeed (skill Fly y poder), así que mentir con él no da ventaja.
 */
public record FlyThrustPacket(int throttle) implements CustomPacketPayload {
    public static final Type<FlyThrustPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "fly_thrust"));

    public static final StreamCodec<FriendlyByteBuf, FlyThrustPacket> STREAM_CODEC =
            StreamCodec.of(FlyThrustPacket::encode, FlyThrustPacket::decode);

    public static void encode(FriendlyByteBuf buf, FlyThrustPacket pkt) {
        buf.writeByte(Math.max(0, Math.min(100, pkt.throttle())));
    }

    public static FlyThrustPacket decode(FriendlyByteBuf buf) {
        return new FlyThrustPacket(buf.readByte());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FlyThrustPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            PlayerStatsAttachment att = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
            int pct = Math.max(0, Math.min(100, pkt.throttle()));
            att.flags().setFlyThrottle(sp.getAbilities().flying ? pct / 100.0 : 0.0);
            FlyAnimServerState.updateThrottle(sp, pct);
        });
    }
}
