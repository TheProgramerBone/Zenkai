package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiCommonAnimations;
import com.hmc.zenkai.content.entity.ModVillagerTrades;
import com.hmc.zenkai.content.entity.overworld.SaibamanEntity;
import com.hmc.zenkai.feature.alignment.AlignmentFearGoals;
import com.hmc.zenkai.feature.race.RacePassives;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public class NamekianEntity extends AbstractVillager implements GeoEntity {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public NamekianEntity(EntityType<? extends AbstractVillager> entityType, Level level) {
        super(entityType, level);
    }

    /**
     * Aldeano pacífico (revisado 2026-10-11): huye al recibir un golpe (PanicGoal), de los
     * jugadores MALVADOS (los guerreros, en cambio, los atacan) y, como el comerciante errante,
     * de monstruos y Saibaman cercanos (antes se quedaba quieto mientras un zombi lo mataba).
     */
    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new PanicGoal(this, 1.2D));
        this.goalSelector.addGoal(2, AlignmentFearGoals.avoidingEvilPlayers(this));
        this.goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Mob.class, 8.0F, 1.0D, 1.4D,
                NamekianEntity::isThreat));
        this.goalSelector.addGoal(3, new VisitJobSiteGoal(this));
        this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 1.0D));
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    /** Lo que asusta a un namekiano: monstruos (creepers incluidos) y Saibaman. */
    private static boolean isThreat(LivingEntity e) {
        return e instanceof Enemy || e instanceof SaibamanEntity;
    }

    @Override
    public @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        // Un jugador malvado no consigue comerciar: el namekiano se niega y sigue huyendo de él.
        if (AlignmentFearGoals.isEvilPlayer(player)) {
            if (!this.level().isClientSide) {
                this.playSound(ModSounds.NAMEKIAN_NO.get(), 1.0F, this.getVoicePitch());
                player.displayClientMessage(Component.translatable("messages.zenkai.namekian.refuses_evil")
                        .withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        if (!this.level().isClientSide && !this.isTrading() && !this.isBaby()) {
            applyRaceDiscount(player);
            this.setTradingPlayer(player);
            this.openTradingScreen(player, this.tradeTitle(), this.job == NamekianJob.NONE ? 1 : this.jobLevel);
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    /**
     * Segunda línea de la pasiva Regeneración, eje «Mundo» (Fase 7; curva {@code trade_discount}): sus congéneres le cobran menos cristales. Las ofertas
     * se comparten entre jugadores, así que el descuento se fija en CADA apertura (también a 0 para quien
     * no es Namekiano) con el descuento especial de {@link MerchantOffer}. Solo afecta al coste en
     * cristales (no a lo que el jugador vende) y vanilla nunca baja el precio de 1.
     */
    private void applyRaceDiscount(Player player) {
        double discount = RacePassives.namekianTradeDiscount(player);
        for (MerchantOffer offer : this.getOffers()) {
            offer.setSpecialPriceDiff(0);
            if (discount <= 0 || !offer.getBaseCostA().is(ModItems.NAMEK_CRYSTAL.get())) continue;
            int off = (int) Math.round(offer.getBaseCostA().getCount() * discount);
            offer.setSpecialPriceDiff(-off);
        }
    }

    // ========================== Voces ==========================

    @Override
    protected SoundEvent getAmbientSound() { return this.isTrading() ? ModSounds.NAMEKIAN_YES.get() : ModSounds.NAMEKIAN_AMBIENT.get(); }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return ModSounds.NAMEKIAN_HURT.get(); }

    @Override
    protected SoundEvent getDeathSound() { return ModSounds.NAMEKIAN_DEATH.get(); }

    @Override
    public SoundEvent getNotifyTradeSound() { return ModSounds.NAMEKIAN_YES.get(); }

    @Override
    protected SoundEvent getTradeUpdatedSound(boolean yes) { return yes ? ModSounds.NAMEKIAN_YES.get() : ModSounds.NAMEKIAN_NO.get(); }

    // ========================== Oficios ==========================
    // Cada namekiano nace SIN oficio y solo ofrece el comercio básico. Al tener un bloque de oficio libre cerca (tag
    // zenkai:namekian_job/<oficio>) lo reclama y recibe ese oficio; comerciar le da XP y sube de nivel (1 a 5) como un aldeano
    // de vanilla, desbloqueando las ofertas de ese nivel. Perder el bloque no borra lo ganado: con XP conserva oficio y nivel.

    /** Radio horizontal y vertical en que busca un bloque de oficio libre. */
    private static final int JOB_SEARCH_RADIUS = 16, JOB_SEARCH_HEIGHT = 6;

    /** El oficio viaja al cliente para elegir la textura (cada uno lleva su emblema en la espalda). */
    private static final EntityDataAccessor<Integer> DATA_JOB = SynchedEntityData.defineId(NamekianEntity.class, EntityDataSerializers.INT);

    private NamekianJob job = NamekianJob.NONE;
    private int jobLevel = 1;
    private int jobXp = 0;
    private @Nullable BlockPos jobSite;
    private int searchCooldown = 40;

    public NamekianJob getJob() { return job; }

    /** Oficio visible en el cliente (el campo {@code job} solo existe en el servidor). */
    public NamekianJob getSyncedJob() {
        NamekianJob[] all = NamekianJob.values();
        int i = this.entityData.get(DATA_JOB);
        return i >= 0 && i < all.length ? all[i] : NamekianJob.NONE;
    }

    private void setJob(NamekianJob j) {
        this.job = j;
        this.entityData.set(DATA_JOB, j.ordinal());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_JOB, 0);
    }
    public int getJobLevel() { return jobLevel; }
    public @Nullable BlockPos getJobSite() { return jobSite; }

    private Component tradeTitle() {
        if (job == NamekianJob.NONE) return this.getDisplayName();
        return Component.translatable("entity.zenkai.namekian.job_title", this.getDisplayName(),
                Component.translatable("entity.zenkai.namekian.job." + job.id()));
    }

    @Override
    public int getVillagerXp() { return jobXp; }

    @Override
    public boolean showProgressBar() { return job != NamekianJob.NONE; }

    @Override
    protected void rewardTradeXp(@NotNull MerchantOffer offer) {
        if (offer.shouldRewardExp()) {
            this.level().addFreshEntity(new ExperienceOrb(this.level(), this.getX(), this.getY() + 0.5, this.getZ(),
                    3 + this.random.nextInt(4)));
        }
        if (job == NamekianJob.NONE) return;
        jobXp += offer.getXp();
        while (VillagerData.canLevelUp(jobLevel) && jobXp >= VillagerData.getMaxXpPerLevel(jobLevel)) {
            jobLevel++;
            this.addOffersFromItemListings(this.getOffers(), ModVillagerTrades.forJob(job, jobLevel),
                    ModVillagerTrades.forJob(job, jobLevel).length);
            this.playSound(ModSounds.NAMEKIAN_YES.get(), 1.0F, this.getVoicePitch());
        }
    }

    @Override
    protected void updateTrades() {
        MerchantOffers offers = this.getOffers();
        for (int lvl = 1; lvl <= jobLevel; lvl++) {
            VillagerTrades.ItemListing[] listings = ModVillagerTrades.forJob(job, lvl);
            this.addOffersFromItemListings(offers, listings, listings.length);
        }
    }

    /** Empieza de cero con las ofertas del oficio y nivel actuales (al cambiar de oficio). */
    private void rebuildOffers() { this.offers = null; }

    private boolean isJobBlock(NamekianJob j, BlockPos pos) {
        return j != NamekianJob.NONE && this.level().getBlockState(pos).is(j.workstations());
    }

    /** ¿Otro namekiano ya tiene reclamado ese bloque? */
    private boolean isClaimedByOther(BlockPos pos) {
        for (NamekianEntity other : this.level().getEntitiesOfClass(NamekianEntity.class,
                new net.minecraft.world.phys.AABB(pos).inflate(JOB_SEARCH_RADIUS * 2))) {
            if (other != this && pos.equals(other.jobSite)) return true;
        }
        return false;
    }

    /** Una vez por segundo: revisa su bloque y, si no tiene, busca uno libre. */
    private void jobTick() {
        if (this.isBaby() || this.isTrading()) return;
        if (jobSite != null) {
            if (!isJobBlock(job, jobSite)) {
                jobSite = null;
                // Sin XP no hay nada que conservar: vuelve a no tener oficio (con XP lo mantiene y busca otro bloque igual).
                if (jobXp == 0) { setJob(NamekianJob.NONE); jobLevel = 1; rebuildOffers(); }
            }
            return;
        }
        if (--searchCooldown > 0) return;
        searchCooldown = 100 + this.random.nextInt(100);
        BlockPos origin = this.blockPosition();
        BlockPos best = null;
        NamekianJob bestJob = NamekianJob.NONE;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-JOB_SEARCH_RADIUS, -JOB_SEARCH_HEIGHT, -JOB_SEARCH_RADIUS),
                origin.offset(JOB_SEARCH_RADIUS, JOB_SEARCH_HEIGHT, JOB_SEARCH_RADIUS))) {
            double d = pos.distSqr(origin);
            if (d >= bestDist) continue;
            for (NamekianJob j : NamekianJob.values()) {
                if (j == NamekianJob.NONE || (jobXp > 0 && j != job) || !isJobBlock(j, pos)) continue;
                if (isClaimedByOther(pos)) continue;
                best = pos.immutable();
                bestJob = j;
                bestDist = d;
                break;
            }
        }
        if (best == null) return;
        jobSite = best;
        if (job != bestJob) {
            setJob(bestJob);
            jobLevel = 1;
            jobXp = 0;
            rebuildOffers();
        }
        this.playSound(ModSounds.NAMEKIAN_YES.get(), 0.8F, this.getVoicePitch());
    }

    /** De vez en cuando se pasa por su bloque de oficio y se queda un rato mirándolo. */
    private static class VisitJobSiteGoal extends Goal {
        private final NamekianEntity mob;
        private int stay;
        private int giveUp;

        VisitJobSiteGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return mob.jobSite != null && !mob.isTrading() && mob.getRandom().nextInt(300) == 0
                    && mob.jobSite.distSqr(mob.blockPosition()) > 9;
        }

        @Override
        public void start() { stay = 0; giveUp = 400; }

        @Override
        public boolean canContinueToUse() {
            return mob.jobSite != null && !mob.isTrading() && giveUp > 0 && stay < 160;
        }

        @Override
        public void tick() {
            giveUp--;
            BlockPos site = mob.jobSite;
            if (site == null) return;
            if (site.distSqr(mob.blockPosition()) > 6) {
                mob.getNavigation().moveTo(site.getX() + 0.5, site.getY(), site.getZ() + 0.5, 0.6D);
            } else {
                mob.getNavigation().stop();
                mob.getLookControl().setLookAt(site.getX() + 0.5, site.getY() + 0.5, site.getZ() + 0.5);
                stay++;
            }
        }

        @Override
        public void stop() { mob.getNavigation().stop(); }
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("NamekJob", job.id());
        tag.putInt("NamekJobLevel", jobLevel);
        tag.putInt("NamekJobXp", jobXp);
        if (jobSite != null) tag.putLong("NamekJobSite", jobSite.asLong());
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setJob(NamekianJob.byId(tag.getString("NamekJob")));
        jobLevel = Math.max(1, Math.min(5, tag.getInt("NamekJobLevel")));
        jobXp = tag.getInt("NamekJobXp");
        jobSite = tag.contains("NamekJobSite") ? BlockPos.of(tag.getLong("NamekJobSite")) : null;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return AbstractVillager.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3);
    }

    @Override
    public @Nullable AgeableMob getBreedOffspring(@NotNull ServerLevel serverLevel, @NotNull AgeableMob ageableMob) {
        return null;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(ZenkaiCommonAnimations.genericWalkIdleController(this));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        return super.hurt(source, amount);
    }

    /** 20 minutos de juego. En Namek el tiempo está fijo a mediodía y no se puede dormir,
     *  así que el ciclo de vainilla (dormir para renovar) no sirve. */
    private static final int RESTOCK_INTERVAL = 24000;

    private int restockTimer = 0;

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide() && this.tickCount % 20 == 0) jobTick();
        if (!this.level().isClientSide() && ++restockTimer >= RESTOCK_INTERVAL) {
            restockTimer = 0;
            this.getOffers().forEach(MerchantOffer::resetUses);
        }
    }
}
