package com.hmc.zenkai.compat.create;

import com.hmc.zenkai.registry.ModBlockEntities;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.base.OrientedRotatingVisual;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * El eje GIRATORIO del Motor de Ki (cliente). Misma pareja que el motor creativo de Create: el visual de Flywheel pinta
 * el medio eje cuando hay instanciado, y el renderer clásico cuando no (shaderpacks, mundos de Ponder). Solo se llama
 * con Create cargado ({@link KiMotorFactory#loaded()}).
 */
public final class KiMotorClient {
    private KiMotorClient() {}

    @SuppressWarnings("unchecked")
    public static void register() {
        BlockEntityType<KiMotorBlockEntity> type =
                (BlockEntityType<KiMotorBlockEntity>) (BlockEntityType<?>) ModBlockEntities.KI_MOTOR.get();
        BlockEntityRenderers.register(type, Shaft::new);
        SimpleBlockEntityVisualizer.builder(type)
                .factory(OrientedRotatingVisual.of(AllPartialModels.SHAFT_HALF))
                .skipVanillaRender(be -> true)
                .apply();
    }

    private static final class Shaft extends KineticBlockEntityRenderer<KiMotorBlockEntity> {
        Shaft(BlockEntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        protected SuperByteBuffer getRotatedModel(KiMotorBlockEntity be, BlockState state) {
            return CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF, state);
        }
    }
}
