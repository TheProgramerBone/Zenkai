package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.content.entity.EffectImmune;
import com.hmc.zenkai.feature.combat.ZenkaiCombatStats;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Muñeco de entrenamiento colocable: una herramienta para PROBAR el daño de los ataques (ki, físicos, armas, formas).
 * Inspirado en la idea de un muñeco de práctica con números de daño; ni código ni assets de otros mods.
 *
 * <ul>
 *   <li><b>Daño:</b> no tiene vida que bajar. {@code CombatZenkaiHooks.applyToDummy} resuelve cada golpe con la MISMA
 *       tubería (defensa única, mínimo de daño) usando la DEF fija de este muñeco ({@link #defense()}), anula el
 *       daño real y le pasa a {@link #recordHit} lo que de verdad habría llegado tras la defensa.</li>
 *   <li><b>Conteo:</b> último golpe, total, nº de golpes y DPS (total / tiempo entre el primer y el último golpe de la
 *       ráfaga, con un mínimo de {@link #MIN_DPS_WINDOW_TICKS}). Se reinicia solo tras {@link #RESET_TICKS} sin
 *       golpes y con clic derecho a mano vacía. Todo viaja en datos sincronizados: no hay packets; lo dibuja
 *       {@code TrainingDummyRenderer} como texto sobre la cabeza.</li>
 *   <li><b>DEF:</b> clic derecho con un lingote de hierro la cicla entre {@link #DEF_STEPS} (valores fijos en código).</li>
 *   <li><b>Recoger:</b> golpe con la mano vacía y agachado. Un golpe normal cuenta como daño de prueba.</li>
 *   <li><b>Quieto:</b> sin IA, sin empuje, sin efectos, sin invulnerabilidad entre golpes (cada golpe cuenta).</li>
 * </ul>
 * Las cifras del panel NO se mandan a Ki Sense: el dato vive en un único sitio (el texto sobre el muñeco).
 */
public class TrainingDummyEntity extends Mob implements GeoEntity, EffectImmune {

    /** Escalones de DEF que cicla el hierro. El 0 mide el daño en bruto; el resto es la DEF de un rival equilibrado de PL 100, 1K, 10K, 100K
     *  y 1M (su DEF vale ≈ 26 % de su PL: 20/77 con la forma del arquetipo «balanced» y los pesos de {@code PowerLevel}), redondeada. Así cada
     *  escalón se lee como «un rival de ese nivel». Valores fijos en código, no de balance. */
    public static final int[] DEF_STEPS = {0, 25, 250, 2_500, 25_000, 250_000};
    /** Ticks sin recibir un golpe tras los cuales el conteo se reinicia solo (5 s). Constante fija: no es de balance. */
    public static final int RESET_TICKS = 100;
    /** Mínimo de la ventana del DPS (1 s): un único golpe no debe dividirse entre 0. */
    public static final int MIN_DPS_WINDOW_TICKS = 20;

    private static final EntityDataAccessor<Integer> DATA_LAST =
            SynchedEntityData.defineId(TrainingDummyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DATA_TOTAL =
            SynchedEntityData.defineId(TrainingDummyEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> DATA_HITS =
            SynchedEntityData.defineId(TrainingDummyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_DPS =
            SynchedEntityData.defineId(TrainingDummyEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_DEF_STEP =
            SynchedEntityData.defineId(TrainingDummyEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    /** Solo servidor: no hace falta persistirlos (un reinicio de mundo empieza el conteo de cero). */
    private long firstHitTick, lastHitTick;
    private double totalExact;
    private final DummyStats stats = new DummyStats();

    public TrainingDummyEntity(EntityType<? extends TrainingDummyEntity> type, Level level) {
        super(type, level);
        setNoAi(true);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        // Vida normal: nunca baja (applyToDummy anula el daño). Solo /kill y el vacío lo destruyen, como a cualquiera.
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder b) {
        super.defineSynchedData(b);
        b.define(DATA_LAST, 0);
        b.define(DATA_TOTAL, 0L);
        b.define(DATA_HITS, 0);
        b.define(DATA_DPS, 0f);
        b.define(DATA_DEF_STEP, 0);
    }

    // ── Lectura (cliente y servidor) ─────────────────────────────────────────

    public int lastHit() { return entityData.get(DATA_LAST); }
    public long total() { return entityData.get(DATA_TOTAL); }
    public int hits() { return entityData.get(DATA_HITS); }
    public float dps() { return entityData.get(DATA_DPS); }
    public int defense() { return DEF_STEPS[Math.floorMod(entityData.get(DATA_DEF_STEP), DEF_STEPS.length)]; }

    /** Fija el escalón de DEF (0..{@code DEF_STEPS.length-1}); lo usa el clic con hierro y los gametests. */
    public void setDefenseStep(int step) {
        entityData.set(DATA_DEF_STEP, Math.floorMod(step, DEF_STEPS.length));
        resetCount();
    }

    /** Stats sintéticos con la DEF fija: lo que la tubería de combate lee como «el defensor». */
    public ZenkaiCombatStats combatStats() { return stats; }

    // ── Conteo (servidor) ────────────────────────────────────────────────────

    /** Anota un golpe con el daño NETO (tras la defensa). Redondea para mostrar; acumula exacto. */
    public void recordHit(double net) {
        if (net <= 0.0 || level().isClientSide()) return;
        long now = level().getGameTime();
        if (hits() == 0) { firstHitTick = now; totalExact = 0.0; }
        totalExact += net;
        lastHitTick = now;
        long window = Math.max(MIN_DPS_WINDOW_TICKS, now - firstHitTick);
        entityData.set(DATA_LAST, (int) Math.min(Integer.MAX_VALUE, Math.round(net)));
        entityData.set(DATA_TOTAL, Math.round(totalExact));
        entityData.set(DATA_HITS, hits() + 1);
        entityData.set(DATA_DPS, (float) (totalExact * 20.0 / window));
        // Cada golpe cuenta: vanilla pone 20 ticks de invulnerabilidad ANTES de este evento, así que se quitan aquí.
        invulnerableTime = 0;
    }

    public void resetCount() {
        if (hits() == 0 && total() == 0L) return;
        entityData.set(DATA_LAST, 0);
        entityData.set(DATA_TOTAL, 0L);
        entityData.set(DATA_HITS, 0);
        entityData.set(DATA_DPS, 0f);
        totalExact = 0.0;
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel sl && hits() > 0 && sl.getGameTime() - lastHitTick > RESET_TICKS) {
            resetCount();
        }
    }

    // ── Interacción ──────────────────────────────────────────────────────────

    @Override
    public @NotNull InteractionResult interactAt(@NotNull Player player, @NotNull Vec3 hit, @NotNull InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.IRON_INGOT)) {
            if (!level().isClientSide()) {
                int next = (Math.floorMod(entityData.get(DATA_DEF_STEP), DEF_STEPS.length) + 1) % DEF_STEPS.length;
                entityData.set(DATA_DEF_STEP, next);
                resetCount();   // otra DEF = otra medición: no mezclar series
                level().playSound(null, blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.NEUTRAL, 0.6f, 0.8f + 0.1f * next);
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }
        if (held.isEmpty()) {
            if (!level().isClientSide()) {
                resetCount();
                level().playSound(null, blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.NEUTRAL, 0.5f, 1.3f);
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }
        return InteractionResult.PASS;
    }

    /** Golpe con la mano vacía y agachado: lo recoge (el resto de golpes es daño de prueba). */
    @Override
    public boolean skipAttackInteraction(@NotNull Entity attacker) {
        if (attacker instanceof Player p && p.isShiftKeyDown() && p.getMainHandItem().isEmpty()) {
            if (!level().isClientSide()) {
                ItemStack drop = new ItemStack(ModItems.TRAINING_DUMMY.get());
                if (!p.addItem(drop)) spawnAtLocation(drop);   // inventario lleno: cae al suelo
                level().playSound(null, blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 1.0f);
                discard();
            }
            return true;
        }
        return false;
    }

    @Override
    protected void dropCustomDeathLoot(@NotNull ServerLevel level, @NotNull DamageSource source, boolean recentlyHit) {
        spawnAtLocation(new ItemStack(ModItems.TRAINING_DUMMY.get()));
    }

    @Override
    public @NotNull ItemStack getPickResult() { return new ItemStack(ModItems.TRAINING_DUMMY.get()); }

    // ── Quieto, sin empuje ───────────────────────────────────────────────────

    @Override public void knockback(double strength, double x, double z) {}
    @Override public boolean isPushable() { return false; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean causeFallDamage(float dist, float mult, @NotNull DamageSource src) { return false; }
    @Override public boolean removeWhenFarAway(double dist) { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override protected void doPush(@NotNull Entity other) {}

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("DefStep", entityData.get(DATA_DEF_STEP));
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(DATA_DEF_STEP, Math.floorMod(tag.getInt("DefStep"), DEF_STEPS.length));
    }

    /** Coloca un muñeco nuevo en {@code pos} mirando hacia {@code yaw}. */
    public static TrainingDummyEntity place(ServerLevel level, BlockPos pos, float yaw) {
        TrainingDummyEntity e = new TrainingDummyEntity(ModEntities.TRAINING_DUMMY.get(), level);
        e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0f);
        e.yBodyRot = yaw; e.yHeadRot = yaw; e.yBodyRotO = yaw; e.yHeadRotO = yaw;
        return e;
    }

    // ── GeoEntity ────────────────────────────────────────────────────────────

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    /** Stats sintéticos: solo la DEF importa; lo demás es neutro para que la tubería no tropiece. */
    private final class DummyStats implements ZenkaiCombatStats {
        @Override public double computeMeleeFinal() { return 1.0; }
        @Override public double computeDefenseFinal() { return defense(); }
        @Override public double computeKiPowerFinal() { return 1.0; }
        @Override public double computeKiPoolFinal() { return 0.0; }
        @Override public double computeConFinal() { return 0.0; }
        @Override public boolean isCombatActive() { return true; }
        @Override public int getBody() { return 1; }
        @Override public int getBodyMax() { return 1; }
        @Override public void addBody(int delta) {}
        @Override public int getStamina() { return 0; }
        @Override public int getStaminaMax() { return 0; }
        @Override public void consumeStamina(int amount) {}
        @Override public int getEnergy() { return 0; }
        @Override public int getEnergyMax() { return 0; }
    }
}
