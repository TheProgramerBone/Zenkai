package com.hmc.zenkai.client.capsuleship;

import com.hmc.zenkai.content.blockentity.ShipCapsuleBlockEntity;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;

/** Holograma de la nave comunitaria sobre su cápsula: el modelo real, a su tamaño y donde se posaría. */
public class ShipCapsuleRenderer implements BlockEntityRenderer<ShipCapsuleBlockEntity> {
    public ShipCapsuleRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(@NotNull ShipCapsuleBlockEntity be, float partial, @NotNull PoseStack pose,
                       @NotNull MultiBufferSource buffers, int light, int overlay) {
        CapsuleShipEntity ship = be.hologram();
        if (ship == null) return;
        BlockPos at = be.getBlockPos();
        pose.pushPose();
        pose.translate(ship.getX() - at.getX(), ship.getY() - at.getY(), ship.getZ() - at.getZ());
        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(ship)
                .render(ship, ship.getYRot(), partial, pose, buffers, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    @Override public boolean shouldRenderOffScreen(@NotNull ShipCapsuleBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 64; }

    @Override
    public @NotNull AABB getRenderBoundingBox(@NotNull ShipCapsuleBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(20);
    }
}
