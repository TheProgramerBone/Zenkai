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
        renderBait(be, w, f, poseStack, buffers);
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
     * Cebos (0.7.2; cuatro tipos y al fondo desde el 2026-12-09, pedido del usuario): un MONTÓN por tipo, en fila contra la
     * pared del FONDO (los animales que entran a comer avanzan hasta el fondo, como los ocupantes) y, a lo ancho, cada uno
     * en su tramo de la pared, en el orden de las ranuras visto desde la puerta (de izquierda a derecha). El montón crece
     * con la cantidad: 1 ítem con 1, uno más cada 9, 8 con 64 (sin dibujar nunca 64). Se dibuja aquí y no en una capa de
     * GeckoLib porque a esa la pose le llega ya girada por FACING y centrada en una celda; aquí la pose es la esquina
     * mínima de la cámara entera, sin girar.
     */
    private void renderBait(KiContainmentChamberBlockEntity be, int w, Direction f, PoseStack poseStack, MultiBufferSource buffers) {
        if (be.getLevel() == null) return;
        java.util.List<net.minecraft.world.item.ItemStack> piles = new java.util.ArrayList<>();
        for (net.minecraft.world.item.ItemStack b : be.baits()) if (!b.isEmpty()) piles.add(b);
        if (piles.isEmpty()) return;
        double fx = f.getStepX(), fz = f.getStepZ();
        // «Derecha» de quien está en la puerta mirando hacia DENTRO (mira hacia -f): (fz, -fx).
        double rx = fz, rz = -fx;
        double seg = (double) w / piles.size();
        float scale = (float) Math.min(0.42, seg * 0.62);
        // Del centro de la cámara al fondo, dejando sitio para el montón y la pared (1-2 px de grosor).
        double depth = w / 2.0 - (0.14 + scale * 0.7);
        double cx = w / 2.0 - fx * depth, cz = w / 2.0 - fz * depth;
        var renderer = net.minecraft.client.Minecraft.getInstance().getItemRenderer();
        for (int p = 0; p < piles.size(); p++) {
            net.minecraft.world.item.ItemStack bait = piles.get(p);
            double lat = -w / 2.0 + seg * (p + 0.5);
            double px = cx + rx * lat, pz = cz + rz * lat;
            int light = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().offset(
                    Math.max(0, Math.min(w - 1, (int) Math.floor(px))), 0, Math.max(0, Math.min(w - 1, (int) Math.floor(pz)))));
            int n = pileSize(bait.getCount());
            for (int i = 0; i < n; i++) {
                float[] o = PILE[i];
                // o[0] a lo ancho, o[1] hacia la puerta (positivo = se aleja de la pared), o[2] capa.
                double ox = px + (rx * o[0] + fx * o[1]) * scale;
                double oz = pz + (rz * o[0] + fz * o[1]) * scale;
                poseStack.pushPose();
                poseStack.translate(ox, 0.07 + o[2] * scale * 0.09, oz);
                poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180f - f.toYRot() + (i * 67 + p * 31) % 360));
                poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90f + (o[2] > 0 ? (i % 2 == 0 ? 12f : -10f) : 0f)));
                poseStack.scale(scale, scale, scale);
                renderer.renderStatic(bait, net.minecraft.world.item.ItemDisplayContext.FIXED, light,
                        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, poseStack, buffers, be.getLevel(),
                        (int) be.getBlockPos().asLong() + p * 8 + i);
                poseStack.popPose();
            }
        }
    }

    /** Ítems dibujados de un montón con {@code count} unidades: 1 con 1, uno más cada 9, 8 con 64. */
    public static int pileSize(int count) {
        return Math.max(1, Math.min(PILE.length, 1 + (count - 1) / 9));
    }

    /** Sitio de cada ítem del montón, en unidades del tamaño del ítem: {a lo ancho, hacia la puerta, capa}. Base de 4 y encima. */
    private static final float[][] PILE = {
            {0f, 0.15f, 0}, {0.45f, 0.25f, 0}, {-0.42f, 0.3f, 0}, {0.05f, 0.55f, 0},
            {0.2f, 0.25f, 1}, {-0.2f, 0.35f, 1}, {0.02f, 0.45f, 2}, {0.05f, 0.3f, 3}};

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
