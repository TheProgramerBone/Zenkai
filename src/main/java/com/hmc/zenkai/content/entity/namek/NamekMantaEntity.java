package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.block.namek.NamekMantaEggBlock;
import com.hmc.zenkai.content.entity.HitboxPart;
import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.content.entity.misc.GuestCarrier;
import com.hmc.zenkai.content.entity.misc.KintounPassengers;
import com.hmc.zenkai.feature.combat.InCombatState;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.network.vehicle.VerticalControlVehicle;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Manta de Namek: montura voladora y buceadora para dos, sin Ki ni alineamiento. Su papel propio es el descanso en vuelo
 * (curarse y recuperar montado, fuera de combate, mientras esté alimentada) y bucear con los jinetes respirando.
 * <p>
 * Se doma con el vínculo de antenas: agachado cerca y con pez namek crudo, varias visitas. Modelo y clips:
 * {@code tools/gen_namek_manta.py}.
 */
public class NamekMantaEntity extends Animal implements GeoEntity, VerticalControlVehicle, OwnableEntity, GuestCarrier {
    private static final EntityDataAccessor<Integer> DATA_VARIANT =
            SynchedEntityData.defineId(NamekMantaEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(NamekMantaEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> DATA_BAGS =
            SynchedEntityData.defineId(NamekMantaEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_POSTURE =
            SynchedEntityData.defineId(NamekMantaEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_STAMINA =
            SynchedEntityData.defineId(NamekMantaEntity.class, EntityDataSerializers.FLOAT);

    public static final int PERCHED = 0, GLIDING = 1, FLAPPING = 2, DIVING = 3, SWIMMING = 4;
    public static final float BABY_SCALE = 0.35F;

    /** Visitas de antenas para que sea tuya, y lo que hay que esperar entre una y otra. */
    public static final int BOND_NEEDED = 4;
    private static final int BOND_COOLDOWN = 600;
    private static final int TOUCH_TICKS = 40, TOUCH_EAT_TICK = 20;

    /** Aliento para aletear (0-100): lo que gasta por tick y lo que recupera planeando y posada. */
    public static final float FLAP_COST = 0.8F, GLIDE_REGEN = 0.1F, PERCH_REGEN = 1.0F;
    /** Bloques por tick: crucero (20 b/s), tope en picado, buceo y ascenso al aletear. */
    private static final double CRUISE = 1.0, DIVE_MAX = 1.4, SWIM = 0.7, FLAP_CLIMB = 0.4;
    private static final double SINK_MOVING = -0.05, SINK_IDLE = -0.12;

    /** Ticks de descanso que da una comida (solo se gastan con alguien montado) y lo que recupera por segundo, en %. */
    public static final int REST_PER_MEAL = 12000;
    public static final double REST_BODY = 2.0, REST_STAMINA = 3.0, REST_KI = 2.0;
    /** Entre un cepillado y el siguiente. */
    private static final int BRUSH_COOLDOWN = 6000;
    /** Lo que se mantiene una postura antes de poder cambiar de clip: sin esto el aleteo y el planeo se alternaban a saltos. */
    private static final int POSTURE_HOLD = 12;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation GLIDE = RawAnimation.begin().thenLoop("move.glide");
    private static final RawAnimation FLY = RawAnimation.begin().thenLoop("move.fly");
    private static final RawAnimation DIVE = RawAnimation.begin().thenLoop("move.dive");
    private static final RawAnimation SWIM_ANIM = RawAnimation.begin().thenLoop("move.swim");
    private static final RawAnimation RIDDEN = RawAnimation.begin().thenLoop("misc.ridden");
    private static final RawAnimation EAT = RawAnimation.begin().thenPlay("misc.eat");
    private static final RawAnimation TOUCH = RawAnimation.begin().thenPlay("misc.touch");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final SimpleContainer bags = new SimpleContainer(27);

    private boolean inputUp;
    private boolean following;
    private int rest, brushCooldown;
    private int postureTicks, groundTicks;
    private double climbRate;
    /** Inclinación del cuerpo suavizada, solo cliente (la usa el renderer). */
    public float bodyPitch, bodyPitchO;
    /** Altura del tick anterior: con jinete el servidor la mueve el paquete del vehículo, entre tick y tick. */
    private double lastY;

    private @Nullable UUID bondPlayer;
    private int bond, bondCooldown, touchTicks;

    private @Nullable Vec3 target;
    private @Nullable Vec3 home;
    private int wanderTicks, perchTicks, fleeTicks;
    private final Map<UUID, Long> dismountTaps = new HashMap<>();

    private final HitboxPart<?>[] parts = {
            new HitboxPart<NamekMantaEntity>(this, 1.0F, 0.6F, 1.3F, 0.15F),
            new HitboxPart<NamekMantaEntity>(this, 1.0F, 0.5F, -1.4F, 0.2F)
    };

    public NamekMantaEntity(EntityType<? extends NamekMantaEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        // Ids seguidos para el animal y sus partes: el cliente los deduce del suyo (ver setId), como el dragón del End.
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts == null) return;
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() { return true; }

    @Override
    public net.neoforged.neoforge.entity.PartEntity<?> @NotNull [] getParts() { return parts; }

    public static AttributeSupplier.Builder createAttributes() {
        return Animal.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.3D);
    }

    /** Regla de spawn: a cielo abierto, sobre tierra o mar; en caliente, sin pasar de una manada a la vista. */
    public static boolean checkSpawnRules(EntityType<NamekMantaEntity> type, LevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        if (reason != MobSpawnType.NATURAL && reason != MobSpawnType.CHUNK_GENERATION) return true;
        if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY()) return false;
        return reason == MobSpawnType.CHUNK_GENERATION
                || level.getEntitiesOfClass(NamekMantaEntity.class, new AABB(pos).inflate(128)).size() < 3;
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, net.minecraft.world.@NotNull DifficultyInstance difficulty,
                                                  @NotNull MobSpawnType reason, @Nullable SpawnGroupData data) {
        setVariant(NamekMantaVariant.random(random));
        if (data == null) data = new AgeableMob.AgeableMobGroupData(false);
        return super.finalizeSpawn(level, difficulty, reason, data);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_VARIANT, 0);
        builder.define(DATA_OWNER, Optional.empty());
        builder.define(DATA_BAGS, false);
        builder.define(DATA_POSTURE, GLIDING);
        builder.define(DATA_STAMINA, 100F);
    }

    public NamekMantaVariant getVariant() { return NamekMantaVariant.byId(entityData.get(DATA_VARIANT)); }
    public void setVariant(NamekMantaVariant v) { entityData.set(DATA_VARIANT, v.ordinal()); }
    @Override
    public @Nullable UUID getOwnerUUID() { return entityData.get(DATA_OWNER).orElse(null); }
    public void setOwner(@Nullable UUID id) { entityData.set(DATA_OWNER, Optional.ofNullable(id)); }
    public boolean isOwnedBy(Player p) { return p.getUUID().equals(getOwnerUUID()); }
    public boolean hasBags() { return entityData.get(DATA_BAGS); }
    public int posture() { return entityData.get(DATA_POSTURE); }
    public float stamina() { return entityData.get(DATA_STAMINA); }
    public int bond() { return bond; }
    public int restTicks() { return rest; }
    public boolean isFollowing() { return following; }
    public SimpleContainer bags() { return bags; }

    @Override
    public float getAgeScale() { return isBaby() ? BABY_SCALE : 1.0F; }

    @Override
    protected void registerGoals() {}

    @Override
    public void setVerticalInput(boolean up, boolean down) { this.inputUp = up; }

    // ───────────────────────────── interacción

    @Override
    protected int getBaseExperienceReward() { return 5; }

    @Override
    public boolean isFood(@NotNull ItemStack stack) { return stack.is(ModItems.NAMEK_FISH.get()); }

    @Override
    public boolean canBeLeashed() { return false; }

    @Override
    public @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        ItemStack stack = player.getItemInHand(hand);
        boolean client = level().isClientSide;
        InteractionResult done = InteractionResult.sidedSuccess(client);

        if (isFood(stack)) {
            if (getOwnerUUID() == null && !isBaby()) {
                if (!client) say(player, "wild_hint");
                return done;
            }
            if (!client) feed(player, stack);
            return done;
        }
        if (!isOwnedBy(player)) {
            // Acompañante: cualquiera se sube detrás del dueño.
            if (stack.isEmpty() && !isBaby() && getControllingPassenger() != null) {
                if (!client) player.startRiding(this);
                return done;
            }
            return InteractionResult.PASS;
        }
        if (stack.is(ModItems.NAMEK_MANTA_SADDLEBAGS.get()) && !hasBags() && !isBaby()) {
            if (!client) {
                entityData.set(DATA_BAGS, true);
                stack.consume(1, player);
                playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1F, 1F);
            }
            return done;
        }
        if (stack.is(Items.SHEARS) && hasBags()) {
            if (!client) {
                dropBags();
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                playSound(SoundEvents.SHEEP_SHEAR, 1F, 1F);
            }
            return done;
        }
        if (stack.is(Items.BRUSH) && !isBaby()) {
            if (!client) brush(player, hand);
            return done;
        }
        // Igual que la nube: con un animal atado, el clic lo sube y devuelve la rienda; con la rienda, baja al mob.
        Mob leashed = !client && hasRoomForMob() ? KintounPassengers.leashedBy(player) : null;
        if (leashed != null) {
            leashed.dropLeash(true, !player.getAbilities().instabuild);
            boardMob(leashed);
            return done;
        }
        if (stack.is(Items.LEAD) && hasMob()) {
            if (!client) unloadMobs(player);
            return done;
        }
        if (stack.is(Items.LEAD)) {
            if (!client) {
                following = !following;
                home = position();
                say(player, following ? "follow" : "stay");
            }
            return done;
        }
        if (stack.isEmpty() && !isBaby()) {
            if (client) return done;
            if (player.isSecondaryUseActive()) {
                if (hasBags()) openBags(player);
                return done;
            }
            player.startRiding(this);
            return done;
        }
        return InteractionResult.PASS;
    }

    /** Comer en la mano de alguien: cura, da descanso, programa la muda y, si ya está sana, la pone en celo. */
    private void feed(Player player, ItemStack stack) {
        if (getOwnerUUID() == null) setOwner(player.getUUID());
        boolean hurt = getHealth() < getMaxHealth();
        stack.consume(1, player);
        triggerAnim("Action", "eat");
        playSound(SoundEvents.DOLPHIN_EAT, 1F, 0.7F);
        rest = REST_PER_MEAL;
        if (isBaby()) {
            ageUp(getSpeedUpSecondsWhenFeeding(-getAge()), true);
            return;
        }
        if (hurt) heal(8F);
        else if (getAge() == 0 && canFallInLove()) setInLove(player);
    }

    /** Cepillarla suelta una o dos escamas; luego hay que esperar. Público para los gametests. */
    public void brush(Player player, InteractionHand hand) {
        if (brushCooldown > 0) {
            say(player, "brush_wait");
            return;
        }
        brushCooldown = BRUSH_COOLDOWN;
        spawnAtLocation(new ItemStack(ModItems.NAMEK_MANTA_SCALE.get(), 1 + random.nextInt(2)));
        player.getItemInHand(hand).hurtAndBreak(16, player, LivingEntity.getSlotForHand(hand));
        playSound(SoundEvents.ARMADILLO_BRUSH, 1F, 0.8F);
    }

    private void say(Player player, String key) {
        player.displayClientMessage(Component.translatable("messages.zenkai.manta." + key), true);
    }

    private void openBags(Player player) {
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x3, id, inv, bags, 3) {
            @Override
            public boolean stillValid(@NotNull Player who) {
                return isAlive() && hasBags() && who.distanceToSqr(NamekMantaEntity.this) < 64;
            }
        }, getDisplayName()));
    }

    private void dropBags() {
        entityData.set(DATA_BAGS, false);
        spawnAtLocation(ModItems.NAMEK_MANTA_SADDLEBAGS.get());
        for (ItemStack s : bags.removeAllItems()) spawnAtLocation(s);
    }

    @Override
    protected void dropEquipment() {
        super.dropEquipment();
        if (hasBags()) dropBags();
    }

    // ───────────────────────────── montura

    @Override
    protected boolean canAddPassenger(@NotNull Entity passenger) {
        // Dos puestos y como mucho un mob: siempre queda sitio para quien pilote.
        return !isBaby() && getPassengers().size() < 2
                && (passenger instanceof Player || (passenger instanceof LivingEntity && !hasMob()));
    }

    private boolean hasMob() {
        return getPassengers().stream().anyMatch(p -> !(p instanceof Player));
    }

    @Override
    public boolean hasRoomForMob() { return isAlive() && !isBaby() && getPassengers().size() < 2 && !hasMob(); }

    @Override
    public boolean acceptsGuestsFrom(Player player) { return isOwnedBy(player); }

    @Override
    public void boardMob(Mob mob) {
        if (hasRoomForMob()) mob.startRiding(this, true);
    }

    /** Baja al mob; en altura no, para que no caiga. */
    @Override
    public void unloadMobs(Player by) {
        if (level().isClientSide) return;
        if (!onGround() && level().noCollision(this, getBoundingBox().expandTowards(0, -2.5, 0))) {
            say(by, "land_first");
            return;
        }
        getPassengers().stream().filter(p -> !(p instanceof Player)).toList().forEach(Entity::stopRiding);
    }

    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        // El dueño pilota aunque se haya subido después que su acompañante.
        for (Entity passenger : getPassengers()) {
            if (passenger instanceof Player p && isOwnedBy(p)) return p;
        }
        return null;
    }

    @Override
    public boolean isControlledByLocalInstance() {
        return getControllingPassenger() instanceof Player p ? p.isLocalPlayer() : !level().isClientSide;
    }

    @Override
    protected @NotNull Vec3 getPassengerAttachmentPoint(@NotNull Entity passenger, @NotNull EntityDimensions dims, float scale) {
        if (passenger instanceof Mob mob) {
            // Atrás. Aldeanos y NPC van sentados como un jugador; los animales, de pie sobre el lomo.
            double y = mob instanceof AbstractVillager || mob instanceof ZenkaiDefaultNPC ? 0.74
                    : 0.7 + mob.getVehicleAttachmentPoint(this).y;
            return new Vec3(0, y, -0.75).yRot(-getYRot() * Mth.DEG_TO_RAD);
        }
        LivingEntity pilot = getControllingPassenger();
        boolean front = pilot == null ? getPassengers().indexOf(passenger) <= 0 || hasMob() : passenger == pilot;
        double forward = front ? 0.45 : -0.35;
        return new Vec3(0, 0.74, forward).yRot(-getYRot() * Mth.DEG_TO_RAD);
    }

    @Override
    public boolean canBeRiddenUnderFluidType(@NotNull FluidType type, @NotNull Entity rider) { return true; }

    @Override
    public boolean canDrownInFluidType(@NotNull FluidType type) {
        return type != NeoForgeMod.WATER_TYPE.value() && super.canDrownInFluidType(type);
    }

    @Override
    public boolean isPushedByFluid() { return false; }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, @NotNull DamageSource source) { return false; }

    @Override
    protected void checkFallDamage(double y, boolean onGround, @NotNull BlockState state, @NotNull BlockPos pos) {}

    /** En altura o bajo el agua hace falta agacharse dos veces seguidas. */
    public boolean allowDismount(Player player) {
        if (!isInWater() && (onGround() || !level().noCollision(this, getBoundingBox().expandTowards(0, -3, 0)))) return true;
        long now = level().getGameTime();
        Long last = dismountTaps.get(player.getUUID());
        if (last != null && now - last <= 12) {
            dismountTaps.remove(player.getUUID());
            return true;
        }
        dismountTaps.put(player.getUUID(), now);
        say(player, "sneak_again");
        return false;
    }

    // ───────────────────────────── vuelo

    @Override
    public void travel(@NotNull Vec3 input) {
        if (!isAlive()) return;
        if (getControllingPassenger() instanceof Player pilot) {
            if (!isControlledByLocalInstance()) return;
            // Gira con peso, no de golpe.
            setYRot(Mth.approachDegrees(getYRot(), pilot.getYRot(), 7F));
            setXRot(Mth.clamp(pilot.getXRot(), -30F, 45F));
            yRotO = getYRot();
            yBodyRot = yHeadRot = getYRot();
            setDeltaMovement(getDeltaMovement().lerp(ridden(pilot), isInWater() ? 0.12 : 0.09));
            hasImpulse = true;
        }
        move(MoverType.SELF, getDeltaMovement());
    }

    private Vec3 ridden(Player pilot) {
        float forward = pilot.zza, strafe = pilot.xxa * 0.5F;
        float pitch = pilot.getXRot() * Mth.DEG_TO_RAD;
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        if (isInWater()) {
            double speed = SWIM * Math.max(forward, forward * 0.3F);
            double flat = Math.cos(pitch) * speed;
            double y = -Math.sin(pitch) * speed + (inputUp ? 0.45 : 0);
            // Con la cabeza fuera del agua, saltar la saca de un brinco.
            if (inputUp && !level().getFluidState(blockPosition().above()).is(FluidTags.WATER)) y = 0.8;
            return new Vec3(strafe * SWIM * cos - flat * sin, y, flat * cos + strafe * SWIM * sin);
        }
        double speed = forward > 0 ? CRUISE : forward < 0 ? 0.1 : 0.35;
        double dive = forward > 0 ? Math.max(0, Math.sin(pitch)) : 0;
        speed = Math.min(DIVE_MAX, speed + dive * 0.6);
        double y = forward > 0 ? SINK_MOVING - dive * speed : SINK_IDLE;
        if (inputUp && stamina() > 0) y = FLAP_CLIMB;
        else if (onGround()) speed = forward > 0 ? 0.25 : 0;
        double flat = speed * (dive > 0 ? Math.cos(pitch) : 1);
        return new Vec3(strafe * cos - flat * sin, y, flat * cos + strafe * sin);
    }

    // ───────────────────────────── tick

    @Override
    public void tick() {
        super.tick();
        for (HitboxPart<?> part : parts) part.follow();
        if (level().isClientSide) {
            tiltBody();
            return;
        }
        if (brushCooldown > 0) brushCooldown--;

        LivingEntity pilot = getControllingPassenger();
        boolean flapping = pilot != null && inputUp && !isInWater() && stamina() > 0;
        float stamina = stamina() + (flapping ? -FLAP_COST : onGround() || isInWater() ? PERCH_REGEN : GLIDE_REGEN);
        entityData.set(DATA_STAMINA, Mth.clamp(stamina, 0F, 100F));
        if (pilot instanceof ServerPlayer sp && tickCount % 5 == 0 && stamina() < 100F) {
            sp.displayClientMessage(Component.translatable("messages.zenkai.manta.stamina",
                    ZenkaiNumbers.percent(stamina() / 100.0)), true);
        }

        updatePosture(pilot != null ? getY() - lastY : getDeltaMovement().y, flapping);
        lastY = getY();

        for (Entity passenger : getPassengers()) {
            passenger.resetFallDistance();
            passenger.setAirSupply(passenger.getMaxAirSupply());
        }
        if (!getPassengers().isEmpty() && rest > 0) {
            rest--;
            if (tickCount % 20 == 0) {
                for (Entity passenger : getPassengers()) if (passenger instanceof ServerPlayer sp) restore(sp);
            }
            if (rest == 0 && pilot instanceof Player p) say(p, "hungry");
        }
    }

    /** La altura llega a saltos (paquetes del vehículo, roces con el suelo): se suaviza y cada postura se sostiene un rato. */
    private void updatePosture(double dy, boolean flapping) {
        climbRate += (dy - climbRate) * 0.25;
        groundTicks = onGround() ? groundTicks + 1 : 0;
        postureTicks++;
        int now = posture();
        int next;
        if (isInWater()) next = SWIMMING;
        else if (flapping) next = FLAPPING;
        else if (groundTicks >= 5) next = PERCHED;
        else if (climbRate > (now == FLAPPING ? 0.04 : 0.15)) next = FLAPPING;
        else if (climbRate < (now == DIVING ? -0.15 : -0.35)) next = DIVING;
        else next = GLIDING;
        if (next == now || (!flapping && next != SWIMMING && postureTicks < POSTURE_HOLD)) return;
        postureTicks = 0;
        entityData.set(DATA_POSTURE, next);
    }

    /** El morro sigue la trayectoria poco a poco, con tope para no volcar a los jinetes. */
    private void tiltBody() {
        bodyPitchO = bodyPitch;
        float target = 0F;
        if (posture() != PERCHED) {
            double dx = getX() - xo, dz = getZ() - zo;
            double flat = Math.sqrt(dx * dx + dz * dz);
            target = Mth.clamp((float) Math.toDegrees(Math.atan2(getY() - yo, Math.max(flat, 0.4))), -18F, 18F);
        }
        bodyPitch += (target - bodyPitch) * 0.12F;
    }

    /** El cuerpo mira siempre hacia donde va: el control de vainilla lo arrastraba con retraso y a tirones. */
    @Override
    protected net.minecraft.world.entity.ai.control.@NotNull BodyRotationControl createBodyControl() {
        return new net.minecraft.world.entity.ai.control.BodyRotationControl(this) {
            @Override
            public void clientTick() {
                yBodyRot = yHeadRot = getYRot();
            }
        };
    }

    @Override
    public float getWalkTargetValue(@NotNull BlockPos pos, net.minecraft.world.level.@NotNull LevelReader level) {
        // La de Animal exige hierba de vainilla o luz, y al generar el chunk no hay ni una: no nacía nadie.
        return 0F;
    }

    /** El descanso en su lomo: fuera de combate, vida, stamina y Ki. */
    public void restore(ServerPlayer sp) {
        if (InCombatState.isInCombat(sp) || !sp.isAlive()) return;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) {
            sp.heal(1F);
            return;
        }
        if (att.getBody() <= 0) return;
        boolean changed = false;
        if (att.getBody() < att.getBodyMax()) {
            att.addBody(percentOf(att.getBodyMax(), REST_BODY));
            changed = true;
        }
        if (att.getStamina() < att.getStaminaMax()) {
            att.addStamina(percentOf(att.getStaminaMax(), REST_STAMINA));
            changed = true;
        }
        if (att.getEnergy() < att.getEnergyMax()) {
            att.addEnergy(percentOf(att.getEnergyMax(), REST_KI));
            changed = true;
        }
        if (changed) PlayerLifeCycle.sync(sp);
    }

    private static int percentOf(int max, double percent) { return Math.max(1, (int) Math.round(max * percent / 100.0)); }

    // ───────────────────────────── vida salvaje

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (bondCooldown > 0) bondCooldown--;
        if (getControllingPassenger() != null) {
            home = position();
            return;
        }
        if (home == null) home = position();
        if (fleeTicks > 0) {
            fleeTicks--;
            steer(target, 0.6);
            return;
        }
        if (touchTicks > 0) {
            tickTouch();
            return;
        }
        if (isInLove() && court()) return;
        if (getOwnerUUID() != null) {
            companion();
        } else if (!approachFish()) {
            wander();
        }
    }

    private @Nullable Player ownerPlayer() {
        UUID id = getOwnerUUID();
        return id == null ? null : level().getPlayerByUUID(id);
    }

    private void companion() {
        Player owner = ownerPlayer();
        if (following && owner != null) {
            double d = distanceTo(owner);
            if (d > 64 && owner.onGround()) {
                moveTo(owner.getX(), owner.getY() + 3, owner.getZ(), getYRot(), 0F);
            } else if (d > 9) {
                steer(owner.position().add(0, 3, 0), Math.min(0.8, d / 30));
                return;
            }
        }
        perch();
    }

    /** Posarse: frena y baja hasta tocar suelo o agua. */
    private void perch() {
        Vec3 v = getDeltaMovement();
        setDeltaMovement(v.x * 0.85, onGround() || isInWater() ? (onGround() ? -0.01 : 0) : -0.08, v.z * 0.85);
    }

    /** Alguien con pez namek: si está agachado se arrima a tocarle con las antenas; si no, ronda sin acercarse del todo. */
    private boolean approachFish() {
        Player p = level().getNearestPlayer(this, 20.0);
        if (p == null || p.isSpectator() || !(isFood(p.getMainHandItem()) || isFood(p.getOffhandItem()))) return false;
        boolean calm = p.isShiftKeyDown() && bondCooldown == 0 && !isBaby();
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 spot = p.position().add(look.scale(calm ? 2.0 : 6.0)).add(0, calm ? 0.6 : 3.0, 0);
        double d = position().distanceTo(spot);
        steer(spot, Math.min(0.35, d / 10));
        if (d < 2.5) face(p.position());
        if (calm && d < 1.6) startTouch(p);
        return true;
    }

    private void startTouch(Player p) {
        if (bondPlayer == null || !bondPlayer.equals(p.getUUID())) {
            bondPlayer = p.getUUID();
            bond = 0;
        }
        touchTicks = TOUCH_TICKS;
        triggerAnim("Action", "touch");
        playSound(SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, 1F, 0.6F);
    }

    private void tickTouch() {
        setDeltaMovement(getDeltaMovement().scale(0.7));
        Player p = bondPlayer == null ? null : level().getPlayerByUUID(bondPlayer);
        if (p == null || !p.isShiftKeyDown() || distanceToSqr(p) > 36) {
            touchTicks = 0;
            bondCooldown = 100;
            return;
        }
        face(p.position());
        if (--touchTicks != TOUCH_EAT_TICK) return;
        ItemStack food = isFood(p.getMainHandItem()) ? p.getMainHandItem() : p.getOffhandItem();
        if (!isFood(food)) {
            touchTicks = 0;
            return;
        }
        food.consume(1, p);
        bondVisit(p);
    }

    /** Una visita completa. Público para los gametests. */
    public void bondVisit(Player p) {
        if (bondPlayer == null || !bondPlayer.equals(p.getUUID())) {
            bondPlayer = p.getUUID();
            bond = 0;
        }
        bond++;
        bondCooldown = BOND_COOLDOWN;
        playSound(SoundEvents.DOLPHIN_EAT, 1F, 0.7F);
        boolean done = bond >= BOND_NEEDED;
        if (level() instanceof ServerLevel level) {
            level.sendParticles(done ? ParticleTypes.HEART : ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 1.2, getZ(),
                    done ? 8 : 6, 0.8, 0.4, 0.8, 0);
        }
        if (done) {
            setOwner(p.getUUID());
            rest = REST_PER_MEAL;
            home = position();
            say(p, "bonded");
        } else {
            p.displayClientMessage(Component.translatable("messages.zenkai.manta.bond",
                    ZenkaiNumbers.screen(bond), ZenkaiNumbers.screen(BOND_NEEDED)), true);
        }
    }

    /** Planea en círculos amplios sobre su zona, baja a rozar el agua y de vez en cuando se posa. */
    private void wander() {
        NamekMantaEntity leader = leader();
        if (leader != null) {
            follow(leader);
            return;
        }
        if (perchTicks > 0) {
            perchTicks--;
            perch();
            return;
        }
        if (--wanderTicks <= 0 || target == null || position().distanceToSqr(target) < 9 || horizontalCollision) {
            wanderTicks = 120 + random.nextInt(160);
            if (random.nextInt(8) == 0) {
                perchTicks = 200 + random.nextInt(300);
                return;
            }
            Vec3 from = home == null ? position() : home;
            int x = Mth.floor(from.x + random.nextInt(49) - 24), z = Mth.floor(from.z + random.nextInt(49) - 24);
            BlockPos column = new BlockPos(x, getBlockY(), z);
            if (!level().hasChunkAt(column)) {
                target = from.add(0, 6, 0);
            } else {
                int ground = level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                boolean water = level().getFluidState(new BlockPos(x, ground - 1, z)).is(FluidTags.WATER);
                double lift = water && random.nextBoolean() ? 0.5 : 7 + random.nextInt(10);
                target = new Vec3(x + 0.5, ground + lift, z + 0.5);
            }
        }
        steer(target, 0.3);
    }

    /** La manada: la de id más bajo que ande cerca guía y las demás van con ella. */
    private @Nullable NamekMantaEntity leader() {
        return level().getEntitiesOfClass(NamekMantaEntity.class, getBoundingBox().inflate(48),
                        o -> o.getId() < getId() && !o.isBaby() && o.getOwnerUUID() == null && o.isAlive())
                .stream().min(java.util.Comparator.comparingInt(Entity::getId)).orElse(null);
    }

    private void follow(NamekMantaEntity leader) {
        // Cada una con su hueco en la formación, para no amontonarse.
        double side = (Math.floorMod(getId() / 3, 5) - 2) * 6.0;
        double back = 4.0 + Math.floorMod(getId() / 3, 3) * 4.0;
        Vec3 offset = new Vec3(side, Math.floorMod(getId(), 3) - 1, -back).yRot(-leader.getYRot() * Mth.DEG_TO_RAD);
        Vec3 spot = leader.position().add(offset);
        if (leader.perchTicks > 0 && distanceToSqr(spot) < 36) {
            perch();
            return;
        }
        steer(spot, Mth.clamp(position().distanceTo(spot) / 30, 0.2, 0.5));
    }

    /** Las dos en celo se buscan; al encontrarse, una pone el huevo en el suelo. */
    private boolean court() {
        NamekMantaEntity mate = level().getEntitiesOfClass(NamekMantaEntity.class, getBoundingBox().inflate(24),
                        o -> o != this && canMate(o) && o.getControllingPassenger() == null)
                .stream().findFirst().orElse(null);
        if (mate == null) return false;
        steer(mate.position(), 0.35);
        if (distanceToSqr(mate) < 12) layEgg(mate);
        return true;
    }

    public boolean layEgg(NamekMantaEntity mate) {
        BlockPos.MutableBlockPos at = blockPosition().mutable();
        for (int i = 0; i < 32 && level().getBlockState(at.below()).canBeReplaced(); i++) at.move(0, -1, 0);
        if (!level().getBlockState(at).canBeReplaced() || level().getBlockState(at.below()).canBeReplaced()) return false;
        NamekMantaVariant variant = random.nextBoolean() ? getVariant() : mate.getVariant();
        level().setBlockAndUpdate(at, ModBlocks.NAMEK_MANTA_EGG.get().defaultBlockState()
                .setValue(NamekMantaEggBlock.VARIANT, variant));
        playSound(SoundEvents.TURTLE_LAY_EGG, 1F, 0.8F);
        resetLove();
        mate.resetLove();
        setAge(6000);
        mate.setAge(6000);
        return true;
    }

    private void steer(@Nullable Vec3 to, double speed) {
        if (to == null) return;
        Vec3 d = to.subtract(position());
        Vec3 want = d.lengthSqr() < 0.04 ? Vec3.ZERO : d.normalize().scale(speed);
        if (horizontalCollision) want = want.add(0, 0.2, 0);
        setDeltaMovement(getDeltaMovement().lerp(want, 0.08));
        if (getDeltaMovement().horizontalDistanceSqr() > 0.001) face(position().add(getDeltaMovement()));
    }

    private void face(Vec3 at) {
        float yaw = (float) Math.toDegrees(Math.atan2(-(at.x - getX()), at.z - getZ()));
        setYRot(Mth.approachDegrees(getYRot(), yaw, 6F));
        yBodyRot = yHeadRot = getYRot();
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        // El dueño montado no la lastima sin querer.
        if (source.getEntity() != null && hasPassenger(source.getEntity())) return false;
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getSourcePosition() != null) {
            touchTicks = 0;
            perchTicks = 0;
            if (getOwnerUUID() == null) {
                bond = Math.max(0, bond - 1);
                Vec3 away = position().subtract(source.getSourcePosition()).multiply(1, 0, 1).normalize();
                target = position().add(away.scale(24)).add(0, 10, 0);
                fleeTicks = 100;
            }
        }
        return hurt;
    }

    // ───────────────────────────── cría, guardado, animación y sonido

    @Override
    public @Nullable AgeableMob getBreedOffspring(@NotNull ServerLevel level, @NotNull AgeableMob other) {
        NamekMantaEntity baby = ModEntities.NAMEK_MANTA.get().create(level);
        if (baby != null) baby.setVariant(getVariant());
        return baby;
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Variant", getVariant().getSerializedName());
        if (getOwnerUUID() != null) tag.putUUID("Owner", getOwnerUUID());
        if (bondPlayer != null) tag.putUUID("BondPlayer", bondPlayer);
        tag.putInt("Bond", bond);
        tag.putBoolean("Following", following);
        tag.putInt("Rest", rest);
        tag.putInt("Brush", brushCooldown);
        tag.putBoolean("Bags", hasBags());
        // Con su hueco: SimpleContainer.createTag los guarda apretados y al recargar se reordenaban.
        CompoundTag items = new CompoundTag();
        ContainerHelper.saveAllItems(items, bags.getItems(), registryAccess());
        tag.put("BagItems", items);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setVariant(NamekMantaVariant.byName(tag.getString("Variant")));
        setOwner(tag.hasUUID("Owner") ? tag.getUUID("Owner") : null);
        bondPlayer = tag.hasUUID("BondPlayer") ? tag.getUUID("BondPlayer") : null;
        bond = tag.getInt("Bond");
        following = tag.getBoolean("Following");
        rest = tag.getInt("Rest");
        brushCooldown = tag.getInt("Brush");
        entityData.set(DATA_BAGS, tag.getBoolean("Bags"));
        bags.clearContent();
        ContainerHelper.loadAllItems(tag.getCompound("BagItems"), bags.getItems(), registryAccess());
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 10, state -> state.setAndContinue(switch (posture()) {
            case PERCHED -> IDLE;
            case FLAPPING -> FLY;
            case DIVING -> DIVE;
            case SWIMMING -> SWIM_ANIM;
            default -> GLIDE;
        })));
        controllers.add(new AnimationController<>(this, "Ridden", 10, state ->
                getPassengers().isEmpty() ? PlayState.STOP : state.setAndContinue(RIDDEN)));
        controllers.add(new AnimationController<>(this, "Action", 3, state -> PlayState.STOP)
                .triggerableAnim("eat", EAT)
                .triggerableAnim("touch", TOUCH));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.PHANTOM_FLAP; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.DOLPHIN_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.DOLPHIN_DEATH; }

    @Override
    public float getVoicePitch() { return super.getVoicePitch() * 0.6F; }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {}
}
