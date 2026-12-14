package com.hmc.zenkai.mixin;

import com.hmc.zenkai.Zenkai;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.WritableRegistry;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Vanilla carga como «experimental» cada entrada de datos (biomas, tipos de dimensión, tipos de daño…) que no
 * venga de su propio paquete, y con una sola ya avisa al crear el mundo. Las del namespace de Zenkai se registran
 * como estables; las de cualquier otro mod o datapack se quedan como estaban.
 * La otra mitad (las dimensiones) está en {@link WorldDimensionsStabilityMixin}.
 */
@Mixin(RegistryDataLoader.class)
public abstract class RegistryDataLoaderStabilityMixin {

    @ModifyVariable(method = "loadElementFromResource", at = @At("HEAD"), argsOnly = true)
    private static RegistrationInfo zenkai$ownDataIsStable(RegistrationInfo info, WritableRegistry<?> registry,
                                                           Decoder<?> codec, RegistryOps<?> ops,
                                                           ResourceKey<?> key, Resource resource) {
        if (!Zenkai.MOD_ID.equals(key.location().getNamespace())) return info;
        return new RegistrationInfo(info.knownPackInfo(), Lifecycle.stable());
    }
}
