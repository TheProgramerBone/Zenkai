package com.hmc.zenkai.feature.capsuleship;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.hmc.zenkai.feature.spacepod.SpacePodDestination;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * C2S: órdenes del capitán. El servidor exige que siga a bordo y la propia nave comprueba que es el capitán.
 * {@code arg}: id del destino, el UUID del expulsado, quién puede subir o el UUID del animal a bajar (vacío, todos).
 */
public record CapsuleShipActionPacket(int action, String arg) implements CustomPacketPayload {
    public static final int LAUNCH = 0, KICK = 1, SET_ACCESS = 2, UNLOAD = 3;

    public static final Type<CapsuleShipActionPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "capsule_ship_action"));

    public static final StreamCodec<FriendlyByteBuf, CapsuleShipActionPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeByte(p.action());
                buf.writeUtf(p.arg(), 36);
            },
            buf -> new CapsuleShipActionPacket(buf.readByte(), buf.readUtf(36)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CapsuleShipActionPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp) || !(sp.getVehicle() instanceof CapsuleShipEntity ship)) return;
            switch (pkt.action()) {
                case LAUNCH -> {
                    SpacePodDestination dest = SpacePodDestination.byId(pkt.arg());
                    if (dest != null) ship.beginLaunch(sp, dest);
                }
                case KICK -> {
                    try {
                        ship.kick(sp, UUID.fromString(pkt.arg()));
                    } catch (IllegalArgumentException ignored) {
                        // UUID inventado por un cliente modificado.
                    }
                }
                case SET_ACCESS -> {
                    CapsuleShipEntity.Access access = CapsuleShipEntity.Access.byId(pkt.arg());
                    if (access != null) ship.setAccess(sp, access);
                }
                case UNLOAD -> {
                    try {
                        ship.unload(sp, pkt.arg().isEmpty() ? null : UUID.fromString(pkt.arg()));
                    } catch (IllegalArgumentException ignored) {
                        // UUID inventado por un cliente modificado.
                    }
                }
                default -> { }
            }
        });
    }
}
