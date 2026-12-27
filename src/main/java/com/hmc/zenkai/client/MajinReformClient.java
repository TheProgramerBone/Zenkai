package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.race.MajinReform;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** La «Reforma» del Majin a la vista: se aplasta en un charco de sí mismo y vuelve a levantarse, pasándose un poco de alto. */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class MajinReformClient {
    private MajinReformClient() {}

    private static final Set<UUID> PUSHED = new HashSet<>();
    /** La cámara que llevaba antes de recomponerse, o null. */
    private static CameraType previous;

    /** En primera persona no se vería el charco: se asoma desde atrás lo que dura y vuelve. */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        boolean reforming = mc.player != null && MajinReform.age(mc.player, 0f) >= 0f;
        if (reforming && previous == null && mc.options.getCameraType().isFirstPerson()) {
            previous = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        } else if (!reforming && previous != null) {
            mc.options.setCameraType(previous);
            previous = null;
        }
    }

    /** El último en tocar el render: si otro lo cancela, no se apila una matriz que nadie va a sacar. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPre(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        float age = MajinReform.age(p, e.getPartialTick());
        if (age < 0f) return;
        float t = age / MajinReform.TICKS;
        // Cae deprisa, se queda hecho charco y se levanta.
        float height;
        if (t < 0.2f) height = Mth.lerp(t / 0.2f, 1f, 0.07f);
        else if (t < 0.55f) height = 0.07f + 0.02f * Mth.sin(age * 1.3f);
        else if (t < 0.85f) height = Mth.lerp((t - 0.55f) / 0.3f, 0.07f, 1.15f);
        else height = Mth.lerp((t - 0.85f) / 0.15f, 1.15f, 1f);
        float width = 1f + 0.8f * Mth.clamp(1f - height, 0f, 1f) - 0.25f * Math.max(0f, height - 1f);
        e.getPoseStack().pushPose();
        e.getPoseStack().scale(width, height, width);
        PUSHED.add(p.getUUID());
    }

    @SubscribeEvent
    public static void onRenderPost(RenderPlayerEvent.Post e) {
        if (PUSHED.remove(e.getEntity().getUUID())) e.getPoseStack().popPose();
    }
}
