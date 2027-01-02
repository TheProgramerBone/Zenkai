package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.face.FaceExpression;
import com.hmc.zenkai.config.ClientConfig;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;

/**
 * Modelo GeckoLib genérico por convención, con escapes para los casos no triviales.
 *
 * Extiende {@link DefaultedEntityGeoModel} para conservar el head-turn (la cabeza
 * sigue al jugador) cuando turnsHead = true, igual que Shenlong/Namekian.
 *
 * Resuelve las rutas como:
 *   geo/entity/&lt;modelName&gt;.geo.json
 *   textures/entity/&lt;textureName&gt;.png
 *   animations/entity/&lt;animName&gt;.animation.json
 *
 * Constructores:
 *   new GenericGeoModel&lt;&gt;("kintoun")                      // mismo nombre para los 3, sin head-turn, opaco
 *   new GenericGeoModel&lt;&gt;("shenlong", true)               // head-turn, opaco
 *   new GenericGeoModel&lt;&gt;("kintoun","kintoun_shadow","kintoun", false, false) // textura distinta
 *   new GenericGeoModel&lt;&gt;("namekian","namekian","namekian_default", true, true) // anim compartida + translúcido
 */
public class GenericGeoModel<T extends Entity & GeoAnimatable> extends DefaultedEntityGeoModel<T> {

    private final ResourceLocation modelRes;
    private final ResourceLocation textureRes;
    private final ResourceLocation animationRes;
    private final boolean translucent;

    public GenericGeoModel(String name) {
        this(name, name, name, false, false);
    }

    public GenericGeoModel(String name, boolean turnsHead) {
        this(name, name, name, turnsHead, false);
    }

    public GenericGeoModel(String name, boolean turnsHead, boolean translucent) {
        this(name, name, name, turnsHead, translucent);
    }

    public GenericGeoModel(String modelName, String textureName, String animName,
                           boolean turnsHead, boolean translucent) {
        super(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, modelName), turnsHead);
        this.modelRes     = id("geo/entity/" + modelName + ".geo.json");
        this.textureRes   = id("textures/entity/" + textureName + ".png");
        this.animationRes = id("animations/entity/" + animName + ".animation.json");
        this.translucent  = translucent;
    }

    /** Ojos pintados en la textura: al parpadear se cambia por {@code <nombre>_blink.png} ({@code tools/gen_parpadeo.py}). */
    protected boolean blinks;

    /** Modelo por convención, con giro de cabeza y parpadeo. */
    public static <T extends Entity & GeoAnimatable> GenericGeoModel<T> blinking(String name) {
        GenericGeoModel<T> model = new GenericGeoModel<>(name, true);
        model.blinks = true;
        return model;
    }

    /** La textura que toca: la de ojos cerrados durante el parpadeo, o la misma. */
    protected static ResourceLocation withBlink(Entity entity, ResourceLocation texture) {
        if (!ClientConfig.faceExpressions() || !FaceExpression.blinking(entity.getId(), 0f)) return texture;
        return texture.withPath(path -> path.replace(".png", "_blink.png"));
    }

    /**
     * El giro hacia el jugador PISA el de la cabeza del clip. En una escena se suman: olisquear o apartar la cara es parte del gesto.
     */
    @Override
    public void setCustomAnimations(T animatable, long instanceId, AnimationState<T> state) {
        GeoBone head = animatable instanceof ZenkaiMasterEntity master && !master.shownClip().isEmpty()
                ? getAnimationProcessor().getBone("head") : null;
        if (head == null) {
            super.setCustomAnimations(animatable, instanceId, state);
            return;
        }
        float x = head.getRotX(), y = head.getRotY();
        super.setCustomAnimations(animatable, instanceId, state);
        head.setRotX(head.getRotX() + x);
        head.setRotY(head.getRotY() + y);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    @Override
    public ResourceLocation getModelResource(T animatable) {
        return modelRes;
    }

    @Override
    public ResourceLocation getTextureResource(T animatable) {
        var gesture = com.hmc.zenkai.client.face.MasterFaces.now(animatable);
        if (gesture != null && gesture.painted() != null) {
            return textureRes.withPath(path -> path.replace(".png", "_face_" + gesture.painted() + ".png"));
        }
        return blinks ? withBlink(animatable, textureRes) : textureRes;
    }

    @Override
    public ResourceLocation getAnimationResource(T animatable) {
        return animationRes;
    }

    @Override
    public RenderType getRenderType(T animatable, ResourceLocation texture) {
        // Opaco => comportamiento por defecto de GeckoLib (entityCutoutNoCull: recorta el alfa,
        // los huecos se ven y escribe profundidad). Translúcido => entityTranslucentCull.
        return translucent
                ? RenderType.entityTranslucentCull(texture)
                : super.getRenderType(animatable, texture);
    }
}