package com.hmc.zenkai.client.gui.widgets;

import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.feature.sideconfig.SideConfigPacket;
import com.hmc.zenkai.feature.sideconfig.SideConfigurable;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import com.hmc.zenkai.client.render_and_model_entities.blockentity.KiTurretRenderer;
import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
import com.hmc.zenkai.feature.sideconfig.PortMachine;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Cruz de caras al estilo de la configuración de lados de Mekanism (0.7.0): seis casillas con la
 * TEXTURA real de cada cara del bloque y un marco del color del modo o grupo. La usa la tira de puertos de las
 * máquinas y del Motor de Ki (PortsSideTab). Hubo una pantalla de caras suelta para la llave y botón en los
 * tanques; se quitaron el 2026-11-17: la llave cambia la cara con un clic directo (WrenchItem).
 *
 * DISPOSICIÓN (la de Mekanism):      [arriba]
 *                            [izq.] [frente] [der.]
 *                            [atrás][abajo]
 * El FRENTE es la cara que mira hacia el jugador al abrir (los tanques no tienen orientación propia,
 * y así «izquierda» es siempre SU izquierda). Izquierda = frente.getClockWise(): con el jugador al sur
 * mirando al norte, su izquierda es el oeste.
 *
 * El color del marco, el nombre y si la cara se apaga los da cada bloque (SideConfigurable.FaceLook); un modo que
 * no hace nada en el estado actual va atenuado.
 * Clic izquierdo = siguiente modo, derecho = anterior. Solo PIDE el cambio (SideConfigPacket): lo que
 * se pinta es siempre el estado sincronizado del bloque, nunca una suposición local.
 */
public final class SideConfigWidget {

    public static final int CELL = 20, GAP = 2;
    public static final int W = CELL * 3 + GAP * 2, H = W;

    private final BlockPos pos;
    private final Direction front;
    private SideConfigurable.Channel channel;
    private int x, y;

    public SideConfigWidget(BlockPos pos, Direction front, SideConfigurable.Channel channel) {
        this.pos = pos;
        this.front = front.getAxis().isHorizontal() ? front : Direction.NORTH;
        this.channel = channel;
    }

    public void setPosition(int x, int y) { this.x = x; this.y = y; }
    public void setChannel(SideConfigurable.Channel c) { this.channel = c; }
    public SideConfigurable.Channel channel() { return channel; }

    /** Las seis casillas: columna, fila y la cara del mundo que representa. */
    private record Cell(int col, int row, Direction face, String rel) {}

    private List<Cell> cells() {
        return List.of(
                new Cell(1, 0, Direction.UP, "top"),
                new Cell(0, 1, front.getClockWise(), "left"),
                new Cell(1, 1, front, "front"),
                new Cell(2, 1, front.getCounterClockWise(), "right"),
                new Cell(0, 2, front.getOpposite(), "back"),
                new Cell(1, 2, Direction.DOWN, "bottom"));
    }

