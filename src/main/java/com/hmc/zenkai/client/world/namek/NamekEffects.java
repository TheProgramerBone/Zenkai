package com.hmc.zenkai.client.world.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.fx.ShenlongFx;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.hmc.zenkai.compat.IrisCompat;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Cielo y lluvia de Namek (1c): bóveda verde sin luna, estrellas ni amanecer, tres soles que dan la vuelta en 40 minutos
 * (por eso nunca anochece) y lluvia verdosa, doble e inclinada en la gran tormenta. Lo referencia
 * {@code namek_type.json} en "effects"; las texturas salen de {@code tools/gen_namek_sky.py}.
 *
 * <p>Con shaderpack el cielo es del pack, incluido su sol junto al cénit, que hace de sol grande: aquí solo se añaden los
 * dos menores, después del compuesto y con test de profundidad.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class NamekEffects extends DimensionSpecialEffects {

    public static final ResourceLocation ID = id("namek");

    private record Sun(ResourceLocation texture, float azimuth, float elevation, float halfSize) {}

    private static final Sun LARGE = new Sun(tex("sun_large"), 0F, 68F, 38F);
    private static final Sun MEDIUM = new Sun(tex("sun_medium"), 140F, 32F, 26F);
    private static final Sun SMALL = new Sun(tex("sun_small"), 255F, 22F, 19F);
    private static final ResourceLocation RAIN = tex("rain");

    /** Ticks de una vuelta completa de los soles (40 min). */
    private static final long ORBIT_TICKS = 48_000L;
    /** Bloques de desplazamiento horizontal por bloque de altura en la gran tormenta. */
    private static final float STORM_SLANT = 0.35F;

    /** Fuerza de la segunda capa de lluvia en la gran tormenta: a 1 no se veía nada (prueba en juego 2026-12-16). */
    private static final float EXTRA_LAYER = 0.35F;

    private NamekEffects() {
        super(192F, true, SkyType.NORMAL, false, false);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    private static ResourceLocation tex(String name) {
        return id("textures/environment/namek/" + name + ".png");
    }

    private static boolean enabled(KiVfxTuning.Param p) {
        return KiVfxTuning.get(p, (com.hmc.zenkai.feature.technique.KiTechniqueType) null) > 0F;
    }

    @SubscribeEvent
    public static void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(ID, new NamekEffects());
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 fogColor, float brightness) {
        // Misma fórmula que OverworldEffects.
        return fogColor.multiply(brightness * 0.94F + 0.06F, brightness * 0.94F + 0.06F, brightness * 0.91F + 0.09F)
                .scale(1F - 0.9F * ShenlongFx.night(1F));
    }

    /** La invocación también apaga la luz del cielo sobre el terreno; la de antorchas y lámparas se queda. */
    @Override
    public void adjustLightmapColors(ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker,
                                     float skyLight, int pixelX, int pixelY, Vector3f colors) {
        float night = ShenlongFx.night(partialTicks);
        if (night > 0F) colors.mul(1F - 0.7F * night * (pixelY / 15F) * (1F - pixelX / 15F));
    }

    @Override
    public boolean isFoggyAt(int x, int y) {
        return false;
    }

    @Override
    public float[] getSunriseColor(float timeOfDay, float partialTicks) {
        return null;
    }

    // ── Cielo ────────────────────────────────────────────────────────────────

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f modelViewMatrix, Camera camera,
                             Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
        if (!enabled(KiVfxTuning.Param.NAMEK_SKY) || IrisCompat.shaderPackActive()) return false;
        setupFog.run();
        if (isFoggy) return true;
        FogType fluid = camera.getFluidInCamera();
        if (fluid == FogType.POWDER_SNOW || fluid == FogType.LAVA || fluid == FogType.WATER) return true;
        if (camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) return true;

        PoseStack pose = new PoseStack();
        pose.mulPose(modelViewMatrix);
        Vec3 sky = skyColor(level, camera, partialTick);
        FogRenderer.levelFogColor();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor((float) sky.x, (float) sky.y, (float) sky.z, 1F);
        RenderSystem.setShader(GameRenderer::getPositionShader);
        Matrix4f m = pose.last().pose();
        // El mismo disco que construye vanilla para su bóveda.
        BufferBuilder dome = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION);
        dome.addVertex(m, 0F, 16F, 0F);
        for (int a = -180; a <= 180; a += 45) {
            dome.addVertex(m, 512F * Mth.cos(a * Mth.DEG_TO_RAD), 16F, 512F * Mth.sin(a * Mth.DEG_TO_RAD));
        }
        BufferUploader.drawWithShader(dome.buildOrThrow());

        float alpha = sunAlpha(level, partialTick);
        if (alpha > 0.01F) {
            beginSuns(alpha);
            float spin = spin(level, partialTick);
            drawSun(pose, LARGE, spin, 100F);
            drawSun(pose, MEDIUM, spin, 100F);
            drawSun(pose, SMALL, spin, 100F);
            endSuns();
        }
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.depthMask(true);
        return true;
    }

    /**
     * El color del cielo según el clima. No se usa {@code level.getSkyColor}: vanilla desatura hacia el gris cuando llueve y
     * la lluvia de Namek es verde azulada (maqueta aprobada).
     */
    private static Vec3 skyColor(ClientLevel level, Camera camera, float partialTick) {
        Vec3 color = Vec3.fromRGB24(level.getBiome(camera.getBlockPosition()).value().getSkyColor());
        color = color.lerp(Vec3.fromRGB24(0x307A70), level.getRainLevel(partialTick));
        color = color.scale(Mth.lerp(level.getThunderLevel(partialTick), 1F, 0.85F));
        color = color.lerp(Vec3.fromRGB24(0x163E30), NamekWeatherClient.great(partialTick));
        color = color.lerp(Vec3.fromRGB24(0x04100E), 0.92 * ShenlongFx.night(partialTick));
        // El destello de un rayo, que en vanilla también lo pone getSkyColor.
        if (level.getSkyFlashTime() > 0) color = color.lerp(Vec3.fromRGB24(0xCCFFE6), 0.35);
        return color;
    }

    private static float spin(ClientLevel level, float partialTick) {
        return ((level.getGameTime() % ORBIT_TICKS) + partialTick) / ORBIT_TICKS * 360F;
    }

    private static float sunAlpha(ClientLevel level, float partialTick) {
        return (1F - level.getRainLevel(partialTick) * 0.88F) * (1F - NamekWeatherClient.great(partialTick))
                * (1F - ShenlongFx.night(partialTick));
    }

    private static void beginSuns(float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderSystem.setShaderColor(1F, 1F, 1F, alpha);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
    }

    private static void endSuns() {
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void drawSun(PoseStack pose, Sun sun, float spin, float distance) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(spin + sun.azimuth));
        pose.mulPose(Axis.XP.rotationDegrees(90F - sun.elevation));
        Matrix4f m = pose.last().pose();
        float h = sun.halfSize * distance / 100F;
        RenderSystem.setShaderTexture(0, sun.texture);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(m, -h, distance, -h).setUv(0F, 0F);
        b.addVertex(m, h, distance, -h).setUv(1F, 0F);
        b.addVertex(m, h, distance, h).setUv(1F, 1F);
        b.addVertex(m, -h, distance, h).setUv(0F, 1F);
        BufferUploader.drawWithShader(b.buildOrThrow());
        pose.popPose();
    }

    /** Los dos soles menores con shaderpack: tras el compuesto, casi en el plano lejano para quedar detrás del terreno. */
    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (!NamekWeatherClient.inNamek() || !enabled(KiVfxTuning.Param.NAMEK_SKY)) return;
        if (!IrisCompat.shaderPackActive() || IrisCompat.renderingShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || event.getCamera().getFluidInCamera() != FogType.NONE) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float alpha = sunAlpha(level, partial);
        if (alpha <= 0.01F) return;

        PoseStack pose = new PoseStack();
        pose.mulPose(event.getModelViewMatrix());
        float distance = mc.gameRenderer.getDepthFar() * 0.6F;
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        beginSuns(alpha);
        float spin = spin(level, partial);
        drawSun(pose, MEDIUM, spin, distance);
        drawSun(pose, SMALL, spin, distance);
        endSuns();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.restoreProjectionMatrix();
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    // ── Lluvia ───────────────────────────────────────────────────────────────

    /** La lluvia de vanilla (LevelRenderer#renderSnowAndRain, sin la rama de nieve) con textura propia, capas e inclinación. */
    @Override
    public boolean renderSnowAndRain(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture,
                                     double camX, double camY, double camZ) {
        if (!enabled(KiVfxTuning.Param.NAMEK_RAIN)) return false;
        float rain = level.getRainLevel(partialTick);
        if (rain <= 0F) return true;

        float great = NamekWeatherClient.great(partialTick);
        lightTexture.turnOnLightLayer();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderTexture(0, RAIN);

        drawRainLayer(level, ticks, partialTick, camX, camY, camZ, rain, great, 0);
        if (great > 0.01F) drawRainLayer(level, ticks, partialTick, camX, camY, camZ, rain * great * EXTRA_LAYER, great, 1);

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        lightTexture.turnOffLightLayer();
        return true;
    }

    private static void drawRainLayer(ClientLevel level, int ticks, float partialTick, double camX, double camY, double camZ,
                                      float strength, float great, int layer) {
        int radius = Minecraft.useFancyGraphics() ? 10 : 5;
        int cx = Mth.floor(camX), cy = Mth.floor(camY), cz = Mth.floor(camZ);
        float slant = STORM_SLANT * great;
        double shift = layer * 0.37;
        float speed = 1F + 0.6F * great;
        BufferBuilder b = null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = cz - radius; z <= cz + radius; z++) {
            for (int x = cx - radius; x <= cx + radius; x++) {
                pos.set(x, cy, z);
                Biome biome = level.getBiome(pos).value();
                if (!biome.hasPrecipitation()) continue;
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                int bottom = Math.max(cy - radius, ground);
                int top = Math.max(cy + radius, ground);
                if (bottom == top) continue;
                pos.set(x, bottom, z);
                if (biome.getPrecipitationAt(pos) != Biome.Precipitation.RAIN) continue;

                // Anchura de cada cortina perpendicular a la cámara, como rainSizeX/rainSizeZ de vanilla.
                float ox = x - cx, oz = z - cz;
                float len = Mth.sqrt(ox * ox + oz * oz);
                double sx = len == 0F ? 0.5 : -oz / len * 0.5;
                double sz = len == 0F ? 0.0 : ox / len * 0.5;

                RandomSource random = RandomSource.create((long) (x * x * 3121 + x * 45238971 ^ z * z * 418711 + z * 13761) + layer * 7919L);
                int phase = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 + layer * 97 & 0xFF;
                float fall = (3F + random.nextFloat()) * speed;
                float v = (-(((ticks & 131071) + phase + partialTick) / 32F) * fall) % 32F;
                double px = x + 0.5 + shift - camX, pz = z + 0.5 + shift - camZ;
                float d = (float) Math.sqrt(px * px + pz * pz) / radius;
                float alpha = Mth.clamp(((1F - d * d) * 0.5F + 0.5F) * strength, 0F, 1F);
                pos.set(x, Math.max(ground, cy), z);
                int light = LevelRenderer.getLightColor(level, pos);
                float leanTop = (float) (slant * (top - camY));
                float leanBottom = (float) (slant * (bottom - camY));
                if (b == null) b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
                b.addVertex((float) (px - sx) + leanTop, (float) (top - camY), (float) (pz - sz))
                        .setUv(0F, bottom * 0.25F + v).setColor(1F, 1F, 1F, alpha).setLight(light);
                b.addVertex((float) (px + sx) + leanTop, (float) (top - camY), (float) (pz + sz))
                        .setUv(1F, bottom * 0.25F + v).setColor(1F, 1F, 1F, alpha).setLight(light);
                b.addVertex((float) (px + sx) + leanBottom, (float) (bottom - camY), (float) (pz + sz))
                        .setUv(1F, top * 0.25F + v).setColor(1F, 1F, 1F, alpha).setLight(light);
                b.addVertex((float) (px - sx) + leanBottom, (float) (bottom - camY), (float) (pz - sz))
                        .setUv(0F, top * 0.25F + v).setColor(1F, 1F, 1F, alpha).setLight(light);
            }
        }
        if (b != null) BufferUploader.drawWithShader(b.buildOrThrow());
    }
}
