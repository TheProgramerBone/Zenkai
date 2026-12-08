package com.hmc.zenkai.feature.sense;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C: respuesta del modo ALIADOS del scouter (0.7.2). Las posiciones llegan cada segundo; la flecha se recalcula en
 * el cliente cada frame. available=false = el scouter no tiene la mejora. Máximo ScouterAllyRadar.MAX_ALLIES marcas
 * (el decodificador también lo limita: un servidor no manda más, y un paquete raro no reserva una lista enorme).
 */
public record ScouterAllyDataPacket(boolean available, List<Mark> allies, @Nullable Mark tracked, int trackedSeconds)
        implements CustomPacketPayload {

    public record Mark(String name, double x, double y, double z) {
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(name, 64);
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
        }
        static Mark read(FriendlyByteBuf buf) {
            return new Mark(buf.readUtf(64), buf.readDouble(), buf.readDouble(), buf.readDouble());
        }
    }

    public static final Type<ScouterAllyDataPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "scouter_ally_data"));

    public static final StreamCodec<FriendlyByteBuf, ScouterAllyDataPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> {
                buf.writeBoolean(pkt.available());
                int n = Math.min(pkt.allies().size(), ScouterAllyRadar.MAX_ALLIES);
                buf.writeVarInt(n);
                for (int i = 0; i < n; i++) pkt.allies().get(i).write(buf);
                buf.writeBoolean(pkt.tracked() != null);
                if (pkt.tracked() != null) pkt.tracked().write(buf);
                buf.writeVarInt(pkt.trackedSeconds());
            },
            buf -> {
                boolean available = buf.readBoolean();
                int n = Math.min(buf.readVarInt(), ScouterAllyRadar.MAX_ALLIES);
                List<Mark> list = new ArrayList<>(n);
                for (int i = 0; i < n; i++) list.add(Mark.read(buf));
                Mark tracked = buf.readBoolean() ? Mark.read(buf) : null;
                return new ScouterAllyDataPacket(available, list, tracked, buf.readVarInt());
            });

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ScouterAllyDataPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.overlay.ScouterClientState.onAllyData(pkt));
    }
}
