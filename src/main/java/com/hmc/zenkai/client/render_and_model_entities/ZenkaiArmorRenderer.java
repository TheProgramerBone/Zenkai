package com.hmc.zenkai.client.render_and_model_entities;

import com.hmc.zenkai.content.item.ZenkaiArmorItem;
import com.hmc.zenkai.feature.race.layer.GeoLayerArmorRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

/**
 * Renderer de las armaduras de Zenkai ({@link ZenkaiArmorItem}): el de GeckoLib tal cual, que ya copia la pose del modelo
 * vanilla a los huesos armor* y deja visibles solo los de la ranura. Recorte (cutout) en vez del sólido por defecto: la
 * textura deja transparente la piel que la hoja de referencia muestra (antebrazos de Piccolo, cuello…), y sin recorte esos
 * texeles saldrían negros.
 */
public class ZenkaiArmorRenderer extends GeoArmorRenderer<ZenkaiArmorItem> {

    /**
     * Hueso hijo de {@code armorBody} con la CINTURA del pantalón (de la cadera al ombligo). GeckoLib solo enseña los huesos
     * de las piernas en la ranura LEGS, así que sin esto el pantalón acababa en y = 12 y con solo el pantalón puesto
     * asomaba la ropa interior del cuerpo (usuario 2026-11-25, con SSJ4 y el pantalón de GT: «los pantalones cubren la ropa
     * interior y dejan el pecho libre; para eso es la pechera»). Al colgar del torso sigue su pose y no se parte entre
     * las dos piernas al andar.
     */
    static final String WAIST = "armorWaist";

    /**
     * Placas del faldón (Vegeta, saga Saiyan), hijas de {@link #WAIST}. Con hueso propio en vez de ir partidas en las
     * piernas: así la placa del frente no se rompe por la mitad al andar (usuario 2026-12-22).
     */
    static final String SKIRT_FRONT = "faldonFrente";
    static final String SKIRT_RIGHT = "faldonDerecho";
    static final String SKIRT_LEFT = "faldonIzquierdo";
    /** Parte del giro de la pierna que sigue cada placa. El visor (tools/visor_armadura.py) usa los mismos valores. */
    private static final float SKIRT_FRONT_FOLLOW = 0.9f;
    private static final float SKIRT_SIDE_FOLLOW = 0.5f;

    /**
     * Tabardo de Bills y Whis (la tira de los rombos), de una pieza e hijo de {@link #WAIST}. Su pivote está en el eje de las
     * piernas, así que gira lo MISMO que la que lo empuja y queda siempre por delante (o por detrás) de ella sin partirse.
     */
    static final String TABARD_FRONT = "tabardoFrente";
    static final String TABARD_BACK = "tabardoEspalda";

    public ZenkaiArmorRenderer() {
        super(new Model());
    }

    @Override
    protected void applyBoneVisibilityBySlot(EquipmentSlot currentSlot) {
        super.applyBoneVisibilityBySlot(currentSlot);
        GeoBone waist = getGeoModel().getBone(WAIST).orElse(null);
        if (waist == null || this.body == null) return;
        if (currentSlot == EquipmentSlot.LEGS && this.body.isHidden() && this.body.getChildBones().contains(waist)) {
            // el torso sigue oculto (sus cubos son de la pechera) pero deja pasar a su hijo cintura y a nadie más
            this.body.setChildrenHidden(false);
            for (GeoBone child : this.body.getChildBones()) child.setHidden(child != waist);
        } else {
            // con la pechera (o cualquier otra ranura) la cintura NO se dibuja: es del pantalón. Los demás hijos del
            // torso recuperan su visibilidad (el estado de los huesos dura de un render al siguiente)
            for (GeoBone child : this.body.getChildBones()) child.setHidden(child == waist);
        }
    }

    @Override
    protected void applyBaseTransformations(HumanoidModel<?> baseModel) {
        super.applyBaseTransformations(baseModel);
        // La escala no la copia GeckoLib y la ropa tiene que hinchar con el cuerpo (ver GeoLayerArmorRenderer).
        GeoLayerArmorRenderer.copyScale(baseModel.head, this.head);
        GeoLayerArmorRenderer.copyScale(baseModel.body, this.body);
        GeoLayerArmorRenderer.copyScale(baseModel.rightArm, this.rightArm);
        GeoLayerArmorRenderer.copyScale(baseModel.leftArm, this.leftArm);
        GeoLayerArmorRenderer.copyScale(baseModel.rightLeg, this.rightLeg);
        GeoLayerArmorRenderer.copyScale(baseModel.leftLeg, this.leftLeg);
        GeoLayerArmorRenderer.copyScale(baseModel.rightLeg, this.rightBoot);
        GeoLayerArmorRenderer.copyScale(baseModel.leftLeg, this.leftBoot);
        poseSkirt();
    }

    /**
     * Mueve el faldón con las piernas: la placa del frente la empuja la pierna más adelantada (nunca se mete hacia dentro) y
     * las de los lados acompañan a la suya. En huesos de GeckoLib el giro X positivo es hacia delante. Las placas cuelgan
     * del torso, así que se descuenta el giro de este (agachado se inclina él y no las piernas).
     */
    private void poseSkirt() {
        if (this.rightLeg == null || this.leftLeg == null || this.body == null) return;
        float right = this.rightLeg.getRotX() - this.body.getRotX();
        float left = this.leftLeg.getRotX() - this.body.getRotX();
        float forward = Math.max(0f, Math.max(right, left));
        float backward = Math.min(0f, Math.min(right, left));
        getGeoModel().getBone(TABARD_FRONT).ifPresent(b -> b.setRotX(forward));
        getGeoModel().getBone(TABARD_BACK).ifPresent(b -> b.setRotX(backward));
        getGeoModel().getBone(SKIRT_FRONT).ifPresent(b -> b.setRotX(forward * SKIRT_FRONT_FOLLOW));
        getGeoModel().getBone(SKIRT_RIGHT).ifPresent(b -> b.setRotX(right * SKIRT_SIDE_FOLLOW));
        getGeoModel().getBone(SKIRT_LEFT).ifPresent(b -> b.setRotX(left * SKIRT_SIDE_FOLLOW));
    }

    static final class Model extends GeoModel<ZenkaiArmorItem> {
        @Override
        public ResourceLocation getModelResource(ZenkaiArmorItem item) { return item.modelPath(); }

        @Override
        public ResourceLocation getTextureResource(ZenkaiArmorItem item) { return item.texturePath(); }

        @Override
        public ResourceLocation getAnimationResource(ZenkaiArmorItem item) {
            // nunca se carga: el ítem no registra controladores
            return ResourceLocation.fromNamespaceAndPath(item.set().getNamespace(),
                    "animations/armor/" + item.set().getPath() + ".animation.json");
        }

        @Override
        public @Nullable RenderType getRenderType(ZenkaiArmorItem item, ResourceLocation texture) {
            return RenderType.armorCutoutNoCull(texture);
        }
    }
}
