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
import net.minecraft.sounds.SoundEvents;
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
import net.minecraft.world.item.ItemStack;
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
        this.goalSelector.addGoal(1, new ShelterGoal(this));   // antes que el pánico: si hay techo cerca, correr ahí
        this.goalSelector.addGoal(1, new PanicGoal(this, 1.2D));
        this.goalSelector.addGoal(2, AlignmentFearGoals.avoidingNamekEnemies(this));
        this.goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Mob.class, 8.0F, 1.0D, 1.4D,
                NamekianEntity::isThreat));
        if (this.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation nav) nav.setCanOpenDoors(true);
        this.goalSelector.addGoal(2, new OpenDoorGoal(this, true));
        this.goalSelector.addGoal(3, new CollectHarvestGoal(this));   // antes que seguir cosechando: lo del suelo caduca
        this.goalSelector.addGoal(3, new TendCropsGoal(this));
        this.goalSelector.addGoal(4, new GreetGoodPlayerGoal(this));
        this.goalSelector.addGoal(3, new WorkAtSiteGoal(this));
        this.goalSelector.addGoal(3, new GatherGoal(this));
        this.goalSelector.addGoal(4, new FishingGoal(this));
        this.goalSelector.addGoal(3, new NamekianTalk.TalkGoal(this));
        this.goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 0.8D));
        this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 1.0D));
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    /**
     * Lo que asusta a un namekiano: monstruos (creepers incluidos), Saibaman y la fauna que caza. Esta última no es
     * {@code Enemy} de vainilla y hay que nombrarla: el T-Rex los perseguía y ellos no huían.
     */
    public static boolean isThreat(LivingEntity e) {
        return e instanceof Enemy || e instanceof SaibamanEntity
                || e instanceof com.hmc.zenkai.content.entity.TRexEntity || e instanceof NamekNautilusEntity
                || e instanceof NamekCrabEntity || e instanceof NamekCrabMotherEntity;
    }

    /** AbstractVillager no lo anula: sin esto, los sueltos de la llanura y los de huevo se borraban al alejarse. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    public @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        // Un jugador malvado no consigue comerciar: el namekiano se niega y sigue huyendo de él.
        if (AlignmentFearGoals.isNamekEnemy(player)) {
            if (!this.level().isClientSide) {
                this.playSound(ModSounds.NAMEKIAN_NO.get(), 1.0F, this.getVoicePitch());
                player.displayClientMessage(Component.translatable("messages.zenkai.namekian.refuses_evil")
                        .withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        // Sin oficio (ni XP ganada con uno) no comercia: niega con la cabeza y su voz, como un aldeano de vanilla sin profesión.
        if (this.job == NamekianJob.NONE && !this.isBaby()) {
            if (!this.level().isClientSide) {
                this.playSound(ModSounds.NAMEKIAN_NO.get(), 1.0F, this.getVoicePitch());
                this.level().broadcastEntityEvent(this, EVENT_SHAKE_HEAD);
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
    private static final int JOB_SEARCH_RADIUS = 24, JOB_SEARCH_HEIGHT = 6;

    /** El oficio viaja al cliente para elegir la textura (cada uno lleva su emblema en la espalda). */
    private static final EntityDataAccessor<Integer> DATA_JOB = SynchedEntityData.defineId(NamekianEntity.class, EntityDataSerializers.INT);

    /** Rezando en la reunión de la plaza: el cliente pone la pose ({@code NamekianGeoModel}). */
    private static final EntityDataAccessor<Boolean> DATA_PRAYING = SynchedEntityData.defineId(NamekianEntity.class, EntityDataSerializers.BOOLEAN);

    /** Trabajando ahora mismo en su puesto o en el huerto: el cliente pone el gesto de su oficio ({@code NamekianGeoModel}). */
    private static final EntityDataAccessor<Boolean> DATA_WORKING = SynchedEntityData.defineId(NamekianEntity.class, EntityDataSerializers.BOOLEAN);

    public boolean isWorking() { return this.entityData.get(DATA_WORKING); }

    private void setWorking(boolean working) { this.entityData.set(DATA_WORKING, working); }

    public boolean isPraying() { return this.entityData.get(DATA_PRAYING); }

    private void setPraying(boolean praying) { this.entityData.set(DATA_PRAYING, praying); }

    // ── Charla e intercambio (NamekianTalk) ──────────────────────────────────────────────────────────────────

    /** Lo que lleva su globo de charla o, si {@link #DATA_GIVING}, lo que tiende con la mano. Vacío = nada. */
    private static final EntityDataAccessor<ItemStack> DATA_BUBBLE = SynchedEntityData.defineId(NamekianEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Boolean> DATA_GIVING = SynchedEntityData.defineId(NamekianEntity.class, EntityDataSerializers.BOOLEAN);

    @Nullable NamekianTalk talk;
    long nextTalk, nextSwap;
    /** Cliente: tick en que cambió el globo, para que brote en vez de aparecer de golpe. */
    private int bubbleSince;

    public ItemStack getBubble() { return this.entityData.get(DATA_BUBBLE); }

    public boolean isGiving() { return this.entityData.get(DATA_GIVING); }

    public float bubbleAge(float partial) { return this.tickCount - bubbleSince + partial; }

    void setBubble(ItemStack stack, boolean giving) {
        this.entityData.set(DATA_GIVING, giving);
        this.entityData.set(DATA_BUBBLE, stack);
    }

    /** Libre para charlar: rato libre, sin faena, sin cliente y sin susto reciente. */
    boolean canChat() {
        return talk == null && this.isAlive() && !this.isBaby() && !this.isTrading() && !this.isWorking() && !this.isNoAi()
                && this.getLastHurtByMob() == null && phase() == Phase.FREE && this.level().getGameTime() >= nextTalk;
    }

    @Override
    public void onSyncedDataUpdated(@NotNull EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_BUBBLE.equals(key)) bubbleSince = this.tickCount;
    }

    /** Evento de entidad: el cliente niega con la cabeza durante {@link #HEAD_SHAKE_TICKS}. */
    private static final byte EVENT_SHAKE_HEAD = 60;
    private static final int HEAD_SHAKE_TICKS = 40;
    private int headShake;

    /** Ticks que le quedan de negar con la cabeza (solo en el cliente; lo lee el modelo). */
    public int headShakeTicks() { return headShake; }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_SHAKE_HEAD) headShake = HEAD_SHAKE_TICKS;
        else super.handleEntityEvent(id);
    }

    /** Brillos verdes de vainilla (aldeano contento) al conseguir oficio y al subir de nivel. */
    private void jobSparkles() {
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                    this.getX(), this.getY() + 1.1, this.getZ(), 14, 0.4, 0.5, 0.4, 0.0);
        }
    }

    // ── Rutina (2026-12-21) ──────────────────────────────────────────────────────────────────────────────────
    // Namek no tiene noche, así que el reloj es el tiempo de juego en ciclos de 5 minutos: TRABAJO (va a su bloque y trabaja),
    // REUNIÓN (la aldea entera al altar de la plaza, a rezar a la esfera) y LIBRE (pasea por la aldea, siempre dentro de su radio).
    private static final int ROUTINE_CYCLE = 6000, WORK_END = 2500, GATHER_END = 3500, VILLAGE_RADIUS = 64;

    private enum Phase { WORK, GATHER, FREE }

    private Phase phase() {
        long t = this.level().getGameTime() % ROUTINE_CYCLE;
        return t < WORK_END ? Phase.WORK : t < GATHER_END ? Phase.GATHER : Phase.FREE;
    }

    /** El altar de la plaza ({@link VillageCenter}). Se guarda: sin su esfera ya no saldría en la búsqueda. */
    private @Nullable BlockPos meetingPoint;
    private int meetSearchCooldown = 3;

    /** Una vez por segundo: comprueba su punto de reunión y, si no lo tiene, lo busca (con espera larga si no hay). */
    private void meetingTick() {
        if (meetingPoint != null && !VillageCenter.stands(this.level(), meetingPoint)) {
            meetingPoint = null;
            this.restrictTo(BlockPos.ZERO, -1);
        }
        if (meetingPoint != null) {
            if (this.level() instanceof ServerLevel server) NamekVillages.register(server, meetingPoint);
            if (!this.hasRestriction()) this.restrictTo(meetingPoint, VILLAGE_RADIUS);   // recién cargado: el radio no se guarda
            return;
        }
        if (--meetSearchCooldown > 0) return;
        BlockPos found = VillageCenter.find(this.level(), this.blockPosition());
        if (found == null) { meetSearchCooldown = 60; return; }
        meetingPoint = found;
        this.restrictTo(found, VILLAGE_RADIUS);
    }

    void jobSparklesSmall() {
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                    this.getX(), this.getY() + 1.4, this.getZ(), 5, 0.3, 0.3, 0.3, 0.0);
        }
    }

    private NamekianJob job = NamekianJob.NONE;
    private int jobLevel = 1;
    private int jobXp = 0;
    private @Nullable BlockPos jobSite;
    /** Segundos hasta la próxima búsqueda ({@link #jobTick} corre una vez por segundo, no cada tick). */
    private int searchCooldown = 2;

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
        builder.define(DATA_PRAYING, false);
        builder.define(DATA_WORKING, false);
        builder.define(DATA_BUBBLE, ItemStack.EMPTY);
        builder.define(DATA_GIVING, false);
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
            jobSparkles();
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
        meetingTick();
        if (jobSite != null) {
            if (!isJobBlock(job, jobSite)) {
                jobSite = null;
                // Sin XP no hay nada que conservar: vuelve a no tener oficio (con XP lo mantiene y busca otro bloque igual).
                if (jobXp == 0) { setJob(NamekianJob.NONE); jobLevel = 1; rebuildOffers(); }
            }
            return;
        }
        if (--searchCooldown > 0) return;
        searchCooldown = 3 + this.random.nextInt(3);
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
        jobSparkles();
    }


    // ── Inventario del granjero (2026-12-27) ─────────────────────────────────────────────────────────────────
    // Como el de vainilla: recoge del suelo semillas, cosecha y harina de hueso, planta con lo que lleva, abona y echa al
    // compostador las semillas que le sobran. Se guarda con él y, también como en vainilla, no lo suelta al morir. Lo que NO imita
    // es hacer pan ni repartir comida: un namekiano vive de agua.

    /** Semillas de cada clase que se queda para plantar antes de compostar, y cuántas echa por visita. */
    private static final int SEEDS_KEPT = 10, SEEDS_PER_VISIT = 20;

    private static @Nullable net.minecraft.world.level.block.CropBlock cropOf(ItemStack stack) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem bi
                && bi.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop ? crop : null;
    }

    /** Lo que da y lo que planta un cultivo, por el tag común de cosechas además de las semillas: vale para cultivos de otros mods. */
    private static boolean isFarmGood(ItemStack stack) {
        return cropOf(stack) != null || stack.is(net.minecraft.world.item.Items.BONE_MEAL)
                || stack.is(net.minecraft.tags.ItemTags.VILLAGER_PLANTABLE_SEEDS) || stack.is(net.neoforged.neoforge.common.Tags.Items.CROPS)
                || stack.is(ModItems.NAMEKIAN_HERB.get());
    }

    @Override
    public boolean canPickUpLoot() { return this.job == NamekianJob.FARMER && !this.isBaby(); }

    @Override
    public boolean wantsToPickUp(@NotNull ItemStack stack) {
        return canPickUpLoot() && isFarmGood(stack) && this.getInventory().canAddItem(stack);
    }

    @Override
    protected void pickUpItem(@NotNull net.minecraft.world.entity.item.ItemEntity item) {
        net.minecraft.world.entity.npc.InventoryCarrier.pickUpItem(this, this, item);
    }

    /** Una semilla suya que pueda crecer ahí ({@code preferred} primero), o vacío. */
    private ItemStack seedFor(BlockPos pos, @Nullable net.minecraft.world.level.block.Block preferred) {
        ItemStack any = ItemStack.EMPTY;
        for (int i = 0; i < this.getInventory().getContainerSize(); i++) {
            ItemStack stack = this.getInventory().getItem(i);
            var crop = cropOf(stack);
            if (crop == null || !crop.defaultBlockState().canSurvive(this.level(), pos)) continue;
            if (crop == preferred) return stack;
            if (any.isEmpty()) any = stack;
        }
        return any;
    }

    private boolean hasSeeds() {
        for (int i = 0; i < this.getInventory().getContainerSize(); i++) if (cropOf(this.getInventory().getItem(i)) != null) return true;
        return false;
    }

    /** Echa al compostador las semillas de más; lleno, saca la harina de hueso, que recoge del suelo. @return si hizo algo */
    boolean compost(BlockPos site) {
        if (!(this.level() instanceof ServerLevel level)) return false;
        var state = level.getBlockState(site);
        if (!state.is(net.minecraft.world.level.block.Blocks.COMPOSTER)) return false;
        if (state.getValue(net.minecraft.world.level.block.ComposterBlock.LEVEL) == 8) {
            net.minecraft.world.level.block.ComposterBlock.extractProduce(this, state, level, site);
            return true;
        }
        int budget = SEEDS_PER_VISIT;
        boolean fed = false;
        for (int i = this.getInventory().getContainerSize() - 1; i >= 0 && budget > 0; i--) {
            ItemStack stack = this.getInventory().getItem(i);
            if (cropOf(stack) == null) continue;
            int spare = Math.min(budget, stack.getCount() - SEEDS_KEPT);
            for (int n = 0; n < spare; n++) {
                var next = net.minecraft.world.level.block.ComposterBlock.insertItem(this, level.getBlockState(site), level, stack, site);
                budget--;
                fed = true;
                if (next.getValue(net.minecraft.world.level.block.ComposterBlock.LEVEL) >= 7) return true;
            }
        }
        if (fed) level.levelEvent(1500, site, 1);
        return fed;
    }

    /**
     * El granjero trabaja los cultivos de la aldea: cosecha lo maduro, planta en la tierra de cultivo vacía y abona lo que crece.
     * Respeta la regla de griefing de mobs.
     */
    static class TendCropsGoal extends Goal {
        /** Un bloque: lo que suelta la cosecha tiene que quedarle a mano para recogerlo. */
        private static final double REACH_SQR = 2.0;
        private static final int WORK_TICKS = 14;
        private final NamekianEntity mob;
        private @Nullable BlockPos target;
        private int giveUp, cooldown, working;

        TendCropsGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (mob.job != NamekianJob.FARMER || mob.isTrading() || mob.isBaby() || mob.phase() == Phase.GATHER) return false;
            if (--cooldown > 0) return false;
            if (!mob.level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) return false;
            target = nearest(10, 3);
            // Mientras quede faena sigue con la siguiente mata; si no, vuelve a mirar en un par de segundos.
            cooldown = target != null ? 5 : 40 + mob.getRandom().nextInt(40);
            return target != null;
        }

        private @Nullable BlockPos nearest(int radius, int height) {
            BlockPos origin = mob.blockPosition();
            boolean seeds = mob.hasSeeds(), meal = mob.getInventory().hasAnyMatching(s -> s.is(net.minecraft.world.item.Items.BONE_MEAL));
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, -height, -radius), origin.offset(radius, height, radius))) {
                double d = pos.distSqr(origin);
                if (d < bestDist && hasWork(pos, seeds, meal)) { best = pos.immutable(); bestDist = d; }
            }
            return best;
        }

        private boolean hasWork(BlockPos pos, boolean seeds, boolean meal) {
            var st = mob.level().getBlockState(pos);
            if (st.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop) return meal || crop.isMaxAge(st);
            return seeds && st.isAir() && mob.level().getBlockState(pos.below()).getBlock() instanceof net.minecraft.world.level.block.FarmBlock
                    && !mob.seedFor(pos, null).isEmpty();
        }

        @Override
        public void start() { giveUp = 300; working = 0; }

        @Override
        public boolean canContinueToUse() { return target != null && giveUp > 0 && !mob.isTrading(); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            giveUp--;
            BlockPos t = target;
            if (t == null) return;
            mob.getLookControl().setLookAt(t.getX() + 0.5, t.getY() + 0.2, t.getZ() + 0.5);
            if (mob.distanceToSqr(t.getX() + 0.5, mob.getY(), t.getZ() + 0.5) > REACH_SQR) {
                mob.setWorking(false);
                if (giveUp % 10 == 0 || mob.getNavigation().isDone()) mob.getNavigation().moveTo(t.getX() + 0.5, t.getY(), t.getZ() + 0.5, 0, 0.6D);
                return;
            }
            mob.getNavigation().stop();
            mob.setWorking(true);
            if (++working < WORK_TICKS) return;
            work(t);
            target = null;
        }

        private void work(BlockPos t) {
            Level level = mob.level();
            var st = level.getBlockState(t);
            net.minecraft.world.level.block.Block harvested = null;
            if (st.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop) {
                if (!crop.isMaxAge(st)) {
                    for (int i = 0; i < mob.getInventory().getContainerSize(); i++) {
                        ItemStack stack = mob.getInventory().getItem(i);
                        if (!stack.is(net.minecraft.world.item.Items.BONE_MEAL)) continue;
                        if (net.minecraft.world.item.BoneMealItem.growCrop(stack, level, t)) level.levelEvent(1505, t, 15);
                        return;
                    }
                    return;
                }
                level.destroyBlock(t, true, mob);
                harvested = crop;
            }
            if (!level.getBlockState(t).isAir()) return;
            ItemStack seed = mob.seedFor(t, harvested);
            var crop = cropOf(seed);
            if (crop == null) return;   // aún sin semillas: recoge las que acaban de caer y planta en la siguiente pasada
            level.setBlockAndUpdate(t, crop.defaultBlockState());
            level.playSound(null, t, SoundEvents.CROP_PLANTED, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 1f);
            seed.shrink(1);
        }

        @Override
        public void stop() { target = null; mob.setWorking(false); mob.getNavigation().stop(); }
    }

    /**
     * Va a por la cosecha y las semillas caídas cerca, como el aldeano de vainilla. Sin esto solo recogía lo que le quedaba pegado: el
     * trigo salta a veces a dos bloques y ahí se perdía (15 % de las cosechas, medido el 2026-12-29).
     */
    private static class CollectHarvestGoal extends Goal {
        private static final double RADIUS = 4.0;
        private final NamekianEntity mob;
        private @Nullable net.minecraft.world.entity.item.ItemEntity target;
        private int giveUp;
        private long nextLook;

        CollectHarvestGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!mob.canPickUpLoot() || mob.isTrading() || mob.phase() == Phase.GATHER || mob.level().getGameTime() < nextLook) return false;
            nextLook = mob.level().getGameTime() + 10;
            // La misma regla que decide si un mob puede recoger del suelo: sin ella iría en balde.
            if (!mob.level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) return false;
            target = mob.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, mob.getBoundingBox().inflate(RADIUS, 2.0, RADIUS),
                            i -> i.isAlive() && i.onGround() && mob.wantsToPickUp(i.getItem()))
                    .stream().min(java.util.Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            return target != null;
        }

        @Override
        public void start() { giveUp = 80; }

        @Override
        public boolean canContinueToUse() {
            return target != null && target.isAlive() && giveUp > 0 && !mob.isTrading() && mob.wantsToPickUp(target.getItem());
        }

        @Override
        public void tick() {
            if (target == null) return;
            mob.getLookControl().setLookAt(target);
            // Con destino exacto (0): moveTo(entidad) se conforma con quedar a un bloque, y desde ahí no lo alcanza.
            if (giveUp-- % 10 == 0) mob.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), 0, 0.6D);
        }

        @Override
        public void stop() {
            // No llegó (al otro lado de una valla): que siga con lo suyo un rato antes de volver a intentarlo.
            if (giveUp <= 0) nextLook = mob.level().getGameTime() + 200;
            target = null;
            mob.getNavigation().stop();
        }
    }

    /**
     * Un jugador de alineamiento BUENO que se acerca recibe un saludo: el namekiano se vuelve hacia él, levanta la mano, dice algo
     * y salen brillos de aldeano contento. Una vez cada 30 segundos por habitante, para que una aldea no sea un coro.
     */
    private static class GreetGoodPlayerGoal extends Goal {
        private static final int COOLDOWN = 600, DURATION = 50;
        private final NamekianEntity mob;
        private @Nullable Player target;
        private int ticks;
        private long nextGreet;

        GreetGoodPlayerGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(java.util.EnumSet.of(Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (mob.isTrading() || mob.isBaby() || mob.level().getGameTime() < nextGreet) return false;
            Player p = mob.level().getNearestPlayer(mob, 6.0);
            if (p == null || p.isSpectator() || p.isCreative() || !AlignmentFearGoals.isGoodPlayer(p) || AlignmentFearGoals.isNamekEnemy(p)) return false;
            target = p;
            return true;
        }

        @Override
        public void start() {
            ticks = DURATION;
            nextGreet = mob.level().getGameTime() + COOLDOWN;
            mob.playSound(ModSounds.NAMEKIAN_YES.get(), 0.9F, mob.getVoicePitch());
            mob.jobSparklesSmall();
        }

        @Override
        public boolean canContinueToUse() { return target != null && target.isAlive() && ticks > 0 && !mob.isTrading(); }

        @Override
        public void tick() {
            ticks--;
            if (target != null) mob.getLookControl().setLookAt(target, 30F, 30F);
            if (ticks == DURATION - 8) mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        }

        @Override
        public void stop() { target = null; }
    }

    /** Sonido del oficio (los de vainilla) y partículas sobre su bloque; el granjero, además, composta de verdad. */
    private void workEffects(BlockPos site) {
        if (!(this.level() instanceof ServerLevel sl)) return;
        if (this.job == NamekianJob.FARMER) compost(site);
        SoundEvent sound = switch (this.job) {
            case FARMER -> SoundEvents.VILLAGER_WORK_FARMER;
            case BUILDER -> SoundEvents.VILLAGER_WORK_MASON;
            case MINER -> SoundEvents.VILLAGER_WORK_WEAPONSMITH;
            case SAGE -> SoundEvents.VILLAGER_WORK_LIBRARIAN;
            case NONE -> null;
        };
        if (sound != null) this.playSound(sound, 0.7F, 1.0F);
        net.minecraft.core.particles.ParticleOptions dust = switch (this.job) {
            case BUILDER -> new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
                    com.hmc.zenkai.registry.ModBlocks.NAMEKIAN_STONE.get().defaultBlockState());
            case MINER -> net.minecraft.core.particles.ParticleTypes.CRIT;
            case SAGE -> net.minecraft.core.particles.ParticleTypes.ENCHANT;
            default -> net.minecraft.core.particles.ParticleTypes.COMPOSTER;
        };
        sl.sendParticles(dust, site.getX() + 0.5, site.getY() + 1.05, site.getZ() + 0.5, 8, 0.2, 0.1, 0.2, 0.05);
    }

    /** En la fase de TRABAJO va a su bloque de oficio y se queda a su lado, mirándolo y trabajando con la mano. */
    private static class WorkAtSiteGoal extends Goal {
        private final NamekianEntity mob;
        private int giveUp, worked;
        /** Hasta cuándo descansa: trabaja a ratos y el resto sale a pasear, o la aldea se ve vacía. */
        private long nextWork;

        WorkAtSiteGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return mob.job != NamekianJob.NONE && mob.jobSite != null && !mob.isTrading() && !mob.isBaby()
                    && mob.phase() == Phase.WORK && mob.level().getGameTime() >= nextWork
                    && mob.getRandom().nextInt(20) == 0;
        }

        @Override
        public void start() { giveUp = 200 + mob.getRandom().nextInt(100); }

        @Override
        public boolean canContinueToUse() {
            return mob.jobSite != null && !mob.isTrading() && mob.phase() == Phase.WORK && giveUp > 0;
        }

        @Override
        public void tick() {
            giveUp--;
            BlockPos site = mob.jobSite;
            if (site == null) return;
            if (site.distSqr(mob.blockPosition()) > 6) {
                mob.setWorking(false);
                mob.getNavigation().moveTo(site.getX() + 0.5, site.getY(), site.getZ() + 0.5, 0.6D);
            } else {
                mob.getNavigation().stop();
                mob.getLookControl().setLookAt(site.getX() + 0.5, site.getY() + 0.5, site.getZ() + 0.5);
                mob.setWorking(true);
                if (++worked % 50 == 0) mob.workEffects(site);
            }
        }

        @Override
        public void stop() {
            mob.setWorking(false);
            mob.getNavigation().stop();
            nextWork = mob.level().getGameTime() + 400 + mob.getRandom().nextInt(300);
        }
    }

    /** En la fase de REUNIÓN cada uno va al altar de la plaza, se colocan en corro mirando a la esfera y rezan. */
    private static class GatherGoal extends Goal {
        private final NamekianEntity mob;
        private @Nullable BlockPos spot;

        GatherGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return mob.meetingPoint != null && !mob.isTrading() && !mob.isBaby() && mob.phase() == Phase.GATHER;
        }

        @Override
        public void start() {
            BlockPos c = mob.meetingPoint;
            spot = null;
            for (int i = 0; c != null && spot == null && i < 12; i++) {
                double a = mob.getRandom().nextDouble() * Math.PI * 2, r = 3.6 + mob.getRandom().nextDouble() * 1.8;
                spot = floorAt(BlockPos.containing(c.getX() + 0.5 + Math.cos(a) * r, c.getY(), c.getZ() + 0.5 + Math.sin(a) * r));
            }
        }

        /** El suelo de la plaza en esa columna (la esfera está en alto, sobre su pilar), o null si ahí no se cabe de pie. */
        private @Nullable BlockPos floorAt(BlockPos p) {
            Level level = mob.level();
            for (int i = 0; i < 5; i++, p = p.below()) {
                if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return null;   // cuerno, lámpara o grada
                if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) return p;
            }
            return null;
        }

        @Override
        public boolean canContinueToUse() { return canUse(); }

        @Override
        public void tick() {
            BlockPos t = spot, c = mob.meetingPoint;
            if (t == null || c == null) return;
            if (t.distSqr(mob.blockPosition()) > 4) {
                mob.setPraying(false);
                mob.getNavigation().moveTo(t.getX() + 0.5, t.getY(), t.getZ() + 0.5, 0.7D);
                return;
            }
            mob.getNavigation().stop();
            mob.setPraying(VillageCenter.isHallowed(mob.level(), c));
            mob.getLookControl().setLookAt(c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5);
            if (mob.getRandom().nextInt(160) == 0) mob.playSound(ModSounds.NAMEKIAN_AMBIENT.get(), 0.7F, mob.getVoicePitch());
        }

        @Override
        public void stop() { mob.setPraying(false); mob.getNavigation().stop(); spot = null; }
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("NamekJob", job.id());
        tag.putInt("NamekJobLevel", jobLevel);
        tag.putInt("NamekJobXp", jobXp);
        tag.putInt("NamekRestock", restockTimer);
        if (jobSite != null) tag.putLong("NamekJobSite", jobSite.asLong());
        if (meetingPoint != null) tag.putLong("NamekMeeting", meetingPoint.asLong());
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setJob(NamekianJob.byId(tag.getString("NamekJob")));
        jobLevel = Math.max(1, Math.min(5, tag.getInt("NamekJobLevel")));
        jobXp = tag.getInt("NamekJobXp");
        restockTimer = tag.getInt("NamekRestock");
        jobSite = tag.contains("NamekJobSite") ? BlockPos.of(tag.getLong("NamekJobSite")) : null;
        meetingPoint = tag.contains("NamekMeeting") ? BlockPos.of(tag.getLong("NamekMeeting")) : null;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return AbstractVillager.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                // El radio de las rutas sale de este atributo: con los 16 por defecto no llegaban a la plaza ni a su bloque.
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    public @Nullable AgeableMob getBreedOffspring(@NotNull ServerLevel serverLevel, @NotNull AgeableMob ageableMob) {
        return null;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(ZenkaiCommonAnimations.genericWalkIdleController(this));
        // Respuesta del donante en la Fusión namekiana (NamekFusion la lanza y la corta).
        controllers.add(new software.bernie.geckolib.animation.AnimationController<>(this, "Fusion", 4,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("fusion_receive",
                        software.bernie.geckolib.animation.RawAnimation.begin().thenPlayAndHold("zenkai.fusion_receive")));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    /** 20 minutos de juego. En Namek el tiempo está fijo a mediodía y no se puede dormir,
     *  así que el ciclo de vainilla (dormir para renovar) no sirve. */
    private static final int RESTOCK_INTERVAL = 24000;

    private int restockTimer = 0;

    @Override
    public void tick() {
        super.tick();
        if (headShake > 0) headShake--;
        if (!this.level().isClientSide() && this.tickCount % 20 == 0) jobTick();
        if (!this.level().isClientSide() && ++restockTimer >= RESTOCK_INTERVAL) {
            restockTimer = 0;
            this.getOffers().forEach(MerchantOffer::resetUses);
        }
    }

    // ========================== Refugio ==========================

    /** Con un peligro cerca (o recién golpeado) corre a ponerse bajo techo y se queda hasta que pasa. */
    private static class ShelterGoal extends Goal {
        private static final double ALERT_RADIUS = 14.0;
        private static final int SEARCH = 14, TRIES = 80;

        private final NamekianEntity mob;
        private @Nullable BlockPos shelter;
        private int calm;

        ShelterGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(java.util.EnumSet.of(Flag.MOVE));
        }

        private boolean inDanger() {
            var attacker = mob.getLastHurtByMob();
            if (attacker != null && attacker.isAlive()) return true;
            return !mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(ALERT_RADIUS, 5.0, ALERT_RADIUS),
                    e -> e.isAlive() && isThreat(e)).isEmpty();
        }

        @Override
        public boolean canUse() {
            if (mob.tickCount % 10 != 0 || mob.isTrading() || !inDanger()) return false;
            shelter = findShelter(mob);
            return shelter != null;
        }

        @Override
        public boolean canContinueToUse() { return shelter != null && calm < 100; }

        @Override
        public void start() {
            calm = 0;
            go();
        }

        private void go() { mob.getNavigation().moveTo(shelter.getX() + 0.5, shelter.getY(), shelter.getZ() + 0.5, 1.25D); }

        @Override
        public void tick() {
            if (shelter == null) return;
            calm = inDanger() ? 0 : calm + 1;
            if (mob.getNavigation().isDone() && !mob.blockPosition().closerThan(shelter, 1.5)) go();
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void stop() {
            shelter = null;
            mob.getNavigation().stop();
        }
    }

    /** El sitio a cubierto y pisable más cercano de entre varios al azar, o null. */
    public static @Nullable BlockPos findShelter(NamekianEntity mob) {
        var level = mob.level();
        BlockPos from = mob.blockPosition(), best = null;
        var random = mob.getRandom();
        for (int i = 0; i < ShelterGoal.TRIES; i++) {
            BlockPos p = from.offset(random.nextInt(2 * ShelterGoal.SEARCH + 1) - ShelterGoal.SEARCH,
                    random.nextInt(5) - 2, random.nextInt(2 * ShelterGoal.SEARCH + 1) - ShelterGoal.SEARCH);
            if (best != null && p.distSqr(from) >= best.distSqr(from)) continue;
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                    || !level.getBlockState(p.below()).blocksMotion() || level.canSeeSky(p)) continue;
            // Techo de verdad cerca: ni el fondo de una cueva lejana ni la sombra de una copa a 30 bloques.
            boolean roofed = false;
            for (int up = 2; up <= 8 && !roofed; up++) roofed = level.getBlockState(p.above(up)).blocksMotion();
            if (roofed) best = p;
        }
        return best;
    }

    // ========================== Pesca ==========================

    /** El ki y los golpes de sus propios guerreros no les hacen nada (un estallido en plena aldea los mataba). */
    @Override
    public boolean isInvulnerableTo(net.minecraft.world.damagesource.@NotNull DamageSource source) {
        return source.getEntity() instanceof NamekianWarriorEntity || super.isInvulnerableTo(source);
    }

    /** Cuándo puede volver a pescar, en tiempo de juego (0 = sin sortear todavía). */
    private long nextFishing;

    /** Que vaya a pescar en cuanto pueda (pruebas). */
    public void fishNow() { nextFishing = 1; }

    /** Apunta en las ofertas el pescado recién sacado: cristal por pescado cocinado. Una sola oferta, que se repone como las demás. */
    public void offerCatch() {
        var offers = this.getOffers();
        if (offers.stream().anyMatch(o -> o.getResult().is(net.minecraft.world.item.Items.COOKED_COD))) return;
        offers.add(new MerchantOffer(new net.minecraft.world.item.trading.ItemCost(com.hmc.zenkai.registry.ModItems.NAMEK_CRYSTAL.get(), 1),
                new ItemStack(net.minecraft.world.item.Items.COOKED_COD, 4), 4, 1, 0.05F));
    }

    /** Sin oficio y de día, se acerca a la orilla (el estanque de la aldea), pesca un rato y guarda lo que saca para cambiarlo. */
    private static class FishingGoal extends Goal {
        private static final int SEARCH = 12, WAIT_MIN = 200, WAIT_SPREAD = 200;
        private final NamekianEntity mob;
        private @Nullable BlockPos water, shore;
        private int fishing, walking;

        FishingGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            // Por tiempo de juego: contando llamadas, la espera se alargaba varios minutos con otras metas en marcha.
            long now = mob.level().getGameTime();
            if (mob.nextFishing == 0) mob.nextFishing = now + 100 + mob.getRandom().nextInt(300);
            if (now < mob.nextFishing || mob.isBaby() || mob.isTrading() || mob.job != NamekianJob.NONE || !mob.level().isDay()) return false;
            mob.nextFishing = now + 200;
            return findSpot();
        }

        private boolean findSpot() {
            var level = mob.level();
            for (BlockPos p : BlockPos.withinManhattan(mob.blockPosition(), SEARCH, 3, SEARCH)) {
                if (!level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER) || !level.getBlockState(p.above()).isAir()) continue;
                for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    BlockPos stand = p.relative(side).above();
                    if (level.getBlockState(stand.below()).blocksMotion() && level.getBlockState(stand).getCollisionShape(level, stand).isEmpty()) {
                        water = p.immutable();
                        shore = stand.immutable();
                        return true;
                    }
                }
            }
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            return shore != null && walking < 400 && fishing >= 0 && !mob.isTrading() && mob.getLastHurtByMob() == null;
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() {
            walking = 0;
            fishing = 0;
            mob.getNavigation().moveTo(shore.getX() + 0.5, shore.getY(), shore.getZ() + 0.5, 0.9D);
        }

        @Override
        public void tick() {
            if (shore == null) return;
            mob.getLookControl().setLookAt(water.getX() + 0.5, water.getY() + 0.5, water.getZ() + 0.5);
            if (fishing == 0) {
                if (mob.blockPosition().closerThan(shore, 1.5)) {
                    mob.getNavigation().stop();
                    mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.FISHING_ROD));
                    mob.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0.0F);
                    mob.playSound(SoundEvents.FISHING_BOBBER_THROW, 0.6F, 1.0F);
                    fishing = WAIT_MIN + mob.getRandom().nextInt(WAIT_SPREAD);
                } else if (++walking % 20 == 0) {
                    mob.getNavigation().moveTo(shore.getX() + 0.5, shore.getY(), shore.getZ() + 0.5, 0.9D);
                }
            } else if (--fishing == 0) {
                if (mob.level() instanceof net.minecraft.server.level.ServerLevel server) {
                    server.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, water.getX() + 0.5, water.getY() + 1.0,
                            water.getZ() + 0.5, 12, 0.2, 0.05, 0.2, 0.1);
                }
                mob.playSound(SoundEvents.FISHING_BOBBER_RETRIEVE, 0.8F, 1.0F);
                mob.offerCatch();
                fishing = -1;
            }
        }

        @Override
        public void stop() {
            if (mob.getMainHandItem().is(net.minecraft.world.item.Items.FISHING_ROD)) {
                mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            }
            mob.getNavigation().stop();
            shore = null;
            mob.nextFishing = mob.level().getGameTime() + 1200 + mob.getRandom().nextInt(1200);
        }
    }
}
