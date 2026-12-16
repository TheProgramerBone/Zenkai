package com.hmc.zenkai.content.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.TallSeagrassBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Alga de Namek: dos bloques de alto bajo el agua, con la punta luminosa. Es la hierba marina alta de vainilla (misma
 * regla de agua, de suelo firme y de no sobrevivir fuera del agua) con otra textura; solo cambia el objeto que da el
 * «pick block», que en vainilla sería {@code seagrass}.
 */
public class NamekAlgaeBlock extends TallSeagrassBlock {
    public NamekAlgaeBlock(Properties properties) {
        super(properties);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(this);
    }
}
