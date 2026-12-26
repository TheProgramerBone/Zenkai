package com.hmc.zenkai.feature.training;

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

import java.util.List;

/**
 * S2C: panel de arriba de una prueba en el mundo (oleadas o tiro al blanco), con los textos ya resueltos por el servidor. El
 * cliente solo lo pinta ({@code TrainingHud}), así que un modo nuevo no necesita otro packet.
 *
 * @param texts  arriba-izquierda, arriba-derecha, abajo-izquierda, abajo-derecha y, si hay aviso grande, su título y subtítulo.
 *               Vacía = se acabó.
 * @param zone   dónde se puede estar: el cliente dibuja su borde y la cuenta atrás de quien se sale
 * @param bar    0..1, o negativo para {@code steps} segmentos con {@code step} superados.
 */
public record TrainingHudPacket(List<Component> texts, float bar, int steps, int step, Zone zone) implements CustomPacketPayload {

    /**
     * Zona de la prueba, un cilindro sin techo: volar alto no es alejarse.
     *
     * @param left ticks que le quedan para volver, o -1 si está dentro
     */
    public record Zone(double x, double y, double z, float radius, int left) {
        static final Zone NONE = new Zone(0, 0, 0, 0f, -1);

        static Zone of(net.minecraft.world.phys.Vec3 center, double radius, int outside) {
            return new Zone(center.x, center.y, center.z, (float) radius, outside > 0 ? Math.max(0, TrainingSessions.OUTSIDE_TICKS - outside) : -1);
        }
    }

    public static final Type<TrainingHudPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "training_hud"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TrainingHudPacket> STREAM_CODEC = StreamCodec.of((buf, p) -> {
        buf.writeVarInt(p.texts.size());
        for (Component c : p.texts) ComponentSerialization.STREAM_CODEC.encode(buf, c);
        buf.writeFloat(p.bar);
        buf.writeVarInt(p.steps);
        buf.writeVarInt(p.step);
        buf.writeDouble(p.zone.x);
        buf.writeDouble(p.zone.y);
        buf.writeDouble(p.zone.z);
        buf.writeFloat(p.zone.radius);
        buf.writeInt(p.zone.left);
    }, buf -> {
        int n = Math.min(6, buf.readVarInt());
        Component[] texts = new Component[n];
        for (int i = 0; i < n; i++) texts[i] = ComponentSerialization.STREAM_CODEC.decode(buf);
        return new TrainingHudPacket(List.of(texts), buf.readFloat(), buf.readVarInt(), buf.readVarInt(),
                new Zone(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readInt()));
    });

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void bar(ServerPlayer sp, Zone zone, float bar, Component... texts) {
        PacketDistributor.sendToPlayer(sp, new TrainingHudPacket(List.of(texts), bar, 0, 0, zone));
    }

    public static void steps(ServerPlayer sp, Zone zone, int steps, int step, Component... texts) {
        PacketDistributor.sendToPlayer(sp, new TrainingHudPacket(List.of(texts), -1f, steps, step, zone));
    }

    public static void hide(ServerPlayer sp) {
        PacketDistributor.sendToPlayer(sp, new TrainingHudPacket(List.of(), 0f, 0, 0, Zone.NONE));
    }

    public static void handle(TrainingHudPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.overlay.TrainingHud.receive(pkt));
    }
}
