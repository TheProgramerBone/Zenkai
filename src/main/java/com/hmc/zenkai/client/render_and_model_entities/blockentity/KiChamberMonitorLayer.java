package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.telemetry.MonitorLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Monitor de la cámara de contención (P6.5, maqueta aprobada por el usuario el 2026-11-29): el % del tanque en la
 * pantalla de la espalda (antes, una rejilla) con un medidor que se llena del color del tipo de Ki, y el mismo nivel en
 * la ranura de la tira del frente (la espalda suele quedar contra una pared).
 *
 * CENTRADO (regla del usuario): la pantalla ocupa 6..25 del panel 3..28 (centro 15,5) y su interior 7..24 x 11..29;
 * la cifra va en las filas 13..17 centrada al texel (anchos pares gracias al «%» de 4), y el medidor en 9..22 x 20..27,
 * con 2 texeles de margen en los cuatro lados (== MON_GAUGE de tools/gen_ki_chamber_model.py).
 *
 * GEOMETRÍA: en una capa de GeckoLib la matriz ya está en el centro de la base del bloque y girada según FACING, en
 * bloques. La espalda es la cara z = +0,5 del cubo trasero y la pintura de 64 filas cubre los 2 bloques de alto
 * (fila r → y = 2 − r/32). El frente de la base es z = −0,5 y su ranura de lectura, la fila 59, columnas 18..25.
 * Las columnas se cuentan como las ve quien mira la cara: desde atrás, de −x a +x; desde delante, de +x a −x.
 */
public class KiChamberMonitorLayer extends GeoRenderLayer<KiContainmentChamberBlockEntity> {

    private static final int TEXT_Y = 13;
    private static final int GAUGE_X = 9, GAUGE_Y = 20, GAUGE_W = 14, GAUGE_H = 8;
    private static final int SLOT_X = 18, SLOT_Y = 59, SLOT_W = 8;

    public KiChamberMonitorLayer(GeoRenderer<KiContainmentChamberBlockEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, KiContainmentChamberBlockEntity be, BakedGeoModel bakedModel,
                       RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        KiChamberRenderer.Cell cell = KiChamberRenderer.CELL;
        if (cell.level == KiChamberRenderer.Level.ONE || cell.base == null) return;   // pieza suelta: inerte, sin lectura
        Direction facing = cell.facing;
        net.minecraft.core.BlockPos cellPos = net.minecraft.core.BlockPos.containing(cell.base);
        int pct = be.displayPercent();
        KiEnergyType type = be.displayType();
        int[] ramp = ramp(type);
        VertexConsumer vc = null;

        // Espalda: UN monitor por cámara, en la celda de arriba de la columna del fondo con el monitor pintado. La pintura
        // de esa celda es la mitad de arriba (filas 0..31): la fila r queda en y = 1 - r/32 de la celda.
        Direction back = facing.getOpposite();
        if (cell.monitor && cell.level == KiChamberRenderer.Level.TOP
                && MachineMonitor.allow(MachineMonitor.key(cellPos, 0), cell.base.add(back.getStepX() * 0.5, 0.36, back.getStepZ() * 0.5), normal(back))) {
            vc = bufferSource.getBuffer(MachineMonitor.renderType());
            MachineMonitor.Plane p = new MachineMonitor.Plane(poseStack.last(),
                    new Vector3f(-0.5f, 1f, 0.5f + MachineMonitor.LIFT),
                    new Vector3f(1f / 32f, 0f, 0f), new Vector3f(0f, -1f / 32f, 0f), new Vector3f(0f, 0f, 1f));
            MachineMonitor.text(vc, p, MonitorLayout.glyphs(pct + "%"), MonitorLayout.chamberStart(pct), TEXT_Y, MonitorLayout.GAP,
                    type == null || pct == 0 ? ZenkaiTechPalette.DIM_ON_SCREEN : ramp[0]);
            int fill = MonitorLayout.cells(pct, GAUGE_H);
            if (fill > 0) {
                MachineMonitor.rect(vc, p, GAUGE_X, GAUGE_Y + GAUGE_H - fill, GAUGE_W, 1, ramp[0]);
                MachineMonitor.rect(vc, p, GAUGE_X, GAUGE_Y + GAUGE_H - fill + 1, GAUGE_W, fill - 1, ramp[1]);
            }
        }

        // Frente: el mismo nivel en la ranura de la tira del frente de abajo (la pintura de abajo es la mitad de abajo: la
        // fila 59 queda en y = 2 - r/32, como siempre). UNA ranura por cámara, en la celda con el lado -x del geo exterior:
        // solo esa pintura la lleva (tools/gen_ki_chamber_model.py; repetida por celda marcaba cada bloque).
        int slot = MonitorLayout.cells(pct, SLOT_W);
        if (slot > 0 && cell.level == KiChamberRenderer.Level.BOT && (cell.mask & KiChamberRenderer.F) != 0
                && (cell.mask & KiChamberRenderer.XM) != 0
                && MachineMonitor.allow(MachineMonitor.key(cellPos, 1), cell.base.add(facing.getStepX() * 0.5, 0.14, facing.getStepZ() * 0.5), normal(facing))) {
            if (vc == null) vc = bufferSource.getBuffer(MachineMonitor.renderType());
            MachineMonitor.Plane p = new MachineMonitor.Plane(poseStack.last(),
                    new Vector3f(0.5f, 2f, -0.5f - MachineMonitor.LIFT),
                    new Vector3f(-1f / 32f, 0f, 0f), new Vector3f(0f, -1f / 32f, 0f), new Vector3f(0f, 0f, -1f));
            MachineMonitor.rect(vc, p, SLOT_X, SLOT_Y, slot, 1, ramp[1]);
        }
    }

    private static Vector3f normal(Direction d) {
        return new Vector3f(d.getStepX(), 0f, d.getStepZ());
    }

    /** {claro, medio} del tipo de Ki (rampas de la regla R8); vacío, el Base. */
    private static int[] ramp(@Nullable KiEnergyType type) {
        if (type == null) return new int[]{ZenkaiTechPalette.KI_BASE_HI, ZenkaiTechPalette.KI_BASE};
        return switch (type) {
            case BASE -> new int[]{ZenkaiTechPalette.KI_BASE_HI, ZenkaiTechPalette.KI_BASE};
            case SUPER -> new int[]{ZenkaiTechPalette.KI_SUPER_HI, ZenkaiTechPalette.KI_SUPER};
            case DIVINE -> new int[]{ZenkaiTechPalette.KI_DIVINE_HI, ZenkaiTechPalette.KI_DIVINE};
            case LEGENDARY -> new int[]{ZenkaiTechPalette.KI_LEGENDARY_HI, ZenkaiTechPalette.KI_LEGENDARY};
        };
    }
}
