package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.action.ActionRules;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.action.ServerActionContext;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.combat.BlockingSyncPacket;
import com.hmc.zenkai.feature.combat.ZenkaiCombatStats;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Estado SERVIDOR del combate ki + fórmulas COMPARTIDAS (las usa KiFirePacket para
 * disparar y TechniqueEditScreen para las previews del editor — una sola fuente de verdad).
 *  - Fórmulas: daño = kiPower × dmgMult × sizeFactor; coste = kiPower × factor global ×
 *    multiplicador de raza/estilo × kiMult × costSizeFactor × (explosiva ? 1.5 : 1).
 *  - Carga: 0.25..2.00 (SOBRECARGA hasta el 200%). El daño escala lineal con el ratio; el
 *    coste 1:1 hasta el 100% y con recargo por encima. chargeRatio/chargeCostFactor son la
 *    ÚNICA conversión del mod: servidor, HUD, predicción de cliente y editor las comparten.
 *  - Cooldown: global anti-spam (5 ticks) + POR SLOT según type.cooldownTicks.
 *  - Barrera: pool base = kiPower × 3 × sizeF, duración base 10 s; los dos escalan con la carga
 *    (repartida entre ambos vía chargeSplitFactor, ver esa función). absorb() desde
 *    CombatZenkaiHooks.
 *  - Bloqueo: manos vacías + click derecho; -60% velocidad (modificador transitorio) y
 *    difusión a trackers para la animación PAL.
 */
public final class KiCombatServer {
    private KiCombatServer() {}

    // ── Fórmulas compartidas ─────────────────────────────────────────────────

    /**
     * CURVAS DE TAMAÑO (1..5). Índice = tamaño - 1.
     * El problema que arreglan: antes el daño subía más deprisa que el coste y el tamaño no
     * costaba tiempo, así que el tamaño máximo daba 2.5x de DPS Y era un 13 % más eficiente por
     * ki. No había ninguna razón para elegir pequeño; el selector era un "sube esto al tope".
     * Con estas cuatro curvas el DPS sostenido queda PLANO (±3 %), la eficiencia por ki CAE un
     * 24 % del tamaño 1 al 5, y el daño por disparo SUBE un 132 %. La decisión pasa a ser real:
     * pequeño para pelear sostenido sin quedarte sin ki, grande para el golpe que no puedes
     * fallar. El peso del coste temporal lo lleva la carga; el enfriamiento sube solo un 52 %
     * en el rango.
     * Verificado por simulación antes de entregar. No tocar una sola de las cuatro sin
     * recalcular las otras tres: la planitud del DPS depende de las cuatro a la vez.
     */
    private static final double[] SIZE_DMG  = {1.00, 1.30, 1.62, 1.96, 2.32};
    private static final double[] SIZE_COST = {1.00, 1.42, 1.90, 2.44, 3.05};
    private static final double[] SIZE_CAST = {1.00, 1.35, 1.75, 2.20, 2.70};
    private static final double[] SIZE_CD   = {1.00, 1.10, 1.22, 1.36, 1.52};

    private static double curve(double[] c, int size) {
        return c[Math.min(c.length - 1, Math.max(0, size - 1))];
    }

    public static double sizeFactor(int size)     { return curve(SIZE_DMG, size); }
    public static double costSizeFactor(int size) { return curve(SIZE_COST, size); }

    /** AUTORIDAD ÚNICA del tiempo de carga. El tipo pone la base y el tamaño la estira: es lo
     *  que impide que una bola enorme salga tan rápido como una pequeña. Doce sitios entre
     *  servidor, HUD, predicción y editor tienen que pasar por aquí o el jugador verá una
     *  barra que no coincide con lo que el servidor cobra. */
    public static int chargeTicksFor(KiTechniqueType type, int size) {
        return Math.max(1, (int) Math.round(type.chargeTicks() * curve(SIZE_CAST, size)));
    }

    /**
     * Enfriamiento que corre DESPUÉS de soltar la técnica (2026-11-29, decisión del usuario). Desde el 2026-10-15 se le
     * restaba la carga, y con los datos de entonces casi toda técnica de ki quedaba sin recarga real (Blast, Lazer,
     * Final Flash: 0), así que se podían encadenar sin pausa. Ahora el ciclo es carga + enfriamiento. Lo usan el
     * servidor (tryFire), la predicción del cliente y las pantallas, así que basta con cambiarlo aquí.
     */
    public static int cooldownTicksFor(KiTechniqueType type, int size) {
        return Math.max(1, (int) Math.round(type.cooldownTicks() * curve(SIZE_CD, size)));
    }

