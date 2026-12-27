package com.hmc.zenkai.content.entity.technique;

import com.hmc.zenkai.feature.combat.SenseServerState;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.registry.ModDamageTypes;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.registry.ModParticles;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import com.hmc.zenkai.config.ServerConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SimpleExplosionDamageCalculator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.Optional;

/**
 * Proyectil ki (sistema nuevo, desde cero). Tipo/color/tamaño viajan como entity data
 * (el renderer los lee directamente). El DAÑO se fija en servidor al disparar
 * (kiPower × dmgMult × sizeF, ver KiFirePacket) y entra al pipeline de combate como
 * proyectil: CombatZenkaiHooks NO lo recalcula como melee (bypass por instanceof).
 * Tipos especiales:
 *  - SPIRAL: vuela recto. El nombre viene de la forma helicoidal (ver KiVfxProfile/KiVfxGeometry),
 *    no de la trayectoria — llevó oscilación perpendicular y se retiró porque además torcía la
 *    estela.
 *  - BARRIER: no se mueve ni golpea; sigue el centro del dueño y muere al expirar
 *    (la absorción de daño vive en KiCombatServer, esta entidad es solo el visual).
 * Explosiva: al impactar (bloque o entidad) genera daño en ÁREA con caída lineal —
 * radio 1.5 + 0.35×size, daño AoE = 60% del directo. Sin daño a bloques (griefing off).
 * El objetivo directo recibe el daño completo y se excluye del AoE (no doble golpe);
 * el dueño también se excluye (sin auto-daño).
 * Efectos (TechniqueEffect; UNO SOLO por técnica, ver KiTechniqueType.allowsEffect para qué
 * tipo admite cuál):
 *  - PIERCING: atraviesa la primera entidad golpeada y sigue (mismo `pierced` que ya usa
 *    DISK sin necesidad de marcar nada — ver onHitEntity).
 *  - HOMING: applyHoming() curva el rumbo hacia el lock de Ki Sense del dueño, un poco cada
 *    tick.
 *  - FRAGMENTATION: al detonar, spawnFragments() suelta 3-4 bolas hijas más débiles y sin
 *    efecto propio.
 *  - LINGERING: al detonar, spawnLingeringZone() deja una KiLingeringZoneEntity que sigue
 *    dañando unos segundos.
 * Sin gravedad; muere al chocar o al agotar la vida.
 */
public class KiProjectileEntity extends Projectile {

