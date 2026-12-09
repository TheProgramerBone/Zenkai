package com.hmc.zenkai.client.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.fx.CinematicCamera;
import com.hmc.zenkai.client.fx.DiveComboCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * Agarre + picado en 1.ª persona: el rival va por delante de los brazos, a la altura del pecho y a un bloque, así que su
 * cuerpo llenaba la pantalla. Mientras se le lleva y la cámara sigue en los ojos NO se dibuja el rival más cercano a menos
 * de 3 bloques. En cuanto el plano de perfil ({@link DiveComboCamera}) toma el mando (peso &gt; 0,6) vuelve a verse, y al
 * impactar también. Es solo cosa de la vista local: el rival sigue ahí para todo lo demás.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class DiveCarryView {
    private DiveCarryView() {}

    @SubscribeEvent
    public static void onRender(RenderLivingEvent.Pre<?, ?> e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.getEntity() == mc.player || !mc.options.getCameraType().isFirstPerson()) return;
        if (!DiveComboCamera.localCarrying()) return;
        if (CinematicCamera.weight() > 0.6f) return;
        LivingEntity le = e.getEntity();
        if (le.distanceToSqr(mc.player) < 9.0) e.setCanceled(true);
    }
}
