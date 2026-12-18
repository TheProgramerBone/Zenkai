package com.hmc.zenkai.event.tick;

import com.hmc.zenkai.api.event.TPGainedEvent;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.combat.CombatRegen;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.RacePassives;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tick de las pasivas raciales que necesitan ESTADO. Las que son un simple multiplicador
 * (regeneración namekiana, TP humano, descuento arcosiano) no pasan por aquí: las consulta
 * directamente el sistema al que afectan vía RacePassives, que es donde se pueden leer junto
 * al cálculo que modifican.
 * Aquí viven las dos que tienen memoria:
 *   SAIYAN — el zenkai necesita recordar que estuviste a punto de morir y notar que te has
 *     recuperado. La recompensa es TP, permanente.
 *   MAJIN  — la regeneración pasiva es continua y no depende de la comida, así que no puede
 *     colgarse de RegenSystem, que corta con hambre baja.
 * El «armado» vive en memoria; el enfriamiento del zenkai va en NBT ({@code PlayerStateFlags.zenkaiReadyAt}):
 * con una recompensa permanente, reconectar no puede saltárselo.
 * DÓNDE VA EN EL ORDEN DEL TICK: después de los gates (un jugador derribado no regenera ni
 * dispara zenkai) y antes de RegenSystem, porque la regeneración majin y la del sistema
 * general escriben en el mismo pool y el orden decide cuál llega antes al tope.
 */
public final class RacePassiveSystem {
    private RacePassiveSystem() {}

    /** Estado por jugador. Se limpia en el logout desde ZenkaiTickHandlers. */
    private static final Map<UUID, ZenkaiState> STATES = new HashMap<>();

    private static final class ZenkaiState {
        boolean armed;          // estuvo por debajo del umbral y aún no se ha recuperado
        double regenCarry;      // fracción de body majin pendiente
    }

    private static ZenkaiState state(UUID id) {
        return STATES.computeIfAbsent(id, k -> new ZenkaiState());
    }

    public static void forget(UUID id) {
        STATES.remove(id);
        com.hmc.zenkai.feature.rage.CriticalSurvival.forget(id);
    }

    /** Muerte de verdad: reaparecer con el body lleno no es haberse recuperado. */
    public static void disarm(UUID id) {
        ZenkaiState s = STATES.get(id);
        if (s != null) s.armed = false;
    }

    public static void tick(TickCtx c) {
        Player p = c.p();
        PlayerStatsAttachment att = c.att();
        if (att == null || !att.isRaceChosen()) return;

        // Detector común de supervivencia crítica (rage forms): las cinco razas, con los umbrales del zenkai.
        com.hmc.zenkai.feature.rage.CriticalSurvival.tick(p, att);

        ZenkaiState s = state(p.getUUID());

        // Sangre fría: tampoco se congela (sin ralentización ni escarcha en pantalla).
        if (att.getRace() == com.hmc.zenkai.feature.Race.ARCOSIAN && p.getTicksFrozen() > 0) {
            p.setTicksFrozen(0);
        }

        switch (att.getRace()) {
            case SAIYAN -> tickZenkai(p, att, s);
            case MAJIN  -> tickMajinRegen(p, att, s);
            default     -> { }
        }
    }

    /**
     * Zenkai: armar al bajar del 20 % de body, cobrar al volver al 60 %.
     *
     * Dos umbrales y no uno porque con uno solo saltaría en el mismo instante del golpe que
     * casi te mata — el saiyan del canon se hace fuerte DESPUÉS de curarse, no durante la
     * paliza. Así además el jugador tiene que sobrevivir y recuperarse para cobrarlo.
     */
    private static void tickZenkai(Player p, PlayerStatsAttachment att, ZenkaiState s) {
        int max = att.getBodyMax();
        if (max <= 0) return;
        double frac = att.getBody() / (double) max;

        if (frac <= RacePassives.ZENKAI_TRIGGER && att.getBody() > 0) {
            s.armed = true;
            return;
        }

        if (!s.armed || frac < RacePassives.ZENKAI_RECOVER) return;

        // Se desarma aunque esté en enfriamiento: si no, quedaría un cobro pendiente gratis al expirar.
        s.armed = false;
        long now = p.level().getGameTime();
        if (now < att.flags().getZenkaiReadyAt() || !(p instanceof ServerPlayer sp)) return;
        att.flags().setZenkaiReadyAt(now + RacePassives.zenkaiCooldown(p));

        int points = RacePassives.zenkaiPoints(p);
        var event = new TPGainedEvent(sp, "zenkai", att.tpForPoints(points));
        NeoForge.EVENT_BUS.post(event);
        int tp = event.isCanceled() ? 0 : Math.max(0, event.amount());
        if (tp > 0) {
            att.addTP(tp);
            // Al chat y no sobre la barra de ítems: es raro y permanente, tiene que poder releerse.
            sp.displayClientMessage(Component.translatable("message.zenkai.zenkai_triggered",
                    ZenkaiNumbers.screen((long) tp), ZenkaiNumbers.screen((long) points)), false);
        }
        PlayerLifeCycle.sync(sp);
    }

    /** Regeneración majin: continua, sin depender de la comida, una vez por segundo. */
    private static void tickMajinRegen(Player p, PlayerStatsAttachment att, ZenkaiState s) {
        if (p.tickCount % 20 != 0) return;
        int cur = att.getBody(), max = att.getBodyMax();
        if (cur <= 0 || cur >= max) return;

        // El canal del majin es propio y no pasa por RegenSystem, así que la penalización de
        // combate hay que aplicarla también aquí o el majin sería el único que se cura a
        // ritmo normal peleando. CombatRegen ya le garantiza el suelo racial.
        s.regenCarry += max * RacePassives.majinPassiveRegen(p) * CombatRegen.bodyMult(p);
        int whole = (int) s.regenCarry;
        if (whole > 0) {
            s.regenCarry -= whole;
            att.addBody(whole);
        }
    }

    /** Namekiano: cobra el ki de lo que RegenSystem le haya regenerado de más. */
    public static void chargeNamekianRegen(Player p, PlayerStatsAttachment att, int bodyGained) {
        if (bodyGained <= 0 || !RacePassives.is(p, Race.NAMEKIAN)) return;
        att.consumeEnergy(RacePassives.namekianRegenKiCost(p, bodyGained));
    }
}