package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.RefillChestBlock;
import com.hmc.zenkai.content.blockentity.RefillChestBlockEntity;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.resources.model.Material;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.jetbrains.annotations.NotNull;

/** El cofre de vanilla con la textura de la Habitación del Tiempo; el cierre se enciende si queda botín. */
public class RefillChestRenderer extends ChestRenderer<RefillChestBlockEntity> {

    private static final Material[] FULL = trio("refill_chest_full"), EMPTY = trio("refill_chest_empty");

    public RefillChestRenderer(BlockEntityRendererProvider.Context ctx) { super(ctx); }

    /** Por orden de {@link ChestType}: suelto, mitad izquierda y mitad derecha. */
    private static Material[] trio(String name) {
        return new Material[]{material(name), material(name + "_left"), material(name + "_right")};
    }

    private static Material material(String name) {
        return new Material(Sheets.CHEST_SHEET, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "entity/chest/" + name));
    }

    @Override
    protected @NotNull Material getMaterial(RefillChestBlockEntity chest, @NotNull ChestType type) {
        return chest.getBlockState().getValue(RefillChestBlock.FULL) ? FULL[type.ordinal()] : EMPTY[type.ordinal()];
    }
}
