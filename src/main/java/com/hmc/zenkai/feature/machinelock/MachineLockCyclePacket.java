package com.hmc.zenkai.feature.machinelock;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.content.blockentity.MachineLock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * C2S: el botón del candado. Como SideConfigPacket, el cliente solo pide «siguiente» y el servidor decide sobre SU
 * estado: dos clics seguidos antes del sync no se pisan. Valida alcance (8 bloques, el de un contenedor), chunk cargado
 * y que quien pide sea el DUEÑO; ni un OP cambia el candado ajeno (lo abre igual, no le hace falta).
 */
public record MachineLockCyclePacket(BlockPos pos) implements CustomPacketPayload {

    public static final Type<MachineLockCyclePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "machine_lock_cycle"));

    public static final StreamCodec<FriendlyByteBuf, MachineLockCyclePacket> STREAM_CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, MachineLockCyclePacket::pos, MachineLockCyclePacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MachineLockCyclePacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (sp.distanceToSqr(p.pos().getCenter()) > 64.0 || !sp.level().isLoaded(p.pos())) return;
            var be = sp.level().getBlockEntity(p.pos());
            if (!(be instanceof LockableMachine m)) return;
            MachineLock lock = m.machineLock();
            if (!lock.isOwner(sp)) return;
            lock.setMode(lock.mode().next());
            sp.level().playSound(null, p.pos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4f, 1.4f);
            MachineLocks.sendState(sp, be);
        });
    }
}
