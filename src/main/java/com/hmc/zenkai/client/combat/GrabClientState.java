package com.hmc.zenkai.client.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.MinigameClientClock;
import com.hmc.zenkai.feature.combat.GrabEscapePressPacket;
import com.hmc.zenkai.feature.combat.GrabSkillCheck;
import com.hmc.zenkai.feature.combat.GrabStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.hmc.zenkai.client.overlay.SkillBar.*;

/**
 * Lado cliente del AGARRE para quien está agarrado: guarda el estado que manda GrabStatePacket, le anula el
 * movimiento, se queda con sus clics y su espacio (que ya no golpean ni saltan: son el botón del skill check)
 * y dibuja la barra con la aguja y la zona de acierto.
 *
 * La posición de la aguja y la zona salen de GrabSkillCheck, la MISMA matemática con la que el servidor juzga la
 * pulsación; aquí solo se pinta y se avisa de qué check era y cuántos ticks llevaba la aguja. El acierto lo decide
 * el servidor (PhysicalCombatServer.onEscapePress).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class GrabClientState {
    private GrabClientState() {}

    private static boolean held;
    private static int checkIndex = -1;
    private static long seed;
    private static float zoneSize = 0.2f;
    private static int needleTicks = 18;
    private static int checksDone, checksNeeded;
    private static int holdLeft;
    /** Instante (MinigameClientClock, tiempo real) en que llegó el último paquete: origen de la aguja. */
    private static double stateAt;
    /** Tick de juego de ese mismo paquete: el tope del agarre va en ticks del servidor. */
    private static long heldSince;
    private static boolean pressed;
    private static int lastResult;
    private static double resultAt = -100;

    /** Posición (0..1) donde quedó la aguja al pulsar; -1 si el check caducó sin pulsar. Se queda fija durante el destello. */
    private static double frozenPos = -1;
    /** Inicio (0..1) de la zona del último check: tras el fallo sigue a la vista, para ver por cuánto se falló. */
    private static double lastZone = -1;

    private static final int BAR_W = 168, BAR_H = 8, LINK_STEP = 12;
    /** Cuánto se enseña el resultado de un intento. */
    private static final double SHOW_TICKS = 14;

    public static void accept(GrabStatePacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!p.held()) { reset(); return; }
        double now = MinigameClientClock.now();
        boolean newCheck = p.checkIndex() != checkIndex;
        held = true;
        checkIndex = p.checkIndex();
        seed = p.seed();
        zoneSize = p.zoneSize();
        needleTicks = p.needleTicks();
        checksDone = p.checksDone();
        checksNeeded = p.checksNeeded();
        holdLeft = p.holdTicks();
        stateAt = now;
        heldSince = mc.level.getGameTime();
        if (checkIndex >= 0) lastZone = GrabSkillCheck.zoneStart(seed, checkIndex, zoneSize);
        if (p.lastResult() != 0) {
            lastResult = p.lastResult();
            resultAt = now;
            if (!pressed) frozenPos = -1;   // caducó sin pulsar: no hay posición que enseñar
        }
        if (newCheck) pressed = false;
    }

    private static void reset() {
        held = false;
        checkIndex = -1;
        pressed = false;
    }

    /** ¿Está el jugador local sujeto por un agarre? Caduca solo si el aviso de soltar se pierde. */
    public static boolean isHeld() {
        Minecraft mc = Minecraft.getInstance();
        if (!held || mc.level == null) return false;
        // holdLeft > 1 millón de ticks = agarre sin límite: no caduca por tiempo, solo por el aviso de soltar.
        if (holdLeft < 1_000_000 && mc.level.getGameTime() - heldSince > holdLeft + 60) { reset(); return false; }
        return true;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { reset(); }

    /** Agarrado = ni andar, ni saltar, ni agacharse, ni volar: sujeto delante del agarrador. */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent e) {
        if (!isHeld()) return;
        Input in = e.getInput();
        in.forwardImpulse = 0f;
        in.leftImpulse = 0f;
        in.up = false;
        in.down = false;
        in.left = false;
        in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    /** SALTAR = pulsar el check. Los clics se CONSUMEN siempre mientras se está agarrado (no hay golpe) pero no cuentan. */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !isHeld() || mc.screen != null) return;
        boolean press = false;
        while (mc.options.keyAttack.consumeClick()) { /* el clic NO pulsa el check: solo se descarta */ }
        while (mc.options.keyJump.consumeClick()) press = true;
        mc.options.keyAttack.setDown(false);
        if (!press || pressed || checkIndex < 0) return;
        pressed = true;
        float elapsed = (float) Math.max(0.0, MinigameClientClock.pressInstant() - stateAt);
        frozenPos = GrabSkillCheck.needlePos(elapsed, needleTicks);
        PacketDistributor.sendToServer(new GrabEscapePressPacket(checkIndex, elapsed));
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || !isHeld()) return;
        if (checksNeeded <= 0) return;   // sujeto sin escape posible por la barra (agarre + picado)
        GuiGraphics g = e.getGuiGraphics();
        double now = MinigameClientClock.now(), since = now - resultAt;

        float k = scale(mc);
        g.pose().pushPose();
        g.pose().scale(k, k, 1f);
        int cx = Math.round(g.guiWidth() / k) / 2, y = barY(Math.round(g.guiHeight() / k), k, 92, 32), x = cx - BAR_W / 2;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();

        frame(g, x, y, BAR_W, BAR_H);
        boolean active = checkIndex >= 0, showing = !active && since < SHOW_TICKS;
        boolean hit = lastResult == 1;
        if ((active || showing) && lastZone >= 0) {
            int zx = x + (int) Math.round(lastZone * (BAR_W - 1)), zw = (int) Math.round(zoneSize * (BAR_W - 1)) + 1;
            zone(g, zx, y, zw, BAR_H);
            if (showing && !hit) box(g, zx, y, zw, BAR_H, PLATE);
            double pos = active && !pressed ? GrabSkillCheck.needlePos(Math.max(0.0, Math.min(2.0 * needleTicks, now - stateAt)), needleTicks)
                    : frozenPos;
            if (pos >= 0) {
                int nx = x + (int) Math.round(pos * (BAR_W - 1));
                needle(g, nx, y, BAR_H, active ? WHITE : hit ? GOLD : RED);
                if (showing && hit) spark(g, nx, y + BAR_H / 2, clamp01(since / SHOW_TICKS));
            }
        }

        // Eslabones: cada acierto rompe uno.
        int lx = cx - (checksNeeded * LINK_STEP - 4) / 2, ly = y - 15;
        for (int i = 0; i < checksNeeded; i++, lx += LINK_STEP) {
            box(g, lx - 1, ly - 1, 10, 8, VOID);
            if (i < checksDone) {
                box(g, lx, ly, 3, 6, GOLD);
                box(g, lx + 5, ly, 3, 6, GOLD);
            } else {
                box(g, lx, ly, 8, 6, LINE);
                box(g, lx + 2, ly + 2, 4, 2, VOID);
            }
        }

        // La tecla de saltar que tenga asignada el jugador; se hunde un píxel al pulsarla.
        Component key = mc.options.keyJump.getTranslatedKeyMessage();
        boolean down = active && pressed || showing;
        int kw = mc.font.width(key) + 10, kx = cx - kw / 2, ky = y + BAR_H + 8 + (down ? 1 : 0);
        box(g, kx - 1, ky - 1, kw + 2, 14, VOID);
        box(g, kx, ky, kw, 12, 0xFF3A3A46);
        box(g, kx, ky, kw, 1, 0xFF6A6A78);
        if (!down) box(g, kx, ky + 10, kw, 2, 0xFF22222A);
        g.drawString(mc.font, key, kx + 5, ky + 2, active ? WHITE : MUTED);

        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        g.pose().popPose();
    }
}