    /** Techo de carga: 2.0 = 200%. Como el daño escala lineal con el ratio, sobrecargar
     *  al máximo dobla el daño del disparo. */
    public static final double MAX_CHARGE = 2.0;

    /** Daño por proyectil a carga completa, YA multiplicado por {@code combat.ki_damage_scale} (1,5 por defecto).
     *  Un único config escala el ki de jugadores y el de mobs/NPC: antes el factor vivía solo en
     *  {@link #computePlayerDamage} y los mobs quedaban fuera, así que había dos balances de ki que mantener. */
    public static double computeDamage(double kiPower, KiTechniqueType type, int size) {
        return baseDamage(kiPower, size) * type.damageMult();
    }

    /** Daño de una técnica de multiplicador 1. Lo usa lo que no debe moverse al rebalancear una técnica (la torreta). */
    public static double baseDamage(double kiPower, int size) {
        return kiPower * sizeFactor(size) * ServerConfig.kiDamageScale();
    }

    /** Daño de una técnica de ki de un JUGADOR. Alias de {@link #computeDamage}: se conserva porque lo llaman el
     *  servidor y las pantallas del cliente, y ya no necesita un factor propio. */
    public static double computePlayerDamage(double kiPower, KiTechniqueType type, int size) {
        return computeDamage(kiPower, type, size);
    }

    /** UNA sola fórmula del daño POR PROYECTIL de un disparo con carga {@code ratio}. La usan
     *  {@code KiFirePacket.execute} (servidor, lo que de verdad se hace) y el HUD de carga (cliente,
     *  lo que se promete): antes cada lado repetía {@code computePlayerDamage * ratio} y bastaba tocar
     *  uno para que el número de la barra mintiera. No incluye lo que solo conoce el servidor
     *  (bonus de donación de la Genki Dama); sí el sacrificio de la Explosión vía {@link #explosionBodySpent}. */
    public static double shotDamage(double kiPower, KiTechniqueType type, int size, double ratio) {
        return computeDamage(kiPower, type, size) * ratio;
    }

    /** Tope de la escala VISUAL por PL: ×2,0 (subido desde ×1,5 el 2026-12-01: «no se nota mucha diferencia»; cabe en el byte
     *  del proyectil, que guarda el % menos 100). */
    public static final double PL_VISUAL_MAX = 2.0;
    /** log10 del ki-power que da ×1,0 (30) y el que da el tope (30 000). Entre medias, lineal en el log. Un personaje de «PL 8,6K»
     *  tiene ki-power ≈ 1000 (medido con el puente), que con este rango sale ×1,5: el cambio se nota desde el principio. */
    private static final double PL_LOG_LO = 1.5, PL_LOG_HI = 4.5;

    /** Escala VISUAL (1,0..{@link #PL_VISUAL_MAX}) del haz y la bola de carga según el PL del tirador, en log10: duplicar el
     *  PL no duplica el tamaño. Solo pinta: hitbox, choque de haces y daño NO la leen. Una sola fórmula para jugador y NPC. */
    public static double powerVisualScale(double kiPower) {
        if (!(kiPower > 1.0)) return 1.0;
        double t = (Math.log10(kiPower) - PL_LOG_LO) / (PL_LOG_HI - PL_LOG_LO);
        return 1.0 + (PL_VISUAL_MAX - 1.0) * Math.min(1.0, Math.max(0.0, t));
    }

    /** Fracción del exceso visual que sigue el HITBOX (decisión del usuario, 2026-12-01: «la mitad del exceso»). */
    public static final double PL_HITBOX_FOLLOW = 0.5;

    /** Escala del HITBOX de un proyectil cuyo render va a {@code visualScale}: 1 + la mitad del exceso (×1,0-×1,5 con el tope visual de ×2,0). */
    public static double powerHitboxScale(double visualScale) {
        return 1.0 + (Math.max(1.0, visualScale) - 1.0) * PL_HITBOX_FOLLOW;
    }

    /** La misma escala como entero (100..150), que es como viaja por red (paquete de carga, byte del proyectil). */
    public static int powerVisualPct(double kiPower) {
        return (int) Math.round(powerVisualScale(kiPower) * 100.0);
    }

