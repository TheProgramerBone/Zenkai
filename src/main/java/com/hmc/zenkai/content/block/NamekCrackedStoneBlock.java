package com.hmc.zenkai.content.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Roca agrietada de Namek: tapa las bolsas con premio de las cuevas. Con pico tarda muchísimo; un impacto de ki cercano la
 * derrumba ({@code worldgen/NamekCaveKi}). Solo la que generó el mundo ({@link #NATURAL}) cede con el grifeo de ki apagado:
 * la que coloca un jugador en su base respeta la gamerule.
 */
public class NamekCrackedStoneBlock extends Block {
    public static final BooleanProperty NATURAL = BooleanProperty.create("natural");

    public NamekCrackedStoneBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(NATURAL, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NATURAL);
    }
}
