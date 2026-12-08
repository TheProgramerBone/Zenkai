package com.hmc.zenkai.feature.beacon;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * C2S: nombre de una baliza, escrito en la cabecera de su pantalla (se manda al cerrarla si cambió). Mismas reglas que
 * CapsuleRenamePayload: distancia, que haya una baliza, que el jugador pueda abrirla (candado) y el texto limpio como el
 * del yunque, como mucho {@link #MAX_LENGTH}.
 */
public record BeaconRenamePacket(BlockPos pos, String name) implements CustomPacketPayload {

    public static final int MAX_LENGTH = 50;
    private static final double MAX_DIST_SQ = 8.0 * 8.0;

    public static final Type<BeaconRenamePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "beacon_rename"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BeaconRenamePacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BeaconRenamePacket::pos,
            ByteBufCodecs.stringUtf8(MAX_LENGTH), BeaconRenamePacket::name,
            BeaconRenamePacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(BeaconRenamePacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!sp.level().isLoaded(p.pos()) || sp.distanceToSqr(p.pos().getCenter()) > MAX_DIST_SQ) return;
            if (!(sp.level().getBlockEntity(p.pos()) instanceof TransmissionBeaconBlockEntity be)) return;
            if (!be.machineLock().canAccess(sp)) return;
            be.rename(p.name());
        });
    }
}
