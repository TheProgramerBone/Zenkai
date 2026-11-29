package com.hmc.zenkai.feature.telemetry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.feature.sense.ScouterStacks;
import com.hmc.zenkai.feature.sense.ScouterUpgrade;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Reparto de los avisos de telemetría (P6.3). Decisiones:
 * - Solo al DUEÑO de la máquina (MachineLock.owner), nunca a la party ni a quien la esté mirando: el fallo de P6.3 es
 *   «avisos de máquinas ajenas». Una máquina sin dueño (colocada antes de la 0.7.0) no avisa a nadie hasta que alguien la
 *   rompa y la recoloque.
 * - Hace falta llevar puesto un scouter que funcione con la mejora de Telemetría. Sin ella la máquina no avisa (la lectura
 *   al mirarla sí funciona con cualquier scouter: es la función básica).
 * - Alcance: sin límite de distancia ni de dimensión, mientras la máquina esté cargada (solo una máquina que hace tick puede
 *   cambiar de estado). El aviso lleva las coordenadas, y la dimensión si no es la del jugador. Es lo que pide P6.3
 *   («nada con el jugador lejos» es fallo): el sentido de avisar es no tener que estar delante.
 * - Tope por jugador: {@link #MAX_PER_WINDOW} avisos cada {@link #WINDOW_TICKS}; lo que pase del tope se cuenta y viaja
 *   como «+N» en el siguiente aviso que sí salga, para que una base entera atascada a la vez no llene la pantalla.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class TelemetryAlerts {
    private TelemetryAlerts() {}

    public static final int MAX_PER_WINDOW = 4;
    public static final int WINDOW_TICKS = 600;

    private static final Map<UUID, Bucket> BUCKETS = new HashMap<>();

    /** ¿Lleva este jugador un scouter funcional con la mejora de Telemetría? */
    public static boolean hasTelemetry(ServerPlayer sp) {
        ItemStack s = ScouterStacks.equipped(sp);
        return !s.isEmpty() && !ScouterStacks.isBroken(s) && ScouterStacks.has(s, ScouterUpgrade.TELEMETRY);
    }

    /** Nombre de la máquina para el aviso y la lectura: el título de su pantalla, o el del bloque. */
    public static Component machineName(BlockEntity be) {
        return be instanceof MenuProvider mp ? mp.getDisplayName() : be.getBlockState().getBlock().getName();
    }

    static <T extends BlockEntity & LockableMachine> void send(ServerLevel level, BlockPos pos, T machine,
                                                               MachineTelemetry.Alert alert) {
        UUID owner = machine.machineLock().owner();
        if (owner == null) return;
        ServerPlayer sp = level.getServer().getPlayerList().getPlayer(owner);
        if (sp == null || !hasTelemetry(sp)) return;
        int extra = BUCKETS.computeIfAbsent(owner, k -> new Bucket()).take(level.getServer().getTickCount());
        if (extra < 0) return;
        PacketDistributor.sendToPlayer(sp, new MachineAlertPacket(alert.ordinal(), machineName(machine), pos,
                level.dimension().location(), extra));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        BUCKETS.remove(e.getEntity().getUUID());
    }

    /**
     * Ventana deslizante de avisos de un jugador. {@link #take} devuelve cuántos se callaron desde el último que salió
     * (0 normalmente), o -1 si este también se calla.
     */
    public static final class Bucket {
        private final ArrayDeque<Long> sent = new ArrayDeque<>();
        private int suppressed;

        public int take(long now) {
            while (!sent.isEmpty() && now - sent.peekFirst() >= WINDOW_TICKS) sent.pollFirst();
            if (sent.size() >= MAX_PER_WINDOW) {
                suppressed++;
                return -1;
            }
            sent.addLast(now);
            int n = suppressed;
            suppressed = 0;
            return n;
        }
    }
}
