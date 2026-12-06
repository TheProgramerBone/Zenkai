package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.content.block.CopycatSheetBlock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sin gotas en la lámina imitadora (petición del usuario 2026-12-05). Vanilla ({@code ClientLevel#doAnimateTick}) llama a
 * {@code trySpawnDripParticles} con el bloque de DEBAJO de cada bloque con fluido: con una lámina anegada en el piso
 * goteaban gotas sobre ella, y con agua encima de una lámina de techo caían gotas por debajo. Se corta solo si el bloque que
 * gotearía es una lámina o si el agua está anegando una lámina; el resto de bloques gotea como siempre.
 */
@Mixin(ClientLevel.class)
public abstract class CopycatSheetDripMixin {

    @Inject(method = "trySpawnDripParticles", at = @At("HEAD"), cancellable = true)
    private void zenkai$noCopycatDrip(BlockPos pos, BlockState state, ParticleOptions particle, boolean shapeDownSolid,
                                      CallbackInfo ci) {
        if (state.getBlock() instanceof CopycatSheetBlock
                || ((ClientLevel) (Object) this).getBlockState(pos.above()).getBlock() instanceof CopycatSheetBlock) {
            ci.cancel();
        }
    }
}