    @Nullable
    private SideConfigurable target() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getBlockEntity(pos) instanceof SideConfigurable c ? c : null;
    }

    private int cellX(Cell c) { return x + c.col() * (CELL + GAP); }
    private int cellY(Cell c) { return y + c.row() * (CELL + GAP); }

    @Nullable
    private Cell cellAt(double mx, double my) {
        for (Cell c : cells()) {
            if (mx >= cellX(c) && mx < cellX(c) + CELL && my >= cellY(c) && my < cellY(c) + CELL) return c;
        }
        return null;
    }

    public void render(GuiGraphics g, int mouseX, int mouseY) {
        SideConfigurable cfg = target();
        Minecraft mc = Minecraft.getInstance();
        if (cfg == null || mc.level == null) return;
        BlockState state = mc.level.getBlockState(pos);
        Cell hover = cellAt(mouseX, mouseY);

        for (Cell c : cells()) {
            int cx = cellX(c), cy = cellY(c);
            boolean locked = cfg.sideLocked(channel, c.face());
            SideConfigurable.FaceLook look = cfg.faceLook(channel, c.face());

            boolean blocked = locked && look.off();   // fija sin puerto; una fija CON grupo se ve con su color
            int frame = blocked ? ZenkaiTechPalette.SCREEN_EDGE : look.color();
            if (!locked && look.idle()) frame = ZenkaiTechPalette.withAlpha(frame, 0x70);
            g.fill(cx, cy, cx + CELL, cy + CELL, frame);
            g.fill(cx + 1, cy + 1, cx + CELL - 1, cy + CELL - 1, ZenkaiTechPalette.SCREEN_EDGE);

            if (mc.level.getBlockEntity(pos) instanceof PortMachine m && m.portFaces3d()) {
                drawBlockFace(g, mc, state, (BlockEntity) m, m.portFaceHeight(), c.face(), cx + 2, cy + 2);
            } else {
                TextureAtlasSprite sprite = faceSprite(mc, state, c.face());
                if (sprite != null) {
                    RenderSystem.enableBlend();
                    g.blit(cx + 2, cy + 2, 0, 16, 16, sprite);
                }
            }
            // Los velos van por delante del dibujo 3D.
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            // Desconectada o bloqueada: la cara se apaga; la cara apuntada se aclara un poco.
            if (look.off()) {
                g.fill(cx + 2, cy + 2, cx + CELL - 2, cy + CELL - 2, 0xA0101418);
            } else if (look.idle()) {
                g.fill(cx + 2, cy + 2, cx + CELL - 2, cy + CELL - 2, 0x60101418);
            }
            if (blocked) {
                // Aspa de «sin puertos» con el acero oscuro.
                for (int i = 4; i < CELL - 4; i++) {
                    g.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, ZenkaiTechPalette.STEEL_DARK);
                    g.fill(cx + CELL - 1 - i, cy + i, cx + CELL - i, cy + i + 1, ZenkaiTechPalette.STEEL_DARK);
                }
            }
            if (c == hover && !locked) {
                g.fill(cx + 2, cy + 2, cx + CELL - 2, cy + CELL - 2, 0x30FFFFFF);
            }
            g.pose().popPose();
        }
    }

    /**
     * El bloque entero visto de frente desde {@code face}, sin perspectiva, en una casilla de 16 px: para los que no son
     * un cubo, donde una textura suelta no se parece a nada. Arriba y abajo se ven con el frente hacia abajo y hacia
     * arriba (el cubo desplegado de la cruz).
     */
    private void drawBlockFace(GuiGraphics g, Minecraft mc, BlockState state, BlockEntity be, float height,
                               Direction face, int sx, int sy) {
        float scale = 16f / height;
        var pose = g.pose();
        g.enableScissor(sx, sy, sx + 16, sy + 16);
        pose.pushPose();
        pose.translate(sx + 8, sy + 8, 100);
        pose.scale(scale, -scale, scale);
        if (face == Direction.UP) pose.mulPose(Axis.XP.rotationDegrees(90));
        if (face == Direction.DOWN) pose.mulPose(Axis.XP.rotationDegrees(-90));
        Direction side = face.getAxis().isVertical() ? front : face;
        pose.mulPose(Axis.YP.rotationDegrees(side.toYRot()));   // ese lado queda mirando al jugador (+z)
        pose.translate(-0.5f, face.getAxis().isVertical() ? -0.5f : -height / 2f, -0.5f);
        Lighting.setupForFlatItems();
        var buffers = g.bufferSource();
        try {
            if (state.getRenderShape() == RenderShape.MODEL) {
                mc.getBlockRenderer().renderSingleBlock(state, pose, buffers, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, be.getModelData(), null);
                if (be instanceof KiTurretBlockEntity) {
                    // El cabezal lo pinta su renderer (girado hacia el objetivo): aquí, en reposo, mirando al frente.
                    pose.translate(0.5f, 0, 0.5f);
                    pose.mulPose(Axis.YP.rotationDegrees(180 - front.toYRot()));
                    pose.translate(-0.5f, 0, -0.5f);
                    mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),
                            buffers.getBuffer(Sheets.cutoutBlockSheet()), state, KiTurretRenderer.headModel(state),
                            1f, 1f, 1f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
                }
            } else {
                mc.getBlockEntityRenderDispatcher().renderItem(be, pose, buffers, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY);
            }
            g.flush();
        } finally {
            Lighting.setupFor3DItems();
            pose.popPose();
            g.disableScissor();
        }
    }

    /**
     * Textura de la cara tal como la pinta el modelo del bloque: el primer quad de esa dirección
     * (con el ModelData del block entity, que en un tanque decide la textura conectada). Si el modelo
     * no tiene quads «culled» en esa cara (un cable, un modelo por partes), cae a la partícula.
     */
    @Nullable
    private TextureAtlasSprite faceSprite(Minecraft mc, BlockState state, Direction face) {
        try {
            BakedModel model = mc.getBlockRenderer().getBlockModel(state);
            BlockEntity be = mc.level.getBlockEntity(pos);
            ModelData data = be != null ? be.getModelData() : ModelData.EMPTY;
            List<BakedQuad> quads = model.getQuads(state, face, RandomSource.create(42L), data, null);
            if (!quads.isEmpty()) return quads.get(0).getSprite();
            return model.getParticleIcon(data);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** true si el clic cayó en una casilla (se haya podido cambiar o no). */
    public boolean mouseClicked(double mx, double my, int button) {
        Cell c = cellAt(mx, my);
        if (c == null || (button != 0 && button != 1)) return false;
        SideConfigurable cfg = target();
        if (cfg == null || cfg.sideLocked(channel, c.face())) return true;
        // El clic suena desde el servidor (SideConfigPacket), una vez y también para quien esté al lado.
        PacketDistributor.sendToServer(new SideConfigPacket(pos, channel.ordinal(), c.face().ordinal(), button == 1));
        return true;
    }

    /** Tooltip de la casilla bajo el ratón, o lista vacía. */
    public List<Component> tooltip(int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        Cell c = cellAt(mouseX, mouseY);
        SideConfigurable cfg = target();
        if (c == null || cfg == null) return lines;
        lines.add(Component.translatable("screen.zenkai.side_config.face." + c.rel())
                .append(Component.literal(" ("))
                .append(Component.translatable("messages.zenkai.transport.side." + c.face().getName()))
                .append(Component.literal(")"))
                .withStyle(ChatFormatting.BOLD));
        SideConfigurable.FaceLook look = cfg.faceLook(channel, c.face());
        if (cfg.sideLocked(channel, c.face())) {
            // Cara fija CON grupo (la escotilla de siembra): se dice cuál; sin grupo, que no hay puerto.
            if (look.off()) {
                lines.add(Component.translatable("screen.zenkai.side_config.locked").withStyle(ChatFormatting.GRAY));
            } else {
                lines.add(Component.translatable(look.nameKey()).withStyle(st -> st.withColor(look.color() & 0xFFFFFF)));
                lines.add(Component.translatable(look.descKey()).withStyle(ChatFormatting.GRAY));
            }
            return lines;
        }
        lines.add(Component.translatable(look.nameKey()).withStyle(st -> st.withColor(look.color() & 0xFFFFFF)));
        lines.add(Component.translatable(look.descKey()).withStyle(ChatFormatting.GRAY));
        if (look.idle()) {
            lines.add(Component.translatable("screen.zenkai.side_config.idle").withStyle(ChatFormatting.RED));
        }
        lines.add(Component.translatable("screen.zenkai.side_config.click").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }
}
