package com.hmc.zenkai.client.fly;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.config.ClientConfig;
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
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Aberración cromática al romper la barrera del sonido (P2.8 del plan de auditorías, 2026-11-26): una separación radial
 * de color de menos de 1 s, solo para quien vuela. PASADA PROPIA, nunca GameRenderer.loadEffect: ese canal es el de los
 * post-efectos de vanilla (la vista de espectador de un creeper, de una araña…) y cargar uno propio los pisaría.
 *
 * Se compone en AFTER_LEVEL, con o sin shaderpack (con pack, lo anterior al compuesto del pack se pierde; la lección del
 * humo del Legendario): se copia el framebuffer enganchado a una textura con glBlitFramebuffer y se dibuja encima con el
 * shader leyendo esa copia. Va antes de los post-efectos de vanilla (GameRenderer los procesa tras el nivel), así que no
 * los rompe. Si el shader no compila, no se dibuja nada (nunca un crash).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SonicChromaticFx {
    private SonicChromaticFx() {}

    private static final ResourceLocation SHADER_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "sonic_chromatic");
    private static final long DURATION_NS = 800_000_000L;

    private static @Nullable ShaderInstance shader;
    private static @Nullable TextureTarget copy;
    private static long startNs = -1;

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent e) {
        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), SHADER_ID, DefaultVertexFormat.POSITION_TEX),
                    s -> shader = s);
        } catch (Exception ex) {
            shader = null;
            Zenkai.LOGGER.error("[Zenkai] El shader {} NO cargó ({}): sin aberración en el estampido.", SHADER_ID, ex.toString());
        }
    }

    /** Lanza el efecto (estampido del jugador local). */
    public static void trigger() {
        if (ClientConfig.flightFxChromatic()) startNs = System.nanoTime();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || startNs < 0 || shader == null) return;
        if (IrisCompat.renderingShadowPass()) return;
        float t = (System.nanoTime() - startNs) / (float) DURATION_NS;
        if (t >= 1f) { startNs = -1; return; }
        float strength = (1f - t) * (1f - t);

        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        int fbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        if (copy == null || copy.width != main.width || copy.height != main.height) {
            if (copy != null) copy.destroyBuffers();
            copy = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        // De vuelta al framebuffer de antes: el principal con bindWrite(true) (viewport entero); el de Iris a mano.
        if (fbo == main.frameBufferId || fbo == 0) {
            main.bindWrite(true);
        } else {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
            RenderSystem.viewport(0, 0, main.width, main.height);
        }

        ShaderInstance sh = shader;
        sh.safeGetUniform("Strength").set(strength);
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.addVertex(-1f, -1f, 0f).setUv(0f, 0f);
        bb.addVertex(1f, -1f, 0f).setUv(1f, 0f);
        bb.addVertex(1f, 1f, 0f).setUv(1f, 1f);
        bb.addVertex(-1f, 1f, 0f).setUv(0f, 1f);
        BufferUploader.drawWithShader(bb.buildOrThrow());
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }
}
