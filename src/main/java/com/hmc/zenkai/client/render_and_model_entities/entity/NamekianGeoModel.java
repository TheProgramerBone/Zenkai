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
        else if (animatable.isWorking()) work(animatable);
        else if (!animatable.getBubble().isEmpty()) talk(animatable);
        int t = animatable.headShakeTicks();
        if (t <= 0) return;
        var head = getAnimationProcessor().getBone("head");
        if (head == null) return;
        float partial = net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float age = 40 - (t - partial);
        head.setRotY(head.getRotY() + Mth.sin(age * 0.9f) * 0.5f * (t / 40f));
    }

    /** Charla: acompaña lo que dice con la mano derecha; en el intercambio la tiende con el objeto. */
    private void talk(NamekianEntity e) {
        var right = getAnimationProcessor().getBone("right_arm");
        if (right == null) return;
        float age = e.bubbleAge(net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        float in = Mth.clamp(age / 6f, 0f, 1f);
        in = in * in * (3f - 2f * in);
        if (e.isGiving()) {
            right.setRotX(Mth.lerp(in, right.getRotX(), 1.3f));
            right.setRotZ(Mth.lerp(in, right.getRotZ(), 0f));
        } else {
            right.setRotX(Mth.lerp(in, right.getRotX(), 0.75f + 0.2f * Mth.sin(age * 0.35f)));
            right.setRotZ(Mth.lerp(in, right.getRotZ(), 0.12f * Mth.sin(age * 0.22f)));
        }
    }

    /**
     * Gesto de cada oficio, por código como la oración. Signos de GeckoLib: brazo positivo = hacia delante; cintura negativa =
     * inclinado hacia delante. El desfase por entidad evita que dos vecinos trabajen al compás.
     */
    private void work(NamekianEntity e) {
        var bones = getAnimationProcessor();
        var right = bones.getBone("right_arm");
        var left = bones.getBone("left_arm");
        var waist = bones.getBone("waist");
        var head = bones.getBone("head");
        if (right == null || left == null || waist == null || head == null) return;
        float time = e.tickCount + e.getId() * 7f
                + net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        switch (e.getSyncedJob()) {
            case FARMER -> {   // agachado, escarda con las dos manos alternas
                float s = Mth.sin(time * 0.35f);
                waist.setRotX(-0.55f - 0.06f * s);
                right.setRotX(0.95f + 0.35f * s);
                left.setRotX(0.95f - 0.35f * s);
                right.setRotZ(-0.15f);
                left.setRotZ(0.15f);
                head.setRotX(0.1f);
            }
            case BUILDER -> {   // empuja la piedra contra la sierra con las dos manos
                float s = Mth.sin(time * 0.25f);
                waist.setRotX(-0.18f - 0.1f * s);
                right.setRotX(1.15f + 0.25f * s);
                left.setRotX(1.15f + 0.25f * s);
                right.setRotZ(0.22f);
                left.setRotZ(-0.22f);
                head.setRotX(-0.25f);
            }
            case MINER -> {   // sujeta con la izquierda y afila con pasadas cortas de la derecha
                float s = Mth.sin(time * 0.7f);
                waist.setRotX(-0.2f);
                left.setRotX(1.05f);
                left.setRotZ(-0.3f);
                right.setRotX(1.2f + 0.18f * s);
                right.setRotY(0.3f * s);
                head.setRotX(-0.3f);
            }
            case SAGE -> {   // lee con el libro abierto; cada pocos segundos pasa la página
                float page = (time % 90f) / 14f, turn = page < 1f ? Mth.sin(page * Mth.PI) : 0f;
                waist.setRotX(-0.08f);
                left.setRotX(1.0f);
                left.setRotZ(-0.25f);
                right.setRotX(1.0f + 0.25f * turn);
                right.setRotZ(0.25f - 0.1f * turn);
                right.setRotY(0.8f * turn);
                head.setRotX(-0.35f);
                head.setRotY(Mth.sin(time * 0.07f) * 0.18f);
            }
            case NONE -> { }
        }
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
