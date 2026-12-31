package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;

/** En el aire o buceando, agacharse una vez no tira de la manta. Solo decide el servidor. */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class NamekMantaEvents {
    private NamekMantaEvents() {}

    @SubscribeEvent
    public static void onDismount(EntityMountEvent e) {
        if (e.isDismounting() && !e.getLevel().isClientSide()
                && e.getEntityBeingMounted() instanceof NamekMantaEntity manta && manta.isAlive()
                && e.getEntityMounting() instanceof Player p && p.isAlive() && p.isShiftKeyDown()
                && !manta.allowDismount(p)) {
            e.setCanceled(true);
        }
    }
}
