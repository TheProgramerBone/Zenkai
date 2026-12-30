package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.effect.KiSimmerEffect;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;

/**
 * Altar del santuario de Namek: una vez por día de juego y por jugador, llena el ki y deja el hervor de ki un rato.
 * El plazo va por el tiempo del mundo (no por la hora: {@code /time set} no lo reinicia) y sobrevive a la muerte.
 */
public class NamekShrineAltarBlock extends Block {
    private static final String LAST = "ZenkaiShrineBlessing";
    public static final long COOLDOWN = 24000L;
    public static final int BLESSING_TICKS = 6 * KiSimmerEffect.DURATION_TICKS;

    public NamekShrineAltarBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, Level level, @NotNull BlockPos pos,
                                                        @NotNull Player player, @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (bless(player)) {
            level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8F, 1.4F);
        }
        return InteractionResult.CONSUME;
    }

    /** Da la bendición si toca; si no, lo dice. Devuelve si la dio. */
    public static boolean bless(Player player) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(player);
        CompoundTag kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        long now = player.level().getGameTime();
        if (!att.isRaceChosen() || kept.contains(LAST) && now - kept.getLong(LAST) < COOLDOWN) {
            player.displayClientMessage(Component.translatable("messages.zenkai.shrine_resting"), true);
            return false;
        }
        kept.putLong(LAST, now);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        att.addKi(att.getEnergyMax());
        player.addEffect(new MobEffectInstance(ModEffects.KI_SIMMER, BLESSING_TICKS, 0));
        PlayerLifeCycle.syncIfServer(player);
        player.displayClientMessage(Component.translatable("messages.zenkai.shrine_blessed"), true);
        return true;
    }
}
