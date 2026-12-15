package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.CombatModeClientState;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinMarks;
import com.hmc.zenkai.feature.race.MajinMarksRequestPacket;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Marcas sobre la cabeza de las presas mientras el Majin tiene seleccionada la Absorción o el Rayo de caramelo: la gota
 * rosa (se puede tragar ahora) y la flecha dorada (ese tipo aún no le ha dado su bono; al conseguirlo desaparece).
 * Se dibujan en la HUD proyectando el punto, como el anillo del lock-on: se ven igual con shaderpack y nunca se escalan.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class MajinMarksOverlay {
    private MajinMarksOverlay() {}

    private static final ResourceLocation TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/hud/majin_marks.png");
    private static final int CELL = 14, GAP = 2;
    private static final int REFRESH_TICKS = 10;

    private static int[] ids = new int[0];
    private static byte[] bits = new byte[0];
    private static long receivedAt;
    private static int sinceRequest = REFRESH_TICKS;

    /** Alto (px de GUI) que ocupan las marcas sobre esa entidad ahora mismo, 0 si no lleva: el Ki Sense se apoya encima. */
    static int heightOver(int entityId) {
        var level = Minecraft.getInstance().level;
        if (level == null || level.getGameTime() - receivedAt > REFRESH_TICKS + 5) return 0;
        for (int id : ids) if (id == entityId) return CELL + GAP;
        return 0;
    }

    public static void receive(int[] newIds, byte[] newBits) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        ids = newIds;
        bits = newBits;
        receivedAt = level.getGameTime();
    }

    /** La técnica del Majin seleccionada en la barra de combate, o null. */
    private static PhysicalTechnique selected(Minecraft mc) {
        if (mc.player == null || !CombatModeClientState.isActive()) return null;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(mc.player);
        if (att.getRace() != Race.MAJIN) return null;
        PhysicalTechnique t = att.techniques().physicalBinding(CombatModeClientState.selected());
        return t != null && t.chargesRange() ? t : null;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        PhysicalTechnique t = selected(mc);
        if (t == null) {
            ids = new int[0];
            sinceRequest = REFRESH_TICKS;
            return;
        }
        if (++sinceRequest >= REFRESH_TICKS) {
            sinceRequest = 0;
            PacketDistributor.sendToServer(new MajinMarksRequestPacket(t.ordinal()));
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (ids.length == 0 || mc.level == null || mc.options.hideGui || mc.screen != null) return;
        // Sin respuesta reciente no hay presas: el servidor no contesta cuando la lista queda vacía.
        if (mc.level.getGameTime() - receivedAt > REFRESH_TICKS + 5) return;

        GuiGraphics g = e.getGuiGraphics();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(true);
        int bob = Math.round(Mth.sin((mc.level.getGameTime() + pt) * 0.15F));
        for (int i = 0; i < ids.length && i < bits.length; i++) {
            if (!(mc.level.getEntity(ids[i]) instanceof LivingEntity target) || !target.isAlive()) continue;
            // Por encima del nombre si lo lleva.
            double lift = target.getBbHeight() + (target.hasCustomName() || target instanceof Player ? 0.75 : 0.35);
            Vec3 at = target.getPosition(pt).add(0, lift, 0);
            float[] s = SenseKiOverlayRenderer.projectWorld(at, g.guiWidth(), g.guiHeight());
            if (s == null) continue;

            boolean catchable = (bits[i] & MajinMarks.CATCHABLE) != 0;
            boolean bonus = (bits[i] & MajinMarks.BONUS) != 0;
            int width = catchable && bonus ? CELL * 2 + GAP : CELL;
            int x = Math.round(s[0]) - width / 2, y = Math.round(s[1]) - CELL + bob;
            RenderSystem.enableBlend();
            if (catchable) {
                g.blit(TEX, x, y, 0, 0, CELL, CELL, CELL * 2, CELL);
                x += CELL + GAP;
            }
            if (bonus) g.blit(TEX, x, y, CELL, 0, CELL, CELL, CELL * 2, CELL);
            RenderSystem.disableBlend();
        }
    }
}
