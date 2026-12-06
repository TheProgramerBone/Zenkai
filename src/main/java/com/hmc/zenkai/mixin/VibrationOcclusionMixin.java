package com.hmc.zenkai.mixin;

import com.hmc.zenkai.content.block.CopycatSheetBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Predicate;

/**
 * La lámina imitadora con lana copiada corta las vibraciones como un bloque de lana (petición del usuario 2026-12-05).
 * Vanilla ({@code VibrationSystem.Listener#isOccluded}) traza una línea con un {@code ClipBlockStateContext} cuyo
 * predicado es {@code state.is(OCCLUDES_VIBRATION_SIGNALS)}; un tag es por bloque y no puede depender de la copia, así
 * que se amplía el predicado con {@link CopycatSheetBlock#isMuffled}.
 */
@Mixin(VibrationSystem.Listener.class)
public abstract class VibrationOcclusionMixin {

    @ModifyArg(method = "isOccluded",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/ClipBlockStateContext;<init>(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Ljava/util/function/Predicate;)V"),
            index = 2)
    private static Predicate<BlockState> zenkai$muffledSheetOccludes(Predicate<BlockState> vanilla) {
        return state -> vanilla.test(state) || CopycatSheetBlock.isMuffled(state);
    }
}
