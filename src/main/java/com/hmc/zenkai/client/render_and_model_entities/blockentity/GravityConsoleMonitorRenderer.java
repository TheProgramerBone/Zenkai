package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.content.block.GravityChamberBlock;
import com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity;
import com.hmc.zenkai.feature.telemetry.MonitorLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Monitor del atril de la consola de gravedad (P6.5): la g de verdad sobre la pantalla del panel inclinado, que antes
 * llevaba un «×10» pintado en la textura fuera cual fuera la g (la textura trae ahora la pantalla vacía,
 * tools/gen_gravity_chamber_textures.py).
 *
 * Qué enseña (maqueta aprobada por el usuario el 2026-11-29):
 *   - activa: la g que genera, en cian claro, con la esfera delante y una barra de esa g frente al tope de la mejora;
 *   - parada (apagada, sin sala, sin mejora o sin energía): la g ELEGIDA en cian oscuro, sin barra;
 *   - de ×100 en adelante la esfera no cabe y se omite.
 * CENTRADO (regla del usuario: simetría y centrado): el interior mide 18×11 texeles. Esfera (5) + 2 + «x25» (11) = 18;
 * «x5» con esfera = 14 y «x500» sin esfera (sin hueco tras la «x») = 14: márgenes iguales, siempre al texel. La barra
 * mide 16 con 1 de margen a cada lado, y queda 1 fila libre arriba y abajo.
 *
 * GEOMETRÍA (== models/block/gravity_chamber.json): elemento [2,10,3]-[14,12,13] girado −22,5° en X sobre (8,10,3); la
 * cara de arriba (y = 12) usa la uv [2,3,14,13] de la textura de 32 con "rotation": 180, así que el texel (tx, ty) cae en
 * x = 16 − tx/2, z = 16 − ty/2 (en píxeles de modelo). El blockstate gira el modelo y = 90/180/270 según FACING.
 */
public class GravityConsoleMonitorRenderer implements BlockEntityRenderer<GravityChamberBlockEntity> {

    /** Interior de la pantalla en la textura (incluidos). */
    private static final int TEXT_Y = 10, BAR_X = 8, BAR_Y = 17, BAR_W = 16;

    private static final int DIM = 0xFF0082A5, MID = 0xFF00BEE6, BRIGHT = 0xFF5CD4E8;   // la rampa cian del atril (== gen_gravity_chamber_textures.py)

    public GravityConsoleMonitorRenderer(BlockEntityRendererProvider.Context ctx) { }

    @Override
    public void render(@NotNull GravityChamberBlockEntity be, float partialTick, @NotNull PoseStack ps,
                       @NotNull MultiBufferSource buffers, int light, int overlay) {
        Direction facing = be.getBlockState().hasProperty(GravityChamberBlock.FACING)
                ? be.getBlockState().getValue(GravityChamberBlock.FACING) : Direction.NORTH;
        float yRot = switch (facing) { case EAST -> 90f; case SOUTH -> 180f; case WEST -> 270f; default -> 0f; };

        // Normal y centro de la pantalla en el mundo, para el presupuesto (cara de frente y distancia). El centro es el
        // texel (16, 14) = punto (8, 12, 9) del modelo, girado como el elemento y después como el blockstate.
        Quaternionf tilt = new Quaternionf().rotationX((float) Math.toRadians(-22.5));
        Quaternionf turn = new Quaternionf().rotationY((float) Math.toRadians(-yRot));
        Vector3f normal = turn.transform(tilt.transform(new Vector3f(0f, 1f, 0f)));
        Vector3f c = tilt.transform(new Vector3f(0f, 2f, 6f)).add(8f, 10f, 3f);   // (8,12,9) − origen, girado, + origen
        c = turn.transform(c.sub(8f, 0f, 8f)).add(8f, 0f, 8f).div(16f);
        Vec3 center = Vec3.atLowerCornerOf(be.getBlockPos()).add(c.x(), c.y(), c.z());
        if (!MachineMonitor.allow(MachineMonitor.key(be.getBlockPos(), 0), center, normal)) return;

        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-yRot));
        ps.translate(-0.5, 0, -0.5);
        ps.translate(8 / 16f, 10 / 16f, 3 / 16f);
        ps.mulPose(Axis.XP.rotationDegrees(-22.5f));
        ps.translate(-8 / 16f, -10 / 16f, -3 / 16f);

        MachineMonitor.Plane p = new MachineMonitor.Plane(ps.last(),
                new Vector3f(1f, 12f / 16f + MachineMonitor.LIFT, 1f),
                new Vector3f(-1f / 32f, 0f, 0f), new Vector3f(0f, 0f, -1f / 32f), new Vector3f(0f, 1f, 0f));
        VertexConsumer vc = buffers.getBuffer(MachineMonitor.renderType());

        boolean on = be.isActive();
        int g = on ? be.monitorEffectiveG() : be.monitorTargetG();
        int ink = on ? BRIGHT : DIM;
        // Composición y centrado: MonitorLayout (común; los gametests comprueban los márgenes iguales).
        int[] digits = MonitorLayout.glyphs(Integer.toString(g));
        int x = MonitorLayout.consoleStart(g);
        if (MonitorLayout.consoleSphere(g)) {
            MachineMonitor.glyph(vc, p, MonitorLayout.G_SPHERE, x, TEXT_Y, ink);
            x += MonitorLayout.width(MonitorLayout.G_SPHERE) + MonitorLayout.CONSOLE_SPHERE_GAP;
        }
        MachineMonitor.glyph(vc, p, MonitorLayout.G_X, x, TEXT_Y, ink);
        x += MonitorLayout.width(MonitorLayout.G_X) + MonitorLayout.consoleXGap(g);
        MachineMonitor.text(vc, p, digits, x, TEXT_Y, MonitorLayout.GAP, ink);

        if (on) {
            int max = Math.max(1, be.monitorMaxG());
            int fill = Math.max(1, Math.min(BAR_W, Math.round(BAR_W * g / (float) max)));
            // Sin solapar quads en el mismo plano (parpadearían): lleno + resto apagado, uno al lado del otro.
            MachineMonitor.rect(vc, p, BAR_X + fill, BAR_Y, BAR_W - fill, 2, DIM);
            MachineMonitor.rect(vc, p, BAR_X, BAR_Y, fill, 1, BRIGHT);
            MachineMonitor.rect(vc, p, BAR_X, BAR_Y + 1, fill, 1, MID);
        }
        ps.popPose();
    }
}
