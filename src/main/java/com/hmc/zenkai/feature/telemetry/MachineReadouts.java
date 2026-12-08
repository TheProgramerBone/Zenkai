package com.hmc.zenkai.feature.telemetry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.KiContainmentChamberBlock;
import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.content.blockentity.MachineLock;
import com.hmc.zenkai.feature.sense.ScouterStacks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lectura de una máquina al mirarla con el scouter (P6.3, «como las gafas de Create»). Decisiones:
 * - Basta un scouter que funcione, sin mejora: leer máquinas es la función básica del aparato como leer el PL. La mejora de
 *   Telemetría añade los AVISOS a distancia (TelemetryAlerts).
 * - Solo bloques de Zenkai (el tipo del block entity es del mod): las capabilities de otros mods con lado null no siempre
 *   están pensadas para leerse así, y Jade ya cubre esos.
 * - Energía y fluido salen de las capabilities normales con lado null, la vista completa (en cables y tanques, la de la
 *   red o el grupo). Así los tanques y los cables también se leen, aunque no tengan dueño.
 * - El candado manda: si el dueño cerró la máquina a este jugador, la lectura enseña el nombre y el dueño, nada más.
 *   Un OP lo ve como al abrirla (MachineLock.canAccess con su atajo).
 * - Alcance: el de interacción con bloques más 2 (la mira del cliente usa el de interacción); tope de una petición cada
 *   {@link #MIN_TICKS_BETWEEN} ticks por jugador, porque el cliente las manda solo mientras mira.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MachineReadouts {
    private MachineReadouts() {}

    public static final int MIN_TICKS_BETWEEN = 3;
    private static final Map<UUID, Integer> LAST_REQUEST = new HashMap<>();

    static void handleRequest(ServerPlayer sp, BlockPos pos) {
        if (!ScouterStacks.hasWorking(sp)) return;
        int now = sp.server.getTickCount();
        Integer last = LAST_REQUEST.get(sp.getUUID());
        if (last != null && now - last < MIN_TICKS_BETWEEN && now >= last) return;
        LAST_REQUEST.put(sp.getUUID(), now);

        Level level = sp.level();
        if (!level.isLoaded(pos)) return;
        double reach = sp.blockInteractionRange() + 2.0;
        if (sp.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > reach * reach) return;
        MachineReadoutPacket r = build(sp, level, pos);
        if (r != null) PacketDistributor.sendToPlayer(sp, r);
    }

    /** Block entity que manda en esta posición: la mitad de arriba de una máquina de dos alturas lee la de abajo. */
    @Nullable
    public static BlockEntity source(Level level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        BlockPos at = st.getBlock() instanceof com.hmc.zenkai.content.block.TwoTallMachineBlock
                ? com.hmc.zenkai.content.block.TwoTallMachineBlock.lowerPos(st, pos) : pos;
        BlockEntity be = level.getBlockEntity(at);
        if (be == null) return null;
        ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
        return id != null && Zenkai.MOD_ID.equals(id.getNamespace()) ? be : null;
    }

    /** La lectura para este jugador, o null si el bloque no es de los que se leen. Pública para los gametests. */
    @Nullable
    public static MachineReadoutPacket build(ServerPlayer sp, Level level, BlockPos pos) {
        BlockEntity be = source(level, pos);
        if (be == null) return null;
        Component title = TelemetryAlerts.machineName(be);

        String owner = "";
        int lockMode = -1;
        boolean locked = false;
        LockableMachine m = be instanceof LockableMachine lm ? lm : null;
        if (m != null) {
            MachineLock lock = m.machineLock();
            if (lock.hasOwner()) {
                owner = lock.ownerName();
                lockMode = lock.mode().ordinal();
            }
            locked = !lock.canAccess(sp);
        }
        if (locked) {
            return new MachineReadoutPacket(pos, title, owner, lockMode, true, 0, -1, List.of(), List.of(), -1, -1f,
                    List.of());
        }

        long energy = 0, cap = -1;
        IEnergyStorage e = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, null);
        if (e != null) {
            energy = e.getEnergyStored();
            cap = e.getMaxEnergyStored();
        }

        List<FluidStack> fluids = new ArrayList<>();
        List<Integer> caps = new ArrayList<>();
        IFluidHandler f = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null);
        if (f != null) {
            for (int i = 0; i < f.getTanks() && fluids.size() < MachineReadoutPacket.MAX_FLUIDS; i++) {
                fluids.add(f.getFluidInTank(i).copy());
                caps.add(f.getTankCapacity(i));
            }
        }

        int status = -1;
        float progress = -1f;
        List<Component> extras = new ArrayList<>();
        if (m != null) {
            status = m.telemetryStatus().ordinal();
            progress = m.telemetryProgress();
            m.telemetryExtras(extras);
        }
        if (cap < 0 && fluids.isEmpty() && m == null) return null;   // bloque del mod sin nada que leer (marcadores…)
        return new MachineReadoutPacket(pos, title, owner, lockMode, false, energy, cap, fluids, caps, status, progress,
                extras);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        LAST_REQUEST.remove(e.getEntity().getUUID());
    }
}
