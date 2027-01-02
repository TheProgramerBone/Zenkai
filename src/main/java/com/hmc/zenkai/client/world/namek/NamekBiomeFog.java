package com.hmc.zenkai.client.world.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.registry.ModBiomes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Distancia de la niebla en Namek: más cerca en el pantano, algo más cerca en el bosque gigante y en la gran tormenta. El
 * color es dato del bioma ({@code ModBiomeGen.namekAir}). Mismo patrón que {@code JanembaRiftFog}: se mezcla en el tiempo y
 * con shaderpack no se toca, que la niebla es del pack.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class NamekBiomeFog {
    private NamekBiomeFog() {}

    private static final float BLEND_SECONDS = 3.0F;

    /** Cuánto de la niebla de vanilla se conserva al inicio y al final (1 = sin cambio). */
    private static float nearKeep = 1F;
    private static float farKeep = 1F;
    private static long lastNanos;

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN || event.getType() != FogType.NONE) return;
        Minecraft mc = Minecraft.getInstance();
        if (!NamekWeatherClient.inNamek() || mc.level == null) {
            nearKeep = farKeep = 1F;
            return;
        }

        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0F : Math.min((now - lastNanos) / 1.0e9F, 0.25F);
        lastNanos = now;

        float nearTarget = 1F, farTarget = 1F;
        if (!IrisCompat.shaderPackActive() && KiVfxTuning.get(KiVfxTuning.Param.NAMEK_FOG, (com.hmc.zenkai.feature.technique.KiTechniqueType) null) > 0F) {
            Holder<Biome> biome = mc.level.getBiome(event.getCamera().getBlockPosition());
            if (biome.is(ModBiomes.NAMEK_SWAMP)) {
                nearTarget = 0.12F;
                farTarget = 0.78F;
            } else if (biome.is(ModBiomes.NAMEK_GIANT_FOREST)) {
                nearTarget = 0.30F;
                farTarget = 0.88F;
            } else if (biome.is(ModBiomes.NAMEK_ROOT_CAVE)) {
                // En bloques, no en fracción: bajo tierra la niebla de vainilla empieza más lejos que cualquier pared.
                nearTarget = Math.min(1F, 10F / Math.max(1F, event.getNearPlaneDistance()));
                farTarget = Math.min(1F, 80F / Math.max(1F, event.getFarPlaneDistance()));
            }
            float g = NamekWeatherClient.great((float) event.getPartialTick());
            nearTarget = Math.min(nearTarget, Mth.lerp(g, 1F, 0.35F));
            farTarget = Math.min(farTarget, Mth.lerp(g, 1F, 0.85F));
        }
        float step = dt / BLEND_SECONDS;
        nearKeep = approach(nearKeep, nearTarget, step);
        farKeep = approach(farKeep, farTarget, step);
        if (nearKeep >= 1F && farKeep >= 1F) return;

        float far = event.getFarPlaneDistance();
        float near = event.getNearPlaneDistance();
        event.setNearPlaneDistance(near * nearKeep);
        event.setFarPlaneDistance(far * farKeep);
        event.setCanceled(true);
    }

    private static float approach(float value, float target, float step) {
        return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
    }
}
