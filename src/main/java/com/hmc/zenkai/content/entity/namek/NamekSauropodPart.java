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
 * Parte de hitbox del saurópodo (cuello o cabeza): la caja de la entidad es solo el torso y el cuello sale dos bloques por
 * delante, así que sin esto la baya y los golpes apuntados a la cabeza se iban al aire. Lo que le llega se lo pasa al animal.
 */
public class NamekSauropodPart extends PartEntity<NamekSauropodEntity> {
    private final float width, height, forward, up;
    private final float babyWidth, babyHeight, babyForward, babyUp;

    NamekSauropodPart(NamekSauropodEntity parent, float width, float height, float forward, float up,
                      float babyWidth, float babyHeight, float babyForward, float babyUp) {
        super(parent);
        this.width = width;
        this.height = height;
        this.forward = forward;
        this.up = up;
        this.babyWidth = babyWidth;
        this.babyHeight = babyHeight;
        this.babyForward = babyForward;
        this.babyUp = babyUp;
        refreshDimensions();
    }

    /** La coloca delante del animal según hacia dónde mira su cuerpo. */
    void follow() {
        NamekSauropodEntity p = getParent();
        boolean baby = p.isBaby();
        double f = (baby ? babyForward : forward) * p.getScale();
        double y = (baby ? babyUp : up) * p.getScale();
        double yaw = Math.toRadians(p.yBodyRot);
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        refreshDimensions();
        setPos(p.getX() - Math.sin(yaw) * f, p.getY() + y, p.getZ() + Math.cos(yaw) * f);
    }

    @Override
    public @NotNull EntityDimensions getDimensions(@NotNull Pose pose) {
        NamekSauropodEntity p = getParent();
        boolean baby = p.isBaby();
        return EntityDimensions.scalable(baby ? babyWidth : width, baby ? babyHeight : height).scale(p.getScale());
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