    /** Daño que una técnica de ki de poder {@code kiPower} y daño {@code shotDmg} haría a un objetivo de DEF
     *  {@code targetDefense}, como lo resuelve {@code CombatZenkaiHooks.computeDefense} para un proyectil de ki: la DEF se escala por
     *  lo cargado que viene el disparo (shotDmg / kiPower) y por {@code combat.ki_defense_factor}, con la curva y el suelo de
     *  {@code DefenseCurve} según si el objetivo es un jugador. NO incluye armadura vanilla, perforación de Ultra Ego ni la guardia (el HUD lo marca con «≈»). */
    public static double kiDamageVsTarget(double shotDmg, double kiPower, double targetDefense, boolean playerTarget) {
        if (shotDmg <= 0.0) return 0.0;
        double d = targetDefense;
        if (kiPower > 1.0e-6) d *= shotDmg / kiPower;
        d *= ServerConfig.kiDefenseFactor();
        return Math.max(com.hmc.zenkai.feature.combat.DefenseCurve.afterDefense(shotDmg, d, playerTarget),
                shotDmg * com.hmc.zenkai.feature.combat.DefenseCurve.minFraction(playerTarget));
    }

    /** Daño de la SALVA entera a carga normal (100 %): por proyectil × {@code type.count()}. Es el número
     *  que enseñan las pantallas de técnicas, que no tienen ratio. */
    public static double volleyDamage(double kiPower, KiTechniqueType type, int size) {
        return shotDamage(kiPower, type, size, 1.0) * previewShots(type);
    }

    /** Proyectiles que cuentan las pantallas: los de un disparo, o los de un segundo en una técnica de chorro. */
    public static double previewShots(KiTechniqueType type) {
        return type.fireMode() == KiFireMode.STREAM ? 20.0 / KiFireMode.STREAM_TICKS : Math.max(1, type.count());
    }

    /** Ki que enseñan las pantallas, con el mismo criterio que {@link #volleyDamage}. */
    public static int previewCost(ZenkaiCombatStats stats, KiTechniqueType type, int size, TechniqueEffect effect) {
        int one = computeCost(stats, type, size, effect);
        return type.fireMode() == KiFireMode.STREAM ? (int) Math.round(one * previewShots(type)) : one;
    }

    /** Cuerpo que cuesta autodetonar una EXPLOSION con la carga {@code rawRatio}. Compartido: el servidor lo
     *  cobra y el cliente lo suma al daño previsto. */
    public static int explosionBodySpent(int body, int bodyMax, double rawRatio) {
        return Math.min(body, (int) Math.ceil(bodyMax * selfDamageFraction(rawRatio)));
    }

    /** Recargo de ki de una técnica de ki IMBUIDA por Ultra Ego (aura morada, perfora la mitad que una física, ver
     *  CombatZenkaiHooks.computeDefense): +20 %. 1.0 sin Ultra Ego. Lado común: lo usan el servidor al cobrar y el
     *  cliente al predecir, para que la barra y el cobro no discrepen. */
    public static double ueImbueCostMult(net.minecraft.world.entity.player.Player p) {
        return com.hmc.zenkai.event.tick.OverlayMetersSystem.uePenetration(p) > 0.0 ? 1.2 : 1.0;
    }

    /** Coste de ki del disparo a carga completa. Escala con el PODER (WIL), no con el pool:
     *  así subir WIL sube daño Y coste, y SPI (el pool) decide cuántas veces lo sostienes.
     *  Recibe el objeto de stats y no el kiPower suelto para que el multiplicador de
     *  raza/estilo no se pueda olvidar en ningún call site. */
    public static int computeCost(ZenkaiCombatStats stats, KiTechniqueType type, int size,
                                  TechniqueEffect effect) {
        return (int) Math.ceil(stats.computeKiPowerFinal() * ServerConfig.kiCostPerPower()
                * stats.kiCostMult()
                * type.kiCostMult() * costSizeFactor(size)
                * (effect == null || effect == type.fixedEffect() ? 1.0 : effect.costMult()));
    }

