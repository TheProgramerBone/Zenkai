package com.hmc.zenkai.content.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekSauropodEntity;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.EventHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * T-Rex: el dinosaurio de cresta y púas que persigue a Bulma (hay uno solo; aparece en Namek y en el páramo rocoso del Overworld). Cazador solitario:
 * ataca a cualquier jugador que se le acerque y, de vez en cuando, caza un saurópodo.
 * <p>
 * Dos ataques: el mordisco, con aviso, por delante y con una embestida corta (es el golpe básico de {@link ZenkaiDefaultMob} con
 * clip propio), y el coletazo a quien tiene detrás o al costado. Al fijar un objetivo lejano se planta y ruge.
 * <p>
 * A quién ataca, por este orden: a quien le pega; al jugador que ve (desde {@code FOLLOW_RANGE} si está libre, solo dentro de
 * {@link #GUARD_RANGE} si está cazando, comiendo o con hambre y una presa a la vista); y al saurópodo adulto si tiene hambre. Tras
 * Se come cualquier carne de dinosaurio tirada dentro de su alcance, sea de su caza o no, y después duerme la siesta; también cae dormido a ratos cuando no tiene nada que hacer (Namek no
 * tiene noche). Dormido, el jugador puede pasar cerca agachado.
 * <p>
 * Mide unos doce bloques de largo (el modelo dibujado a escala {@link #SIZE}): la caja de la entidad es el torso, y cabeza, cuello y cola son {@link HitboxPart}. Modelo y clips:
 * {@code tools/gen_trex.py}; los ticks de contacto de aquí son los segundos de contacto de allí. Su PL y su daño salen de la
 * ficha {@code zenkai_entities/trex.json}.
 */
public class TRexEntity extends ZenkaiDefaultMob {
    private static final EntityDataAccessor<Boolean> DATA_SLEEPING =
            SynchedEntityData.defineId(TRexEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation SLEEP = RawAnimation.begin().thenPlay("misc.lie_down").thenLoop("misc.sleep");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("move.run");
    private static final RawAnimation BITE = RawAnimation.begin().thenPlay("attack.bite");
    private static final RawAnimation TAIL = RawAnimation.begin().thenPlay("attack.tail");
    private static final RawAnimation ROAR = RawAnimation.begin().thenPlay("misc.roar");
    private static final RawAnimation EAT = RawAnimation.begin().thenPlay("misc.eat");

    /** Tamaño sobre el modelo de gen_trex.py. Las medidas de abajo son del modelo a 1 y se multiplican por {@code getScale()}. */
    private static final double SIZE = 1.2;
    /**
     * Acelerón de caza. Sin él nunca alcanza a su presa: el saurópodo huye a 0,2 x 1,7 = 0,34 y el T-Rex persigue a
     * 0,26 x 1,2 = 0,31.
     */
    private static final AttributeModifier HUNT_SPRINT = new AttributeModifier(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "trex_hunt"), 0.4, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    /** Contacto de cada clip en ticks, más el de transición del controlador (BITE_CONTACT y TAIL_CONTACT en gen_trex.py). */
    public static final int BITE_CONTACT_TICKS = 10, TAIL_CONTACT_TICKS = 11;
    private static final int BITE_TICKS = 20, TAIL_TICKS = 23, ROAR_TICKS = 33;
    private static final int TAIL_COOLDOWN = 50, ROAR_COOLDOWN = 400;
    /** Más cerca que esto no pierde el tiempo rugiendo: muerde. */
    private static final double ROAR_MIN_DISTANCE = 7.0;

    /** Centro de la boca por delante del cuerpo al morder, y media anchura de la zona que alcanza. */
    private static final double MOUTH_FORWARD = 3.5, MOUTH_HALF = 1.5;
    /** Margen al cerrar la boca sobre la zona con la que decidió morder: salir por poco ya no basta. */
    private static final double BITE_GRACE = 0.6;
    /** Hasta este tick del mordisco se sigue girando hacia la presa; ahí se compromete y embiste. Es la ventana para esquivar. */
    private static final int BITE_COMMIT_TICK = 6;
    /** Impulso de la embestida (con el rozamiento del suelo recorre algo más del doble, en bloques). */
    private static final double LUNGE = 0.7;
    /** Hasta dónde barre la cola, medido desde el centro del cuerpo. */
    private static final double TAIL_REACH = 6.5;
    /** La cola pega mientras barre, no en un solo tick. */
    private static final int TAIL_SWEEP_FROM = TAIL_CONTACT_TICKS - 2, TAIL_SWEEP_TO = TAIL_CONTACT_TICKS + 3;

    /** Cazando o comiendo solo se revuelve contra el jugador que llegue así de cerca. */
    public static final double GUARD_RANGE = 10.0;
    /** A qué distancia se fija en un namekiano (aldeano o guerrero). */
    public static final double VILLAGE_RANGE = 20.0;
    /** Lo que insiste tras una pieza que no logra alcanzar antes de dejarla por imposible. */
    private static final int MEAL_TICKS = 400;
    /** Cada cuántos ticks olfatea el suelo, y la diferencia de altura que admite. */
    private static final int SNIFF_EVERY = 20;
    private static final double SNIFF_HEIGHT = 8.0;
    /** Duración del clip misc.eat y tick en que se traga la pieza. */
    private static final int EAT_TICKS = 32, EAT_SWALLOW_TICK = 16;
    /** Vida que recupera por cada pieza de carne. */
    private static final float MEAT_HEAL = 8.0F;

    /** Bloques/s a los que el pie apoyado no patina en cada clip (los imprime gen_trex.py). */
    private static final double WALK_PACE = 2.1, RUN_PACE = 5.6;

    /** Tras MATAR un saurópodo descansa de 5 a 10 minutos, para que no vacíe la llanura. La primera caza llega en los 2 primeros. */
    private static final int HUNT_COOLDOWN = 2400, FIRST_HUNT = 900;
    /** Si la presa se le escapa o algo lo distrae, vuelve a intentarlo a los 30 segundos: antes gastaba el descanso entero. */
    public static final int HUNT_RETRY = 600;
    /** Hasta dónde ve una presa. Más que al jugador: el saurópodo huye de él desde los 16 bloques y a 28 casi nunca la tenía. */
    private static final double PREY_RANGE = 48.0;
    /** Lo que insiste tras una presa antes de dejarla. */
    private static final int HUNT_TICKS = 600;

    /** Parte de los intentos de aparición que prosperan al generar el terreno y en caliente: un cazador no puede ser común. */
    private static final float GENERATION_SPAWN_CHANCE = 0.5F, NATURAL_SPAWN_CHANCE = 0.25F;
    /** En caliente no sale otro si ya hay uno a esta distancia. */
    private static final double TERRITORY = 96.0;

    /** A qué distancia despierta a un jugador: de pie o agachado. */
    private static final double WAKE_RANGE = 10.0, SNEAK_WAKE_RANGE = 5.0;
    /** Siesta tras comer y siesta suelta: mínimo y holgura, en ticks. */
    private static final int MEAL_NAP = 1200, MEAL_NAP_SPREAD = 600, IDLE_NAP = 600, IDLE_NAP_SPREAD = 400;
    /** Ocioso, se echa de media una vez cada tantos ticks. */
    private static final int IDLE_NAP_ODDS = 6000;
    /** Cuánto bajan cabeza y cuello, y cuánto la cola, al echarse (en bloques del modelo a 1). */
    private static final float SLEEP_HEAD_DROP = 1.7F, SLEEP_TAIL_DROP = 0.9F;

    private final HitboxPart<?>[] parts = {
            part(1.9F, 2.1F, 2.75F, 2.0F, SLEEP_HEAD_DROP),   // cabeza
            part(1.3F, 1.5F, 1.6F, 2.0F, SLEEP_HEAD_DROP),    // cuello
            part(1.5F, 1.8F, -2.0F, 1.1F, SLEEP_TAIL_DROP),   // cola, de la base a la punta
            part(1.2F, 1.3F, -3.4F, 1.1F, SLEEP_TAIL_DROP),
            part(1.0F, 1.0F, -4.6F, 1.2F, SLEEP_TAIL_DROP),
            part(0.8F, 0.8F, -5.6F, 1.2F, SLEEP_TAIL_DROP)
    };

    /** Parte de hitbox que baja con el animal cuando duerme. */
    private HitboxPart<TRexEntity> part(float width, float height, float forward, float up, float drop) {
        return new HitboxPart<>(this, width, height, forward, up) {
            @Override
            protected float partUp() {
                return isAsleep() ? Math.max(0F, up - drop) : up;
            }
        };
    }

    private int roarTicks, roarCooldown;
    private int tailTicks, tailCooldown;
    private float plantedYaw;
    private final java.util.Set<Integer> tailHits = new java.util.HashSet<>();
    private @Nullable LivingEntity biteTarget;
    private int biteTicks;
    /** La carne que ha olido, y las que dio por inalcanzables. */
    private @Nullable ItemEntity meal;
    private final java.util.Set<Integer> outOfReach = new java.util.HashSet<>();
    /** Ticks de siesta que le tocan en cuanto termine de comer. */
    private int napDue;
    private int huntCooldown = -1;
    private int huntTicks;
    /** Cliente: ritmo del clip de paso. Cambia por escalones, porque GeckoLib lo multiplica por el tiempo del ciclo y saltaría. */
    private double pace, stride = 1.0;
    /** Cliente: cuánto llevan bajando los párpados, de 0 a {@link #LIDS_SHUT}. */
    private int lidTicks;
    /** A partir de estos ticks dormido quedan a medio cerrar y del todo; se abren {@link #LIDS_OPEN_SPEED} veces más rápido. */
    private static final int LIDS_HALF = 8, LIDS_SHUT = 18, LIDS_OPEN_SPEED = 4;

    public TRexEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
        xpReward = 15;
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

    /** El modelo sale mucho de la caja: con la de serie desaparecería con la cabeza o la cola todavía en pantalla. */
    @Override
    public @NotNull AABB getBoundingBoxForCulling() {
        double s = getScale();
        return getBoundingBox().inflate(5.5 * s, 2.5 * s, 5.5 * s);
    }

    @Override
    protected void registerGoals() {
        registerCombatGoals(1.2D);
        // Sin avisar a otros: es un cazador solitario.
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                this::noticesPlayer));
        this.targetSelector.addGoal(3, new HuntGoal());
        // Los namekianos de la aldea son presa y amenaza a la vez: ataca a quien tenga a la vista, y los
        // guerreros (que actúan como gólems) lo reciben como una amenaza de la aldea. Va por detrás de la caza.
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.LivingEntity.class, 10, true, false,
                e -> (e instanceof com.hmc.zenkai.content.entity.namek.NamekianEntity
                        || e instanceof com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity)
                        && !isAsleep() && !mealWaiting() && distanceTo(e) <= VILLAGE_RANGE));
        // Los soldados de Freezer, como a un jugador (dormido, si le pisan cerca); y con carne a la vista, más de lejos.
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this,
                com.hmc.zenkai.content.entity.namek.FriezaForceEntity.class, 10, true, false,
                e -> noticesPlayer(e) || !isAsleep() && mealWaiting() && e.distanceToSqr(meal) < 144));
        // Por detrás de la pelea (ki, físicas, melee) y por delante del paseo.
        this.goalSelector.addGoal(4, new NapGoal());
        this.goalSelector.addGoal(5, new EatMeatGoal());
    }

    /** ¿Tiene una presa entre manos, viva (cazando) o muerta (comiendo)? */
    public boolean occupied() { return mealWaiting() || getTarget() instanceof NamekSauropodEntity; }

    /** ¿Se fija en este jugador? Dormido, solo si lo pisa casi encima; con la comida o una presa asegurada, solo de cerca. */
    public boolean noticesPlayer(LivingEntity player) {
        double distance = distanceTo(player);
        if (isAsleep()) return distance <= (player.isShiftKeyDown() ? SNEAK_WAKE_RANGE : WAKE_RANGE);
        return distance <= GUARD_RANGE || (!occupied() && !preyInSight());
    }

    /** Con hambre y un saurópodo adulto que puede ver: eso le interesa más que un jugador lejano. */
    private boolean preyInSight() {
        return huntCooldown == 0 && !level().getEntitiesOfClass(NamekSauropodEntity.class,
                getBoundingBox().inflate(PREY_RANGE, 12.0, PREY_RANGE),
                prey -> prey.isAlive() && !prey.isBaby() && getSensing().hasLineOfSight(prey)).isEmpty();
    }

    // ── Siesta ───────────────────────────────────────────────────────────────

    public boolean isAsleep() { return entityData.get(DATA_SLEEPING); }

    /** Deja lista una siesta de esos ticks (comida terminada, comando de pruebas y gametests). */
    public void makeSleepy(int ticks) { napDue = ticks; }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SLEEPING, false);
    }

    private final class NapGoal extends Goal {
        private int left;

        private NapGoal() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

        private boolean calm() {
            return getTarget() == null && !mealWaiting() && onGround() && !isInWater() && !StunState.isStunned(TRexEntity.this);
        }

        @Override
        public boolean canUse() {
            if (!calm()) return false;
            if (napDue > 0) return true;
            if (random.nextInt(reducedTickDelay(IDLE_NAP_ODDS)) != 0 || preyInSight()) return false;
            Player near = level().getNearestPlayer(TRexEntity.this, WAKE_RANGE * 1.6);
            return near == null || near.isCreative() || near.isSpectator();
        }

        @Override
        public boolean canContinueToUse() {
            // El hambre con una presa a la vista también lo levanta.
            return left > 0 && getTarget() == null && !mealWaiting() && !isInWater() && hurtTime == 0 && !(left % 40 == 0 && preyInSight());
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() {
            left = napDue > 0 ? napDue : IDLE_NAP + random.nextInt(IDLE_NAP_SPREAD);
            napDue = 0;
            getNavigation().stop();
            entityData.set(DATA_SLEEPING, true);
        }

        @Override
        public void stop() {
            left = 0;
            entityData.set(DATA_SLEEPING, false);
        }

        @Override
        public void tick() {
            left--;
            plant();
            setYHeadRot(yBodyRot);
            setXRot(0F);
            if (left % 70 == 0) playSound(SoundEvents.FOX_SLEEP, 1.6F, 0.45F);
        }
    }

    @Override
    protected String meleeSwingTrigger() { return "bite"; }

    @Override
    protected int meleeContactTicks() { return BITE_CONTACT_TICKS; }

    @Override
    protected int meleeSwingTicks() { return BITE_TICKS; }

    /** Rugiendo o dando el coletazo: plantado y sin morder (los clips se pisarían). */
    private boolean busy() { return roarTicks > 0 || tailTicks > 0; }

    // ── Mordisco: donde está la boca ─────────────────────────────────────────

    private Vec3 ahead(double blocks) {
        double yaw = Math.toRadians(yBodyRot);
        return position().add(-Math.sin(yaw) * blocks, 0, Math.cos(yaw) * blocks);
    }

    /** Del torso a la boca. La de vainilla mide lo mismo en cualquier dirección y no llegaba ni a medio cuello. */
    @Override
    protected @NotNull AABB getAttackBoundingBox() {
        double s = getScale(), half = MOUTH_HALF * s;
        Vec3 mouth = ahead(MOUTH_FORWARD * s);
        return getBoundingBox().minmax(new AABB(mouth.x - half, getY(), mouth.z - half,
                mouth.x + half, getY() + 3.4 * s, mouth.z + half));
    }

    /** ¿Está en el arco de delante? 0 = justo al costado, 1 = justo delante. */
    private double frontness(Entity e) {
        Vec3 to = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ());
        if (to.lengthSqr() < 1.0E-4) return 1.0;
        return to.normalize().dot(ahead(1.0).subtract(position()));
    }

    @Override
    public boolean isWithinMeleeAttackRange(@NotNull LivingEntity target) {
        return !busy() && frontness(target) > 0.5 && super.isWithinMeleeAttackRange(target);
    }

    /** El aviso dura medio segundo: apartarse de lado cuando ya se lanzó sigue sirviendo, retroceder un paso no. */
    @Override
    protected boolean meleeStillReaches(LivingEntity t) {
        return frontness(t) > 0.3 && getAttackBoundingBox().inflate(BITE_GRACE, 0, BITE_GRACE).intersects(t.getHitbox());
    }

    @Override
    public void startMeleeSwing(LivingEntity target) {
        super.startMeleeSwing(target);
        biteTarget = target;
        biteTicks = 0;
        playSound(SoundEvents.RAVAGER_ATTACK, 1.0F, 0.75F);
    }

    @Override
    protected void onMeleeContact() {
        playSound(SoundEvents.EVOKER_FANGS_ATTACK, 1.0F, 0.6F);
    }

    /** Durante el aviso sigue a la presa con el cuerpo; al comprometerse se lanza hacia delante. */
    private void tickBite() {
        if (biteTarget == null) return;
        if (++biteTicks > BITE_COMMIT_TICK || !biteTarget.isAlive() || StunState.isStunned(this)) {
            biteTarget = null;
            return;
        }
        turnTowards(biteTarget.position(), 25F);
        if (biteTicks == BITE_COMMIT_TICK && distanceTo(biteTarget) > 3.0 * getScale() && onGround()) {
            Vec3 forward = ahead(1.0).subtract(position());
            setDeltaMovement(getDeltaMovement().add(forward.x * LUNGE, 0, forward.z * LUNGE));
        }
    }

    private void turnTowards(Vec3 point, float maxStep) {
        float want = (float) (Mth.atan2(point.z - getZ(), point.x - getX()) * Mth.RAD_TO_DEG) - 90F;
        float yaw = Mth.approachDegrees(yBodyRot, want, maxStep);
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    // ── Comer ────────────────────────────────────────────────────────────────

    private boolean mealWaiting() { return meal != null && meal.isAlive(); }

    /** La carne de dinosaurio más cercana dentro de su alcance. Con mobGriefing apagado no toca objetos del suelo. */
    private void sniffMeat() {
        meal = null;
        if (!EventHooks.canEntityGrief(level(), this)) return;
        double range = getAttributeBaseValue(Attributes.FOLLOW_RANGE);
        meal = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(range, SNIFF_HEIGHT, range),
                        item -> item.isAlive() && !outOfReach.contains(item.getId())
                                && (item.getItem().is(ModItems.DINOSAUR_MEAT.get()) || item.getItem().is(ModItems.COOKED_DINOSAUR_MEAT.get())))
                .stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
    }

    /** Ir a la carne, bajar la cabeza y tragarse una pieza por cada vuelta del clip. */
    private final class EatMeatGoal extends Goal {
        private @Nullable ItemEntity meat;
        private int eating, walking;

        private EatMeatGoal() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() {
            if (!mealWaiting() || getTarget() != null) return false;
            meat = meal;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return getTarget() == null && meat != null && (meat.isAlive() || eating > 0);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() { eating = walking = 0; }

        @Override
        public void stop() {
            if (eating > 0) stopTriggeredAnim("Eat", "eat");
            eating = 0;
            meat = null;
        }

        @Override
        public void tick() {
            if (meat == null) return;
            if (eating > 0) {
                getNavigation().stop();
                if (meat.isAlive()) turnTowards(meat.position(), 10F);
                if (eating == EAT_TICKS - EAT_SWALLOW_TICK) swallow(meat);
                if (--eating == 0) meat = null;
                return;
            }
            if (++walking > MEAL_TICKS) {
                outOfReach.add(meat.getId());
                meal = null;
                meat = null;
                return;
            }
            if (meat.position().subtract(position()).horizontalDistance() <= MOUTH_FORWARD * getScale() + 0.5) {
                getNavigation().stop();
                turnTowards(meat.position(), 30F);
                if (frontness(meat) > 0.8) {
                    eating = EAT_TICKS;
                    triggerAnim("Eat", "eat");
                }
            } else if (getNavigation().isDone()) {
                getNavigation().moveTo(meat, 0.9);
            }
        }

        private void swallow(ItemEntity item) {
            if (!item.isAlive()) return;
            ItemStack stack = item.getItem().copy();
            if (level() instanceof net.minecraft.server.level.ServerLevel server) {
                server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, stack), item.getX(), item.getY() + 0.4, item.getZ(),
                        14, 0.4, 0.3, 0.4, 0.08);
            }
            stack.shrink(1);
            walking = 0;
            if (stack.isEmpty()) item.discard();
            else item.setItem(stack);
            heal(MEAT_HEAL);
            napDue = MEAL_NAP + random.nextInt(MEAL_NAP_SPREAD);
            playSound(SoundEvents.GENERIC_EAT, 1.8F, 0.5F);
        }
    }

    // ── Rugido, coletazo y caza ──────────────────────────────────────────────

    /** Ruge al fijar un objetivo lejano, como mucho una vez cada {@link #ROAR_COOLDOWN} ticks: perderlo un momento no lo repite. */
    @Override
    public void setTarget(@Nullable LivingEntity target) {
        LivingEntity before = getTarget();
        super.setTarget(target);
        if (level().isClientSide() || getTarget() == before) return;
        huntTicks = 0;
        if (before instanceof NamekSauropodEntity prey) {
            if (prey.isAlive()) huntCooldown = HUNT_RETRY;
            else rest();
        }
        LivingEntity now = getTarget();
        if (now != null && before == null && roarCooldown <= 0 && !busy() && distanceTo(now) > ROAR_MIN_DISTANCE) {
            roarTicks = ROAR_TICKS;
            roarCooldown = ROAR_COOLDOWN;
            triggerAnim("Roar", "roar");
            playSound(SoundEvents.RAVAGER_ROAR, 2.5F, 0.65F);
        }
    }

    private void rest() { huntCooldown = HUNT_COOLDOWN + random.nextInt(HUNT_COOLDOWN); }

    /** La caza del saurópodo: mira más lejos que contra el jugador y aguanta más sin verlo (árboles, lomas). */
    private final class HuntGoal extends NearestAttackableTargetGoal<NamekSauropodEntity> {
        private HuntGoal() {
            super(TRexEntity.this, NamekSauropodEntity.class, 20, true, false, prey -> huntCooldown == 0 && !isAsleep() && !mealWaiting() && !((NamekSauropodEntity) prey).isBaby());
            setUnseenMemoryTicks(200);
        }

        @Override
        protected double getFollowDistance() { return PREY_RANGE; }

        @Override
        protected @NotNull AABB getTargetSearchArea(double distance) { return getBoundingBox().inflate(distance, 12.0, distance); }
    }

    /** Deja lista la próxima caza en esos ticks (comando de pruebas y gametests). */
    public void makeHungry(int ticks) { huntCooldown = ticks; }

    public int huntCooldown() { return huntCooldown; }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (huntCooldown < 0) huntCooldown = random.nextInt(FIRST_HUNT);
        else if (huntCooldown > 0) huntCooldown--;
        if (roarCooldown > 0) roarCooldown--;
        if (tailCooldown > 0) tailCooldown--;
        if (tickCount % SNIFF_EVERY == 0) sniffMeat();
        tickBite();

        LivingEntity target = getTarget();
        if (target instanceof NamekSauropodEntity && ++huntTicks > HUNT_TICKS) {
            setTarget(null);
            target = null;
        }
        sprint(target instanceof NamekSauropodEntity);

        if (tailTicks > 0) {
            tailTicks--;
            plant();
            setYRot(plantedYaw);
            setYBodyRot(plantedYaw);
            setYHeadRot(plantedYaw);
            int at = TAIL_TICKS - tailTicks;
            if (at >= TAIL_SWEEP_FROM && at <= TAIL_SWEEP_TO) landTail();
        } else if (roarTicks > 0) {
            roarTicks--;
            plant();
            if (target != null) getLookControl().setLookAt(target, 30F, 30F);
        } else if (target != null && isWithinMeleeAttackRange(target)) {
            // Ya lo tiene en la boca: si siguiera andando lo dejaría debajo del pecho.
            plant();
            getLookControl().setLookAt(target, 30F, 30F);
        }
        if (!busy() && tailCooldown <= 0 && !isMeleeStrikePlaying() && !StunState.isStunned(this) && target != null && inTailArc(target, 0.0, TAIL_REACH - 1.0)) {
            tailWhip();
        }
    }

    private void sprint(boolean on) {
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || speed.hasModifier(HUNT_SPRINT.id()) == on) return;
        if (on) speed.addTransientModifier(HUNT_SPRINT);
        else speed.removeModifier(HUNT_SPRINT.id());
    }

    private void plant() {
        getNavigation().stop();
        getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0);
    }

    /** Detrás o al costado (según {@code maxFront}), al alcance de la cola y a su altura. */
    private boolean inTailArc(Entity e, double maxFront, double reach) {
        double dy = e.getY() - getY();
        double s = getScale();
        return frontness(e) < maxFront && e.position().subtract(position()).horizontalDistance() < reach * s
                && dy > -1.5 && dy < 3.0 * s;
    }

    /** Coletazo: se planta, y al pasar la cola pega y lanza a lo que tenga detrás. Público para los gametests. */
    public void tailWhip() {
        tailTicks = TAIL_TICKS;
        tailCooldown = TAIL_COOLDOWN;
        tailHits.clear();
        plantedYaw = yBodyRot;
        triggerAnim("Tail", "tail");
        playSound(SoundEvents.RAVAGER_ATTACK, 1.0F, 0.6F);
    }

    private void landTail() {
        if (TAIL_TICKS - tailTicks == TAIL_CONTACT_TICKS) playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.5F, 0.5F);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(TAIL_REACH * getScale(), 1.0, TAIL_REACH * getScale()),
                e -> e != this && e.isAlive() && !(e instanceof TRexEntity) && !tailHits.contains(e.getId())
                        && inTailArc(e, 0.25, TAIL_REACH))) {
            if (e != getTarget() && !canAttack(e)) continue;
            tailHits.add(e.getId());
            if (hurtWithoutSwing(e)) e.knockback(1.6, getX() - e.getX(), getZ() - e.getZ());
        }
    }

    @Override
    public void tick() {
        super.tick();
        for (HitboxPart<?> part : parts) part.follow();
        if (level().isClientSide()) {
            tickStride();
            lidTicks = Mth.clamp(lidTicks + (isAsleep() ? 1 : -LIDS_OPEN_SPEED), 0, LIDS_SHUT);
        }
    }

    /** Cliente: 0 ojos abiertos, 1 a medio cerrar, 2 cerrados. Lo lee el modelo para elegir la textura. */
    public int eyelids() { return lidTicks >= LIDS_SHUT ? 2 : lidTicks >= LIDS_HALF ? 1 : 0; }

    private void tickStride() {
        double moved = Math.hypot(getX() - xo, getZ() - zo) * 20;
        pace += (moved - pace) * 0.2;
        double want = Mth.clamp(pace / ((isAggressive() ? RUN_PACE : WALK_PACE) * getScale()), 0.6, 2.0);
        if (Math.abs(want - stride) > 0.2) stride = want;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 4, state -> {
            if (isAsleep()) return state.setAndContinue(SLEEP);
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(isAggressive() ? RUN : WALK);
        }).setAnimationSpeedHandler(rex -> rex.pace < 0.2 ? 1.0 : rex.stride));
        controllers.add(new AnimationController<>(this, "Roar", 2, state -> PlayState.STOP).triggerableAnim("roar", ROAR));
        controllers.add(new AnimationController<>(this, "Tail", 1, state -> PlayState.STOP).triggerableAnim("tail", TAIL));
        controllers.add(new AnimationController<>(this, "Eat", 4, state -> PlayState.STOP).triggerableAnim("eat", EAT));
        // El último gana en los huesos que comparten: el mordisco nunca queda tapado.
        controllers.add(new AnimationController<>(this, MELEE_CONTROLLER, 1, state -> PlayState.STOP).triggerableAnim("bite", BITE));
    }

    // ── Aparición y guardado ─────────────────────────────────────────────────

    /** Como los animales: los que nacen con el terreno siguen ahí cuando llega el jugador. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    /** Sobre suelo natural; el resto del reparto lo decide el bioma. */
    public static boolean checkSpawnRules(EntityType<TRexEntity> type, LevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        BlockState below = level.getBlockState(pos.below());
        if (!below.is(ModBlocks.NAMEKIAN_GRASS_BLOCK.get()) && !below.is(ModBlocks.NAMEKIAN_SAND.get())
                && !below.is(ModBlocks.ROCKY_BLOCK.get())
                && !below.is(BlockTags.DIRT) && !below.is(BlockTags.SAND)) return false;
        if (reason == MobSpawnType.CHUNK_GENERATION) return random.nextFloat() < GENERATION_SPAWN_CHANCE;
        if (reason != MobSpawnType.NATURAL) return true;
        return random.nextFloat() < NATURAL_SPAWN_CHANCE
                && level.getEntitiesOfClass(TRexEntity.class, new AABB(pos).inflate(TERRITORY)).isEmpty();
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("HuntCooldown", huntCooldown);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("HuntCooldown")) huntCooldown = tag.getInt("HuntCooldown");
    }

    @Override
    protected SoundEvent getAmbientSound() { return isAsleep() ? null : SoundEvents.RAVAGER_AMBIENT; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.RAVAGER_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.RAVAGER_DEATH; }

    /** Voz más grave que la del devastador, del que son los sonidos. */
    @Override
    public float getVoicePitch() { return super.getVoicePitch() * 0.75F; }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        playSound(SoundEvents.RAVAGER_STEP, 0.6F, 0.65F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 80.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.26D)
                .add(Attributes.ATTACK_DAMAGE, 8.0D)
                .add(Attributes.FOLLOW_RANGE, 28.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8D)
                .add(Attributes.STEP_HEIGHT, 1.5D)
                .add(Attributes.SCALE, SIZE);
    }
}
