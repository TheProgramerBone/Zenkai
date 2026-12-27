package com.hmc.zenkai.feature.race.layer;

import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.feature.race.RaceBodyResolver;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

public class RaceSkinGeoArmorLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private final HumanoidArmorLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>,
            HumanoidModel<AbstractClientPlayer>> armorLayer;

    public RaceSkinGeoArmorLayer(
            RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
            EntityModelSet models,
            ModelManager modelManager) {
        super(parent);
        HumanoidModel<AbstractClientPlayer> inner =
                new HumanoidModel<>(models.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
        HumanoidModel<AbstractClientPlayer> outer =
                new HumanoidModel<>(models.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        this.armorLayer = new HumanoidArmorLayer<>(parent, inner, outer, modelManager);
    }

    /** Armadura de verdad: ni élitros ni la pieza racial virtual (en 1ª persona ya está puesta en la ranura). */
    private static boolean coversBody(ItemStack worn) {
        return worn.getItem() instanceof net.minecraft.world.item.ArmorItem && !(worn.getItem() instanceof GeoLayerArmorItem);
    }

    @Override
    public void render(@NotNull PoseStack poseStack, @NotNull MultiBufferSource buffer, int packedLight,
                       AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick,
                       float ageInTicks, float netHeadYaw, float headPitch) {

        var stats  = player.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        var visual = player.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get());

        // Sin custom skin → no renderizar nada
        if (!com.hmc.zenkai.feature.race.RaceSkinSlots.renderRaceSkin(player, visual)) return;

        // Sin raza elegida → no renderizar nada
        if (!stats.isRaceChosen()) return;

        // Invisibilidad completa → no renderizar armadura racial
        if (player.isInvisible()) return;

        // En la pasada corporal FP la cabeza no existe (contrato de ZenkaiFirstPersonBody):
        // si la reinyectáramos aquí, la cara volvería a entrar en cámara.
        ItemStack head  = com.hmc.zenkai.feature.race.ZenkaiFirstPersonBody.isBodyPass(player)
                ? ItemStack.EMPTY
                : RaceBodyResolver.resolve(player, EquipmentSlot.HEAD);
        // Modo «Vanilla + cabeza Zenkai» (2026-12-09): solo la cabeza de raza; torso, brazos y piernas son la skin vanilla.
        boolean headOnly = com.hmc.zenkai.feature.race.RaceSkinSlots.headOnly(player, visual);
        ItemStack chest = headOnly ? ItemStack.EMPTY : RaceBodyResolver.resolve(player, EquipmentSlot.CHEST);
        ItemStack legs  = headOnly ? ItemStack.EMPTY : RaceBodyResolver.resolve(player, EquipmentSlot.LEGS);
        ItemStack feet  = headOnly ? ItemStack.EMPTY : RaceBodyResolver.resolve(player, EquipmentSlot.FEET);

        if (head.isEmpty() && chest.isEmpty() && legs.isEmpty() && feet.isEmpty()) return;

        var inv = player.getInventory();

        ItemStack oldHead  = inv.getArmor(3);
        ItemStack oldChest = inv.getArmor(2);
        ItemStack oldLegs  = inv.getArmor(1);
        ItemStack oldFeet  = inv.getArmor(0);

        // Capturado ANTES del swap: aquí oldHead todavía es el casco/objeto REAL del jugador
        // (si lo hay), no la pieza racial virtual que estamos a punto de meter en su lugar.
        // GeoLayerArmorModel.setCustomAnimations lo lee para ocultar cuernos/antenas/cresta.
        // Un objeto de la cabeza que NO cubre el cráneo (#zenkai:keeps_hair: scouter, halo) no cuenta como casco: no oculta cuernos,
        // antenas ni crestas. Antes se miraba solo !isEmpty() y el scouter en la ranura de casco dejaba la cabeza de la raza lisa
        // (el tag solo lo consultaba HairGeoLayer para el pelo; ocultar huesos se añadió después sin mirarlo).
        GeoLayerArmorModel.wearerHasRealHeadwear = !oldHead.isEmpty()
                && !oldHead.is(com.hmc.zenkai.registry.ModTags.Items.KEEPS_HAIR);
        GeoLayerArmorModel.wearerKeepsEars = oldHead.is(com.hmc.zenkai.registry.ModTags.Items.KEEPS_EARS);
        // Scouter (en el casco o en Curios): tapa una oreja (#zenkai:covers_ear), que la raza oculta por separado.
        GeoLayerArmorModel.wearerHasEarGear = oldHead.is(com.hmc.zenkai.registry.ModTags.Items.COVERS_EAR)
                || com.hmc.zenkai.compat.CuriosCompat.findEquipped(player, "scouter")
                        .is(com.hmc.zenkai.registry.ModTags.Items.COVERS_EAR);
        GeoLayerArmorModel.wearerHasRealChest = coversBody(oldChest);
        GeoLayerArmorModel.wearerHasRealLegs = coversBody(oldLegs) || coversBody(oldFeet);
        GeoLayerArmorModel.wearerBodyOptions = com.hmc.zenkai.feature.race.body.BodyCatalog.resolveAll(
                com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(player).getRace(),
                com.hmc.zenkai.feature.player.PlayerVisualAttachment.get(player).getBodyOptions());

        inv.armor.set(3, head);
        inv.armor.set(2, chest);
        inv.armor.set(1, legs);
        inv.armor.set(0, feet);

        armorLayer.render(poseStack, buffer, packedLight, player,
                limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch);

        inv.armor.set(3, oldHead);
        inv.armor.set(2, oldChest);
        inv.armor.set(1, oldLegs);
        inv.armor.set(0, oldFeet);
    }
}