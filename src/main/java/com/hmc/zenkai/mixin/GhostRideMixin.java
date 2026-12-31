package com.hmc.zenkai.mixin;

import com.hmc.zenkai.feature.vehicle.GhostRideGuard;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * El paquete de entrada de montura delata a un cliente que se cree montado. Se engancha al final: para entonces vanilla ya
 * pasó el paquete al hilo del servidor.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class GhostRideMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handlePlayerInput", at = @At("TAIL"))
    private void zenkai$checkGhostRide(ServerboundPlayerInputPacket packet, CallbackInfo ci) {
        GhostRideGuard.onRiderInput(player, player.server.getTickCount());
    }
}
