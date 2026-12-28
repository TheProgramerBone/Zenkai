package com.hmc.zenkai.feature.mastery;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.SyncPlayerFormPacket;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Acumula maestría de FORMA en el servidor: mientras el jugador esté transformado
 * (formId != base), suma StatsConfig.formMasteryPerMinute() repartido por segundo.
 * La maestría de TÉCNICA se suma en el punto de uso (KiFirePacket / PhysicalCombatServer).
 * Sync: el mapa viaja dentro del NBT de PlayerFormAttachment; aquí se reenvía cada
 * SYNC_EVERY ticks mientras acumula (es dato de UI, no hace falta tick a tick).
 * <p>
 * RITMO POR % DE PODER (decisión del usuario, 2026-12-09): forma y Kaioken suben al ritmo de
 * {@link #releaseFactor}. Antes la maestría ignoraba el % de poder, pero el coste no: el drenaje
 * de la forma y la vida del Kaioken se multiplican por él desde 2026-10-12. Resultado: al 0 %
 * la forma no costaba nada y la maestría subía entera, así que bastaba con transformarse, bajar
 * el poder a 0 y dejar el juego quieto (también con Kaioken x20, que además rinde más por
 * segundo). SIN suelo a propósito: cualquier suelo reabre ese AFK.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MasteryTicker {
    private MasteryTicker() {}

    private static final int ACCRUE_EVERY = 20;   // cada segundo
    private static final int SYNC_EVERY   = 200;  // cada 10 s

    /** Ritmo base de maestría de kaioken. Más alto que el de formas porque los escalones
     *  altos se usan en ráfagas de segundos, no en sesiones largas. */
    private static final double KAIOKEN_MASTERY_PER_MINUTE = 3.0;

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;

        PlayerFormAttachment form = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        KaiokenTier tier = form.getKaioken();
        boolean transformed = !FormIds.BASE.equals(form.getFormId());
        if (!transformed && !tier.isOn() && !trainsBody(sp)) return;   // ni forma, ni kaioken, ni cuerpo de Majin

        long t = sp.level().getGameTime();
        if (t % ACCRUE_EVERY == 0) accrueOneSecond(sp);
        if (t % SYNC_EVERY == 0) {
            PacketDistributor.sendToPlayer(sp, SyncPlayerFormPacket.from(sp));
        }
    }

    /** Un segundo de maestría de forma y de Kaioken. Público para los gametests (sin esperar al reloj del mundo). */
    public static void accrueOneSecond(ServerPlayer sp) {
        PlayerFormAttachment form = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        KaiokenTier tier = form.getKaioken();
        boolean transformed = !FormIds.BASE.equals(form.getFormId());
        double release = releaseFactor(PlayerStatsAttachment.get(sp));
        if (release <= 0.0) return;   // poder a 0: ni coste ni maestría

        if (transformed) {
            form.addFormMastery(form.getFormId(),
                    (float) (ServerConfig.formMasteryPerMinute() / 60.0 * release));
            // Peldaños que despiertan por maestría (Namekiano Naranja): se miran al ritmo al que sube la maestría.
            com.hmc.zenkai.feature.skilltree.MasteryAwakening.check(sp);
        }
        // El cuerpo del Majin no es una forma que se enciende: sin pelea subiría solo con estar conectado.
        if (trainsBody(sp)) {
            com.hmc.zenkai.feature.race.MajinSatiety.addBodyMastery(sp, ServerConfig.formMasteryPerMinute() / 60.0 * release);
        }
        // Capas independientes: transformado CON kaioken entrena las dos a la vez.
        if (tier.isOn()) {
            // La maestría es general, pero el ESCALÓN decide el ritmo (impide dominar el x20
            // haciendo AFK en x2) y el % de poder lo escala como al de la forma.
            form.addKaiokenMastery(
                    (float) (KAIOKEN_MASTERY_PER_MINUTE / 60.0 * kaiokenGainMul(tier) * release));
        }
    }

    private static boolean trainsBody(ServerPlayer sp) {
        return com.hmc.zenkai.feature.combat.InCombatState.isInCombat(sp) && com.hmc.zenkai.feature.race.MajinSatiety.trainsBody(sp);
    }

    /**
     * Fracción del ritmo de maestría según el % de poder, RELATIVA AL TECHO de Ki Control de cada jugador
     * (50 % + 5 por nivel), en [0, 1]. Relativa y no a secas (decisión del usuario, 2026-12-09): a secas, un
     * personaje nuevo, con techo en el 50 %, dominaría a mitad de ritmo, y Ki Control pasaría a ser un
     * multiplicador de maestría escondido. Por encima del techo (overdrive de Beast o del Legendario Pleno)
     * queda en 1: forzar ya tiene su propio coste y no entrena más. El Arcosiano que se contiene para cargar
     * PP domina más despacio: intercambio aceptado por el usuario, sin excepción por forma.
     */
    public static double releaseFactor(PlayerStatsAttachment att) {
        int ceiling = Math.max(1, SkillEffects.maxPowerPercent(att));
        return Math.max(0.0, Math.min(1.0, att.getPowerPercent() / (double) ceiling));
    }

    /** Los escalones altos duran segundos, así que rinden más por segundo activo; si no,
     *  x20 sería inalcanzable. Raíz y no lineal para que no se dispare (x4 = referencia 1.0). */
    private static double kaiokenGainMul(KaiokenTier tier) {
        return Math.sqrt(tier.drainPctPerSecond() / 2.5);
    }
}