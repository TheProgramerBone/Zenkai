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
 *
 * Cofre doble (§3.8, decisión del usuario 2026-12-08): se lleva el cofre ENTERO. Las dos mitades van al MISMO archivo
 * (la pulsada en «State»/«Entity» y la otra en «Partner»), así que partir o juntar no puede duplicar nada: solo hay un
 * archivo y se borra antes de colocar. Las comprobaciones (protección, prohibidos, lista negra) se hacen en las dos
 * mitades ANTES de tocar ninguna. Al soltar, la pareja va al lado que le toca según la orientación nueva
 * ({@link ChestBlock#getConnectedDirection}) y hacen falta los dos huecos libres.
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
        BlockPos partnerPos = partnerOf(level, pos, state);
        BlockState partnerState = partnerPos == null ? null : level.getBlockState(partnerPos);
        BlockEntity partnerBe = partnerPos == null ? null : level.getBlockEntity(partnerPos);
        if (partnerPos != null && (partnerBe == null || partnerState.is(ModTags.Blocks.CAPSULE_BLACKLIST_BLOCKS)
                || CapsuleScan.isProhibited(level, partnerPos, partnerState))) {
            return Outcome.PROHIBITED;
        }
        var ev = NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, actor));
        if (ev.isCanceled()) return Outcome.PROTECTED;
        if (partnerPos != null && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, partnerPos, partnerState, actor)).isCanceled()) {
            return Outcome.PROTECTED;
        }

        CompoundTag tag = new CompoundTag();
        tag.put("State", NbtUtils.writeBlockState(partnerPos != null ? state : single(state)));
        tag.put("Entity", be.saveWithoutMetadata(level.registryAccess()));
        int items = countItems(handler, be);
        if (partnerPos != null) {
            CompoundTag partner = new CompoundTag();
            partner.put("State", NbtUtils.writeBlockState(partnerState));
            partner.put("Entity", partnerBe.saveWithoutMetadata(level.registryAccess()));
            tag.put("Partner", partner);
            items += countItems(null, partnerBe);
        }
        BlockState stored = state;

        UUID id = UUID.randomUUID();
        if (!CapsuleStorage.write(level.getServer(), id, tag)) return Outcome.ERROR;

        Clearable.tryClear(be);
        level.removeBlockEntity(pos);
        if (partnerPos != null) {
            Clearable.tryClear(partnerBe);
            level.removeBlockEntity(partnerPos);
            level.setBlock(partnerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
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
        // Pareja del cofre doble: mismo giro, al lado que le toca según la orientación nueva.
        CompoundTag partnerTag = tag.contains("Partner") ? tag.getCompound("Partner") : null;
        BlockState partnerState = null;
        BlockPos partnerAt = null;
        if (partnerTag != null && state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            partnerState = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), partnerTag.getCompound("State"));
            if (partnerState.isAir()) return Outcome.ERROR;
            if (partnerState.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                partnerState = partnerState.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
            }
            partnerAt = at.relative(ChestBlock.getConnectedDirection(state));
        }
        if (!fits(level, at, state) || (partnerAt != null && !fits(level, partnerAt, partnerState))) {
            return Outcome.BLOCKED;
        }
        if (placeDenied(level, at, actor) || (partnerAt != null && placeDenied(level, partnerAt, actor))) {
            return Outcome.PROTECTED;
        }

        // Primero se borra el archivo y se vacía la cápsula, DESPUÉS se ponen los bloques: si algo fallara a medias se
        // pierde un cofre, nunca se duplica.
        CapsuleStorage.delete(level.getServer(), c.id());
        capsule.remove(ModDataComponents.CAPSULE_CHEST_CONTENT.get());
        if (partnerAt != null) {
            // La primera mitad sin repasar formas: si no, al no tener aún pareja, updateShape la volvería simple.
            level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            level.setBlock(partnerAt, partnerState, Block.UPDATE_ALL);
            level.blockUpdated(at, state.getBlock());
            load(level, partnerAt, partnerTag.getCompound("Entity"));
        } else {
            level.setBlock(at, state, Block.UPDATE_ALL);
        }
        load(level, at, tag.getCompound("Entity"));
        level.playSound(null, at, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 0.5f, 1.2f);
        return Outcome.OK;
    }

    /** La otra mitad de un cofre doble que sigue unida a esta (mismo bloque, tipo opuesto y misma orientación), o null. */
    private static BlockPos partnerOf(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(ChestBlock.TYPE) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE
                || !state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return null;
        }
        BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
        BlockState o = level.getBlockState(other);
        if (!o.is(state.getBlock()) || !o.hasProperty(ChestBlock.TYPE)
                || o.getValue(ChestBlock.TYPE) != state.getValue(ChestBlock.TYPE).getOpposite()
                || o.getValue(BlockStateProperties.HORIZONTAL_FACING) != state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
            return null;
        }
        return other;
    }

    private static BlockState single(BlockState state) {
        return state.hasProperty(ChestBlock.TYPE) ? state.setValue(ChestBlock.TYPE, ChestType.SINGLE) : state;
    }

    private static boolean fits(ServerLevel level, BlockPos at, BlockState state) {
        return level.getBlockState(at).canBeReplaced() && state.canSurvive(level, at)
                && level.isUnobstructed(state, at, CollisionContext.empty());
    }

    private static boolean placeDenied(ServerLevel level, BlockPos at, Player actor) {
        BlockSnapshot snap = BlockSnapshot.create(level.dimension(), level, at);
        return NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snap, level.getBlockState(at.below()), actor)).isCanceled();
    }

    private static void load(ServerLevel level, BlockPos at, CompoundTag entity) {
        BlockEntity be = level.getBlockEntity(at);
        if (be != null) {
            be.loadWithComponents(entity, level.registryAccess());
            be.setChanged();
        }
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
