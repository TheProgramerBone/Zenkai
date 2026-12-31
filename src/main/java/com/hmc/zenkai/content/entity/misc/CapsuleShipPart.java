package com.hmc.zenkai.content.entity.misc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Trozo sólido de la nave comunitaria: su casco, una pata o un peldaño de la rampa. Las cajas de colisión no giran, así que
 * la nave se coloca en pasos de 45° y cada trozo elige medidas que valen en todos ellos. Los clics van a la nave.
 */
public class CapsuleShipPart extends PartEntity<CapsuleShipEntity> {
    /** Puesto respecto a la nave: bloques hacia la puerta, hacia un lado y desde el suelo. */
    private final double forward, side, up;
    private final double halfX, halfZ, height;
    private final boolean ramp;

    CapsuleShipPart(CapsuleShipEntity ship, double forward, double side, double up, double halfX, double halfZ,
                    double height, boolean ramp) {
        super(ship);
        this.forward = forward;
        this.side = side;
        this.up = up;
        this.halfX = halfX;
        this.halfZ = halfZ;
        this.height = height;
        this.ramp = ramp;
    }

    boolean isRamp() { return ramp; }

    void follow() {
        CapsuleShipEntity ship = getParent();
        double yaw = Math.toRadians(ship.getYRot());
        double fx = -Mth.sin((float) yaw), fz = Mth.cos((float) yaw);
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        setPos(ship.getX() + fx * forward - fz * side, ship.getY() + up, ship.getZ() + fz * forward + fx * side);
    }

    @Override
    protected @NotNull AABB makeBoundingBox() {
        return new AABB(getX() - halfX, getY(), getZ() - halfZ, getX() + halfX, getY() + height, getZ() + halfZ);
    }

    /** La rampa solo se pisa bajada; cerrada es la puerta y no ocupa sitio delante. */
    @Override
    public boolean canBeCollidedWith() { return getParent().isAlive() && (!ramp || getParent().isRampDown()); }

    @Override
    public boolean isPickable() { return canBeCollidedWith(); }

    @Override
    public @NotNull InteractionResult interact(@NotNull Player player, @NotNull InteractionHand hand) {
        return getParent().interact(player, hand);
    }

    @Override public boolean hurt(@NotNull DamageSource source, float amount) { return false; }
    @Override public @Nullable ItemStack getPickResult() { return getParent().getPickResult(); }
    @Override public boolean is(@NotNull Entity entity) { return this == entity || getParent() == entity; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {}
    @Override protected void readAdditionalSaveData(@NotNull CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(@NotNull CompoundTag tag) {}
}
