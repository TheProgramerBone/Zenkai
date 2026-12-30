package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.component.DataComponents;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.util.TeleportUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.UUID;

/**
 * Hombres de Freezer: Dodoria, Cui, Guldo, Recoome, Burter, Jeice y Ginyu comparten esta clase (Zarbon la amplía con su forma
 * monstruo). Lo que los distingue es su ficha de {@code zenkai_entities}, su talla y su modelo.
 * Es {@link Enemy} para que los guerreros namekianos los ataquen y los aldeanos de Namek huyan con las reglas que ya tienen.
 */
public class FriezaForceEntity extends ZenkaiDefaultMob implements Enemy {

    public FriezaForceEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
        xpReward = 10;
    }

    /**
     * Con el scouter del mod en la ranura de casco: es el ítem, no una pieza del modelo (usuario 2026-12-23), así que se puede
     * quitar, cambiar o caer como cualquier casco. En el constructor para que valga con huevo, {@code /summon} o por código; lo
     * guardado se lee después y manda.
     *
     * @param lens          color del cristal (RGB)
     * @param scouterHeight ajuste vertical hasta los ojos de esta cabeza ({@code zenkai:scouter_height})
     */
    public FriezaForceEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level, int lens, float scouterHeight) {
        this(type, level);
        ItemStack scouter = new ItemStack(ModItems.SCOUTER.get());
        scouter.set(DataComponents.DYED_COLOR, new DyedItemColor(lens, true));
        scouter.set(ModDataComponents.SCOUTER_HEIGHT.get(), scouterHeight);
        setItemSlot(EquipmentSlot.HEAD, scouter);
    }

    @Override
    protected void registerGoals() {
        registerCombatGoals(1.1D);
        this.goalSelector.addGoal(5, new LootVillageGoal());
        this.goalSelector.addGoal(6, new EscortFollowGoal());
        // Del T-Rex se apartan (las escoltas y quien ya pelea con un jugador, no).
        this.goalSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.AvoidEntityGoal<>(this,
                com.hmc.zenkai.content.entity.TRexEntity.class, 10.0F, 1.1D, 1.4D) {
            @Override
            public boolean canUse() { return !isEscort() && !(getTarget() instanceof Player) && super.canUse(); }
        });
        this.targetSelector.addGoal(0, new EscortTargetGoal());
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, FriezaForceEntity.class).setAlertOthers());
        // Como los piglins: a los suyos no los busca; si le pegan, HurtByTargetGoal responde igual y avisa a los demás.
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                p -> !isEscort() && FriezaForceWatch.isIntruder((Player) p)));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, NamekianWarriorEntity.class, true, e -> !isEscort()));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, NamekianEntity.class, true, e -> !isEscort()));
    }

    @Override
    public boolean isAlliedTo(@NotNull Entity entity) {
        return super.isAlliedTo(entity) || entity instanceof FriezaForceEntity || isOwner(entity);
    }

    // ── Escolta que presta Freezer ───────────────────────────────────────────

    private static final int ESCORT_SIZE = 2;
    /** Diez minutos. */
    private static final int ESCORT_TICKS = 12000;
    private static final double ESCORT_NEAR = 5.0, ESCORT_LOST = 28.0;

    private @Nullable UUID escortOf;
    private long escortUntil;

    /** Dos soldados rasos junto al jugador, que lo siguen y pelean con quien él pelee. */
    public static void sendEscort(ServerPlayer sp) {
        ServerLevel level = sp.serverLevel();
        for (int i = 0; i < ESCORT_SIZE; i++) {
            var type = i == 0 ? ModEntities.FRIEZA_SOLDIER.get() : ModEntities.FRIEZA_SCOUT.get();
            FriezaSoldierEntity soldier = type.create(level);
            if (soldier == null) continue;
            Vec3 side = Vec3.directionFromRotation(0, sp.getYRot() + (i == 0 ? 90f : -90f)).scale(2.0);
            Vec3 at = TeleportUtil.footCenter(TeleportUtil.findSafeSpot(level, BlockPos.containing(sp.position().add(side))));
            soldier.moveTo(at.x, at.y, at.z, sp.getYRot(), 0f);
            soldier.finalizeSpawn(level, level.getCurrentDifficultyAt(soldier.blockPosition()), MobSpawnType.MOB_SUMMONED, null);
            ((FriezaForceEntity) soldier).escortOf = sp.getUUID();
            ((FriezaForceEntity) soldier).escortUntil = level.getGameTime() + ESCORT_TICKS;
            level.addFreshEntity(soldier);
            ((FriezaForceEntity) soldier).poof();
        }
    }

    public boolean isEscort() { return escortOf != null; }

    /** Lo más lejos que puede estar un escolta del jefe caído para contar. */
    private static final double ESCORT_WITNESS = 32.0;

    /** Un jefe derrotado por el jugador o por su escolta, con ella al lado: logro. */
    @net.neoforged.fml.common.EventBusSubscriber(modid = com.hmc.zenkai.Zenkai.MOD_ID)
    public static final class EscortFeat {
        private EscortFeat() {}

        @net.neoforged.bus.api.SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
        public static void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
            if (!(e.getEntity().level() instanceof ServerLevel level)
                    || !e.getEntity().getType().is(com.hmc.zenkai.registry.ModTags.EntityTypes.BOSSES)) return;
            Entity killer = e.getEntity().getKillCredit();
            for (FriezaForceEntity soldier : level.getEntitiesOfClass(FriezaForceEntity.class,
                    e.getEntity().getBoundingBox().inflate(ESCORT_WITNESS), s -> s.isEscort() && s.isAlive())) {
                if ((soldier == killer || soldier.isOwner(killer)) && soldier.owner() instanceof ServerPlayer sp) {
                    com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.ESCORT_BOSS);
                    return;
                }
            }
        }
    }

    private boolean isOwner(@Nullable Entity entity) { return entity != null && escortOf != null && escortOf.equals(entity.getUUID()); }

    /** A quien escolta, si está en este mundo y vivo. */
    private @Nullable Player owner() {
        Player p = escortOf == null ? null : this.level().getPlayerByUUID(escortOf);
        return p != null && p.isAlive() && !p.isSpectator() ? p : null;
    }

    private void poof() {
        if (this.level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 16, 0.3, 0.6, 0.3, 0.03);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.level().isClientSide || !isEscort()) return;
        // Se acabó el tiempo, o su protegido murió, salió o cambió de mundo.
        if (this.level().getGameTime() >= escortUntil || owner() == null) {
            poof();
            this.discard();
        }
    }

    @Override
    public boolean canAttack(@NotNull LivingEntity target) { return !isOwner(target) && super.canAttack(target); }

    /** Su protegido no les hace daño: ni por error ni para cobrar el premio de matarlos. */
    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        return !isOwner(source.getEntity()) && super.hurt(source, amount);
    }

    @Override
    protected boolean shouldDropLoot() { return !isEscort() && super.shouldDropLoot(); }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("Stolen", stolen.createTag(registryAccess()));
        if (escortOf == null) return;
        tag.putUUID("EscortOf", escortOf);
        tag.putLong("EscortUntil", escortUntil);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        escortOf = tag.hasUUID("EscortOf") ? tag.getUUID("EscortOf") : null;
        escortUntil = tag.getLong("EscortUntil");
        stolen.fromTag(tag.getList("Stolen", 10), registryAccess());
    }

    /** Va detrás de su protegido cuando no pelea; si lo pierde de vista, aparece a su lado. */
    private final class EscortFollowGoal extends Goal {
        EscortFollowGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() {
            Player p = owner();
            return p != null && getTarget() == null && distanceToSqr(p) > ESCORT_NEAR * ESCORT_NEAR;
        }

        @Override
        public void tick() {
            Player p = owner();
            if (p == null) return;
            getLookControl().setLookAt(p, 10f, getMaxHeadXRot());
            if (distanceToSqr(p) > ESCORT_LOST * ESCORT_LOST) {
                Vec3 at = TeleportUtil.footCenter(TeleportUtil.findSafeSpot((ServerLevel) level(), p.blockPosition()));
                moveTo(at.x, at.y, at.z, getYRot(), 0f);
                getNavigation().stop();
            } else if (tickCount % 10 == 0) {
                getNavigation().moveTo(p, 1.2);
            }
        }

        @Override
        public void stop() { getNavigation().stop(); }
    }

    /** Pelea con quien ataque a su protegido y con quien él ataque. */
    private final class EscortTargetGoal extends TargetGoal {
        private @Nullable LivingEntity foe;

        EscortTargetGoal() {
            super(FriezaForceEntity.this, false);
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            Player p = owner();
            if (p == null) return false;
            foe = p.getLastHurtByMob();
            if (!fair(foe)) foe = p.getLastHurtMob();
            return fair(foe) && foe != getTarget();
        }

        private boolean fair(@Nullable LivingEntity e) {
            return e != null && e.isAlive() && !(e instanceof FriezaForceEntity) && !(e instanceof ZenkaiMasterEntity)
                    && canAttack(e, TargetingConditions.DEFAULT);
        }

        @Override
        public void start() {
            setTarget(foe);
            super.start();
        }
    }

    /** Personajes con nombre: no desaparecen al alejarse. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    /** @param scale talla frente a un jugador (el modelo mide siempre lo mismo) */
    public static AttributeSupplier.Builder createAttributes(double scale) {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 60.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 7.0)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.SCALE, scale);
    }

    // ========================== Saqueo ==========================

    /** Lo robado de las aldeas; cae al morir, así que se recupera. */
    private final net.minecraft.world.SimpleContainer stolen = new net.minecraft.world.SimpleContainer(9);
    private static final int STACKS_PER_RAID = 3;

    public net.minecraft.world.SimpleContainer stolen() { return stolen; }

    /**
     * Solo cofres y barriles de aldea que nadie ha abierto (aún con su tabla de botín): así no toca nunca lo que un jugador
     * haya guardado, aunque haya usado el mismo barril.
     */
    private boolean isUntouched(BlockPos pos) {
        if (!(level().getBlockEntity(pos) instanceof net.minecraft.world.RandomizableContainer box) || box.getLootTable() == null) return false;
        return box.getLootTable().location().getPath().startsWith("chests/namek_village");
    }

    /** Abre, se lleva unas pilas y deja el resto. */
    public void plunder(BlockPos pos) {
        if (!(level().getBlockEntity(pos) instanceof net.minecraft.world.RandomizableContainer box)) return;
        box.unpackLootTable(null);
        int taken = 0;
        for (int i = 0; i < box.getContainerSize() && taken < STACKS_PER_RAID; i++) {
            ItemStack stack = box.getItem(i);
            if (stack.isEmpty() || !stolen.canAddItem(stack)) continue;
            stolen.addItem(box.removeItemNoUpdate(i));
            taken++;
        }
        box.setChanged();
        playSound(net.minecraft.sounds.SoundEvents.BARREL_OPEN, 1.0F, 0.8F);
    }

    private final class LootVillageGoal extends net.minecraft.world.entity.ai.goal.Goal {
        private BlockPos box;
        private long next;
        private int ticks;

        private LootVillageGoal() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() {
            if (level().getGameTime() < next || isEscort() || getTarget() != null
                    || !net.neoforged.neoforge.event.EventHooks.canEntityGrief(level(), FriezaForceEntity.this)) return false;
            next = level().getGameTime() + 100;
            box = BlockPos.findClosestMatch(blockPosition(), 16, 4, FriezaForceEntity.this::isUntouched).orElse(null);
            return box != null;
        }

        @Override
        public boolean canContinueToUse() { return getTarget() == null && ticks < 300 && box != null && isUntouched(box); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() { ticks = 0; }

        @Override
        public void stop() {
            box = null;
            getNavigation().stop();
        }

        @Override
        public void tick() {
            if (box == null) return;
            getLookControl().setLookAt(box.getX() + 0.5, box.getY() + 0.5, box.getZ() + 0.5);
            if (box.closerToCenterThan(position(), 2.5)) {
                swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                plunder(box);
                box = null;
            } else if (ticks++ % 10 == 0) {
                getNavigation().moveTo(box.getX() + 0.5, box.getY(), box.getZ() + 0.5, 1.0D);
            }
        }
    }

    @Override
    protected void dropCustomDeathLoot(net.minecraft.server.level.@org.jetbrains.annotations.NotNull ServerLevel level,
                                       net.minecraft.world.damagesource.@org.jetbrains.annotations.NotNull DamageSource source, boolean player) {
        super.dropCustomDeathLoot(level, source, player);
        stolen.removeAllItems().forEach(this::spawnAtLocation);
    }
}
