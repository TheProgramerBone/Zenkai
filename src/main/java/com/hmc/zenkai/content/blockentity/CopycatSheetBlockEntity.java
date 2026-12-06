package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Lámina imitadora ({@link com.hmc.zenkai.content.block.CopycatSheetBlock}): guarda el bloque copiado. Sin él
 * (null) la lámina enseña su plantilla. El estado viaja al cliente en el paquete de actualización y entra en el
 * modelo por {@link #COPIED} ({@code client/model/CopycatSheetModel}).
 */
public class CopycatSheetBlockEntity extends BlockEntity {

    /** Bloque copiado, para el modelo. */
    public static final ModelProperty<BlockState> COPIED = new ModelProperty<>();

    private @Nullable BlockState copied;

    public CopycatSheetBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COPYCAT_SHEET.get(), pos, state);
    }

    public @Nullable BlockState copied() {
        return copied;
    }

    /** Cambia el bloque copiado (null = plantilla) y lo manda a los clientes. Solo servidor. */
    public void setCopied(@Nullable BlockState state) {
        copied = state;
        setChanged();
        updateLight();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        requestModelDataUpdate();   // no hace nada en el servidor
        updateLight();
    }

    /**
     * Luz del bloque copiado en el {@code AuxiliaryLightManager} de NeoForge (lo lee
     * {@code CopycatSheetBlock#getLightEmission}), en los dos lados, como {@code CopycatBlockEntity} de Create. El gestor
     * se guarda con el chunk y se borra solo al quitar el block entity.
     */
    private void updateLight() {
        if (level == null) return;
        var aux = level.getAuxLightManager(worldPosition);
        if (aux == null) return;
        int light = copied == null ? 0 : Math.min(15, copied.getLightEmission(level, worldPosition));
        if (aux.getLightAt(worldPosition) == light) return;
        aux.setLightAt(worldPosition, light);
        level.getLightEngine().checkBlock(worldPosition);
    }

    @Override
    public @NotNull ModelData getModelData() {
        return copied == null ? ModelData.EMPTY : ModelData.builder().with(COPIED, copied).build();
    }

    @Override
    public @NotNull CompoundTag getUpdateTag(@NotNull HolderLookup.Provider reg) {
        CompoundTag tag = saveWithoutMetadata(reg);
        // Nunca vacío: el cliente (BlockEntity#onDataPacket y la carga del chunk) IGNORA un tag vacío, y una lámina
        // limpiada no escribe «Copied». Sin esta marca el cliente se quedaba con la copia vieja y parecía que ni la
        // llave ni Shift + clic la limpiaban (lo vio el usuario el 2026-12-05).
        tag.putBoolean("Sync", true);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, @NotNull HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (copied != null) tag.put("Copied", NbtUtils.writeBlockState(copied));
    }

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, @NotNull HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        BlockState before = copied;
        copied = tag.contains("Copied")
                ? NbtUtils.readBlockState(reg.lookupOrThrow(Registries.BLOCK), tag.getCompound("Copied"))
                : null;
        // NbtUtils devuelve aire si el bloque ya no existe (mod quitado): la lámina vuelve a su plantilla.
        if (copied != null && copied.isAir()) copied = null;
        // En el cliente llega aquí desde el paquete de actualización: requestModelDataUpdate() solo refresca el
        // dato, hay que pedir además que se vuelva a dibujar el trozo de mapa (misma trampa que los cables).
        requestModelDataUpdate();
        updateLight();
        if (level != null && level.isClientSide && before != copied) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }
}
