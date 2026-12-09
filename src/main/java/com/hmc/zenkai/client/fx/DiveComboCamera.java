package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.action.ActionState;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Plano de perfil del combo agarre + picado (solo para quien lo hace). Mismas ideas que la cámara del choque de haces de otros
 * mods de Dragon Ball: plano lateral cuya distancia crece con la velocidad (aquí la de la caída, allí la separación de los
 * contendientes) y un temblor que crece con lo decisivo del momento (aquí, con la caída). Se apoya en {@link CinematicCamera}
 * (colisión contra bloques, fundidos, cuerpo visible aunque se esté en 1.ª persona) y se corta solo al impactar.
 *
 * <p>El CONTROL no se quita: el ratón sigue girando al jugador y el rumbo del picado sigue a su mirada, aunque la cámara ya no
 * muestre esa mirada. Es un combo raro y de un par de segundos; para los golpes frecuentes valdría la regla de no marear
 * (efectos en el mundo, no en la pantalla). El temblor es pequeño y de tope fijo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class DiveComboCamera {
    private DiveComboCamera() {}

    private static final double DIST_BASE = 5.2;
    private static final double DIST_PER_SPEED = 1.1;
    private static final double DIST_MAX = 9.0;
    private static final double HEIGHT = 0.9;
    private static final double SHAKE_MAX = 0.12;

    /** ¿El jugador local lleva a un rival en un picado? */
    public static boolean localCarrying() {
        ActionState a = ActionStateClient.local();
        return a.type() == ActionType.PHYSICAL && a.payload() == PhysicalTechnique.DIVE.ordinal()
                && a.visual() == ActionState.VISUAL_DIVE_CARRY;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        boolean carry = mc.player != null && ClientConfig.comboCamera() && localCarrying();
        // El estado sale de la cámara (¿el plano en curso es mío?), no de un booleano propio: si una técnica firma, de mayor
        // prioridad, toma el mando, el combo no se queda creyendo que sigue; y si esta termina con el agarre aún puesto, el combo
        // lo retoma solo. `play` rechaza el intento mientras mande una fuente superior.
        boolean mine = CinematicCamera.isOwnedBy(CinematicCamera.Source.COMBO);
        if (carry && !mine) {
            CinematicCamera.play(CinematicCamera.Source.COMBO, DiveComboCamera::sample, 0.35);
        } else if (!carry && mine) {
            CinematicCamera.release(CinematicCamera.Source.COMBO, 0.5);
        }
    }

    private static CinematicCamera.Frame sample(double t, float partialTick) {
        Player p = Minecraft.getInstance().player;
        if (p == null) return null;
        Vec3 center = p.getPosition(partialTick).add(0, 1.0, 0);
        double yaw = Math.toRadians(p.getYRot());
        Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        double speed = p.getDeltaMovement().length();
        double dist = Math.min(DIST_MAX, DIST_BASE + speed * DIST_PER_SPEED);
        // Temblor solo en la caída (la subida va a < 1,3 bloques/tick): crece con la velocidad hasta un tope fijo.
        double shake = SHAKE_MAX * Mth.clamp((speed - 1.0) / 1.4, 0.0, 1.0);
        double tt = t * 40.0;
        Vec3 cam = center.add(right.scale(dist)).add(0, HEIGHT, 0)
                .add(right.scale(Math.sin(tt * 1.7) * shake)).add(0, Math.cos(tt * 2.3) * shake * 0.6, 0);
        return new CinematicCamera.Frame(cam, center);
    }
}
