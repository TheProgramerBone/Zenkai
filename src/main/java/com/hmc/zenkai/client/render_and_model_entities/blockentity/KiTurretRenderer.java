package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.KiMachineBlock;
import com.hmc.zenkai.content.block.LensLook;
import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.NotNull;

/**
 * Cabezal giratorio de la torreta de ki (0.7.2, §3.8). El modelo de bloque es solo la base; aquí se pinta el cabezal
 * ({@code block/ki_turret_head_<lente>}, generado por tools/gen_base_machines.py) girado hacia el objetivo que manda el
 * servidor, con retroceso de {@link #RECOIL_TICKS} ticks al disparar. Sin objetivo vuelve al frente del bloque.
 *
 * Solo cliente y sin estado en el servidor. Rendimiento: un modelo horneado por torreta; a más de {@link #TRACK_RANGE}
 * bloques de la cámara el cabezal deja de seguir al objetivo (se queda como estaba), y el renderer se dibuja hasta
 * {@link #VIEW_DISTANCE} bloques: más allá de la distancia por defecto de un BER (64) el cabezal desaparecería y la torreta
 * se vería descabezada. Topes fijos en código (regla de topes de rendimiento).
 */
public class KiTurretRenderer implements BlockEntityRenderer<KiTurretBlockEntity> {

    /** Más lejos de esto, el cabezal no sigue al objetivo. */
    private static final double TRACK_RANGE = 48;
    private static final int VIEW_DISTANCE = 128;
    private static final int RECOIL_TICKS = 4;
    /** Cuánto retrocede (bloques) en el instante del disparo. */
    private static final float RECOIL_DEPTH = 1.5f / 16f;
    /** Velocidad de giro: fracción del ángulo que falta recorrida por segundo (persecución exponencial). */
    private static final float TURN_RATE = 9f;
    /**
     * Centro de giro del cabezal en el modelo (x 8, y 11, z 8 de 16: el centro del bloque y del cuerpo del cabezal). Con
     * el cabezal en z 5..13 y el pivote en 9, los cañones asomaban fuera del bloque al girar (2026-12-08).
     */
    private static final float PIVOT_X = 0.5f, PIVOT_Z = 0.5f;

    private static final ModelResourceLocation[] HEADS = new ModelResourceLocation[LensLook.values().length];
    static {
        for (LensLook l : LensLook.values()) {
            HEADS[l.ordinal()] = ModelResourceLocation.standalone(
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "block/ki_turret_head_" + l.getSerializedName()));
        }
    }

    public KiTurretRenderer(BlockEntityRendererProvider.Context ctx) { }

    /** El cabezal de la lente puesta en {@code state} (también para el dibujo de las caras en la pestaña de puertos). */
    public static BakedModel headModel(BlockState state) {
        LensLook lens = state.hasProperty(LensLook.PROPERTY) ? state.getValue(LensLook.PROPERTY) : LensLook.NONE;
        return Minecraft.getInstance().getModelManager().getModel(HEADS[lens.ordinal()]);
    }

    @Override
    public void render(@NotNull KiTurretBlockEntity be, float partialTick, @NotNull PoseStack pose,
                       @NotNull MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        com.hmc.zenkai.client.fx.GpuProfiler.begin(com.hmc.zenkai.client.fx.GpuProfiler.Stage.TURRET_HEAD);
        BlockState state = be.getBlockState();
        Direction facing = state.hasProperty(KiMachineBlock.FACING) ? state.getValue(KiMachineBlock.FACING) : Direction.NORTH;

        // Ángulo deseado: hacia el objetivo, o al frente en reposo.
        float restYaw = yawTowards(facing.getStepX(), facing.getStepZ());
        float wantYaw = restYaw, wantPitch = 0;
        Vec3 center = Vec3.atLowerCornerOf(be.getBlockPos()).add(PIVOT_X, KiTurretBlockEntity.MUZZLE_Y, PIVOT_Z);
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        boolean near = cam.distanceToSqr(center) <= TRACK_RANGE * TRACK_RANGE;
        Entity target = be.clientTarget() >= 0 ? be.getLevel().getEntity(be.clientTarget()) : null;
        if (target != null) {
            Vec3 aim = target.getPosition(partialTick).add(0, target.getBbHeight() * 0.5, 0).subtract(center);
            wantYaw = yawTowards(aim.x, aim.z);
            wantPitch = (float) Math.toDegrees(Math.atan2(aim.y, Math.sqrt(aim.x * aim.x + aim.z * aim.z)));
        }

        // Persecución exponencial por tiempo real (no por tick: el renderer no tiene tick de cliente).
        long now = System.nanoTime();
        if (Float.isNaN(be.renderYaw)) {
            be.renderYaw = wantYaw;
            be.renderPitch = wantPitch;
        } else if (near) {
            float dt = Math.min(0.1f, (now - be.renderNanos) / 1.0e9f);
            float k = Math.min(1f, dt * TURN_RATE);
            be.renderYaw += Mth.wrapDegrees(wantYaw - be.renderYaw) * k;
            be.renderPitch += (wantPitch - be.renderPitch) * k;
        }
        be.renderNanos = now;

        float sinceShot = be.ticksSinceShot(be.getLevel().getGameTime()) + partialTick;
        float recoil = sinceShot < RECOIL_TICKS ? RECOIL_DEPTH * (1f - sinceShot / RECOIL_TICKS) : 0f;

        BakedModel model = headModel(state);
        int lit = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above());
        pose.pushPose();
        pose.translate(PIVOT_X, KiTurretBlockEntity.MUZZLE_Y, PIVOT_Z);
        pose.mulPose(Axis.YP.rotationDegrees(be.renderYaw));
        pose.mulPose(Axis.XP.rotationDegrees(be.renderPitch));
        pose.translate(0, 0, recoil);
        pose.translate(-PIVOT_X, -KiTurretBlockEntity.MUZZLE_Y, -PIVOT_Z);
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(),
                buffers.getBuffer(RenderType.cutout()), state, model, 1f, 1f, 1f, lit, overlay, ModelData.EMPTY,
                RenderType.cutout());
        pose.popPose();
        com.hmc.zenkai.client.fx.GpuProfiler.end(com.hmc.zenkai.client.fx.GpuProfiler.Stage.TURRET_HEAD);
    }

    /**
     * Giro en Y (grados) que lleva los cañones del modelo (dibujados hacia -Z, el norte) a apuntar a (dx, dz):
     * R_y(θ)·(0,0,-1) = (-sin θ, -cos θ).
     */
    private static float yawTowards(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, -dz));
    }

    @Override public int getViewDistance() { return VIEW_DISTANCE; }

    /** Registra los cinco cabezales como modelos sueltos (no salen de ningún blockstate). */
    @EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
    public static final class Models {
        private Models() {}

        @SubscribeEvent
        public static void onRegisterAdditional(ModelEvent.RegisterAdditional event) {
            for (ModelResourceLocation m : HEADS) event.register(m);
        }
    }
}
