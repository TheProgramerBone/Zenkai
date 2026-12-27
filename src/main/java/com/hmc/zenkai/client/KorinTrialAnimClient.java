package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.event.ZenkaiPalLayers;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Los gestos de quien hace la prueba del agua de Korin, para él y para quien lo mire: acecha, da el zarpazo, bebe y aguanta el
 * veneno. Se deducen de la escena del maestro (clip, quién la hace y cuántos zarpazos lleva), que llega a todos. Comparte la
 * capa de derribado, que solo apaga sus propios clips.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class KorinTrialAnimClient {
    private KorinTrialAnimClient() {}

    private static final class State {
        int grabs, grabTicks, poisonTicks;
    }

    private static final Map<UUID, State> ACTIVE = new HashMap<>();

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ACTIVE.clear();
            return;
        }
        Map<UUID, ZenkaiMasterEntity> trials = new HashMap<>();
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof ZenkaiMasterEntity m && m.trialPlayer() != 0 && !m.sceneClip().equals("korin_yield")
                    && mc.level.getEntity(m.trialPlayer()) instanceof AbstractClientPlayer p) {
                trials.put(p.getUUID(), m);
            }
        }
        for (AbstractClientPlayer p : mc.level.players()) {
            var c = (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(p, ZenkaiPalLayers.DOWNED_LAYER);
            if (c == null) continue;
            ZenkaiMasterEntity m = trials.get(p.getUUID());
            if (m == null) {
                if (ACTIVE.remove(p.getUUID()) != null) ZenkaiTransitions.stop(c, ZenkaiTransitions.COMBAT);
                continue;
            }
            State state = ACTIVE.computeIfAbsent(p.getUUID(), k -> new State());
            if (m.trialGrabs() != state.grabs) {
                state.grabs = m.trialGrabs();
                state.grabTicks = 9;
            }
            String clip;
            if (m.sceneClip().equals("korin_watch")) clip = state.poisonTicks++ < 30 ? "korin_drink" : "korin_poison";
            else clip = state.grabTicks > 0 ? "korin_grab" : "korin_reach";
            if (state.grabTicks > 0) state.grabTicks--;
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + clip);
            if (!id.equals(ZenkaiTransitions.currentClip(c))) ZenkaiTransitions.play(c, id, ZenkaiTransitions.KI_RELEASE);
        }
    }
}
