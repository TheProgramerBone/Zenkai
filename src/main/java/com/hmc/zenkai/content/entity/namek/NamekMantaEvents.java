package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;

/** En el aire o buceando, agacharse una vez no tira de la manta. Solo decide el servidor. */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class NamekMantaEvents {
    private NamekMantaEvents() {}

    /** Hasta dónde se le acerca la experiencia a quien la mató. */
    private static final double XP_REACH = 64;

    /**
     * La manta se mata volando y los orbes caían al mar o al vacío: aparecen junto a quien la mató. En la prioridad más baja
     * para no pisar a quien ya se la quedó (la torreta que recoge).
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExperience(LivingExperienceDropEvent e) {
        Player killer = e.getAttackingPlayer();
        if (!(e.getEntity() instanceof NamekMantaEntity manta) || !(manta.level() instanceof ServerLevel level)
                || killer == null || killer.level() != level || killer.distanceToSqr(manta) > XP_REACH * XP_REACH) return;
        ExperienceOrb.award(level, killer.position(), e.getDroppedExperience());
        e.setCanceled(true);
    }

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
