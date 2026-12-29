package com.hmc.zenkai.feature.race.layer;

import com.hmc.zenkai.feature.race.HairResolver;
import com.hmc.zenkai.registry.ModTags;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

public class HairGeoLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private final HumanoidArmorLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>,
            HumanoidModel<AbstractClientPlayer>> armorLayer;

    public HairGeoLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                        EntityModelSet models,
                        ModelManager modelManager) {
        super(parent);
        HumanoidModel<AbstractClientPlayer> inner =
                new HumanoidModel<>(models.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
        HumanoidModel<AbstractClientPlayer> outer =
                new HumanoidModel<>(models.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        this.armorLayer = new HumanoidArmorLayer<>(parent, inner, outer, modelManager);
    }

    @Override
    public void render(@NotNull PoseStack poseStack, @NotNull MultiBufferSource buffer, int packedLight,
                       @NotNull AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick,
                       float ageInTicks, float netHeadYaw, float headPitch) {
        if (com.hmc.zenkai.feature.race.ZenkaiFirstPersonBody.hideHeadAttachments(player)) return;
        // Invisible (poción o Paso rápido): sin cuerpo, el pelo no puede quedarse flotando. La
        // imagen residual (pasada fantasma) sí lo dibuja, como silueta.
        if (player.isInvisible() && !GeoLayerArmorRenderer.isGhostPass()) return;
        // El pelo solo desaparece bajo un casco DE VERDAD. Los accesorios que no cubren el
        // cráneo se declaran en #zenkai:keeps_hair y conviven con el peinado.
        ItemStack head = player.getInventory().getArmor(3);
        if (!head.isEmpty() && !head.is(ModTags.Items.KEEPS_HAIR)) return;

        // En pleno cambio de forma, el peinado intermedio (HairTransition).
        ItemStack hair = HairResolver.resolveHairHead(player,
                com.hmc.zenkai.client.hair.HairTransition.current(player, partialTick));
        if (hair.isEmpty()) return;

        var inv = player.getInventory();

        // Backup
        ItemStack oldHead  = inv.getArmor(3);
        ItemStack oldChest = inv.getArmor(2);
        ItemStack oldLegs  = inv.getArmor(1);
        ItemStack oldFeet  = inv.getArmor(0);

        // Inyectar solo el pelo en HEAD, limpiar el resto
        inv.armor.set(3, hair);
        inv.armor.set(2, ItemStack.EMPTY);
        inv.armor.set(1, ItemStack.EMPTY);
        inv.armor.set(0, ItemStack.EMPTY);

        com.hmc.zenkai.client.hair.HairMotion.current = player;
        com.hmc.zenkai.client.hair.HairMotion.partialTick = partialTick;
        com.hmc.zenkai.client.hair.HairMotion.aimSky(poseStack.last().pose(), getParentModel().head);
        try {
            armorLayer.render(poseStack, buffer, packedLight, player,
                    limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch);
        } finally {
            com.hmc.zenkai.client.hair.HairMotion.current = null;
        }

        // Restore
        inv.armor.set(3, oldHead);
        inv.armor.set(2, oldChest);
        inv.armor.set(1, oldLegs);
        inv.armor.set(0, oldFeet);
    }
}