package com.hmc.zenkai.content.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Parte de hitbox de un animal alargado: la caja de la entidad es solo el torso, así que sin esto los golpes y los clics
 * apuntados a la cabeza o a la cola se irían al aire. Lo que le llega se lo pasa al animal. La subclase solo cambia las medidas
 * si dependen de la edad. El dueño las crea, reserva ids seguidos en su constructor y llama a {@link #follow()} cada tick.
 */
public class HitboxPart<T extends LivingEntity> extends PartEntity<T> {
    private final float width, height, forward, up;

    /** {@code forward}: bloques por delante del centro (negativo, por detrás); {@code up}: del suelo a la base de la parte. */
    public HitboxPart(T parent, float width, float height, float forward, float up) {
        super(parent);
        this.width = width;
        this.height = height;
        this.forward = forward;
        this.up = up;
        refreshDimensions();
    }

    protected float partWidth() { return width; }

    protected float partHeight() { return height; }

    protected float partForward() { return forward; }

    protected float partUp() { return up; }

    /** Multiplicador de tamaño: la escala del animal. */
    protected float partScale() { return getParent().getScale(); }

    /** La coloca según hacia dónde mira el cuerpo del animal. */
    public void follow() {
        T p = getParent();
        double f = partForward() * partScale();
        double yaw = Math.toRadians(p.yBodyRot);
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        refreshDimensions();
        setPos(p.getX() - Math.sin(yaw) * f, p.getY() + partUp() * partScale(), p.getZ() + Math.cos(yaw) * f);
    }

    @Override
    public @NotNull EntityDimensions getDimensions(@NotNull Pose pose) {
        return EntityDimensions.scalable(partWidth(), partHeight()).scale(partScale());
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