    private static final EntityDataAccessor<Byte> DATA_TYPE =
            SynchedEntityData.defineId(KiProjectileEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_RGB =
            SynchedEntityData.defineId(KiProjectileEntity.class, EntityDataSerializers.INT);
    /** Segundo color (interior), -1 = ninguno. Ver KiTechnique.rgb2. */
    private static final EntityDataAccessor<Integer> DATA_RGB2 =
            SynchedEntityData.defineId(KiProjectileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> DATA_SIZE =
            SynchedEntityData.defineId(KiProjectileEntity.class, EntityDataSerializers.BYTE);
    /** Escala VISUAL por PL del tirador, en % menos 100 (0..50): solo la lee el render. Ver KiCombatServer.powerVisualScale. */
    private static final EntityDataAccessor<Byte> DATA_PL_SCALE =
            SynchedEntityData.defineId(KiProjectileEntity.class, EntityDataSerializers.BYTE);
    /** Ver {@link #freeze(Vec3)} — "/zenkai debug kivfx" congela una copia en el aire para
     *  comparar contra las referencias sin tener que dispararla ni perseguirla en vuelo. */
    private static final EntityDataAccessor<Boolean> DATA_FROZEN =
            SynchedEntityData.defineId(KiProjectileEntity.class, EntityDataSerializers.BOOLEAN);

    /** Retenido por un choque de haces (ver ClashManager). SINCRONIZADO: si solo lo supiera el
     *  servidor, el cliente seguiría prediciendo el avance cada tick y la bola se escaparía del
     *  punto de choque hasta el siguiente paquete de posición, que no llega porque no se mueve. */
    private static final EntityDataAccessor<Boolean> DATA_CLASH_HELD =
            SynchedEntityData.defineId(KiProjectileEntity.class, EntityDataSerializers.BOOLEAN);

    // ── Estela (SOLO cliente): historial de posiciones del centro, cabeza primero.
    //    Lo llena tick() y lo lee KiVfxProjectileRenderer. En server queda vacío. ──
    private final java.util.ArrayDeque<Vec3> trail = new java.util.ArrayDeque<>();
    public java.util.Deque<Vec3> trailHistory() { return trail; }

    /** Techo del historial de estela. Es el máximo que cualquier KiVfxProfile puede pedir; grabar
     *  de más cuesta un Vec3 por tick y ahorra tener el largo declarado en dos sitios. */
    public static final int TRAIL_MAX = 34;

    // ── Camino de la cabeza (SOLO cliente) para el haz ANCLADO: el cuerpo del haz no es la recta
    //    origen→cabeza sino la trayectoria que la cabeza ha recorrido de verdad — con HOMING esa
    //    trayectoria se curva y el haz debe curvarse con ella, como una serpiente que persigue al
    //    objetivo, no una barra recta que solo gira. Se guarda con separación mínima entre puntos
    //    y, si se llena, se ADELGAZA (se tira uno de cada dos y se dobla la separación) en vez de
    //    cortarse, para que un haz larguísimo conserve su origen. ──
    private static final int BEAM_PATH_MAX = 256;
    private static final double BEAM_PATH_MIN_STEP = 0.35;
    private final java.util.ArrayList<Vec3> beamPath = new java.util.ArrayList<>();
    private double beamPathMinSq = BEAM_PATH_MIN_STEP * BEAM_PATH_MIN_STEP;

    /** Centros de la cabeza en cada tick, del primero al último (último = posición del tick
     *  actual). Vista de solo lectura; vacía en servidor y en una copia congelada. */
    public java.util.List<Vec3> beamPath() { return java.util.Collections.unmodifiableList(beamPath); }

    private void recordBeamPath(Vec3 center) {
        if (!beamPath.isEmpty() && beamPath.get(beamPath.size() - 1).distanceToSqr(center) < beamPathMinSq) return;
        beamPath.add(center);
        if (beamPath.size() > BEAM_PATH_MAX) {
            java.util.ArrayList<Vec3> thinned = new java.util.ArrayList<>(BEAM_PATH_MAX / 2 + 1);
            for (int i = 0; i < beamPath.size(); i += 2) thinned.add(beamPath.get(i));
            thinned.add(beamPath.get(beamPath.size() - 1));
            beamPath.clear();
            beamPath.addAll(thinned);
            beamPathMinSq *= 4.0; // doble separación = cuádruple en distancia al cuadrado
        }
    }

    /** Desduplicador de efectos por tick para el renderer, que corre por FRAME. Devuelve true
     *  una sola vez por tick. Cliente: en servidor nadie lo llama. */
    private int lastFxTick = -1;
    public boolean consumeFxTick() {
        if (lastFxTick == tickCount) return false;
        lastFxTick = tickCount;
        return true;
    }

    // ── Base perpendicular ESTABLE para geometría de estela EN ESPACIO DE MUNDO (SOLO cliente).
    //    Nació para la estela en doble hélice (KiVfxProfile.helixTrail) pero KiVfxProjectileRenderer.
    //    renderTrail() la reutiliza también para la estela RECTA de cualquier haz: los dos casos
    //    necesitan lo mismo, un ancho que NO dependa de la cámara (ver el javadoc de
    //    KiRibbon para el bug de "volteo" que esto evita, ver KiAxis). Se fija UNA
    //    SOLA VEZ, la primera vez que hace falta, a partir de la dirección de vuelo EN ESE
    //    INSTANTE — nunca se recalcula después. Si se recalculara contra la dirección
    //    instantánea, un giro brusco del proyectil (p. ej. HOMING corrigiendo el rumbo)
    //    retorcería la geometría de golpe en vez de dejarla girar suavemente (misma lección que la
    //    referencia de velocidad que tuvo FlightMovement (quitada): no derivar "cómo debería ser esto ahora" de un valor que
    //    cambia tick a tick). ──
    private Vec3 flightRight, flightUp;

    // ── Punto de disparo del HAZ ANCLADO (SOLO cliente, ver KiVfxProfile.column): de dónde sale
    //    el tubo que se alarga hasta la cabeza. Se fija la PRIMERA vez que el renderer lo pide
    //    (posición del centro al aparecer en el cliente, que es la de las manos del dueño) y no
    //    se mueve después: si siguiera al dueño, un haz disparado en vuelo se doblaría con él. ──
    private Vec3 beamOrigin;

    public Vec3 beamOrigin(Vec3 ifUnset) {
        if (beamOrigin == null) { beamOrigin = ifUnset; beamSpawn = ifUnset; }
        return beamOrigin;
    }

    /** Donde se fijó la boca la PRIMERA vez (el punto de salida del proyectil), antes de seguir a las manos. Solo cliente. */
    private Vec3 beamSpawn;

    public Vec3 beamSpawn() { return beamSpawn; }

    /** Mueve la boca del haz (solo cliente): la sigue a las manos del dueño mientras dura su clip de disparo, ver
     *  KiVfxProjectileRenderer.columnOrigin. */
    public void moveBeamOrigin(Vec3 to) { this.beamOrigin = to; }

    /** Ancla del dueño que sigue la boca del haz (solo cliente; ordinal de TechniquePosition, -1 = sin elegir, -2 = ninguna). */
    private int beamAnchor = -1;

    public int beamAnchor() { return beamAnchor; }

    public void setBeamAnchor(int a) { this.beamAnchor = a; }

    /** @return [derecha, arriba] — perpendiculares entre sí y a la dirección de vuelo fijada en
     *  el primer uso. */
    public Vec3[] flightBasis() {
        if (flightRight == null) {
            Vec3 dir = getDeltaMovement();
            if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, 0, 1);
            dir = dir.normalize();
            // "Arriba" de referencia: el eje mundo Y, salvo que el proyectil vuele casi vertical
            // (dir paralelo a Y), donde ese cruce degenera a un vector casi nulo.
            Vec3 worldUp = Math.abs(dir.y) > 0.999 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            flightRight = dir.cross(worldUp).normalize();
            flightUp = flightRight.cross(dir).normalize();
        }
        return new Vec3[]{flightRight, flightUp};
    }

    // ── DISK (siempre) y PIERCING (si se eligió ese efecto): ids de entidades ya atravesadas
    //    (solo server, para no re-golpear). No persiste en NBT a propósito: el proyectil vive
    //    segundos. ──
    private final java.util.Set<Integer> pierced = new java.util.HashSet<>();

    private double damage = 0;
    /** Margen de impacto por bloque de ancho del hitbox. El cuerpo se DIBUJA a 1.5x el ancho (radio
     *  0.75x, ver KiTechniqueType.visualDiameter); 0.6 deja el impacto un poco por dentro de la
     *  silueta visible, para que rozar el borde brillante no cuente como golpe pero sí el cuerpo. */
    private static final float HIT_MARGIN_PER_WIDTH = 0.6F;

    private int life = 100;
    private TechniqueEffect effect = TechniqueEffect.NONE;

    public KiProjectileEntity(EntityType<? extends KiProjectileEntity> type, Level level) {
        super(type, level);
        this.noPhysics = false;
        // En el CONSTRUCTOR, no en configure(): noCulling solo lo lee el renderer del CLIENTE
        // (EntityRenderer.shouldRender), y configure() corre solo en el servidor — en el cliente
        // la entidad nace del paquete de spawn por aquí. Con el flag puesto solo en configure(),
        // el cliente recortaba la técnica por su HITBOX, más pequeño que lo que se dibuja: la
        // BARRIER desaparecía entera según el ángulo de la cámara en tercera persona (reporte del
        // usuario 2026-09-24) y las estelas largas se cortaban al salir la cabeza de pantalla.
        this.noCulling = true;
    }

    /** Configuración al disparar (solo servidor; el data syncer propaga al cliente). */
    public void configure(LivingEntity owner, KiTechniqueType type, int rgb, int size,
                          double damage, int lifeTicks, TechniqueEffect effect) {
        setOwner(owner);
        this.channelAnchor = owner == null ? null : owner.position();
        this.entityData.set(DATA_TYPE, (byte) type.ordinal());
        this.entityData.set(DATA_RGB, rgb & 0xFFFFFF);
        this.entityData.set(DATA_SIZE, (byte) size);
        this.damage = damage;
        this.life = lifeTicks;
        this.effect = (effect == null || !type.allowsEffect(effect))
                ? TechniqueEffect.NONE : effect;
        refreshDimensions();
    }

    /** Tag para localizar y limpiar SOLO las entidades creadas por "/zenkai debug kivfx" —
     *  nunca un proyectil de combate real, aunque comparta clase. */
    public static final String DEBUG_TAG = "zenkai_debug_kivfx";

    /**
     * Congela esta entidad para inspección visual ("/zenkai debug kivfx spawn"): a partir de
     * aquí {@link #tick()} no la mueve, no comprueba impactos y no la hace expirar — se queda
     * flotando exactamente donde esté hasta que alguien la borre ("kivfx clear").
     * {@code facing} se guarda como velocidad (nunca aplicada a la posición mientras esté
     * congelada, ver tick()) solo para que lo que SÍ lee {@code getDeltaMovement()} sin mirar si
     * el tipo viaja de verdad —la orientación de formas no-esféricas en
     * {@code KiVfxProjectileRenderer.render()} y la base perpendicular de {@link #flightBasis()}—
     * siga dando una dirección coherente en vez de un vector nulo.
     * NO rellena la estela aquí: esta clase es COMÚN a servidor y cliente, y la estela depende
     * de {@code KiVfxProfile} (código de cliente) para saber cuántos puntos/qué tan separados —
     * la sintetiza {@code KiVfxProjectileRenderer.synthesizeFrozenTrail} la primera vez que la
     * dibuja, en el único sitio que ya conoce esa clase.
     */
    public void freeze(Vec3 facing) {
        this.entityData.set(DATA_FROZEN, true);
        setDeltaMovement(facing.lengthSqr() > 1.0e-6 ? facing.normalize() : new Vec3(0, 0, 1));
        addTag(DEBUG_TAG);
    }

    public boolean isFrozen() { return this.entityData.get(DATA_FROZEN); }

    public KiTechniqueType techniqueType() {
        int i = this.entityData.get(DATA_TYPE);
        KiTechniqueType[] all = KiTechniqueType.values();
        return all[Math.min(Math.max(i, 0), all.length - 1)];
    }

    public int rgb()  { return this.entityData.get(DATA_RGB); }
    public int rgb2() { return this.entityData.get(DATA_RGB2); }

    /** Tras configure(): el segundo color no está en su firma para no tocar a los que no lo
     *  tienen (NPCs, KiAttackGoal). */
    public void setRgb2(int v) { this.entityData.set(DATA_RGB2, v < 0 ? -1 : (v & 0xFFFFFF)); }
    public int size() { return this.entityData.get(DATA_SIZE); }

    /** Tras configure(): fija la escala visual por PL del tirador (ver KiCombatServer.powerVisualScale); el hitbox la sigue a la mitad. */
    public void setPowerScale(double kiPower) {
        this.entityData.set(DATA_PL_SCALE, (byte) (KiCombatServer.powerVisualPct(kiPower) - 100));
    }

    /** Lo que el choque engorda este haz: ayudantes que lo empujan, o el rival que se acaba de tragar. Solo se ve; el hitbox no lo lee. */
    private static final EntityDataAccessor<Float> DATA_CLASH_GROW =
            SynchedEntityData.defineId(KiProjectileEntity.class, EntityDataSerializers.FLOAT);
    /** Solo cliente: el grosor persigue al valor sincronizado, no salta. */
    private float shownGrow = 1f, shownGrowO = 1f;

    public void setClashGrow(float g) { this.entityData.set(DATA_CLASH_GROW, g); }
    public float clashGrow() { return this.entityData.get(DATA_CLASH_GROW); }

    /** Multiplicador con el que se DIBUJA: escala por PL y engorde del choque. */
    public float drawScale(float partialTick) {
        return visualScale() * (shownGrowO + (shownGrow - shownGrowO) * partialTick);
    }

    /** 1,0..2,0: multiplicador del tamaño VISUAL del haz/bola; el hitbox solo sigue la mitad del exceso ({@link KiCombatServer#powerHitboxScale}). */
    public float visualScale() { return 1f + this.entityData.get(DATA_PL_SCALE) / 100f; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TYPE, (byte) KiTechniqueType.BLAST.ordinal());
        builder.define(DATA_RGB, 0xFFFFFF);
        builder.define(DATA_RGB2, -1);
        builder.define(DATA_SIZE, (byte) 1);
        builder.define(DATA_PL_SCALE, (byte) 0);
        builder.define(DATA_FROZEN, false);
        builder.define(DATA_CLASH_HELD, false);
        builder.define(DATA_CLASH_GROW, 1f);
    }

