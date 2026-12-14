package com.hmc.zenkai.mixin;

import com.hmc.zenkai.Zenkai;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.Stream;

/**
 * Las dimensiones de Zenkai no marcan el mundo como «experimental» (2026-12-14, pedido del usuario: fuera el
 * aviso de «ajustes experimentales» al crear un mundo). Vanilla lo decide en dos sitios: cada dimensión que no
 * sea Overworld, Nether o End, y el recuento, que exige tres justas. Aquí las del mod no pesan en ninguno de los dos;
 * una dimensión de OTRO mod o datapack sigue avisando como siempre.
 * La otra mitad (los datos de worldgen del mod) está en {@link RegistryDataLoaderStabilityMixin}.
 */
@Mixin(WorldDimensions.class)
public abstract class WorldDimensionsStabilityMixin {

    @Inject(method = "checkStability", at = @At("HEAD"), cancellable = true)
    private static void zenkai$ownDimensionIsStable(ResourceKey<LevelStem> key, LevelStem stem,
                                                    CallbackInfoReturnable<Lifecycle> cir) {
        if (Zenkai.MOD_ID.equals(key.location().getNamespace())) cir.setReturnValue(Lifecycle.stable());
    }

    /** El recuento de «tres dimensiones justas» se hace sin las del mod. */
    @ModifyVariable(method = "bake", at = @At("STORE"), ordinal = 0)
    private Lifecycle zenkai$countWithoutOwn(Lifecycle original, Registry<LevelStem> stemRegistry) {
        long others = Stream.concat(stemRegistry.registryKeySet().stream(),
                        ((WorldDimensions) (Object) this).dimensions().keySet().stream())
                .distinct()
                .filter(k -> !Zenkai.MOD_ID.equals(k.location().getNamespace()))
                .count();
        return others == 3 ? Lifecycle.stable() : original;
    }
}
