package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.client.fx.DragonBallsAwayFx;
import com.hmc.zenkai.content.blockentity.AllDragonBalls.AllDragonBallsEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.renderer.GeoBlockRenderer;
import software.bernie.geckolib.util.RenderUtil;

import java.util.Map;
import java.util.IdentityHashMap;

/** Las siete esferas fundidas. Al marcharse (clip «away») dice a {@link DragonBallsAwayFx} dónde está cada una para que lleve su luz. */
public class AllDragonBallsRenderer extends GeoBlockRenderer<AllDragonBallsEntity> {
    private static final String BALL = "esfera_";
    /** Centro de cada bola en su modelo: los pivotes no valen, en el de la Tierra son todos el mismo. Por identidad: los huesos
     *  de la Tierra y de Namek se llaman igual. */
    private final Map<GeoBone, Vector3f> centers = new IdentityHashMap<>();

    public AllDragonBallsRenderer(Context context) {
        super(new AllDragonBallsModel());
    }

    /** Suben 14 bloques y salen a 22: con la caja del bloque desaparecían al levantar la vista para seguirlas. */
    @Override
    public @NotNull AABB getRenderBoundingBox(@NotNull AllDragonBallsEntity be) {
        return isLeaving(be) ? new AABB(be.getBlockPos()).inflate(26) : new AABB(be.getBlockPos()).inflate(1);
    }

    private boolean isLeaving(AllDragonBallsEntity be) {
        for (AnimationController<?> c : be.getAnimatableInstanceCache().getManagerForId(getInstanceId(be)).getAnimationControllers().values()) {
            if (c.isPlayingTriggeredAnimation()) return true;
        }
        return false;
    }

    /** Aquí la matriz ya lleva la pose del hueso y se aplica tal cual a los vértices del modelo. */
    @Override
    public void renderCubesOfBone(PoseStack poseStack, GeoBone bone, VertexConsumer buffer, int packedLight, int packedOverlay, int colour) {
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, colour);
        if (!bone.getName().startsWith(BALL) || !isLeaving(this.animatable)) return;
        Vector3f c = new Vector3f(centers.computeIfAbsent(bone, AllDragonBallsRenderer::center));
        Matrix4f local = RenderUtil.invertAndMultiplyMatrices(new Matrix4f(poseStack.last().pose()), this.blockRenderTranslations);
        local.transformPosition(c);
        int ball = bone.getName().charAt(BALL.length()) - '1';
        DragonBallsAwayFx.track(this.animatable.getBlockPos(), ball, Vec3.atLowerCornerOf(this.animatable.getBlockPos()).add(c.x, c.y, c.z));
    }

    private static Vector3f center(GeoBone bone) {
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
        grow(bone, min, max);
        return min.add(max).mul(0.5f);
    }

    private static void grow(GeoBone bone, Vector3f min, Vector3f max) {
        for (GeoCube cube : bone.getCubes()) {
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                for (GeoVertex v : quad.vertices()) { min.min(v.position()); max.max(v.position()); }
            }
        }
        for (GeoBone child : bone.getChildBones()) grow(child, min, max);
    }
}