    // ── Choque de haces (lo orquesta feature/technique/clash/ClashManager) ──

    public boolean isClashHeld() { return this.entityData.get(DATA_CLASH_HELD); }

    /** Daño con el que se disparó (el que se compara y se suma en un choque). */
    public double damage() { return damage; }

    /** Retiene el proyectil en el sitio (true) o lo suelta (false). Retenido no avanza, no
     *  comprueba impactos y no gasta vida. */
    public void setClashHeld(boolean held) {
        this.entityData.set(DATA_CLASH_HELD, held);
    }

    /** ¿Puede participar en un choque? Solo lo que VIAJA, golpea y no atraviesa por identidad. */
    /**
     * ALIMENTADOR de un choque de haces (fase 3 del choque por equipos): el haz de quien se UNE a
     * un choque sale de sus manos y vuela hasta la esfera, donde ClashManager lo retiene. Mientras
     * vuela no puede empezar otro choque ni golpear a nada — es solo el chorro que conecta al
     * ayudante con la esfera (el haz anclado se dibuja desde donde el cliente lo vio nacer, sus
     * manos, hasta la cabeza). Solo servidor: el cliente no necesita saberlo.
     */
    private boolean clashFeeder;

    public void markClashFeeder() {
        this.clashFeeder = true;
        this.life = Integer.MAX_VALUE; // ClashManager lo retira al acabar el choque
    }

    public boolean isClashFeeder() { return clashFeeder; }

    /** Dónde estaba el dueño al disparar (solo servidor). Ver {@link #ownerDrift()}. */
    private Vec3 channelAnchor;

    /** Cuánto se movió el dueño desde que disparó, en bloques (solo servidor). */
    public double ownerDrift() {
        return channelAnchor == null || getOwner() == null ? 0.0 : getOwner().position().distanceTo(channelAnchor);
    }

    /** Slot de la técnica del jugador que lo disparó (-1 = un mob u otra cosa): el choque ganado devuelve la recarga de ESE slot. */
    private int techSlot = -1;

    public void setTechSlot(int slot) { this.techSlot = slot; }
    public int techSlot() { return techSlot; }

    public boolean canClash() {
        return !clashFeeder && !isFrozen() && !isClashHeld() && techniqueType().travels()
                && techniqueType().clashMode() != com.hmc.zenkai.feature.technique.clash.ClashMode.NONE && damage > 0.0;
    }

    /**
     * El haz ganador sale de nuevo, ya reforzado, hacia el perdedor. Es el MISMO proyectil (mismo
     * tipo, color y camino de cabeza), así que visualmente el haz se alarga desde el ganador
     * atravesando el punto de choque hasta el rival.
     * @param dir        dirección de salida (se normaliza)
     * @param speedMult  fracción de la velocidad normal del tipo
     * @param newDamage  daño ya sumado
     */
    public void clashRelaunch(Vec3 dir, double speedMult, double newDamage,
                              LivingEntity homeOn, double homingTurn, double homingRange, int arrivalTicks) {
        this.returnHomeTarget = homeOn == null || homingTurn <= 0.0 ? null : homeOn.getUUID();
        this.returnHomeTurn = homingTurn;
        this.returnHomeRange = homingRange;
        this.damage = newDamage;
        this.pierced.clear();
        this.flightRight = null; // la dirección cambió: la base del haz se recalcula
        this.life = Math.max(this.life, 100);
        // Velocidad: la normal × speedMult, pero NUNCA tan lenta que el perdedor la vea venir: llega en `arrivalTicks` como mucho.
        double speed = techniqueType().speed() * speedMult;
        if (arrivalTicks > 0) speed = Math.max(speed, dir.length() / arrivalTicks);
        setDeltaMovement(dir.normalize().scale(speed));
        setClashHeld(false);
        this.hasImpulse = true;
    }

    /**
     * Desvío LATERAL del kiai: aparta el proyectil hacia un lado y un poco hacia arriba SIN cambiar
     * de dueño ni devolverlo (devolver proyectiles es cosa del parry). Pasa a su lado en vez de
     * golpear a quien lo desvió. Conserva la velocidad.
     */
    public void scatter(java.util.Random rng) {
        Vec3 vel = getDeltaMovement();
        double speed = vel.length();
        if (speed < 1.0e-6) return;
        Vec3 fwd = vel.scale(1.0 / speed);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 side = fwd.cross(up);
        side = side.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : side.normalize();
        if (rng.nextBoolean()) side = side.scale(-1.0);
        Vec3 dir = fwd.scale(0.25).add(side.scale(0.75)).add(up.scale(0.35 + 0.25 * rng.nextDouble()))
                .normalize();
        setDeltaMovement(dir.scale(speed));
        this.hasImpulse = true;
    }

    /**
     * Desvío del parry NORMAL: como {@link #scatter}, pero además el proyectil ya no puede volver a
     * golpear a quien lo desvió (se añade a {@code pierced}): sin esto, un haz grande que sigue solapando
     * al defensor el tick siguiente le haría el daño que acaba de parar. Solo el parry PERFECTO devuelve
     * el proyectil a su dueño ({@link #deflect}).
     */
    public void scatterAround(java.util.Random rng, Entity parrier) {
        pierced.add(parrier.getId());
        scatter(rng);
    }

    // Guiado del golpe de vuelta de un choque: persigue al perdedor, pero SOLO mientras esté
    // dentro de returnHomeRange. Fuera de ese radio vuela recto, así que alejarse lo bastante
    // (p. ej. con Transmisión Instantánea) sigue siendo una forma de esquivarlo.
    private java.util.UUID returnHomeTarget;
    private double returnHomeTurn;
    private double returnHomeRange;

    private void applyReturnHoming() {
        if (!(level() instanceof ServerLevel sl)) return;
        if (!(sl.getEntity(returnHomeTarget) instanceof LivingEntity t) || !t.isAlive()) {
            returnHomeTarget = null;
            return;
        }
        Vec3 toTarget = com.hmc.zenkai.feature.technique.KiAim.chest(t).subtract(getBoundingBox().getCenter());
        double dist = toTarget.length();
        if (dist < 1.0e-4 || dist > returnHomeRange) return;
        Vec3 vel = getDeltaMovement();
        double speed = vel.length();
        if (speed <= 0.0) return;
        setDeltaMovement(vel.normalize().scale(1.0 - returnHomeTurn)
                .add(toTarget.normalize().scale(returnHomeTurn))
                .normalize().scale(speed));
    }

    /** Empate: el haz detona donde está, con su daño reducido. */
    public void clashDetonate(double damageFraction) {
        this.damage *= Math.max(0.0, damageFraction);
        detonate(position().add(0, getBbHeight() * 0.5, 0), null);
        discard();
    }

    /** Se disipa sin daño (el haz perdedor, absorbido por el ganador). */
    public void clashDissipate() {
        if (level() instanceof ServerLevel sl) {
            Vec3 c = position().add(0, getBbHeight() * 0.5, 0);
            sl.sendParticles(ModParticles.spark(rgb(), 1.0f), c.x, c.y, c.z,
                    10 + size() * 2, 0.4, 0.4, 0.4, 0.2);
        }
        discard();
    }

