package com.hmc.zenkai.content.entity;

import com.hmc.zenkai.content.entity.ai.AttackTelegraph;
import com.hmc.zenkai.content.entity.ai.BlockingMob;
import com.hmc.zenkai.content.entity.ai.KiAttackGoal;
import com.hmc.zenkai.content.entity.ai.PhysicalAttackGoal;
import com.hmc.zenkai.content.entity.ai.VexStyleFlightControl;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Base de cualquier NPC de combate de Zenkai (Saibaman, Guerrero Namekiano, Sombra, ogros...) y de los
 * NPC voladores pacíficos (ángeles). Desde 2026-10-02 la IA de combate es UNIVERSAL (petición del
 * usuario: "si toca ajustar IA de combate se soluciona cada caso desde una sola pasada, lo mismo para
 * el combate volador"): {@link #registerCombatGoals} pone en un solo sitio el orden de goals ya
 * depurado con la Sombra (ki → físicas → cuerpo a cuerpo → guardia → deambular/vuelo), y el
 * BLOQUEO vive aquí (antes solo en ShadowCloneEntity). Qué usa cada NPC lo dice su ficha JSON
 * (zenkai_entities: ki_attacks, physical_attacks, melee, can_fly, can_block); la subclase solo
 * decide a quién ataca (targetSelector) y lo propio de su papel (guardar un puesto, dar vueltas).
 */
public abstract class ZenkaiDefaultMob extends PathfinderMob implements GeoEntity, AttackTelegraph, BlockingMob {

    private static final Logger LOGGER = LoggerFactory.getLogger("Zenkai-CombatAI");

    /** Guardia sincronizada al cliente (la anima el controlador "Block"). */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_TRANSFORMING =
            net.minecraft.network.syncher.SynchedEntityData.defineId(ZenkaiDefaultMob.class,
                    net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);

    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_BLOCKING =
            net.minecraft.network.syncher.SynchedEntityData.defineId(ZenkaiDefaultMob.class,
                    net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);

    /** Reducción de daño en guardia. Los mobs no tienen la skill ki_block del jugador: número fijo
     *  a medio camino de su curva (0.80 sin skill .. 0.50 a nivel 5). Antes vivía en la Sombra. */
    private static final double BLOCK_DAMAGE_MULTIPLIER = 0.65;

    /** Con ki Y físicas: por encima de esta distancia, ki; por debajo, físicas (ver el javadoc de
     *  KiAttackGoal/PhysicalAttackGoal: minRange/engageRange). Sin esto, con muchos ki de cooldown
     *  corto ganaba ki SIEMPRE aunque el objetivo estuviera pegado (visto en juego con la Sombra). */
    private static final double KI_PHYSICAL_SWITCH_DISTANCE = 10.0;

    /** Ya completó alguna fase de transformación. La fase solo existe en el servidor: esto la refleja en el cliente. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_TRANSFORMED =
            net.minecraft.network.syncher.SynchedEntityData.defineId(ZenkaiDefaultMob.class,
                    net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);

    public boolean isTransformedForm() { return this.entityData.get(DATA_TRANSFORMED); }

    /**
     * Color del aura al transformarse (RGB). Regla: quien se transforma saca aura, así que el valor de partida es un blanco
     * y cada personaje solo cambia el tono. Guía: combate/auras.md.
     */
    public int transformAuraRgb() { return 0xE8F6FF; }

    /** Si ahora mismo se le ve el aura. */
    public boolean showsAura() { return isTransforming(); }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_BLOCKING, false);
        builder.define(DATA_TRANSFORMING, false);
        builder.define(DATA_TRANSFORMED, false);
    }

    /** En plena animación de transformación (TransformationGoal). Sincronizado: lo anima el controlador
     *  "Transform" y lo lee el Ki Sense. Mientras dura el mob es invulnerable. */
    public boolean isTransforming() { return this.entityData.get(DATA_TRANSFORMING); }

    public void setTransforming(boolean transforming) { this.entityData.set(DATA_TRANSFORMING, transforming); }

    /** La ficha JSON de este mob, o null. */
    public com.hmc.zenkai.feature.combat.entity.EntityStatDef statDef() { return EntityStatsManager.get(entityId()); }

    @Override
    public boolean isInvulnerableTo(@NotNull DamageSource source) {
        if (isTransforming() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        // Autodetonación ya pegada a su víctima (NpcTraits): nada la para.
        if (traits.invulnerable() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public void setBlocking(boolean blocking) { this.entityData.set(DATA_BLOCKING, blocking); }

    @Override
    public boolean isBlockingNow() { return this.entityData.get(DATA_BLOCKING); }

    @Override
    public double blockDamageMultiplier() { return BLOCK_DAMAGE_MULTIPLIER; }

    /** Tipos de goal de combate que una subclase puede apagar por completo (ver
     *  {@link #combatGoalAllowed}). */
    public static final String GOAL_KI = "ki", GOAL_PHYSICAL = "physical",
            GOAL_MELEE = "melee", GOAL_BLOCK = "block";

    /**
     * Permiso para que un goal de combate EMPIECE. Siempre true salvo en el muñeco de pruebas
     * (ShadowCloneEntity con guion de "/zenkai debug dummy"), que apaga los goals que no le tocan
     * para hacer solo la acción pedida. Cada goal lo consulta al principio de canUse().
     */
    public boolean combatGoalAllowed(String kind) { return true; }

    /** Lo que de verdad consultan las metas de combate al empezar: el permiso de la subclase Y no estar ocupado con un rasgo
     *  (regenerando o autodetonándose, ver NpcTraits). Final para que una subclase que sobreescriba combatGoalAllowed (la Sombra
     *  con guion) no se salte el segundo. */
    public final boolean mayStartCombatGoal(String kind) {
        return !traits.busy() && combatGoalAllowed(kind);
    }

    // ── Rasgos de combate (NpcTraits, 2026-11-27): ki infuse, parry, regenerar, autodetonarse ──
    private final com.hmc.zenkai.content.entity.ai.NpcTraits traits = new com.hmc.zenkai.content.entity.ai.NpcTraits(this);
    /** Rasgos propios de ESTA instancia en vez de los de la ficha (la Sombra los toma de su dueño); null = los de la ficha. */
    private com.hmc.zenkai.feature.combat.entity.NpcTraitDef traitOverride;
    /** Color del brillo del ki infuse de esta instancia (-1 = el del primer ataque de ki de su ficha). */
    private int infuseColorOverride = -1;

    public com.hmc.zenkai.content.entity.ai.NpcTraits traits() { return traits; }

    public com.hmc.zenkai.feature.combat.entity.NpcTraitDef traitDef() {
        return traitOverride != null ? traitOverride : EntityStatsManager.traits(entityId());
    }

    public void setTraitOverride(com.hmc.zenkai.feature.combat.entity.NpcTraitDef def, int infuseColor) {
        this.traitOverride = def;
        this.infuseColorOverride = infuseColor;
    }

    /** ¿Ocupado con un rasgo? (El cerebro de vuelo no conduce y las metas no empiezan.) */
    public boolean traitsBusy() { return traits.busy(); }

    /** Multiplicador del daño de su melee por el ki infuse (CombatZenkaiHooks, rama de entidad). */
    public double traitMeleeFactor() { return traits.meleeFactor(traitDef()); }

    /** ¿Puede parar golpes? Kiai en el kit (lo de siempre) o "can_parry" en sus rasgos. */
    public boolean canParry() { return knowsKiai() || traitDef().canParry(); }

    public int infuseColor() {
        if (infuseColorOverride >= 0) return infuseColorOverride;
        var def = EntityStatsManager.get(entityId());
        if (def != null && def.hasKiAttacks()) return def.kiAttacks().get(0).rgb();
        return 0x9FD8FF;
    }

    /** El selector de metas, para que NpcTraits pare las que corren. */
    public net.minecraft.world.entity.ai.goal.GoalSelector goalSelectorView() { return goalSelector; }

    /** ¿Sabe ponerse en guardia? "moveset.can_block" de su ficha. */
    public boolean canBlock() {
        var def = EntityStatsManager.get(entityId());
        return def != null && def.canBlock();
    }

    /**
     * La IA de combate entera, igual para cualquier NPC — llamar desde registerGoals() y luego
     * añadir solo lo propio (objetivos, puesto de guardia...). Prioridades:
     * <ol start="0">
     *   <li>Flotar en el agua y, si la ficha trae "transformation", transformarse por vida.</li>
     *   <li>Ki (si la ficha trae ki_attacks).</li>
     *   <li>Físicas (si trae physical_attacks).</li>
     *   <li>Cuerpo a cuerpo (si "melee" no es false).</li>
     *   <li>Guardia (si "can_block"; sin flags, corre en paralelo).</li>
     *   <li>(5-6 libres para la subclase.)</li>
     *   <li>Deambular: en vuelo si "can_fly", andando si no.</li>
     *   <li>Mirar a jugadores / alrededor.</li>
     * </ol>
     * Ki y físicas van POR DELANTE del cuerpo a cuerpo a propósito: con el melee delante, al
     * recalcular su camino desalojaba a ki/físicas a mitad de la carga y nunca disparaban
     * (encontrado con la Sombra). El melee usa followingTargetEvenIfNotSeen=false por la misma
     * razón (con true no suelta MOVE/LOOK nunca). Si la ficha trae ki y físicas, se reparten por
     * distancia (KI_PHYSICAL_SWITCH_DISTANCE).
     *
     * @param speed velocidad de persecución; las físicas van un 15 % más rápido (cierran distancia).
     */
    protected void registerCombatGoals(double speed) {
        var def = EntityStatsManager.get(entityId());
        boolean ki = def != null && def.hasKiAttacks();
        boolean phys = def != null && def.hasPhysicalAttacks();
        boolean split = ki && phys;

        this.goalSelector.addGoal(0, new net.minecraft.world.entity.ai.goal.FloatGoal(this));
        if (def != null && def.hasTransformation()) {
            this.goalSelector.addGoal(0, new com.hmc.zenkai.content.entity.ai.TransformationGoal(this, def.transformations()));
        }
        if (ki) addKiAttackGoalIfDefined(1, speed, split ? KI_PHYSICAL_SWITCH_DISTANCE : 0.0);
        if (phys) addPhysicalAttackGoalIfDefined(2, speed * 1.15, split ? KI_PHYSICAL_SWITCH_DISTANCE : Double.MAX_VALUE);
        if (def == null || def.movesetMelee()) {
            this.goalSelector.addGoal(3, new com.hmc.zenkai.content.entity.ai.ZenkaiMeleeAttackGoal(this, speed, false));
        }
        if (def != null && def.canBlock()) {
            this.goalSelector.addGoal(4, new com.hmc.zenkai.content.entity.ai.BlockHabitGoal<>(this));
        }
        if (def != null && def.canFly()) {
            addFlightWanderGoalIfCanFly(7, speed);
        } else {
            this.goalSelector.addGoal(7, new net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal(this, speed * 0.7));
        }
        this.goalSelector.addGoal(8, new net.minecraft.world.entity.ai.goal.LookAtPlayerGoal(this,
                net.minecraft.world.entity.player.Player.class, 8.0F));
        this.goalSelector.addGoal(8, new net.minecraft.world.entity.ai.goal.RandomLookAroundGoal(this));
    }

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    /** AttackTelegraph: ¿en pleno wind-up de un ataque real ahora mismo? Puesto por
     *  KiAttackGoal/PhysicalAttackGoal.start()/stop() — no sincronizado, solo se lee server-side
     *  (BlockHabitGoal del objetivo). */
    private boolean windingUp = false;

    @Override
    public void setWindingUp(boolean windingUp) { this.windingUp = windingUp; }

    @Override
    public boolean isWindingUp() { return windingUp; }

    /** Lo que sube su PL por el ataque de ki que está cargando (KiAttackGoal); 1 si no carga ninguno. Solo servidor. */
    private double chargeSurge = 1.0;

    public void setChargeSurge(double surge) { this.chargeSurge = surge; }
    public double chargeSurge() { return chargeSurge; }

    /** gameTime a partir de la cual se permite EMPEZAR un nuevo wind-up (ki o físico) —
     *  compartido entre KiAttackGoal y PhysicalAttackGoal para que no se turnen sin respiro
     *  apenas termina uno (pendiente real de la sesión anterior: "el ciclo ki/físicas
     *  turnándose demasiado rápido"). Cada uno lo consulta en canUse() y lo actualiza en fire(). */
    private long nextActionAt = 0;

    public boolean isActionOnCooldown() { return level().getGameTime() < nextActionAt; }

    public void markActionUsed(int breathingRoomTicks) {
        nextActionAt = level().getGameTime() + breathingRoomTicks;
        if (airBrain != null) airBrain.onAttack();
    }

    private long plantedUntil = Long.MIN_VALUE;

    /** Se queda quieto en el aire estos ticks (carga o sostiene un haz): el cerebro de vuelo frena en vez de orbitar. */
    public void plant(int ticks) { plantedUntil = Math.max(plantedUntil, level().getGameTime() + ticks); }

    public boolean isPlanted() { return level().getGameTime() < plantedUntil; }

    /** Cerebro del vuelo de combate (P3.1, content/entity/ai/AirCombatBrain): solo para fichas con can_fly; null si no. */
    private com.hmc.zenkai.content.entity.ai.AirCombatBrain airBrain;

    /** ¿Conduce el cerebro de vuelo de combate este tick? Lo consulta VexStyleFlightControl para no empujar a la vez. */
    public boolean airBrainDriving() { return airBrain != null && airBrain.driving(); }

    /** El cerebro de vuelo de combate (null si la ficha no vuela). Para el gametest. */
    public com.hmc.zenkai.content.entity.ai.AirCombatBrain airBrain() { return airBrain; }

    /** Hook: ¿puede conducir ahora el cerebro de vuelo de combate? La Sombra lo apaga mientras ejecuta un guion de depuración
     *  (quieta, seguir, huir: /zenkai debug dummy), que mueve al muñeco por su cuenta. */
    protected boolean airBrainAllowed() { return true; }

    // ── Volador DE COMBATE (moveset.combat_flight, 2026-11-26): anda, despega cuando su objetivo está en el aire y aterriza al
    // acabar. Canon: Saibaman y guerreros de Namek vuelan para pelear, no van flotando por la aldea. Antes, volar el jugador
    // era una forma gratis de ganarles: no podían seguirle.
    /** Ticks seguidos con el objetivo en el aire antes de despegar (un salto no cuenta). */
    private static final int TAKEOFF_AFTER = 8;
    /** Ticks seguidos con el objetivo en el suelo, o sin objetivo, antes de aterrizar. Histéresis larga a propósito: un
     *  jugador que toca el suelo un momento no debe hacer subir y bajar al NPC. */
    private static final int LAND_AFTER_GROUNDED = 100, LAND_AFTER_NO_TARGET = 60;
    /** Tope del descenso; si no toca suelo antes (vacío, agua), suelta la gravedad igualmente. */
    private static final int LANDING_MAX_TICKS = 120;
    private boolean combatAirborne;
    private boolean combatLanding;
    private int targetAirTicks, groundedTicks, landingTicks;

    /** ¿Es un volador de combate (no un volador permanente)? */
    public boolean isCombatFlyer() {
        var def = EntityStatsManager.get(entityId());
        return (def == null || !def.canFly()) && EntityStatsManager.combatFlight(entityId());
    }

    /** ¿Está en el aire por una pelea ahora mismo? (despegado o bajando.) */
    public boolean isCombatAirborne() { return combatAirborne; }

    /** ¿Está bajando para aterrizar? (El cerebro de vuelo no conduce mientras tanto.) */
    public boolean isCombatLanding() { return combatLanding; }

    /** ¿Su objetivo está en el aire? Un jugador volando, o cualquiera a más de 2 bloques del suelo. */
    private static boolean targetAirborne(LivingEntity t) {
        if (t instanceof net.minecraft.world.entity.player.Player p && p.getAbilities().flying) return true;
        if (t.onGround() || t.isInWater() || t.isPassenger()) return false;
        BlockPos below = t.blockPosition();
        for (int i = 0; i < 3; i++) {
            below = below.below();
            if (!t.level().getBlockState(below).getCollisionShape(t.level(), below).isEmpty()) return false;
        }
        return true;
    }

    private void tickCombatFlight() {
        LivingEntity t = getTarget();
        boolean hasTarget = t != null && t.isAlive() && distanceTo(t) <= com.hmc.zenkai.content.entity.ai.AirCombatBrain.MAX_RANGE;
        boolean tAir = hasTarget && targetAirborne(t);

        if (combatLanding) {
            // Si el objetivo vuelve a subir a mitad del descenso, se queda arriba.
            if (tAir) {
                combatLanding = false;
                groundedTicks = 0;
                logFlight("vuelve a subir");
                return;
            }
            landingTicks++;
            fallDistance = 0f;
            Vec3 v = getDeltaMovement();
            setDeltaMovement(v.x * 0.8, Math.max(-0.45, Math.min(v.y, -0.15)), v.z * 0.8);
            if (onGround() || isInWater() || landingTicks > LANDING_MAX_TICKS) {
                combatAirborne = false;
                combatLanding = false;
                setNoGravity(false);
                fallDistance = 0f;
                refreshFlightNavigation();
                logFlight("aterriza");
            }
            return;
        }

        if (!combatAirborne) {
            targetAirTicks = tAir ? targetAirTicks + 1 : 0;
            if (targetAirTicks >= TAKEOFF_AFTER && !isTransforming() && !isPassenger()) {
                combatAirborne = true;
                groundedTicks = 0;
                targetAirTicks = 0;
                setNoGravity(true);
                refreshFlightNavigation();
                // Despegue: un salto hacia arriba; el cerebro toma el control en el tick siguiente.
                setDeltaMovement(getDeltaMovement().add(0, 0.6, 0));
                logFlight("despega");
            }
            return;
        }

        groundedTicks = hasTarget ? (tAir ? 0 : groundedTicks + 1) : groundedTicks + 1;
        int limit = hasTarget ? LAND_AFTER_GROUNDED : LAND_AFTER_NO_TARGET;
        if (groundedTicks >= limit) {
            combatLanding = true;
            landingTicks = 0;
            logFlight(hasTarget ? "baja: el objetivo sigue en el suelo" : "baja: sin objetivo");
        }
    }

    /** Navegación y control de movimiento acordes con canFlyNow(); para el cambio en caliente se para la ruta en curso
     *  (las metas la recalculan con la navegación nueva, que piden de nuevo a getNavigation() cada vez). */
    private void refreshFlightNavigation() {
        this.navigation.stop();
        refreshNavigationType();
    }

    private void logFlight(String what) {
        if (com.hmc.zenkai.util.DevTelemetry.npcAir) {
            com.hmc.zenkai.util.DevTelemetry.log("ZNPC", "{}#{} {} en {},{},{} objetivo={}", entityId().getPath(), getId(), what,
                    (int) getX(), (int) getY(), (int) getZ(), getTarget() == null ? "-" : getTarget().getName().getString());
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        traits.tick(traitDef());
        var def = EntityStatsManager.get(entityId());
        if (def == null) return;
        // Velocidad por estadísticas (P2.10): mismo factor que el jugador, en tierra solo mientras pelea.
        if (tickCount % 10 == 0) com.hmc.zenkai.feature.combat.entity.NpcSpeed.tickGround(this);
        boolean combatFlyer = isCombatFlyer();
        if (combatFlyer) tickCombatFlight();
        if (!def.canFly() && !combatFlyer) return;
        if (!airBrainAllowed()) {
            airBrain = null;
            return;
        }
        if (airBrain == null) airBrain = new com.hmc.zenkai.content.entity.ai.AirCombatBrain(this);
        airBrain.tick(EntityStatsManager.airCombat(entityId()));
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && airBrain != null && !level().isClientSide()) airBrain.onHurt();
        if (hurt && !level().isClientSide()) traits.onHurt(amount);
        return hurt;
    }

    protected ZenkaiDefaultMob(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
        // Lectura DIRECTA del JSON (no del hook overridable canFlyNow()) — ver su javadoc para
        // el porqué: esto corre dentro del constructor de Mob, antes de que el constructor de
        // cualquier subclase (p. ej. ShadowCloneEntity.flightAllowed) se haya inicializado.
        if (EntityStatsManager.get(entityId()) != null && EntityStatsManager.get(entityId()).canFly()) {
            this.moveControl = new VexStyleFlightControl(this);
        }
    }

    private ResourceLocation entityId() {
        return BuiltInRegistries.ENTITY_TYPE.getKey(getType());
    }

    /** Vuelo estilo Vex disparado por "moveset.can_fly" en el JSON (ver ModEntityStatsProvider/
     *  EntityStatDef) — generaliza lo que antes solo tenía ShadowCloneEntity hardcodeado. Igual
     *  que Vex.createNavigation: FlyingPathNavigation de verdad (pathing 3D), no solo estética. */
    @Override
    protected @NotNull PathNavigation createNavigation(@NotNull Level level) {
        var def = EntityStatsManager.get(entityId());
        if (def != null && def.canFly()) {
            FlyingPathNavigation nav = new FlyingPathNavigation(this, level);
            nav.setCanOpenDoors(false);
            nav.setCanFloat(true);
            return nav;
        }
        return super.createNavigation(level);
    }

    /** Hook OVERRIDABLE: ¿vuela AHORA MISMO? Por defecto, la capacidad estructural del JSON —
     *  ShadowCloneEntity lo sobreescribe para además exigir que el dueño tenga la skill fly (ver
     *  su javadoc). A diferencia de createNavigation()/el constructor (que leen el JSON directo),
     *  este SÍ es seguro de llamar desde tick() (ya construido por completo para entonces) y es la
     *  única vía correcta de gatear el vuelo por-instancia sin poder cambiar el tipo de
     *  PathNavigation ya instalado. Público: KiAttackGoal/PhysicalAttackGoal lo consultan para
     *  saber si ESTE mob puede de verdad cerrar distancia con un objetivo en el aire. */
    public boolean canFlyNow() {
        var def = EntityStatsManager.get(entityId());
        if (def != null && def.canFly()) return true;
        // Volador de combate: solo mientras está en el aire por una pelea (ver tickCombatFlight).
        return combatAirborne;
    }

    /** Reevalúa qué PathNavigation Y qué MoveControl debería tener este mob AHORA MISMO (según
     *  canFlyNow(), el gate por-instancia — no la capacidad estática del JSON que ya decidió
     *  createNavigation()/el constructor) y los reinstala si no coinciden. Necesario para el caso
     *  Shadow: el constructor instala FlyingPathNavigation + VexStyleFlightControl porque el JSON
     *  dice can_fly:true, pero setFlightAllowed(false) (el dueño sin la skill) llega DESPUÉS —
     *  sin este swap, la Sombra se queda para siempre con la pareja de vuelo aunque nunca vaya a
     *  volar de verdad:
     *  - FlyingPathNavigation (pensada para Vex/Bee, sin asistencia de "subir 1 bloque" como
     *    GroundPathNavigation) es incapaz de perseguir por terreno normal con escalones — "no
     *    puede subir bloques", confirmado jugando.
     *  - Bug real encontrado DESPUÉS, más grave: esta función SOLO cambiaba `navigation`, nunca
     *    `moveControl` — así que aunque `navigation` pasara a GroundPathNavigation, el mob seguía
     *    con `VexStyleFlightControl` (empuja velocidad DIRECTA hacia el punto deseado, ver su
     *    javadoc) en vez del `MoveControl` vainilla que `GroundPathNavigation` espera (gira hacia
     *    el objetivo y avanza con `zza`, no con un vector delta crudo) — con la pareja
     *    desemparejada, el mob podía quedarse efectivamente INMÓVIL en vez de solo "sin subir
     *    escalones". Ahora ambos se reevalúan juntos.
     *  Seguro de llamar justo tras spawnear, ANTES de addFreshEntity — cambiar la navegación/el
     *  MoveControl mientras un Goal ya los está usando activamente no está probado. */
    protected void refreshNavigationType() {
        boolean shouldFly = canFlyNow();

        boolean isFlyingNav = this.navigation instanceof FlyingPathNavigation;
        if (shouldFly != isFlyingNav) {
            if (shouldFly) {
                FlyingPathNavigation nav = new FlyingPathNavigation(this, level());
                nav.setCanOpenDoors(false);
                nav.setCanFloat(true);
                this.navigation = nav;
            } else {
                this.navigation = new net.minecraft.world.entity.ai.navigation.GroundPathNavigation(this, level());
            }
        }

        boolean hasFlightControl = this.moveControl instanceof VexStyleFlightControl;
        if (shouldFly != hasFlightControl) {
            this.moveControl = shouldFly
                    ? new VexStyleFlightControl(this)
                    : new net.minecraft.world.entity.ai.control.MoveControl(this);
        }
    }

    /** Espejo de addKiAttackGoalIfDefined/addPhysicalAttackGoalIfDefined para el deambular en
     *  vuelo (WaterAvoidingRandomFlyingGoal) — se añade sin condición runtime porque
     *  WaterAvoidingRandomFlyingGoal no sabe consultar canFlyNow() por sí sola; si el vuelo está
     *  denegado en caliente (Sombra sin la skill del dueño), setNoGravity nunca se reafirma (ver
     *  tick()) y este goal simplemente no consigue despegar — igual de inofensivo que cualquier
     *  otro goal de movimiento con un mob sin gravedad negada. */
    protected void addFlightWanderGoalIfCanFly(int priority, double speed) {
        var def = EntityStatsManager.get(entityId());
        if (def != null && def.canFly()) {
            this.goalSelector.addGoal(priority, new WaterAvoidingRandomFlyingGoal(this, speed));
        }
    }

    @Override
    public @NotNull AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        registerZenkaiControllers(controllers);
    }

    /** Clip de reacción que toca ahora, o null. Lo pone el cliente al arrancar: solo él sabe quién está sujeto, volando o vencido. */
    public static java.util.function.Function<ZenkaiDefaultMob, RawAnimation> clientReaction = m -> null;

    /** Trigger del chorro de ki (Ráfaga) en {@link #PHYS_CONTROLLER}. */
    public static final String KI_STREAM = "ki_stream";

    /** Sets de animación de ki del jugador que tienen clip en zenkai_animations (ki_attack_1..9). */
    public static final int KI_ANIM_SETS = 9;

    /** Nombre del trigger de carga de ki del set {@code set} en el controlador "KiAttack". */
    public static String kiChargeAnim(int set) { return "ki_charge_" + com.hmc.zenkai.feature.technique.TechniqueAnimSet.clamp(set); }

    /** Nombre del trigger de disparo de ki del set {@code set} en el controlador "KiAttack". */
    public static String kiShootAnim(int set) { return "ki_shoot_" + com.hmc.zenkai.feature.technique.TechniqueAnimSet.clamp(set); }

    private void registerZenkaiControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(ZenkaiCommonAnimations.genericWalkController(this));
        // Melee/ki/físicas en UN controlador triggereado: 'triggerAnim' reinicia siempre, así
        // que ya no se queda pegado como el de 'swinging'. Las 4 físicas reproducen el clip REAL
        // (zenkai.phys_*, copiado tal cual de player_animations/phys_*.animation.json — ver
        // PhysicalAttackGoal) por el motor NATIVO de GeckoLib, no un sampler a mano.
        AnimationController<ZenkaiDefaultMob> kiAttack = new AnimationController<>(
                this, "KiAttack", 5, state -> PlayState.STOP);
        // Ki = los clips del JUGADOR (ki_attack_1..9 copiados tal cual en zenkai_animations, 2026-11-28): carga y sobrecarga
        // en bucle mientras dura el wind-up, y el disparo al soltar. Antes "ki_charge"/"ki_shoot" apuntaban a claves que no
        // existían y el NPC disparaba sin moverse.
        for (int set = 1; set <= KI_ANIM_SETS; set++) {
            kiAttack.triggerableAnim(kiChargeAnim(set), RawAnimation.begin()
                    .thenPlay("zenkai.ki_attack_" + set + "_charge").thenLoop("zenkai.ki_attack_" + set + "_overcharge"));
            kiAttack.triggerableAnim(kiShootAnim(set), RawAnimation.begin()
                    .thenPlay("zenkai.ki_attack_" + set + "_release"));
        }
        controllers.add(kiAttack
                .triggerableAnim("strike",         ZenkaiCommonAnimations.ATTACK_STRIKE)
        );
        // Técnicas físicas en su PROPIO controlador con transición de 1 tick (2026-11-29, revisión de NPC de P4.3): en
        // "KiAttack", con 5 ticks de transición, el barrage se veía golpear hacia el tick 7 y dañaba en el 12 (los tres golpes
        // juntos), y el heavy blow ~2 ticks tarde. Ahora PhysicalAttackGoal lanza el clip de modo que su fotograma de contacto
        // (AnimTimeline, el mismo "contact" del clip del jugador) caiga en el tick del daño. Mismo arreglo que el golpe básico.
        controllers.add(new AnimationController<>(this, PHYS_CONTROLLER, 1, state -> PlayState.STOP)
                .triggerableAnim("phys_dash_punch", ZenkaiCommonAnimations.PHYS_DASH_PUNCH)
                .triggerableAnim("phys_heavy_blow_charge", ZenkaiCommonAnimations.PHYS_HEAVY_BLOW_CHARGE)
                .triggerableAnim("phys_heavy_blow", ZenkaiCommonAnimations.PHYS_HEAVY_BLOW)
                .triggerableAnim("phys_barrage",    ZenkaiCommonAnimations.PHYS_BARRAGE)
                .triggerableAnim("phys_kiai",       ZenkaiCommonAnimations.PHYS_KIAI)
                .triggerableAnim("fusion_receive",  RawAnimation.begin().thenPlayAndHold("zenkai.fusion_receive"))
                .triggerableAnim(KI_STREAM, RawAnimation.begin().thenLoop("zenkai.ki_stream"))
                .triggerableAnim(kiShootAnim(1), RawAnimation.begin().thenPlay("zenkai.ki_attack_1_release"))
                .triggerableAnim(kiShootAnim(2), RawAnimation.begin().thenPlay("zenkai.ki_attack_2_release")));
        // Golpe básico = el del jugador (puño, puño de la otra mano, puño, patada de remate): ver startMeleeSwing. Controlador
        // PROPIO con transición de 1 tick (2026-11-28, reporte del usuario: «primero se recibe el golpe y luego hace la
        // animación»): en "KiAttack", con 5 ticks de transición, GeckoLib mezclaba 5 ticks hacia el primer fotograma ANTES de
        // empezar el clip, y el puño llegaba al frente ~7 ticks después del daño.
        controllers.add(new AnimationController<>(this, MELEE_CONTROLLER, 1, state -> PlayState.STOP)
                .triggerableAnim("punch_r",         ZenkaiCommonAnimations.PHYS_PUNCH_R)
                .triggerableAnim("punch_l",         ZenkaiCommonAnimations.PHYS_PUNCH_L)
                .triggerableAnim("kick",            ZenkaiCommonAnimations.PHYS_KICK));

        // Bloqueo: en cualquier NPC (universal desde 2026-10-02). Predicado, no trigger: mientras
        // isBlockingNow() (sincronizado) sea true reproduce/mantiene zenkai.block (clip real,
        // "hold_on_last_frame"); en cuanto deja de bloquear, STOP. Un mob sin can_block nunca
        // pone isBlockingNow a true, así que el controlador simplemente no hace nada. Se registra
        // siempre (y no según la ficha) porque esto corre también en el cliente, que no tiene por
        // qué tener la ficha JSON cargada.
        // Transformación: predicado sobre el dato sincronizado, como el bloqueo. STOP al terminar.
        controllers.add(new AnimationController<>(this, "Transform", 5,
                state -> isTransforming()
                        ? state.setAndContinue(ZenkaiCommonAnimations.TRANSFORMATION_MOB)
                        : PlayState.STOP));

        controllers.add(new AnimationController<>(this, "Block", 5,
                state -> isBlockingNow()
                        ? state.setAndContinue(ZenkaiCommonAnimations.ZENKAI_BLOCK)
                        : PlayState.STOP));

        // Parry: por encima de la guardia y del golpe que estuviera dando. Sin él se veían el destello y el empujón, y el NPC quieto.
        controllers.add(new AnimationController<>(this, PARRY_CONTROLLER, 1, state -> PlayState.STOP)
                .triggerableAnim(PARRY, RawAnimation.begin().thenPlay("zenkai.parry")));

        // Lo que le hacen al cuerpo (sujeto, tirón, lanzado, vencido en un choque): el último, para que mande sobre los demás.
        controllers.add(new AnimationController<>(this, "Reaction", 2, state -> {
            RawAnimation clip = clientReaction.apply(this);
            return clip == null ? PlayState.STOP : state.setAndContinue(clip);
        }));
    }

    /** Un mob que puede volar AHORA MISMO no debería morir de caída al perder el vuelo un
     *  instante (p. ej. sobrecarga momentánea) ni tomar daño de caída normal mientras vuela —
     *  pedido explícito del usuario. Gateado por canFlyNow(), no por la capacidad estructural del
     *  JSON: la Sombra sin la skill fly del dueño SÍ debe tomar daño de caída normal, como
     *  cualquier mob terrestre. */
    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, @NotNull DamageSource source) {
        if (canFlyNow()) return false;
        return super.causeFallDamage(fallDistance, multiplier, source);
    }

    /** Ticks que duran los golpes básicos (phys_punch_r/l 0,3 s y phys_kick 0,38 s en zenkai_animations.animation.json,
     *  copiados de player_animations) — server-side no se puede leer ese archivo de cliente: aquí no hay TechniqueDef del
     *  que tirar porque es melee vainilla, no una técnica. Si se retocan los clips en Blockbench, actualizar estos números. */
    private static final int MELEE_PUNCH_ANIM_TICKS = 6;
    private static final int MELEE_KICK_ANIM_TICKS = 8;
    /** Ticks desde que arranca el clip hasta el fotograma de CONTACTO (zenkai_timeline.contact de phys_punch_r/l 0,12 s y
     *  phys_kick 0,15 s, redondeado al alza) más el tick de transición del controlador "Melee". Mismo aviso que arriba. */
    private static final int MELEE_PUNCH_CONTACT_TICKS = 4;
    private static final int MELEE_KICK_CONTACT_TICKS = 5;
    /** Margen de alcance al aplicar un golpe ya iniciado: el objetivo puede haberse movido un poco durante el gesto. */
    private static final double MELEE_LATE_REACH = 0.75;
    /** Controlador GeckoLib de los golpes básicos. */
    public static final String MELEE_CONTROLLER = "Melee";
    /** Controlador GeckoLib de las técnicas físicas (transición de 1 tick; ver registerZenkaiControllers). */
    public static final String PHYS_CONTROLLER = "Phys";
    private static final String PARRY_CONTROLLER = "Parry", PARRY = "parry";

    /** El gesto de apartar el golpe, el mismo clip del jugador ({@code tools/sync_npc_clips.py}). */
    public void playParry() { triggerAnim(PARRY_CONTROLLER, PARRY); }

    /** Golpe básico iniciado esperando su fotograma de contacto (solo servidor; no va a NBT). */
    @Nullable
    private LivingEntity pendingMeleeTarget;
    private long pendingMeleeAt;
    /** true mientras se aplica un golpe ya animado (startMeleeSwing): doHurtTarget no vuelve a lanzar el clip. */
    private boolean applyingSwungHit;

    /** Contador de la cadena de golpes básicos (como BasicStrikeAnim del jugador) y último golpe, para reiniciarla. */
    private int strikeCounter;
    private long lastStrikeAt = -1000;

    /** gameTime hasta la cual el swing de melee sigue "sonando" — ver isMeleeStrikePlaying()/
     *  ZenkaiMeleeAttackGoal.isInterruptable(). */
    private long meleeStrikeProtectedUntil = 0;

    /** ¿Sigue reproduciéndose el swing de melee disparado en doHurtTarget() ahora mismo?
     *  Público: lo consulta {@link com.hmc.zenkai.content.entity.ai.ZenkaiMeleeAttackGoal
     *  #isInterruptable()} para que Ki/Físicas (mayor prioridad) no puedan cortarlo a mitad —
     *  la misma protección que ya tienen KiAttackGoal/PhysicalAttackGoal entre sí (ver su
     *  javadoc), que a Melee (la de menor prioridad de las tres) nunca le llegaba. */
    public boolean isMeleeStrikePlaying() {
        return level().getGameTime() < meleeStrikeProtectedUntil;
    }

    /** Melee: dispara el strike triggereado en el conjunto de clientes que ven al mob. Ya NO
     *  hace falta ningún canal alternativo para esto: cada zenkaimob de combate
     *  es GeckoLib de verdad (incluida la Sombra),
     *  así que triggerAnim SIEMPRE llega al modelo. */
    @Override
    public boolean doHurtTarget(@NotNull Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && !level().isClientSide()) {
            if (airBrain != null) airBrain.onAttack();
            // Un golpe que no pasó por startMeleeSwing (otro camino de vanilla) se anima aquí, como antes.
            if (!applyingSwungHit) playMeleeSwing();
        }
        return hit;
    }

    /**
     * Inicia un golpe básico: el clip arranca YA y el daño llega en su fotograma de contacto (tickPendingMelee). Lo llama
     * ZenkaiMeleeAttackGoal en lugar del doHurtTarget inmediato de vanilla (2026-11-28, reporte del usuario: el golpe se recibía
     * antes de verse el puño). Solo servidor.
     */
    public void startMeleeSwing(LivingEntity target) {
        boolean kick = playMeleeSwing();
        pendingMeleeTarget = target;
        pendingMeleeAt = level().getGameTime() + (meleeSwingTrigger() != null ? meleeContactTicks()
                : kick ? MELEE_KICK_CONTACT_TICKS : MELEE_PUNCH_CONTACT_TICKS);
    }

    /** Aplica el golpe pendiente al llegar su contacto, si el objetivo sigue vivo y al alcance (con un margen pequeño). */
    private void tickPendingMelee() {
        LivingEntity t = pendingMeleeTarget;
        if (t == null || level().getGameTime() < pendingMeleeAt) return;
        pendingMeleeTarget = null;
        onMeleeContact();
        if (!t.isAlive() || t.level() != level()) return;
        if (!meleeStillReaches(t)) return;
        hurtWithoutSwing(t);
    }

    /** ¿El golpe ya animado alcanza todavía a su objetivo? */
    protected boolean meleeStillReaches(LivingEntity t) {
        return getAttackBoundingBox().inflate(MELEE_LATE_REACH).intersects(t.getHitbox());
    }

    /** Daño de un golpe cuyo clip ya está sonando: doHurtTarget sin volver a lanzar el de cuerpo a cuerpo. */
    protected final boolean hurtWithoutSwing(LivingEntity t) {
        applyingSwungHit = true;
        try {
            return doHurtTarget(t);
        } finally {
            applyingSwungHit = false;
        }
    }

    /** El clip llega a su fotograma de contacto, acierte o no (para el sonido del golpe). Solo servidor. */
    protected void onMeleeContact() {}

    /**
     * Trigger del controlador {@link #MELEE_CONTROLLER} para un NPC cuyo rig NO es humanoide (cangrejos), o null para la cadena de
     * puños y patada. El daño llega a los {@link #meleeContactTicks()}: el contacto de su clip tiene que caer ahí.
     */
    @Nullable
    protected String meleeSwingTrigger() { return null; }

    /** Con clip propio: ticks desde que arranca hasta que pega, contando el tick de transición. De serie, los de un puño (0,2 s). */
    protected int meleeContactTicks() { return MELEE_PUNCH_CONTACT_TICKS; }

    /** Con clip propio: lo que dura, para que ki y físicas no lo corten. */
    protected int meleeSwingTicks() { return MELEE_KICK_ANIM_TICKS; }

    /**
     * REGLA (decisión del usuario, 2026-11-27): los NPC golpean con las MISMAS animaciones que el jugador y en el mismo orden que
     * BasicStrikeAnim: puño de la mano principal, puño de la otra, puño… y patada de remate cada combo.finisher_every golpes; la
     * cadena se reinicia tras combo.window_ticks sin golpear. Antes era un único "attack.strike" de brazo.
     * @return true si este golpe es la patada.
     */
    private boolean playMeleeSwing() {
        String own = meleeSwingTrigger();
        if (own != null) {
            triggerAnim(MELEE_CONTROLLER, own);
            meleeStrikeProtectedUntil = level().getGameTime() + meleeSwingTicks();
            return false;
        }
        long now = level().getGameTime();
        if (now - lastStrikeAt > com.hmc.zenkai.config.ServerConfig.comboWindowTicks()) strikeCounter = 0;
        lastStrikeAt = now;
        int every = com.hmc.zenkai.config.ServerConfig.comboFinisherEvery();
        boolean kick = every > 0 && strikeCounter % every == every - 1;
        String anim = kick ? "kick" : (strikeCounter % 3 == 1 ? "punch_l" : "punch_r");
        strikeCounter = every > 0 ? (strikeCounter + 1) % every : strikeCounter + 1;
        triggerAnim(MELEE_CONTROLLER, anim);
        meleeStrikeProtectedUntil = now + (kick ? MELEE_KICK_ANIM_TICKS : MELEE_PUNCH_ANIM_TICKS);
        return kick;
    }

    private static final net.minecraft.resources.ResourceLocation CHASE_RANGE_ID =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "chase_range");

    /** Con un objetivo YA fijado lo sigue hasta {@code AirCombatBrain.MAX_RANGE}: con su alcance de detección (16-20) lo
     *  olvidaba en cuanto salías volando rápido (usuario, 2026-12-07). Detectar sigue igual de cerca. */
    private void tickChaseRange() {
        var range = getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE);
        if (range == null) return;
        double extra = com.hmc.zenkai.content.entity.ai.AirCombatBrain.MAX_RANGE - range.getBaseValue();
        if (getTarget() == null || extra <= 0) {
            range.removeModifier(CHASE_RANGE_ID);
        } else if (!range.hasModifier(CHASE_RANGE_ID)) {
            range.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(CHASE_RANGE_ID, extra,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        }
    }

    /** Reafirma setNoGravity si canFlyNow() — igual que hacía Vex.tick()/ShadowCloneEntity antes
     *  de generalizarse aquí; por si algo más lo resetea. Si canFlyNow() es false (p. ej. la
     *  Sombra sin la skill fly del dueño), NO se fuerza nada: gravedad normal. */
    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            tickPendingMelee();
            if (tickCount % 5 == 0) tickChaseRange();
            if (tickCount % 10 == 0) {
                var stats = com.hmc.zenkai.feature.combat.ZenkaiStats.entityStats(this);
                this.entityData.set(DATA_TRANSFORMED, stats != null && stats.getStage() > 0);
            }
            if (canFlyNow()) {
                // Bajando: con la gravedad vanilla y el descenso que impone tickCombatFlight.
                if (!combatLanding) setNoGravity(true);
            } else if (isNoGravity() && isCombatFlyer() && !traits.busy()) {
                // Guardado en el aire (NoGravity se guarda en NBT y el estado de vuelo de combate no): suelta la gravedad.
                setNoGravity(false);
            }
        }
    }

    /** Añade el goal de ki SOLO si el datapack define ataques para esta entidad. Lo llama
     *  la subclase desde registerGoals (p. ej. un soldado de Freezer sí, el saibaman no). */
    protected void addKiAttackGoalIfDefined(int priority, double moveSpeed) {
        addKiAttackGoalIfDefined(priority, moveSpeed, 0.0);
    }

    /** minRange: ver el javadoc de KiAttackGoal — 0 = sin mínimo (comportamiento de siempre). */
    protected void addKiAttackGoalIfDefined(int priority, double moveSpeed, double minRange) {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(getType());
        var def = EntityStatsManager.get(id);
        if (def != null && def.hasKiAttacks()) {
            LOGGER.info("[Zenkai] {} registra KiAttackGoal con {} ataque(s) (prioridad {}, minRange={})",
                    id, def.kiAttacks().size(), priority, minRange);
            this.goalSelector.addGoal(priority,
                    new KiAttackGoal<>(this, def.kiAttacks(), moveSpeed, minRange));
        } else {
            LOGGER.info("[Zenkai] {} SIN ki_attacks en su EntityStatDef (def={})", id, def);
        }
    }

    /**
     * Sustituye el kit de ki y de físicas de ESTA instancia (las metas se crearon en el constructor con el de su ficha). Lo usa
     * la Sombra para pelear con las técnicas de su dueño. Mismas prioridades y reparto por distancia que registerCombatGoals.
     * Llamar antes de addFreshEntity (ninguna meta está corriendo todavía).
     */
    protected void replaceAttackGoals(java.util.List<com.hmc.zenkai.feature.combat.entity.EntityKiAttack> ki,
                                      java.util.List<com.hmc.zenkai.feature.combat.entity.EntityPhysicalAttack> phys, double speed) {
        this.goalSelector.removeAllGoals(g -> g instanceof KiAttackGoal<?> || g instanceof PhysicalAttackGoal<?>);
        boolean split = !ki.isEmpty() && !phys.isEmpty();
        if (!ki.isEmpty()) {
            this.goalSelector.addGoal(1, new KiAttackGoal<>(this, ki, speed, split ? KI_PHYSICAL_SWITCH_DISTANCE : 0.0));
        }
        if (!phys.isEmpty()) {
            this.goalSelector.addGoal(2, new PhysicalAttackGoal<>(this, phys, speed * 1.15,
                    split ? KI_PHYSICAL_SWITCH_DISTANCE : Double.MAX_VALUE));
        }
    }

    /** Tick de juego a partir del cual este mob puede volver a parar un golpe (ver ParryServer.tryMobParry). */
    private long parryReadyAt = 0L;
    public long parryReadyAt() { return parryReadyAt; }
    public void setParryReadyAt(long tick) { this.parryReadyAt = tick; }

    /**
     * ¿Sabe kiai? Una de las dos vías que habilitan al NPC para parar golpes (la otra, "can_parry" en sus rasgos; ver
     * canParry): lo decide su ficha (physical_attacks del datapack tiene una entrada "kiai"), igual que habilita su kiai en
     * combate. La Sombra que copia el kit de su dueño lo lee de ese kit (ShadowCloneEntity lo sobreescribe).
     */
    public boolean knowsKiai() {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(getType());
        var def = EntityStatsManager.get(id);
        if (def == null || !def.hasPhysicalAttacks()) return false;
        for (var a : def.physicalAttacks()) {
            if (a.type() == com.hmc.zenkai.feature.technique.PhysicalTechnique.KIAI) return true;
        }
        return false;
    }

    /** Espejo de addKiAttackGoalIfDefined para técnicas físicas (physical_attacks del
     *  datapack) — ver PhysicalAttackGoal. Mismo criterio: sin entradas, no se añade el goal. */
    protected void addPhysicalAttackGoalIfDefined(int priority, double moveSpeed) {
        addPhysicalAttackGoalIfDefined(priority, moveSpeed, Double.MAX_VALUE);
    }

    /** engageRange: ver el javadoc de PhysicalAttackGoal — MAX_VALUE = sin tope (siempre
     *  dispuesto a acercarse, comportamiento de siempre). */
    protected void addPhysicalAttackGoalIfDefined(int priority, double moveSpeed, double engageRange) {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(getType());
        var def = EntityStatsManager.get(id);
        if (def != null && def.hasPhysicalAttacks()) {
            LOGGER.info("[Zenkai] {} registra PhysicalAttackGoal con {} ataque(s) (prioridad {}, engageRange={})",
                    id, def.physicalAttacks().size(), priority, engageRange);
            this.goalSelector.addGoal(priority,
                    new PhysicalAttackGoal<>(this, def.physicalAttacks(), moveSpeed, engageRange));
        } else {
            LOGGER.info("[Zenkai] {} SIN physical_attacks en su EntityStatDef (def={})", id, def);
        }
    }
}