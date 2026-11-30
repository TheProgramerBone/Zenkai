package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.capsule.CapsuleRevealClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cápsula por capas (P6.6): los datos de block entity de un bloque retenido se retienen con él. Vanilla los descarta si el
 * bloque aún no existe en el cliente (un cartel se quedaría sin texto, un cofre de otro mod sin su estado). Se inyecta
 * DESPUÉS de {@code ensureRunningOnSameThread}: antes correría en el hilo de red.
 */
@Mixin(ClientPacketListener.class)
public abstract class BlockEntityDataRevealMixin {

    @Inject(method = "handleBlockEntityData", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V"))
    private void zenkai$holdForCapsuleReveal(ClientboundBlockEntityDataPacket packet, CallbackInfo ci) {
        if (CapsuleRevealClient.interceptBlockEntity(packet)) ci.cancel();
    }
}
