package com.hmc.zenkai.feature.machinestate;

import com.hmc.zenkai.compat.create.KiMotorControl;
import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.content.blockentity.MachineLock;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Una máquina rota CONSERVA su estado (pedido del usuario, 2026-12-08): ranuras, mejoras, lente, FE, fluido y ajustes
 * viajan dentro de su ítem ({@code BLOCK_ENTITY_DATA}, que vanilla vuelve a cargar al colocarlo).
 *
 * <b>Contra duplicados y pérdidas.</b> El contenido sale por UN solo camino: o dentro del ítem o suelto. Quien va a
 * soltar el ítem marca el block entity ({@link #keep}) y el {@code onRemove} de cada máquina pregunta {@link #kept} antes
 * de soltar cosas. La marca solo vale en el mismo tick: sin ítem de por medio (setblock, mods que quitan sin soltar,
 * explosión que no deja drop) el contenido sale suelto como siempre. Romper como jugador quita el bloque ANTES de
 * calcular los drops, así que ahí la marca la pone {@code MachineStateEvents} al aceptarse la rotura.
 *
 * <b>Lo que NO viaja</b> ({@link #strip}): el dueño (lo es quien la coloca; el modo del candado sí), el poder de ki leído
 * del dueño de una torreta (si no, regalarla regalaba su daño), el id de registro de la baliza, los puertos y el
 * encendido de la cámara de gravedad y, del Motor de Ki, lo cinético de Create.
 */
public final class MachineState {
    private MachineState() {}

    private static final Map<BlockEntity, Long> KEPT = new WeakHashMap<>();
    private static final Set<String> DROPPED = Set.of("LastTab", "OwnerPower", "Shots", "BeaconId", "Ports", "Enabled");
    private static final Set<String> MOTOR_KEYS = Set.of("Mode", "SpeedStep", "Reversed", "Energy", "FeCarry", "Battery",
            "Tank", "EnergyModes", "FluidModes");

    public static boolean isMachine(@Nullable BlockEntity be) {
        return be instanceof LockableMachine || be instanceof KiMotorControl;
    }

    /** Este tick, el contenido de la máquina sale dentro de su ítem: que {@code onRemove} no lo suelte. */
    public static void keep(BlockEntity be) {
        Level level = be.getLevel();
        if (level != null && !level.isClientSide) KEPT.put(be, level.getGameTime());
    }

    public static boolean kept(BlockEntity be) {
        Level level = be.getLevel();
        Long at = KEPT.get(be);
        return level != null && at != null && at == level.getGameTime();
    }

    /** El estado que merece viajar, o null si está como recién fabricada (así su ítem sigue apilando). */
    @Nullable
    public static CompoundTag stateOf(BlockEntity be) {
        Level level = be.getLevel();
        if (level == null || !isMachine(be)) return null;
        // Piezas de las cámaras multibloque (contención y recuperación): solo viajan con estado si guardan fluido o FE.
        // Una pieza de cámara formada cede su parte a otra al romperse (ChamberFormation#pieceRemoved), así que su ítem
        // sale limpio y apila; el contenido acaba en el de la última pieza (pedido del usuario 2026-12-10).
        if (be instanceof com.hmc.zenkai.feature.chamber.ChamberPiece piece && !piece.chamberHoldsContent()
                && !(be instanceof com.hmc.zenkai.feature.sideconfig.PortMachine pm && !pm.ownPorts().isDefault())) return null;
        CompoundTag tag = strip(be, be.saveCustomOnly(level.registryAccess()));
        BlockEntity fresh = be.getType().create(be.getBlockPos(), be.getBlockState());
        if (fresh == null) return null;
        return tag.equals(strip(fresh, fresh.saveCustomOnly(level.registryAccess()))) ? null : tag;
    }

    private static CompoundTag strip(BlockEntity be, CompoundTag tag) {
        if (be instanceof KiMotorControl) {
            tag.getAllKeys().removeIf(k -> !MOTOR_KEYS.contains(k));
            return tag;
        }
        DROPPED.forEach(tag::remove);
        tag.remove("Owner");   // el banco de scouter guarda además a quién pertenece el trabajo en curso
        if (tag.contains(MachineLock.TAG)) {
            CompoundTag lock = tag.getCompound(MachineLock.TAG);
            lock.remove("Owner");
            lock.remove("OwnerName");
            if (lock.getInt("Mode") == 0) tag.remove(MachineLock.TAG);
        }
        return tag;
    }

    /** El ítem de esta máquina con su estado dentro; vacío si no hay nada que guardar. */
    public static ItemStack itemWithState(Block block, BlockEntity be) {
        CompoundTag state = stateOf(be);
        if (state == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(block);
        write(stack, be, state);
        return stack;
    }

    private static void write(ItemStack stack, BlockEntity be, CompoundTag state) {
        BlockItem.setBlockEntityData(stack, be.getType(), state);
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
    }

    /** Pone el estado en el ítem propio de entre los drops de la máquina y la marca como conservada. */
    public static List<ItemStack> stamp(Block block, List<ItemStack> drops, @Nullable BlockEntity be) {
        if (be == null || !isMachine(be)) return drops;
        for (ItemStack stack : drops) {
            if (!stack.is(block.asItem())) continue;
            CompoundTag state = stateOf(be);
            if (state != null) {
                write(stack, be, state);
                keep(be);
            }
            break;
        }
        return drops;
    }
}
