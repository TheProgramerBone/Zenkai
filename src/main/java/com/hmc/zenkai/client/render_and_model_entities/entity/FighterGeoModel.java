package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.client.render_and_model_entities.SkirtPose;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * Luchador humanoide con los clips de {@code zenkai_animations}, parpadeo y lo que cuelga del cuerpo. Los huesos de adorno son
 * opcionales y no llevan clip: aquí siguen a las piernas y a la cabeza.
 * <ul>
 *   <li>{@code faldonFrente/Derecho/Izquierdo}: placas de la armadura ({@link SkirtPose}).</li>
 *   <li>{@code capa}: la echa atrás el paso y nunca la atraviesa la pierna que va detrás.</li>
 *   <li>{@code melena}: hija de la cabeza, deshace su cabeceo para no clavarse en la espalda.</li>
 * </ul>
 */
public class FighterGeoModel<T extends Entity & GeoAnimatable> extends GenericGeoModel<T> {
    private static final String CAPE = "capa";
    private static final String HAIR = "melena";
    /** Se esconde bajo lo que ocupe la oreja ({@code #zenkai:covers_ear}, el scouter), igual que en los jugadores. */
    private static final String LEFT_EAR = "orejaIzquierda";
    /** Vuelo de la capa a paso de carrera, y su tope (radianes). */
    private static final float CAPE_SWING = 0.55f;
    private static final float CAPE_MAX = 1.2f;

    public FighterGeoModel(String name) {
        super(name, name, "zenkai_animations", true, false);
    }

    @Override
    public ResourceLocation getTextureResource(T animatable) {
        return withBlink(animatable, super.getTextureResource(animatable));
    }

    @Override
    public void setCustomAnimations(T animatable, long instanceId, AnimationState<T> state) {
        super.setCustomAnimations(animatable, instanceId, state);
        float trunk = rotX("torso") + rotX("waist");
        float right = rotX("right_leg") - trunk;
        float left = rotX("left_leg") - trunk;
        SkirtPose.apply(this, right, left);
        float walk = Mth.clamp(state.getLimbSwingAmount(), 0f, 1f);
        float back = Math.min(0f, Math.min(right, left));
        SkirtPose.set(this, CAPE, -Mth.clamp(Math.max(walk * CAPE_SWING, -back * 0.9f), 0f, CAPE_MAX));
        boolean earGear = animatable instanceof LivingEntity wearer && wearer.getItemBySlot(EquipmentSlot.HEAD).is(ModTags.Items.COVERS_EAR);
        getBone(LEFT_EAR).ifPresent(ear -> ear.setHidden(earGear));
        SkirtPose.set(this, HAIR, -rotX("head") - walk * 0.2f);
    }

    private float rotX(String bone) {
        return getBone(bone).map(GeoBone::getRotX).orElse(0f);
    }
}
