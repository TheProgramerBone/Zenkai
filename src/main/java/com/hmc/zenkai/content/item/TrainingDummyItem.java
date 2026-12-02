package com.hmc.zenkai.content.item;

import com.hmc.zenkai.content.entity.misc.TrainingDummyEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Muñeco de entrenamiento: clic derecho sobre un bloque lo coloca mirando al jugador. Ver {@link TrainingDummyEntity}. */
public class TrainingDummyItem extends Item {

    public TrainingDummyItem(Properties props) { super(props); }

    @Override
    public @NotNull InteractionResult useOn(@NotNull UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        Direction face = ctx.getClickedFace();
        BlockPos pos = ctx.getClickedPos().relative(face);
        // Cabe en un hueco de dos bloques de alto: si algo estorba, no se coloca.
        if (!level.noCollision(TrainingDummyEntity.place(level, pos, 0f).getBoundingBox())) return InteractionResult.FAIL;
        float yaw = ctx.getPlayer() != null ? ctx.getPlayer().getYRot() + 180f : 0f;   // de cara a quien lo coloca
        TrainingDummyEntity dummy = TrainingDummyEntity.place(level, pos, yaw);
        level.addFreshEntity(dummy);
        level.playSound(null, pos, SoundEvents.ARMOR_STAND_PLACE, SoundSource.BLOCKS, 0.75f, 0.8f);
        if (ctx.getPlayer() == null || !ctx.getPlayer().getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx,
                                @NotNull List<Component> tip, @NotNull TooltipFlag flag) {
        tip.add(Component.translatable("item.zenkai.training_dummy.desc").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("item.zenkai.training_dummy.def").withStyle(ChatFormatting.DARK_GRAY));
        tip.add(Component.translatable("item.zenkai.training_dummy.pickup").withStyle(ChatFormatting.DARK_GRAY));
    }
}
