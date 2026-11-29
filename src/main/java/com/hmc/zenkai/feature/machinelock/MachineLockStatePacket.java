package com.hmc.zenkai.feature.machinelock;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * S2C: candado de la máquina que el jugador acaba de abrir (o cuyo modo acaba de cambiar). El MachineLock vive en el
 * block entity del servidor y no viaja solo; la pantalla lee este espejo ({@code ClientMachineLock}) para saber si
 * enseñar el botón (solo al dueño) y con qué icono. {@code ownerName} con tope de 64: un nombre real son 16 como mucho.
 */
public record MachineLockStatePacket(BlockPos pos, boolean hasOwner, boolean viewerIsOwner, int mode, String ownerName)
        implements CustomPacketPayload {

    public static final Type<MachineLockStatePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "machine_lock_state"));

    private static final int NAME_MAX = 64;

    public static final StreamCodec<FriendlyByteBuf, MachineLockStatePacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeBlockPos(p.pos());
                buf.writeBoolean(p.hasOwner());
                buf.writeBoolean(p.viewerIsOwner());
                buf.writeVarInt(p.mode());
                String n = p.ownerName();
                buf.writeUtf(n.length() > NAME_MAX ? n.substring(0, NAME_MAX) : n, NAME_MAX);
            },
            buf -> new MachineLockStatePacket(buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(),
                    buf.readUtf(NAME_MAX)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MachineLockStatePacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.machinelock.ClientMachineLock.set(p));
    }
}
