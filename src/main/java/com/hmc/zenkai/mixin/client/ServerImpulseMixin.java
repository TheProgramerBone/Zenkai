package com.hmc.zenkai.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Golpe recibido volando = HOVER (P2.1 del plan de auditorías, decisión del usuario). El servidor solo manda
 * ClientboundSetEntityMotionPacket al PROPIO jugador cuando le impone una velocidad (hurtMarked: knockback, agarre,
 * remate, onda, dash…), así que este paquete es la señal exacta de «el servidor te ha movido». Sin esto, el motor de vuelo
 * del cliente (FlightMotor) volvía a imponer su velocidad al tick siguiente y el empuje se perdía.
 * Va al FINAL: el paquete ya aplicó la velocidad nueva y el motor la toma como punto de partida.
 */
@Mixin(ClientPacketListener.class)
public abstract class ServerImpulseMixin {

    @Inject(method = "handleSetEntityMotion", at = @At("TAIL"))
    private void zenkai$flightImpulse(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        var p = Minecraft.getInstance().player;
        if (p != null && packet.getId() == p.getId()) com.hmc.zenkai.client.fly.FlightMotor.onServerImpulse(p);
    }
}