    /**
     * Fracción del CUERPO MÁXIMO que se cobra a sí mismo quien detona una EXPLOSION.
     *   f = 0.10 + 0.90 · ((ratio − MIN_CHARGE) / (MAX_CHARGE − MIN_CHARGE))²
     * Cuadrática a propósito: cargar poco casi no duele y el precio se dispara en el tramo de
     * sobrecarga. Vale EXACTAMENTE 1.0 en el tope, así que a 200 % el golpe es letal sin
     * ningún escalón artificial — no es "a partir de aquí mueres", es que a esa carga te has
     * gastado entero. Que morir signifique quedar ABATIDO y no muerto no se decide aquí: lo
     * hace DownedDeathGuard interceptando LivingDeathEvent, como con cualquier otra muerte.
     * IGNORA LA DEFENSA en el sitio donde se aplica: es daño verdadero sobre el cuerpo, no un
     * golpe recibido; si pasara por computeDefenseFinal un tanque se autodetonaría gratis.
     */
    public static double selfDamageFraction(double ratio) {
        double t = (Math.min(MAX_CHARGE, Math.max(MIN_CHARGE_D, ratio)) - MIN_CHARGE_D)
                / (MAX_CHARGE - MIN_CHARGE_D);
        return 0.10 + 0.90 * t * t;
    }

    /**
     * Daño extra que aporta la vida sacrificada en una autodetonación.
     * POR QUÉ EXISTE
     * --------------
     * El daño de una técnica de ki sale de WIL y el autodaño sale de CON. Sin este término, un
     * build de CON alto paga un número absoluto enorme y devuelve una miseria: el precio lo
     * pone una estadística y el premio otra. Convirtiendo el cuerpo gastado en daño, quien
     * tiene vida que quemar se vuelve el mejor detonador, que es lo que el concepto pedía.
     * OJO A LA MAGNITUD: EXPLOSION reparte aoeFactor 1.00 con 65 % en el borde y radio de hasta
     * 18 bloques, así que este término lo cobra ENTERO cada objetivo del área. Subir con
     * cuidado y probando en grupo, no en un muñeco.
     */
    public static double explosionSacrificeDamage(int bodySpent) {
        // La vida gastada se divide por el factor de vida: con el doble de cuerpo el estallido no debe pegar el doble.
        return Math.max(0, bodySpent) / (double) com.hmc.zenkai.feature.player.PlayerRaceStats.PLAYER_BODY_FACTOR
                * ServerConfig.explosionSacrificeConversion();
    }

    private static final double MIN_CHARGE_D = KiTechniqueType.MIN_CHARGE;

    // ── Carga y sobrecarga ───────────────────────────────────────────────────

    /** Ticks totales para llegar al 200%: el primer 100% cuesta reqCharge y el tramo de
     *  sobrecarga overchargeTimeMult veces más. Con 2.5 son 3.5x el cast base. */
    public static int maxChargeTicks(int reqCharge) {
        return (int) Math.ceil(reqCharge
                * (1.0 + (MAX_CHARGE - 1.0) * ServerConfig.overchargeTimeMult()));
    }

    /** Ticks acumulados -> ratio 0..MAX_CHARGE. Curva PARTIDA a propósito: hasta el 100% es
     *  lineal 1:1 y a partir de ahí avanza overchargeTimeMult veces más lento. */
    public static double chargeRatio(int ticks, int reqCharge) {
        if (reqCharge <= 0 || ticks <= 0) return 0.0;
        if (ticks <= reqCharge) return ticks / (double) reqCharge;
        double over = (ticks - reqCharge) / (reqCharge * ServerConfig.overchargeTimeMult());
        return Math.min(MAX_CHARGE, 1.0 + over);
    }

    /** Lo que sube el PL de {@code sp} por la técnica de ki que está cargando AHORA; 1 si no carga ninguna. */
    public static double chargeSurge(ServerPlayer sp) {
        var action = com.hmc.zenkai.feature.action.ActionStateServer.get(sp);
        if (action.chargingSlot() < 0) return 1.0;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        KiTechnique tech = att.techniques().slot(action.chargingSlot());
        if (tech == null) return 1.0;
        int req = Math.max(1, (int) Math.round(chargeTicksFor(tech.type(), tech.size())
                * com.hmc.zenkai.feature.mastery.MasteryEffects.techCastFactor(att, tech.type().name())));
        int ticks = (int) action.elapsed(sp.level().getGameTime()) - KiChargeServer.delayOf(KiChargeServer.handsOf(sp));
        double paid = maxAffordableRatio(computeCost(att, tech.type(), tech.size(), tech.effect())
                * att.powerFraction() * ueImbueCostMult(sp), att.getEnergy());
        return com.hmc.zenkai.feature.combat.PowerLevel.chargeSurge(tech.type().damageMult(), Math.min(paid, chargeRatio(ticks, req)));
    }

