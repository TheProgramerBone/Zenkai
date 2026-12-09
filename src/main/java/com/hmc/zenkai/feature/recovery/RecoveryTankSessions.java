package com.hmc.zenkai.feature.recovery;

import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Qué jugadores están ahora dentro de un tanque de recuperación, en servidor (0.7.2). Registro PROPIO y no el de la cámara
 * de contención (KiChamberSessions): aquel además corta la regeneración de ki, justo lo contrario de lo que quiere un tanque
 * que cura. Lo escribe solo el block entity (al entrar y al salir) y lo leen ServerActionContext (dentro no se pelea ni se
 * lanzan técnicas) y el propio tanque (nadie entra en dos máquinas a la vez). No se guarda en disco.
 *
 * Además fuerza que el clic derecho AGACHADO llegue al bloque aunque se lleve un ítem en la mano (vanilla lo desvía al
 * ítem): agachado + clic derecho es cómo se abre la pantalla. Y cierra la sesión al desconectarse.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = com.hmc.zenkai.Zenkai.MOD_ID)
public final class RecoveryTankSessions {
    private RecoveryTankSessions() {}

    private static final Map<UUID, RecoveryTankBlockEntity> INSIDE = new ConcurrentHashMap<>();

    public static void enter(Player p, RecoveryTankBlockEntity tank) { INSIDE.put(p.getUUID(), tank); }
    public static void leave(UUID id) { INSIDE.remove(id); }

    public static boolean isInside(Player p) { return INSIDE.containsKey(p.getUUID()); }

    @net.neoforged.bus.api.SubscribeEvent
    public static void onRightClickBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        if (e.getEntity().isShiftKeyDown()
                && e.getLevel().getBlockState(e.getPos()).is(com.hmc.zenkai.registry.ModBlocks.RECOVERY_TANK.get())) {
            e.setUseBlock(net.neoforged.neoforge.common.util.TriState.TRUE);
            e.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
        }
    }

    /** Se desconecta dentro: se le suelta AQUÍ, con el jugador aún cargado, para que no vuelva sujeto. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
        RecoveryTankBlockEntity tank = INSIDE.remove(e.getEntity().getUUID());
        if (tank != null) tank.endSession(e.getEntity().getUUID());
    }
}
