package com.hmc.zenkai.content.entity.namek;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Parte de hitbox del pez gigante (cabeza o cola): la caja de la entidad es solo el centro del cuerpo y el pez mide tres
 * bloques, así que sin esto el alga y los golpes apuntados a los extremos se irían al agua. Lo que le llega se lo pasa al pez.
 */
public class NamekFishPart extends PartEntity<NamekFishEntity> {
    private final float width, height, forward;

    NamekFishPart(NamekFishEntity parent, float width, float height, float forward) {
        super(parent);
        this.width = width;
        this.height = height;
        this.forward = forward;
        refreshDimensions();
    }

    /** La coloca por delante (o por detrás) del pez según hacia dónde mira su cuerpo y lo grande que sea. */
    void follow() {
        NamekFishEntity p = getParent();
        double f = forward * p.getScale() * p.getAgeScale();
        double yaw = Math.toRadians(p.yBodyRot);
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        refreshDimensions();
        setPos(p.getX() - Math.sin(yaw) * f, p.getY(), p.getZ() + Math.cos(yaw) * f);
    }

    @Override
    public @NotNull EntityDimensions getDimensions(@NotNull Pose pose) {
        NamekFishEntity p = getParent();
        return EntityDimensions.scalable(width, height).scale(p.getScale() * p.getAgeScale());
    }

    @Override
    public boolean isPickable() {
        return getParent().isAlive();
    }

    @Override
    public @NotNull InteractionResult interact(@NotNull Player player, @NotNull InteractionHand hand) {
        return getParent().interact(player, hand);
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        return getParent().hurt(source, amount);
    }

    @Override
    public @Nullable ItemStack getPickResult() {
        return getParent().getPickResult();
    }

    @Override
    public boolean is(@NotNull Entity entity) {
        return this == entity || getParent() == entity;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {}

    @Override
    protected void readAdditionalSaveData(@NotNull CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(@NotNull CompoundTag tag) {}
}
