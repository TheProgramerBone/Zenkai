package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.content.entity.namek.NamekianJob;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;

/**
 * Modelo del aldeano namekiano: el traje es el original para todos y cada oficio añade un emblema en la espalda
 * (textura {@code namekian_<oficio>.png}, generada por {@code tools/maqueta_namek_oficios.py}). Sin oficio, la textura base.
 */
public class NamekianGeoModel extends GenericGeoModel<NamekianEntity> {
    public NamekianGeoModel() {
        super("namekian", "namekian", "zenkai_animations", true, false);
    }

    @Override
    public ResourceLocation getTextureResource(NamekianEntity animatable) {
        NamekianJob job = animatable.getSyncedJob();
        String name = job == NamekianJob.NONE ? "namekian" : "namekian_" + job.id();
        return withBlink(animatable,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/" + name + ".png"));
    }

    /** Sin oficio niega con la cabeza: un vaivén de izquierda a derecha que se apaga sobre el giro normal de la cabeza. */
    @Override
    public void setCustomAnimations(NamekianEntity animatable, long instanceId, AnimationState<NamekianEntity> state) {
        super.setCustomAnimations(animatable, instanceId, state);
        if (animatable.isPraying()) pray(animatable);
        int t = animatable.headShakeTicks();
        if (t <= 0) return;
        var head = getAnimationProcessor().getBone("head");
        if (head == null) return;
        float partial = net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float age = 40 - (t - partial);
        head.setRotY(head.getRotY() + Mth.sin(age * 0.9f) * 0.5f * (t / 40f));
    }

    /**
     * Reunión en la plaza: alterna oración (manos juntas al frente, cabeza y torso inclinados) y alabanza (brazos en alto
     * que se mecen). El ciclo sale del tiempo de juego, así que el corro entero va a la vez.
     */
    private void pray(NamekianEntity animatable) {
        var bones = getAnimationProcessor();
        var rightArm = bones.getBone("right_arm");
        var leftArm = bones.getBone("left_arm");
        var waist = bones.getBone("waist");
        var head = bones.getBone("head");
        if (rightArm == null || leftArm == null || waist == null || head == null) return;
        float time = animatable.level().getGameTime()
                + net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        // 0 = oración, 1 = alabanza, con un paso suave entre las dos cada 6 segundos.
        float praise = Mth.clamp(Mth.sin(time * Mth.PI / 120f) * 3f + 0.5f, 0f, 1f);
        float sway = Mth.sin(time * 0.15f);
        float armX = Mth.lerp(praise, 1.15f, 2.75f + sway * 0.2f);
        float armZ = Mth.lerp(praise, 0.5f, -0.25f);
        rightArm.setRotX(armX);
        leftArm.setRotX(armX);
        rightArm.setRotZ(-armZ);
        leftArm.setRotZ(armZ);
        waist.setRotX(Mth.lerp(praise, -0.22f - 0.05f * sway, 0.05f));
        head.setRotX(Mth.lerp(praise, -0.45f, 0.35f));
    }
}
