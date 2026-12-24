package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.feature.advancement.ZenkaiTriggers;
import com.hmc.zenkai.feature.spacepod.OpenGalacticMenuPayload;
import com.hmc.zenkai.feature.spacepod.SpacePodDestination;
import com.hmc.zenkai.feature.spacepod.SpacePodFx;
import com.hmc.zenkai.feature.spacepod.SpacePodTransitPayload;
import com.hmc.zenkai.feature.teleport.DimensionEntryTracker;
import com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.network.vehicle.VerticalControlVehicle;
import com.hmc.zenkai.util.TeleportUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import com.hmc.zenkai.registry.ModDimensions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.util.GeckoLibUtil;

public class SpacePodEntity extends Animal implements com.hmc.zenkai.content.entity.EffectImmune, GeoEntity, VerticalControlVehicle {

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private static final RawAnimation OPEN_ANIM   = RawAnimation.begin().thenPlay("open");
    private static final RawAnimation CLOSE_ANIM  = RawAnimation.begin().thenPlay("close");
    private static final RawAnimation LAUNCH_ANIM = RawAnimation.begin().thenPlay("launch");

    // Ajustes
    private static final float  HORIZONTAL_SPEED = 1f;
    private static final double VERTICAL_SPEED   = 1.5f;   // subir/bajar (input)
    private static final double INPUT_DEADZONE   = 1.0E-3;
    /** Descenso de la nave vacía: arranca suave y no pasa de esta velocidad (bloques por tick). */
    private static final double UNMANNED_FALL_ACCEL = 0.02;
    private static final double UNMANNED_MAX_FALL = 0.4;

    /** Lo que gira la animación {@code launch} (space_pod.animation.json): 90° en 5 s, lineal, sobre el hueso raíz. */
    private static final float LAUNCH_ANIM_DEGREES = 90f;
    private static final float LAUNCH_ANIM_TICKS = 100f;
    /** Altura del pivote de ese hueso en space_pod.geo.json (píxeles / 16). */
    public static final double LAUNCH_PIVOT_Y = 1.33333 / 16.0;

    /** Fases del viaje, sincronizadas: cada cliente decide con ellas partículas e inclinación. */
    private static final int PHASE_IDLE = 0;
    private static final int PHASE_COUNTDOWN = 1;
    private static final int PHASE_ASCENT = 2;
    /** Ya en el destino, arriba del todo, esperando a que el piloto esté montado y haya cargado. */
    private static final int PHASE_ARRIVING = 3;
    private static final int PHASE_DESCENT = 4;

    private static final EntityDataAccessor<Integer> PHASE =
            SynchedEntityData.defineId(SpacePodEntity.class, EntityDataSerializers.INT);
    /** Solo cliente: ticks desde que se vio empezar el despegue, al ritmo de la animación. */
    private int launchAnimTicks;

    private static final int ASCENT_TICKS = 60;
    /** Ticks antes del salto en que se avisa al piloto para que las estrellas ya tapen al cruzar. */
    private static final int TRANSIT_LEAD_TICKS = 12;
    /** Altura desde la que cae al llegar. */
    private static final int ARRIVAL_HEIGHT = 64;
    /** Con el piloto ya montado, margen para que su cliente cargue antes de caer. */
    private static final int ARRIVAL_SETTLE_TICKS = 30;
    /** Si el piloto no vuelve a montarse en este plazo, la nave aterriza sola. */
    private static final int ARRIVAL_TIMEOUT_TICKS = 200;
    private static final byte LANDED_EVENT = 100;

    private int phaseTicks;
    private int settledTicks;
    private double landingY;
    @Nullable private java.util.UUID arrivingPilot;

    // Input vertical (lo setea tu packet en servidor)
    private boolean inputUp;
    private boolean inputDown;

    // -------------------------
    // Cuenta atrás de despegue (menú galáctico)
    // -------------------------
    /** 3 segundos — el número que ve el jugador en la action bar (3, 2, 1) coincide con el
     *  diseño pedido ("cuenta atrás 3...2...1"), ver
     *  .claude/trabajo/pendientes/nave-espacial-menu-galactico.md. */
    private static final int LAUNCH_COUNTDOWN_TICKS = 60;

