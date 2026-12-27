package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pelea contra un jefe ({@code zenkai:bosses}): quién participa, cuánto daño hizo cada uno y cuánto sube el jefe.
 * <ul>
 *   <li><b>Escalado suave:</b> sube hasta igualar la fuerza de sus rivales con la forma MÁS ALTA que usen en la pelea, nunca
 *       por debajo de su ficha. Con la fuerza en base, Blue (×16 a ×20) lo mataba de un golpe; con la forma máxima que se
 *       POSEE, quien peleara en base no tenía opción (decisión del usuario, 2026-12-25). Volver a base no lo baja en el
 *       acto: si no, bastaría transformarse solo para rematar. Al más fuerte lo siguen vida y defensa; al más débil, el ataque, para
 *       que un novato en el grupo no caiga de un golpe.</li>
 *   <li><b>Cada eje con su contrario</b> ({@link BossReading}, 2026-12-26): vida y defensa del jefe siguen el ATAQUE del jugador, y su
 *       golpe sale de cuántos debe aguantar. Con la fuerza total, subir defensa endurecía al jefe y además le subía el golpe.
 *       La forma se iguala entera; de lo entrenado, solo una parte y hasta un tope, para que entrenar se note.</li>
 *   <li>Quien lleva {@link #FADE_AFTER} por debajo de su pico hace que el jefe baje despacio hasta su fuerza actual: perder la
 *       forma dejaba al jefe casi inmune (de 8 golpes a cientos). Transformarse un momento para rematar sigue sin compensar.</li>
 *   <li>El TP crece con lo que subió, forma incluida, pero mucho menos que la dificultad ({@link #FORM_REWARD}).</li>
 *   <li>Se recalcula cuando alguien entra, sale o alcanza una fuerza mayor. Quien lleva {@link #LEAVE_TICKS} sin estar cerca y vivo deja de contar; sin nadie, vuelve a su ficha.</li>
 *   <li><b>Daño:</b> como fracción del cuerpo máximo, así un cambio de escala a mitad no altera el reparto. Lo usa
 *       {@link BossRewards}.</li>
 * </ul>
 * Topes fijos, sin opción de config.
 */
public final class BossFight {

    /** Seguro, no balance: el tope de lo entrenado es {@link BossReading#REACH}, y con una forma de ×20 el golpe pide unos ×150. */
    public static final double MAX_SCALE = 400.0;
    /** Tope de la escala que cuenta para el TP (sin forma). */
    public static final double MAX_REWARD_SCALE = 6.0;
    /** Vida extra por cada participante después del primero. */
    public static final double LIFE_PER_EXTRA = 0.6;
    public static final long LEAVE_TICKS = 600L;
    /** Margen antes de empezar a bajar, y lo que conserva cada segundo (de Blue a base tarda unos 35 s más). */
    public static final long FADE_AFTER = 400L;
    private static final double FADE_KEEP = 0.92;
    /** Bolsa extra por cada vez que la forma DUPLICA la fuerza: SSJ ×1,8, Blue ×4,4, con tope. Con +50 %, Blue rendía menos que God
     *  pese a costar el doble de TP (decisión del usuario, 2026-12-26). */
    public static final double FORM_REWARD = 1.0, FORM_REWARD_MAX = 6.0;
    /** Subida mínima entre dos avisos de chat. */
    private static final double ANNOUNCE_STEP = 1.25;
    private static final double PRESENCE_RANGE = 96.0;
    private static final int CHECK_EVERY = 20;

    private static final class Fighter {
        /** Fuerza en base al entrar, al 100 % (para el TP), y la misma con el tope de poder liberable (suelo de la escala). */
        final double base, floor;
        /** Lo que pide del jefe la mayor fuerza liberable que ha mostrado en la pelea. */
        BossReading peak;
        /** Fuerza de ahora, para lo que paga cada golpe. */
        double current;
        long lastSeen;
        /** Desde cuándo está por debajo de su pico (-1 = no lo está). */
        long lowSince = -1L;
        Fighter(double base, double floor, BossReading peak, long lastSeen) {
            this.peak = peak;
            this.base = base;
            this.floor = floor;
            this.current = peak.strength();
            this.lastSeen = lastSeen;
        }
    }

    private final Map<UUID, Fighter> fighters = new HashMap<>();
    private final Map<UUID, Double> damage = new HashMap<>();
    /** El mismo daño, cada golpe multiplicado por el plus de la forma con la que se dio: de ahí sale el plus de cada uno. */
    private final Map<UUID, Double> boosted = new HashMap<>();
    /** Fuerza de la ficha, anotada al escalar. */
    private double sheet = 1.0;
    /** Desde cuándo está escalado sin rivales (solo tras cargar del disco: los participantes no se guardan). */
    private long idleSince = -1L;
    /** Escala del último aviso. */
    private double announced = 1.0;

    /** ¿Es un jefe con stats de Zenkai? */
    public static boolean isBoss(Entity e) {
        return e instanceof LivingEntity le && !(e instanceof Player)
                && le.getType().is(ModTags.EntityTypes.BOSSES) && ZenkaiStats.entityStats(le) != null;
    }

    /** Un golpe entre un jefe y un jugador, en cualquier sentido. Va ANTES de leer ataque y defensa. */
    public static void onHit(LivingEntity victim, Entity attacker) {
        if (attacker instanceof ServerPlayer sp && isBoss(victim)) {
            ZenkaiStats.entityStats(victim).fight().join(victim, sp);
        } else if (victim instanceof ServerPlayer sp && isBoss(attacker)) {
            LivingEntity boss = (LivingEntity) attacker;
            ZenkaiStats.entityStats(boss).fight().join(boss, sp);
        }
    }

    private void join(LivingEntity boss, ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) join(boss, sp.getUUID(), 0.0, 0.0);
        else join(boss, sp.getUUID(), att.getPowerLevelWithStatMultiplier(1.0),
                att.getPowerLevelWithStatMultiplier(releaseShare(sp)), reading(sp));
    }

    private static BossReading reading(Player p) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        return att.isRaceChosen() ? BossReading.of(att, currentStrength(p), releaseShare(p), formOf(p, att)) : BossReading.NONE;
    }

    /**
     * Con forma; sin pesas ni supresión, que no deben servir para abaratar al jefe. El Kaioken NO cuenta (decisión del usuario,
     * 2026-12-25): es de alto riesgo y alta recompensa, y si el jefe subiera con él se quedaría solo con el riesgo.
     */
    public static double currentStrength(Player p) {
        return strength(p, releaseShare(p));
    }

    /** Lo mismo al 100 %, se pueda liberar o no: para lo que PAGA, no para lo que mide al rival. */
    public static double fullStrength(Player p) {
        return strength(p, 1.0);
    }

    private static double strength(Player p, double share) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        return att.isRaceChosen() ? att.getPowerLevelWithStatMultiplier(share * formOf(p, att)) : 0.0;
    }

    private static double formOf(Player p, PlayerStatsAttachment att) {
        return Math.max(1.0, att.getStatMultiplier() * com.hmc.zenkai.feature.mastery.MasteryEffects.shareWithoutKaioken(p));
    }

    /**
     * Parte del poder que se puede liberar: sin Ki Control el tope es el 50 %, y medir al rival contra el 100 % lo dejaba al
     * doble. Cuenta el tope y no el % puesto, para que suprimirse no lo abarate.
     */
    public static double releaseShare(Player p) {
        return Math.min(100, com.hmc.zenkai.feature.skills.SkillEffects.maxPowerPercent(p)) / 100.0;
    }

    /** Entra (o golpea de nuevo) un humano equilibrado con esa fuerza en base y ahora mismo. Pública para el gametest. */
    public void join(LivingEntity boss, UUID who, double base, double strength) {
        join(boss, who, base, base, BossReading.balanced(base, strength));
    }

    private void join(LivingEntity boss, UUID who, double base, double floor, BossReading read) {
        EntityStats st = ZenkaiStats.entityStats(boss);
        if (st == null || st.getBody() <= 0) return;
        long now = boss.level().getGameTime();
        Fighter known = fighters.get(who);
        if (known != null) {
            known.lastSeen = now;
            known.current = Math.max(known.floor, read.strength());
            if (raise(known, read)) {
                rescale(st);
                announce(boss, st, who);
            }
            return;
        }
        // Pelea nueva: se releen los atributos vanilla, que otro mod pudo cambiar después de aparecer.
        if (fighters.isEmpty()) st.refreshAutomatic(boss);
        fighters.put(who, new Fighter(base, floor, read, now));
        rescale(st);
        announce(boss, st, who);
    }

    /** Margen del 1 % para no recalcular en cada golpe mientras sube la maestría. */
    private static boolean raise(Fighter f, BossReading now) {
        if (now.strength() <= f.peak.strength() * 1.01) return false;
        f.peak = now;
        f.lowSince = -1L;
        return true;
    }

    /** Avisa a quienes están cerca de quién hizo subir al jefe. Solo si la subida se nota, para no llenar el chat. */
    private void announce(LivingEntity boss, EntityStats st, UUID who) {
        double scale = st.getPowerLevel() / Math.max(1.0, st.baseStrength());
        if (scale < announced * ANNOUNCE_STEP) return;
        Player by = boss.level().getPlayerByUUID(who);
        if (by == null) return;
        announced = scale;
        var line = net.minecraft.network.chat.Component.translatable("messages.zenkai.boss_rises", boss.getDisplayName(), by.getDisplayName(),
                com.hmc.zenkai.util.ZenkaiNumbers.screen(st.getShownPowerLevel())).withStyle(net.minecraft.ChatFormatting.RED);
        for (Player p : boss.level().players()) {
            if (p.distanceToSqr(boss) < PRESENCE_RANGE * PRESENCE_RANGE) p.sendSystemMessage(line);
        }
    }

    /** Baja hacia su fuerza actual a quien lleva un rato por debajo de su pico. Pública para el gametest. */
    public boolean fade(UUID who, double current, long now) {
        Fighter f = fighters.get(who);
        if (f == null) return false;
        double floor = Math.max(f.floor, current);
        double peak = f.peak.strength();
        if (floor >= peak * 0.99) { f.lowSince = -1L; return false; }
        if (f.lowSince < 0L) { f.lowSince = now; return false; }
        if (now - f.lowSince < FADE_AFTER) return false;
        f.peak = f.peak.scaled(Math.max(floor, peak * FADE_KEEP) / peak);
        return true;
    }

    /** Aplica a la ficha lo que hayan bajado los participantes. */
    public void settle(EntityStats st) {
        rescale(st);
        announced = Math.min(announced, Math.max(1.0, st.getPowerLevel() / Math.max(1.0, st.baseStrength())));
    }

    /**
     * Plus de la bolsa de un participante: la media de las formas con las que hizo su daño. Con la forma del final, bastaba
     * pelear en base y transformarse para rematar.
     */
    public double formBonus(UUID who) {
        double dealt = damage.getOrDefault(who, 0.0);
        return dealt > 0.0 ? boosted.getOrDefault(who, dealt) / dealt : bonusNow(who);
    }

    private double bonusNow(UUID who) {
        Fighter f = fighters.get(who);
        return f == null ? 1.0 : formPay(Math.max(sheet, f.current) / Math.max(sheet, f.floor));
    }

    /** Lo que paga de más pelear con una forma que multiplica la fuerza por {@code ratio}. Lo usan también las oleadas de Popo. */
    public static double formPay(double ratio) {
        return Math.min(FORM_REWARD_MAX, 1.0 + FORM_REWARD * Math.log(Math.max(1.0, ratio)) / Math.log(2.0));
    }

    /** Fuerza que cuenta para el TP: la del jefe escalado como si nadie se hubiera transformado. La forma va aparte ({@link #formBonus}). */
    public double rewardStrength(EntityStats st) {
        if (fighters.isEmpty()) return st.baseStrength();
        double sheet = Math.max(1.0, st.baseStrength());
        double strongest = 0.0, weakest = Double.MAX_VALUE;
        for (Fighter f : fighters.values()) {
            strongest = Math.max(strongest, f.base);
            weakest = Math.min(weakest, f.base);
        }
        return st.strengthAt(Mth.clamp(weakest / sheet, 1.0, MAX_REWARD_SCALE), Mth.clamp(strongest / sheet, 1.0, MAX_REWARD_SCALE),
                1.0 + LIFE_PER_EXTRA * (fighters.size() - 1));
    }

    private void rescale(EntityStats st) {
        idleSince = -1L;
        if (fighters.isEmpty()) {
            st.setScales(1.0, 1.0, 1.0);
            st.setMatched(0.0, 0.0);
            announced = 1.0;
            if (st.getBody() >= st.getBodyMax()) clearDamage();   // curado del todo: pelea nueva
            return;
        }
        double base = Math.max(1.0, st.baseStrength());
        sheet = base;
        double level = Math.max(1.0, st.sheetLevel());
        double guard = 0.0, attack = Double.MAX_VALUE, strength = 0.0, shown = 0.0;
        for (Fighter f : fighters.values()) {
            guard = Math.max(guard, f.peak.guardLevel(level));
            attack = Math.min(attack, f.peak.attack(level, st.playerPunch()));
            strength = Math.max(strength, f.peak.matchedStrength(level));
            shown = Math.max(shown, f.peak.matchedShown(level));
        }
        st.setScales(Mth.clamp(attack / st.sheetAttack(), 1.0, MAX_SCALE), Mth.clamp(guard / level, 1.0, MAX_SCALE),
                1.0 + LIFE_PER_EXTRA * (fighters.size() - 1));
        st.setMatched(strength, shown);
    }

    /** Repaso por tick (barato: sale enseguida si no hay pelea). */
    void tick(LivingEntity boss, EntityStats st) {
        if (fighters.isEmpty() && !st.isScaled()) return;
        if (boss.tickCount % CHECK_EVERY != 0 || st.getBody() <= 0) return;
        long now = boss.level().getGameTime();
        if (fighters.isEmpty()) {
            if (idleSince < 0L) idleSince = now;
            else if (now - idleSince > LEAVE_TICKS) rescale(st);
            return;
        }
        boolean faded = false;
        UUID riser = null;
        for (var entry : fighters.entrySet()) {
            Player p = boss.level().getPlayerByUUID(entry.getKey());
            if (p != null && p.isAlive() && !p.isSpectator() && p.distanceToSqr(boss) < PRESENCE_RANGE * PRESENCE_RANGE) {
                entry.getValue().lastSeen = now;
                // También sin golpear: transformarse delante del jefe ya lo sube.
                double current = currentStrength(p);
                entry.getValue().current = Math.max(entry.getValue().floor, current);
                if (raise(entry.getValue(), reading(p))) riser = entry.getKey();
                else faded |= fade(entry.getKey(), current, now);
            }
        }
        if (riser != null) {
            rescale(st);
            announce(boss, st, riser);
        } else if (faded) settle(st);
        expire(st, now);
    }

    /** Saca a quien lleva demasiado fuera. Pública para el gametest. */
    public void expire(EntityStats st, long now) {
        if (fighters.values().removeIf(f -> now - f.lastSeen > LEAVE_TICKS)) rescale(st);
    }

    // ── Daño ─────────────────────────────────────────────────────────────────

    public void record(UUID who, double bodyFraction) {
        if (bodyFraction <= 0.0) return;
        boosted.merge(who, bodyFraction * bonusNow(who), Double::sum);
        damage.merge(who, bodyFraction, Double::sum);
    }

    /**
     * Parte de la bolsa de cada uno. Se divide entre lo que quitaron los jugadores o la vida entera, lo que sea mayor: si un
     * jefe se cura, las partes siguen sumando 1; si lo mató casi por completo otra cosa, no se paga por lo que no se hizo.
     */
    public Map<UUID, Double> shares() {
        double sum = 0.0;
        for (double d : damage.values()) sum += d;
        double total = Math.max(1.0, sum);
        Map<UUID, Double> out = new HashMap<>();
        damage.forEach((id, d) -> out.put(id, d / total));
        return out;
    }

    void clearDamage() {
        damage.clear();
        boosted.clear();
    }

    // El daño se guarda (el jefe puede descargarse a media pelea); los participantes no: se reapuntan al primer golpe.
    private static final String BOOSTED = "plus:";

    CompoundTag saveDamage() {
        CompoundTag t = new CompoundTag();
        damage.forEach((id, d) -> t.putDouble(id.toString(), d));
        boosted.forEach((id, d) -> t.putDouble(BOOSTED + id, d));
        return t;
    }

    void loadDamage(CompoundTag t) {
        clearDamage();
        for (String k : t.getAllKeys()) {
            boolean plus = k.startsWith(BOOSTED);
            try { (plus ? boosted : damage).put(UUID.fromString(plus ? k.substring(BOOSTED.length()) : k), t.getDouble(k)); }
            catch (IllegalArgumentException ignored) { }   // clave ajena: se descarta
        }
    }
}
