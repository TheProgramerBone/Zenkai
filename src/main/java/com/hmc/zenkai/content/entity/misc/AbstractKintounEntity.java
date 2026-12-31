package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.content.entity.ZenkaiCommonAnimations;
import com.hmc.zenkai.network.vehicle.VerticalControlVehicle;
import com.hmc.zenkai.feature.alignment.AlignmentTier;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Lo común de las dos nubes: vuelo, asientos, posturas de los jinetes, llegada al invocarla y gestos de la nube. */
public abstract class AbstractKintounEntity extends Animal
        implements com.hmc.zenkai.content.entity.EffectImmune, GeoEntity, VerticalControlVehicle, GuestCarrier {

    /**
     * Posturas sobre la nube. {@code feet}: altura de los pies del jinete sobre la base de la nube, en bloques; el
     * clip es {@code nimbus_<nombre>} (tools/gen_nimbus_ride_animations.py).
     */
    public enum RidePose {
        NONE(0.02), STAND(0.60), CROUCH(0.42), CROSS(0.02), LIE(0.02), WAIST(0.02), SIDE(0.02), SHOULDER(0.60);

        public final double feet;
        RidePose(double feet) { this.feet = feet; }

        static RidePose of(int i) { return i >= 0 && i < values().length ? values()[i] : NONE; }
    }

    private static final EntityDataAccessor<Integer> DRIVER_POSE =
            SynchedEntityData.defineId(AbstractKintounEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> REAR_POSE =
            SynchedEntityData.defineId(AbstractKintounEntity.class, EntityDataSerializers.INT);

    /** Bloques por tick: paseo y, con la tecla de correr (Ctrl) pulsada, turbo. */
    private static final double CRUISE_SPEED = 1.5;
    private static final double TURBO_SPEED = 3.0;
    private static final double VERTICAL_SPEED = 1.2;
    private static final double TURBO_VERTICAL_SPEED = 2.0;
    /** Cuánto se acerca cada tick a la velocidad pedida, y al pararse al soltar (deslizamiento). */
    private static final double ACCELERATION = 0.14;
    private static final double GLIDE = 0.10;
    /** Inclinación de la mirada a partir de la cual avanzar sube o baja. */
    private static final float LOOK_DEADZONE = 12f;
    /** Player#getVehicleAttachmentPoint: lo que hay entre el punto de asiento y los pies. */
    private static final double PLAYER_ATTACHMENT = 0.6;
    /** Altura de los pies de un mob pasajero sobre la base de la nube. */
    private static final double MOB_FEET = 0.5;
    private static final double DISMOUNT_LIFT = 1.0;
    /** Bloques por tick a los que baja sin piloto. */
    private static final double UNPILOTED_FALL_SPEED = 0.1;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private boolean inputUp;
    /** La tecla de correr: aquí no baja (eso lo hace la mirada), acelera. */
    private boolean turbo;

    // Posturas (servidor)
    private Vec3 lastPos;
    private double measuredSpeed;
    private int motionMode = -1;
    private int modeTicks;
    private int lastRiders;
    private int idleTicks;

    // Asientos, suavizados en los dos lados
    private double driverSeat = 0.6;
    private double rearSeat = 0.6;

    // Llegada al invocarla (servidor)
    @Nullable private Vec3 summonTarget;
    private int summonTicks;

    /** Intentos de un rechazado antes de que la nube se convierta. */
    public static final int CONVERT_ATTEMPTS = 5;
    /** Un intento por cada medio segundo: dejar el clic pulsado no cuenta cinco de golpe. */
    private static final int ATTEMPT_COOLDOWN = 10;

    private int attempts;
    private long lastAttempt = -ATTEMPT_COOLDOWN;

    /** Por jinete en el aire: {último intento de bajarse, último toque}. */
    private final Map<UUID, long[]> dismountTaps = new HashMap<>();

    // Gestos de la nube (cliente), los pinta KintounRenderer
    public float roll, rollO;
    public float stretch = 1f, stretchO = 1f;
    public int squashTicks;
    private int clientRiders;

    protected AbstractKintounEntity(EntityType<? extends AbstractKintounEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.setNoAi(true);
        this.noCulling = false;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 1.0);
    }

    /** El ítem que suelta al destruirse. */
    protected abstract Item dropItem();

    /** La versión oscura: cambia el color de la estela. */
    public boolean isShadow() { return false; }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DRIVER_POSE, 0);
        builder.define(REAR_POSE, 0);
    }

    /** La postura que le toca a este pasajero; NONE si no va en la nube o no es un jugador. */
    public RidePose ridePoseOf(Entity passenger) {
        int idx = this.getPassengers().indexOf(passenger);
        if (idx < 0 || !(passenger instanceof Player)) return RidePose.NONE;
        return RidePose.of(this.entityData.get(idx == 0 ? DRIVER_POSE : REAR_POSE));
    }

    @Override
    public void setVerticalInput(boolean up, boolean down) {
        this.inputUp = up;
        this.turbo = down;
    }

    @Override
    public void registerControllers(software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(ZenkaiCommonAnimations.genericIdleController(this));
    }

    // -------------------------
    // Montura
    // -------------------------

    @Override
    protected boolean canAddPassenger(@NotNull Entity passenger) {
        // 2 puestos y como mucho un mob: siempre queda sitio para quien pilote.
        return !acting && this.getPassengers().size() < 2
                && (passenger instanceof Player || (passenger instanceof LivingEntity && !hasMob()));
    }

    private void pickUp(Player player) {
        ItemStack stack = new ItemStack(dropItem());
        // En creativo invocarla no gasta el ítem: sin esto cada recogida sumaría una copia.
        if (!(player.getAbilities().instabuild && player.getInventory().contains(stack))
                && !player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        this.playSound(SoundEvents.ITEM_PICKUP, 0.6f, 1.0f);
        this.discard();
    }

    /** El alineamiento que esta nube no carga; si insiste, se convierte en la otra. */
    protected abstract AlignmentTier refusedTier();

    /** La nube en la que se convierte. */
    protected abstract AbstractKintounEntity convertedCloud(ServerLevel level);

    /** El aspecto y el sonido del momento de convertirse. */
    protected abstract void conversionEffects(ServerLevel level);

    private boolean refuses(ServerPlayer sp) {
        return AlignmentTier.of(PlayerStatsAttachment.get(sp).getAlignment()) == refusedTier();
    }

    /** ¿La nube no deja subir a este invitado de parte de {@code player}? No cuenta como intento. */
    public boolean refusesGuest(Player player, Mob guest) {
        if (!(player instanceof ServerPlayer sp) || !refuses(sp)) return false;
        sp.displayClientMessage(Component.translatable("messages.zenkai.kintoun.guest_refuses", guest.getDisplayName()), true);
        return true;
    }

    /** Rechaza a quien intenta subirse; tras {@link #CONVERT_ATTEMPTS} intentos se convierte en la otra nube. */
    private void reject(ServerPlayer sp) {
        long now = this.level().getGameTime();
        if (now - lastAttempt < ATTEMPT_COOLDOWN) return;
        lastAttempt = now;
        ServerLevel level = sp.serverLevel();
        String key = "messages.zenkai.kintoun" + (isShadow() ? ".shadow" : "");
        if (++attempts < CONVERT_ATTEMPTS) {
            sp.displayClientMessage(Component.translatable(key + ".rejected"), true);
            level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 0.5, getZ(), 12, 0.6, 0.2, 0.6, 0.02);
            this.playSound(SoundEvents.WOOL_FALL, 1.0f, 0.6f);
            return;
        }
        AbstractKintounEntity other = convertedCloud(level);
        other.moveTo(getX(), getY(), getZ(), getYRot(), getXRot());
        other.setCustomName(getCustomName());
        this.ejectPassengers();
        this.discard();   // discard, no die: no suelta el ítem
        level.addFreshEntity(other);
        conversionEffects(level);
        sp.displayClientMessage(Component.translatable(key + ".converted"), true);
    }

    // La clave conserva el nombre de cuando solo la Kinton rechazaba: hay nubes guardadas con ella.
    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("EvilAttempts", attempts);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        attempts = tag.getInt("EvilAttempts");
    }

    private boolean hasMob() {
        return this.getPassengers().stream().anyMatch(p -> !(p instanceof Player));
    }

    public boolean hasRoomForMob() {
        return this.isAlive() && summonTarget == null && this.getPassengers().size() < 2 && !hasMob();
    }

    /** Sube un mob atrás. Forzado: el enfriamiento de recién bajado no cuenta cuando lo invita un jugador. */
    public void boardMob(Mob mob) {
        if (hasRoomForMob()) mob.startRiding(this, true);
    }

    /** Baja al mob pasajero; en altura no, para que no caiga: avisa a quien lo pidió. */
    public void unloadMobs(Player by) {
        if (this.level().isClientSide()) return;
        if (!nearGround()) {
            by.displayClientMessage(Component.translatable("messages.zenkai.kintoun.land_first"), true);
            return;
        }
        this.getPassengers().stream().filter(p -> !(p instanceof Player)).toList().forEach(Entity::stopRiding);
    }

    /** La rienda es para los pasajeros, no para la nube. */
    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public @NotNull InteractionResult mobInteract(Player player, @NotNull InteractionHand hand) {
        // Solo decide el servidor: el cliente no monta por su cuenta a quien la nube va a rechazar.
        if (this.level().isClientSide()) return InteractionResult.sidedSuccess(true);
        if (acting) return InteractionResult.CONSUME;
        // Con la rienda (subir un animal atado o bajar a un mob) no intenta montar: no cuenta como intento.
        boolean leading = hasRoomForMob() && KintounPassengers.leashedBy(player) != null
                || hasMob() && player.getItemInHand(hand).is(Items.LEAD);
        // Agachado y clic sobre la nube vacía: vuelve al inventario, sea quien sea.
        if (!leading && player.isShiftKeyDown() && !player.isPassenger() && !this.isVehicle() && summonTarget == null) {
            pickUp(player);
            return InteractionResult.sidedSuccess(false);
        }
        if (!leading && player instanceof ServerPlayer sp && !sp.isPassenger() && this.getPassengers().size() < 2
                && refuses(sp)) {
            reject(sp);
            return InteractionResult.sidedSuccess(false);
        }
        if (summonTarget == null) {
            // Con un animal atado, el clic lo sube a él y devuelve la rienda.
            Mob leashed = hasRoomForMob() ? KintounPassengers.leashedBy(player) : null;
            if (leashed != null) {
                if (!this.level().isClientSide() && !refusesGuest(player, leashed)) {
                    leashed.dropLeash(true, !player.getAbilities().instabuild);
                    boardMob(leashed);
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide());
            }
            // Con la rienda en la mano, baja al mob.
            if (player.getItemInHand(hand).is(Items.LEAD) && hasMob()) {
                unloadMobs(player);
                return InteractionResult.sidedSuccess(this.level().isClientSide());
            }
        }
        if (summonTarget == null && !player.isPassenger() && this.getPassengers().size() < 2) {
            player.startRiding(this, true);
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }
        return InteractionResult.PASS;
    }

    /**
     * Nadie va "sentado" según vanilla: los jugadores llevan posturas propias y los mobs van de pie y de lado (marcados
     * como sentados, el renderer les endereza el cuerpo hacia delante).
     */
    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    private boolean nearGround() {
        return this.onGround() || !this.level().noCollision(this, this.getBoundingBox().expandTowards(0, -2.5, 0));
    }

    /** Cerca del suelo basta agacharse una vez; en altura hacen falta dos toques seguidos. */
    public boolean allowDismount(Player player) {
        if (nearGround()) {
            return true;
        }
        long now = this.level().getGameTime();
        // Mantener la tecla repite el intento cada tick: solo cuenta como toque si hubo un hueco.
        long[] t = dismountTaps.computeIfAbsent(player.getUUID(), k -> new long[]{-100, -100});
        boolean newTap = now - t[0] >= 3;
        t[0] = now;
        if (!newTap) return false;
        if (now - t[1] <= 12) {
            dismountTaps.remove(player.getUUID());
            return true;
        }
        t[1] = now;
        player.displayClientMessage(Component.translatable("messages.zenkai.kintoun.sneak_again"), true);
        return false;
    }

    // -------------------------
    // Vuelo
    // -------------------------

    @Override
    public void travel(@NotNull Vec3 travelVector) {
        if (!this.isAlive() || summonTarget != null) return;

        LivingEntity rider = this.getControllingPassenger();

        if (this.isVehicle() && rider instanceof Player player) {

            // Mini “impulso” al despegar si está pegada al suelo
            if (this.onGround()) {
                Vec3 dm = this.getDeltaMovement();
                this.setDeltaMovement(dm.x, 0.45, dm.z);
            }

            // Rotación (yaw completo, pitch suave/clamp)
            this.setYRot(player.getYRot());
            this.yRotO = this.getYRot();
            float pitch = Mth.clamp(player.getXRot(), -25f, 25f);
            this.setXRot(pitch);
            this.xRotO = pitch;
            this.setRot(this.getYRot(), this.getXRot());
            this.yBodyRot = this.getYRot();
            this.yHeadRot = this.getYRot();

            float strafe = player.xxa * 0.8f;
            float forward = player.zza;

            if (forward < 0) forward *= 0.25f;

            double upDown = inputUp ? 1.0 : 0.0;

            Vec3 target = computeTargetMotion(strafe, forward, upDown, player.getXRot());
            boolean pushing = target.lengthSqr() > 1.0E-6;
            // Sin entrada se desliza y frena poco a poco.
            Vec3 next = this.getDeltaMovement().lerp(target, pushing ? ACCELERATION : GLIDE);
            if (!pushing && next.lengthSqr() < 1.0E-4) next = Vec3.ZERO;

            this.setDeltaMovement(next);
            this.hasImpulse = true;
            this.fallDistance = 0;
            this.move(MoverType.SELF, this.getDeltaMovement());
            return;
        }

        // Sin piloto no se mueve desde aquí: el descenso va en tickUnpiloted.
    }

    /**
     * Sin jugador a los mandos (vacía o solo con un mob) baja sola hasta posarse o tocar un líquido. Con {@code move}
     * y no por {@code travel}: {@code LivingEntity#travel} no desplaza a quien {@link #isControlledByLocalInstance} no
     * reconoce. Con un jugador de pie encima se queda quieta: hace de plataforma.
     */
    private void tickUnpiloted() {
        if (this.onGround() || !this.level().getFluidState(this.blockPosition()).isEmpty() || hasStander()) {
            this.setDeltaMovement(Vec3.ZERO);
            return;
        }
        this.setDeltaMovement(0.0, -UNPILOTED_FALL_SPEED, 0.0);
        this.move(MoverType.SELF, this.getDeltaMovement());
    }

    /** ¿Hay un jugador con los pies sobre la nube sin ir montado? (La plataforma la sujeta su cliente.) */
    private boolean hasStander() {
        AABB box = this.getBoundingBox();
        AABB top = new AABB(box.minX, box.maxY - 0.4, box.minZ, box.maxX, box.maxY + 0.4, box.maxZ);
        return !this.level().getEntitiesOfClass(Player.class, top, p -> !p.isSpectator() && !p.isPassenger()
                && !p.getAbilities().flying && p.getY() >= box.maxY - 0.4).isEmpty();
    }

    /** Avanzando, la mirada manda en la altura (así se baja); saltar sube. */
    private Vec3 computeTargetMotion(float strafe, float forward, double upDown, float lookPitch) {
        float yawRad = this.getYRot() * Mth.DEG_TO_RAD;
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);
        double speed = turbo ? TURBO_SPEED : CRUISE_SPEED;

        double climb = 0;
        double flat = forward;
        if (forward > 0 && Math.abs(lookPitch) > LOOK_DEADZONE) {
            float pitchRad = lookPitch * Mth.DEG_TO_RAD;
            climb = -Math.sin(pitchRad) * forward * speed;
            flat = forward * Math.cos(pitchRad);
        }

        double x = (strafe * cos - flat * sin) * speed;
        double z = (flat * cos + strafe * sin) * speed;
        double y = climb + upDown * (turbo ? TURBO_VERTICAL_SPEED : VERTICAL_SPEED);
        return new Vec3(x, y, z);
    }

    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        // Solo un jugador pilota (vanilla ya lo pone primero); un mob a solas no gobierna la nube.
        return this.getFirstPassenger() instanceof Player p ? p : null;
    }

    @Override
    public boolean isControlledByLocalInstance() {
        // Solo el cliente del conductor predice el movimiento (y envía el paquete de vehículo al
        // servidor). Los demás clientes reciben la posición por tracking. Antes devolvía siempre
        // true, así que cada cliente simulaba el vehículo -> desincronización en multijugador.
        return getControllingPassenger() instanceof Player p && p.isLocalPlayer();
    }

    // -------------------------
    // Invocación
    // -------------------------

    /** La mueve la escena de un maestro: no se monta, no se recoge, no se rompe y no se guarda. */
    private boolean acting;

    public void actInScene() {
        this.acting = true;
        this.noPhysics = true;
        this.setInvulnerable(true);
    }

    @Override
    public boolean shouldBeSaved() { return !acting && super.shouldBeSaved(); }

    /** Viene volando desde donde está hasta {@code target}, atravesando lo que haya en medio. */
    public void flyTo(Vec3 target) {
        this.summonTarget = target;
        this.summonTicks = 0;
        this.noPhysics = true;
    }

    private void tickSummon() {
        Vec3 to = summonTarget.subtract(this.position());
        double length = to.length();
        if (length < 0.15 || ++summonTicks > 100) {
            this.setPos(summonTarget);
            this.summonTarget = null;
            this.noPhysics = false;
            return;
        }
        double step = Math.min(length, Math.min(1.4, Math.max(0.12, length * 0.18)));
        this.setPos(this.position().add(to.normalize().scale(step)));
    }

    // -------------------------
    // Tick: posturas, asientos y gestos
    // -------------------------

    @Override
    public void tick() {
        super.tick();

        this.setNoGravity(this.isVehicle() || summonTarget != null || acting);

        if (this.level().isClientSide()) {
            tickGestures();
        } else {
            if (acting) this.setDeltaMovement(Vec3.ZERO);
            else if (summonTarget != null) tickSummon();
            else if (this.getControllingPassenger() == null) tickUnpiloted();
            tickRidePoses();
            if (this.tickCount % 20 == 0 && this instanceof KintounEntity
                    && this.getControllingPassenger() instanceof net.minecraft.server.level.ServerPlayer sp && !nearGround()) {
                com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.KINTOUN_FLIGHT);
            }
            for (Entity p : this.getPassengers()) p.resetFallDistance();
        }

        driverSeat = Mth.lerp(0.3, driverSeat, RidePose.of(this.entityData.get(DRIVER_POSE)).feet);
        rearSeat = Mth.lerp(0.3, rearSeat, RidePose.of(this.entityData.get(REAR_POSE)).feet);
    }

    private void tickGestures() {
        rollO = roll;
        stretchO = stretch;
        float turn = Mth.wrapDegrees(this.getYRot() - this.yRotO);
        if (turn == 0) turn = Mth.wrapDegrees(this.yBodyRot - this.yBodyRotO);
        roll = Mth.lerp(0.2f, roll, Mth.clamp(turn * 2.5f, -18f, 18f));
        double speed = this.position().subtract(this.xo, this.yo, this.zo).horizontalDistance();
        stretch = Mth.lerp(0.2f, stretch, 1f + (float) Math.min(speed, 2.0) * 0.12f);
        int riders = this.getPassengers().size();
        if (riders > clientRiders) squashTicks = 10;
        else if (squashTicks > 0) squashTicks--;
        clientRiders = riders;
        KintounFx.trail(this);
    }

    /** Elige posturas según esté quieta, de paseo o a toda velocidad, y según vayan uno o dos. */
    private void tickRidePoses() {
        Vec3 pos = this.position();
        double moved = lastPos == null ? 0 : pos.distanceTo(lastPos);
        lastPos = pos;
        measuredSpeed = Mth.lerp(0.35, measuredSpeed, moved);

        int riders = this.getPassengers().size();
        if (riders == 0) {
            motionMode = -1;
            lastRiders = 0;
            setPoses(RidePose.NONE, RidePose.NONE);
            return;
        }
        int mode = measuredSpeed > 2.2 ? 2 : measuredSpeed > 0.12 ? 1 : 0;
        boolean changed = riders != lastRiders || motionMode < 0;
        if (mode != motionMode) {
            // Unos ticks de margen para que un tirón del paquete de movimiento no haga parpadear la postura.
            if (++modeTicks >= 8) changed = true;
        } else {
            modeTicks = 0;
        }
        if (changed) {
            motionMode = mode;
            lastRiders = riders;
            modeTicks = 0;
            idleTicks = 0;
            rollPoses(riders);
        } else if (motionMode == 0 && riders == 1) {
            // Quieto y solo: al rato puede tumbarse.
            if (++idleTicks % 160 == 0 && this.random.nextFloat() < 0.6f) setPoses(RidePose.LIE, RidePose.NONE);
        }
    }

    private void rollPoses(int riders) {
        RidePose driver = switch (motionMode) {
            case 2 -> RidePose.CROUCH;
            case 1 -> this.random.nextFloat() < 0.75f ? RidePose.STAND : RidePose.CROSS;
            default -> riders > 1 && this.random.nextBoolean() ? RidePose.STAND : RidePose.CROSS;
        };
        RidePose rear = RidePose.NONE;
        if (riders > 1) {
            rear = switch (driver) {
                case CROUCH -> RidePose.WAIST;
                case STAND -> this.random.nextBoolean() ? RidePose.SHOULDER : RidePose.SIDE;
                default -> this.random.nextBoolean() ? RidePose.WAIST : RidePose.SIDE;
            };
        }
        setPoses(driver, rear);
    }

    private void setPoses(RidePose driver, RidePose rear) {
        this.entityData.set(DRIVER_POSE, driver.ordinal());
        this.entityData.set(REAR_POSE, rear.ordinal());
    }

    // -------------------------
    // Asientos (2 puestos)
    // -------------------------

    @Override
    public @NotNull Vec3 getPassengerRidingPosition(@NotNull Entity passenger) {
        // Un mob va siempre atrás, también cuando viaja solo.
        boolean rear = !(passenger instanceof Player) || this.getPassengers().indexOf(passenger) == 1;
        double y;
        double z = rear ? -0.3 : 0.25;
        if (passenger instanceof Player) {
            y = (rear ? rearSeat : driverSeat) + PLAYER_ATTACHMENT;
            if (!rear && RidePose.of(this.entityData.get(DRIVER_POSE)) == RidePose.LIE) z = 0;
        } else {
            // De pie, algo hundido en la nube y más atrás, para no taparle la vista a quien pilota.
            y = MOB_FEET + passenger.getVehicleAttachmentPoint(this).y;
            z = -0.55;
        }
        // rota el offset con el yaw para que quede alineado al vehículo
        return this.position().add(new Vec3(0, y, z).yRot(-this.getYRot() * Mth.DEG_TO_RAD));
    }

    @Override
    protected void positionRider(@NotNull Entity passenger, Entity.@NotNull MoveFunction move) {
        super.positionRider(passenger, move);
        // El mob va cruzado respecto a la marcha: a lo largo, una vaca se metía dentro de quien pilota.
        if (passenger instanceof Mob mob) {
            float side = this.getYRot() + 90f;
            mob.setYRot(side);
            mob.setYBodyRot(side);
            mob.setYHeadRot(side);
            // La nube lo desplaza, él no camina.
            mob.walkAnimation.setSpeed(0f);
        }
    }

    /**
     * Al bajarse, un bloque por encima de lo habitual, para salir limpio de la nube. Con techo encima se usa el sitio
     * de siempre.
     */
    @Override
    public @NotNull Vec3 getDismountLocationForPassenger(@NotNull LivingEntity passenger) {
        Vec3 usual = super.getDismountLocationForPassenger(passenger);
        Vec3 raised = usual.add(0, DISMOUNT_LIFT, 0);
        AABB box = passenger.getDimensions(Pose.STANDING).makeBoundingBox(raised);
        return this.level().noCollision(passenger, box) ? raised : usual;
    }

    // -------------------------
    // Inmunidades, colisión y drops
    // -------------------------

    /** La misma regla que los NPC ({@code ZenkaiDefaultNPC}): solo /kill y el vacío. Para quitarla, agacharse y clic. */
    @Override
    public boolean isInvulnerableTo(@NotNull DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    /** Doble cierre: algunas rutas llaman a hurt sin pasar antes por isInvulnerableTo. */
    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        return !isInvulnerableTo(source) && super.hurt(source, amount);
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean canFreeze() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return false;
    }

    @Override
    protected int getBaseExperienceReward() {
        return 0; // sin XP
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, @NotNull DamageSource source) {
        return false; // la nimbus no recibe daño de caída
    }

    @Override
    public void die(@NotNull DamageSource source) {
        if (!this.level().isClientSide) {
            this.spawnAtLocation(dropItem());
        }
        super.die(source);
    }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        // no-op
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public boolean isFood(@NotNull ItemStack stack) {
        return false;
    }

    @Override
    @Nullable
    public AgeableMob getBreedOffspring(@NotNull ServerLevel level, @NotNull AgeableMob partner) {
        return null;
    }
}
