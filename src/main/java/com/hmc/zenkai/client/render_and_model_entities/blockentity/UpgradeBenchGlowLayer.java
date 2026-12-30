package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.UpgradeBenchBlock;
import com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Luz del banco. Emisiva SOLO mientras WORKING está puesto.
 * POR QUÉ NO ES UN AutoGlowingGeoLayer, que sería lo obvio: esa clase, al construir la
 * textura emisiva, BORRA de la textura base los píxeles marcados en el glowmask. Lo hace para
 * que no se pinten dos veces y el emisivo no salga quemado, y da por supuesto que la capa se
 * dibuja SIEMPRE, así que el hueco siempre queda tapado.
 * Aquí la capa se salta cuando el banco está parado, y entonces esos huecos quedaban al aire:
 * el panel se veía calado con la máquina apagada y correcto solo mientras trabajaba.
 * Esta versión no toca la textura base. Dibuja el modelo otra vez usando el GLOWMASK como
 * textura —transparente salvo en los píxeles que emiten— con un RenderType emisivo. Apagado
 * se ve la base entera; encendido se le suma el brillo encima.
 * RenderType.eyes() es aditivo y se salta la iluminación del mundo, que es justo el
 * comportamiento de un piloto encendido: se ve igual de noche y en una cueva.
 */
public class UpgradeBenchGlowLayer extends GeoRenderLayer<UpgradeBenchBlockEntity> {

    /** Máscara emisiva. Es una TEXTURA aquí, no una máscara que GeckoLib interprete. */
    private static final ResourceLocation GLOW =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                    "textures/block/machines/upgrade_bench_glowmask.png");

    public UpgradeBenchGlowLayer(GeoRenderer<UpgradeBenchBlockEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, UpgradeBenchBlockEntity animatable,
                       BakedGeoModel bakedModel, RenderType renderType,
                       MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        BlockState state = animatable.getBlockState();
        if (!state.hasProperty(UpgradeBenchBlock.WORKING)
                || !state.getValue(UpgradeBenchBlock.WORKING)) {
            return;
        }

        RenderType glow = RenderType.eyes(GLOW);
        getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, glow,
                bufferSource.getBuffer(glow), partialTick,
                LightTexture.FULL_BRIGHT, packedOverlay, -1);
    }
}