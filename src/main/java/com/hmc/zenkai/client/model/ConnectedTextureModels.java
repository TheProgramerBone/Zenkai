package com.hmc.zenkai.client.model;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.function.BiPredicate;

/**
 * Bloques con textura conectada ({@link ConnectedTextureModel}): piedra sagrada pulida, katchin cortado y
 * las cinco piedras pulidas del HFIL, cada una con su slab (elegidos por el usuario el 2026-12-03; los
 * bloques de cristal de energía y de Namek se probaron y se descartaron: ningún relleno convenció). Cada uno
 * se une SOLO consigo mismo: el bloque con el bloque; el slab con slabs del mismo tipo (inferior con
 * inferior, superior con superior, doble con doble). Escaleras y muros no se conectan.
 *
 * <p>Las piezas de textura salen de {@code tools/gen_connected_textures.py} (un perfil por textura: ancho
 * del marco por lado y relleno). Para conectar otro bloque: añadir su perfil allí, ejecutarlo y añadir
 * aquí una llamada a {@link #connect}; el atlas de bloques ya incluye cualquier PNG de {@code textures/block/}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ConnectedTextureModels {
    private ConnectedTextureModels() {}

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        connect(event, "polished_sacred_stone", ModBlocks.POLISHED_SACRED_STONE.get(),
                ModBlocks.POLISHED_SACRED_STONE_SLAB.get(), false);
        connect(event, "cut_katchin", ModBlocks.CUT_KATCHIN.get(), ModBlocks.CUT_KATCHIN_SLAB.get(), false);
        // HFIL: las dos piedras con ruido rellenan repitiendo su interior; las tres brillantes redibujan el
        // brillo en diagonal y llevan además la pieza «none» (ver gen_connected_textures.py).
        connectFamily(event, ModBlocks.POLISHED_HFIL_PALE_STONE, false);
        connectFamily(event, ModBlocks.POLISHED_HFIL_SCORCHED_STONE, false);
        connectFamily(event, ModBlocks.POLISHED_HFIL_VOID_STONE, true);
        connectFamily(event, ModBlocks.POLISHED_HFIL_CORRUPTED_FLESH, true);
        connectFamily(event, ModBlocks.POLISHED_HFIL_JANEMBA_BLUE_MASS, true);
    }

    /** Bloque de una familia de construcción ({@code buildingFamilies}) y su slab. */
    private static void connectFamily(ModelEvent.ModifyBakingResult event, DeferredBlock<Block> block, boolean redrawnInside) {
        for (ModBlocks.ConcreteFamily fam : ModBlocks.buildingFamilies()) {
            if (fam.block() == block) {
                connect(event, fam.name(), block.get(), fam.slab().get(), redrawnInside);
                return;
            }
        }
    }

    /** El bloque se une con el bloque; el slab con slabs del mismo tipo (y sin unirse en vertical salvo el doble). */
    private static void connect(ModelEvent.ModifyBakingResult event, String name, Block block, Block slab,
                                boolean redrawnInside) {
        ResourceLocation base = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "block/" + name);
        String[] suffix = redrawnInside
                ? new String[]{"_ct_h", "_ct_v", "_ct_corner", "_ct_full", "_ct_none"}
                : new String[]{"_ct_h", "_ct_v", "_ct_corner", "_ct_full"};
        ResourceLocation[] variants = new ResourceLocation[suffix.length];
        for (int i = 0; i < suffix.length; i++) variants[i] = base.withSuffix(suffix[i]);
        wrap(event, block, base, variants, (self, other) -> other.is(block), (s, d) -> true, false);
        wrap(event, slab, base, variants,
                (self, other) -> other.is(slab) && other.getValue(SlabBlock.TYPE) == self.getValue(SlabBlock.TYPE),
                // Un slab suelto no se une en vertical: entre dos slabs inferiores apilados queda medio bloque de hueco.
                (s, d) -> d.getAxis() != Direction.Axis.Y || s.getValue(SlabBlock.TYPE) == SlabType.DOUBLE,
                // Lateral con el marco arriba y abajo (ConnectedTextureModel#framedHalfSides).
                true);
    }

    private static void wrap(ModelEvent.ModifyBakingResult event, Block block, ResourceLocation base,
                             ResourceLocation[] variants, BiPredicate<BlockState, BlockState> connects,
                             BiPredicate<BlockState, Direction> allowsDirection, boolean framedHalfSides) {
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            ModelResourceLocation key = BlockModelShaper.stateToModelLocation(state);
            BakedModel baked = event.getModels().get(key);
            if (baked != null && !(baked instanceof ConnectedTextureModel)) {
                event.getModels().put(key, new ConnectedTextureModel(baked, base, variants, connects, allowsDirection, framedHalfSides));
            }
        }
    }
}
