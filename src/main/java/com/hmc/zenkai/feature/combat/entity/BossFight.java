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
 *       acto: si no, bastaría transformarse solo para rematar. Vida y defensa siguen al más fuerte; el ataque, al más débil, para que un
 *       novato en el grupo no caiga de un golpe.</li>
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

    /** Seguro, no balance: igualar a un Blue con 5M de TP pide ×63. */
    public static final double MAX_SCALE = 100.0;
    /** Tope de la escala que cuenta para el TP (sin forma). */
    public static final double MAX_REWARD_SCALE = 6.0;
    /** Vida extra por cada participante después del primero. */
    public static final double LIFE_PER_EXTRA = 0.6;
    public static final long LEAVE_TICKS = 600L;
    /** Margen antes de empezar a bajar, y lo que conserva cada segundo (de Blue a base tarda unos 35 s más). */
    public static final long FADE_AFTER = 400L;
    private static final double FADE_KEEP = 0.92;
    /** Bolsa extra por cada vez que la forma DUPLICA la fuerza: SSJ ×1,5, Blue ×3, con tope. */
    public static final double FORM_REWARD = 0.5, FORM_REWARD_MAX = 3.5;
    /** Subida mínima entre dos avisos de chat. */
    private static final double ANNOUNCE_STEP = 1.25;
    private static final double PRESENCE_RANGE = 96.0;
    private static final int CHECK_EVERY = 20;

    private static final class Fighter {
        /** Fuerza en base al entrar (para el TP) y la mayor que ha mostrado en la pelea (para la escala). */
        final double base;
        double strength;
        long lastSeen;
        /** Desde cuándo está por debajo de su pico (-1 = no lo está). */
        long lowSince = -1L;
        Fighter(double base, double strength, long lastSeen) {
            this.base = base;
            this.strength = strength;
            this.lastSeen = lastSeen;
        }
    }

    private final Map<UUID, Fighter> fighters = new HashMap<>();
    private final Map<UUID, Double> damage = new HashMap<>();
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
        else join(boss, sp.getUUID(), att.getPowerLevelWithStatMultiplier(1.0), currentStrength(sp));
    }

    /**
     * Con forma; sin pesas ni supresión, que no deben servir para abaratar al jefe. El Kaioken NO cuenta (decisión del usuario,
     * 2026-12-25): es de alto riesgo y alta recompensa, y si el jefe subiera con él se quedaría solo con el riesgo.
     */
    private static double currentStrength(Player p) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        if (!att.isRaceChosen()) return 0.0;
        return att.getPowerLevelWithStatMultiplier(Math.max(1.0,
                att.getStatMultiplier() * com.hmc.zenkai.feature.mastery.MasteryEffects.shareWithoutKaioken(p)));
    }

    /** Entra (o golpea de nuevo) un participante con esa fuerza en base y ahora mismo. Pública para el gametest. */
    public void join(LivingEntity boss, UUID who, double base, double strength) {
        EntityStats st = ZenkaiStats.entityStats(boss);
        if (st == null || st.getBody() <= 0) return;
        long now = boss.level().getGameTime();
        Fighter known = fighters.get(who);
        if (known != null) {
            known.lastSeen = now;
            if (raise(known, strength)) {
                rescale(st);
                announce(boss, st, who);
            }
            return;
        }
        // Pelea nueva: se releen los atributos vanilla, que otro mod pudo cambiar después de aparecer.
        if (fighters.isEmpty()) st.refreshAutomatic(boss);
        fighters.put(who, new Fighter(base, Math.max(base, strength), now));
        rescale(st);
        announce(boss, st, who);
    }

    /** Margen del 1 % para no recalcular en cada golpe mientras sube la maestría. */
    private static boolean raise(Fighter f, double strength) {
        if (strength <= f.strength * 1.01) return false;
        f.strength = strength;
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
        double floor = Math.max(f.base, current);
        if (floor >= f.strength * 0.99) { f.lowSince = -1L; return false; }
        if (f.lowSince < 0L) { f.lowSince = now; return false; }
        if (now - f.lowSince < FADE_AFTER) return false;
        f.strength = Math.max(floor, f.strength * FADE_KEEP);
        return true;
    }

    /** Aplica a la ficha lo que hayan bajado los participantes. */
    public void settle(EntityStats st) {
        rescale(st);
        announced = Math.min(announced, Math.max(1.0, st.getPowerLevel() / Math.max(1.0, st.baseStrength())));
    }

    /** Plus de la bolsa por la forma con la que se le está ganando (1 = sin forma). */
    public double formBonus(EntityStats st) {
        double sheet = Math.max(1.0, st.baseStrength()), plain = sheet, shown = sheet;
        for (Fighter f : fighters.values()) {
            plain = Math.max(plain, f.base);
            shown = Math.max(shown, f.strength);
        }
        return Math.min(FORM_REWARD_MAX, 1.0 + FORM_REWARD * Math.log(shown / plain) / Math.log(2.0));
    }

    /** Fuerza que cuenta para el TP: la del jefe escalado como si nadie se hubiera transformado, por {@link #formBonus}. */
    public double rewardStrength(EntityStats st) {
        if (fighters.isEmpty()) return st.baseStrength();
        double sheet = Math.max(1.0, st.baseStrength());
        double strongest = 0.0, weakest = Double.MAX_VALUE;
        for (Fighter f : fighters.values()) {
            strongest = Math.max(strongest, f.base);
            weakest = Math.min(weakest, f.base);
        }
        return formBonus(st) * st.strengthAt(Mth.clamp(weakest / sheet, 1.0, MAX_REWARD_SCALE), Mth.clamp(strongest / sheet, 1.0, MAX_REWARD_SCALE),
                1.0 + LIFE_PER_EXTRA * (fighters.size() - 1));
    }

    private void rescale(EntityStats st) {
        idleSince = -1L;
        if (fighters.isEmpty()) {
            st.setScales(1.0, 1.0, 1.0);
            announced = 1.0;
            if (st.getBody() >= st.getBodyMax()) damage.clear();   // curado del todo: pelea nueva
            return;
        }
        double base = Math.max(1.0, st.baseStrength());
        double strongest = 0.0, weakest = Double.MAX_VALUE;
        for (Fighter f : fighters.values()) {
            strongest = Math.max(strongest, f.strength);
            weakest = Math.min(weakest, f.strength);
        }
        st.setScales(Mth.clamp(weakest / base, 1.0, MAX_SCALE), Mth.clamp(strongest / base, 1.0, MAX_SCALE),
                1.0 + LIFE_PER_EXTRA * (fighters.size() - 1));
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
                if (raise(entry.getValue(), current)) riser = entry.getKey();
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
        if (bodyFraction > 0.0) damage.merge(who, bodyFraction, Double::sum);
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

    void clearDamage() { damage.clear(); }

    // El daño se guarda (el jefe puede descargarse a media pelea); los participantes no: se reapuntan al primer golpe.
    CompoundTag saveDamage() {
        CompoundTag t = new CompoundTag();
        damage.forEach((id, d) -> t.putDouble(id.toString(), d));
        return t;
    }

    void loadDamage(CompoundTag t) {
        damage.clear();
        for (String k : t.getAllKeys()) {
            try { damage.put(UUID.fromString(k), t.getDouble(k)); }
            catch (IllegalArgumentException ignored) { }   // clave ajena: se descarta
        }
    }
}
