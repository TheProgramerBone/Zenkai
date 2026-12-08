package com.hmc.zenkai.feature.beacon;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * S2C: balizas que ve el jugador (las suyas y las de su party), mandado justo antes de abrir el menú de Transmisión. Solo
 * lo que dibuja la fila: id, nombre, dueño, posición y tier de la lente. El salto lo revalida el servidor entero
 * ({@link BeaconTeleportPacket}), así que una lista vieja no abre nada que no se deba.
 */
public record BeaconListPacket(List<Row> rows) implements CustomPacketPayload {

    /** Tope del paquete: 3 por jugador en una party grande ya son decenas; más que esto es un dato raro. */
    private static final int MAX_ROWS = 256;

    public record Row(UUID id, String name, String owner, boolean mine, BlockPos pos, int tier) {}

    public static final Type<BeaconListPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "beacon_list"));

    public static final StreamCodec<FriendlyByteBuf, BeaconListPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> {
                int n = Math.min(pkt.rows().size(), MAX_ROWS);
                buf.writeVarInt(n);
                for (int i = 0; i < n; i++) {
                    Row r = pkt.rows().get(i);
                    buf.writeUUID(r.id());
                    buf.writeUtf(r.name(), BeaconRenamePacket.MAX_LENGTH);
                    buf.writeUtf(r.owner(), 64);
                    buf.writeBoolean(r.mine());
                    buf.writeBlockPos(r.pos());
                    buf.writeVarInt(r.tier() + 1);
                }
            },
            buf -> {
                int n = Math.min(buf.readVarInt(), MAX_ROWS);
                List<Row> rows = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    rows.add(new Row(buf.readUUID(), buf.readUtf(BeaconRenamePacket.MAX_LENGTH), buf.readUtf(64),
                            buf.readBoolean(), buf.readBlockPos(), buf.readVarInt() - 1));
                }
                return new BeaconListPacket(rows);
            });

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** Lista para {@code sp} desde el registro. */
    public static BeaconListPacket of(ServerPlayer sp) {
        List<Row> rows = new ArrayList<>();
        if (sp.getServer() == null) return new BeaconListPacket(rows);
        for (TransmissionBeacons.Entry e : TransmissionBeacons.get(sp.getServer()).visibleTo(sp)) {
            rows.add(new Row(e.id(), e.name(), e.ownerName(), e.owner().equals(sp.getUUID()), e.pos(), e.tier()));
        }
        return new BeaconListPacket(rows);
    }

    public static void send(ServerPlayer sp) {
        PacketDistributor.sendToPlayer(sp, of(sp));
    }

    public static void handle(BeaconListPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.teleport.ClientBeacons.set(pkt.rows()));
    }
}