    /** Multiplicador de coste para un ratio dado. El tramo normal cuesta 1:1; SOLO lo que
     *  pasa del 100% lleva recargo. Con 1.5, un disparo al 200% cuesta 2.5x el de 100%. */
    public static double chargeCostFactor(double ratio) {
        return Math.min(ratio, 1.0)
                + Math.max(0.0, ratio - 1.0) * ServerConfig.overchargeCostMult();
    }

    /**
     * Ratio máximo (0..MAX_CHARGE) que el ki ACTUAL del jugador alcanza a pagar, dado el coste
     * base ya multiplicado por powerFraction (computeCost(...) * att.powerFraction(), SIN el
     * factor de carga todavía) — inversa de chargeCostFactor. COMPARTIDA entre la predicción de
     * cliente (CombatModeClientState.chargeRatio, para congelar la barra en vez de dejarla subir
     * a un nivel que luego el release no puede pagar) y el release autoritativo (ActionResolver.
     * releaseKi, red de seguridad): sin esto, sostener la carga más allá de lo que el ki permite
     * dejaba subir el % libremente hasta 200% y el disparo se rechazaba ENTERO al soltar,
     * tirando toda la carga en vez de salir al máximo que sí se podía pagar.
     * Presupuesto = floor(energy), no energy a pelo: el coste real redondea hacia arriba (ceil),
     * así que frenar justo en el entero exacto de energía disponible evita que el release falle
     * por una unidad de más tras ese redondeo.
     */
    public static double maxAffordableRatio(double baseCostWithFraction, double energy) {
        if (baseCostWithFraction <= 0.0) return MAX_CHARGE;
        double budget = Math.floor(Math.max(0.0, energy));
        double factor = budget / baseCostWithFraction; // chargeCostFactor máximo pagable
        if (factor <= 1.0) return Math.max(0.0, factor);
        double mult = ServerConfig.overchargeCostMult();
        if (mult <= 0.0) return MAX_CHARGE;
        return Math.min(MAX_CHARGE, 1.0 + (factor - 1.0) / mult);
    }

    // ── Cooldowns (global anti-spam + por slot) ─────────────────────────────

    private static final int GLOBAL_COOLDOWN_TICKS = 5;

    private static final Map<UUID, Long> LAST_FIRE = new ConcurrentHashMap<>();
    /**
     * Recarga de un slot. {@code fullAt}: cuándo tendrá de nuevo TODAS sus cargas; con ese único instante basta: cada tiro lo
     * retrasa un periodo y hay una carga lista si faltan como mucho {@code charges - 1} periodos. Con una carga es el enfriamiento
     * de siempre. Lo usan igual el servidor y la predicción del cliente.
     */
    public record Recharge(long fullAt, int charges, int period) {
        public long readyAt() { return fullAt - (long) (charges - 1) * period; }

        public int left(long now) {
            long missing = Math.max(0L, fullAt - now);
            return (int) Math.max(0L, charges - (missing + period - 1) / period);
        }

        /** Tras gastar una. {@code before} puede ser null, o de otra técnica que ocupaba el slot. */
        public static Recharge spend(@org.jetbrains.annotations.Nullable Recharge before, long now, int charges, int period) {
            return new Recharge(Math.max(now, before == null ? now : before.fullAt) + period, charges, period);
        }

        /** Devuelve la carga gastada. */
        public Recharge refund() { return new Recharge(fullAt - period, charges, period); }
    }

    private static final Map<UUID, Map<Integer, Recharge>> SLOT_READY_AT = new ConcurrentHashMap<>();

    /** Deja cada técnica de ki de este jugador lista al instante. */
    public static void resetCooldowns(UUID player) {
        SLOT_READY_AT.remove(player);
        LAST_FIRE.remove(player);
    }

    /** Devuelve la carga de UN slot (premio de ganar un choque: solo la técnica con la que se ganó). */
    public static void refund(UUID player, int slot) {
        Map<Integer, Recharge> slots = SLOT_READY_AT.get(player);
        if (slots != null) slots.computeIfPresent(slot, (k, r) -> r.refund());
    }

