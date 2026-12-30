package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

import java.util.Optional;

/**
 * Banco de mejoras + el scouter que tenga dentro, flotando sobre la bandeja y girando despacio.
 * Se renderiza el ItemStack REAL, no una textura aparte: así el tinte del cristal (el color
 * handler del icono) y el modelo agrietado (el override de "broken") se aplican solos, sin
 * duplicar aquí la lógica que ya vive en ScouterItemColors y en scouter.json.
 * Dónde flota lo dice el hueso vacío «anchor_scouter» del modelo (tools/gen_upgrade_bench_model.py).
 */
public class UpgradeBenchRenderer extends GeoBlockRenderer<UpgradeBenchBlockEntity> {

    private static final String ANCHOR_BONE = "anchor_scouter";

    private static final float SPIN_DEG_PER_TICK = 2f;
    private static final float ITEM_SCALE = 0.6f;
    /** Color de vista previa mientras el picker está abierto, en cliente y nada más. Ni un
     *  paquete mientras se arrastra: el stack real solo cambia al confirmar. */
    public static int previewTint = -1;

    public UpgradeBenchRenderer(Context context) {
        super(new UpgradeBenchModel());
        addRenderLayer(new UpgradeBenchGlowLayer(this));
    }

    @Override
    public void render(@NotNull UpgradeBenchBlockEntity be, float partialTick, @NotNull PoseStack poseStack,
                       @NotNull MultiBufferSource buffers, int packedLight, int packedOverlay) {
        super.render(be, partialTick, poseStack, buffers, packedLight, packedOverlay);

        ItemStack stack = be.scouter();
        if (stack.isEmpty()) return;

        float spin = be.getLevel() == null
                ? 0f
                : (be.getLevel().getGameTime() + partialTick) * SPIN_DEG_PER_TICK;

        float ax = 0f, ay = 18.5f, az = 0f;
        Optional<GeoBone> anchor = getGeoModel().getBone(ANCHOR_BONE);
        if (anchor.isPresent()) {
            GeoBone b = anchor.get();
            ax = b.getPivotX();
            ay = b.getPivotY();
            az = b.getPivotZ();
        }

        poseStack.pushPose();
        poseStack.translate(0.5 + ax / 16.0, ay / 16.0, 0.5 + az / 16.0);
        poseStack.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
        poseStack.rotateAround(new Quaternionf().rotationY((float) Math.toRadians(spin)), 0, 0, 0);

        // Vista previa del tinte: copia del stack con el color puesto, solo en cliente y solo
        // mientras el picker está abierto. El stack real no se toca hasta confirmar.
        // El campo vive AQUÍ y no en la pantalla: el renderer se dibuja siempre y la pantalla
        // existe a ratos, así que la dependencia tiene que ir en este sentido.
        if (previewTint >= 0) {
            stack = stack.copy();
            stack.set(DataComponents.DYED_COLOR, new DyedItemColor(previewTint, false));
        }

        Minecraft.getInstance().getItemRenderer().renderStatic(
                stack, ItemDisplayContext.GROUND, packedLight, packedOverlay,
                poseStack, buffers, be.getLevel(), 0);

        poseStack.popPose();
    }

    /** Los brazos y el aparato suben casi un bloque: con la caja del bloque solo, desaparecían al mirarlos desde abajo. */
    @Override
    public @NotNull net.minecraft.world.phys.AABB getRenderBoundingBox(@NotNull UpgradeBenchBlockEntity be) {
        return new net.minecraft.world.phys.AABB(be.getBlockPos()).expandTowards(0, 1.2, 0).inflate(0.3);
    }
}
