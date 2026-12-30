package com.hmc.zenkai.mixin;

import com.hmc.zenkai.Zenkai;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * El autocompletado de estructuras no ofrece las aldeas de Namek una a una: las siete solo se distinguen por la esfera de su
 * plaza y se buscan juntas con {@code #zenkai:namek_village}. Escritas a mano siguen funcionando.
 */
@Mixin(CommandSourceStack.class)
public abstract class CommandSourceStackSuggestMixin {
    @Inject(method = "suggestRegistryElements", at = @At("HEAD"), cancellable = true)
    private void zenkai$hideNamekVillages(ResourceKey<? extends Registry<?>> key, SharedSuggestionProvider.ElementSuggestionType type,
                                          SuggestionsBuilder builder, CommandContext<?> context,
                                          CallbackInfoReturnable<CompletableFuture<Suggestions>> cir) {
        if (!key.equals(Registries.STRUCTURE)) return;
        ((CommandSourceStack) (Object) this).registryAccess().registry(key).ifPresent(registry -> {
            if (type.shouldSuggestTags()) {
                SharedSuggestionProvider.suggestResource(registry.getTagNames().map(tag -> tag.location()), builder, "#");
            }
            if (type.shouldSuggestElements()) {
                SharedSuggestionProvider.suggestResource(registry.keySet().stream().filter(id -> !zenkai$hidden(id)), builder);
            }
            cir.setReturnValue(builder.buildFuture());
        });
    }

    private static boolean zenkai$hidden(ResourceLocation id) {
        return id.getNamespace().equals(Zenkai.MOD_ID) && id.getPath().startsWith("namek_village");
    }
}