    /** true si puede disparar ese slot ya (y registra el disparo + su recarga). */
    public static boolean tryFire(ServerPlayer sp, int slot, KiTechniqueType type, int size) {
        if (!isReady(sp, slot, gapOf(type))) return false;
        long now = sp.level().getGameTime();
        LAST_FIRE.put(sp.getUUID(), now);
        SLOT_READY_AT.computeIfAbsent(sp.getUUID(), k -> new ConcurrentHashMap<>())
                .compute(slot, (k, r) -> Recharge.spend(r, now, type.charges(), cooldownTicksFor(type, size)));
        return true;
    }

    /** Empieza la recarga de un slot sin disparar: el chorro la cuenta desde que se suelta. */
    public static void startCooldown(ServerPlayer sp, int slot, KiTechniqueType type, int size) {
        long now = sp.level().getGameTime();
        SLOT_READY_AT.computeIfAbsent(sp.getUUID(), k -> new ConcurrentHashMap<>())
                .compute(slot, (k, r) -> Recharge.spend(r, now, type.charges(), cooldownTicksFor(type, size)));
    }

    public static int gapOf(KiTechniqueType type) {
        return type.fireMode() == KiFireMode.TAP ? KiFireMode.TAP_MIN_TICKS : GLOBAL_COOLDOWN_TICKS;
    }

    public static boolean isReady(ServerPlayer sp, int slot) { return isReady(sp, slot, GLOBAL_COOLDOWN_TICKS); }

    /** @param gap ticks mínimos desde el último disparo de cualquier slot */
    public static boolean isReady(ServerPlayer sp, int slot, int gap) {
        long now = sp.level().getGameTime();
        Long last = LAST_FIRE.get(sp.getUUID());
        if (last != null && now - last < gap) return false;
        Map<Integer, Recharge> slots = SLOT_READY_AT.get(sp.getUUID());
        Recharge r = slots == null ? null : slots.get(slot);
        return r == null || now >= r.readyAt();
    }
    // ── Barrera ──────────────────────────────────────────────────────────────

    public static final double BARRIER_ABSORB_MULT = 6.0;  // pool = kiPower * mult * sizeF (×2 junto con la vida de jugador)
    public static final int BARRIER_DURATION_TICKS = 200;  // 10 s

    private record Barrier(double pool, long expiryTick, int entityId) {}

    private static final Map<UUID, Barrier> BARRIERS = new ConcurrentHashMap<>();

    /**
     * Reparto de la carga entre pool y duración de BARRIER: cada uno escala con sqrt(ratio) en
     * vez de con el ratio directo, así el PRODUCTO pool×duración (la "defensa total" que da la
     * barrera) escala LINEAL con la carga — igual que el daño de una técnica ofensiva
     * (computeDamage(...) × ratio) — pero repartido en dos números en vez de concentrado en
     * uno solo, porque BARRIER no tiene un único "daño" al que aplicárselo entero. A ratio 1.0
     * (100%, carga "normal") vale 1.0 exacto: el comportamiento de antes de introducir esto no
     * cambia para quien siempre soltaba a carga completa sin sobrecargar. Clampa al rango de
     * carga válido (MIN_CHARGE..MAX_CHARGE) por si algún llamador pasa algo fuera de rango.
     */
    private static double chargeSplitFactor(double ratio) {
        double r = Math.max(MIN_CHARGE_D, Math.min(MAX_CHARGE, ratio));
        return Math.sqrt(r);
    }

    /** Vida/absorción total de la barrera para el tamaño, poder y carga dados — la fórmula real
     *  que usa activateBarrier, expuesta para que TechniqueEditScreen y el HUD de carga puedan
     *  previsualizarla SIN reimplementarla (misma razón que PhysicalCombatServer.staminaCost:
     *  "El cliente NO reimplementa la fórmula"). */
    public static double barrierPool(double kiPower, int size, double ratio) {
        return kiPower * BARRIER_ABSORB_MULT * sizeFactor(size) * chargeSplitFactor(ratio);
    }

    /** Duración activa de la barrera para la carga dada — mismo reparto que barrierPool, ver
     *  chargeSplitFactor. Expuesta por la misma razón que barrierPool. */
    public static int barrierDurationTicks(double ratio) {
        return Math.max(1, (int) Math.round(BARRIER_DURATION_TICKS * chargeSplitFactor(ratio)));
    }

