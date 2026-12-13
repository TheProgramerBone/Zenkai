package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.content.block.ChamberBlock;
import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4f;

/**
 * Fluido que llena el tanque de recuperación (0.7.2): sube mientras la máquina se llena, se queda arriba mientras cura y
 * baja al vaciarse. Lo dibuja solo el guía de la cámara formada, como una caja dentro de toda la cavidad (1 px de pared).
 * La altura no viaja cada tick: el servidor manda el tramo del ciclo con su hora de inicio y su duración
 * ({@link RecoveryTankBlockEntity#fluidFraction}) y aquí se interpola por fotograma.
 */
public class RecoveryTankFluidRenderer implements BlockEntityRenderer<RecoveryTankBlockEntity> {

    /** Pared del tanque (1 px) más una pizca para no pelear en profundidad con el cristal. */
    private static final float INSET = 1 / 16f + 0.004f;

    public RecoveryTankFluidRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(@NotNull RecoveryTankBlockEntity be, float partialTick, @NotNull PoseStack pose,
                       @NotNull MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS));
        if (!ChamberBlock.isFormed(be.getBlockState())) {   // pieza suelta: solo su cristal, como un tanque de 1x1x1
            renderGlass(be, level, pos, 1, 1, pose, vc);
            return;
        }
        if (!ChamberBlock.controllerPos(level, pos).equals(pos)) return;
        renderDoorLight(be, level, pos, pose, buffers);
        int[] dims = ChamberBlock.sizeAt(level, pos);
        // El fluido ANTES que el cristal y en el mismo lote translúcido (se ordena de atrás adelante): ver renderGlass.
        renderFluid(be, level, pos, dims[0], dims[1], partialTick, pose, vc);
        renderGlass(be, level, pos, dims[0], dims[1], pose, vc);
    }

    private static void renderFluid(RecoveryTankBlockEntity be, Level level, BlockPos pos, int w, int h, float partialTick,
                                    PoseStack pose, VertexConsumer vc) {
        float frac = be.fluidFraction(partialTick);
        if (frac <= 0f || be.cycleFluidId().isEmpty()) return;
        Fluid fluid = BuiltInRegistries.FLUID.get(ResourceLocation.parse(be.cycleFluidId()));
        FluidStack stack = new FluidStack(fluid, 1000);
        if (stack.isEmpty()) return;
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid);
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ext.getStillTexture(stack));
        // Más transparente que el fluido en el mundo (pedido del usuario 2026-12-09: con el alfa del agua tapaba el fondo de
        // la máquina). Dos capas para que se lea como VOLUMEN y no como una lámina pegada al cristal (2026-12-09): las caras
        // que dan al que mira (near, tenues) y las del otro lado vistas desde dentro (far, más densas). Lo de más al fondo
        // queda detrás de las dos y se ve «más dentro del agua»; la línea del agua recorre el fondo y los laterales.
        int tint = ext.getTintColor(stack);
        int baseA = (tint >>> 24) & 0xFF;
        if (baseA == 0) baseA = 255;
        int near = (Math.round(baseA * FLUID_ALPHA_NEAR) << 24) | (tint & 0xFFFFFF);
        int far = (Math.round(baseA * FLUID_ALPHA_FAR) << 24) | (tint & 0xFFFFFF);
        int lit = fluid.getFluidType().getLightLevel(stack) > 0 ? LightTexture.FULL_BRIGHT
                : LevelRenderer.getLightColor(level, pos.above(h));
        Matrix4f m = pose.last().pose();

        float x0 = INSET, x1 = w - INSET, z0 = INSET, z1 = w - INSET;
        float y0 = 1 / 16f, y1 = y0 + frac * (h - 2 / 16f);
        // Cuatro lados, por celdas de un bloque (la textura se repite en cada una).
        for (int k = 0; k < h; k++) {
            float a = Math.max(k, y0), b = Math.min(k + 1, y1);
            if (b <= a) continue;
            float va = a - k, vb = b - k;
            for (int i = 0; i < w; i++) {
                // La altura en bloque es k en las cuatro: con 0 en la norte (fallo hasta 2026-12-09) cada tramo de altura
                // se apilaba en el bloque de abajo y, con el frente al norte, el agua se veía doble.
                for (int dir = 0; dir < 4; dir++) {
                    side(vc, m, sprite, near, lit, i, i + 1, va, vb, k, x0, x1, z0, z1, dir, false);
                    side(vc, m, sprite, far, lit, i, i + 1, va, vb, k, x0, x1, z0, z1, dir, true);
                }
            }
        }
        // Superficie, vista desde arriba.
        for (int i = 0; i < w; i++) for (int j = 0; j < w; j++) {
            float ax = Math.max(i, x0), bx = Math.min(i + 1, x1), az = Math.max(j, z0), bz = Math.min(j + 1, z1);
            if (bx <= ax || bz <= az) continue;
            float[][] top = {{ax, y1, bz}, {bx, y1, bz}, {bx, y1, az}, {ax, y1, az}};
            float[] uvTop = {ax - i, bz - j, bx - i, az - j};
            quad(vc, m, sprite, near, lit, top, uvTop, 0, 1, 0, false);
            quad(vc, m, sprite, far, lit, top, uvTop, 0, 1, 0, true);   // vista desde abajo, a través del cristal
        }
    }

    private static final ResourceLocation GLASS = ResourceLocation.fromNamespaceAndPath("zenkai", com.hmc.zenkai.util.AssetPaths.block("recovery_tank_glass"));

    /**
     * Cristal del frente (puerta cerrada), por celda, con la variante del atlas según qué lados dan a otra celda: la misma
     * regla que el multipart de antes (tools/gen_recovery_tank_models.py: el(), bordes(), uv_defecto()). Vive aquí y no en el
     * modelo del bloque a propósito: el fluido es translúcido de este renderer y, en el mismo lote que él, el cristal se
     * ordena delante; como bloque translúcido, el fluido tapaba en profundidad las paredes (bajo el agua se veía el mundo de
     * detrás), y con capas distintas por parte del multipart Sodium pintaba el cristal opaco. Dos caras: la de fuera y la
     * de dentro (con el mismo texel en el mismo punto, como una lámina).
     */
    private static void renderGlass(RecoveryTankBlockEntity be, Level level, BlockPos pos, int w, int h, PoseStack pose,
                                    VertexConsumer vc) {
        net.minecraft.world.level.block.state.BlockState st = be.getBlockState();
        if (st.getValue(ChamberBlock.OPEN)) return;
        net.minecraft.core.Direction f = st.getValue(ChamberBlock.FACING);
        TextureAtlasSprite sp = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(GLASS);
        Matrix4f m = pose.last().pose();
        float fx = f.getStepX(), fz = f.getStepZ();
        float rx = fz, rz = -fx;                             // derecha de quien mira el frente desde fuera
        float ox = w / 2f + fx * w / 2f, oz = w / 2f + fz * w / 2f;   // centro del frente, a ras de la cara
        float t = 1 / 16f;                                   // grosor del cristal
        for (int c = 0; c < w; c++) {
            for (int k = 0; k < h; k++) {
                boolean openL = c > 0, openR = c < w - 1, openU = k < h - 1, openD = k > 0;
                // Bits del atlas como la cara «north» del modelo: u0 = izquierda de quien mira, u16 = derecha.
                int mIdx = (openL ? 1 : 0) | (openR ? 2 : 0) | (openU ? 4 : 0) | (openD ? 8 : 0);
                float cu = (mIdx % 4) * 4, cv = (mIdx / 4) * 4;
                float s0 = openL ? 0 : t, s1 = openR ? 1 : 1 - t, y0 = openD ? 0 : t, y1 = openU ? 1 : 1 - t;
                // u en píxeles de la celda (0..16, de izquierda a derecha); v = 16 - y (arriba = 0).
                float u0 = (cu + s0 * 16 / 4f) / 16f, u1 = (cu + s1 * 16 / 4f) / 16f;
                float v0 = (cv + (16 - y1 * 16) / 4f) / 16f, v1 = (cv + (16 - y0 * 16) / 4f) / 16f;
                int light = LevelRenderer.getLightColor(level, BlockPos.containing(
                        pos.getX() + ox + rx * (c + 0.5f - w / 2f) - fx * 0.5f, pos.getY() + k + 0.5f,
                        pos.getZ() + oz + rz * (c + 0.5f - w / 2f) - fz * 0.5f));
                for (int side = 0; side < 2; side++) {
                    float d = side == 0 ? 0 : -t;                // la de dentro, un grosor hacia el interior
                    float[][] q = new float[4][];
                    float[][] uv = {{u0, v1}, {u1, v1}, {u1, v0}, {u0, v0}};
                    float[] sl = {s0, s1, s1, s0}, yl = {y0, y0, y1, y1};
                    for (int i = 0; i < 4; i++) {
                        float sAbs = c + sl[i] - w / 2f;
                        q[i] = new float[]{ox + rx * sAbs + fx * d, k + yl[i], oz + rz * sAbs + fz * d};
                    }
                    if (side == 0) glassQuad(vc, m, sp, light, q, uv, (int) fx, (int) fz, new int[]{0, 1, 2, 3});
                    else glassQuad(vc, m, sp, light, q, uv, (int) -fx, (int) -fz, new int[]{1, 0, 3, 2});
                }
            }
        }
    }

    /** Un quad del cristal con UV ya del atlas (0..1 de la textura del cristal) en el orden {@code order}. */
    private static void glassQuad(VertexConsumer vc, Matrix4f m, TextureAtlasSprite sp, int light, float[][] q, float[][] uv,
                                  int nx, int nz, int[] order) {
        for (int i : order) {
            vc.addVertex(m, q[i][0], q[i][1], q[i][2])
                    .setColor(255, 255, 255, 255)
                    .setUv(sp.getU(uv[i][0]), sp.getV(uv[i][1]))
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(nx, 0, nz);
        }
    }

    /** Alfa del fluido dentro del cristal (1 = como en el mundo): caras hacia el que mira y caras del otro lado. */
    private static final float FLUID_ALPHA_NEAR = 0.25f, FLUID_ALPHA_FAR = 0.45f;

    /** Verde libre, ámbar con alguien de pie o esperando, azul trabajando, apagada cerrada y vacía (== KiChamberMonitorLayer). */
    private static final int LIGHT_FREE = 0xFF7BFFA3, LIGHT_STANDING = 0xFFE6B428, LIGHT_WORKING = 0xFF3F86F0, LIGHT_OFF = 0xFF2A3038;

    /**
     * Tira de luz de la puerta (maqueta 04 del cupo, 2026-12-09): sobre el reborde de arriba del frente (1 px de alto en la
     * fila de arriba de la cámara; el frente del tanque es cristal y no tiene más marco), de esquina a esquina con 2 px de
     * margen para no pisar el marco de las esquinas. Mismo trazo que los monitores (MachineMonitor: con luz plena y sin
     * atravesar bloques). Las coordenadas de la pose son la esquina mínima de la cámara entera, sin girar.
     */
    private static void renderDoorLight(RecoveryTankBlockEntity be, Level level, BlockPos pos, PoseStack pose, MultiBufferSource buffers) {
        int[] size = ChamberBlock.sizeAt(level, pos);
        int w = size[0], h = size[1];
        net.minecraft.core.Direction f = be.getBlockState().getValue(ChamberBlock.FACING);
        float fx = f.getStepX(), fz = f.getStepZ();
        float rx = fz, rz = -fx;   // «derecha» de quien mira el frente desde fuera (mira hacia -f)
        float cx = w / 2f + fx * (w / 2f + MachineMonitor.LIFT), cz = w / 2f + fz * (w / 2f + MachineMonitor.LIFT);
        org.joml.Vector3f normal = new org.joml.Vector3f(fx, 0, fz);
        net.minecraft.world.phys.Vec3 center = net.minecraft.world.phys.Vec3.atLowerCornerOf(pos).add(cx, h - 0.03, cz);
        if (!MachineMonitor.allow(MachineMonitor.key(pos, 2), center, normal)) return;
        int color = switch (be.doorLight()) {
            case RecoveryTankBlockEntity.DOOR_FREE -> LIGHT_FREE;
            case RecoveryTankBlockEntity.DOOR_STANDING -> LIGHT_STANDING;
            case RecoveryTankBlockEntity.DOOR_WORKING -> LIGHT_WORKING;
            default -> LIGHT_OFF;
        };
        // Plano en texeles de 1/32 de bloque: origen en la esquina de arriba a la izquierda (vista desde fuera), u hacia la
        // derecha, v hacia abajo. El reborde mide 1 px = 2 texeles; el marco de cada esquina, 1 px: margen de 2 px = 4.
        MachineMonitor.Plane p = new MachineMonitor.Plane(pose.last(),
                new org.joml.Vector3f(cx - rx * w / 2f, h, cz - rz * w / 2f),
                new org.joml.Vector3f(rx / 32f, 0f, rz / 32f), new org.joml.Vector3f(0f, -1f / 32f, 0f), normal);
        MachineMonitor.rect(buffers.getBuffer(MachineMonitor.renderType()), p, 4, 0, w * 32 - 8, 2, color);
    }

    /**
     * Un trozo de pared del fluido. {@code t0..t1} es la celda a lo largo de la pared (en bloques), {@code va..vb} la altura
     * dentro del bloque y {@code yBase} el bloque de altura. Sin la altura en bloque, el tramo se pinta contra el rango global.
     */
    private static void side(VertexConsumer vc, Matrix4f m, TextureAtlasSprite sp, int color, int light, int t0, int t1,
                             float va, float vb, int yBase, float x0, float x1, float z0, float z1, int dir, boolean inward) {
        float ya = yBase + va, yb = yBase + vb;
        float a = Math.max(t0, dir < 2 ? x0 : z0), b = Math.min(t1, dir < 2 ? x1 : z1);
        if (b <= a) return;
        float ua = a - t0, ub = b - t0;
        float[][] c;
        float[] uv = {ua, va, ub, vb};
        switch (dir) {
            case 0 -> { c = new float[][]{{b, ya, z0}, {a, ya, z0}, {a, yb, z0}, {b, yb, z0}}; uv = new float[]{1 - ub, va, 1 - ua, vb}; }
            case 1 -> c = new float[][]{{a, ya, z1}, {b, ya, z1}, {b, yb, z1}, {a, yb, z1}};
            case 2 -> c = new float[][]{{x0, ya, a}, {x0, ya, b}, {x0, yb, b}, {x0, yb, a}};
            default -> { c = new float[][]{{x1, ya, b}, {x1, ya, a}, {x1, yb, a}, {x1, yb, b}}; uv = new float[]{1 - ub, va, 1 - ua, vb}; }
        }
        int nx = dir == 2 ? -1 : dir == 3 ? 1 : 0, nz = dir == 0 ? -1 : dir == 1 ? 1 : 0;
        quad(vc, m, sp, color, light, c, uv, nx, 0, nz, inward);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, TextureAtlasSprite sp, int color, int light,
                             float[][] c, float[] uv, int nx, int ny, int nz, boolean inward) {
        int a = (color >>> 24) & 255, r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        float[][] t = {{uv[0], uv[1]}, {uv[2], uv[1]}, {uv[2], uv[3]}, {uv[0], uv[3]}};
        // inward = la misma cara con el giro al revés (se ve desde dentro del volumen; el tipo de render descarta la cara
        // de atrás) y la normal girada.
        int s = inward ? -1 : 1;
        for (int n = 0; n < 4; n++) {
            int i = inward ? 3 - n : n;
            vc.addVertex(m, c[i][0], c[i][1], c[i][2])
                    .setColor(r, g, b, Math.min(255, a))
                    .setUv(sp.getU(t[i][0]), sp.getV(1 - t[i][1]))
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(s * nx, s * ny, s * nz);
        }
    }

    @Override
    public @NotNull AABB getRenderBoundingBox(@NotNull RecoveryTankBlockEntity be) {
        BlockPos p = be.getBlockPos();
        Level level = be.getLevel();
        int w = 1, h = 1;
        if (level != null && ChamberBlock.isFormed(be.getBlockState()) && ChamberBlock.controllerPos(level, p).equals(p)) {
            int[] s = ChamberBlock.sizeAt(level, p);
            w = s[0]; h = s[1];
        }
        return new AABB(p.getX(), p.getY(), p.getZ(), p.getX() + w, p.getY() + h, p.getZ() + w);
    }
}
