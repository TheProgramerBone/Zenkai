package com.hmc.zenkai.content.entity.overworld;

import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.feature.wishes.OpenWishScreenPayload;
import com.hmc.zenkai.feature.wishes.SyncWishTogglesPayload;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public class ShenLongEntity extends ZenkaiDefaultNPC {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private static final EntityDataAccessor<Integer> DRAGON_KIND =
            SynchedEntityData.defineId(ShenLongEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> WISHES_REMAINING =
            SynchedEntityData.defineId(ShenLongEntity.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Integer> PHASE =
            SynchedEntityData.defineId(ShenLongEntity.class, EntityDataSerializers.INT);
    /** Id de red de quien pidió el último deseo (0 = nadie): la luz del deseo cae sobre él. */
    private static final EntityDataAccessor<Integer> WISHER =
            SynchedEntityData.defineId(ShenLongEntity.class, EntityDataSerializers.INT);

    /** Fundido de GeckoLib al entrar en cualquier clip: cada clip va este tiempo por detrás de su fase. */
    public static final int BLEND = 6;

    /**
     * Qué está haciendo. Los tiempos salen de tools/gen_shenlong_animations.py (clips misc.spawn y zenkai.depart): se
     * cambian a la vez. Solo en IDLE se le puede hablar.
     */
    public enum Phase {
        IDLE(0), EMERGE(130 + BLEND), GRANT(40 + BLEND), DEPART(116 + BLEND);

        public final int ticks;

        Phase(int ticks) { this.ticks = ticks; }
    }

    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation EMERGE_ANIM = RawAnimation.begin().thenPlayAndHold("misc.spawn");
    private static final RawAnimation DEPART_ANIM = RawAnimation.begin().thenPlayAndHold("zenkai.depart");

    /** Tick (de esta entidad, en este lado) en que empezó la fase. */
    private int phaseStart;

    public ShenLongEntity(EntityType<? extends ZenkaiDefaultNPC> entityType, Level level) {
        super(entityType, level);
        // Persistente: sin esto vanilla podía borrarlo si nadie quedaba a menos de 32 bloques un
        // rato (categoría MISC). Se va solo al agotar los deseos (consumeWish).
        this.setPersistenceRequired();
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(WISHES_REMAINING, 1);
        builder.define(DRAGON_KIND, 0);
        builder.define(PHASE, 0);
        builder.define(WISHER, 0);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // UN solo controlador: con el de aparición y el de idle a la vez, el último pisaba los huesos del otro y no se veía nada.
        // Y el idle NO se encadena con thenLoop: al pasar solo al siguiente clip, GeckoLib funde desde la pose de ANTES del primero y
        // el cuerpo se desplomaba un instante. Cambiando de animación por fase funde desde la pose actual, que ya es la del idle.
        controllers.add(new AnimationController<>(this, "Main", BLEND, state -> state.setAndContinue(switch (getPhase()) {
            case IDLE, GRANT -> IDLE_ANIM;   // al conceder solo le brillan los ojos (decisión del autor)
            case EMERGE -> EMERGE_ANIM;
            case DEPART -> DEPART_ANIM;
        })));
    }

    // ── Fases ─────────────────────────────────────────────────────────────────
    public Phase getPhase() {
        Phase[] all = Phase.values();
        return all[Math.max(0, Math.min(all.length - 1, this.entityData.get(PHASE)))];
    }

    private void setPhase(Phase phase) {
        this.phaseStart = this.tickCount;
        this.entityData.set(PHASE, phase.ordinal());
    }

    public int phaseAge() { return this.tickCount - this.phaseStart; }

    /** Segundos dentro del clip de la fase (negativo durante el fundido de entrada). */
    public float clipSeconds(float partialTick) { return (phaseAge() + partialTick - BLEND) / 20f; }

    /** Quien pidió el deseo que se está concediendo, si este lado lo conoce. */
    public @Nullable Entity getWisher() {
        int id = this.entityData.get(WISHER);
        return id == 0 ? null : this.level().getEntity(id);
    }

    /** Sale de las esferas en vez de aparecer ya colocado (invocación con el bloque). */
    public void beginEmerge() { setPhase(Phase.EMERGE); }

    /** Concede un deseo ya descontado del pool; si era el último, al acabar vuelve a las esferas y desaparece. */
    public void beginGrant(ServerPlayer wisher) {
        this.entityData.set(WISHER, wisher.getId());
        setPhase(Phase.GRANT);
    }

    @Override
    public void onSyncedDataUpdated(@NotNull EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (PHASE.equals(key) && this.level().isClientSide) this.phaseStart = this.tickCount;
    }

    private void tickPhase() {
        int age = phaseAge();
        switch (getPhase()) {
            case IDLE -> {
                // También cubre un mundo guardado a medio conceder: sin deseos no se queda flotando para siempre.
                if (getWishesRemaining() <= 0) setPhase(Phase.DEPART);
            }
            case EMERGE -> {
                if (age == 24) sound(ModSounds.SHENLONG_APPEAR.get(), 4f, 1f);
                if (age == 108) sound(SoundEvents.ENDER_DRAGON_GROWL, 2.5f, 0.6f);
            }
            case GRANT -> {}   // su sonido (wish_granted) lo manda WishFinalizer; nada más encima, que lo taparía
            case DEPART -> {
                if (age == 78) sound(ModSounds.SHENLONG_DEPART.get(), 4f, 1f);
            }
        }
        Phase phase = getPhase();
        if (phase == Phase.IDLE || age < phase.ticks) return;
        if (phase == Phase.DEPART) discard();
        else setPhase(getWishesRemaining() <= 0 ? Phase.DEPART : Phase.IDLE);
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        this.level().playSound(null, getX(), getY(), getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }

    /** El cuerpo sobresale unos 3 bloques de la caja de 5×15: sin esto desaparecía al mirarlo de refilón. */
    @Override
    public @NotNull AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(8, 5, 8);
    }

    @Override
    protected @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        if (getPhase() != Phase.IDLE) return InteractionResult.sidedSuccess(this.level().isClientSide);
        if (player instanceof ServerPlayer sp) {
            // Un dragón atiende a UN jugador a la vez (ver WishSessions): a los demás les avisa por el chat.
            if (!com.hmc.zenkai.feature.wishes.WishSessions.tryOpen(sp, this)) {
                sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("messages.zenkai.shenron_busy"), false);
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }
            PacketDistributor.sendToPlayer(sp, SyncWishTogglesPayload.current());
            // Deseos de addons que este jugador puede pedir a ESTE dragón (ver api/wish).
            PacketDistributor.sendToPlayer(sp, new com.hmc.zenkai.feature.wishes.CustomWishListPayload(
                    com.hmc.zenkai.api.wish.WishRegistry.availableFor(sp, getDragonKind()).stream()
                            .map(com.hmc.zenkai.feature.wishes.CustomWishListPayload.Entry::of).toList()));
            PacketDistributor.sendToPlayer(sp, new OpenWishScreenPayload());
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 1000.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0);
    }

    // ── Pool de deseos ────────────────────────────────────────────────────────
    /** Qué dragón es (lo fija el bloque que lo invoca). Hoy los dos comparten modelo. */
    public com.hmc.zenkai.api.wish.DragonKind getDragonKind() {
        var all = com.hmc.zenkai.api.wish.DragonKind.values();
        return all[Math.max(0, Math.min(all.length - 1, this.entityData.get(DRAGON_KIND)))];
    }
    public void setDragonKind(com.hmc.zenkai.api.wish.DragonKind k) { this.entityData.set(DRAGON_KIND, k.ordinal()); }

    public int getWishesRemaining()       { return this.entityData.get(WISHES_REMAINING); }
    public void setWishesRemaining(int n) { this.entityData.set(WISHES_REMAINING, n); }

    /**
     * Consume un deseo del pool compartido.
     * @return true si el dragón debe desaparecer (pool agotado).
     */
    public boolean consumeWish() {
        int left = getWishesRemaining() - 1;
        setWishesRemaining(left);
        return left <= 0;
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("wishesRemaining", getWishesRemaining());
        tag.putString("dragonKind", getDragonKind().name());
        tag.putString("phase", getPhase().name());
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("dragonKind")) {
            try { setDragonKind(com.hmc.zenkai.api.wish.DragonKind.valueOf(tag.getString("dragonKind"))); }
            catch (IllegalArgumentException ignored) {}
        }
        // Una fase guardada a medias vuelve a empezar.
        if (tag.contains("phase")) {
            try { setPhase(Phase.valueOf(tag.getString("phase"))); }
            catch (IllegalArgumentException ignored) {}
        }
        if (tag.contains("wishesRemaining")) {
            setWishesRemaining(tag.getInt("wishesRemaining"));
        }
    }

    @Override
    public @NotNull AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public boolean shouldPlayAnimsWhileGamePaused() {
        return true;
    }

    @Override
    public double getTick(Object entity) {
        return this.tickCount;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide) tickPhase();
        // Girar el cuerpo a medio camino torcería la salida de las esferas.
        if (getPhase() == Phase.EMERGE || getPhase() == Phase.DEPART) return;
        Player nearestPlayer = this.level().getNearestPlayer(this, 64.0D);
        if (nearestPlayer != null) {
            this.getLookControl().setLookAt(nearestPlayer, 30.0F, 30.0F);
        }
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {
    }

    @Override
    public boolean isPickable() {
        return true;
    }
}