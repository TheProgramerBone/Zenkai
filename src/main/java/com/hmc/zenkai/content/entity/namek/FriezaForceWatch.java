package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.item.ZenkaiArmorItem;
import com.hmc.zenkai.feature.armor.ArmorSets;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * A quién atacan los hombres de Freezer. Como los piglins: el miembro del ejército anda y saquea a gusto; quien solo lleva
 * la pechera pasa por uno de ellos hasta que abre o rompe un cofre delante de la tropa; al resto lo atacan nada más verlo.
 * El enfado dura {@link #ANGER_TICKS} y se guarda en el jugador (sobrevive a relogear, se pierde al morir).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class FriezaForceWatch {

    /** Diez minutos. */
    public static final int ANGER_TICKS = 12000;
    /** A cuánto se entera la tropa de que le tocan un cofre. */
    private static final double WITNESS = 24.0;
    private static final String WANTED = "zenkai_frieza_wanted";

    private FriezaForceWatch() {}

    public static boolean isIntruder(Player p) {
        if (PlayerStatsAttachment.get(p).isFriezaForce()) return false;
        return !isDisguised(p) || isWanted(p);
    }

    public static boolean isDisguised(Player p) {
        return p.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ZenkaiArmorItem armor
                && armor.set().equals(ArmorSets.FRIEZA_FORCE_ARMOR.id());
    }

    public static boolean isWanted(Player p) {
        return p.getPersistentData().getLong(WANTED) > p.level().getGameTime();
    }

    /** Alguien toca un contenedor: si no es de los suyos y hay tropa cerca, se la echa encima. */
    public static void onLoot(ServerPlayer sp, BlockPos pos) {
        if (sp.isCreative() || sp.isSpectator() || PlayerStatsAttachment.get(sp).isFriezaForce()) return;
        Level level = sp.level();
        if (!(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity)) return;
        var witnesses = level.getEntitiesOfClass(FriezaForceEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(WITNESS),
                s -> s.isAlive() && !s.isEscort());
        if (witnesses.isEmpty()) return;
        sp.getPersistentData().putLong(WANTED, level.getGameTime() + ANGER_TICKS);
        witnesses.forEach(s -> s.setTarget(sp));
    }

    // Prioridad mínima: un clic que otro sistema canceló (candado, barrera) no llega y no cuenta como saqueo.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onOpen(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        // Agachado con algo en la mano no abre: coloca o usa el objeto.
        if (sp.isShiftKeyDown() && !(sp.getMainHandItem().isEmpty() && sp.getOffhandItem().isEmpty())) return;
        onLoot(sp, e.getPos());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (e.getPlayer() instanceof ServerPlayer sp) onLoot(sp, e.getPos());
    }
}
