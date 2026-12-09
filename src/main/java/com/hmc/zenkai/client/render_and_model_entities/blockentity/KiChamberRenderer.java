package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.content.block.ChamberBlock;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * Renderer de la cámara de contención. Multibloque desde la 0.7.2 (ChamberBlock): cada pieza tiene block entity, pero
 * solo el del bloque guía (esquina de abajo, oeste y norte de una cámara formada) dibuja, y lo hace CELDA A CELDA: una
 * celda de 1x1x1 por bloque de la cámara, cada una un hueso del geo según su nivel (abajo, medio, arriba) y los lados
 * que dan al exterior (tools/gen_ki_chamber_model.py, «Cámara por CELDAS»). Nada se escala: una cámara de cualquier
 * tamaño tiene los píxeles a su tamaño real y sin paredes ni líneas entre piezas. El tamaño sale de los estados de bloque
 * (ChamberBlock.sizeAt), sin paquetes propios. Una pieza suelta se dibuja como una celda sola de 1x1x1 («one»).
 *
 * Cómo se pinta cada celda: se ocultan todos los huesos menos los de ella (su celda, su aro escáner si está en el suelo y
 * las hojas de la puerta si es del frente en el suelo) y se llama a render con la pose desplazada a su bloque. Las capas
 * (brillo, cristal, monitor, cebo) corren dentro de cada llamada y leen la celda actual en {@link #CELL}.
 */
public class KiChamberRenderer extends GeoBlockRenderer<KiContainmentChamberBlockEntity> {

    public static final int F = 1, B = 2, XM = 4, XP = 8;
    public enum Level { BOT, MID, TOP, ONE }

    /** La celda que se está pintando: la leen las capas. El render va en un solo hilo. */
    public static final class Cell {
        public Level level;
        public int mask;
        public int index;
        /** Esta celda lleva el monitor de la espalda (la columna del lado -x del fondo). */
        public boolean monitor;
        /** Base (centro de abajo) de la celda en el mundo. */
        public Vec3 base;
        public Direction facing;
    }
    public static final Cell CELL = new Cell();

    public KiChamberRenderer(Context context) {
        super(new KiChamberModel());
        addRenderLayer(new KiChamberGlowLayer(this));
        addRenderLayer(new KiChamberMonitorLayer(this));   // % del tanque en la espalda y en la tira del frente (P6.5)
        addRenderLayer(new KiChamberBaitLayer(this));   // el cebo en el suelo, antes del cristal
        addRenderLayer(new KiChamberGlassLayer(this));   // el cristal, siempre el último
    }

    /** {ancho, alto} a dibujar desde esta pieza, o null si no le toca dibujar (pieza de una cámara que no es el guía). */
    private static int[] drawSize(KiContainmentChamberBlockEntity be) {
        if (be.getLevel() == null) return new int[]{1, 2};
        BlockState st = be.getBlockState();
        if (!ChamberBlock.isFormed(st)) return new int[]{1, 1};
        BlockPos pos = be.getBlockPos();
        if (!ChamberBlock.controllerPos(be.getLevel(), pos).equals(pos)) return null;
        return ChamberBlock.sizeAt(be.getLevel(), pos);
    }

    @Override
    public void render(@NotNull KiContainmentChamberBlockEntity be, float partialTick, @NotNull PoseStack poseStack,
                       @NotNull MultiBufferSource buffers, int packedLight, int packedOverlay) {
        int[] size = drawSize(be);
        if (size == null || be.getLevel() == null) return;
        int w = size[0], h = size[1];
        boolean loose = !ChamberBlock.isFormed(be.getBlockState());
        Direction f = be.getBlockState().getValue(ChamberBlock.FACING);
        int fx = f.getStepX(), fz = f.getStepZ(), rx = -fz, rz = fx;   // «derecha» de quien mira al frente
        int maxA = Integer.MIN_VALUE, minA = Integer.MAX_VALUE, maxR = Integer.MIN_VALUE, minR = Integer.MAX_VALUE;
        for (int cx : new int[]{0, w - 1}) for (int cz : new int[]{0, w - 1}) {
            int a = cx * fx + cz * fz, r = cx * rx + cz * rz;
            maxA = Math.max(maxA, a); minA = Math.min(minA, a);
            maxR = Math.max(maxR, r); minR = Math.min(minR, r);
        }
        BakedGeoModel model = getGeoModel().getBakedModel(KiChamberModel.MODEL);
        BlockPos origin = be.getBlockPos();
        int index = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) for (int z = 0; z < w; z++, index++) {
            int a = x * fx + z * fz, r = x * rx + z * rz;
            // XM/XP son lados del GEO (-x/+x del .geo.json), no de quien mira: GeckoLib niega la x del geo, así que tras
            // el giro de GeoBlockRenderer el lado -x del geo cae hacia +r. Con los lados al revés (fallo visto en juego,
            // 2026-12-09) una cámara de 2 o 3 de ancho perdía la pared exterior de un costado y pintaba cristal, aro y
            // zócalo en las uniones de dentro; la 1x1 no lo enseña porque su máscara es simétrica.
            int mask = (a == maxA ? F : 0) | (a == minA ? B : 0) | (r == maxR ? XM : 0) | (r == minR ? XP : 0);
            Level lvl = loose ? Level.ONE : y == 0 ? Level.BOT : y == h - 1 ? Level.TOP : Level.MID;
            boolean monitor = !loose && (mask & B) != 0 && (mask & XM) != 0 && lvl != Level.MID;
            String cell = "c_" + lvl.name().toLowerCase() + "_" + (loose ? 15 : mask) + (monitor ? "_m" : "");
            String ring = y == 0 && (lvl == Level.BOT || lvl == Level.ONE) ? "anillo_" + (loose ? 15 : mask) : "";
            // UNA puerta por cámara (pedido del usuario: en las grandes, una sola entrada): dos hojas de esquina a esquina
            // del frente, que dibuja solo la celda del frente de abajo con el lado -x del geo exterior.
            boolean door = y == 0 && (mask & F) != 0 && (mask & XM) != 0;
            String sfx = w == 1 ? "_h" + h : "_w" + w + "_h" + h;
            String dl = "puerta_izq" + sfx, dr = "puerta_der" + sfx;
            for (GeoBone bone : model.topLevelBones()) {
                String n = bone.getName();
                bone.setHidden(!(n.equals(cell) || n.equals(ring) || (door && (n.equals(dl) || n.equals(dr)))));
            }
            BlockPos cellPos = origin.offset(x, y, z);
            CELL.level = lvl;
            CELL.mask = mask;
            CELL.index = index;
            CELL.monitor = monitor;
            CELL.base = Vec3.atBottomCenterOf(cellPos);
            CELL.facing = f;
            poseStack.pushPose();
            poseStack.translate(x, y, z);
            super.render(be, partialTick, poseStack, buffers,
                    LevelRenderer.getLightColor(be.getLevel(), cellPos), packedOverlay);
            poseStack.popPose();
        }
    }

    /**
     * Caja de render = la cámara entera (sin ampliarla, mirar solo la parte de arriba con el guía fuera de pantalla haría
     * desaparecer la cámara) con medio bloque de margen en horizontal: las hojas de la puerta, abiertas, sobresalen.
     */
    @Override
    public @NotNull AABB getRenderBoundingBox(@NotNull KiContainmentChamberBlockEntity be) {
        BlockPos p = be.getBlockPos();
        int[] size = drawSize(be);
        int w = size == null ? 1 : size[0], h = size == null ? 1 : size[1];
        double m = w * 0.5 + 0.25;   // la hoja de una puerta entera mide medio frente y, abierta, sobresale eso
        return new AABB(p.getX() - m, p.getY(), p.getZ() - m, p.getX() + w + m, p.getY() + h, p.getZ() + w + m);
    }
}
