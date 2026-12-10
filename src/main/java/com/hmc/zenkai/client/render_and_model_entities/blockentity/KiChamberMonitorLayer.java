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
 * Lecturas pintadas sobre la cámara de contención. Tres sitios, los tres en una sola pasada por celda:
 * <ul>
 *   <li><b>Monitor de la espalda</b> (opción C del cupo, aprobada por el usuario el 2026-12-09; antes, P6.5, el % con un
 *       medidor): el PLANO de las columnas en grande y, debajo, una barra fina con el nivel del tanque. El % pasó a la
 *       pantalla de la máquina. Gris = libre, ámbar = alguien de pie o fijado esperando, color del tipo de Ki = cargando y
 *       el mismo más oscuro = ya terminó (espera a que acaben los demás). El plano se ve como lo ve quien mira el monitor
 *       desde atrás: abajo la fila del fondo (la más cercana) y arriba la de la puerta.</li>
 *   <li><b>Ranura del frente</b> (P6.5): el nivel del tanque en la tira de abajo.</li>
 *   <li><b>Tira de luz de la puerta</b> (maqueta 04 del cupo): una franja en la tapa del frente, de poste a poste. Verde =
 *       libre y abierta, ámbar = alguien de pie o esperando con la puerta abierta, color del Ki = trabajando (cerrada con
 *       gente), apagada = cerrada y vacía.</li>
 * </ul>
 *
 * CENTRADO (regla del usuario): la pantalla trasera ocupa 6..25 del panel 3..28 y su interior 7..24 x 11..29; el plano
 * va en 9..22 x 12..25 (14 x 14) y la barra en 9..22 x 27..28: 2 texeles de margen a los lados, 1 arriba y 1 abajo. Con
 * 1, 2 o 3 columnas de ancho las casillas miden 14, 6 + 2 + 6 y 4 + 1 + 4 + 1 + 4: siempre llenan los 14 exactos.
 * La tira de la puerta va en las filas 2..3 de la tapa (filas 0..5 de la pintura del frente) y, a lo ancho, de la
 * columna 6 a la 25 en una celda de esquina (los postes ocupan 0..3 y 28..31; 2 de margen) y entera en las de en medio.
 *
 * GEOMETRÍA: en una capa de GeckoLib la matriz ya está en el centro de la base del bloque y girada según FACING, en
 * bloques. La espalda es la cara z = +0,5 y el frente z = −0,5; la pintura de cada celda tiene 32 filas por bloque.
 * Las columnas se cuentan como las ve quien mira la cara: desde atrás, de −x a +x; desde delante, de +x a −x (la
 * columna 0 del frente es el lado −x del geo, XM).
 */
public class KiChamberMonitorLayer extends GeoRenderLayer<KiContainmentChamberBlockEntity> {

    private static final int PLAN_X = 9, PLAN_Y = 12, PLAN_SIZE = 14;
    private static final int BAR_X = 9, BAR_Y = 27, BAR_W = 14, BAR_H = 2;
    private static final int SLOT_X = 18, SLOT_Y = 59, SLOT_W = 8;
    private static final int STRIP_Y = 2, STRIP_H = 2, STRIP_EDGE = 6;
    /** Casilla libre, pista vacía de la barra, ámbar de «de pie» y tira apagada. */
    private static final int FREE = 0xFF3A4250, TRACK = 0xFF1A202C, AMBER = 0xFFE6B428, OFF = 0xFF2A3038;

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
        int[] plan = be.displayPlan();
        // Color de «cargando»: el del Ki que sale ahora (brillo de la cámara); si no hay, el del tanque.
        KiEnergyType working = be.glowType() != null ? be.glowType() : type;
        int[] work = ramp(working);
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
            int w = width(be);
            int gap = w == 1 ? 0 : w == 2 ? 2 : 1;
            int size = (PLAN_SIZE - gap * (w - 1)) / w;
            for (int row = 0; row < w; row++) for (int col = 0; col < w; col++) {
                // Desde atrás: arriba la fila de la puerta (fila 0 del plano) y la izquierda/derecha al revés que desde la puerta.
                int state = plan[row * w + (w - 1 - col)];
                MachineMonitor.rect(vc, p, PLAN_X + col * (size + gap), PLAN_Y + row * (size + gap), size, size, cellColor(state, work));
            }
            // Relleno y pista SIN solaparse: van en el mismo plano y, uno encima del otro, se peleaban por la profundidad
            // (z-fighting: el relleno salía a motas; captura del usuario 2026-12-09). La pista solo cubre la parte vacía.
            int fill = MonitorLayout.cells(pct, BAR_W);
            if (fill > 0) {
                MachineMonitor.rect(vc, p, BAR_X, BAR_Y, fill, 1, ramp[0]);
                MachineMonitor.rect(vc, p, BAR_X, BAR_Y + 1, fill, 1, ramp[1]);
            }
            MachineMonitor.rect(vc, p, BAR_X + fill, BAR_Y, BAR_W - fill, BAR_H, TRACK);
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

