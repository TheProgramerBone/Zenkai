package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.fx.CinematicCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cámara cinemática (P4.3, {@link CinematicCamera}): al FINAL de {@code Camera.setup}, igual que {@link CameraShakeMixin} y por
 * la misma razón (es lo último que la cámara hace consigo misma antes de que nadie la lea). Si hay plano en curso, sustituye
 * posición y rotación por las del plano (mezcladas con las de vainilla durante los fundidos) y marca la cámara como
 * {@code detached}: así {@code LevelRenderer} dibuja el cuerpo del jugador aunque esté en 1.ª persona, sin tocar F5. La mano la
 * oculta {@code CinematicCamera} con {@code RenderHandEvent}.
 *
 * <p>Prioridad 1100 (más tarde que la sacudida, 1000): el plano manda sobre cualquier temblor que no sea suyo.
 */
@Mixin(value = Camera.class, priority = 1100)
public abstract class CinematicCameraMixin {

    @Shadow private boolean detached;

    @Shadow public abstract Vec3 getPosition();
    @Shadow public abstract float getYRot();
    @Shadow public abstract float getXRot();
    @Shadow protected abstract void setPosition(Vec3 pos);
    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "setup", at = @At("TAIL"))
    private void zenkai$cinematic(BlockGetter level, Entity entity, boolean detachedIn,
                                  boolean mirrored, float partialTick, CallbackInfo ci) {
        // Capas: la base es la cámara de vainilla con el hombro ya aplicado (solo 3.ª persona por detrás); el plano cinemático se
        // mezcla ENCIMA de esa base. Así entrar o salir de un plano parte de la cámara que el jugador veía de verdad, sin el salto
        // del desplazamiento del hombro que había cuando el plano partía de la pose de vainilla pelada.
        Vec3 shoulder = com.hmc.zenkai.client.fx.OverShoulderCamera.apply(
                (Camera) (Object) this, entity, detachedIn && !mirrored, partialTick);
        CinematicCamera.Pose p = CinematicCamera.apply(shoulder != null ? shoulder : getPosition(), getYRot(), getXRot(), partialTick);
        if (p == null) {
            if (shoulder != null) setPosition(shoulder);
            return;
        }
        setRotation(p.yaw(), p.pitch());
        setPosition(p.pos());
        if (p.detach()) detached = true;
    }
}
