package com.hmc.zenkai.event;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Puertas dobles: abrir o cerrar con clic derecho una puerta mueve también su pareja (misma orientación y altura,
 * bisagra contraria, pegada por el lado de las manijas). Vale para cualquier puerta que se abra a mano (vanilla,
 * Zenkai u otros mods); las de hierro siguen pidiendo redstone.
 * <p>
 * Corre en los dos lados: el cliente mueve la pareja a la vez que predice la clicada (si esperara al servidor, se
 * abría un instante después). El sonido no se duplica: el servidor no se lo manda al propio jugador.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class DoubleDoorHandler {
    private DoubleDoorHandler() {}

    // Última prioridad: si una protección canceló el clic o vetó el uso del bloque, la pareja tampoco se mueve.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getUseBlock() == TriState.FALSE) return;
        Player player = event.getEntity();
        if (player.isSpectator() || skipsBlockUse(player)) return;

        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock door) || !door.type().canOpenByHand()) return;

        Direction facing = state.getValue(DoorBlock.FACING);
        DoorHingeSide hinge = state.getValue(DoorBlock.HINGE);
        BlockPos otherPos = pos.relative(hinge == DoorHingeSide.LEFT ? facing.getClockWise() : facing.getCounterClockWise());
        BlockState other = level.getBlockState(otherPos);
        if (!(other.getBlock() instanceof DoorBlock partner) || !partner.type().canOpenByHand()) return;
        if (other.getValue(DoorBlock.FACING) != facing || other.getValue(DoorBlock.HINGE) == hinge
                || other.getValue(DoorBlock.HALF) != state.getValue(DoorBlock.HALF)) return;

        // La clicada aún no ha cambiado (vanilla la mueve después del evento): la pareja va al estado que tendrá ella.
        partner.setOpen(player, level, other, otherPos, !state.getValue(DoorBlock.OPEN));
    }

    /** Agachado con algo en la mano, vanilla no usa el bloque sino el ítem. */
    private static boolean skipsBlockUse(Player p) {
        return p.isSecondaryUseActive() && !(p.getMainHandItem().doesSneakBypassUse(p.level(), p.blockPosition(), p)
                && p.getOffhandItem().doesSneakBypassUse(p.level(), p.blockPosition(), p));
    }
}
