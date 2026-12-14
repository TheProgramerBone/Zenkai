package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Refinador de Ki (0.7.2 §3.8). La cara de ARRIBA es la escotilla de siembra y se ve en el propio bloque: brilla con el
 * color del ki que guarda ({@link #HATCH}), así se sabe de un vistazo si la máquina tiene su llave.
 */
public class KiRefinerBlock extends KiMachineBlock<KiRefinerBlockEntity> {

    /** Lo que enseña la escotilla. */
    public enum Hatch implements StringRepresentable {
        EMPTY, DIVINE, LEGENDARY;

        public static Hatch of(@Nullable KiEnergyType t) {
            return t == KiEnergyType.DIVINE ? DIVINE : t == KiEnergyType.LEGENDARY ? LEGENDARY : EMPTY;
        }

        @Override public @NotNull String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public static final EnumProperty<Hatch> HATCH = EnumProperty.create("seed", Hatch.class);
    public static final MapCodec<KiRefinerBlock> CODEC = simpleCodec(KiRefinerBlock::new);

    public KiRefinerBlock(Properties props) {
        super(props, KiRefinerBlockEntity.class, ModBlockEntities.KI_REFINER);
    }

    @Override protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(HATCH);
    }

    @Override
    protected KiRefinerBlockEntity create(BlockPos pos, BlockState state) { return new KiRefinerBlockEntity(pos, state); }

    @Override
    public com.hmc.zenkai.feature.machinesound.MachineSounds soundKind() { return com.hmc.zenkai.feature.machinesound.MachineSounds.REFINER; }

    @Override
    protected BlockEntityTicker<KiRefinerBlockEntity> serverTicker() { return KiRefinerBlockEntity::serverTick; }
}