    @Override
    public void onSyncedDataUpdated(@NotNull EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SIZE.equals(key) || DATA_TYPE.equals(key) || DATA_PL_SCALE.equals(key)) refreshDimensions();
        // Al chocar la cabeza salta al punto de encuentro: con el camino grabado el haz se doblaría para llegar. Se borra (recto de
        // las manos a la esfera) y al soltarse se guarda ese punto, que es donde gira el haz de vuelta.
        if (DATA_CLASH_HELD.equals(key) && level() != null && level().isClientSide) {
            beamPath.clear();
            if (!isClashHeld()) beamPath.add(getBoundingBox().getCenter());
        }
    }

    @Override
    public @NotNull EntityDimensions getDimensions(@NotNull Pose pose) {
        // Un tamaño 5 no significa lo mismo en un láser que en un big blast: la escala vive en
        // el tipo, que es quien conoce su propia proporción.
        // El hitbox sigue al render por PL SOLO a la mitad del exceso (KiCombatServer.powerHitboxScale): el PL ya sube el daño, y un
        // hitbox igual de grande que el visual sería una segunda ventaja por lo mismo. El choque de haces y la Explosión no lo leen.
        float d = (float) (techniqueType().projectileSize(size()) * KiCombatServer.powerHitboxScale(visualScale()));
        return EntityDimensions.scalable(d, d);
    }

    /** Media altura del cuerpo que choca con bloques: lo que sobresalga de ahí se hunde en el suelo. */
    private static final double BLOCK_CORE = 0.35;

    @Override
    public void tick() {
        super.tick();
        captureCasterForm();

        // Congelada por "/zenkai debug kivfx" (ver freeze()): ni movimiento, ni detección de
        // impacto, ni cuenta atrás de vida — se queda exactamente donde está hasta que se borre
        // a mano. Antes de cualquier otra rama, incluida la de "no viaja": una BARRIER/EXPLOSION
        // congelada tampoco debe seguir al dueño.
        if (isFrozen()) return;

        if (level().isClientSide) {
            shownGrowO = shownGrow;
            shownGrow += (clashGrow() - shownGrow) * 0.35f;
        }

        // Retenido por un choque de haces: quieto, sin impacto y sin gastar vida (en ambos lados).
        if (isClashHeld()) return;

        // Lo que no viaja va pegado al dueño. La barrera expira sin más; la explosión DETONA
        // al expirar — su `life` es la mecha, no su duración.
        if (!techniqueType().travels()) {
            tickAttached();
            return;
        }

        if (!level().isClientSide && !clashFeeder) {
            // ¿Se cruza con el haz de otro dueño? Si es así, ClashManager lo retiene y este tick
            // no avanza más (los dos quedan en el punto medio).
            if (com.hmc.zenkai.feature.technique.clash.ClashManager.tryStart(this)) return;

            if (returnHomeTarget != null) applyReturnHoming();
            else if (effect == TechniqueEffect.HOMING) applyHoming();
            else if (devTurnDeg != 0f) setDeltaMovement(getDeltaMovement().yRot(devTurnDeg * Mth.DEG_TO_RAD));

            // Margen de impacto contra ENTIDADES proporcional al tamaño de la técnica. Vanilla usa 0.3
            // fijo (getHitResultOnMoveVector) y trata al proyectil como un RAYO: una bola de 4
            // bloques de diámetro solo golpeaba lo que estuviera en su línea central, aunque
            // visualmente envolviera al objetivo. Con el margen escalado, lo que roza el cuerpo que se
            // ve también recibe el golpe.
            float margin = Math.max(0.3F, getBbWidth() * HIT_MARGIN_PER_WIDTH);
            // (ProjectileUtil.getHitResult con margen es privado: se repite aquí su mismo orden —
            // primero el bloque, que acota el recorrido, y después las entidades hasta ese punto.)
            Vec3 start = position();
            Vec3 end = start.add(getDeltaMovement());
            // Contra bloques, justo bajo el CENTRO: por los pies, una Supernova que sale de encima de la cabeza y baja hacia un rival a
            // la misma altura rozaba el suelo y estallaba antes de llegar. Las bolas pequeñas siguen por los pies.
            Vec3 rise = new Vec3(0, Math.max(0.0, getBbHeight() * 0.5 - BLOCK_CORE), 0);
            HitResult hit = level().clip(new net.minecraft.world.level.ClipContext(start.add(rise), end.add(rise),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, this));
            if (hit.getType() != HitResult.Type.MISS) end = hit.getLocation().subtract(rise);
            // Contra entidades el trazo va por el CENTRO del cuerpo, no por los pies (con un Big Blast de 1,5 bloques el de los
            // pies pasaba 0,75 por debajo de lo que se ve).
            Vec3 lift = new Vec3(0, getBbHeight() * 0.5, 0);
            // Generador de barrera (0.7.2): si este tramo ENTRA en una cúpula desde fuera, choca contra ella antes que
            // contra nada de dentro: le resta integridad y explota en el punto de entrada (un poco por fuera, para que el
            // área no cuente como «dentro»). Lo que sale desde dentro no choca.
            com.hmc.zenkai.feature.barrier.BarrierFields.Hit dome = level() instanceof net.minecraft.server.level.ServerLevel bsl
                    ? com.hmc.zenkai.feature.barrier.BarrierFields.crossing(bsl, start.add(lift), end.add(lift),
                            // El ki del dueño de la barrera y de su party entra desde fuera.
                            at -> bsl.getBlockEntity(at) instanceof com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity own
                                    && own.letsThrough(getOwner())) : null;
            if (dome != null && level() instanceof net.minecraft.server.level.ServerLevel bsl
                    && bsl.getBlockEntity(dome.generator()) instanceof com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity gen) {
                gen.absorb(bsl, damage, dome.point());
                Vec3 back = getDeltaMovement().lengthSqr() > 1.0e-6 ? getDeltaMovement().normalize().scale(0.4) : Vec3.ZERO;
                detonate(dome.point().subtract(back).subtract(lift), null);
                discard();
                return;
            }
            EntityHitResult entityHit = null;
            // A QUEMARROPA (2026-11-28, reporte del usuario: «el wave a quema ropa no golpea, solo atraviesa»): el primer tick
            // barre también desde los ojos del lanzador hasta donde nace el proyectil — lo que está entre medias (un enemigo
            // pegado a las manos) quedaba DETRÁS del primer trazo.
            if (!firstSweepDone) {
                firstSweepDone = true;
                if (getOwner() instanceof LivingEntity le) {
                    entityHit = entityHitAlong(le.getEyePosition(), start.add(lift), margin);
                }
            }
            if (entityHit == null) entityHit = entityHitAlong(start.add(lift), end.add(lift), margin);
            if (entityHit != null) hit = entityHit;
            if (hit.getType() != HitResult.Type.MISS) {
                onHit(hit);
                if (isRemoved()) return;
            }
        }

        Vec3 vel = getDeltaMovement();
        Vec3 next = position().add(vel);

        setPos(next.x, next.y, next.z);

        // Estela: historial de posiciones en cliente (cabeza primero). Se graba SIEMPRE hasta
        // TRAIL_MAX y es el cliente (KiVfxProfile) quien decide cuántos puntos dibuja y con qué
        // ancho. Antes la longitud la mandaba el enum, que es código común: con eso, activar
        // una estela era tocar código de identidad compartido con el servidor.
        if (level().isClientSide) {
            trail.addFirst(position().add(0, getBbHeight() * 0.5, 0));
            while (trail.size() > TRAIL_MAX) trail.removeLast();
            recordBeamPath(trail.getFirst());
        }

        if (!level().isClientSide && --life <= 0) discard();
    }

    /** Sigue el centro del dueño; muere al expirar o si el dueño desaparece. */
    private void tickAttached() {
        Entity owner = getOwner();
        if (owner == null || !owner.isAlive()) {
            if (!level().isClientSide) discard();
            return;
        }
        Vec3 c = owner.position().add(0, owner.getBbHeight() * 0.5, 0);
        setPos(c.x, c.y - getBbHeight() * 0.5, c.z);

        if (!level().isClientSide && --life <= 0) {
            if (techniqueType() == KiTechniqueType.EXPLOSION) detonate(c, null);
            discard();
        }
    }

    @Override
    protected void onHitEntity(@NotNull EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level().isClientSide) return;
        // Tiro al blanco: una diana por disparo, atraviese o no.
        if (hit.getEntity() instanceof com.hmc.zenkai.content.entity.misc.PracticeTargetEntity target) {
            com.hmc.zenkai.feature.training.TargetPractice.onHit(this, target);
            discard();
            return;
        }
        // Parry: si el golpeado está en su ventana, el proyectil se desvía y vuelve a su dueño en
        // vez de hacer daño. Sigue volando (no detona ni se descarta).
        if (hit.getEntity() instanceof ServerPlayer parrier
                && com.hmc.zenkai.feature.combat.ParryServer.tryParryProjectile(parrier, this)) {
            return;
        }
        LivingEntity owner = getOwner() instanceof LivingEntity le ? le : null;
        if (bodyChange) {
            if (owner instanceof com.hmc.zenkai.content.entity.namek.GinyuEntity ginyu && hit.getEntity() instanceof ServerPlayer sp
                    && !com.hmc.zenkai.event.CombatZenkaiHooks.isBlockingNow(sp)) {
                com.hmc.zenkai.feature.combat.BodySwap.start(ginyu, sp);
            }
            discard();
            return;
        }

        if (level().getServer() == null || ModGameRules.enableKiDamage(Objects.requireNonNull(level().getServer()))) {
            strike(hit.getEntity(),
                    damageSources().source(ModDamageTypes.forKiHit(techniqueType()), this, owner),
                    (float) damage);
        }

        // DISK atraviesa SIEMPRE (es su identidad de tipo, ver KiTechniqueType.allowsEffect);
        // PIERCING pone el mismo mecanismo a disposición de los demás tipos como una elección.
        // En los dos casos: marca al objetivo y sigue volando, sin detonar — el impacto con
        // bloque (onHit) sigue siendo lo único que dispara la explosión de un proyectil
        // perforante, nada de un tren de explosiones por cada entidad de por medio.
        if (techniqueType() == KiTechniqueType.DISK || effect == TechniqueEffect.PIERCING || machinePierces()) {
            pierced.add(hit.getEntity().getId());
            return;
        }

        detonate(hit.getEntity().position(), hit.getEntity());
        discard();
    }

    /**
     * HOMING: si el dueño tiene un lock válido (tecla de fijar), curva el rumbo hacia el objetivo
     * un poco cada tick — corrección SUAVE, no un misil de persecución perfecta. Desde 0.5.1 el
     * lock es una función base (ya no exige Ki Sense): el gate es SkillEffects.lockOnBlocked, que
     * solo cierra la config del servidor (lock_on.enabled / lock_on.while_flying). Sin lock, o con
     * el lock inválido (SenseServerState.lockedTarget), no corrige nada y vuela recto como
     * cualquier otro proyectil.
     *
     * El peso (lock_on.homing_turn, 0.20 por defecto) es el PESO de la mezcla, no un ángulo: el
     * giro máximo por tick sale de atan(t/(1-t)). 0.144 daba 9.6° por tick; 0.20 da ~14°. Se
     * sube el peso y no el ángulo porque es lo que de verdad hay escrito en la fórmula; si algún
     * día se quiere razonar en grados, hay que cambiar la mezcla por una rotación acotada, no
     * reinterpretar este valor.
     */
    private void applyHoming() {
        if (!(getOwner() instanceof ServerPlayer sp)) return;
        if (SkillEffects.lockOnBlocked(sp)) return;
        // lockedTarget valida existencia en este nivel, vida y distancia: un id viejo del cliente
        // (otra dimensión, objetivo muerto) ya no curva el proyectil hacia la nada.
        LivingEntity le = SenseServerState.lockedTarget(sp);
        if (le == null) return;
        double turn = ServerConfig.lockOnHomingTurn();
        if (turn <= 0.0) return;

        Vec3 toTarget = com.hmc.zenkai.feature.technique.KiAim.chest(le).subtract(getBoundingBox().getCenter());
        if (toTarget.lengthSqr() < 1.0E-4) return;

        Vec3 vel = getDeltaMovement();
        double speed = vel.length();
        if (speed <= 0.0) return;

        Vec3 newDir = vel.normalize().scale(1.0 - turn)
                .add(toTarget.normalize().scale(turn))
                .normalize();
        setDeltaMovement(newDir.scale(speed));
    }

    @Override
    protected void onHit(@NotNull HitResult hit) {
        super.onHit(hit);
        if (!level().isClientSide && hit.getType() == HitResult.Type.BLOCK) {
            detonate(hit.getLocation(), null);
            discard();
        }
    }

    /** Poder de ki de referencia con el que se calculó el daño. Se congela al desviar,
     *  porque a partir de ahí el dueño ya no es quien disparó y la defensa del receptor
     *  se escala contra el poder del ORIGINAL, no contra el de quien lo devolvió. */
    private double refPower = 0.0;

    public double refPower() { return refPower; }

    /** Multiplicador de estadísticas de quien LANZÓ (0 = aún sin anotar). Se congela como {@link #refPower}: desviar la onda o
     *  destransformarse con ella en vuelo no cambia la compensación de forma ({@code DefenseCurve.formDivisor}). */
    private double casterFormMultiplier = 0.0;

    public double casterFormMultiplier() { return casterFormMultiplier; }

    private void captureCasterForm() {
        if (casterFormMultiplier > 0.0 || level().isClientSide) return;
        if (getOwner() == null) return;
        casterFormMultiplier = com.hmc.zenkai.feature.combat.DefenseCurve.statMultiplierOf(getOwner());
    }

    /** Disparo de máquina: poder del dueño de la torreta como referencia de defensa (misma regla que un ki de jugador). */
    public void setRefPower(double power) { this.refPower = Math.max(0.0, power); }

    /**
     * Impacto: daño en ÁREA siempre, rotura de bloques con el efecto EXPLOSIVE o con `breaks_blocks`.
     * ANTES el área y la destrucción iban juntas bajo la marca `explosive`; separarlas es lo
     * que hace que la marca signifique una cosa sola. Consecuencia asumida: ahora cualquier técnica
     * reparte algo de área, según el aoeFactor de su tipo (un láser, un 20 %).
     * El objetivo directo y el dueño quedan fuera del área: el primero ya cobró el golpe
     * entero y el segundo nunca se daña a sí mismo — el autodaño de la explosión es otra cosa
     * y se aplica en KiFirePacket.
     */
    /** Radio de efectos desde el que un impacto lleva el dibujo de su familia y marca el suelo. */
    private static final double IMPACT_FX_MIN = 1.2;

    private void detonate(Vec3 center, Entity directHit) {
        if (!(level() instanceof ServerLevel sl)) return;
        if (com.hmc.zenkai.feature.training.TargetPractice.isPracticeShot(this)) return;   // entrenando no se daña ni se rompe nada

        double radius = techniqueType().explosionRadius(size()) * machineAreaMult;
        if (radius <= 0.0) return;

        // Roca agrietada y cristales colgantes de las cuevas de Namek: ceden a cualquier impacto, lleve o no Explosivo.
        com.hmc.zenkai.worldgen.NamekCaveKi.onImpact(sl, center, radius, getOwner());

        // Radio de los EFECTOS del impacto (destello, chispas, onda de choque y, en el cliente, el humo que sale de ella): el del área
        // por el tamaño visual del tirador (×1,0-×2,0, solo pinta). El área que hace DAÑO sigue siendo `radius`.
        double fxRadius = techniqueType().effectRadius(size(), visualScale() * Math.sqrt(clashGrow()));
        double aoe = techniqueType().aoeFactor();
        double edge = techniqueType().aoeEdgeFalloff();
        LivingEntity owner = getOwner() instanceof LivingEntity le ? le : null;
        // Humo, polvo y marca: solo si revienta contra el terreno (nunca contra una criatura) y según lo que pega.
        boolean onGround = directHit == null
                && sl.getBlockCollisions(null, AABB.ofSize(center, 2.0, 2.0, 2.0)).iterator().hasNext();
        float groundRadius = onGround ? (float) (fxRadius * com.hmc.zenkai.feature.combat.ImpactFx.damageForce(damage)) : 0f;

        if (aoe > 0.0 && ModGameRules.enableKiDamage(sl.getServer())) {
            for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class,
                    AABB.ofSize(center, radius * 2, radius * 2, radius * 2),
                    t -> t.isAlive() && t != getOwner() && t != directHit && (!machineShot || machineMayHit(t)))) {
                double dist = target.position().add(0, target.getBbHeight() * 0.5, 0)
                        .distanceTo(center);
                if (dist > radius) continue;
                // Dentro de una barrera y la explosión fuera: a cubierto (0.7.2).
                if (com.hmc.zenkai.feature.barrier.BarrierFields.shields(sl, center, target.position().add(0, target.getBbHeight() * 0.5, 0))) continue;
                // Los proyectiles caen a cero en el borde; la explosión conserva `edge`, que es
                // lo que la convierte en una zona de muerte y no en un golpe con halo.
                double falloff = 1.0 - (1.0 - edge) * (dist / radius);
                strike(target, damageSources().source(ModDamageTypes.KI_EXPLOSION, this, owner),
                        (float) (damage * aoe * falloff));
            }
            // Los cuerpos de jugador no son seres vivos: el área los alcanza aparte (solo con body_griefing, lo decide el cuerpo).
            for (com.hmc.zenkai.content.entity.misc.PlayerBodyEntity body : sl.getEntitiesOfClass(
                    com.hmc.zenkai.content.entity.misc.PlayerBodyEntity.class,
                    AABB.ofSize(center, radius * 2, radius * 2, radius * 2), b -> b != directHit && !machineShot)) {
                if (body.position().add(0, 0.5, 0).distanceTo(center) <= radius)
                    body.hurt(damageSources().source(ModDamageTypes.KI_EXPLOSION, this, owner), (float) damage);
            }
        }

        // Destello teñido del color de LA TÉCNICA, siempre — sea cual sea el efecto y pase lo
        // que pase después (grief, fragmentos, zona persistente). ANTES el impacto de un blast
        // caía siempre en el humo gris genérico de vainilla: una bola cargada y disparada de un
        // color concreto explotaba en gris, rompiendo la identidad de color que SÍ tienen la
        // carga (KiVfxChargeRenderer) y el vuelo (KiVfxProjectileRenderer). Mismo ModParticles.impact/
        // spark que ya usan PhysicalCombatServer (golpes físicos) y KiInfusionShooting
        // (infusión de ki) para su propio destello de impacto.
        //
        // TOPE en 4.5. Hasta 2026-10-01 `ki_impact_*.png` era un icono pixel-art de 32x32 con
        // bordes dentados y el tope era 3.0: más grande, el filtro nearest del atlas lo ampliaba
        // hasta un "sol" con anillos duros SIN shaders (confirmado con capturas del usuario). Ahora
        // son 64x64 con degradados continuos (tools/gen_ki_impact_fx.py: núcleo, destellos y un
        // anillo de choque que se expande), que aguantan la ampliación; el tope sigue existiendo
        // para que un EXPLOSION enorme no tape la pantalla con un solo quad. Una cifra más alta
        // solo se justifica mirando un impacto grande en juego, no por la fórmula.
        // La técnica EXPLOSION (la explosión final) dibuja además su detonación a tamaño REAL en el cliente: cúpula de luz, ondas
        // de suelo, polvo y lo que queda después (ExplosionBlastFx). El destello de abajo, con su tope, hace de fogonazo central.
        long ownerPl = com.hmc.zenkai.feature.combat.ImpactFx.powerOf(getOwner());
        if (techniqueType() == KiTechniqueType.EXPLOSION) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(sl, null, center.x, center.y, center.z,
                    Math.max(96.0, radius * 6.0),
                    new com.hmc.zenkai.feature.technique.KiExplosionFxPacket(center.x, center.y, center.z, (float) radius, groundRadius, smokeDensity(), rgb(),
                            ownerPl >= com.hmc.zenkai.feature.combat.ImpactFx.SHOCK_MIN_PL));
        } else {
            boolean shock = com.hmc.zenkai.feature.combat.ImpactFx.hasShock(fxRadius, ownerPl);
            boolean smoke = com.hmc.zenkai.feature.combat.ImpactFx.hasSmoke(groundRadius)
                    // El chorro que pega fuerte levanta su cortina de humo aunque cada bola sea pequeña.
                    || onGround && techniqueType().fireMode() == com.hmc.zenkai.feature.technique.KiFireMode.STREAM
                    && com.hmc.zenkai.feature.combat.ImpactFx.damageForce(damage) >= 0.6 && random.nextInt(3) == 0;
            // Ki grande (P4.6): onda de choque para los de alrededor. SIN fotograma de impacto (decisión del usuario, 2026-11-27:
            // el fotograma queda solo para el HEAVY_BLOW cargado al máximo; en el ki sobraba).
            // EXPLOSION no pasa por aquí: su onda la lanza el cliente al recibir KiExplosionFxPacket.
            Entity ownerEntity = getOwner();
            Vec3 dir = ownerEntity != null && ownerEntity != directHit && center.distanceToSqr(ownerEntity.position()) > 1.0e-4
                    ? center.subtract(ownerEntity.position()).normalize() : Vec3.ZERO;
            com.hmc.zenkai.feature.combat.ImpactFx.send(sl, center, (float) fxRadius, groundRadius, smokeDensity(),
                    com.hmc.zenkai.feature.combat.ImpactFxPacket.STYLE_NORMAL, shock, false, smoke, ownerEntity, directHit, dir);
        }
        float flashScale = Math.min(4.5f, 1.0f + (float) fxRadius * 0.18f);
        sl.sendParticles(ModParticles.impact(rgb(), flashScale),
                center.x, center.y, center.z, 1, 0.0, 0.0, 0.0, 0.0);
        sl.sendParticles(ModParticles.spark(rgb(), 1.0f),
                center.x, center.y, center.z, 6 + (int) Math.round(fxRadius * 2.0),
                fxRadius * 0.3, fxRadius * 0.3, fxRadius * 0.3, 0.15);

        // Van ANTES del branch de grief (que puede cortar con `return`) porque EXPLOSIVE,
        // FRAGMENTATION y LINGERING son efectos MUTUAMENTE EXCLUYENTES (uno solo por técnica,
        // ver TechniqueEffect): si `effect` es FRAGMENTATION o LINGERING, nunca es EXPLOSIVE,
        // así que este orden no cambia nada salvo garantizar que sí se ejecutan.
        if (fxRadius >= IMPACT_FX_MIN && techniqueType() != KiTechniqueType.EXPLOSION
                && techniqueType().fireMode() != com.hmc.zenkai.feature.technique.KiFireMode.STREAM) {
            boolean breaks = (effect == TechniqueEffect.EXPLOSIVE || techniqueType().breaksBlocks()) && ModGameRules.enableKiGriefing(sl.getServer());
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(sl, null, center.x, center.y, center.z, 96.0,
                    new com.hmc.zenkai.feature.technique.KiImpactPacket(center, getDeltaMovement(), (float) fxRadius, groundRadius, techniqueType(), rgb(), !breaks));
        }
        if (effect == TechniqueEffect.FRAGMENTATION) spawnFragments(center, owner);
        if (effect == TechniqueEffect.LINGERING) spawnLingeringZone(center, owner);

        // Rompe bloques si el jugador eligió EXPLOSIVE O la técnica lo hace de serie (firma de maestro,
        // `breaks_blocks`), y SIEMPRE que la gamerule zenkai_enableKiGriefing esté encendida.
        boolean grief = (effect == TechniqueEffect.EXPLOSIVE || techniqueType().breaksBlocks())
                && ModGameRules.enableKiGriefing(sl.getServer());
        if (grief) {
            // DamageSource explícito (antes null) para que esta rama dé el MISMO mensaje de
            // muerte que la de arriba: con null, vanilla construye su propio DamageSource de
            // explosión atribuido a `this` (el proyectil), y "explotó por el Ki Projectile" en
            // vez del dueño era justo el tipo de mensaje raro que este sistema quiere evitar.
            sl.explode(this, damageSources().source(ModDamageTypes.KI_EXPLOSION, this, owner),
                    new SimpleExplosionDamageCalculator(true, false,
                            Optional.empty(), Optional.empty()),
                    center.x, center.y, center.z, (float) radius, false,
                    Level.ExplosionInteraction.TNT,
                    // Las nubes grises de vainilla, solo para un golpe fuerte contra el terreno.
                    com.hmc.zenkai.feature.combat.ImpactFx.hasSmoke(groundRadius)
                            ? net.minecraft.core.particles.ParticleTypes.EXPLOSION : ModParticles.spark(rgb(), 1.0f),
                    com.hmc.zenkai.feature.combat.ImpactFx.hasSmoke(groundRadius)
                            ? net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER : ModParticles.spark(rgb(), 1.0f),
                    net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(impactSound(fxRadius)));
            return;
        }

        // SIN humo/escombros de vainilla a propósito: ParticleTypes.EXPLOSION_EMITTER/EXPLOSION
        // son una nube gris grande que opacaba el destello teñido de arriba (era justo la queja
        // — "el efecto que puse se ve opacado"), y el escalado por `radius` seguía sin bastar en
        // los tamaños grandes.
        sl.playSound(null, center.x, center.y, center.z, impactSound(fxRadius), SoundSource.PLAYERS,
                1.2f + 0.3f * (float) Math.min(8.0, fxRadius), 0.95f + random.nextFloat() * 0.1f);
    }

    /** Cuánto del humo entero echa esta técnica: según su enfriamiento (5 s o más, entero), para que repetir no tape la vista. */
    private float smokeDensity() {
        return (float) com.hmc.zenkai.feature.combat.ImpactFx.smokeDensity(techniqueType().cooldownTicks());
    }

    /** Impacto por TAMAÑO del estallido, no por técnica: un Blast sobrecargado suena más grande que uno normal. */
    private static net.minecraft.sounds.SoundEvent impactSound(double radius) {
        return (radius < 2.5 ? com.hmc.zenkai.registry.ModSounds.KI_IMPACT_SMALL
                : radius < 5.0 ? com.hmc.zenkai.registry.ModSounds.KI_IMPACT_MEDIUM
                : com.hmc.zenkai.registry.ModSounds.KI_IMPACT_LARGE).get();
    }

    /**
     * FRAGMENTATION: 3-4 bolas pequeñas adicionales, más débiles, en direcciones dispersas.
     * SIN EFECTO propio a propósito (TechniqueEffect.NONE): dejarlas heredar FRAGMENTATION
     * las haría fragmentarse otra vez al impactar, y así hasta el infinito.
     */
    private void spawnFragments(Vec3 center, LivingEntity owner) {
        if (!(level() instanceof ServerLevel sl) || owner == null) return;

        KiTechniqueType type = techniqueType();
        int count = 3 + random.nextInt(2); // 3 o 4
        int fragSize = Math.max(1, size() - 2);
        double fragDamage = damage * 0.30;

        for (int i = 0; i < count; i++) {
            KiProjectileEntity frag = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), sl);
            frag.configure(owner, type, rgb(), fragSize, fragDamage, 30, TechniqueEffect.NONE);
            frag.casterFormMultiplier = casterFormMultiplier;
            frag.setPos(center.x, center.y, center.z);
            frag.setDeltaMovement(randomSpread().scale(type.speed() * 0.8));
            sl.addFreshEntity(frag);
        }
    }

    /** Vector unitario disperso: mayormente hacia fuera y algo hacia arriba, nunca hacia abajo
     *  por completo — una esquirla que solo pica hacia el suelo se lee como un fallo de física. */
    private Vec3 randomSpread() {
        double theta = random.nextDouble() * Math.PI * 2.0;
        double phi = Math.acos(2.0 * random.nextDouble() - 1.0);
        double y = Math.abs(Math.cos(phi)) * 0.6 + 0.2;
        return new Vec3(Math.sin(phi) * Math.cos(theta), y, Math.sin(phi) * Math.sin(theta)).normalize();
    }

    /**
     * LINGERING: zona de daño periódico en el punto de impacto (ver KiLingeringZoneEntity).
     * Radio y duración escalan con el tamaño de la técnica, igual que explosionRadius; el
     * daño por golpe es una FRACCIÓN pequeña del directo porque pega varias veces seguidas —
     * un DoT que iguala al golpe directo cada tick duplicaría el daño total sin avisar.
     */
    private void spawnLingeringZone(Vec3 center, LivingEntity owner) {
        if (!(level() instanceof ServerLevel sl)) return;

        double radius = 1.2 + 0.35 * size();
        double dmgPerHit = Math.max(0.5, damage * 0.10);
        int lifeTicks = 60 + size() * 10; // 3-6.5s según tamaño

        KiLingeringZoneEntity zone =
                new KiLingeringZoneEntity(ModEntities.KI_LINGERING_ZONE.get(), sl);
        zone.configure(owner, dmgPerHit, radius, lifeTicks);
        zone.setPos(center.x, center.y, center.z);
        sl.addFreshEntity(zone);
    }

    /** Giro de prueba en grados por tick (solo el puente de desarrollo, {@code ki_lineup} con {@code turn}): curva el vuelo como
     *  un HOMING sin necesitar lock-on, para las capturas de la hélice del Makankosappo (P4.13). 0 en juego. */
    private float devTurnDeg;

    public void setDevTurn(float degPerTick) { this.devTurnDeg = degPerTick; }

    /** ¿Ya se hizo el barrido desde el lanzador del primer tick? Solo servidor; no va a NBT (un proyectil recargado ya voló). */
    private boolean firstSweepDone;

    /**
     * Primera entidad que toca el segmento {@code from → to}, con el margen de impacto. Sustituye a
     * {@code ProjectileUtil.getEntityHitResult}, que se queda solo con {@code AABB.clip}: ese clip NO devuelve nada si el
     * segmento EMPIEZA dentro de la caja, así que un objetivo que ya envolvía el punto de salida (disparo a quemarropa, o un
     * haz que nace dentro de un enemigo grande) era invisible para el proyectil, que lo atravesaba tick tras tick. Aquí una
     * caja que contiene el inicio cuenta como impacto a distancia 0.
     */
    private EntityHitResult entityHitAlong(Vec3 from, Vec3 to, float margin) {
        AABB search = new AABB(from, to).inflate(1.0 + margin + getBbWidth());
        Entity inside = null, crossed = null;
        double insideD = Double.MAX_VALUE, crossedD = Double.MAX_VALUE;
        Vec3 crossedAt = null;
        for (Entity e : level().getEntities(this, search, this::canHitEntity)) {
            AABB box = e.getBoundingBox().inflate(margin);
            if (box.contains(from)) {
                // Dentro de varias cajas a la vez: la de centro más cercano. Tiene prioridad sobre cualquier corte del segmento.
                double d = from.distanceToSqr(e.getBoundingBox().getCenter());
                if (d < insideD) { inside = e; insideD = d; }
                continue;
            }
            Optional<Vec3> at = box.clip(from, to);
            if (at.isPresent()) {
                double d = from.distanceToSqr(at.get());
                if (d < crossedD) { crossed = e; crossedD = d; crossedAt = at.get(); }
            }
        }
        if (inside != null) return new EntityHitResult(inside, from);
        return crossed == null ? null : new EntityHitResult(crossed, crossedAt);
    }

    @Override
    protected boolean canHitEntity(@NotNull Entity e) {
        // Las dianas solo las ve el disparo de su dueño, y ese disparo no ve nada más.
        boolean target = e instanceof com.hmc.zenkai.content.entity.misc.PracticeTargetEntity t && t.isOwnedBy(getOwner());
        if (com.hmc.zenkai.feature.training.TargetPractice.isPracticeShot(this)) return target;
        if (e instanceof com.hmc.zenkai.content.entity.misc.PracticeTargetEntity) return false;
        return super.canHitEntity(e) && e != getOwner() && !pierced.contains(e.getId()) && (!machineShot || machineMayHit(e));
    }

    /**
     * Disparo de una máquina (torreta de ki, 0.7.2): sin dueño y con la regla «nunca a jugadores ni mascotas», tanto en el
     * golpe directo (los atraviesa) como en el área de la explosión. Así una torreta no puede usarse contra otro jugador
     * ni mata los lobos y gatos de la base, aunque se ponga uno en la línea de tiro.
     */
    private boolean machineShot;
    /** Multiplicador del ÁREA de la explosión de un disparo de máquina (torreta Legendaria ×1,5, §3.8). Solo servidor. */
    private double machineAreaMult = 1.0;

    /** Dueño de la torreta que disparó: se lleva el crédito de la muerte ({@code TurretCredit}). Solo servidor. */
    @org.jetbrains.annotations.Nullable private java.util.UUID machineCredit;

    public void setMachineCredit(@org.jetbrains.annotations.Nullable java.util.UUID owner) { this.machineCredit = owner; }

    /** Antes de cada golpe de un disparo de máquina que sigue sin causante (un kiai lo cambia de dueño y ya no aplica). */
    private void creditMachineOwner(Entity target) {
        if (machineShot && getOwner() == null && target instanceof LivingEntity le && level() instanceof ServerLevel sl) {
            com.hmc.zenkai.feature.machine.TurretCredit.mark(sl, le, machineCredit);
        }
    }

    /** Torreta que disparó (recolección y Saqueo, {@code TurretLoot}) y efecto de su fluido. Solo servidor. */
    @org.jetbrains.annotations.Nullable private net.minecraft.core.BlockPos machineSource;
    @org.jetbrains.annotations.Nullable private com.hmc.zenkai.feature.kichamber.KiEnergyType machineFluid;

    public void setMachineSource(net.minecraft.core.BlockPos pos) { this.machineSource = pos.immutable(); }
    public void setMachineFluidEffect(@org.jetbrains.annotations.Nullable com.hmc.zenkai.feature.kichamber.KiEnergyType fluid) {
        this.machineFluid = fluid;
    }

    private boolean machinePierces() { return machineFluid == com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE; }

    /** Golpe de este proyectil: si es de torreta, con el crédito del dueño y la recolección alrededor. */
    private void strike(Entity target, net.minecraft.world.damagesource.DamageSource source, float amount) {
        creditMachineOwner(target);
        // Tiros seguidos: cada uno entra entero, sin que la invulnerabilidad de vainilla se coma los de en medio.
        if (!machineShot && techniqueType().fireMode() != com.hmc.zenkai.feature.technique.KiFireMode.CHARGE) target.invulnerableTime = 0;
        if (machineSource != null && target instanceof LivingEntity le && level() instanceof ServerLevel sl) {
            com.hmc.zenkai.feature.machine.TurretLoot.during(sl, machineSource, le, () -> le.hurt(source, amount));
            if (le.isAlive()) applyMachineEffect(le);
        } else {
            target.hurt(source, amount);
        }
    }

    private void applyMachineEffect(LivingEntity target) {
        if (machineFluid == com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER) {
            com.hmc.zenkai.feature.combat.StunState.apply(target, com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.STUN_TICKS);
        } else if (machineFluid == com.hmc.zenkai.feature.kichamber.KiEnergyType.LEGENDARY) {
            Vec3 v = getDeltaMovement();
            target.knockback(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.KNOCKBACK, -v.x, -v.z);
            target.hurtMarked = true;
        }
    }

    /** El rayo del Cambio de Ginyu: no daña, cambia los cuerpos ({@code BodySwap}). */
    private boolean bodyChange;
    public void markBodyChange() { this.bodyChange = true; }

    public void markMachineShot() { this.machineShot = true; }
    public void markMachineShot(double areaMult) { this.machineShot = true; this.machineAreaMult = Math.max(0.0, areaMult); }
    public boolean isMachineShot() { return machineShot; }

    /**
     * Lo que la máquina quiere herir (la torreta pasa su propio criterio de objetivo). Solo servidor y sin guardar: un
     * disparo cargado de disco se queda en «solo hostiles».
     */
    private java.util.function.Predicate<LivingEntity> machineWants = com.hmc.zenkai.feature.machine.HostileTargets::isHostile;

    public void setMachineTargets(java.util.function.Predicate<LivingEntity> wants) { this.machineWants = wants; }

    /**
     * A qué puede darle un disparo de máquina, de lleno o con el área: solo lo que la máquina quiere herir (hostiles y, al
     * «defender», quien ataque al dueño o a su party) y nunca un amigo. Aldeanos, animales y objetos los atraviesa: un
     * cristal del End en su línea explotaba y hería a jugadores. Una parte de un jefe cuenta como su jefe.
     */
    public boolean machineMayHit(Entity e) {
        if (e instanceof net.neoforged.neoforge.entity.PartEntity<?> part) e = part.getParent();
        return e instanceof LivingEntity le && !isFriendly(le) && machineWants.test(le);
    }

    /** Jugador, o mascota con dueño (lobo, gato, loro, caballo domado...). */
    public static boolean isFriendly(Entity e) {
        if (e instanceof net.minecraft.world.entity.player.Player) return true;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null) return true;
        return e instanceof net.minecraft.world.entity.animal.horse.AbstractHorse h && h.isTamed();
    }

    @Override
    protected void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putDouble("damage", damage);
        tag.putInt("life", life);
        tag.putInt("effect", effect.ordinal());
        tag.putByte("ktype", this.entityData.get(DATA_TYPE));
        tag.putInt("rgb", rgb());
        tag.putByte("size", (byte) size());
        tag.putByte("plScale", this.entityData.get(DATA_PL_SCALE));
        tag.putBoolean("frozen", isFrozen());
        if (machineShot) tag.putBoolean("machineShot", true);
    }

    @Override
    protected void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        damage = tag.getDouble("damage");
        life = tag.getInt("life");
        effect = tag.contains("effect") ? TechniqueEffect.byOrdinal(tag.getInt("effect"))
                : (tag.getBoolean("explosive") ? TechniqueEffect.EXPLOSIVE : TechniqueEffect.NONE);
        this.entityData.set(DATA_TYPE, tag.getByte("ktype"));
        this.entityData.set(DATA_RGB, tag.getInt("rgb"));
        this.entityData.set(DATA_SIZE, tag.getByte("size"));
        this.entityData.set(DATA_PL_SCALE, tag.getByte("plScale"));
        // Sin esto, recargar el mundo con una copia congelada dentro reactivaría su
        // getDeltaMovement() guardado (ver freeze()) como vuelo NORMAL en la siguiente carga.
        if (tag.getBoolean("frozen")) this.entityData.set(DATA_FROZEN, true);
        machineShot = tag.getBoolean("machineShot");
    }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.@NotNull DamageSource source, float amount) {
        return false; // los proyectiles ki no reciben daño
    }

    /** Solo se devuelve lo que VIAJA. Ni la barrera ni la explosión: la primera es el visual de
     *  una burbuja pegada a su dueño y devolverla movería la esfera sin mover el pool de
     *  absorción; la segunda es una autodetonación, y devolvérsela a alguien no significa nada. */
    public boolean canBeDeflected() {
        return techniqueType().travels() && damage > 0.0;
    }

    /**
     * Desvío por kiai: el proyectil cambia de dueño. Con eso, quien lo disparó pasa a ser
     * blanco válido (canHitEntity excluye al dueño) y quien lo devuelve queda inmune, tanto
     * al impacto como a la explosión. El daño NO se recalcula: devuelve exactamente lo que
     * traía. Llamar ANTES de invertir la dirección.
     * @return false si este proyectil no es desviable (ver canBeDeflected).
     */
    public boolean deflect(LivingEntity newOwner) {
        if (!canBeDeflected()) return false;

        if (refPower <= 0.0 && getOwner() instanceof LivingEntity original) {
            var st = ZenkaiStats.of(original);
            if (st != null) refPower = st.computeKiPowerFinal();
        }
        captureCasterForm();
        setOwner(newOwner);
        pierced.clear(); // DISK: puede volver a atravesar a los que ya cruzó de ida
        return true;
    }
}