package com.hmc.zenkai.client.capsuleship;

import com.hmc.zenkai.client.render_and_model_entities.entity.GenericGeoModel;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.Color;

/** El modelo de la nave: gira con su yaw, brillan cristales y llama, y desde dentro en 1.ª persona no se dibuja. */
public class CapsuleShipRenderer extends GeoEntityRenderer<CapsuleShipEntity> {
    public CapsuleShipRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new GenericGeoModel<>("capsule_ship"));
        addRenderLayer(new AutoGlowingGeoLayer<>(this) {
            @Override
            public void render(PoseStack pose, CapsuleShipEntity ship, BakedGeoModel model, @Nullable RenderType type,
                               MultiBufferSource buffers, @Nullable VertexConsumer buffer, float partial, int light, int overlay) {
                if (ship.hologram() == null) super.render(pose, ship, model, type, buffers, buffer, partial, light, overlay);
            }
        });
        this.shadowRadius = 4f;
    }

    /** El holograma de la cápsula es este mismo modelo, translúcido: azul si cabe, rojo si algo estorba. */
    @Override
    public @Nullable RenderType getRenderType(CapsuleShipEntity ship, ResourceLocation texture,
                                              @Nullable MultiBufferSource buffers, float partial) {
        return ship.hologram() == null ? super.getRenderType(ship, texture, buffers, partial)
                : RenderType.entityTranslucentCull(texture);
    }

    @Override
    public Color getRenderColor(CapsuleShipEntity ship, float partial, int light) {
        if (ship.hologram() == null) return super.getRenderColor(ship, partial, light);
        return ship.hologram() == CapsuleShipEntity.Hologram.FITS ? Color.ofARGB(120, 110, 200, 255) : Color.ofARGB(130, 255, 70, 60);
    }

    /** GeckoLib solo gira a los seres vivos: el yaw de la nave se le pasa aquí. */
    @Override
    protected void applyRotations(CapsuleShipEntity ship, PoseStack pose, float age, float yaw, float partial, float scale) {
        super.applyRotations(ship, pose, age, ship.getViewYRot(partial), partial, scale);
    }

    /**
     * Desde dentro no se dibuja: taparía el ojo de buey. No vale {@code shouldRender}, porque vanilla dibuja SIEMPRE el
     * vehículo del propio jugador. La sombra de los shaders sí se queda.
     */
    @Override
    public void render(@NotNull CapsuleShipEntity ship, float yaw, float partial, @NotNull PoseStack pose,
                       @NotNull MultiBufferSource buffers, int light) {
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getVehicle() == ship && mc.options.getCameraType().isFirstPerson()
                && !IrisCompat.renderingShadowPass()) return;
        super.render(ship, yaw, partial, pose, buffers, light);
    }
}
