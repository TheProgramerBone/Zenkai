package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Repositorio ÚNICO de lo común a los targets de los efectos de pantalla (P4.12 de
 * {@code .claude/archivo/2026-12-07-plan-auditorias-mods.md}, 2026-11-27). Hasta aquí cada efecto ({@code KiVfxBloomPipeline},
 * {@code SilhouetteFlameRenderer}, {@code SonicChromaticFx}) repetía su creación de targets, su cambio de formato, su vuelta
 * al framebuffer y su quad, cada uno con sus trampas documentadas a mano. Las trampas, resueltas UNA vez aquí:
 * <ul>
 *   <li>{@code RenderTarget.clear()} termina con {@code unbindWrite()} (framebuffer 0): SIEMPRE {@code clear()} y DESPUÉS
 *       {@code bindWrite(true)}. Ver {@link #clearAndBind}.</li>
 *   <li>{@code clear()} usa el color de borrado PROPIO del target, de fábrica (1,1,1,0) = blanco: {@link #color} lo pone a
 *       negro transparente.</li>
 *   <li>{@code TextureTarget} solo crea RGBA8 + NEAREST y {@code resize()} vuelve a crear la textura en RGBA8: {@link #color}
 *       re-especifica el formato tras CADA creación o cambio de tamaño, con respaldo si el driver no lo acepta.</li>
 *   <li>Se crean con {@code useDepth=false}: su {@code clear()} borra solo el color, nunca un depth ajeno enganchado.</li>
 *   <li>Volver al principal con {@code bindWrite(true)} (viewport entero): con {@code false} el resto del frame salía en un
 *       cuarto de pantalla. Con shaderpack el framebuffer enganchado es de Iris: se vuelve a ESE. Ver {@link #restore}.</li>
 * </ul>
 */
public final class FxTargets {
    private FxTargets() {}

    /**
     * Crea o redimensiona un target de color del formato pedido.
     *
     * @param internal formato interno ({@code GL30.GL_RGBA16F}, {@code GL30.GL_R32F}…). Si el driver no lo acepta como
     *                 color-renderable se prueba RGBA16F y, por último, RGBA8; nunca queda un framebuffer incompleto.
     * @param filter   {@code GL11.GL_LINEAR} o {@code GL11.GL_NEAREST}.
     */
    public static TextureTarget color(@Nullable TextureTarget t, int w, int h, int internal, int filter) {
        w = Math.max(2, w);
        h = Math.max(2, h);
        if (t == null) t = new TextureTarget(w, h, false, Minecraft.ON_OSX);
        else if (t.width != w || t.height != h) t.resize(w, h, Minecraft.ON_OSX);
        else return t;
        format(t, internal);
        t.setClearColor(0f, 0f, 0f, 0f);
        t.setFilterMode(filter);
        return t;
    }

    private static void format(TextureTarget t, int internal) {
        int[][] tries = internal == GL30.GL_R32F
                ? new int[][]{{GL30.GL_R32F, GL11.GL_RED, GL11.GL_FLOAT}, {GL30.GL_RGBA16F, GL11.GL_RGBA, GL11.GL_FLOAT},
                              {GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE}}
                : new int[][]{{internal, GL11.GL_RGBA, GL11.GL_FLOAT}, {GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE}};
        for (int i = 0; i < tries.length; i++) {
            GlStateManager._bindTexture(t.getColorTextureId());
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, tries[i][0], t.width, t.height, 0, tries[i][1], tries[i][2], null);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, t.frameBufferId);
            boolean ok = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
            if (ok) {
                if (i > 0) Zenkai.LOGGER.warn("[Zenkai] Formato de target 0x{} no soportado; se usa 0x{}.",
                        Integer.toHexString(internal), Integer.toHexString(tries[i][0]));
                break;
            }
        }
        GlStateManager._bindTexture(0);
    }

    /** Borra (color negro transparente) y engancha con el viewport del target, en ese orden. */
    public static void clearAndBind(TextureTarget t) {
        t.clear(Minecraft.ON_OSX);
        t.bindWrite(true);
    }

    /** Libera y devuelve null, para escribir {@code t = FxTargets.destroy(t);}. */
    public static @Nullable TextureTarget destroy(@Nullable TextureTarget t) {
        if (t != null) t.destroyBuffers();
        return null;
    }

    /** Framebuffer enganchado ahora mismo (con shaderpack es uno de Iris, no el principal). */
    public static int boundFramebuffer() {
        return GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    }

    /** Vuelve al framebuffer de antes: el principal con {@code bindWrite(true)}; el de Iris a mano, con el viewport del
     *  principal (sus búferes miden lo mismo). */
    public static void restore(int fbo, RenderTarget main) {
        if (fbo == main.frameBufferId || fbo == 0) {
            main.bindWrite(true);
        } else {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
            RenderSystem.viewport(0, 0, main.width, main.height);
        }
    }

    /** Quad a pantalla completa en NDC (Position -1..1, UV0 0..1) con el shader ya puesto. */
    public static void fullscreenQuad() {
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.addVertex(-1f, -1f, 0f).setUv(0f, 0f);
        bb.addVertex(1f, -1f, 0f).setUv(1f, 0f);
        bb.addVertex(1f, 1f, 0f).setUv(1f, 1f);
        bb.addVertex(-1f, 1f, 0f).setUv(0f, 1f);
        BufferUploader.drawWithShader(bb.buildOrThrow());
    }

    /**
     * Quad que cubre SOLO el rectángulo {@code u0,v0 → u1,v1} (0..1 de la pantalla, origen abajo a la izquierda, como UV0), con
     * las UV iguales a su posición: un shader de pantalla completa da en ese trozo el mismo resultado que con
     * {@link #fullscreenQuad} y no gasta nada fuera (P4.10: el contorno de silueta pasó de pantalla completa por jugador a su
     * rectángulo). Sin estado de GL que restaurar, a diferencia del scissor.
     */
    public static void rectQuad(float u0, float v0, float u1, float v1) {
        u0 = Math.max(0f, u0); v0 = Math.max(0f, v0); u1 = Math.min(1f, u1); v1 = Math.min(1f, v1);
        if (u1 <= u0 || v1 <= v0) return;
        float x0 = u0 * 2f - 1f, y0 = v0 * 2f - 1f, x1 = u1 * 2f - 1f, y1 = v1 * 2f - 1f;
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.addVertex(x0, y0, 0f).setUv(u0, v0);
        bb.addVertex(x1, y0, 0f).setUv(u1, v0);
        bb.addVertex(x1, y1, 0f).setUv(u1, v1);
        bb.addVertex(x0, y1, 0f).setUv(u0, v1);
        BufferUploader.drawWithShader(bb.buildOrThrow());
    }

    /** Copia el color del framebuffer enganchado a {@code dst} (mismo tamaño que el principal). */
    public static void copyColor(int fromFbo, TextureTarget dst, RenderTarget main) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fromFbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, dst.width, dst.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        restore(fromFbo, main);
    }
}
