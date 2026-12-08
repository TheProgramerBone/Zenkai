package com.hmc.zenkai.feature.capsule;

import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.UUID;

/**
 * Lógica de la cápsula-baúl (0.7.2; diseño §3.8 de pendientes-0.7.0, decisión del usuario 2026-12-07): guarda UN bloque
 * contenedor ENTERO (cofre, barril, shulker, el cajón de otro mod…) con su contenido y lo vuelve a poner donde se pulse.
 * Server-side, en un tick, con el orden de CapsuleCapture: BreakEvent (protecciones), escribir el archivo, vaciar el block
 * entity, quitarlo y poner aire. Si el disco falla no se quita nada.
 *
 * Rechazos: bloques sin inventario (ni capability de ítems ni Container), máquinas de Zenkai (su estado no es solo
 * inventario: dueño, energía, fluido, sesiones), bloques de dos alturas, la lista negra de las cápsulas, irrompibles y
 * cualquier contenedor con una cápsula dentro (CapsuleScan.containsCapsule: también cápsulas-baúl, así nada se anida).
 * Un cofre doble se guarda como cofre SIMPLE: solo la mitad pulsada, la otra se queda.
 */
public final class CapsuleChest {
    private CapsuleChest() {}

    public enum Outcome {
        OK, NOT_CONTAINER, PROHIBITED, PROTECTED, ERROR, MISSING, BLOCKED;

        public String langKey() { return "messages.zenkai.capsule_chest." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static boolean isFull(ItemStack stack) {
        return stack.has(ModDataComponents.CAPSULE_CHEST_CONTENT.get());
    }

    /** Guarda el contenedor de {@code pos} en la cápsula (la cápsula debe ser UNA y estar vacía). */
    public static Outcome capture(ServerLevel level, BlockPos pos, Player actor, ItemStack capsule) {
        BlockState state = level.getBlockState(pos);
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return Outcome.NOT_CONTAINER;
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, be, null);
        if (handler == null && !(be instanceof Container)) return Outcome.NOT_CONTAINER;
        if (be instanceof KiMachineBlockEntity || be instanceof LockableMachine
                || state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                || state.is(ModTags.Blocks.CAPSULE_BLACKLIST_BLOCKS)
                || CapsuleScan.isProhibited(level, pos, state)) {
            return Outcome.PROHIBITED;
        }
        var ev = NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, actor));
        if (ev.isCanceled()) return Outcome.PROTECTED;

        // Cofre doble: se guarda la mitad pulsada como simple (la otra queda simple al quitar esta).
        BlockState stored = state.hasProperty(ChestBlock.TYPE) ? state.setValue(ChestBlock.TYPE, ChestType.SINGLE) : state;
        CompoundTag tag = new CompoundTag();
        tag.put("State", NbtUtils.writeBlockState(stored));
        tag.put("Entity", be.saveWithoutMetadata(level.registryAccess()));
        int items = countItems(handler, be);

        UUID id = UUID.randomUUID();
        if (!CapsuleStorage.write(level.getServer(), id, tag)) return Outcome.ERROR;

        Clearable.tryClear(be);
        level.removeBlockEntity(pos);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        capsule.set(ModDataComponents.CAPSULE_CHEST_CONTENT.get(),
                new CapsuleChestContent(id, BuiltInRegistries.BLOCK.getKey(stored.getBlock()), items));
        level.playSound(null, pos, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 0.5f, 1.6f);
        return Outcome.OK;
    }

    /**
     * Pone lo guardado en {@code at} mirando hacia {@code facing} (si el bloque tiene orientación horizontal) y vacía la
     * cápsula. MISSING = el archivo ya no está (era una copia de otra cápsula ya colocada): la cápsula queda vacía.
     */
    public static Outcome release(ServerLevel level, BlockPos at, Direction facing, Player actor, ItemStack capsule) {
        CapsuleChestContent c = capsule.get(ModDataComponents.CAPSULE_CHEST_CONTENT.get());
        if (c == null) return Outcome.ERROR;
        CompoundTag tag = CapsuleStorage.read(level.getServer(), c.id());
        if (tag == null) {
            capsule.remove(ModDataComponents.CAPSULE_CHEST_CONTENT.get());
            return Outcome.MISSING;
        }
        BlockState state = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), tag.getCompound("State"));
        if (state.isAir()) return Outcome.ERROR;   // bloque de un mod que ya no está: se conserva el archivo
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }
        if (!level.getBlockState(at).canBeReplaced() || !state.canSurvive(level, at)
                || !level.isUnobstructed(state, at, CollisionContext.empty())) {
            return Outcome.BLOCKED;
        }
        BlockSnapshot snap = BlockSnapshot.create(level.dimension(), level, at);
        var ev = NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snap, level.getBlockState(at.below()), actor));
        if (ev.isCanceled()) return Outcome.PROTECTED;

        // Primero se borra el archivo y se vacía la cápsula, DESPUÉS se pone el bloque: si algo fallara a medias se
        // pierde un cofre, nunca se duplica.
        CapsuleStorage.delete(level.getServer(), c.id());
        capsule.remove(ModDataComponents.CAPSULE_CHEST_CONTENT.get());
        level.setBlock(at, state, Block.UPDATE_ALL);
        BlockEntity be = level.getBlockEntity(at);
        if (be != null) {
            be.loadWithComponents(tag.getCompound("Entity"), level.registryAccess());
            be.setChanged();
        }
        level.playSound(null, at, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 0.5f, 1.2f);
        return Outcome.OK;
    }

    private static int countItems(IItemHandler handler, BlockEntity be) {
        // Container primero: en un cofre doble la capability junta las dos mitades y aquí solo se guarda una.
        int n = 0;
        if (be instanceof Container ct) {
            for (int i = 0; i < ct.getContainerSize(); i++) n += ct.getItem(i).getCount();
        } else if (handler != null) {
            for (int i = 0; i < handler.getSlots(); i++) n += handler.getStackInSlot(i).getCount();
        }
        return n;
    }
}
