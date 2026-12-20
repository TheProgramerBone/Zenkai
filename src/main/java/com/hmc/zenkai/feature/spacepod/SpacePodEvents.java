package com.hmc.zenkai.feature.spacepod;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;

@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class SpacePodEvents {
    private SpacePodEvents() {}

    /**
     * Agacharse no saca al piloto mientras la nave sube o cae sola: se quedaría a decenas de bloques de altura.
     * Solo se frena ese gesto; morir, desconectarse o un teletransporte siguen bajando como siempre.
     */
    @SubscribeEvent
    public static void onDismount(EntityMountEvent e) {
        if (e.isDismounting() && !e.getLevel().isClientSide()
                && e.getEntityBeingMounted() instanceof SpacePodEntity pod && pod.isFlying()
                && e.getEntityMounting() instanceof Player p && p.isAlive() && p.isShiftKeyDown()) {
            e.setCanceled(true);
        }
    }
}
