package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.overlay.SenseKiWarnings;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sacudida de cámara del aviso del sentir el ki. El temblor de romper el 100% forzando
 * (OverdriveClientState) deliberadamente NO usa este mixin — se quedó solo en el jitter del
 * gauge (KiChargeGaugeOverlay), sin mover la cámara, a petición explícita: mover la cámara
 * mientras el jugador intenta tantear con cuánto puede forzar resultaba molesto.
 *
 * Va al FINAL de Camera.setup y no en ViewportEvent.ComputeCameraAngles: ese evento existe para
 * ángulos, y usarlo para POSICIÓN depende de en qué punto exacto lo dispare NeoForge respecto
 * al setup — algo que no controlamos y que hacía que el desplazamiento se perdiera. El final de
 * setup es lo último que la cámara hace consigo misma antes de que nadie la lea.
 *
 * Los parámetros de zenkai$senseShake deben coincidir EXACTAMENTE con los de Camera#setup
 * (BlockGetter, Entity, boolean, boolean, float): @Inject lo exige.
 */
@Mixin(Camera.class)
public abstract class CameraShakeMixin {

    @Shadow
    protected abstract void move(float distanceOffset, float verticalOffset, float horizontalOffset);

    @Shadow
    protected abstract void setPosition(net.minecraft.world.phys.Vec3 pos);

    @Shadow
    public abstract net.minecraft.world.phys.Vec3 getPosition();

    @Shadow private float eyeHeight;
    @Shadow private float eyeHeightOld;

    @Inject(method = "setup", at = @At("TAIL"))
    private void zenkai$senseShake(BlockGetter level, Entity entity, boolean detached,
                                   boolean mirrored, float partialTick, CallbackInfo ci) {
        // Fusión namekiana: el gesto lleva Mayús, y la cámara no se agacha.
        float eye = net.minecraft.util.Mth.lerp(partialTick, eyeHeightOld, eyeHeight);
        double lift = com.hmc.zenkai.client.FusionCamera.lift(entity, eye);
        if (lift > 0) setPosition(getPosition().add(0, lift, 0));
        float[] off = SenseKiWarnings.shakeOffset(partialTick);
        if (off != null) move(off[0], off[1], off[2]);
        // Secuencia larga de la primera transformación (solo la propia, solo con la preferencia completa).
        float[] fx = com.hmc.zenkai.client.aura.compose.TransformCameraFx.shakeOffset(partialTick);
        if (fx != null) move(fx[0], fx[1], fx[2]);
    }
}