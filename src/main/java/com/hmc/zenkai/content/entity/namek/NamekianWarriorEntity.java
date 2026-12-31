package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.hmc.zenkai.content.entity.overworld.SaibamanEntity;
import com.hmc.zenkai.feature.alignment.AlignmentFearGoals;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import org.jetbrains.annotations.NotNull;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import software.bernie.geckolib.animation.*;

import java.util.EnumSet;
import java.util.List;

public class NamekianWarriorEntity extends ZenkaiDefaultMob {

    public NamekianWarriorEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
        xpReward = 5;
    }

    // ========================== AI ==========================

    /** Radio en el que un guerrero acude a defender a un namekiano atacado. */
    private static final double DEFEND_RADIUS = 32.0;

    /**
     * Guardián de la aldea (revisado 2026-10-11, petición del usuario: "que cumplan su función").
     * Por orden:
     *  1. Devuelve el golpe a quien le pegue y avisa a los demás guerreros (antes no avisaba).
     *  2. Defiende a los namekianos de CUALQUIER atacante (antes solo de jugadores: un zombi
     *     podía matar aldeanos delante de él).
     *  3. Ataca sin dudar a los jugadores MALVADOS (alineamiento EVIL) y a los de la armada de Freezer, aunque no hayan
     *     hecho nada: los namekianos les tienen miedo, los guerreros no.
     *  4. Patrulla contra monstruos y Saibaman cercanos, como un gólem de hierro (los creepers no:
     *     reventarían la aldea).
     */
    @Override
    protected void registerGoals() {
        // IA de combate universal (ZenkaiDefaultMob.registerCombatGoals). Ojo: su ficha
        // (namekian_warrior.json) traía ki_attacks desde siempre, pero este registerGoals solo
        // ponía melee vainilla, así que nunca lanzaba ki. Ahora sí lo usa.
        registerCombatGoals(1.0D);
        this.goalSelector.addGoal(4, new WatchEvilPlayerGoal(this));
        this.goalSelector.addGoal(5, new GuardPatrolGoal(this));
        this.goalSelector.addGoal(6, new net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal(this, 0.8D));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, NamekianWarriorEntity.class, NamekianEntity.class)
                .setAlertOthers(NamekianWarriorEntity.class));
        this.targetSelector.addGoal(2, new DefendNamekians(this));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                AlignmentFearGoals::isNamekEnemy));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Mob.class, 5, false, false,
                NamekianWarriorEntity::isVillageThreat));
        // Fauna de cueva: solo si la ve, o irían a por los cangrejos del nido a través del suelo.
        this.targetSelector.addGoal(5, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true, false,
                e -> e instanceof NamekNautilusEntity || e instanceof NamekCrabEntity));
    }

    /** Monstruo que un guardián debe atacar por iniciativa propia. */
    private static boolean isVillageThreat(LivingEntity e) {
        // El T-Rex no es un Enemy de vainilla (es un cazador de ZenkaiDefaultMob), así que no entraba aquí
        // y los guardianes lo veían pasar delante de la aldea sin hacer nada.
        return (e instanceof Enemy && !(e instanceof Creeper)) || e instanceof SaibamanEntity
                || e instanceof com.hmc.zenkai.content.entity.TRexEntity;
    }

    /** No ataca a los suyos ni a los namekianos aunque un golpe perdido le alcance. */
    @Override
    public boolean isAlliedTo(@NotNull Entity entity) {
        return super.isAlliedTo(entity) || entity instanceof NamekianWarriorEntity || entity instanceof NamekianEntity;
    }

    /**
     * Fija como objetivo al último que ha herido a un namekiano cercano (el más próximo al
     * guerrero si hay varios). Antes solo contaba a jugadores y se quedaba con el primero de la
     * lista aunque estuviera a 64 bloques.
     */
    public static class DefendNamekians extends TargetGoal {
        private final NamekianWarriorEntity warrior;
        private LivingEntity attacker;

        public DefendNamekians(NamekianWarriorEntity mob) {
            super(mob, false, true);
            this.warrior = mob;
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            attacker = null;
            double best = Double.MAX_VALUE;
            List<NamekianEntity> nearby = warrior.level().getEntitiesOfClass(NamekianEntity.class,
                    warrior.getBoundingBox().inflate(DEFEND_RADIUS));
            for (NamekianEntity villager : nearby) {
                LivingEntity a = villager.getLastHurtByMob();   // vanilla lo olvida a los 100 ticks
                if (a == null || !a.isAlive() || warrior.isAlliedTo(a)) continue;
                if (a instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
                double d = warrior.distanceToSqr(a);
                if (d < best) { best = d; attacker = a; }
            }
            return attacker != null && canAttack(attacker, TargetingConditions.DEFAULT);
        }

        @Override
        public void start() {
            warrior.setTarget(attacker);
            super.start();
        }
    }

    /** Un guardián no se borra al alejarse: ni los de huevo ni los que repone su aldea. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    public boolean checkSpawnObstruction(LevelReader levelReader) {
        return levelReader.isUnobstructed(this);
    }


    // ========================== Guardia de la aldea ==========================

    /** Hasta dónde patrulla desde el altar: la aldea (jigsaw) llega a 64 bloques de su centro. */
    private static final int PATROL_MIN_RADIUS = 8, PATROL_RADIUS = 56;

    /** El altar de la plaza de su aldea (lo busca cada cierto tiempo; null si no hay aldea). */
    private @org.jetbrains.annotations.Nullable BlockPos center;
    private int centerSearchIn = 20;

    private @org.jetbrains.annotations.Nullable BlockPos villageCenter() {
        if (center != null && !VillageCenter.stands(this.level(), center)) { center = null; this.restrictTo(BlockPos.ZERO, -1); }
        if (center == null && --centerSearchIn <= 0) {
            center = VillageCenter.find(this.level(), this.blockPosition());
            centerSearchIn = center == null ? 1200 : 0;   // sin aldea: una vez por minuto como mucho
            if (center != null) this.restrictTo(center, PATROL_RADIUS + 8);
            if (center != null && this.level() instanceof net.minecraft.server.level.ServerLevel server) NamekVillages.register(server, center);
        }
        if (center != null && !this.hasRestriction()) this.restrictTo(center, PATROL_RADIUS + 8);   // recién cargado
        return center;
    }

    /** Hasta dónde se aleja de su puesto un guerrero sin aldea (decisión del usuario, 2026-12-29). */
    static final int LOOSE_RADIUS = 24;

    /** El puesto de un guerrero sin aldea: donde pisó suelo por primera vez. Se guarda, o cada recarga lo desplazaría. */
    private @org.jetbrains.annotations.Nullable BlockPos post;

    /** ¿Tiene su guardia en el altar de una aldea? Nail no: la suya es la casa del Gurú, haya o no aldea cerca. */
    protected boolean servesVillage() { return true; }

    /** Centro de su ronda: el altar de su aldea o, sin él, su puesto. */
    protected @org.jetbrains.annotations.Nullable BlockPos patrolCenter() {
        BlockPos b = servesVillage() ? villageCenter() : null;
        if (b != null) return b;
        if (post == null && this.onGround()) post = this.blockPosition();
        if (post != null && (!this.hasRestriction() || !this.getRestrictCenter().equals(post))) this.restrictTo(post, LOOSE_RADIUS + 8);
        return post;
    }

    /** Lo que defiende de un jugador malvado que solo se acerca, o null: un guerrero suelto no protege ningún lugar. */
    protected @org.jetbrains.annotations.Nullable BlockPos guardedPlace() { return villageCenter(); }

    /** ¿Vale ese punto para la ronda? Lo afina quien no puede salir de un sitio. */
    protected boolean canPatrolTo(BlockPos pos) { return true; }

    @Override
    public void addAdditionalSaveData(@NotNull net.minecraft.nbt.CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (post != null) tag.putLong("PatrolPost", post.asLong());
        if (center != null) tag.putLong("VillageCenter", center.asLong());
    }

    @Override
    public void readAdditionalSaveData(@NotNull net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        post = tag.contains("PatrolPost") ? BlockPos.of(tag.getLong("PatrolPost")) : null;
        center = tag.contains("VillageCenter") ? BlockPos.of(tag.getLong("VillageCenter")) : null;
    }

    /**
     * Patrulla: con la aldea en paz, el guerrero recorre puntos alrededor de la plaza y se detiene un momento a mirar. Avanza
     * por tramos cortos sobre suelo transitable: ir directo al punto (a la altura de la esfera y a veces más lejos que su
     * alcance de ruta, {@code FOLLOW_RANGE}) dejaba caminos imposibles y guerreros parados. Sin aldea ronda su puesto.
     */
    private static class GuardPatrolGoal extends Goal {
        /** Fallos seguidos de ruta antes de rendirse con ese punto. */
        private static final int MAX_FAILS = 3;
        private final NamekianWarriorEntity mob;
        private @org.jetbrains.annotations.Nullable BlockPos waypoint;
        private int pause;
        private int giveUp;
        private int fails;

        GuardPatrolGoal(NamekianWarriorEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return mob.getTarget() == null && mob.getRandom().nextInt(20) == 0 && mob.patrolCenter() != null;
        }

        @Override
        public void start() {
            BlockPos c = mob.patrolCenter();
            // Sin aldea la ronda es corta y pasa también por el propio puesto.
            int min = c != null && c.equals(mob.post) ? 0 : PATROL_MIN_RADIUS, max = min == 0 ? LOOSE_RADIUS : PATROL_RADIUS;
            waypoint = null;
            for (int i = 0; c != null && waypoint == null && i < 12; i++) {
                int r = min + mob.getRandom().nextInt(max - min + 1);
                double a = mob.getRandom().nextDouble() * Math.PI * 2;
                BlockPos p = c.offset((int) (Math.cos(a) * r), 0, (int) (Math.sin(a) * r));
                if (mob.canPatrolTo(p)) waypoint = p;
            }
            pause = 0;
            fails = 0;
            giveUp = 1200;
        }

        @Override
        public boolean canContinueToUse() {
            return waypoint != null && mob.getTarget() == null && giveUp > 0 && mob.patrolCenter() != null;
        }

        @Override
        public void tick() {
            giveUp--;
            BlockPos w = waypoint;
            if (w == null) return;
            if (pause > 0) {
                if (--pause == 0) waypoint = null;
                return;
            }
            if (!mob.getNavigation().isDone()) return;
            double dx = w.getX() + 0.5 - mob.getX(), dz = w.getZ() + 0.5 - mob.getZ();
            if (dx * dx + dz * dz <= 9) {
                arrive();
                return;
            }
            var hop = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosTowards(mob, 10, 5,
                    net.minecraft.world.phys.Vec3.atBottomCenterOf(w), Math.PI / 2);
            if (hop != null && !mob.canPatrolTo(BlockPos.containing(hop))) hop = null;
            if ((hop == null || !mob.getNavigation().moveTo(hop.x, hop.y, hop.z, 0.7D)) && ++fails >= MAX_FAILS) arrive();
        }

        /** Se detiene un momento y mira a un punto al azar a la altura de la cabeza. */
        private void arrive() {
            mob.getNavigation().stop();
            pause = 30 + mob.getRandom().nextInt(40);
            mob.getLookControl().setLookAt(mob.getX() + mob.getRandom().nextInt(21) - 10, mob.getEyeY(),
                    mob.getZ() + mob.getRandom().nextInt(21) - 10);
        }

        @Override
        public void stop() { mob.getNavigation().stop(); waypoint = null; }
    }

    /**
     * Vigila a un jugador MALVADO que se acerca a la aldea: sale a su encuentro, se planta a unos 13 bloques mirándole y gruñe
     * una advertencia. Más cerca (10) entra el ataque de siempre ({@code NearestAttackableTargetGoal}). Solo si guarda un lugar.
     */
    private static class WatchEvilPlayerGoal extends Goal {
        private static final double SEE = 24.0, STAND = 13.0;
        private final NamekianWarriorEntity mob;
        private @org.jetbrains.annotations.Nullable Player player;

        WatchEvilPlayerGoal(NamekianWarriorEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null || mob.guardedPlace() == null) return false;
            Player p = mob.level().getNearestPlayer(mob, SEE);
            if (p == null || p.isCreative() || p.isSpectator() || !AlignmentFearGoals.isNamekEnemy(p)) return false;
            player = p;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return player != null && player.isAlive() && mob.getTarget() == null && mob.distanceToSqr(player) < (SEE + 4) * (SEE + 4);
        }

        @Override
        public void tick() {
            Player p = player;
            if (p == null) return;
            mob.getLookControl().setLookAt(p, 30F, 30F);
            if (mob.distanceToSqr(p) > STAND * STAND) {
                mob.getNavigation().moveTo(p, 0.8D);
            } else {
                mob.getNavigation().stop();
                if (mob.tickCount % 80 == 0) mob.playSound(com.hmc.zenkai.registry.ModSounds.NAMEKIAN_WARRIOR_AMBIENT.get(), 1.0F, 0.8F);
            }
        }

        @Override
        public void stop() { player = null; mob.getNavigation().stop(); }
    }

    // ========================== GeckoLib ==========================

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.3D)
                .add(Attributes.ATTACK_DAMAGE, 6.0D)
                .add(Attributes.FOLLOW_RANGE, 16.0D);
    }

    // ========================== Sonidos ==========================

    @Override
    protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.hmc.zenkai.registry.ModSounds.NAMEKIAN_WARRIOR_AMBIENT.get(); }

    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource damageSource) {
        return com.hmc.zenkai.registry.ModSounds.NAMEKIAN_WARRIOR_HURT.get();
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.hmc.zenkai.registry.ModSounds.NAMEKIAN_WARRIOR_DEATH.get(); }

    // ========================== Extras ==========================

    @Override
    protected void playStepSound(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        this.playSound(SoundEvents.COW_STEP, 0.15F, 1.0F);
    }

    @Override
    public int transformAuraRgb() { return 0xE8F6FF; }
}