    /** Activa (o reemplaza) la barrera del jugador y crea su visual. */
    public static void activateBarrier(ServerPlayer sp, KiTechnique tech, double kiPower, double ratio) {
        removeBarrier(sp); // una sola barrera activa

        double pool = barrierPool(kiPower, tech.size(), ratio);
        int durationTicks = barrierDurationTicks(ratio);
        long expiry = sp.level().getGameTime() + durationTicks;

        KiProjectileEntity visual = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), sp.level());
        visual.configure(sp, KiTechniqueType.BARRIER, tech.rgb(), tech.size(),
                0, durationTicks, TechniqueEffect.NONE);
        visual.setRgb2(tech.rgb2());
        visual.setPos(sp.getX(), sp.getY(), sp.getZ());
        sp.level().addFreshEntity(visual);

        BARRIERS.put(sp.getUUID(), new Barrier(pool, expiry, visual.getId()));
    }

    /**
     * Reduce el daño entrante con la barrera activa (si hay). Devuelve el daño restante.
     * Llamar desde CombatZenkaiHooks antes de aplicar el daño al body del jugador.
     */
    public static double absorb(ServerPlayer sp, double damage) {
        Barrier b = BARRIERS.get(sp.getUUID());
        if (b == null) return damage;

        long now = sp.level().getGameTime();
        if (now >= b.expiryTick()) {
            removeBarrier(sp);
            return damage;
        }

        double absorbed = Math.min(b.pool(), damage);
        double remainingPool = b.pool() - absorbed;
        if (remainingPool <= 0) {
            removeBarrier(sp); // pool agotado: rompe la barrera (y su visual)
        } else {
            BARRIERS.put(sp.getUUID(), new Barrier(remainingPool, b.expiryTick(), b.entityId()));
        }
        return damage - absorbed;
    }

    private static void removeBarrier(ServerPlayer sp) {
        Barrier b = BARRIERS.remove(sp.getUUID());
        if (b != null && sp.level() instanceof ServerLevel sl) {
            Entity e = sl.getEntity(b.entityId());
            if (e instanceof KiProjectileEntity) e.discard();
        }
    }

    // ── Bloqueo (defensa) ────────────────────────────────────────────────────

    /** -60% de velocidad mientras defiende (modificador transitorio, sin partículas). */
    private static final ResourceLocation BLOCK_SLOW_ID =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "block_slow");
    private static final AttributeModifier BLOCK_SLOW = new AttributeModifier(
            BLOCK_SLOW_ID, -0.6, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    /** Aplica la mecánica de defensa. NO VALIDA ni registra estado: ambas cosas las hizo
     *  ActionResolver. Aquí solo el modificador de velocidad y el aviso a los trackers. */
    public static void applyBlocking(ServerPlayer sp, boolean blocking) {
        AttributeInstance speed = sp.getAttribute(Attributes.MOVEMENT_SPEED);

        // Idempotencia a partir del propio modificador, que es el efecto real, en vez de un
        // booleano guardado aparte. Si ya está como se pide, no hay nada que hacer ni que
        // difundir.
        boolean had = speed != null && speed.getModifier(BLOCK_SLOW_ID) != null;
        if (had == blocking) return;

        if (speed != null) {
            speed.removeModifier(BLOCK_SLOW_ID);
            if (blocking) {
                // Con escudo la ralentización es otra (por defecto ninguna): el modificador se
                // añade SIEMPRE, aunque valga 0, porque la idempotencia de arriba se apoya en que
                // exista mientras se defiende.
                double slow = com.hmc.zenkai.feature.combat.GuardHands.slowdown(sp, 0.6);
                speed.addTransientModifier(slow == 0.6 ? BLOCK_SLOW : new AttributeModifier(
                        BLOCK_SLOW_ID, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }

        PacketDistributor.sendToPlayersTrackingEntity(sp,
                new BlockingSyncPacket(sp.getId(), blocking));
    }

    /** ¿Está defendiendo? Fuente única: ActionState. */
    public static boolean isBlocking(ServerPlayer sp) {
        return com.hmc.zenkai.feature.action.ActionStateServer.get(sp).type()
                == com.hmc.zenkai.feature.action.ActionType.BLOCK;
    }
}