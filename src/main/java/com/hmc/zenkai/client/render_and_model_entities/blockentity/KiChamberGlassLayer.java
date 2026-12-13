package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * El cristal de la cámara, en una pasada translúcida APARTE y la última.
 * POR QUÉ NO VA EN LA TEXTURA BASE con el modelo entero translúcido, que es lo obvio: con Iris y
 * Sodium el dibujado se agrupa por tipo y lo translúcido se pinta al final, así que el cuerpo
 * de la máquina caía DESPUÉS del brillo aditivo de KiChamberGlowLayer y lo tapaba entero (medido
 * con capturas el 2026-11-16: cámara encendida y apagada salían idénticas). Repartido en tres
 * pasadas, cuerpo recortado, brillo aditivo y cristal translúcido, el orden natural de cada
 * tipo ya es el correcto con y sin esos mods.
 * La textura del cristal comparte el reparto del atlas de la base y es transparente en lo que no
 * es cristal, así que volver a dibujar el modelo entero con ella solo pinta los paneles.
 *
 * BRILLO DE KI AL CARGAR (pedido del usuario, 2026-12-09, al dejar el cristal limpio sin aros): mientras la cámara carga
 * se repite el cristal en aditivo (eyes, como KiChamberGlowLayer) teñido con el color del tipo de ki, con un pulso lento.
 * El tinte va atenuado (GLOW_MIN..GLOW_MAX del color): el aditivo suma el rgb de la textura entero (no mira su alfa de
 * 26), así que a color pleno el cristal saldría casi opaco. Apagada, el cristal es el de siempre.
 */
public class KiChamberGlassLayer extends GeoRenderLayer<KiContainmentChamberBlockEntity> {

    private static final ResourceLocation GLASS = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
            "textures/block/machines/ki_containment_chamber_glass.png");

    private static final float GLOW_MIN = 0.22f, GLOW_MAX = 0.34f;
    /** Periodo del pulso en ticks (lento: la cámara carga durante minutos, no es un destello). */
    private static final float PULSE_TICKS = 60f;

    public KiChamberGlassLayer(GeoRenderer<KiContainmentChamberBlockEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, KiContainmentChamberBlockEntity animatable,
                       BakedGeoModel bakedModel, RenderType renderType,
                       MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        RenderType glass = KiChamberRenderTypes.glass(GLASS);   // sin escribir profundidad: ver esa clase
        getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, glass,
                bufferSource.getBuffer(glass), partialTick, packedLight, packedOverlay, -1);

        KiEnergyType type = animatable.glowType();
        if (type == null || animatable.getLevel() == null) return;
        float t = (animatable.getLevel().getGameTime() + partialTick) / PULSE_TICKS * (float) (Math.PI * 2);
        float k = GLOW_MIN + (GLOW_MAX - GLOW_MIN) * (0.5f + 0.5f * (float) Math.sin(t));
        int c = type.argb();
        int tint = 0xFF000000 | Math.round(((c >> 16) & 0xFF) * k) << 16 | Math.round(((c >> 8) & 0xFF) * k) << 8
                | Math.round((c & 0xFF) * k);
        RenderType glow = RenderType.eyes(GLASS);
        getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, glow,
                bufferSource.getBuffer(glow), partialTick, LightTexture.FULL_BRIGHT, packedOverlay, tint);
    }
}
