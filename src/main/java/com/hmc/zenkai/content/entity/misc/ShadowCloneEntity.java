package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.content.entity.ai.PosedAttacker;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hmc.zenkai.feature.combat.entity.EntityKiAttack;
import com.hmc.zenkai.feature.combat.entity.EntityPhysicalAttack;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import com.hmc.zenkai.feature.combat.entity.NpcTraitDef;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * "Train with your shadow" (TrainingHubScreen): un clon del propio jugador para entrenar solo.
 * Ver {@link com.hmc.zenkai.feature.training.ShadowTrainingManager} para el spawn/tracking/reward
 * — esta clase es solo la entidad (IA + identidad), el conjunto de la resolución de stats/TP vive allí.
 *
 * NEUTRAL HASTA QUE LE PEGAN: mismo comportamiento que {@link
 * com.hmc.zenkai.content.entity.overworld.SaibamanEntity}, pero SIN su
 * NearestAttackableTargetGoal&lt;Player&gt; — el targetSelector de esta clase lleva ÚNICAMENTE
 * HurtByTargetGoal, así que nunca inicia el combate por su cuenta, solo responde a un golpe.
 *
 * VUELA estilo Vex (vainilla) — pero YA NO hardcodeado en esta clase: la capacidad estructural
 * (FlyingPathNavigation + VexStyleFlightControl, ver {@link ZenkaiDefaultMob}) sale de
 * "moveset.can_fly" en shadow_clone.json, igual que cualquier otro zenkaimob. Lo que SÍ es
 * específico de la Sombra es el GATE por-instancia: {@link #canFlyNow()} además exige que el
 * DUEÑO tenga la skill fly desbloqueada (ver {@link #setFlightAllowed}, puesto por
 * ShadowTrainingManager.start() vía SkillEffects.canFly) — pedido explícito del usuario ("si el
 * jugador tiene la habilidad de volar, que la sombra también pueda volar"). Sin esa skill, la
 * Sombra se queda con la infraestructura de vuelo instalada pero setNoGravity nunca se reafirma
 * (ver ZenkaiDefaultMob.tick()), así que en la práctica se comporta con gravedad normal.
 *
 * En Zenkai el jugador pasa media pelea en el aire, así que una Sombra puramente terrestre
 * simplemente dejaba de poder alcanzarlo en cuanto despegaba. Sigue siendo NEUTRAL hasta que le
 * pegan — el vuelo es solo persecución, no agro proactivo.
 *
 * PRIORIDAD DE ATAQUE: Ki(1)/Físicas(2) van POR DELANTE de Melee(3) a propósito. Antes Melee
 * iba primero y, al recalcular su camino cada ~20 ticks (MeleeAttackGoal.canUse()), podía
 * interrumpir a Ki/Físicas A MITAD DE LA CARGA (WrappedGoal.canBeReplacedBy: un goal de mejor
 * prioridad desaloja al que ya esté corriendo) — así que nunca llegaban a disparar. Con Ki/
 * Físicas por delante, Melee ya no puede desalojarlas; solo actúa de relleno cuando ninguna de
 * las dos tiene nada listo.
 *
 * MODELO: GeckoLib de verdad — geo/entity/shadow_clone.geo.json (rig humanoide, copia EXACTA de
 * geo/entity/saibaman.geo.json sin el 0.75 de escala: mismos huesos/proporciones que un jugador
 * vainilla) + {@link com.hmc.zenkai.client.render_and_model_entities.entity.PosedHumanoidGeoModel}
 * + textura FIJA totalmente negra (no el skin real del dueño). ANTES usaba {@code PlayerModel}
 * vainilla con un sampler propio a mano para reproducir clips — se abandonó tras confirmar
 * jugando que 1) el swing 100% vainilla no se veía y 2) el clip de swing reusado de
 * GeckoLib (attack.strike) se aplicaba con la convención de rotación EQUIVOCADA (GeckoLib niega
 * X/Y al cargar Bedrock JSON, PAL no — confirmado decompilando ambas librerías). Pasar la Sombra
 * a GeckoLib de verdad resuelve las dos cosas de raíz: `triggerAnim` deja de ser inerte (el swing
 * es ahora el MISMO mecanismo nativo que ya usan Saibaman/NamekianWarrior) y ya no hace falta
 * ningún sampler manual con negación de ejes para el melee. Pedido explícito del usuario: "todos
 * los NPCs que se deriven de este sistema serán GeckoLib humanoides" — este es el primero.
 *
 * IMPLEMENTA PosedAttacker: swing/ki_charge/ki_shoot/las 4 técnicas físicas/bloqueo YA usan
 * triggerAnim (o un controlador predicado, para el bloqueo) de verdad — clips REALES de
 * zenkai_animations.animation.json (zenkai.phys_*, copiados tal cual de
 * player_animations/phys_*.animation.json; zenkai.block, que ya vivía ahí sin usarse), motor
 * nativo de GeckoLib, sin sampler propio ni convención de ejes que adivinar. Solo queda la pose
 * de ki (un brazo fijo, no una animación, pedido explícito "es como mejor así") en este canal —
 * ver {@link com.hmc.zenkai.client.render_and_model_entities.entity.PosedHumanoidGeoModel
 * #setCustomAnimations}.
 *
 * BLOQUEO (de hábito + REACTIVO, BlockHabitGoal): desde 2026-10-02 lo implementa
 * ZenkaiDefaultMob para cualquier NPC con "can_block" en su ficha; la Sombra fue la primera en
 * tenerlo y de aquí salió el diseño.
 */
public class ShadowCloneEntity extends ZenkaiDefaultMob implements PosedAttacker {

    private static final Logger LOGGER = LoggerFactory.getLogger("Zenkai-ShadowAI");

    private static final EntityDataAccessor<Integer> DATA_ATTACK_POSE =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.INT);

    // Bloqueo y reparto ki/físicas por distancia: ya NO viven aquí — se subieron a
    // ZenkaiDefaultMob (2026-10-02, IA de combate universal). La Sombra los activa por su ficha
    // (shadow_clone.json: can_block, ki_attacks y physical_attacks).

    /** Dueño (quien la invocó) — puramente informativo/para limpieza; el tracking real de
     *  "qué sombra pertenece a qué jugador" vive en ShadowTrainingManager. */
    private UUID ownerId;

    /** Gate por-instancia sobre la capacidad de vuelo estructural (JSON) — ver
     *  {@link #canFlyNow()}. Default true: si nadie llama setFlightAllowed (p. ej. un futuro
     *  spawn de la Sombra que no pase por ShadowTrainingManager), se comporta como antes de
     *  este cambio. ShadowTrainingManager.start() lo fija a SkillEffects.canFly(dueño) justo
     *  después de setOwner, antes de addFreshEntity. */
    private boolean flightAllowed = true;
    /** Velocidad de persecución de sus metas de combate (también al rehacerlas con el kit del dueño). */
    private static final double SPEED = 1.4D;

    /** Técnicas físicas copiadas del dueño (null = las de la ficha). Decide si sabe Kiai. */
    private Set<PhysicalTechnique> mirroredPhysical;

    /** Físicas que sabe usar un NPC (PhysicalAttackGoal); el resto del repertorio del jugador no tiene IA. */
    private static final Set<PhysicalTechnique> NPC_PHYSICAL = EnumSet.of(
            PhysicalTechnique.DASH_PUNCH, PhysicalTechnique.HEAVY_BLOW, PhysicalTechnique.BARRAGE, PhysicalTechnique.KIAI);
    private static final int MAX_MIRRORED_KI = 8;

    /**
     * SOMBRA = REFLEJO DEL DUEÑO (pedido del usuario, 2026-11-27): pelea con SUS técnicas en vez del kit fijo de shadow_clone.json.
     *  - Ki: cada técnica que el dueño ha creado (tipo, tamaño y color suyos), salvo las que no tienen sentido en un sparring
     *    repetible: defensivas (barrera), EXPLOSION (se mataría) y Genki Dama (firma de Kaio). Enfriamiento: el de ese tipo en la
     *    ficha si lo trae, si no 100 ticks (200 para BIG_BLAST).
     *  - Físicas: las que el dueño tiene desbloqueadas y un NPC sabe usar (dash, golpe pesado, ráfaga, kiai), con los
     *    enfriamientos de la ficha.
     *  - Ki Fist / Ki Infuse: si el dueño tiene alguna de las dos, la Sombra infunde los puños con su bono (el mayor de los dos)
     *    y el color de su primera técnica.
     *  - Parry: siempre (cualquier jugador puede parar; antes dependía de llevar Kiai en la ficha).
     *  - Vuelo: ya lo copiaba (setFlightAllowed).
     * El kit no se guarda: tras recargar el mundo vuelve al de la ficha (igual que el resto del estado de entrenamiento).
     */
    public void mirrorOwnerKit(ServerPlayer owner) {
        var techs = PlayerStatsAttachment.get(owner).techniques();
        var def = EntityStatsManager.get(BuiltInRegistries.ENTITY_TYPE.getKey(getType()));

        Map<KiTechniqueType, EntityKiAttack> kiDefaults = new EnumMap<>(KiTechniqueType.class);
        Map<PhysicalTechnique, EntityPhysicalAttack> physDefaults = new EnumMap<>(PhysicalTechnique.class);
        if (def != null) {
            for (var a : def.kiAttacks()) kiDefaults.putIfAbsent(a.type(), a);
            for (var a : def.physicalAttacks()) physDefaults.putIfAbsent(a.type(), a);
        }

        List<EntityKiAttack> ki = new ArrayList<>();
        int color = -1;
        for (var tech : techs.slots()) {
            if (tech == null || tech.type() == null || ki.size() >= MAX_MIRRORED_KI) continue;
            KiTechniqueType type = tech.type();
            if (type.defensive() || type == KiTechniqueType.EXPLOSION || type == KiTechniqueType.SPIRIT_BOMB) continue;
            EntityKiAttack base = kiDefaults.get(type);
            int cooldown = base != null ? base.cooldownTicks() : (type == KiTechniqueType.BIG_BLAST ? 200 : 100);
            double range = base != null ? base.range() : 20.0;
            // Mismo gesto y mismo origen que la técnica del dueño.
            ki.add(new EntityKiAttack(type, tech.size(), tech.rgb(), cooldown, range, 1.0, tech.animSet(), tech.position(), 0, null, null));
            if (color < 0) color = tech.rgb();
        }

        List<EntityPhysicalAttack> phys = new ArrayList<>();
        mirroredPhysical = EnumSet.noneOf(PhysicalTechnique.class);
        for (var pt : techs.unlockedPhysicalOrdered()) {
            if (!NPC_PHYSICAL.contains(pt)) continue;
            EntityPhysicalAttack base = physDefaults.get(pt);
            phys.add(base != null ? base : new EntityPhysicalAttack(pt, 100, 3.0, 1.0));
            mirroredPhysical.add(pt);
        }
        replaceAttackGoals(ki, phys, SPEED);

        double infuse = Math.max(SkillEffects.kiFistFactor(owner), SkillEffects.kiInfuseFactor(owner));
        setTraitOverride(NpcTraitDef.NONE.withInfuseAndParry(infuse, true), color >= 0 ? color : 0x552266);
        LOGGER.info("[Zenkai] Sombra de {} copia su kit: ki={} físicas={} ki infuse={}", owner.getName().getString(),
                ki.stream().map(a -> a.type().name()).toList(), mirroredPhysical, infuse);
    }

    @Override
    public boolean knowsKiai() {
        if (mirroredPhysical != null) return mirroredPhysical.contains(PhysicalTechnique.KIAI);
        return super.knowsKiai();
    }

    public void setFlightAllowed(boolean flightAllowed) {
        this.flightAllowed = flightAllowed;
        refreshNavigationType(); // ver su javadoc: sin esto se queda con FlyingPathNavigation aunque nunca vaya a volar
    }

    /** Además de la capacidad estructural del JSON (super), exige que el DUEÑO tenga la skill
     *  fly — ver el javadoc de clase. */
    @Override
    public boolean canFlyNow() {
        return super.canFlyNow() && flightAllowed;
    }

    public ShadowCloneEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
    }

    // ── Muñeco de pruebas ("/zenkai debug dummy"): guion que sustituye a la IA normal ──
    /** Etiqueta que marca a las Sombras creadas por el comando (para "set" y "clear"). */
    public static final String DEBUG_DUMMY_TAG = "zenkai_debug_dummy";

    /** null = Sombra normal. No se guarda en NBT: es una herramienta de pruebas. */
    private ShadowDebugMode debugMode;
    private KiTechniqueType debugKiType = KiTechniqueType.BLAST;
    private int debugKiSize = 3;
    private int debugKiInterval = 0;

    public void setDebugScript(ShadowDebugMode mode, KiTechniqueType kiType, int kiSize,
                               int kiInterval) {
        this.debugMode = mode;
        if (kiType != null) this.debugKiType = kiType;
        this.debugKiSize = kiSize;
        this.debugKiInterval = Math.max(0, kiInterval); // 0 = cooldown de la técnica
        addTag(DEBUG_DUMMY_TAG);
        if (mode != ShadowDebugMode.BLOCK) setBlocking(false);
        getNavigation().stop();
    }

    public ShadowDebugMode debugMode() { return debugMode; }

    /** 0 = no es un espejo de jugador. Mayor que 0: el muñeco cuenta como JUGADOR en el daño, con este multiplicador de forma.
     *  No se guarda en NBT, como el guion. */
    private double playerForm = 0.0;
    /** Lo del dueño SIN forma, para recalcular al cambiar el multiplicador. */
    private double baseMelee, baseDefense, baseKi;
    private int baseBody;

    public boolean countsAsPlayer() { return playerForm > 0.0; }
    public double playerFormMultiplier() { return playerForm; }

    /** Copia las estadísticas de {@code owner} (quitando su forma) y le pone el multiplicador pedido. Llamar antes de añadirlo. */
    public void mirrorAsPlayer(ServerPlayer owner, double form) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(owner);
        double own = Math.max(1.0e-6, att.getStatMultiplier());
        baseMelee = att.computeMeleeFinal() / own;
        baseDefense = att.computeDefenseFinal() / own;
        baseKi = att.computeKiPowerFinal() / own;
        baseBody = att.getBodyMax();
        setPlayerForm(form);
    }

    /** Cambia la forma simulada y rellena el cuerpo. */
    public void setPlayerForm(double form) {
        playerForm = Math.max(0.01, form);
        var stats = getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.ENTITY_STATS.get());
        stats.mirrorPlayer(scaled(baseMelee), scaled(baseDefense), scaled(baseKi), baseBody, this);
        setData(com.hmc.zenkai.registry.ZenkaiDataAttachments.ENTITY_STATS.get(), stats);
    }

    private int scaled(double v) { return (int) Math.min(Integer.MAX_VALUE, Math.round(v * playerForm)); }

    /** Con un guion de depuración (/zenkai debug dummy: quieta, seguir, huir) el muñeco se mueve por su guion, no por el cerebro de
     *  vuelo de combate. */
    @Override
    protected boolean airBrainAllowed() { return debugMode == null || !debugMode.scripted(); }
    public KiTechniqueType debugKiType() { return debugKiType; }
    public int debugKiSize() { return debugKiSize; }
    public int debugKiInterval() { return debugKiInterval; }

    /** El dueño si está en el mundo; si no, el jugador más cercano. Objetivo del guion entero. */
    public LivingEntity debugTarget() {
        Player p = ownerId == null ? null : level().getPlayerByUUID(ownerId);
        return p != null ? p : level().getNearestPlayer(this, 64.0);
    }

    /** Con guion puesto solo corren los goals que el modo necesita: cuerpo a cuerpo en MELEE,
     *  físicas en PHYSICAL, y el resto lo lleva ShadowScriptGoal. */
    @Override
    public boolean combatGoalAllowed(String kind) {
        if (debugMode == null) return true;
        return switch (debugMode) {
            case MELEE -> GOAL_MELEE.equals(kind);
            case PHYSICAL -> GOAL_PHYSICAL.equals(kind);
            default -> false;
        };
    }

    /** MELEE y PHYSICAL usan los goals normales, que necesitan un objetivo: se le da el dueño. */
    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && debugMode != null
                && (debugMode == ShadowDebugMode.MELEE || debugMode == ShadowDebugMode.PHYSICAL)) {
            LivingEntity t = getTarget();
            if (t == null || !t.isAlive()) setTarget(debugTarget());
        }
    }

    /** Log de diagnóstico: cuándo y a quién apunta la Sombra. Si nunca aparece "target -> null"
     *  tras el primer golpe, el objetivo no se está perdiendo — el problema está en los goals
     *  de ataque, no en HurtByTargetGoal. */
    @Override
    public void setTarget(@Nullable LivingEntity target) {
        super.setTarget(target);
        LOGGER.info("[Zenkai] Sombra {} target -> {}", this.getId(), target);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ATTACK_POSE, POSE_NONE);
    }

    @Override
    public void setAttackPose(int pose) { this.entityData.set(DATA_ATTACK_POSE, pose); }

    @Override
    public int getAttackPose() { return this.entityData.get(DATA_ATTACK_POSE); }

    @Override
    protected void registerGoals() {
        // IA de combate universal (ver ZenkaiDefaultMob.registerCombatGoals): ki/físicas por
        // delante del cuerpo a cuerpo, reparto por distancia, guardia y vuelo — cuanto antes
        // estaba escrito aquí a mano, ahora compartido con cualquier NPC de combate.
        registerCombatGoals(SPEED);

        // Guion de "/zenkai debug dummy": inactivo (canUse=false) salvo que se haya puesto uno.
        this.goalSelector.addGoal(0, new com.hmc.zenkai.content.entity.ai.ShadowScriptGoal(this));

        // SOLO HurtByTargetGoal: a propósito no hay NearestAttackableTargetGoal aquí, así
        // nunca ataca primero — el pedido explícito era "IA neutral al inicio, solo se vuelve
        // agresiva cuando el jugador le golpea". Sin setAlertOthers: antes avisaba a las Sombras
        // de alrededor, que son de OTROS jugadores y acababan persiguiendo a quien no era su dueño.
        // Y solo puede fijar como objetivo a su dueño (canAttack), porque solo él le hace daño.
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, ShadowCloneEntity.class));
    }

    public void setOwner(Player owner) {
        this.ownerId = owner.getUUID();
        Component name = Component.literal(owner.getName().getString() + "'s Shadow");
        setCustomName(name);
        setCustomNameVisible(true);
    }

    public UUID getOwnerId() { return ownerId; }

    /** ¿Puede esta Sombra hacerle daño a {@code victim}? Solo a su dueño (el muñeco de pruebas,
     *  a cualquiera). Lo usa ShadowTrainingManager.onShadowOutgoingDamage para cualquier ruta de
     *  daño (melee, ki, áreas, técnicas) sin repetir el filtro en cada una. */
    public boolean mayHurt(Entity victim) {
        return isDebugDummy() || isOwner(victim);
    }

    /** ¿Es esta entidad el dueño? Sin dueño (no debería pasar) cuenta cualquiera. */
    private boolean isOwner(Entity e) {
        return ownerId == null || (e != null && ownerId.equals(e.getUUID()));
    }

    /** El muñeco de "/zenkai debug dummy" es una herramienta de pruebas: lo puede golpear quien
     *  sea (otro jugador, un mob) para probar bloqueo, parry o choques. */
    private boolean isDebugDummy() {
        return getTags().contains(DEBUG_DUMMY_TAG);
    }

    /**
     * Un sparring personal (petición del usuario, 2026-10-11): solo su dueño le hace daño. Nada
     * de otros jugadores, mobs, fuego, caída o ahogo; /kill y el vacío sí (BYPASSES_INVULNERABILITY).
     * Lo que dispara el dueño (ki, técnicas) trae al dueño como atacante y sí cuenta.
     */
    @Override
    public boolean isInvulnerableTo(@NotNull DamageSource source) {
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.isInvulnerableTo(source);
        if (isDebugDummy()) return super.isInvulnerableTo(source);
        if (!isOwner(source.getEntity())) return true;
        return super.isInvulnerableTo(source);
    }

    /** Solo pelea con su dueño: aunque algo más le diera, nunca lo fijaría como objetivo. */
    @Override
    public boolean canAttack(@NotNull LivingEntity target) {
        if (!isDebugDummy() && !isOwner(target)) return false;
        return super.canAttack(target);
    }

    @Override
    public boolean isAlliedTo(@NotNull Entity entity) {
        if (super.isAlliedTo(entity)) return true;
        return entity instanceof ShadowCloneEntity;
    }

    public static AttributeSupplier.Builder createAttributes() {
        // Los números reales (vida, daño) los fija EntityStats.applyDef/mirrorToVanilla al
        // spawnear (ver ShadowTrainingManager) — estos son solo el piso mientras eso no ha
        // corrido todavía, mismo criterio que cualquier otra ZenkaiDefaultMob.
        return AbstractVillager.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 4.0)
                // Explícito y generoso a propósito (antes heredaba el default de
                // AbstractVillager sin que nadie lo hubiera decidido): un sparring que se rinde
                // en cuanto el jugador se aleja un poco no sirve de mucho como entrenamiento.
                .add(Attributes.FOLLOW_RANGE, 64.0);
                // Attributes.FLYING_SPEED YA NO HACE FALTA: VexStyleFlightControl (ver
                // ZenkaiDefaultMob) empuja velocidad directamente (estilo Vex) en vez de leer ese
                // atributo. Si algún día se vuelve a un MoveControl basado en atributos, esta
                // línea habría que devolverla (si no, crashea al despegar).
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (ownerId != null) tag.putUUID("owner", ownerId);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("owner")) ownerId = tag.getUUID("owner");
    }
}