    /** Server-authoritative por completo: el cliente solo ve los mensajes de action bar y la fase,
     *  nunca decide por su cuenta cuándo teletransportar. */
    private int launchTicksLeft = -1;
    @Nullable private SpacePodDestination launchDestination;

    // Nave prestada por Freezer: solo sube su dueño, sale sola a su destino, no se recoge y desaparece al bajarse.
    private static final int LOAN_WAIT_TICKS = 2400;
    @Nullable private java.util.UUID loanedTo;
    @Nullable private SpacePodDestination loanDestination;
    /** Ya se subió alguna vez: la siguiente que se quede vacía, se va. */
    private boolean loanBoarded;
    private int loanIdleTicks;

    public SpacePodEntity(EntityType<? extends SpacePodEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.setNoAi(true);
        this.noCulling = true;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 1.0);
    }

    /** Deja una nave prestada junto al jugador: a la Tierra si está en Namek, a Namek desde cualquier otro sitio. */
    public static SpacePodDestination lend(ServerPlayer sp) {
        ServerLevel level = sp.serverLevel();
        SpacePodEntity pod = new SpacePodEntity(ModEntities.SPACE_POD.get(), level);
        pod.loanedTo = sp.getUUID();
        pod.loanDestination = level.dimension() == ModDimensions.NAMEK_LEVEL ? SpacePodDestination.EARTH : SpacePodDestination.NAMEK;
        Vec3 side = Vec3.directionFromRotation(0, sp.getYRot() + 90f).scale(3.0);
        BlockPos spot = TeleportUtil.findSafeSpot(level, BlockPos.containing(sp.position().add(side)));
        Vec3 at = TeleportUtil.footCenter(spot);
        pod.moveTo(at.x, at.y, at.z, sp.getYRot(), 0f);
        level.addFreshEntity(pod);
        return pod.loanDestination;
    }

    public boolean isLoaned() { return loanedTo != null; }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (loanedTo == null) return;
        tag.putUUID("LoanedTo", loanedTo);
        if (loanDestination != null) tag.putString("LoanDestination", loanDestination.id());
        tag.putBoolean("LoanBoarded", loanBoarded);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        loanedTo = tag.hasUUID("LoanedTo") ? tag.getUUID("LoanedTo") : null;
        loanDestination = SpacePodDestination.byId(tag.getString("LoanDestination"));
        loanBoarded = tag.getBoolean("LoanBoarded");
    }

    /** Nave prestada, vacía y en reposo: se va al bajarse su piloto o si nadie la usa. */
    private void tickLoan() {
        if (!loanBoarded && ++loanIdleTicks < LOAN_WAIT_TICKS) return;
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, getX(), getY() + 1, getZ(), 40, 0.8, 0.8, 0.8, 0.05);
        }
        playAt(net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.0f, 0.7f);
        this.discard();
    }

    /** Llamar desde tu handler de packet (SERVER) */
    @Override
    public void setVerticalInput(boolean up, boolean down) {
        this.inputUp = up;
        this.inputDown = down;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PHASE, PHASE_IDLE);
    }

    /** Grados que lleva inclinada la nave por el despegue (0 si no está despegando). Para girar al piloto con ella. */
    public float launchTilt(float partialTick) {
        int phase = phase();
        if (phase != PHASE_COUNTDOWN && phase != PHASE_ASCENT) return 0f;
        return LAUNCH_ANIM_DEGREES * Math.min(1f, (launchAnimTicks + partialTick) / LAUNCH_ANIM_TICKS);
    }

    private int phase() { return this.entityData.get(PHASE); }

    private void setPhase(int phase) {
        this.entityData.set(PHASE, phase);
        this.phaseTicks = 0;
    }

    /** La nave sube o cae sola: nadie la pilota ni puede bajarse. */
    public boolean isFlying() { return phase() >= PHASE_ASCENT; }

    /** De la cuenta atrás a la toma de tierra. La cámara del piloto pasa a 3.ª persona mientras dura. */
    public boolean isTravelling() { return phase() != PHASE_IDLE; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 0, this::predicate)
                .triggerableAnim("open", OPEN_ANIM)
                .triggerableAnim("close", CLOSE_ANIM)
                .triggerableAnim("launch", LAUNCH_ANIM));
    }

    private <E extends GeoAnimatable> PlayState predicate(AnimationState<E> state) {
        state.setAnimation(OPEN_ANIM);
        return PlayState.CONTINUE;
    }

    // -------------------------
    // Montura + movimiento
    // -------------------------

    @Override
    protected boolean canAddPassenger(@NotNull Entity passenger) {
        return this.getPassengers().isEmpty() && passenger instanceof Player;
    }

    @Override
    public @NotNull InteractionResult mobInteract(Player player, @NotNull InteractionHand hand) {
        // Ya montado en ESTA nave: el mismo click derecho que antes solo montaba ahora abre el
        // menú galáctico (pedido explícito del usuario, ver
        // .claude/trabajo/pendientes/nave-espacial-menu-galactico.md). mobInteract SIGUE llamándose con
        // el jugador ya encima — igual que un caballo abre su inventario con el jinete montado
        // — así que no hace falta un input nuevo ni una tecla dedicada.
        if (player.getVehicle() == this) {
            if (!this.level().isClientSide() && !isLoaned() && player instanceof ServerPlayer sp) {
                PacketDistributor.sendToPlayer(sp, new OpenGalacticMenuPayload());
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }
        // Agachado y clic sobre la nave vacía y en reposo: vuelve al inventario, como las nubes. En reposo, porque
        // al llegar de un viaje la nave está un momento vacía esperando a su piloto.
        if (player.isShiftKeyDown() && !player.isPassenger() && !this.isVehicle() && phase() == PHASE_IDLE) {
            if (!this.level().isClientSide()) {
                if (isLoaned()) player.displayClientMessage(Component.translatable("messages.zenkai.space_pod.loaned"), true);
                else pickUp(player);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }
        if (!player.isPassenger() && this.getPassengers().isEmpty()) {
            // El préstamo solo lo conoce el servidor: el cliente no predice la subida (la confirma el paquete de pasajeros).
            if (this.level().isClientSide()) return InteractionResult.SUCCESS;
            if (isLoaned() && !player.getUUID().equals(loanedTo)) {
                player.displayClientMessage(Component.translatable("messages.zenkai.space_pod.not_yours"), true);
                return InteractionResult.CONSUME;
            }
            player.startRiding(this, true);
            triggerCloseAnimation();
            if (isLoaned() && loanDestination != null && player instanceof ServerPlayer sp && player.getVehicle() == this) {
                loanBoarded = true;
                beginLaunch(sp, loanDestination);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }
        return InteractionResult.PASS;
    }

    private void pickUp(Player player) {
        ItemStack stack = new ItemStack(ModItems.SPACE_POD_ITEM.get());
        // En creativo colocarla puede dejar el ítem en la mano: sin esto cada recogida sumaría una copia.
        if (!(player.getAbilities().instabuild && player.getInventory().contains(stack))
                && !player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        playAt(net.minecraft.sounds.SoundEvents.ITEM_PICKUP, 0.6f, 1.0f);
        this.discard();   // discard, no die: no suelta otro ítem
    }

    @Override
    public void travel(@NotNull Vec3 travelVector) {
        // En vuelo guiado la mueve solo el servidor, en tickFlight.
        if (!this.isAlive() || isFlying()) return;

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

            // Input horizontal (WASD)
            float strafe  = player.xxa * 0.8f;
            float forward = player.zza;
            if (forward < 0) forward *= 0.25f;

            // Input vertical (SPACE/CTRL) desde packet
            double upDown = 0.0;
            if (inputUp) upDown += 1.0;
            if (inputDown) upDown -= 1.0;

            // Anti-drift: si no hay input, frena fuerte
            if (Math.abs(strafe) < INPUT_DEADZONE
                    && Math.abs(forward) < INPUT_DEADZONE
                    && Math.abs(upDown) < INPUT_DEADZONE) {

                Vec3 dm = this.getDeltaMovement().multiply(0.5, 0.5, 0.5);
                if (dm.lengthSqr() < 1.0E-5) dm = Vec3.ZERO;

                this.setDeltaMovement(dm);
                this.move(MoverType.SELF, this.getDeltaMovement());
                this.fallDistance = 0;

                if (this.onGround()) {
                    Vec3 d2 = this.getDeltaMovement();
                    this.setDeltaMovement(d2.x, 0.45, d2.z);
                }
                return;
            }

            Vec3 blended = computeTargetMotion(strafe, forward, upDown);

            this.setDeltaMovement(blended);
            this.hasImpulse = true;
            this.fallDistance = 0;

            this.move(MoverType.SELF, this.getDeltaMovement());
            return;
        }

        // Sin piloto no se mueve desde aquí: el descenso de la nave vacía va en tickUnmanned.
    }

    /**
     * Nave vacía: baja sola hasta posarse, o hasta tocar un líquido (flota en vez de hundirse al fondo del mar de
     * Namek). Se mueve con {@code move} y no por {@code travel}: {@code LivingEntity#travel} solo desplaza a quien
     * {@link #isControlledByLocalInstance} reconoce, y aquí eso es falso sin piloto, así que se quedaba colgada.
     */
    private void tickUnmanned() {
        if (this.onGround() || !this.level().getFluidState(this.blockPosition()).isEmpty()) {
            this.setDeltaMovement(Vec3.ZERO);
            return;
        }
        double speed = Math.min(UNMANNED_MAX_FALL, -this.getDeltaMovement().y + UNMANNED_FALL_ACCEL);
        speed = Math.max(speed, UNMANNED_FALL_ACCEL);
        this.setDeltaMovement(0.0, -speed, 0.0);
        this.move(MoverType.SELF, this.getDeltaMovement());
        if (this.onGround()) playAt(net.minecraft.sounds.SoundEvents.NETHERITE_BLOCK_PLACE, 1.4f, 0.6f);
    }

    // La escotilla suena al subir y al bajar. Solo en reposo: el viaje también desmonta y vuelve a montar al piloto.
    @Override
    protected void addPassenger(@NotNull Entity passenger) {
        super.addPassenger(passenger);
        if (!this.level().isClientSide() && phase() == PHASE_IDLE) {
            playAt(net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE, 1.0f, 0.6f);
        }
    }

    @Override
    protected void removePassenger(@NotNull Entity passenger) {
        super.removePassenger(passenger);
        if (!this.level().isClientSide() && phase() == PHASE_IDLE && this.isAlive()) {
            playAt(net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN, 1.0f, 0.6f);
        }
    }

    private @NotNull Vec3 computeTargetMotion(float strafe, float forward, double upDown) {
        float yawRad = this.getYRot() * Mth.DEG_TO_RAD;
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);

        double x = (strafe * cos - forward * sin) * HORIZONTAL_SPEED;
        double z = (forward * cos + strafe * sin) * HORIZONTAL_SPEED;
        double y = upDown * VERTICAL_SPEED;

        // Suavizado leve (más fluido)
        Vec3 target = new Vec3(x, y, z);
        Vec3 cur = this.getDeltaMovement();

        return new Vec3(
                Mth.lerp(0.35, cur.x, target.x),
                Mth.lerp(0.35, cur.y, target.y),
                Mth.lerp(0.35, cur.z, target.z)
        );
    }

    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        // Sin conductor en vuelo: así manda el servidor y los clientes interpolan, piloto incluido.
        if (isFlying()) return null;
        Entity p = this.getFirstPassenger();
        return p instanceof LivingEntity le ? le : null;
    }

    @Override
    public boolean isControlledByLocalInstance() {
        // Solo el cliente del conductor predice/mueve el pod; el resto lo recibe por tracking.
        // Antes devolvía siempre true -> cada cliente lo movía -> desincronización en MP.
        return getControllingPassenger() instanceof Player p && p.isLocalPlayer();
    }

    @Override
    public void tick() {
        super.tick();

        boolean hasRider = this.isVehicle();

        // Con rider o en vuelo guiado: sin gravedad. Sin rider: con gravedad (cae) + travel también baja suave.
        this.setNoGravity(hasRider || isFlying());

        if (this.level().isClientSide()) {
            tickTravelFx();
            return;
        }

        if (hasRider) {
            for (Entity passenger : this.getPassengers()) passenger.resetFallDistance();
        }
        switch (phase()) {
            case PHASE_COUNTDOWN -> tickLaunchCountdown();
            case PHASE_ASCENT -> tickAscent();
            case PHASE_ARRIVING -> tickArriving();
            case PHASE_DESCENT -> tickDescent();
            default -> {
                if (!hasRider && isLoaned()) tickLoan();
                if (!hasRider && this.isAlive()) {
                    triggerOpenAnimation();
                    tickUnmanned();
                }
            }
        }
    }

    /** Solo cliente: inclinación y partículas según la fase. */
    private void tickTravelFx() {
        int phase = phase();
        launchAnimTicks = phase == PHASE_COUNTDOWN || phase == PHASE_ASCENT ? launchAnimTicks + 1 : 0;
        switch (phase) {
            case PHASE_COUNTDOWN -> SpacePodFx.ignition(this, Math.min(1f, launchAnimTicks / (float) LAUNCH_COUNTDOWN_TICKS));
            case PHASE_ASCENT -> SpacePodFx.ascentTrail(this);
            case PHASE_DESCENT -> SpacePodFx.meteor(this);
            default -> { }
        }
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == LANDED_EVENT) SpacePodFx.landing(this);
        else super.handleEntityEvent(id);
    }

    // -------------------------
    // Menú galáctico: cuenta atrás + ascenso + salto + caída
    // -------------------------

    /** Arranca la cuenta atrás de despegue hacia `dest`. Llamado SOLO desde
     *  SpacePodLaunchPacket.handle, ya validado (jugador realmente montado en ESTA nave,
     *  destino distinto de la dimensión actual). No hace nada si ya hay un viaje en curso — evita
     *  que un doble clic lo reinicie o lo solape. */
    public void beginLaunch(ServerPlayer pilot, SpacePodDestination dest) {
        if (phase() != PHASE_IDLE) return;
        this.launchDestination = dest;
        this.launchTicksLeft = LAUNCH_COUNTDOWN_TICKS;
        triggerLaunchAnimation();
        setPhase(PHASE_COUNTDOWN);
        pilot.displayClientMessage(Component.literal("3"), true);
        // Dura exactamente los 3s de la cuenta atrás (grabación de 3 s) —
        // pedido explícito del usuario tras probar el menú sin ningún sonido de despegue.
        playAt(ModSounds.SPACE_POD_LAUNCH.get(), 1.0f, 1.0f);
    }

    private void playAt(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    private void cancelLaunch() {
        this.launchTicksLeft = -1;
        this.launchDestination = null;
        setPhase(PHASE_IDLE);
    }

    /** El piloto que sigue montado y vivo, o null: nunca se teletransporta a quien ya no está. */
    @Nullable
    private ServerPlayer mountedPilot() {
        return this.getFirstPassenger() instanceof ServerPlayer p && p.isAlive() ? p : null;
    }

    private void tickLaunchCountdown() {
        ServerPlayer pilot = mountedPilot();
        if (pilot == null) {
            cancelLaunch();
            return;
        }

        launchTicksLeft--;
        if (launchTicksLeft == 40) {
            pilot.displayClientMessage(Component.literal("2"), true);
        } else if (launchTicksLeft == 20) {
            pilot.displayClientMessage(Component.literal("1"), true);
        } else if (launchTicksLeft <= 0) {
            setPhase(PHASE_ASCENT);
            playAt(net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_LAUNCH, 2.0f, 0.6f);
            playAt(net.minecraft.sounds.SoundEvents.BLAZE_SHOOT, 1.5f, 0.5f);
        }
    }

    /** Sube acelerando. Bajo techo se queda contra él (no rompe nada) y salta igual al acabar el tiempo. */
    private void tickAscent() {
        ServerPlayer pilot = mountedPilot();
        if (pilot == null) {
            cancelLaunch();
            return;
        }
        phaseTicks++;
        this.move(MoverType.SELF, new Vec3(0, Math.min(1.2, 0.04 + phaseTicks * 0.028), 0));
        if (phaseTicks % 12 == 0) playAt(net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, 1.2f, 0.5f);
        if (phaseTicks == ASCENT_TICKS - TRANSIT_LEAD_TICKS) {
            PacketDistributor.sendToPlayer(pilot, new SpacePodTransitPayload());
        }
        if (phaseTicks >= ASCENT_TICKS) executeLaunch(pilot);
    }

    /** En lo alto del destino: vuelve a montar al piloto y le da tiempo a cargar antes de caer. */
    private void tickArriving() {
        phaseTicks++;
        Player pilot = arrivingPilot == null ? null : this.level().getPlayerByUUID(arrivingPilot);
        if (pilot != null && pilot.isAlive()) {
            if (pilot.getVehicle() == this) {
                settledTicks++;
            } else if (phaseTicks >= 2 && settledTicks == 0) {   // una sola vez: si ya se fue (otro teletransporte), no se le trae de vuelta
                pilot.startRiding(this, true);
                triggerCloseAnimation();
            }
        }
        if (settledTicks >= ARRIVAL_SETTLE_TICKS || phaseTicks >= ARRIVAL_TIMEOUT_TICKS) {
            setPhase(PHASE_DESCENT);
            playAt(net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, 3.0f, 0.5f);
        }
    }

    /** Cae como un meteorito, frenando solo al final. */
    private void tickDescent() {
        phaseTicks++;
        double left = this.getY() - landingY;
        double step = Math.min(left, Math.max(0.6, Math.min(1.8, left * 0.25)));
        this.move(MoverType.SELF, new Vec3(0, -step, 0));
        // Rugido de la reentrada mientras cae.
        if (phaseTicks % 6 == 1) playAt(net.minecraft.sounds.SoundEvents.FIRE_AMBIENT, 3.0f, 0.6f);
        // verticalCollisionBelow: si algo más alto que el destino la para antes, ahí aterriza.
        if (this.getY() - landingY <= 0.01 || this.verticalCollisionBelow || phaseTicks > 200) {
            setPhase(PHASE_IDLE);
            arrivingPilot = null;
            this.level().broadcastEntityEvent(this, LANDED_EVENT);
            playAt(net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), 1.6f, 0.6f);
            playAt(ModSounds.FLIGHT_LANDING.get(), 1.0f, 0.7f);
        }
    }

    /** El salto real, al acabar el ascenso: mismas X/Z que el punto de despegue,
     *  altura reajustada al terreno del destino — como un portal, sin puerto espacial fijo que
     *  definir a mano en Tierra/Namek todavía (pedido explícito del usuario, ver el pendiente).
     *  La nave viaja CON el jugador de verdad (ver más abajo) y los dos llegan juntos desde el cielo. */
    private void executeLaunch(ServerPlayer pilot) {
        SpacePodDestination dest = this.launchDestination;
        cancelLaunch();
        if (dest == null) return;

        ServerLevel destLevel = pilot.server.getLevel(dest.dimension());
        if (destLevel == null) return;

        BlockPos launchPos = this.blockPosition();
        pilot.stopRiding();

        // Namek es en buena parte mar: se busca la tierra firme más cercana en vez de dejar la nave sobre el agua.
        BlockPos column = dest.dimension() == ModDimensions.NAMEK_LEVEL
                ? nearestLand(destLevel, launchPos.getX(), launchPos.getZ()) : launchPos;
        BlockPos surface = surfaceAt(destLevel, column.getX(), column.getZ());
        // Red de seguridad para una columna genuinamente sin terreno (no debería pasar con el
        // generador de ruido de Namek/Overworld, los dos cubren toda columna, pero por si
        // acaso) — mismo criterio que TeleportRequestPacket.resolveHome: caer al spawn del
        // propio destino en vez de al vacío.
        if (surface.getY() <= destLevel.getMinBuildHeight() + 1) {
            BlockPos spawn = destLevel.getSharedSpawnPos();
            surface = surfaceAt(destLevel, spawn.getX(), spawn.getZ());
        }
        BlockPos safe = TeleportUtil.findSafeSpot(destLevel, surface);
        Vec3 landingBase = TeleportUtil.footCenter(safe);

        // La nave viaja CON el jugador — bug real reportado por el usuario: la ronda anterior
        // dejaba ESTA nave atrás en el sitio de despegue y plantaba una nueva "de bienvenida" en
        // cada llegada, así que un viaje de ida y vuelta acababa con DOS SpacePodEntity (una por
        // planeta) en vez de una sola. Un Entity no puede simplemente cambiar de ServerLevel —
        // hay que recrearlo en el nivel de destino, igual que hace vainilla al cruzar un portal
        // real: se guarda el NBT completo con saveWithoutId (posición/rotación ya no importan,
        // se sobrescriben después de todos modos), se retira ESTA instancia del nivel de origen
        // con remove(CHANGED_DIMENSION) — NO discard()/muerte, así que no dispara die() ni suelta
        // SPACE_POD_ITEM, la nave no se está destruyendo, solo mudando de sitio — y se recrea con
        // esos mismos datos en destLevel. this queda inválida a partir de aquí; lo de abajo
        // opera sobre travelledPod.
        CompoundTag podData = new CompoundTag();
        this.saveWithoutId(podData);
        this.remove(RemovalReason.CHANGED_DIMENSION);

        SpacePodEntity travelledPod = new SpacePodEntity(ModEntities.SPACE_POD.get(), destLevel);
        travelledPod.load(podData);
        // Aparece en lo alto y cae con el piloto dentro (tickArriving / tickDescent).
        double startY = Math.max(landingBase.y,
                Math.min(landingBase.y + ARRIVAL_HEIGHT, destLevel.getMaxBuildHeight() - 3));
        travelledPod.moveTo(landingBase.x, startY, landingBase.z, pilot.getYRot(), 0.0F);
        travelledPod.landingY = landingBase.y;
        travelledPod.arrivingPilot = pilot.getUUID();
        travelledPod.setNoGravity(true);
        travelledPod.setPhase(PHASE_ARRIVING);
        destLevel.addFreshEntity(travelledPod);

        Vec3 dest3 = new Vec3(landingBase.x, startY + 0.1, landingBase.z);

        // Mismo motivo que TeleportExecution.execute: teleportTo(ServerLevel, ...) SÍ dispara
        // PlayerChangedDimensionEvent en cuanto cruza de dimensión, y DimensionEntryTracker está
        // enganchado a ese evento — avisarle de que este cruce es nuestro, no una llegada real.
        if (!pilot.serverLevel().dimension().equals(destLevel.dimension())) {
            DimensionEntryTracker.suppressNextEntry(pilot);
        }
        pilot.teleportTo(destLevel, dest3.x, dest3.y, dest3.z, pilot.getYRot(), pilot.getXRot());
        pilot.setPortalCooldown();
        // Donde se posa la nave ES la llegada a ese planeta. Se graba a mano porque el evento de arriba va silenciado (daría
        // el punto en lo alto): sin esto, Namek salía en el menú de Transmisión Instantánea pero nunca se podía ir.
        if (pilot.level() == destLevel && !destLevel.dimension().equals(Level.OVERWORLD)) {
            InstantTransmissionAttachment.get(pilot).setLastEntryPos(destLevel.dimension(), safe);
        }

        ZenkaiTriggers.MILESTONE.get().trigger(pilot, ZenkaiTriggers.Kinds.SPACE_POD_LAUNCH_USED);
    }

    /**
     * La columna con suelo sobre el nivel del mar más cercana a (x, z), preguntando al ruido (sin generar chunks) en
     * anillos de 32 bloques. Si no aparece ninguna en 2 km, la propia (x, z). Público para el gametest.
     */
    public static BlockPos nearestLand(ServerLevel level, int x, int z) {
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        for (int radius = 0; radius <= 2048; radius += 32) {
            int samples = radius == 0 ? 1 : Math.max(8, radius / 16);
            for (int i = 0; i < samples; i++) {
                double angle = Math.PI * 2 * i / samples;
                int px = x + (int) Math.round(Math.cos(angle) * radius);
                int pz = z + (int) Math.round(Math.sin(angle) * radius);
                int floor = generator.getBaseHeight(px, pz, Heightmap.Types.OCEAN_FLOOR_WG, level, source.randomState());
                if (floor > generator.getSeaLevel() + 1) return new BlockPos(px, 0, pz);
            }
        }
        return new BlockPos(x, 0, z);
    }

    /** Heightmap de verdad en (x, z) — NO el atajo barato de {@code Level#getHeight}, que solo
     *  mira si el chunk YA está cargado ({@code hasChunk}) y, si no, devuelve directamente
     *  {@code getMinBuildHeight()} sin generar nada (verificado leyendo el fuente real de
     *  NeoForm, `Level.getHeight(Heightmap.Types, int, int)`). Bug real reportado por el
     *  usuario: al viajar a una columna que el servidor nunca había cargado (cualquier X/Z
     *  lejos de spawn en un mundo nuevo, que es justo el caso normal de esta nave), el
     *  heightmap "veía" el fondo del mundo y `TeleportUtil.isSafe` daba por buena esa posición
     *  (el chunk descargado también hace que `getBlockState` devuelva aire por defecto) —
     *  aparecía en el vacío y moría de caída. Forzar la generación completa del chunk con
     *  {@code getChunkAt} ANTES de leer el heightmap es la diferencia entre las dos. */
    private static BlockPos surfaceAt(ServerLevel level, int x, int z) {
        level.getChunkAt(new BlockPos(x, 0, z));
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z));
    }

    // -------------------------
    // Inmunidades: la misma regla que las nubes
    // -------------------------

    /**
     * Solo /kill y el vacío. Con 1 de vida, un golpe suelto la destruía, también en pleno viaje y dejando caer al
     * piloto. Para quitarla, agacharse y clic.
     */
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

    // -------------------------
    // Colisión sólida: el jugador puede pararse encima, igual que KintounEntity — pedido
    // explícito del usuario ("hazla tangible... así como en los kintoun").
    // -------------------------

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    // -------------------------
    // Drops / XP
    // -------------------------

    @Override
    protected int getBaseExperienceReward() {
        return 0; // sin XP
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, @NotNull DamageSource source) {
        return false; // el space pod no recibe daño de caída
    }

    @Override
    public void die(@NotNull DamageSource source) {
        if (!this.level().isClientSide && !isLoaned()) {
            this.spawnAtLocation(ModItems.SPACE_POD_ITEM.get());
        }
        super.die(source);
    }

    // -------------------------
    // Sonidos: fuera
    // -------------------------

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        // no-op
    }

    // -------------------------
    // Asiento
    // -------------------------

    @Override
    public @NotNull Vec3 getPassengerRidingPosition(@NotNull Entity passenger) {
        Vec3 off = new Vec3(0, 0.7, -0.5);
        off = off.yRot(-this.getYRot() * Mth.DEG_TO_RAD);
        return this.position().add(off);
    }

    // -------------------------
    // GeckoLib helpers
    // -------------------------

    public void triggerCloseAnimation() { triggerAnim("controller", "close"); }
    public void triggerOpenAnimation()  { triggerAnim("controller", "open");  }
    public void triggerLaunchAnimation(){ triggerAnim("controller", "launch"); }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    // -------------------------
    // Animal abstract methods
    // -------------------------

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