package com.hmc.zenkai.worldgen.structure;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/** El aire de la plantilla por debajo de {@code seaLevel} no se escribe: dejaría huecos secos dentro del mar. */
final class KeepWaterProcessor extends StructureProcessor {

    private final int seaLevel;

    KeepWaterProcessor(int seaLevel) {
        this.seaLevel = seaLevel;
    }

    @Override
    public StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureBlockInfo original,
                                           StructureBlockInfo current, StructurePlaceSettings settings) {
        return current.state().isAir() && current.pos().getY() < seaLevel ? null : current;
    }

    /** Como {@link SoftAirProcessor}: solo vive en ajustes que no se serializan. */
    @Override
    protected StructureProcessorType<?> getType() {
        return StructureProcessorType.NOP;
    }
}
