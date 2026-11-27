package com.hmc.zenkai.feature.flight;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;

/**
 * Hitbox de vuelo SEGÚN LA INCLINACIÓN (P2.3 del plan de auditorías, 2026-11-26). Sustituye a la caja fija de «boost»
 * (0,6 × 0,6 en cuanto se pulsaba Control) por una que sigue al cuerpo: erguido en HOVER (1,8), tumbado del todo
 * volando en horizontal a crucero (0,6), y en medio según el acelerador y lo que se mire hacia arriba o abajo (volar en
 * vertical es ir de pie, aunque vayas a toda velocidad).
 *
 * SOLO CRECE SI CABE: al frenar dentro de un túnel de 1 × 1 la caja se queda pequeña hasta salir, en vez de meterse en el
 * techo (asfixia) o atascarse. La altura de ojos va con la caja (withEyeHeight) y la cámara de vanilla ya la suaviza
 * (Camera.tick acerca eyeHeight a la mitad por tick), así que no salta en 1ª persona.
 *
 * Se calcula IGUAL en los dos lados: el servidor con el acelerador que llega por FlyThrustPacket y el cliente local con
 * el de FlightMotor. Se cuantiza a pasos de 0,2 para no recalcular dimensiones cada tick por un decimal.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class FlightHitbox {
    private FlightHitbox() {}

    public static final float STANDING = 1.8f;
    public static final float PRONE = 0.6f;
    private static final float WIDTH = 0.6f;
    /** Acelerador desde el que el cuerpo empieza a tumbarse y tramo hasta ir tumbado del todo. */
    private static final double LEAN_FROM = 0.1, LEAN_SPAN = 0.3;

    /** Alto que pide la pose de vuelo actual (sin mirar si cabe). */
    public static float targetHeight(Player p, double throttle) {
        if (!p.getAbilities().flying || p.isSpectator()) return STANDING;
        double lean = Mth.clamp((throttle - LEAN_FROM) / LEAN_SPAN, 0.0, 1.0);
        double level = Math.abs(Math.cos(Math.toRadians(p.getXRot())));   // mirar al horizonte = tumbado
        double h = STANDING - (STANDING - PRONE) * lean * level;
        return ofFifths((int) Math.round(h * 5.0));
    }

    /** Alto en quintos de bloque ({@code n/5f}): da EXACTAMENTE 1,8f y 0,6f. Multiplicar por un paso de 0,2f acumulaba
     *  error (1,8000001 ≠ 1,8) y el alto «de pie» no se reconocía. */
    private static float ofFifths(int n) {
        return Math.max(3, Math.min(9, n)) / 5f;
    }

    /** Aplica el alto (llamar una vez por tick y lado). Crece solo si la caja nueva no choca con bloques. */
    public static void tick(Player p, double throttle) {
        var flags = PlayerStatsAttachment.get(p).flags();
        float cur = flags.getAppliedFlyHeight();
        int want = Math.round(targetHeight(p, throttle) * 5f);
        int have = Math.round(cur * 5f);
        while (want > have && !fits(p, ofFifths(want))) want--;
        if (want != have) {
            flags.setAppliedFlyHeight(ofFifths(want));
            p.refreshDimensions();
        }
    }

    private static boolean fits(Player p, float height) {
        double hw = WIDTH / 2.0;
        AABB box = new AABB(p.getX() - hw, p.getY(), p.getZ() - hw, p.getX() + hw, p.getY() + height, p.getZ() + hw);
        return p.level().noCollision(p, box.deflate(1.0e-7));
    }

    @SubscribeEvent
    public static void onSize(EntityEvent.Size e) {
        if (!(e.getEntity() instanceof Player p)) return;
        // En el constructor el attachment aún trae el valor por defecto (STANDING): no se toca nada.
        float h = PlayerStatsAttachment.get(p).flags().getAppliedFlyHeight();
        if (h < STANDING - 1.0e-3f) {
            e.setNewSize(EntityDimensions.scalable(WIDTH, h).withEyeHeight(h * 0.85f));
        }
    }
}
