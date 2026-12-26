package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.feature.training.TargetPractice;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * Diana voladora del Tiro al blanco ({@link TargetPractice}). La aliada (turquesa, con aspa) no se toca. No tiene vida: la revienta
 * un disparo de ki de su dueño, que la sesión resuelve desde {@code KiProjectileEntity}. A propósito NO es un ser vivo: así ni
 * recibe daño de área, ni se puede fijar, ni la persigue una técnica teledirigida. Nunca se guarda.
 */
public class PracticeTargetEntity extends Entity implements GeoEntity {

    private static final EntityDataAccessor<Boolean> DATA_ALLY =
            SynchedEntityData.defineId(PracticeTargetEntity.class, EntityDataSerializers.BOOLEAN);
    /** Id de entidad del dueño, para la flecha del borde de SU pantalla. */
    private static final EntityDataAccessor<Integer> DATA_OWNER =
            SynchedEntityData.defineId(PracticeTargetEntity.class, EntityDataSerializers.INT);

    private static final RawAnimation FLY = RawAnimation.begin().thenLoop("fly");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    // Solo servidor.
    @Nullable private UUID owner;
    private Vec3 anchor = Vec3.ZERO, swing = Vec3.ZERO;
    private int life;

    public PracticeTargetEntity(EntityType<? extends PracticeTargetEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        setNoGravity(true);
    }

    /** @param swing dirección y amplitud del vaivén; cero = quieta. */
    public void setup(ServerPlayer owner, boolean ally, Vec3 at, Vec3 swing, int life) {
        this.owner = owner.getUUID();
        this.anchor = at;
        this.swing = swing;
        this.life = life;
        entityData.set(DATA_ALLY, ally);
        entityData.set(DATA_OWNER, owner.getId());
        setPos(at);
        face(owner);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder b) {
        b.define(DATA_ALLY, false);
        b.define(DATA_OWNER, 0);
    }

    public boolean isAlly() { return entityData.get(DATA_ALLY); }
    public boolean isOwnedBy(Entity e) { return e != null && entityData.get(DATA_OWNER) == e.getId(); }
    /** Se acabó su tiempo: la sesión la cuenta como fallada. */
    public boolean expired() { return tickCount >= life; }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) return;
        ServerPlayer sp = owner == null ? null : sl.getServer().getPlayerList().getPlayer(owner);
        if (sp == null || !TargetPractice.owns(sp, this)) { discard(); return; }
        setPos(anchor.add(swing.scale(Mth.sin(tickCount * 0.09f))).add(0, Mth.sin(tickCount * 0.17f) * 0.12, 0));
        face(sp);
    }

    private void face(Entity e) {
        Vec3 d = e.getEyePosition().subtract(position());
        setYRot((float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0f);
    }

    @Override public boolean isPickable() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean skipAttackInteraction(@NotNull Entity attacker) { return true; }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) { return false; }

    @Override protected void readAdditionalSaveData(@NotNull CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(@NotNull CompoundTag tag) {}

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Fly", 0, state -> state.setAndContinue(FLY)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
