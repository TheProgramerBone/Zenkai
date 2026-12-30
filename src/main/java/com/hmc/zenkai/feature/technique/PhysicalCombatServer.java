package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.feature.combat.HumanMeteor;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.api.event.TechniqueFiredEvent;
import com.hmc.zenkai.feature.advancement.ZenkaiTriggers;
import com.hmc.zenkai.feature.combat.ComboTracker;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.action.ActionReject;
import com.hmc.zenkai.feature.combat.GuardBreak;
import com.hmc.zenkai.feature.combat.KiFist;
import com.hmc.zenkai.feature.combat.KiInfusion;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.mastery.MasteryEffects;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.vfx.ZenkaiVfxEffect;
import com.hmc.zenkai.feature.technique.vfx.ZenkaiVfxRegistry;
import com.hmc.zenkai.registry.ModDamageTypes;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ejecución server de técnicas físicas: validación (modo combate, manos vacías, no
 * bloqueando/derribado, desbloqueada, cooldown, stamina) + efecto. El daño sale por el
 * pipeline normal (playerAttack) con dos puentes hacia CombatZenkaiHooks:
 *  - FIRING evita que la rama atacante recalcule el golpe como melee básico.
 *  - defenseScale: la defensa del rival escala con el dmgMult (regla unificada con el ki).
 * Movimientos con DURACIÓN (tick propio, PlayerTickEvent.Post):
 *  - DASH_PUNCH: 8 ticks de embestida, golpea al que toque (una vez a cada uno);
 *    chocar contra pared lo corta.
 *  - BARRAGE: 6 golpes, uno cada 2 ticks (12 ticks = 0.6 s), cono frontal por pulso.
 * Técnicas de espada (weapon_requirement "sword", las enseña Tori-Bot; siempre con el arma en la mano
 * principal, por eso cada tajo hace swing() de la mano: el brazo del arma de ki y su estela lo siguen):
 *  - RISING_SLASH: cono frontal instantáneo que lanza al rival hacia arriba.
 *  - CROSS_SLASH: dos tajos en X, uno cada 4 ticks (8 ticks en total), cono frontal por pulso.
 *  - PIERCING_THRUST: estocada en línea recta (6 ticks), atraviesa y golpea a cada uno una vez.
 *  - SPIN_SLASH: giro completo, círculo alrededor del jugador con empuje radial.
 *  - SKY_CLEAVE: tajo vertical pesado que rompe la guardia; mismo golpe-explosión que HEAVY_BLOW.
 * TIEMPO DEL GOLPE = EL DEL CLIP (P0.2, 2026-11-26): el coste, el cooldown y la cadena se cobran al pulsar, pero el
 * efecto de las instantáneas (HEAVY_BLOW, KIAI, RISING_SLASH, SPIN_SLASH, SKY_CLEAVE, LIGHT_BLADE) espera al
 * {@code contact} (o {@code release}) que declara su .animation.json ({@link com.hmc.zenkai.feature.action.AnimTimeline}).
 * Antes el daño salía en el tick de la pulsación y el número aparecía con el brazo todavía armado. Mientras espera,
 * el gesto ocupa ACTIVE como un movimiento con duración (un golpe a la vez, cancelable igual); al conectar, el
 * ActionState pasa a INSTANT para que los demás vean el resto del clip. BARRAGE empieza sus pulsos en el contacto y
 * CROSS_SLASH tajea en cada contacto de la lista. DASH_PUNCH y PIERCING_THRUST no esperan: su golpe es el choque del
 * trayecto. Sin bloque en el clip, cada técnica se comporta como antes.
 * Morir, caer derribado, bloquear o salir del modo combate cancela el movimiento activo (y el gesto en espera).
 * COSTE: absoluto y escalado con STR (staminaCost), igual que el golpe básico y que el ki.
 * El cliente NO reimplementa la fórmula: llama a staminaCost() para su predicción, porque
 * tenerla duplicada dejó las técnicas muertas cuando la fórmula cambió en un solo lado.
 * Ki Fist NO cambia ese recurso: la estamina se paga igual, y el ki solo cubre el bonus.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class PhysicalCombatServer {
    private PhysicalCombatServer() {}

    private static final int DASH_TICKS = 8;      // 0.4 s de trayecto
    private static final int BARRAGE_TICKS = 12;  // 6 pulsos (cada 2 ticks)
    private static final double DASH_SPEED = 1.1;
    private static final int CROSS_TICKS = 8;     // dos tajos: pulsos en ticksLeft 6 y 2
    private static final int THRUST_TICKS = 6;    // estocada; la velocidad sale de range()/THRUST_TICKS

    /**
     * Techo del coste como fracción del pool. El coste escala con STR y el pool con CON,
     * así que un build con STR alta y CON baja llegaba a costes por encima de su barra
     * entera y la técnica quedaba inutilizable PARA SIEMPRE. Con el techo, subir STR la
     * encarece hasta este límite y ahí se queda: siempre quedan al menos 1/0.40 = 2 usos.
     */
    private static final double MAX_COST_PCT_OF_POOL = 0.40;

    /** Cooldowns por jugador+técnica (gameTime de disponibilidad). */
    private static final Map<UUID, long[]> COOLDOWNS = new HashMap<>();

    /** Movimiento con duración activo por jugador. */
    private static final Map<UUID, Active> ACTIVE = new HashMap<>();

    private static final class Active {
        final PhysicalTechnique tech;
        final double str;
        final Vec3 dir;
        final Set<Integer> hitIds = new HashSet<>();
        int ticksLeft;
        /** Ticks vividos (DIVE: no choca contra el suelo en los primeros; GRAB: no suelta nada más agarrar). */
        int age;
        /** Altura de salida del picado, para medir cuánto ha caído. */
        double startY;
        /** DIVE con un rival sujeto: altura (Y) hasta la que sube antes de caer; NaN = no sube. */
        double riseTarget = Double.NaN;
        /** DIVE: rival al que apunta la mirada al empezar la caída (-1 = ninguno; el fijado manda sobre él). */
        int diveTargetId = -1;
        /** DIVE: rumbo actual de la caída (null durante el armado) y velocidad, que crece. */
        Vec3 heading;
        double speed;
        /** GRAB: id de la entidad sujeta (-1 si ninguna). */
        int heldId = -1;
        /** GRAB: uuid de la entidad sujeta (para soltarla aunque ya no esté en el nivel del agarrador). */
        UUID heldUuid;
        /** GRAB: quién agarra, y PL del agarrado ÷ el suyo (GrabRules). */
        UUID grabber;
        double ratio = 1.0;
        /** Zona del intento en curso, fallos seguidos, lo que el agarrador le hizo a la SIGUIENTE zona y si ya gastó su apretón. */
        double zone;
        int misses;
        double squeeze = 1.0;
        boolean squeezed;
        /** Tick del último puñetazo que el agarrador lanzó con la aguja en la zona; cuenta cuando el golpe llega al servidor. */
        long squeezeAt = Long.MIN_VALUE / 2;
        /** Arranque del último intento y cuándo se cerró: un apretón que venía de camino todavía cuenta. */
        double lastStart = -1, closedAt = -1;
        /** Una sombra agarrada juega sola: cuándo pulsa en este intento (-1 = nunca). */
        double botPress = -1;
        /** GRAB, skill check del agarrado (solo si es un jugador): aciertos, check en curso, su inicio (-1 = pausa),
         *  cuándo toca el siguiente y la semilla de las zonas. */
        int checksDone;
        int checkIndex = -1;
        /** Instante (MinigameClock, tiempo real) en que arrancó la aguja; -1 = pausa entre checks. */
        double checkStart = -1;
        long nextCheckAt;
        long seed;
        /** GRAB de un agarrador que no es jugador: a cuántos bloques de sus ojos queda el agarrado. */
        double holdReach = 1.6;
        /** Si no es null, el agarrado se queda ahí en vez de ir delante del agarrador (el nautilo, que se le pega al pecho). */
        Vec3 anchor;
        /** Movimiento del cuerpo sujeto: muelle con colisiones, nunca dentro de un bloque. */
        final com.hmc.zenkai.feature.combat.HeldBody body = new com.hmc.zenkai.feature.combat.HeldBody();
        /** Golpe instantáneo EN ESPERA de su contacto: se ejecuta cuando ticksLeft llega a 0 (null = movimiento normal). */
        Runnable strike;
        /** Ticks de armado antes de que el movimiento empiece a contar (BARRAGE: hasta su primer contacto). */
        int windup;
        /** CROSS_SLASH: ticks (desde el arranque) en que cae cada tajo. */
        int[] hitTicks;
        /** Ticks contados desde el arranque, sin el armado. */
        int elapsed;

        Active(PhysicalTechnique tech, double str, Vec3 dir, int ticks) {
            this.tech = tech;
            this.str = str;
            this.dir = dir;
            this.ticksLeft = ticks;
        }
    }

    // Puente con CombatZenkaiHooks (server thread único).
    private static boolean firing = false;
    private static double defenseScale = 1.0;
    public static boolean isFiring()           { return firing; }

    /** Parte del golpe de la última técnica física que puso Ki Fist: el daño se decide al lanzarla, sin saber aún a quién dará. */
    private static final java.util.Map<UUID, Double> FIST_SHARE = new java.util.concurrent.ConcurrentHashMap<>();

    /** Lo que deja pasar la resistencia del golpeado a ese plus (1 = entero). */
    public static double fistShareAgainst(net.minecraft.world.entity.Entity attacker, net.minecraft.world.entity.Entity victim) {
        double share = attacker instanceof ServerPlayer ? FIST_SHARE.getOrDefault(attacker.getUUID(), 0.0) : 0.0;
        return share <= 0.0 ? 1.0 : 1.0 - share * com.hmc.zenkai.feature.combat.KiResistance.of(victim).fist();
    }
    /** ¿Está en los i-frames de un movimiento? DASH_PUNCH no es solo un golpe: la embestida
     *  ES la esquiva, así que durante sus 8 ticks el jugador no recibe daño. */
    public static boolean hasIFrames(UUID id) {
        Active a = ACTIVE.get(id);
        return a != null && (a.tech == PhysicalTechnique.DASH_PUNCH || a.tech == PhysicalTechnique.EVADE)
                && a.ticksLeft > 0;
    }

    /** ¿Hay un movimiento CON DURACIÓN en curso? Lo consulta ServerActionContext. */
    public static boolean isBusy(java.util.UUID id) {
        return ACTIVE.containsKey(id);
    }

    public static double currentDefenseScale() { return defenseScale; }

    /** Tras zafarse, gameTime hasta el que el rival no puede ser agarrado de nuevo (UUID de la víctima). */
    private static final Map<UUID, Long> REGRAB_BLOCK = new HashMap<>();
    /** «Sin límite» para la cuenta atrás del agarre y la sujeción (20 horas de juego: la suelta es siempre explícita). */
    private static final int HOLD_FOREVER = 1_440_000;
    /** Ticks sin poder volver a ser agarrado tras zafarse. */
    private static final int REGRAB_BLOCK_TICKS = 60;

    /** El agarre en curso cuya víctima es {@code victim}, o null. ACTIVE es diminuto: recorrerlo sale gratis. */
    private static Map.Entry<UUID, Active> holdOf(LivingEntity victim) {
        for (var en : ACTIVE.entrySet()) {
            Active a = en.getValue();
            // También el picado que se lleva a un rival: Evasiva y Transmisión Instantánea siguen valiendo a media caída.
            if ((a.tech == PhysicalTechnique.GRAB || a.tech == PhysicalTechnique.DIVE) && a.heldId == victim.getId()) return en;
        }
        for (var en : DEBUG_HOLDS.entrySet()) {
            if (en.getValue().heldId == victim.getId()) return en;
        }
        return null;
    }

    /**
     * Agarres cuyo agarrador no es un jugador (el muñeco de «/zenkai debug dummy grab», la madre cangrejo), por UUID del
     * agarrador. Mismo {@link Active}, mismo skill check y mismas salidas que un agarre real; se tickea desde el
     * PlayerTickEvent de la VÍCTIMA ({@link #tickDebugHold}) porque el agarrador no es un jugador. Nunca entra en ACTIVE
     * para que no cuente como «movimiento en curso» de nadie.
     */
    private static final Map<UUID, Active> DEBUG_HOLDS = new HashMap<>();

    /** Empieza un agarre de prueba: {@code grabber} (un muñeco) sujeta a {@code victim} hasta que este se zafe. */
    public static void startDebugGrab(LivingEntity grabber, ServerPlayer victim) {
        startMobGrab(grabber, victim, 1.6);
    }

    /**
     * Un NPC agarra a un jugador, con el mismo skill check para zafarse. {@code reach} es la distancia de sujeción desde
     * sus ojos: un mob ancho necesita más o el agarrado queda dentro de su cuerpo. Lo termina el skill check, la muerte o
     * desaparición de cualquiera de los dos, o {@link #endMobGrab}.
     */
    public static void startMobGrab(LivingEntity grabber, ServerPlayer victim, double reach) {
        // Quien está en un choque de haces no se agarra: el agarre borraría su estado y dejaría el choque a medias.
        if (com.hmc.zenkai.feature.technique.clash.ClashManager.isLocked(victim.getUUID())) return;
        releaseHeld(victim);
        endMobGrab(grabber);
        Active a = new Active(PhysicalTechnique.GRAB, 0.0, grabber.getLookAngle(), HOLD_FOREVER);
        a.heldId = victim.getId();
        a.heldUuid = victim.getUUID();
        a.grabber = grabber.getUUID();
        a.ratio = powerRatio(victim, grabber);
        a.seed = victim.getRandom().nextLong();
        a.nextCheckAt = victim.level().getGameTime() + ServerConfig.grabCheckGapTicks();
        a.holdReach = reach;
        DEBUG_HOLDS.put(grabber.getUUID(), a);
        StunState.hold(victim, HOLD_FOREVER);
        sendGrabState(victim, a, 0, 0);
    }

    /** Como {@link #startMobGrab}, pero el agarrado no se mueve de donde está: es el NPC el que se le engancha encima. */
    public static void startClingGrab(LivingEntity grabber, ServerPlayer victim) {
        startMobGrab(grabber, victim, 0.0);
        Active a = DEBUG_HOLDS.get(grabber.getUUID());
        if (a != null && a.heldId == victim.getId()) a.anchor = victim.position();
    }

    /** ¿Sigue este NPC sujetando a alguien? */
    public static boolean isMobHolding(LivingEntity grabber) {
        return DEBUG_HOLDS.containsKey(grabber.getUUID());
    }

    /** El NPC suelta a quien tenga sujeto, si tiene a alguien. */
    public static void endMobGrab(LivingEntity grabber) {
        Active a = DEBUG_HOLDS.remove(grabber.getUUID());
        if (a != null) dropHold(grabber.getServer(), a, true);
    }

    /** Tick del agarre de prueba que sujeta a este jugador. El muñeco que agarra se queda quieto delante de él. */
    private static void tickDebugHold(ServerPlayer victim) {
        for (var it = DEBUG_HOLDS.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Active a = en.getValue();
            if (a.heldId != victim.getId()) continue;
            Entity grabber = victim.serverLevel().getEntity(en.getKey());
            if (grabber == null || !grabber.isAlive() || !victim.isAlive()) {
                it.remove();
                dropHold(victim.getServer(), a, true);
                return;
            }
            a.age++;
            Vec3 pos = a.anchor != null ? a.anchor : grabber.getEyePosition().add(grabber.getLookAngle().scale(a.holdReach))
                    .subtract(0, victim.getBbHeight() * 0.5, 0);
            holdInPlace(victim, a.body.follow(victim, grabber, pos));
            victim.setDeltaMovement(Vec3.ZERO);
            victim.hurtMarked = true;
            victim.fallDistance = 0.0f;
            tickEscapeCheck(victim, a);
            return;
        }
    }

    /** ¿Está esta entidad sujeta por un agarre ahora mismo? */
    public static boolean isHeld(LivingEntity victim) {
        return holdOf(victim) != null;
    }

    /** Agarrado al que va dirigido el golpe pesado de remate (UUID del atacante → id de entidad). */
    private static final Map<UUID, Integer> FINISHER = new HashMap<>();

    /** Termina el agarre para rematar: el rival queda quieto hasta que llegue el golpe y ese golpe va a él. */
    public static void releaseForBlow(ServerPlayer sp) {
        Active a = ACTIVE.remove(sp.getUUID());
        if (a == null || a.tech != PhysicalTechnique.GRAB) return;
        dropHold(sp.getServer(), a, false);
        if (sp.serverLevel().getEntity(a.heldId) instanceof LivingEntity held) {
            StunState.hold(held, contactTicks(PhysicalTechnique.HEAVY_BLOW) + 6);
            FINISHER.put(sp.getUUID(), held.getId());
            REGRAB_BLOCK.put(held.getUUID(), sp.level().getGameTime() + REGRAB_BLOCK_TICKS);
        }
    }

    /** ¿Tiene este jugador un agarre en curso (como agarrador)? */
    public static boolean isHolding(ServerPlayer sp) {
        Active a = ACTIVE.get(sp.getUUID());
        return a != null && a.tech == PhysicalTechnique.GRAB && a.heldId >= 0;
    }

    /**
     * Coste de estamina de una técnica. ÚNICA fuente de verdad: la llaman el servidor al
     * ejecutar y el cliente para decidir si merece la pena mandar el packet.
     * Absoluto y escalado con el poder físico (no % del pool): así subir CON da usos de
     * verdad. staminaPct() del datapack ya NO es un porcentaje, es "cuántos golpes básicos
     * cuesta" — de ahí que sus valores estén en el rango 1.9-3.1 y no en 0.15-0.25.
     */
    public static int staminaCost(PlayerStatsAttachment att, PhysicalTechnique t) {
        double raw = att.computeMeleeFinal() / att.formFactor() * ServerConfig.meleeStaminaPerHit()
                * att.staminaCostMult()
                * t.staminaPct() * MasteryEffects.techCostFactor(att, t.name());
        return (int) Math.max(1, Math.ceil(
                Math.min(raw, att.getStaminaMax() * MAX_COST_PCT_OF_POOL)));
    }

    /**
     * Daño POR IMPACTO del movimiento, sin el bonus de Ki Fist. Misma razón de existir que
     * {@link #staminaCost}: el cliente NO reimplementa la fórmula — la lista de técnicas la
     * usa para enseñar el daño real del jugador en vez del multiplicador crudo del datapack
     * ("x1.2 dmg" no dice nada sin saber contra qué se multiplica).
     * Se excluye el bonus de Ki Fist a propósito: es condicional (hace falta ki suficiente en
     * el momento del golpe) y se cobra aparte, así que meterlo en la vista previa prometería
     * un número que el jugador no siempre va a ver.
     * OJO, es daño POR IMPACTO: BARRAGE y DASH_PUNCH golpean varias veces por uso (ver
     * {@link #hitsPerUse}), así que su número por separado se lee bajo a propósito.
     */
    public static double previewDamage(PlayerStatsAttachment att, PhysicalTechnique t) {
        return att.computeMeleeFinal()
                * MasteryEffects.techDamageFactor(att, t.name())
                * t.dmgMult();
    }

    /**
     * Cuántas veces golpea un uso. 1 para los instantáneos; BARRAGE pulsa cada 2 ticks durante
     * BARRAGE_TICKS, y DASH_PUNCH puede golpear cada tick del trayecto (tope teórico: el
     * trayecto se corta antes si choca con una pared, y hitAll no repite objetivo).
     * Expuesto para que la vista previa pueda avisar de que el daño por impacto no es el daño
     * por uso — sin esto, "x0.3" de BARRAGE se lee como una técnica inútil.
     */
    public static int hitsPerUse(PhysicalTechnique t) {
        return switch (t) {
            case BARRAGE -> BARRAGE_TICKS / 2;
            case CROSS_SLASH -> 2;
            case DASH_PUNCH -> 1;   // hitAll no repite objetivo: un blanco recibe UN golpe
            default -> 1;
        };
    }

    /**
     * Daño PURO de una técnica física a partir de la fuerza efectiva de quien la usa — mismo
     * papel que {@link KiCombatServer#computeDamage(double, KiTechniqueType, int)} para ki. No
     * lee PlayerStatsAttachment ni nada exclusivo de jugador: el input es un double cualquiera
     * (att.computeMeleeFinal() para un jugador, EntityStats.computeMeleeFinal() para un mob),
     * así que {@link com.hmc.zenkai.content.entity.ai.PhysicalAttackGoal} puede usarla sin
     * tocar el resto de esta clase (mastería, bonus de Ki Fist, movimientos con duración) que
     * sigue siendo 100% ServerPlayer.
     */
    public static double computeDamage(double strength, PhysicalTechnique t, double damageMult) {
        return strength * t.dmgMult() * damageMult;
    }

    /** Consulta pura de cooldown. NO lo arranca. La usa ActionResolver. */
    public static boolean isReady(ServerPlayer sp, PhysicalTechnique t) {
        long[] cds = COOLDOWNS.get(sp.getUUID());
        return cds == null || sp.level().getGameTime() >= cds[t.ordinal()];
    }

    /** Corta el movimiento con duración en curso, si lo hay. */
    public static void cancelActive(ServerPlayer sp) {
        Active a = ACTIVE.remove(sp.getUUID());
        if (a != null) dropHold(sp.getServer(), a, true);
    }

    /**
     * Suelta a la víctima de un agarre que termina SIN lanzamiento (interrumpido, agarrador muerto, distancia, fin
     * de la espera): le quita el aturdimiento del agarre y le avisa de que ya no está sujeta. Tolerante a que la
     * víctima ya no exista.
     * @param keepImmunity true = la inmunidad normal de un aturdimiento; false = sin ella, para que el golpe de
     *                     aterrizaje de un lanzamiento todavía pueda aturdir.
     */
    private static void dropHold(net.minecraft.server.MinecraftServer server, Active a, boolean keepImmunity) {
        if (a.heldUuid == null || server == null) return;   // solo el agarre y su combo con el picado sujetan
        ServerPlayer grabber = a.grabber == null ? null : server.getPlayerList().getPlayer(a.grabber);
        if (grabber != null) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(grabber,
                com.hmc.zenkai.feature.combat.GrabStatePacket.released());
        for (var lvl : server.getAllLevels()) {
            if (lvl.getEntity(a.heldUuid) instanceof LivingEntity victim) {
                StunState.release(victim, keepImmunity);
                if (victim instanceof ServerPlayer vp) {
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(vp,
                            com.hmc.zenkai.feature.combat.GrabStatePacket.released());
                }
                return;
            }
        }
    }

    /**
     * El jugador agarrado se zafa por otra vía que el skill check (evasiva, Instant Transmission): termina el
     * agarre de su agarrador sin lanzamiento y le impide volver a agarrarlo al instante.
     * @return si había un agarre que soltar
     */
    public static boolean releaseHeld(LivingEntity victim) {
        var en = holdOf(victim);
        if (en == null) return false;
        Active a = en.getValue();
        if (a.tech == PhysicalTechnique.DIVE) {
            // El picado sigue solo: el que bajaba no se queda colgado en el aire.
            letGo(victim.getServer(), a);
            REGRAB_BLOCK.put(victim.getUUID(), victim.level().getGameTime() + REGRAB_BLOCK_TICKS);
            return true;
        }
        ACTIVE.remove(en.getKey());
        DEBUG_HOLDS.remove(en.getKey());
        dropHold(victim.getServer(), a, true);
        REGRAB_BLOCK.put(victim.getUUID(), victim.level().getGameTime() + REGRAB_BLOCK_TICKS);
        ServerPlayer grabber = victim.getServer().getPlayerList().getPlayer(en.getKey());
        if (grabber != null) {
            com.hmc.zenkai.feature.action.ActionStateServer.clearIf(
                    grabber, com.hmc.zenkai.feature.action.ActionType.PHYSICAL);
        }
        return true;
    }

    /** Suelta al rival que se llevaba un picado, dejando el movimiento en marcha. */
    private static void letGo(net.minecraft.server.MinecraftServer server, Active a) {
        letGo(server, a, true);
    }

    /** {@code keepImmunity} false = el golpe que viene detrás todavía puede aturdir (como en el lanzamiento). */
    private static void letGo(net.minecraft.server.MinecraftServer server, Active a, boolean keepImmunity) {
        dropHold(server, a, keepImmunity);
        a.heldId = -1;
        a.heldUuid = null;
    }

    private static double powerRatio(LivingEntity victim, LivingEntity grabber) {
        return Math.max(1L, com.hmc.zenkai.feature.combat.ImpactFx.physicalOf(victim))
                / (double) Math.max(1L, com.hmc.zenkai.feature.combat.ImpactFx.physicalOf(grabber));
    }

    /** ¿Juega la barra? Los jugadores y las sombras (que así sirven para practicar el agarre sin otro jugador). */
    private static boolean playsChecks(LivingEntity held) {
        return held instanceof ServerPlayer || held instanceof com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
    }

    private static int checksNeeded(Active a) {
        return com.hmc.zenkai.feature.combat.GrabRules.checksNeeded(a.ratio, ServerConfig.grabChecksToEscape());
    }

    /** ¿Estaba la aguja en la zona a los {@code elapsed} de este intento? */
    private static boolean inZone(Active a, double elapsed) {
        return com.hmc.zenkai.feature.combat.GrabSkillCheck.inZone(
                com.hmc.zenkai.feature.combat.GrabSkillCheck.needlePos(elapsed, ServerConfig.grabNeedleTicks()),
                com.hmc.zenkai.feature.combat.GrabSkillCheck.zoneStart(a.seed, a.checkIndex, a.zone), a.zone);
    }

    /** Pulsación del skill check del agarrado (GrabEscapePressPacket). El servidor juzga con su reloj. */
    public static void onEscapePress(ServerPlayer victim, int checkIndex, float clientElapsed) {
        var en = holdOf(victim);
        if (en == null) return;
        Active a = en.getValue();
        if (a.checkStart < 0 || checkIndex != a.checkIndex) return;   // pausa o check viejo: se ignora
        double serverElapsed = com.hmc.zenkai.util.MinigameClock.now() - a.checkStart;
        if (serverElapsed < 0) return;   // la zona ya se ve, pero la aguja no ha salido
        // El cliente ve la aguja con el retraso de la red: se le deja ir algo por detrás del reloj del servidor, pero
        // no por delante ni por mucho detrás.
        resolveCheck(victim, a, inZone(a, com.hmc.zenkai.util.MinigameClock.accept(clientElapsed, serverElapsed, grabGrace(victim))));
    }

    /**
     * El agarrador pega con la mano libre (2026-12-22, decisión del usuario: apretar con una tecla aparte competía con los combos). Con la aguja en
     * la zona del rival ese golpe le encogerá la siguiente; fuera, solo hace daño. Esto apenas apunta el momento: el apretón se aplica en
     * {@link #onHeldHit}, cuando el golpe llega, para que un aviso suelto del cliente no valga nada.
     */
    public static void onSqueeze(ServerPlayer sp, int checkIndex, float clientElapsed) {
        Active a = ACTIVE.get(sp.getUUID());
        if (a == null || a.tech != PhysicalTechnique.GRAB || a.squeezed || a.lastStart < 0 || checkIndex != a.checkIndex) return;
        double now = com.hmc.zenkai.util.MinigameClock.now(), serverElapsed = now - a.lastStart;
        // Los dos pulsan a la vez a menudo: si el rival cerró el intento hace un instante, el apretón ya venía de camino.
        if (serverElapsed < 0 || a.checkStart < 0 && now - a.closedAt > grabGrace(sp)) return;
        boolean ok = inZone(a, com.hmc.zenkai.util.MinigameClock.accept(clientElapsed, serverElapsed, grabGrace(sp)));
        if (ok) a.squeezeAt = sp.level().getGameTime();
    }

    /** Para los gametests: intento en curso × 2, más 1 si ya apretó en él; -1 sin agarre. */
    public static int squeezeStateForTest(ServerPlayer sp) {
        Active a = ACTIVE.get(sp.getUUID());
        return a == null ? -1 : a.checkIndex * 2 + (a.squeezed ? 1 : 0);
    }

    /** Un puñetazo del agarrador acaba de alcanzar a quien sujeta. Una vez por intento. */
    public static void onHeldHit(ServerPlayer sp, LivingEntity victim) {
        Active a = ACTIVE.get(sp.getUUID());
        if (a == null || a.tech != PhysicalTechnique.GRAB || a.heldId != victim.getId() || a.squeezed
                || sp.level().getGameTime() - a.squeezeAt > 3) return;
        a.squeezed = true;
        a.squeeze = com.hmc.zenkai.feature.combat.GrabRules.SQUEEZE_HIT;
        grabSound(victim, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6f);
        sendGrabState(victim, a, 0, 1);
    }

    /** Lo oyen los dos (y quien esté cerca). */
    private static void grabSound(LivingEntity at, net.minecraft.sounds.SoundEvent sound, float pitch) {
        at.level().playSound(null, at.getX(), at.getY() + 1.0, at.getZ(), sound, SoundSource.PLAYERS, 0.9f, pitch);
    }

    /** Cierra el check en curso (acierto, fallo o caducidad) y, si ya hay suficientes aciertos, suelta al agarrado. */
    private static void resolveCheck(LivingEntity victim, Active a, boolean success) {
        long now = victim.level().getGameTime();
        a.checkStart = -1;
        a.closedAt = com.hmc.zenkai.util.MinigameClock.now();
        a.nextCheckAt = now + ServerConfig.grabCheckGapTicks();
        Entity grabber = a.grabber == null ? null : ((net.minecraft.server.level.ServerLevel) victim.level()).getEntity(a.grabber);
        com.hmc.zenkai.feature.combat.GrabPulsePacket.send(victim, grabber == null ? -1 : grabber.getId(), success
                ? com.hmc.zenkai.feature.combat.GrabPulsePacket.HIT : com.hmc.zenkai.feature.combat.GrabPulsePacket.FAIL);
        if (success) {
            a.checksDone++;
            a.misses = 0;
            if (a.checksDone >= checksNeeded(a)) {
                grabSound(victim, com.hmc.zenkai.registry.ModSounds.GRAB_END.get(), 1.0f);
                releaseHeld(victim);
                return;
            }
            grabSound(victim, com.hmc.zenkai.registry.ModSounds.GRAB_LINK_BREAK.get(), 1.2f);
        } else {
            a.misses++;
            // Fallar (o dejar caducar) castiga con una pausa más larga hasta el siguiente check.
            a.nextCheckAt = now + ServerConfig.grabCheckGapTicks() + ServerConfig.grabFailPenaltyTicks();
            grabSound(victim, com.hmc.zenkai.registry.ModSounds.GRAB_LINK_HOLD.get(), 0.6f);
        }
        sendGrabState(victim, a, success ? 1 : 2, 0);
    }

    /** Estado del agarre y del check, para el agarrado y para quien lo agarra. */
    private static void sendGrabState(LivingEntity victim, Active a, int lastResult, int squeeze) {
        if (victim instanceof ServerPlayer vp) sendGrabState(vp, a, lastResult, squeeze, false);
        ServerPlayer grabber = a.grabber == null || victim.getServer() == null ? null : victim.getServer().getPlayerList().getPlayer(a.grabber);
        if (grabber != null) sendGrabState(grabber, a, lastResult, squeeze, true);
    }

    private static boolean canBlink(ServerPlayer sp) {
        return com.hmc.zenkai.feature.skills.SkillEffects.instantTransmissionLevel(sp) > 0
                && com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment.get(sp).getCooldownTicks() <= 0
                && PlayerStatsAttachment.get(sp).getKiCurrent() >= com.hmc.zenkai.feature.skills.SkillEffects.instantTransmissionKiCost(sp);
    }

    private static void sendGrabState(ServerPlayer to, Active a, int lastResult, int squeeze, boolean grabber) {
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(to,
                new com.hmc.zenkai.feature.combat.GrabStatePacket(true,
                        a.checkStart >= 0 ? a.checkIndex : -1, a.seed, (float) a.zone,
                        ServerConfig.grabNeedleTicks(), a.checksDone, checksNeeded(a),
                        a.ticksLeft, lastResult, grabber,
                        (float) (a.checkStart - com.hmc.zenkai.util.MinigameClock.now()), squeeze, !grabber && canBlink(to)));
    }

    /**
     * Ejecuta el movimiento. NO VALIDA    /**
     * Ejecuta el movimiento. NO VALIDA: las guardas, la Matriz A y las cancelaciones ya las
     * resolvió ActionResolver. Llamar desde otro sitio se salta eso.
     */
    public static void execute(ServerPlayer sp, PhysicalTechnique t, int staminaCost) {
        var firedEvent = new TechniqueFiredEvent(sp,
                t.name().toLowerCase(java.util.Locale.ROOT), true, -1);
        NeoForge.EVENT_BUS.post(firedEvent);
        if (firedEvent.isCanceled()) return;
        // Un Majin que se trague a este jugador podrá copiar la última técnica que lanzó.
        com.hmc.zenkai.feature.race.PreyPowers.noteCast(sp, t);
        // El esquive de Ultra Instinto del rival se coordina con la técnica que llega.
        com.hmc.zenkai.feature.skills.UiDodgeChoice.notePhysical(sp, t);

        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);

        long now = sp.level().getGameTime();
        long[] cds = COOLDOWNS.computeIfAbsent(sp.getUUID(),
                k -> new long[PhysicalTechnique.values().length]);

        att.consumeStamina(staminaCost);
        cds[t.ordinal()] = now + t.cooldownTicks();
        att.addTechniqueMastery(t.name(), (float) ServerConfig.techMasteryPerUse());

        // Ki Fist: bonus aparte, cobrado en KI. Sin ki suficiente no hay bonus y el
        // movimiento sale igual: la estamina ya se pagó.
        double fistBonus = 0.0;
        double raw = KiFist.rawBonus(sp, att);
        if (raw > 0.0 && !t.harmless()) {
            double effective = raw * t.dmgMult() * MasteryEffects.techCostFactor(att, t.name());
            int kiCost = Math.min(KiInfusion.kiCost(att, effective),
                    (int) (att.getEnergyMax() * MAX_COST_PCT_OF_POOL));
            if (att.getEnergy() >= kiCost) {
                att.consumeEnergy(kiCost);
                fistBonus = raw;
            }
        }

        FIST_SHARE.put(sp.getUUID(), fistBonus > 0.0 ? fistBonus / (att.computeMeleeFinal() + fistBonus) : 0.0);

        // Técnicas de espada: aplican la MITAD del multiplicador del arma, 1 + (mult - 1) / 2 (Sword x1,25, Hammer
        // x1,8). Antes lo ignoraban y pegaban igual con cualquier arma (2026-10-15). Solo es seguro con la fórmula
        // de defensa única (CombatZenkaiHooks.computeDefense): con la antigua, los multiplicadores rendían más que
        // lineal y esto se habría disparado.
        double weaponF = t.weaponRequirement() == WeaponRequirement.SWORD
                ? 1.0 + (com.hmc.zenkai.feature.combat.KiInfusion.weaponMultiplier(sp) - 1.0) * 0.5 : 1.0;
        double str = (att.computeMeleeFinal() + fistBonus) * weaponF
                * MasteryEffects.techDamageFactor(att, t.name());
        // Orden de multiplicadores fijado en ComboTracker: combo × carga (× Black Flash, que no aplica aquí).
        // La evasiva no golpea: ni suma ni alimenta la cadena.
        if (t != PhysicalTechnique.EVADE && !t.harmless()) str *= ComboTracker.registerHit(sp);
        int chargeLevel = t == PhysicalTechnique.HEAVY_BLOW ? consumeChargeLevel(sp) : 0;
        if (chargeLevel > 0) {
            str *= 1.0 + chargeLevel * ServerConfig.heavyDamagePerLevel();
            att.consumeStamina((int) Math.ceil(staminaCost * ServerConfig.heavyStaminaPerLevel() * chargeLevel));
        }
        Vec3 look = sp.getLookAngle();
        final double s = str;
        final int lvl = chargeLevel;

        switch (t) {
            case DASH_PUNCH -> {
                dashImpulse(sp, look);
                ACTIVE.put(sp.getUUID(), new Active(t, str, look, DASH_TICKS));
            }
            case BARRAGE -> {
                Active a = new Active(t, str, look, BARRAGE_TICKS);
                // El primer pulso cae 2 ticks después de arrancar (ticksLeft 10): el armado cubre la diferencia.
                a.windup = Math.max(0, contactTicks(t) - BARRAGE_FIRST_PULSE);
                ACTIVE.put(sp.getUUID(), a);
            }
            case HEAVY_BLOW -> atContact(sp, t, str, look, () -> {
                SmashHit hit = smash(sp, s, t, false, 0.5, 2.5 + lvl * 0.4,
                        1.8 + lvl * ServerConfig.heavyKnockbackPerLevel());
                // Desde media carga el golpeado sale disparado (P5.1), si el golpe entró de verdad.
                int max = ServerConfig.heavyMaxLevel();
                if (hit.connected() && lvl >= Math.max(1, (max + 1) / 2)) {
                    meteorFromHeavyBlow(sp, hit.target(), s, look, (double) lvl / Math.max(1, max));
                }
                boolean maxed = lvl > 0 && lvl >= ServerConfig.heavyMaxLevel();
                // Contra un bloque: suena el impacto y, a carga completa, abre un cráter donde pega.
                if (hit.block() != null) {
                    sp.serverLevel().playSound(null, hit.center().x, hit.center().y, hit.center().z,
                            ModSounds.PHYSICAL_IMPACT.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
                    sp.serverLevel().sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
                                    sp.level().getBlockState(hit.block())),
                            hit.center().x, hit.center().y, hit.center().z, 20, 0.3, 0.3, 0.3, 0.1);
                    if (maxed) HumanMeteor.strike(sp.serverLevel(), sp, hit.center(), 2.2);
                }
                // Al máximo de carga (P4.6/P4.7): onda para los de alrededor y fotograma para atacante y víctima,
                // cada uno a partir de su propio PL (ImpactFx).
                if (maxed) {
                    long pl = com.hmc.zenkai.feature.combat.ImpactFx.powerOf(sp);
                    com.hmc.zenkai.feature.combat.ImpactFx.send(sp.serverLevel(), hit.center(), (float) (2.5 + lvl * 0.4),
                            com.hmc.zenkai.feature.combat.ImpactFxPacket.STYLE_NORMAL,
                            pl >= com.hmc.zenkai.feature.combat.ImpactFx.SHOCK_MIN_PL,
                            pl >= com.hmc.zenkai.feature.combat.ImpactFx.FRAME_MIN_PL, true, sp, hit.target(), look);
                }
            });
            case KIAI -> atContact(sp, t, str, look, () -> kiai(sp, s, t));
            case RISING_SLASH -> atContact(sp, t, str, look, () -> risingSlash(sp, s, t));
            case CROSS_SLASH -> {
                int[] hits = crossHitTicks();
                Active a = new Active(t, str, look, Math.max(CROSS_TICKS, hits[hits.length - 1] + 2));
                a.hitTicks = hits;
                ACTIVE.put(sp.getUUID(), a);
            }
            case PIERCING_THRUST -> {
                swingFx(sp, 1.3f, t, 0);
                ACTIVE.put(sp.getUUID(), new Active(t, str, look, THRUST_TICKS));
            }
            case SPIN_SLASH -> atContact(sp, t, str, look, () -> spinSlash(sp, s, t));
            case SKY_CLEAVE -> atContact(sp, t, str, look, () -> smash(sp, s, t, true, 0.4, 3.0, 1.2));
            case LIGHT_BLADE -> atContact(sp, t, str, look, () -> lightBlade(sp, s, t));
            case DIVE -> startDive(sp, str, t);
            case GRAB -> startGrab(sp, str, t);
            case EVADE -> startEvade(sp, str, t);
            case ABSORB -> {
                double reach = releaseRange(sp, t);
                atContact(sp, t, str, look, () -> com.hmc.zenkai.feature.race.MajinAbsorption.throwMass(sp, reach));
            }
            case CANDY_BEAM -> {
                double reach = releaseRange(sp, t);
                double damage = att.computeKiPowerFinal() * t.dmgMult() * MasteryEffects.techDamageFactor(att, t.name());
                atContact(sp, t, str, look, () -> com.hmc.zenkai.feature.race.MajinCandyBeam.cast(sp, damage, reach));
            }
            case FALSE_MOON -> com.hmc.zenkai.feature.forms.FalseMoon.cast(sp);
            case SOLAR_FLARE -> atContact(sp, t, str, look, () -> SolarFlare.cast(sp, t.range()));
        }
        ZenkaiTriggers.TECHNIQUE_USED.get().trigger(sp,
                t.name().toLowerCase(java.util.Locale.ROOT), 0.0);
        PlayerLifeCycle.sync(sp);
    }

    /** Tick (desde el arranque) del primer pulso de BARRAGE sin armado: ticksLeft 12 → 10. */
    private static final int BARRAGE_FIRST_PULSE = 2;
    /** Tajos de CROSS_SLASH sin bloque en el clip: ticksLeft 6 y 2 de 8. */
    private static final int[] CROSS_DEFAULT_HITS = {2, 6};

    /** Ticks hasta el contacto del clip de la técnica (LIGHT_BLADE: hasta que suelta la hoja); 0 = sin bloque. */
    public static int contactTicks(PhysicalTechnique t) {
        return com.hmc.zenkai.feature.action.AnimTimeline.of(t)
                .map(com.hmc.zenkai.feature.action.AnimTimeline.Ticks::releaseOrContact)
                .orElse(0);
    }

    /** Ticks de los tajos de CROSS_SLASH: los contactos del clip si declara dos o más, si no los de siempre. */
    private static int[] crossHitTicks() {
        return com.hmc.zenkai.feature.action.AnimTimeline.of(PhysicalTechnique.CROSS_SLASH)
                .filter(tl -> tl.contacts().length >= 2 && tl.contacts()[0] >= 1)
                .map(com.hmc.zenkai.feature.action.AnimTimeline.Ticks::contacts)
                .orElse(CROSS_DEFAULT_HITS);
    }

    /** Golpe instantáneo: sale ya si el clip no declara contacto, o se aparca en ACTIVE hasta su tick. */
    private static void atContact(ServerPlayer sp, PhysicalTechnique t, double str, Vec3 look, Runnable strike) {
        int wait = contactTicks(t);
        if (wait <= 0) { strike.run(); return; }
        Active a = new Active(t, str, look, wait);
        a.strike = strike;
        ACTIVE.put(sp.getUUID(), a);
    }

    /** Mantiene la carga de HEAVY_BLOW: se pierde al quedar aturdido, derribado, bloqueando o fuera de combate,
     *  y cada nivel alcanzado suena más agudo. */
    private static void tickCharge(ServerPlayer sp) {
        if (!isCharging(sp)) return;
        if (StunState.isStunned(sp) || PlayerStatsAttachment.get(sp).flags().isDowned()
                || KiCombatServer.isBlocking(sp) || !CombatModeServerState.isActive(sp.getUUID())) {
            cancelCharge(sp);
            return;
        }
        if (!CHARGE_START.containsKey(sp.getUUID())) return;
        int level = chargeLevelOf(sp);
        boolean levelUp = level > CHARGE_ANNOUNCED.getOrDefault(sp.getUUID(), 0);
        // Primitivas pixeladas de la carga (P4.1): anillos que implosionan hacia el puño y trazos de succión, en bucle, más una
        // ráfaga al subir de nivel. Las ven todos los cercanos (efecto en el mundo, no de pantalla).
        Long started = CHARGE_START.get(sp.getUUID());
        long held = started == null ? 0 : sp.level().getGameTime() - started;
        if (levelUp) chargePrims(sp, "physical_charge/heavy_blow_level", level);
        else if (held % CHARGE_PRIMS_EVERY == 0) chargePrims(sp, "physical_charge/heavy_blow", level);
        if (levelUp) {
            CHARGE_ANNOUNCED.put(sp.getUUID(), level);
            HeavyChargeStatePacket.send(sp, level, ServerConfig.heavyMaxLevel());
            // Sube de tono con el nivel y PASA de 2,0 en los niveles altos (P2.5): un playSound de servidor se recortaba
            // ahí y los últimos niveles sonaban igual.
            com.hmc.zenkai.feature.combat.UnclampedSoundPacket.playAt(sp, ModSounds.HEAVY_CHARGE_LEVEL.get(),
                    0.6f, 0.8f + 0.3f * level);
        }
    }

    /** Ticks entre dos tandas del bucle de primitivas de la carga de HEAVY_BLOW. */
    private static final int CHARGE_PRIMS_EVERY = 8;

    private static void chargePrims(ServerPlayer sp, String path, int level) {
        ZenkaiVfxEffect fx = ZenkaiVfxRegistry.get(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path));
        if (fx == null) return;
        fx.spawnPrimitives(sp.serverLevel(), sp.position(), sp.getLookAngle(),
                com.hmc.zenkai.feature.aura.AuraColors.resolve(sp), sp.getId(), level);
    }

    /** Tick de los movimientos con duración. */
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        tickCharge(sp);
        if (!DEBUG_HOLDS.isEmpty()) tickDebugHold(sp);
        Active a = ACTIVE.get(sp.getUUID());
        if (a == null) return;

        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        // isBlocking ya no puede ser cierto aquí: si el jugador empieza a defender, el
        // resolver llama a cancelActive() antes de escribir BLOCK, así que ACTIVE ya está
        // vacío. Se deja como red de seguridad por si alguna ruta futura pone BLOCK sin
        // pasar por el resolver — que es justo lo que no debe ocurrir.
        boolean cancel = att.flags().isDowned()
                || KiCombatServer.isBlocking(sp) || !CombatModeServerState.isActive(sp.getUUID());
        if (cancel) {
            ACTIVE.remove(sp.getUUID());
            dropHold(sp.getServer(), a, true);
            com.hmc.zenkai.feature.action.ActionStateServer.clearIf(
                    sp, com.hmc.zenkai.feature.action.ActionType.PHYSICAL);
            return;
        }

        // Armado (BARRAGE con contacto tardío, DIVE suspendido): el movimiento todavía no cuenta.
        if (a.windup > 0) {
            a.windup--;
            if (a.tech == PhysicalTechnique.DIVE) {
                int into = ServerConfig.diveCarryWindupTicks() - a.windup;
                if (!Double.isNaN(a.riseTarget) && into <= ServerConfig.diveCarryRiseTicks()
                        && !sp.verticalCollision && sp.getY() < a.riseTarget - 0.2) {
                    // Subida frenando hacia el techo del salto: rápido al principio y suave al llegar.
                    double vy = Mth.clamp((a.riseTarget - sp.getY()) * 0.35, 0.25, 1.3);
                    sp.setDeltaMovement(0, vy, 0);
                    sp.hurtMarked = true;
                    sp.fallDistance = 0.0f;
                } else {
                    hover(sp);
                }
                carry(sp, a);
            }
            return;
        }

        a.ticksLeft--;
        a.elapsed++;

        // Golpe instantáneo en espera: llega su contacto, se resuelve y el estado pasa a INSTANT (el resto del clip
        // es presentación y lo limpia ActionStateServer por tiempo, como cualquier instantánea).
        if (a.strike != null) {
            if (a.ticksLeft > 0) return;
            ACTIVE.remove(sp.getUUID());
            a.strike.run();
            com.hmc.zenkai.feature.action.ActionStateServer.settlePhysical(sp);
            return;
        }

        switch (a.tech) {
            case DASH_PUNCH -> {
                // Mantener velocidad el trayecto y golpear al que toque.
                sp.setDeltaMovement(a.dir.x * DASH_SPEED,
                        Math.max(sp.getDeltaMovement().y, a.dir.y * DASH_SPEED * 0.4),
                        a.dir.z * DASH_SPEED);
                sp.hurtMarked = true;
                if (damageEnabled(sp)) {
                    hitAll(sp, a, sp.getBoundingBox().inflate(1.6), a.str * a.tech.dmgMult());
                }
                if (sp.horizontalCollision) a.ticksLeft = 0; // pared: fin del trayecto
            }
            case BARRAGE -> {
                if (a.ticksLeft % 2 == 0 && damageEnabled(sp)) {
                    // Un pulso: cono frontal (los objetivos pueden recibir varios pulsos).
                    pulse(sp, a.str * a.tech.dmgMult(), a.tech);
                }
            }
            case CROSS_SLASH -> {
                int[] hits = a.hitTicks != null ? a.hitTicks : CROSS_DEFAULT_HITS;
                for (int i = 0; i < hits.length; i++) {
                    if (hits[i] != a.elapsed) continue;
                    boolean first = i == 0;
                    swingFx(sp, first ? 1.2f : 1.0f, a.tech, first ? 0 : 1);
                    if (damageEnabled(sp)) slashCone(sp, a.str * a.tech.dmgMult(), a.tech, 0.3);
                    break;
                }
            }
            case PIERCING_THRUST -> {
                // Línea recta a velocidad fija: el alcance del JSON es lo que recorre en total.
                double speed = a.tech.range() / THRUST_TICKS;
                sp.setDeltaMovement(a.dir.x * speed, Math.max(sp.getDeltaMovement().y, a.dir.y * speed * 0.3),
                        a.dir.z * speed);
                sp.hurtMarked = true;
                if (damageEnabled(sp)) {
                    hitAll(sp, a, sp.getBoundingBox().inflate(1.4), a.str * a.tech.dmgMult());
                }
                if (sp.horizontalCollision) a.ticksLeft = 0;
            }
            case DIVE -> {
                // El aterrizaje deja su propio ActionState (pose de rodilla): no pasar por el clearIf del final.
                if (tickDive(sp, a)) {
                    ACTIVE.remove(sp.getUUID());
                    return;
                }
            }
            case GRAB -> tickGrab(sp, a);
            case EVADE -> tickEvade(sp, a);
            default -> a.ticksLeft = 0; // no debería: los instantáneos no se registran
        }
        if (a.ticksLeft <= 0) {
            ACTIVE.remove(sp.getUUID());
            // Un picado que nunca encontró suelo (el vacío) no puede dejar sujeto al que llevaba.
            if (a.tech == PhysicalTechnique.DIVE) dropHold(sp.getServer(), a, true);
            // El movimiento terminó por las buenas. Sin esto, ActionState se queda en
            // PHYSICAL/ACTIVE de forma permanente y la Matriz A rechaza lo demás salvo BLOCK.
            com.hmc.zenkai.feature.action.ActionStateServer.clearIf(
                    sp, com.hmc.zenkai.feature.action.ActionType.PHYSICAL);
        }
    }

    // ── Efectos ──────────────────────────────────────────────────────────────

    private static void dashImpulse(ServerPlayer sp, Vec3 look) {
        sp.setDeltaMovement(look.x * 1.6, Math.min(look.y * 1.6, 0.3) + 0.1, look.z * 1.6);
        sp.hurtMarked = true;
    }

    // ── Carga de HEAVY_BLOW ──────────────────────────────────────────────────

    /** gameTime en que el jugador empezó a mantener la tecla de HEAVY_BLOW. El nivel lo calcula SIEMPRE el
     *  servidor al soltar: el cliente solo avisa de cuándo empezó y cuándo suelta, nunca manda el nivel. */
    private static final Map<UUID, Long> CHARGE_START = new HashMap<>();
    /** Último nivel anunciado por sonido, para no repetirlo cada tick. */
    private static final Map<UUID, Integer> CHARGE_ANNOUNCED = new HashMap<>();

    public static void beginCharge(ServerPlayer sp) {
        if (ServerConfig.heavyMaxLevel() <= 0) return;
        CHARGE_START.put(sp.getUUID(), sp.level().getGameTime());
        CHARGE_ANNOUNCED.put(sp.getUUID(), 0);
        HeavyChargeStatePacket.send(sp, 0, ServerConfig.heavyMaxLevel());
    }

    /** Como {@link #cancelCharge(UUID)}, y avisa a quien lo ve de que la pose y los efectos de carga terminan. */
    public static void cancelCharge(ServerPlayer sp) {
        boolean was = CHARGE_START.containsKey(sp.getUUID());
        RangeCharge range = RANGE_CHARGE.get(sp.getUUID());
        if (range != null) MajinCastPacket.send(sp, range.tech(), MajinCastPacket.CANCEL);
        cancelCharge(sp.getUUID());
        if (was) HeavyChargeStatePacket.send(sp, HeavyChargeStatePacket.ENDED, ServerConfig.heavyMaxLevel());
    }

    public static boolean isCharging(ServerPlayer sp) {
        return CHARGE_START.containsKey(sp.getUUID()) || RANGE_CHARGE.containsKey(sp.getUUID());
    }

    /** Carga de alcance en curso (técnicas del Majin): la técnica y el gameTime en que empezó. */
    private record RangeCharge(PhysicalTechnique tech, long start) {}
    private static final Map<UUID, RangeCharge> RANGE_CHARGE = new HashMap<>();

    public static void beginRangeCharge(ServerPlayer sp, PhysicalTechnique t) {
        RANGE_CHARGE.put(sp.getUUID(), new RangeCharge(t, sp.level().getGameTime()));
        MajinCastPacket.send(sp, t, MajinCastPacket.CHARGE);
    }

    /** Multiplicador de alcance al lanzar; apaga la carga y avisa del lanzamiento. Sin carga previa, alcance normal. */
    private static double releaseRange(ServerPlayer sp, PhysicalTechnique t) {
        RangeCharge c = RANGE_CHARGE.remove(sp.getUUID());
        MajinCastPacket.send(sp, t, MajinCastPacket.RELEASE);
        return c == null || c.tech() != t ? 1.0 : PhysicalTechnique.rangeChargeMult(sp.level().getGameTime() - c.start());
    }

    public static void cancelCharge(UUID id) {
        CHARGE_START.remove(id);
        CHARGE_ANNOUNCED.remove(id);
        RANGE_CHARGE.remove(id);
    }

    private static int chargeLevelOf(ServerPlayer sp) {
        Long start = CHARGE_START.get(sp.getUUID());
        if (start == null) return 0;
        long held = sp.level().getGameTime() - start;
        return (int) Math.min(ServerConfig.heavyMaxLevel(),
                held / Math.max(1, ServerConfig.heavyChargeTicksPerLevel()));
    }

    /** Nivel de carga al soltar, y apaga la carga. Un toque rápido da 0 (golpe sin cargar de siempre). */
    private static int consumeChargeLevel(ServerPlayer sp) {
        int level = chargeLevelOf(sp);
        cancelCharge(sp);
        return level;
    }

    /** Cuerpo común de HEAVY_BLOW y SKY_CLEAVE: golpe directo + onda expansiva. {@code sword} añade la
     *  ruptura de guardia (ANTES del daño, como el kiai) y dibuja tajos además de la explosión. Devuelve el punto de impacto y
     *  el objetivo directo (o null) para los efectos de pantalla del HEAVY_BLOW al máximo. */
    private static SmashHit smash(ServerPlayer sp, double str, PhysicalTechnique t, boolean sword,
                              double aoeFrac, double radius, double knock) {
        double dmg = str * t.dmgMult();
        if (sword) swingFx(sp, 0.8f, t, 0);
        Vec3 look = sp.getLookAngle();
        LivingEntity forced = null;
        if (t == PhysicalTechnique.HEAVY_BLOW) {
            Integer held = FINISHER.remove(sp.getUUID());
            if (held != null && sp.serverLevel().getEntity(held) instanceof LivingEntity le && le.isAlive()
                    && le.distanceTo(sp) < 6.0) forced = le;
        }
        LivingEntity target = forced != null ? forced : firstInRay(sp, reach(t), 1.0);

        Vec3 c;
        net.minecraft.core.BlockPos struck = null;   // el bloque golpeado cuando no hay nadie delante
        if (target != null) {
            c = target.position().add(0, target.getBbHeight() * 0.5, 0);
        } else {
            // Punto de impacto: el bloque en la mirada, o el aire a rango máximo.
            Vec3 eye = sp.getEyePosition();
            Vec3 end = eye.add(look.scale(reach(t)));
            var clip = sp.level().clip(new net.minecraft.world.level.ClipContext(
                    eye, end,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, sp));
            c = clip.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                    ? clip.getLocation() : end;
            if (clip.getType() != net.minecraft.world.phys.HitResult.Type.MISS) struck = clip.getBlockPos();
        }

        if (sword) {
            int breakTicks = ServerConfig.kiaiGuardBreakTicks();
            for (LivingEntity e : sp.serverLevel().getEntitiesOfClass(LivingEntity.class,
                    AABB.ofSize(c, radius * 2, radius * 2, radius * 2),
                    x -> x != sp && x.isAlive())) {
                if (com.hmc.zenkai.feature.combat.GuardBreak.breakGuard(e, breakTicks)) {
                    sp.serverLevel().playSound(null, e.getX(), e.getY(), e.getZ(),
                            net.minecraft.sounds.SoundEvents.SHIELD_BREAK,
                            SoundSource.PLAYERS, 0.9f, 1.1f);
                }
            }
        }

        // ¿Entró el golpe directo? Un parry o un esquive cancelan el daño; con la guardia arriba no se lanza a nadie.
        boolean[] connected = new boolean[1];
        boolean guarded = target != null && com.hmc.zenkai.event.CombatZenkaiHooks.isBlockingNow(target);
        withBridge(t.dmgMult(), () -> {
            if (target != null) {
                connected[0] = hit(sp, target, dmg, t) && !guarded;
                target.knockback(knock, -look.x, -look.z);
            }

            // Onda expansiva: fracción del daño con caída lineal y empuje radial. Siempre.
            for (LivingEntity e : sp.serverLevel().getEntitiesOfClass(LivingEntity.class,
                    AABB.ofSize(c, radius * 2, radius * 2, radius * 2),
                    x -> x != sp && x != target && x.isAlive())) {
                double dist = e.position().add(0, e.getBbHeight() * 0.5, 0).distanceTo(c);
                if (dist > radius) continue;
                double falloff = 1.0 - dist / radius;
                hit(sp, e, dmg * aoeFrac * falloff, t);
                if (com.hmc.zenkai.feature.combat.ParryServer.avoided(e)) continue;
                Vec3 away = e.position().subtract(c).normalize();
                e.setDeltaMovement(e.getDeltaMovement().add(away.x * 0.8, 0.25, away.z * 0.8));
                e.hurtMarked = true;
            }
        });

        sp.serverLevel().sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        return new SmashHit(c, target, connected[0], struck);
    }

    private record SmashHit(Vec3 center, @org.jetbrains.annotations.Nullable LivingEntity target, boolean connected,
                            @org.jetbrains.annotations.Nullable net.minecraft.core.BlockPos block) {}

    /** Lanzado por el golpe pesado, hacia donde mira quien pega. El choque cobra la mitad del impacto de un lanzamiento de
     *  agarre, sin aturdimiento extra. */
    private static void meteorFromHeavyBlow(ServerPlayer sp, LivingEntity target, double str, Vec3 look, double charge) {
        PhysicalTechnique slam = PhysicalTechnique.GRAB;
        double dmg = str * slam.dmgMult() * 0.5;
        HumanMeteor.launch(target, sp, look, HumanMeteor.launchDistance(sp, target, charge),
                (victim, other, force) -> withBridge(slam.dmgMult() * 0.5, () -> {
                    if (victim != null) hit(sp, victim, dmg * force, slam, ModDamageTypes.SLAM);
                    if (other != null) hit(sp, other, dmg * 0.5 * force, slam, ModDamageTypes.SLAM);
                }));
    }

    /** Tajo ascendente: cono frontal; cualquiera que lo reciba sale disparado hacia arriba (se aplica
     *  DESPUÉS del daño para que el knockback vanilla de hurt() no lo pise). */
    private static void risingSlash(ServerPlayer sp, double str, PhysicalTechnique t) {
        swingFx(sp, 1.4f, t, 0);
        List<LivingEntity> targets = slashCone(sp, str * t.dmgMult(), t, 0.5);
        for (LivingEntity e : targets) {
            if (com.hmc.zenkai.feature.combat.ParryServer.avoided(e)) continue;
            Vec3 m = e.getDeltaMovement();
            e.setDeltaMovement(m.x * 0.3, 0.85, m.z * 0.3);
            e.hurtMarked = true;
        }
    }

    /** Tajo giratorio: círculo completo alrededor del jugador, empuje radial. */
    private static void spinSlash(ServerPlayer sp, double str, PhysicalTechnique t) {
        swingFx(sp, 0.9f, t, 0);
        List<LivingEntity> targets = inCone(sp, reach(t), -1.1);
        double dmg = str * t.dmgMult();
        if (damageEnabled(sp)) {
            withBridge(t.dmgMult(), () -> { for (LivingEntity e : targets) hit(sp, e, dmg, t); });
        }
        for (LivingEntity e : targets) {
            if (com.hmc.zenkai.feature.combat.ParryServer.avoided(e)) continue;
            double dx = e.getX() - sp.getX(), dz = e.getZ() - sp.getZ();
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1.0e-4) continue;
            e.setDeltaMovement(e.getDeltaMovement().add(dx / len, 0.25, dz / len));
            e.hurtMarked = true;
        }
    }

    /** Un tajo en cono frontal. Resetea i-frames como el pulso del barrage: dos tajos seguidos del
     *  mismo uso tienen que conectar los dos, no quedar tapados por la invulnerabilidad vanilla. */
    private static List<LivingEntity> slashCone(ServerPlayer sp, double dmg, PhysicalTechnique t, double minDot) {
        List<LivingEntity> targets = inCone(sp, reach(t), minDot);
        if (!damageEnabled(sp)) return targets;
        withBridge(t.dmgMult(), () -> {
            for (LivingEntity e : targets) {
                e.invulnerableTime = 0;
                hit(sp, e, dmg, t);
            }
        });
        return targets;
    }

    /** Swing de la mano principal (mueve el arma de ki y dispara su estela) + silbido del filo + el arco de
     *  ki del tajo (SwordFxPacket, lo dibuja SwordFx en todos los clientes cercanos), sin la partícula
     *  de barrido vanilla (la sustituyen esos VFX). {@code variant} distingue los dos tajos del corte cruzado. */
    private static void swingFx(ServerPlayer sp, float pitch, PhysicalTechnique t, int variant) {
        sp.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        var lvl = sp.serverLevel();
        lvl.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9f, pitch);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp,
                new SwordFxPacket(sp.getId(), t.ordinal(), variant));
        if (t == PhysicalTechnique.SPIN_SLASH || t == PhysicalTechnique.SKY_CLEAVE) {
            // Polvo levantado alrededor de los pies: el golpe pesa.
            lvl.sendParticles(ParticleTypes.CLOUD, sp.getX(), sp.getY() + 0.1, sp.getZ(), 14, 1.4, 0.05, 1.4, 0.08);
        }
    }

    /** LIGHT_BLADE: suelta la hoja de luz hacia donde mira. Velocidad fija; el alcance del JSON es lo que recorre
     *  antes de apagarse (o hasta chocar con un bloque). */
    private static void lightBlade(ServerPlayer sp, double str, PhysicalTechnique t) {
        swingFx(sp, 1.1f, t, 0);
        double speed = 1.4;
        Vec3 look = sp.getLookAngle();
        var wave = new com.hmc.zenkai.content.entity.technique.SwordWaveEntity(
                com.hmc.zenkai.registry.ModEntities.SWORD_WAVE.get(), sp.level());
        wave.configure(sp, str * t.dmgMult(), (int) Math.ceil(t.range() / speed), look.scale(speed),
                com.hmc.zenkai.feature.aura.AuraColors.resolve(sp), 30);
        Vec3 start = sp.getEyePosition().add(look.scale(0.9)).add(0, -0.35, 0);
        wave.setPos(start.x, start.y, start.z);
        sp.level().addFreshEntity(wave);
    }

    /** Impacto de la hoja de luz (SwordWaveEntity): mismo puente de defensa y mismo funnel que cualquier física. */
    public static void waveHit(ServerPlayer sp, LivingEntity target, double dmg, PhysicalTechnique t) {
        withBridge(t.dmgMult(), () -> hit(sp, target, dmg, t));
    }

    /** Kiai: cono frontal con daño moderado + empujón ESCALADO CON STR (softcap: 0.7 débiles
     *  -> ~1.6 fuerte); desvía proyectiles ki ajenos. El empuje se aplica DESPUÉS del daño
     *  para que no lo pise el knockback vanilla de hurt(). */
    private static void kiai(ServerPlayer sp, double str, PhysicalTechnique t) {
        double push = 0.7 + 0.9 * (str / (str + 100.0)); // 100 = perilla de "STR media"
        double dmg = str * t.dmgMult();
        Vec3 look = sp.getLookAngle();
        // Control de zona: por defecto en CÍRCULO COMPLETO (para cuando te rodean) y no solo el
        // cono frontal. minDot -1 admite cualquier dirección; 0.4 es el cono de siempre.
        boolean omni = ServerConfig.kiaiOmnidirectional();
        List<LivingEntity> targets = inCone(sp, reach(t), omni ? -1.1 : 0.4);

        // RUPTURA DE GUARDIA, ANTES del daño: el golpe del propio kiai ya no se mitiga con una
        // guardia que acaba de romper. Es lo que el parry no hace (el parry defiende).
        int breakTicks = ServerConfig.kiaiGuardBreakTicks();
        int broken = 0;
        for (LivingEntity e : targets) {
            if (com.hmc.zenkai.feature.combat.GuardBreak.breakGuard(e, breakTicks)) {
                broken++;
                com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.GUARD_BROKEN);
                sp.serverLevel().playSound(null, e.getX(), e.getY(), e.getZ(),
                        net.minecraft.sounds.SoundEvents.SHIELD_BREAK,
                        SoundSource.PLAYERS, 0.9f, 1.1f);
            }
        }

        if (dmg > 0.0 && damageEnabled(sp)) {
            withBridge(t.dmgMult(), () -> {
                for (LivingEntity e : targets) {
                    hit(sp, e, dmg, t);
                }
            });
        }

        // Empujón: radial desde el jugador si es omnidireccional (los aparta a todos), y a lo largo
        // de la mirada si no. Se aplica DESPUÉS del daño para que no lo pise el knockback de hurt().
        for (LivingEntity e : targets) {
            if (com.hmc.zenkai.feature.combat.ParryServer.avoided(e)) continue;
            double dx = look.x, dz = look.z;
            if (omni) {
                dx = e.getX() - sp.getX();
                dz = e.getZ() - sp.getZ();
                double len = Math.sqrt(dx * dx + dz * dz);
                if (len < 1.0e-4) { dx = look.x; dz = look.z; len = Math.sqrt(dx * dx + dz * dz); }
                if (len > 1.0e-4) { dx /= len; dz /= len; }
            }
            e.setDeltaMovement(e.getDeltaMovement()
                    .add(dx * push, 0.3 + push * 0.15, dz * push));
            e.hurtMarked = true;
        }

        // DESVÍO DE PROYECTILES: se APARTAN hacia un lado y arriba, SIN devolverlos (devolver un
        // proyectil es cosa del parry). Siguen siendo de su dueño y pasan de largo.
        AABB box = sp.getBoundingBox().inflate(t.range());
        java.util.Random rng = new java.util.Random(sp.getRandom().nextLong());
        int scattered = 0;
        for (var proj : sp.serverLevel().getEntitiesOfClass(
                com.hmc.zenkai.content.entity.technique.KiProjectileEntity.class, box,
                pr -> pr.getOwner() != sp && pr.canBeDeflected() && !pr.isClashHeld())) {
            proj.scatter(rng);
            scattered++;
        }

        // COSTE CLARO: cada objetivo extra (enemigo empujado o proyectil desviado) suma una fracción
        // del coste base, con tope. Un kiai que limpia una sala cuesta más que uno a un solo rival.
        int extra = Math.min(Math.max(0, targets.size() + scattered - 1),
                ServerConfig.kiaiExtraTargetCap());
        double frac = ServerConfig.kiaiExtraTargetStamina();
        if (extra > 0 && frac > 0.0) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            att.consumeStamina((int) Math.ceil(staminaCost(att, t) * frac * extra));
        }
    }

    /** Pulso de barrage: cono frontal corto. Resetea i-frames: la ráfaga define su propio
     *  ritmo (6 golpes/0.6 s), no la ventana de invulnerabilidad vanilla. */
    private static void pulse(ServerPlayer sp, double dmgPerHit, PhysicalTechnique t) {
        withBridge(t.dmgMult(), () -> {
            for (LivingEntity e : inCone(sp, reach(t), 0.5)) {
                e.invulnerableTime = 0;
                hit(sp, e, dmgPerHit, t);
            }
        });
    }

    /** Daña una vez a cada entidad nueva dentro de la caja (dash). */
    private static void hitAll(ServerPlayer sp, Active a, AABB box, double dmg) {
        withBridge(a.tech.dmgMult(), () -> {
            for (LivingEntity e : sp.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                    x -> x != sp && x.isAlive() && !a.hitIds.contains(x.getId()))) {
                a.hitIds.add(e.getId());
                hit(sp, e, dmg, a.tech);
            }
        });
    }

    // ── Picado y agarre (tanda D) ────────────────────────────────────────────

    /**
     * Condiciones PROPIAS de picado y agarre, que ActionRules no conoce (dependen de vuelo, altura y
     * entidades cercanas). Las llama ActionResolver antes de ejecutar; así el servidor rechaza sin gastar
     * estamina ni cooldown y el cliente deshace su cooldown optimista con el rechazo.
     */
    public static ActionReject checkStart(ServerPlayer sp, PhysicalTechnique t) {
        if (t == PhysicalTechnique.DIVE) {
            // Sin requisitos: en el suelo o a poca altura el picado SALTA primero (ver startDive), con o sin alguien sujeto.
            return ActionReject.OK;
        } else if (t == PhysicalTechnique.GRAB) {
            if (findGrabTarget(sp) == null) {
                // Con un jefe delante el fallo se explica: no llevan ninguna marca que lo anuncie antes.
                com.hmc.zenkai.feature.notice.NoticePacket.send(sp, Component.translatable(
                        ungrabbableInReach(sp) ? "hud.zenkai.grab_too_powerful" : "hud.zenkai.grab_no_target"));
                return ActionReject.NO_TARGET;
            }
        } else if (t == PhysicalTechnique.FALSE_MOON) {
            // Solo un Saiyan la lanza; sin serlo no se gasta estamina ni enfriamiento.
            return com.hmc.zenkai.feature.forms.FalseMoon.canCast(sp) ? ActionReject.OK : ActionReject.NO_RESOURCE;
        } else if (t == PhysicalTechnique.CANDY_BEAM) {
            return com.hmc.zenkai.feature.race.MajinCandyBeam.canCast(sp) ? ActionReject.OK : ActionReject.NO_RESOURCE;
        } else if (t == PhysicalTechnique.ABSORB) {
            // Sin ser Majin o sin el ki que cuesta NO se gasta estamina ni enfriamiento (MajinAbsorption avisa del
            // motivo). A quién se absorbe se decide al impacto de la masa, no aquí.
            return com.hmc.zenkai.feature.race.MajinAbsorption.canThrow(sp)
                    ? ActionReject.OK : ActionReject.NO_RESOURCE;
        }
        return ActionReject.OK;
    }

    /** Distancia vertical hasta el suelo bajo el jugador (256 si no hay nada debajo). */
    public static double groundDistance(net.minecraft.world.entity.player.Player sp) {
        Vec3 from = sp.position();
        var clip = sp.level().clip(new net.minecraft.world.level.ClipContext(
                from, from.add(0, -256, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, sp));
        return clip.getType() == net.minecraft.world.phys.HitResult.Type.MISS
                ? 256.0 : from.y - clip.getLocation().y;
    }

    private static void startDive(ServerPlayer sp, double str, PhysicalTechnique t) {
        Active a = new Active(t, str, sp.getLookAngle(), ServerConfig.diveMaxTicks());
        a.windup = ServerConfig.diveWindupTicks();
        a.startY = sp.getY();
        double ground0 = groundDistance(sp);
        a.speed = ServerConfig.diveStartSpeed();
        Active grab = ACTIVE.get(sp.getUUID());
        if (grab != null && grab.tech == PhysicalTechnique.GRAB && grab.heldId >= 0) {
            a.heldId = grab.heldId;
            a.heldUuid = grab.heldUuid;
            a.windup = ServerConfig.diveCarryWindupTicks();
            a.grabber = grab.grabber;
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp, com.hmc.zenkai.feature.combat.GrabStatePacket.released());
            // La barra de escape se corta (0 aciertos necesarios = el cliente no la pinta); sigue sin poder moverse.
            if (sp.serverLevel().getEntity(a.heldId) instanceof ServerPlayer victim) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(victim,
                        new com.hmc.zenkai.feature.combat.GrabStatePacket(true, -1, 0L, 0f, 1, 0, 0,
                                a.windup + a.ticksLeft, 0, false, 0f, 0, false));
            }
        }
        // Desde el suelo o a poca altura (con o sin rival sujeto) sube primero hasta la altura del salto y luego cae.
        if (ground0 < ServerConfig.diveCarryHeight()) {
            a.riseTarget = sp.getY() + (ServerConfig.diveCarryHeight() - ground0);
            a.windup = ServerConfig.diveCarryWindupTicks();
        }
        ACTIVE.put(sp.getUUID(), a);
        hover(sp);
        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    private static void hover(ServerPlayer sp) {
        sp.setDeltaMovement(Vec3.ZERO);
        sp.hurtMarked = true;
        sp.fallDistance = 0.0f;
    }

    /** Avance de 0 a 1 entre la caída mínima y la máxima que premia. */
    private static double diveProgress(double drop) {
        return Mth.clamp((drop - ServerConfig.diveMinHeight())
                / (ServerConfig.diveFullDrop() - ServerConfig.diveMinHeight()), 0.0, 1.0);
    }

    /** Multiplicador sobre el golpe según lo caído. El damage_mult del datapack lo sigue escalando (2.2 = tal cual). */
    public static double diveDamageMult(double drop) {
        return Mth.lerp(diveProgress(drop), ServerConfig.diveMinFactor(), ServerConfig.diveMaxFactor())
                * PhysicalTechnique.DIVE.dmgMult() / 2.2;
    }

    public static double diveRadius(double drop) {
        return Mth.lerp(diveProgress(drop), ServerConfig.diveMinRadius(), ServerConfig.diveMaxRadius());
    }

    /**
     * Rival al que apunta el picado: el fijado si lo hay, si no el que estaba bajo la mirada al empezar la caída (se elige UNA
     * vez: si no, el rumbo saltaría de uno a otro al girar la cámara). null = caer hacia donde mira.
     */
    private static LivingEntity diveTarget(ServerPlayer sp, Active a) {
        LivingEntity lock = com.hmc.zenkai.feature.combat.SenseServerState.lockedTarget(sp);
        if (lock != null && lock.isAlive() && lock.getId() != a.heldId) return lock;
        if (a.diveTargetId >= 0 && sp.level().getEntity(a.diveTargetId) instanceof LivingEntity le && le.isAlive()) return le;
        return null;
    }

    /** Elige el rival que hay bajo la mirada (hasta 64 bloques), para apuntar sin necesidad de fijarlo. */
    private static void pickCrosshairTarget(ServerPlayer sp, Active a) {
        Vec3 eye = sp.getEyePosition();
        Vec3 look = sp.getLookAngle();
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(sp.level(), sp, eye,
                eye.add(look.scale(64.0)), sp.getBoundingBox().expandTowards(look.scale(64.0)).inflate(1.0),
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !e.isSpectator() && e.getId() != a.heldId);
        if (hit != null) a.diveTargetId = hit.getEntity().getId();
    }

    /**
     * Rumbo que pide el jugador. Con rival: del CENTRO del cuerpo propio al CENTRO del suyo (antes se medía desde los pies y la
     * caída se quedaba un bloque corta), adelantándose a donde estará cuando lleguemos, y sin obligar a una bajada mínima
     * (antes 20°: contra un rival lejano y poco más bajo se estrellaba delante). Sin rival, hacia donde mira, siempre abajo.
     */
    private static Vec3 diveWish(ServerPlayer sp, Active a) {
        LivingEntity t = diveTarget(sp, a);
        if (t != null) {
            Vec3 me = sp.getBoundingBox().getCenter();
            Vec3 c = t.getBoundingBox().getCenter();
            double ticks = Math.min(6.0, c.distanceTo(me) / Math.max(1.0, a.speed));
            Vec3 v = t.getDeltaMovement();
            Vec3 aim = c.add(v.x * ticks, t.onGround() ? 0.0 : v.y * ticks, v.z * ticks);
            Vec3 d = aim.subtract(me);
            if (d.lengthSqr() > 1.0e-4) {
                d = d.normalize();
                return new Vec3(d.x, Math.min(d.y, -0.05), d.z).normalize();
            }
        }
        Vec3 look = sp.getLookAngle();
        return new Vec3(look.x, Math.min(look.y, -0.6), look.z).normalize();
    }

    /** Cuánto puede girar el rumbo este tick: poco de lejos (curva amplia) y mucho de cerca (para no pasar de largo). */
    private static double diveTurn(ServerPlayer sp, Active a) {
        LivingEntity t = diveTarget(sp, a);
        if (t == null) return ServerConfig.diveTurnDegrees();
        double d = t.getBoundingBox().getCenter().distanceTo(sp.getBoundingBox().getCenter());
        return ServerConfig.diveTurnDegrees() + 34.0 * Mth.clamp(1.0 - d / 16.0, 0.0, 1.0);
    }

    /** Gira {@code from} hacia {@code to} como mucho {@code maxDegrees}. */
    private static Vec3 turnTowards(Vec3 from, Vec3 to, double maxDegrees) {
        double angle = Math.acos(Mth.clamp(from.dot(to), -1.0, 1.0));
        double max = Math.toRadians(maxDegrees);
        if (angle <= max || angle < 1.0e-4) return to;
        double f = max / angle;
        return from.scale(1.0 - f).add(to.scale(f)).normalize();
    }

    /** @return true si ya ha impactado (el llamante retira el movimiento). */
    private static boolean tickDive(ServerPlayer sp, Active a) {
        sp.fallDistance = 0.0f;
        if (a.heading == null) {
            pickCrosshairTarget(sp, a);
            a.heading = diveWish(sp, a);
            a.startY = sp.getY();   // la caída se mide desde donde empieza de verdad (tras la subida del combo)
        }
        else a.heading = turnTowards(a.heading, diveWish(sp, a), diveTurn(sp, a));
        a.age++;
        carry(sp, a);

        double ground = groundDistance(sp);
        // groundDistance cubre el túnel: a esta velocidad el servidor puede no ver nunca el choque.
        boolean landed = a.age > 1 && (sp.onGround() || sp.verticalCollision || ground < 0.6);
        if (landed || (a.age > 1 && sp.horizontalCollision) || touchesRival(sp, a)) {
            diveImpact(sp, a, landed || ground < 2.0);
            return true;
        }
        double step = a.speed;
        // El último paso se recorta para posarse en el suelo en vez de quedarse flotando encima.
        if (a.heading.y < 0 && -a.heading.y * step > ground) step = ground / -a.heading.y;
        sp.setDeltaMovement(a.heading.scale(step));
        sp.hurtMarked = true;
        a.speed = Math.min(ServerConfig.diveSpeed(), a.speed + ServerConfig.diveAccel());
        return false;
    }

    /** ¿La patada va a dar de lleno con alguien en este paso? Así se puede caer sobre un rival que vuela. */
    private static boolean touchesRival(ServerPlayer sp, Active a) {
        AABB next = sp.getBoundingBox().expandTowards(a.heading.scale(a.speed)).inflate(0.3);
        return !sp.level().getEntitiesOfClass(LivingEntity.class, next,
                x -> x != sp && x.isAlive() && x.isPickable() && !x.isSpectator() && x.getId() != a.heldId).isEmpty();
    }

    /** Impacto del picado: onda radial cuyo alcance y daño crecen con lo que se ha caído. Sin romper bloques
     *  (decisión de diseño: un cráter real sería un grief en servidores). */
    private static void diveImpact(ServerPlayer sp, Active a, boolean onFloor) {
        PhysicalTechnique t = PhysicalTechnique.DIVE;
        double drop = a.startY - sp.getY();
        double radius = diveRadius(drop);
        double dmg = a.str * diveDamageMult(drop);
        Vec3 c = sp.position();
        var lvl = sp.serverLevel();
        LivingEntity held = a.heldId >= 0 && lvl.getEntity(a.heldId) instanceof LivingEntity le && le.isAlive() ? le : null;
        if (a.heldUuid != null) letGo(sp.getServer(), a, false);

        withBridge(t.dmgMult(), () -> {
            for (LivingEntity e : lvl.getEntitiesOfClass(LivingEntity.class,
                    AABB.ofSize(c, radius * 2, radius * 2, radius * 2), x -> x != sp && x != held && x.isAlive())) {
                // Distancia hasta el punto MÁS CERCANO de su cuerpo desde el centro del picado, no pies con pies: cayendo encima
                // de un rival el choque ocurre ~2-3 bloques más arriba que sus pies y quedaba fuera del radio (sin daño).
                var bb = e.getBoundingBox();
                Vec3 centre = sp.getBoundingBox().getCenter();
                double dist = new Vec3(Mth.clamp(centre.x, bb.minX, bb.maxX), Mth.clamp(centre.y, bb.minY, bb.maxY),
                        Mth.clamp(centre.z, bb.minZ, bb.maxZ)).distanceTo(centre);
                if (dist > radius) continue;
                double falloff = 1.0 - 0.6 * dist / radius;
                hit(sp, e, dmg * falloff, t);
                if (com.hmc.zenkai.feature.combat.ParryServer.avoided(e)) continue;
                Vec3 away = e.position().subtract(c);
                away = new Vec3(away.x, 0, away.z);
                away = away.lengthSqr() < 1.0e-4 ? Vec3.ZERO : away.normalize();
                double k = ServerConfig.diveKnockback() * falloff;
                e.setDeltaMovement(e.getDeltaMovement().add(away.x * k, 0.4 * falloff, away.z * k));
                e.hurtMarked = true;
            }
        });

        diveBlast(sp, c, radius, onFloor);
        if (held != null) slamCarried(sp, a, held, dmg, drop, onFloor);
        sp.setDeltaMovement(Vec3.ZERO);
        sp.hurtMarked = true;
        // Aterrizaje: pose breve para quien lo ve. INSTANT no bloquea acciones; lo apaga ActionStateServer por tiempo.
        com.hmc.zenkai.feature.action.ActionStateServer.set(sp, new com.hmc.zenkai.feature.action.ActionState(
                com.hmc.zenkai.feature.action.ActionType.PHYSICAL, com.hmc.zenkai.feature.action.ActionPhase.INSTANT,
                lvl.getGameTime(), t.ordinal(), ServerConfig.diveLandTicks()));
    }

    /** Lleva al agarrado por delante de la patada, sin meterlo en el suelo. */
    private static void carry(ServerPlayer sp, Active a) {
        if (a.heldId < 0) return;
        if (!(sp.serverLevel().getEntity(a.heldId) instanceof LivingEntity held) || !held.isAlive()) {
            letGo(sp.getServer(), a);
            return;
        }
        Vec3 look = a.heading != null ? a.heading : sp.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1.0e-4 ? Vec3.directionFromRotation(0, sp.getYRot()) : flat.normalize();
        // Por delante de los brazos y a la altura del pecho: el rival abre el camino de la caída.
        Vec3 pos = sp.position().add(flat.scale(1.1)).add(0, 0.15, 0);
        var floor = sp.level().clip(new net.minecraft.world.level.ClipContext(
                new Vec3(pos.x, sp.getY() + 1.0, pos.z), pos,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, sp));
        if (floor.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
            pos = new Vec3(pos.x, floor.getLocation().y, pos.z);
        }
        // Rígido (sin muelle: baja muy rápido), pero sin atravesar paredes.
        pos = com.hmc.zenkai.feature.combat.HeldBody.sweep(held, pos);
        if (held instanceof ServerPlayer hp) holdInPlace(hp, pos);
        else held.moveTo(pos.x, pos.y, pos.z);
        held.setDeltaMovement(Vec3.ZERO);
        held.hurtMarked = true;
        held.fallDistance = 0.0f;
    }

    /**
     * El rival que se llevaba abajo: un solo golpe (dos en el mismo tick se los comen los i-frames) con el daño del
     * picado a quemarropa más el estampido del agarre, aturdimiento y, si llegan al suelo, el cráter del meteorito
     * humano (respeta zonas protegidas y la gamerule).
     */
    private static void slamCarried(ServerPlayer sp, Active a, LivingEntity held, double diveDmg, double drop,
                                    boolean onFloor) {
        double dmg = diveDmg + a.str * PhysicalTechnique.GRAB.dmgMult();
        withBridge(PhysicalTechnique.DIVE.dmgMult(), () -> hit(sp, held, dmg, PhysicalTechnique.DIVE, ModDamageTypes.SLAM));
        StunState.apply(held, ServerConfig.grabLandingStunTicks());
        REGRAB_BLOCK.put(held.getUUID(), sp.level().getGameTime() + REGRAB_BLOCK_TICKS);
        if (onFloor) {
            HumanMeteor.strike(sp.serverLevel(), sp, held.position().add(0, -0.3, 0), 2.0 + diveProgress(drop));
        }
    }

    /** Onda de choque y polvo, ambos según el radio (o sea, según la altura). */
    private static void diveBlast(ServerPlayer sp, Vec3 c, double radius, boolean onFloor) {
        var lvl = sp.serverLevel();
        lvl.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y + 0.2, c.z, 3, radius * 0.25, 0.1, radius * 0.25, 0);
        lvl.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.1, c.z, (int) (12 + radius * 6),
                radius * 0.5, 0.05, radius * 0.5, 0.12);
        var floor = lvl.getBlockState(net.minecraft.core.BlockPos.containing(c.x, c.y - 0.5, c.z));
        if (onFloor && !floor.isAir()) {
            lvl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, floor),
                    c.x, c.y + 0.1, c.z, (int) (radius * 14), radius * 0.4, 0.1, radius * 0.4, 0.15);
        }
        com.hmc.zenkai.feature.combat.ImpactFx.send(lvl, c, (float) radius,
                com.hmc.zenkai.feature.combat.ImpactFxPacket.STYLE_NORMAL,
                com.hmc.zenkai.feature.combat.ImpactFx.powerOf(sp) >= com.hmc.zenkai.feature.combat.ImpactFx.SHOCK_MIN_PL,
                false, radius >= com.hmc.zenkai.feature.combat.ImpactFx.SMOKE_MIN_RADIUS, sp, null, new Vec3(0, -1, 0));
        lvl.playSound(null, c.x, c.y, c.z, net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 0.9f, 0.8f);
    }

    /** ¿Hay a mano alguien que no se deja agarrar (jefes y lo que añada un datapack a zenkai:ungrabbable)? */
    static boolean ungrabbableInReach(ServerPlayer sp) {
        return inCone(sp, ServerConfig.grabRange(), 0.5).stream()
                .anyMatch(e -> e.getType().is(ModTags.EntityTypes.UNGRABBABLE));
    }

    /** Agarrable: cualquiera a la vista y cerca que no sea jefe ni esté ya lanzado. El más cercano. */
    private static LivingEntity findGrabTarget(ServerPlayer sp) {
        double range = ServerConfig.grabRange();
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : inCone(sp, range, 0.5)) {
            if (e.getType().is(ModTags.EntityTypes.UNGRABBABLE) || HumanMeteor.isFlying(e.getUUID())) continue;
            Long blocked = REGRAB_BLOCK.get(e.getUUID());
            if (blocked != null && blocked > sp.level().getGameTime()) continue;   // acaba de zafarse
            if (isHeld(e)) continue;
            if (e instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultNPC) continue;   // maestros y demás NPC fijos: no se mueven
            if (com.hmc.zenkai.feature.technique.clash.ClashManager.isLocked(e.getUUID())
                    || com.hmc.zenkai.feature.technique.clash.ClashManager.isPlanted(e.getUUID())) continue;
            if (e instanceof ServerPlayer other && other.isSpectator()) continue;
            double d = e.distanceTo(sp);
            if (d < bestDist) { bestDist = d; best = e; }
        }
        return best;
    }

    /**
     * EVADE = SUPER EXPLOSIVE WAVE: el jugador se planta INMÓVIL (en el suelo o en el aire), carga el ki comprimido
     * unos ticks (la pose de sentadilla y brazos recogidos la pone el clip phys_evade), abre los brazos y libera una
     * onda omnidireccional sin daño; mantiene la pose rígida mientras la cúpula barre el entorno y se descarga. Es
     * intocable durante el rato entero (hasIFrames). El empuje sale en {@link #tickEvade} al terminar la carga; si estaba
     * agarrado, ese es el momento en que se suelta (y la onda aparta al agarrador).
     */
    private static void startEvade(ServerPlayer sp, double str, PhysicalTechnique t) {
        // Escape de combo (P1.4): un aturdimiento normal se rompe YA, con su inmunidad de siempre para que el combo no
        // vuelva a enganchar al instante. El agarre no se toca aquí: se suelta en el estallido (tickEvade), como antes.
        if (!isHeld(sp)) StunState.release(sp, true);
        ACTIVE.put(sp.getUUID(), new Active(t, str, Vec3.ZERO, ServerConfig.evadeTicks()));
        var lvl = sp.serverLevel();
        lvl.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8f, 1.8f);
    }

    /**
     * Onda expansiva SIN daño: empuja en horizontal (y un poco hacia arriba) a cada ser vivo del radio, más fuerte
     * cuanto más cerca, y dibuja un anillo de polvo que se abre desde {@code c}. La evasiva la usa para quitarse de
     * encima a quien la rodea (mobs y jugadores). El aturdimiento opcional respeta los frenos de StunState, y los
     * jefes (UNGRABBABLE) se empujan igual pero no se aturden.
     */
    private static void shockwave(ServerPlayer sp, Vec3 c, double radius, double knock, int stunTicks) {
        if (radius <= 0.0) return;
        var lvl = sp.serverLevel();
        for (LivingEntity e : lvl.getEntitiesOfClass(LivingEntity.class,
                AABB.ofSize(c, radius * 2, radius * 2, radius * 2), x -> x != sp && x.isAlive())) {
            if (e instanceof ServerPlayer o && o.isSpectator()) continue;
            double dist = e.position().distanceTo(c);
            if (dist > radius) continue;
            double falloff = 1.0 - 0.5 * dist / radius;
            Vec3 away = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
            away = away.lengthSqr() < 1.0e-4 ? sp.getLookAngle().multiply(1, 0, 1) : away;
            away = away.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : away.normalize();
            double k = knock * falloff;
            e.setDeltaMovement(e.getDeltaMovement().add(away.x * k, 0.35 * falloff, away.z * k));
            e.hurtMarked = true;
            if (stunTicks > 0 && !e.getType().is(ModTags.EntityTypes.UNGRABBABLE)) StunState.apply(e, stunTicks);
        }
        // Los ataques de ki ajenos que toca la cúpula salen despedidos (sin devolverlos: eso es del parry).
        java.util.Random rng = new java.util.Random(sp.getRandom().nextLong());
        for (var proj : lvl.getEntitiesOfClass(com.hmc.zenkai.content.entity.technique.KiProjectileEntity.class,
                AABB.ofSize(c, radius * 2, radius * 2, radius * 2),
                pr -> pr.getOwner() != sp && pr.canBeDeflected() && !pr.isClashHeld())) {
            proj.scatter(rng);
        }
        // Cúpula con el VFX del mod y el color del ki del usuario: destello, chispas y arcos (efecto data-driven
        // movement/evade_burst) y tres anillos de motas de energía a distinta altura que se abren a la vez (parece un
        // hemisferio). Partículas con velocidad radial (count 0 = dx,dy,dz es la dirección y speed la fuerza).
        int rgb = com.hmc.zenkai.feature.aura.AuraColors.resolve(sp);
        Vec3 chest = c.add(0, sp.getBbHeight() * 0.6, 0);
        spawnVfx(lvl, "movement/evade_burst", chest, rgb, radius * 0.15);
        int points = 36;
        double[] heights = {0.15, 0.9, 1.7};
        double[] lift = {0.0, 0.05, 0.12};
        float[] scale = {1.3f, 1.0f, 0.8f};
        for (int h = 0; h < heights.length; h++) {
            for (int i = 0; i < points; i++) {
                double ang = i * (Math.PI * 2.0 / points);
                double dx = Math.cos(ang), dz = Math.sin(ang);
                lvl.sendParticles(com.hmc.zenkai.registry.ModParticles.energyMote(rgb, scale[h]),
                        c.x + dx * 0.5, c.y + heights[h], c.z + dz * 0.5, 0, dx, lift[h], dz, radius * 0.1);
            }
        }
        // «Cráter»: solo visual (nada de tocar bloques). Rocas del mod que saltan si hay suelo bajo los pies.
        var below = lvl.getBlockState(net.minecraft.core.BlockPos.containing(c.x, c.y - 0.5, c.z));
        if (!below.isAir()) {
            lvl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                            com.hmc.zenkai.registry.ModParticles.AURA_ROCK.get(), below),
                    c.x, c.y + 0.2, c.z, 28, radius * 0.25, 0.1, radius * 0.25, 0.3);
        }
        lvl.playSound(null, c.x, c.y, c.z, net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    /** Dispara un efecto data-driven del mod (zenkai_vfx_effects/<path>.json) tintado en {@code rgb}. */
    private static void spawnVfx(net.minecraft.server.level.ServerLevel lvl, String path, Vec3 at, int rgb, double spread) {
        ZenkaiVfxEffect fx = ZenkaiVfxRegistry.get(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path));
        if (fx == null) {
            Zenkai.LOGGER.warn("[Zenkai] Sin efecto VFX '{}' (datapack roto/borrado).", path);
            return;
        }
        fx.spawn(lvl, at, rgb, spread);
    }

    private static void tickEvade(ServerPlayer sp, Active a) {
        var lvl = sp.serverLevel();
        int elapsed = Math.max(1, ServerConfig.evadeTicks()) - a.ticksLeft;
        int charge = Math.min(ServerConfig.evadeChargeTicks(), Math.max(1, ServerConfig.evadeTicks() - 1));
        // Anclado: el centro de la onda no se mueve (salvo que lo estén lanzando). En el aire se queda suspendido.
        if (!HumanMeteor.isFlying(sp.getUUID())) {
            double y = sp.getAbilities().flying ? 0.0 : Math.min(sp.getDeltaMovement().y, 0.0);
            sp.setDeltaMovement(0, y, 0);
            sp.hurtMarked = true;
        }
        Vec3 chest = sp.position().add(0, sp.getBbHeight() * 0.6, 0);
        int rgb = com.hmc.zenkai.feature.aura.AuraColors.resolve(sp);
        if (elapsed < charge) {
            // Compresión: el aura vibra pegada al cuerpo (arcos y chispas del VFX del mod, con el color del ki del
            // usuario) y unas motas de energía convergen hacia el pecho.
            if (elapsed % 2 == 0) {
                spawnVfx(lvl, "movement/evade_charge", chest, rgb, 0.6);
                for (int i = 0; i < 6; i++) {
                    double ang = sp.getRandom().nextDouble() * Math.PI * 2.0;
                    double h = sp.getRandom().nextDouble() * 1.6 - 0.6;
                    double r = 1.7;
                    double ox = Math.cos(ang) * r, oz = Math.sin(ang) * r;
                    lvl.sendParticles(com.hmc.zenkai.registry.ModParticles.energyMote(rgb, 1.0f),
                            chest.x + ox, chest.y + h, chest.z + oz, 0, -ox, -h, -oz, 0.09);
                }
            }
        } else if (elapsed == charge) {
            // Punto cero: destello en el pecho y estallido. Un agarrado se suelta AHORA.
            releaseHeld(sp);
            shockwave(sp, sp.position().add(0, 0.1, 0), ServerConfig.evadeWaveRadius(),
                    ServerConfig.evadeWaveKnockback(), ServerConfig.evadeWaveStunTicks());
        }
    }

    /** La cúpula de la evasiva (empuje sin daño, desvío de ki ajeno y VFX) en {@code c}, para usos fuera de las técnicas:
     *  el despegue explosivo (feature/flight/ExplosiveTakeoff). */
    public static void burst(ServerPlayer sp, Vec3 c, double radius, double knock) {
        shockwave(sp, c, radius, knock, 0);
    }

    private static void startGrab(ServerPlayer sp, double str, PhysicalTechnique t) {
        LivingEntity target = findGrabTarget(sp);
        if (target == null) return;   // checkStart ya lo garantizó en este mismo tick
        // El agarre se hace con la mano CONTRARIA a la principal: la principal queda libre para golpear al agarrado.
        sp.swing(grabHand(sp), true);
        // Agarre SIN límite de tiempo: dura hasta que el agarrado se zafa (skill check, Evasiva, Instant Transmission) o
        // el agarrador lo lanza. grab.hold_ticks > 0 pone un tope opcional (0 = sin tope).
        Active a = new Active(t, str, sp.getLookAngle(),
                ServerConfig.grabHoldTicks() > 0 ? ServerConfig.grabHoldTicks() : HOLD_FOREVER);
        a.heldId = target.getId();
        a.heldUuid = target.getUUID();
        a.grabber = sp.getUUID();
        a.ratio = powerRatio(target, sp);
        a.seed = sp.getRandom().nextLong();
        a.nextCheckAt = sp.level().getGameTime() + ServerConfig.grabCheckGapTicks();
        ACTIVE.put(sp.getUUID(), a);
        // Inmóvil mientras lo sostienen. hold ignora tope, rendimientos e inmunidad: el agarre manda y lo
        // termina SIEMPRE una suelta explícita (dropHold), así que dura de sobra aunque los fallos lo alarguen.
        StunState.hold(target, HOLD_FOREVER);
        if (playsChecks(target)) sendGrabState(target, a, 0, 0);
        withBridge(t.dmgMult(), () -> hit(sp, target, 0.0, t));
    }

    /** Mano con la que se agarra: la contraria a la principal. */
    public static net.minecraft.world.InteractionHand grabHand(net.minecraft.world.entity.player.Player p) {
        return p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT
                ? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND;
    }

    /** Sujeta al rival delante del jugador. Se lanza al acabar la espera o antes, volviendo a activar la técnica
     *  ({@link #throwNow}); los golpes con la mano libre NO lanzan, golpean al agarrado. Si el agarrado es un
     *  jugador, aquí corre también su skill check de escape. */
    private static void tickGrab(ServerPlayer sp, Active a) {
        Entity ent = sp.serverLevel().getEntity(a.heldId);
        if (!(ent instanceof LivingEntity held) || !held.isAlive() || held.distanceTo(sp) > 8.0) {
            dropHold(sp.getServer(), a, true);
            a.ticksLeft = 0;
            return;
        }
        a.age++;
        // Los mobs no juegan el skill check: se zafan solos, antes cuanto más poder tengan frente a quien los sujeta.
        boolean plays = playsChecks(held);
        int mobLeft = plays ? Integer.MAX_VALUE : com.hmc.zenkai.feature.combat.GrabRules.mobHoldTicks(a.ratio) - a.age;
        if (mobLeft <= 0) {
            loseHold(sp, a, held);
            return;
        }
        if (!payHold(sp, a)) {
            com.hmc.zenkai.feature.notice.NoticePacket.send(sp, Component.translatable("hud.zenkai.grab_exhausted"));
            loseHold(sp, a, held);
            return;
        }
        if (!(held instanceof ServerPlayer)) thrash(held, sp, a, mobLeft);
        Vec3 pos = sp.getEyePosition().add(sp.getLookAngle().scale(1.6))
                .subtract(0, held.getBbHeight() * 0.5, 0);
        pos = a.body.follow(held, sp, pos);
        if (held instanceof ServerPlayer hp) {
            holdInPlace(hp, pos);
        } else {
            held.moveTo(pos.x, pos.y, pos.z);
        }
        held.setDeltaMovement(Vec3.ZERO);
        held.hurtMarked = true;
        held.fallDistance = 0.0f;

        if (plays) {
            tickEscapeCheck(held, a);
            if (ACTIVE.get(sp.getUUID()) != a) return;   // se acaba de zafar
        }

        // Sin tope de tiempo: solo se lanza al llegar (si se configuró) a 0 o por throwNow.
        if (a.ticksLeft <= 1) {
            throwHeld(sp, a, held);
            a.ticksLeft = 0;
        }
    }

    /**
     * Coloca al agarrado en {@code pos} SIN tocar hacia dónde mira: la rotación va como RELATIVA con delta 0, así que su
     * cliente conserva la suya. Con la rotación absoluta (getYRot/getXRot del servidor) cada tick le devolvía la cámara a
     * donde el servidor creía que miraba y no podía girarla agarrado.
     * <p>
     * OJO: {@code ServerGamePacketListenerImpl.teleport} manda {@code yaw - rotaciónActualDelServidor} como delta, no el
     * {@code yaw} tal cual. Pasar {@code 0f, 0f} (lo que hacía la primera versión de este arreglo) enviaba
     * {@code -rotaciónDelServidor}: en cuanto el servidor conocía la rotación del cliente, cada tick le reiniciaba la vista
     * a ~0 y la cámara seguía sin girar. Se pasa la rotación actual del servidor para que la delta sea exactamente 0
     * ({@code absMoveTo} del servidor también la conserva).
     */
    private static void holdInPlace(ServerPlayer victim, Vec3 pos) {
        victim.connection.teleport(pos.x, pos.y, pos.z, victim.getYRot(), victim.getXRot(), java.util.EnumSet.of(
                net.minecraft.world.entity.RelativeMovement.X_ROT, net.minecraft.world.entity.RelativeMovement.Y_ROT));
    }

    /** Margen de ping del agarrado: el real, con tope (antes eran 8 ticks fijos para cualquiera). */
    private static double grabGrace(LivingEntity who) {
        if (!(who instanceof ServerPlayer victim)) return 0.0;
        return com.hmc.zenkai.util.MinigameClock.grace(victim, com.hmc.zenkai.feature.combat.GrabSkillCheck.LATENCY_TICKS);
    }

    /** Se le escapa: sin lanzamiento, y un rato sin poder volver a agarrarlo. */
    private static void loseHold(ServerPlayer sp, Active a, LivingEntity held) {
        dropHold(sp.getServer(), a, true);
        REGRAB_BLOCK.put(held.getUUID(), sp.level().getGameTime() + REGRAB_BLOCK_TICKS);
        grabSound(held, com.hmc.zenkai.registry.ModSounds.GRAB_END.get(), 1.0f);
        a.ticksLeft = 0;
    }

    /** Sujetar cansa, y cada segundo más. Se cobra cada medio segundo. {@code false} = ya no le quedan fuerzas. */
    private static boolean payHold(ServerPlayer sp, Active a) {
        if (a.age % 10 != 0) return true;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int cost = (int) Math.max(1, Math.ceil(att.getStaminaMax() * com.hmc.zenkai.feature.combat.GrabRules.holdCostPerSecond(a.age) * 0.5));
        if (att.getStamina() < cost) return false;
        att.addStamina(-cost);
        com.hmc.zenkai.feature.player.PlayerLifeCycle.syncIfServer(sp);
        return true;
    }

    /** Vaivén de un mob sujeto; justo antes de soltarse se sacude con fuerza y se le oye. */
    private static void thrash(LivingEntity held, Entity grabber, Active a, int left) {
        boolean soon = left <= com.hmc.zenkai.feature.combat.GrabRules.MOB_WARNING_TICKS;
        double speed = soon ? 1.5 : 0.5, size = soon ? 26.0 : 7.0;
        // De cara a quien lo sujeta: de espaldas, forcejear con la mano del cuello no se entendía.
        float face = (float) (net.minecraft.util.Mth.atan2(grabber.getZ() - held.getZ(), grabber.getX() - held.getX()) * 180.0 / Math.PI) - 90f;
        float turn = (float) (size * Math.sin(a.age * speed));
        held.setYRot(face + turn);
        held.setYBodyRot(face + turn);
        held.setYHeadRot(face + turn * 0.4f);
        held.setXRot(0f);
        if (soon && left % 10 == 0) grabSound(held, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.2f);
    }

    /** Arranca el siguiente check cuando toca (la zona se ve un poco antes que la aguja) y da por fallido el que caducó. */
    private static void tickEscapeCheck(LivingEntity victim, Active a) {
        long now = victim.level().getGameTime();
        int needle = ServerConfig.grabNeedleTicks();
        if (a.checkStart < 0) {
            if (now >= a.nextCheckAt - com.hmc.zenkai.feature.combat.GrabRules.PREVIEW_TICKS) {
                a.checkIndex++;
                a.checkStart = a.lastStart = com.hmc.zenkai.util.MinigameClock.now() + com.hmc.zenkai.feature.combat.GrabRules.PREVIEW_TICKS;
                a.zone = com.hmc.zenkai.feature.combat.GrabRules.zone(a.ratio, a.squeeze, a.misses);
                a.squeeze = 1.0;
                a.squeezed = false;
                a.squeezeAt = Long.MIN_VALUE / 2;
                if (!(victim instanceof ServerPlayer)) a.botPress = botPress(victim.getRandom(), a);
                sendGrabState(victim, a, 0, 0);
            }
        } else if (a.botPress >= 0 && com.hmc.zenkai.util.MinigameClock.now() - a.checkStart >= a.botPress) {
            double at = a.botPress;
            a.botPress = -1;
            resolveCheck(victim, a, inZone(a, at));
        } else if (com.hmc.zenkai.util.MinigameClock.now() - a.checkStart > 2.0 * needle + 2 + grabGrace(victim)) {
            resolveCheck(victim, a, false);   // caducó sin pulsar
        }
    }

    /** Una sombra apunta al centro de la zona y se equivoca como una persona: con la zona normal acierta algo más de la mitad. */
    private static double botPress(net.minecraft.util.RandomSource rng, Active a) {
        double center = com.hmc.zenkai.feature.combat.GrabSkillCheck.zoneStart(a.seed, a.checkIndex, a.zone) + a.zone * 0.5;
        return Math.max(0.5, center * ServerConfig.grabNeedleTicks() + rng.nextGaussian() * 2.6);
    }

    /** Re-activar Agarre mientras se sostiene = lanzar ya. Lo llama ActionResolver.firePhysical. */
    public static boolean throwNow(ServerPlayer sp) {
        Active a = ACTIVE.get(sp.getUUID());
        if (a == null || a.tech != PhysicalTechnique.GRAB || a.heldId < 0 || a.age < 3) return false;
        a.ticksLeft = 1;   // el siguiente tick de tickGrab lo lanza con todas sus comprobaciones
        return true;
    }

    private static void throwHeld(ServerPlayer sp, Active a, LivingEntity held) {
        Vec3 look = sp.getLookAngle();
        // Sin inmunidad: el aturdimiento del agarre se corta y el del aterrizaje todavía tiene que poder entrar.
        dropHold(sp.getServer(), a, false);
        // El lanzado se vigila en HumanMeteor: al chocar cobra el impacto (DamageType SLAM) y queda aturdido un momento.
        double str = a.str;
        HumanMeteor.launch(held, sp, look, HumanMeteor.launchDistance(sp, held, 1.0), (victim, other, force) -> {
            PhysicalTechnique t = PhysicalTechnique.GRAB;
            double dmg = str * t.dmgMult() * force;
            withBridge(t.dmgMult(), () -> {
                if (victim != null) hit(sp, victim, dmg, t, ModDamageTypes.SLAM);
                if (other != null) hit(sp, other, dmg * 0.5, t, ModDamageTypes.SLAM);
            });
            if (victim != null) StunState.apply(victim, ServerConfig.grabLandingStunTicks());
        });
        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                com.hmc.zenkai.registry.ModSounds.GRAB_END.get(), SoundSource.PLAYERS, 1.0f, 0.9f);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Ejecuta el daño con el puente hacia CombatZenkaiHooks activado. */
    private static void withBridge(double dmgMult, Runnable r) {
        firing = true;
        defenseScale = Math.max(0.1, dmgMult);
        try {
            r.run();
        } finally {
            firing = false;
            defenseScale = 1.0;
        }
    }

    /**
     * Daño devuelto por un efecto que NO es una técnica física (hoy, el parry): pasa por el mismo
     * puente que las técnicas, así que CombatZenkaiHooks lo toma tal cual (sin recalcularlo como
     * melee básico) y lo mitiga con la defensa del objetivo. Respeta la gamerule de daño.
     */
    public static void bridgedHit(ServerPlayer sp, LivingEntity target, double dmg,
                                  ResourceKey<DamageType> type) {
        if (dmg <= 0.0 || !damageEnabled(sp)) return;
        withBridge(1.0, () -> target.hurt(sp.damageSources().source(type, sp), (float) dmg));
    }

    /** Golpe de una técnica que resuelve otra clase (hoy el Rayo de caramelo): mismo puente, defensa e impacto que las demás. */
    public static void techniqueHit(ServerPlayer sp, LivingEntity target, double dmg, PhysicalTechnique t,
                                    ResourceKey<DamageType> type) {
        withBridge(t.dmgMult(), () -> hit(sp, target, dmg, t, type));
    }

    /** ÚNICO sitio donde se dibuja el impacto de una técnica física DE UN JUGADOR (partículas +
     *  sonido). El tinte sale del aura del ATACANTE, resuelto en servidor: viaja en el packet
     *  de partículas, así que el conjunto de clientes ve el mismo color — por eso esto exige un
     *  ServerPlayer y un mob no puede reusarlo tal cual. El SONIDO en sí (mismo por técnica
     *  bloqueada/no bloqueada, ver playImpactSound) SÍ es compartido: PhysicalAttackGoal lo llama
     *  directo para que un mob "suene" igual sin necesitar un atacante con aura.
     *
     *  Partículas: {@link ZenkaiVfxEffect} data-driven desde
     *  {@code data/zenkai/zenkai_vfx_effects/physical_impact/<id>.json} — primer efecto migrado
     *  al formato propuesto en Notas: archivo/2026-10-10-cobblemon-audit-vfx-animaciones.md
     *  (§17/§20, paso 1). Antes era un {@code switch} fijo en Java (flash/chispas/dispersión por
     *  técnica); ahora es la MISMA forma pero editable sin recompilar. Sin JSON para una técnica
     *  (datapack roto o borrado a mano), se avisa y no se dibuja nada — no hay fallback a un
     *  valor fijo en Java, porque eso escondería el propio aviso. */
    private static void impactFx(ServerPlayer sp, LivingEntity e, PhysicalTechnique t) {
        var lvl = sp.serverLevel();
        int rgb = com.hmc.zenkai.feature.aura.AuraColors.resolve(sp);
        double x = e.getX(), y = e.getY() + e.getBbHeight() * 0.6, z = e.getZ();
        double s = e.getBbWidth() * 0.4;

        ResourceLocation effectId = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                "physical_impact/" + t.id());
        ZenkaiVfxEffect fx = ZenkaiVfxRegistry.get(effectId);
        if (fx == null) {
            Zenkai.LOGGER.warn("[Zenkai] Sin efecto VFX '{}' (datapack roto/borrado): "
                    + "impacto de {} sin partículas.", effectId, t.id());
        } else {
            fx.spawn(lvl, new Vec3(x, y, z), rgb, s);
        }

        playImpactSound(lvl, e, t);
    }

    /** El sonido de impacto (uno solo por bloqueado/no bloqueado, PHYSICAL_IMPACT/_BLOCK, ver
     *  ModSounds; volumen/pitch propios de cada técnica) SIN las partículas ni el tinte de aura
     *  — la parte que SÍ tiene sentido para cualquier atacante, jugador o mob. Público para que
     *  {@link com.hmc.zenkai.content.entity.ai.PhysicalAttackGoal} lo reutilice tal cual en vez
     *  de duplicar la elección de sonido/volumen/pitch por técnica (pedido explícito del usuario:
     *  "el sistema de sonidos de las técnicas físicas que lo apliquen los enemigos también"). */
    public static void playImpactSound(net.minecraft.world.level.Level level, LivingEntity target, PhysicalTechnique t) {
        record Vol(float vol, float pitch) {}
        Vol v = switch (t) {
            case DASH_PUNCH -> new Vol(1.0f, 1.1f);
            case HEAVY_BLOW -> new Vol(1.0f, 0.8f);
            case BARRAGE    -> new Vol(0.7f, 1.6f);
            case KIAI       -> new Vol(0.9f, 1.4f);
            case RISING_SLASH -> new Vol(0.9f, 1.3f);
            case CROSS_SLASH -> new Vol(0.7f, 1.5f);
            case PIERCING_THRUST -> new Vol(0.9f, 1.2f);
            case SPIN_SLASH -> new Vol(0.8f, 1.0f);
            case SKY_CLEAVE -> new Vol(1.0f, 0.7f);
            case LIGHT_BLADE -> new Vol(0.9f, 1.3f);
            case DIVE       -> new Vol(1.0f, 0.6f);
            case GRAB       -> new Vol(0.9f, 0.9f);
            case EVADE      -> new Vol(0.6f, 1.5f);
            case ABSORB     -> new Vol(0.8f, 0.6f);
            case FALSE_MOON, SOLAR_FLARE -> new Vol(0.5f, 1.0f);
            case CANDY_BEAM -> new Vol(0.8f, 1.6f);
        };
        boolean blocked = target instanceof ServerPlayer defSp
                ? KiCombatServer.isBlocking(defSp)
                : target instanceof com.hmc.zenkai.content.entity.ai.BlockingMob bm && bm.isBlockingNow();
        var sound = blocked ? ModSounds.PHYSICAL_IMPACT_BLOCK.get() : ModSounds.PHYSICAL_IMPACT.get();
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                sound, SoundSource.PLAYERS, v.vol(), v.pitch());
    }

    /** Funnel de daño físico: aquí (y SOLO aquí) se pega y se dibuja el impacto.
     *  Las partículas salen aunque el daño esté desactivado por gamerule. */
    private static boolean hit(ServerPlayer sp, LivingEntity e, double dmg, PhysicalTechnique t) {
        return hit(sp, e, dmg, t, damageTypeOf(t));
    }

    /** Igual, con otro DamageType (el impacto de un lanzado es SLAM aunque la técnica sea GRAB). */
    private static boolean hit(ServerPlayer sp, LivingEntity e, double dmg, PhysicalTechnique t,
                               ResourceKey<DamageType> type) {
        boolean hurt = damageEnabled(sp) && e.hurt(sp.damageSources().source(type, sp),
                (float) (dmg * fistShareAgainst(sp, e)));
        impactFx(sp, e, t);
        return hurt;
    }

    /** Un DamageType propio por técnica (ver ModDamageTypes): así el mensaje de muerte nombra
     *  la técnica concreta ("aplastado por un Heavy Blow") en vez del genérico de un puñetazo. */
    private static ResourceKey<DamageType> damageTypeOf(PhysicalTechnique t) {
        return switch (t) {
            case DASH_PUNCH -> ModDamageTypes.DASH_PUNCH;
            case HEAVY_BLOW -> ModDamageTypes.HEAVY_BLOW;
            case BARRAGE -> ModDamageTypes.BARRAGE;
            case KIAI -> ModDamageTypes.KIAI;
            case RISING_SLASH -> ModDamageTypes.RISING_SLASH;
            case CROSS_SLASH -> ModDamageTypes.CROSS_SLASH;
            case PIERCING_THRUST -> ModDamageTypes.PIERCING_THRUST;
            case SPIN_SLASH -> ModDamageTypes.SPIN_SLASH;
            case SKY_CLEAVE -> ModDamageTypes.SKY_CLEAVE;
            case LIGHT_BLADE -> ModDamageTypes.LIGHT_BLADE;
            case DIVE -> ModDamageTypes.DIVE;
            case GRAB -> ModDamageTypes.GRAB;
            case EVADE -> ModDamageTypes.DASH_PUNCH;   // no daña: el tipo no se usa nunca
            case ABSORB -> ModDamageTypes.GRAB;        // absorber mata por MajinAbsorption, no por hit()
            case FALSE_MOON, SOLAR_FLARE -> ModDamageTypes.GRAB;    // no daña: el tipo no se usa nunca
            case CANDY_BEAM -> ModDamageTypes.CANDY_BEAM;
        };
    }

    private static boolean damageEnabled(ServerPlayer sp) {
        return sp.getServer() == null || ModGameRules.enableRaceBoosts(sp.getServer());
    }

    /** Alcance de una física de contacto: el del JSON más lo que alarga el modo combate a los golpes normales. */
    private static double reach(PhysicalTechnique t) {
        return t.range() + com.hmc.zenkai.feature.combat.CombatModeServerState.EXTRA_REACH;
    }

    /** Primer LivingEntity dentro del cilindro (radio width) a lo largo de la mirada. */
    private static LivingEntity firstInRay(ServerPlayer sp, double range, double width) {
        Vec3 eye = sp.getEyePosition();
        Vec3 look = sp.getLookAngle();
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        AABB box = sp.getBoundingBox().expandTowards(look.scale(range + 1.0)).inflate(width);
        for (LivingEntity e : sp.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                x -> x != sp && x.isAlive())) {
            Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye);
            double along = to.dot(look);
            // Hasta su superficie, no hasta el centro: a un jefe ancho se le tocaba el cuerpo y el golpe no contaba.
            if (along < 0 || along - e.getBbWidth() * 0.5 > range) continue;
            double off = to.subtract(look.scale(along)).length();
            if (off > width + e.getBbWidth() * 0.5) continue;
            if (along < bestDist) { bestDist = along; best = e; }
        }
        return best;
    }

    /** LivingEntity en cono frontal (dot(mirada, dirección) > minDot). */
    private static List<LivingEntity> inCone(ServerPlayer sp, double range, double minDot) {
        Vec3 eye = sp.getEyePosition();
        Vec3 look = sp.getLookAngle();
        return sp.serverLevel().getEntitiesOfClass(LivingEntity.class,
                sp.getBoundingBox().inflate(range),
                e -> {
                    if (e == sp || !e.isAlive()) return false;
                    Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye);
                    if (to.length() - e.getBbWidth() * 0.5 > range) return false;
                    return to.normalize().dot(look) > minDot;
                });
    }

    /** Limpieza de mecánica al morir/desconectar. ActionState NO se toca aquí: lo limpian
     *  LivingDeathEvent y PlayerLoggedOutEvent en ActionStateServer, que sí pueden avisar
     *  al sync. */
    public static void clear(UUID id) {
        COOLDOWNS.remove(id);
        FIST_SHARE.remove(id);
        REGRAB_BLOCK.remove(id);
        DEBUG_HOLDS.values().removeIf(h -> id.equals(h.heldUuid));
        Active gone = ACTIVE.remove(id);
        if (gone != null) {
            var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            dropHold(server, gone, true);
        }
        cancelCharge(id);
        HumanMeteor.removeByAttacker(id);
    }
}