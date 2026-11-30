package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.capsule.CapsuleRevealClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cápsula por capas (P6.6): por aquí entran al cliente las actualizaciones de bloque sueltas y por secciones del servidor.
 * Las de la zona de un escaneo en curso, por encima del plano, se retienen hasta que el escaneo las revela
 * ({@link CapsuleRevealClient}). Con la lista de escaneos vacía es una comprobación de una lista vacía.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelRevealMixin {

    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"), cancellable = true)
    private void zenkai$holdForCapsuleReveal(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        if (CapsuleRevealClient.interceptBlock((ClientLevel) (Object) this, pos, state)) ci.cancel();
    }
}