        // Tira de luz de la puerta: en la tapa de cada celda de arriba del frente (la tapa es la cara de arriba de la celda:
        // filas 0..5 bajo y = 1).
        if (cell.level == KiChamberRenderer.Level.TOP && (cell.mask & KiChamberRenderer.F) != 0
                && MachineMonitor.allow(MachineMonitor.key(cellPos, 2), cell.base.add(facing.getStepX() * 0.5, 0.9, facing.getStepZ() * 0.5), normal(facing))) {
            if (vc == null) vc = bufferSource.getBuffer(MachineMonitor.renderType());
            MachineMonitor.Plane p = new MachineMonitor.Plane(poseStack.last(),
                    new Vector3f(0.5f, 1f, -0.5f - MachineMonitor.LIFT),
                    new Vector3f(-1f / 32f, 0f, 0f), new Vector3f(0f, -1f / 32f, 0f), new Vector3f(0f, 0f, -1f));
            int x0 = (cell.mask & KiChamberRenderer.XM) != 0 ? STRIP_EDGE : 0;
            int x1 = (cell.mask & KiChamberRenderer.XP) != 0 ? 31 - STRIP_EDGE : 31;
            MachineMonitor.rect(vc, p, x0, STRIP_Y, x1 - x0 + 1, STRIP_H, doorColor(be.isOpen(), plan, work));
        }
    }

    /** Ancho de la cámara formada (columnas por lado), de los estados de bloque como el renderer. */
    private static int width(KiContainmentChamberBlockEntity be) {
        if (be.getLevel() == null) return 1;
        int[] size = com.hmc.zenkai.content.block.ChamberBlock.sizeAt(be.getLevel(), be.getBlockPos());
        return Math.max(1, Math.min(com.hmc.zenkai.feature.chamber.ChamberFormation.MAX_WIDTH, size[0]));
    }

    private static int cellColor(int state, int[] work) {
        return switch (state) {
            case KiContainmentChamberBlockEntity.PLAN_STANDING -> AMBER;
            case KiContainmentChamberBlockEntity.PLAN_WORKING -> work[0];
            case KiContainmentChamberBlockEntity.PLAN_DONE -> work[1];
            default -> FREE;
        };
    }

    /** Verde libre y abierta, ámbar con alguien de pie o esperando, Ki trabajando (cerrada con gente), apagada si no. */
    private static int doorColor(boolean open, int[] plan, int[] work) {
        boolean someone = false, standing = false;
        for (int s : plan) {
            if (s != KiContainmentChamberBlockEntity.PLAN_FREE) someone = true;
            if (s == KiContainmentChamberBlockEntity.PLAN_STANDING) standing = true;
        }
        if (open) return standing ? AMBER : ZenkaiTechPalette.LED_GREEN;
        return someone ? work[0] : OFF;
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
