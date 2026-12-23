package com.hmc.zenkai.client.clash;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.KiRamp;
import com.hmc.zenkai.client.MinigameClientClock;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.technique.clash.ClashResultPacket;
import com.hmc.zenkai.feature.technique.clash.ClashRosterPacket;
import com.hmc.zenkai.feature.technique.clash.ClashRules;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.List;

import static com.hmc.zenkai.client.overlay.SkillBar.*;

/**
 * HUD del choque de haces: EMPUJAS TU HAZ HASTA EL RIVAL. La barra es tu haz, con el color de tu ki; a un extremo tu equipo,
 * al otro el contrario, y pegada a él la zona perfecta (950 o más). Diseño A de la maqueta del 2026-12-22
 * ({@code .claude/banco/cerrado/2026-12-choque-ki/maqueta-hud-choque}); las piezas comunes con el agarre están en SkillBar.
 *
 * Durante una ronda nada depende del valor del rival: solo se ve SI pulsó (la marca de su ficha), nunca dónde. La posición del
 * cursor sale de ClashRules.cursor, la MISMA función con la que el servidor juzga.
 *
 * Fases: contacto (barra vacía y «¡CHOQUE DE HACES!»), minijuego (con una franja fina encima que dice cómo va el terreno), pulsado
 * (el valor propio y «esperando»), cierre de ronda y resultado (los dos haces, con el punto de choque yéndose hacia quien pierde, y
 * los puntos con el bonus de potencia aparte).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ClashBarOverlay {
    private ClashBarOverlay() {}

    private static final int LEN = 232, THICK = 10;
    /** La zona perfecta ocupa de 950 a 1000. */
    private static final int GOAL = Math.round(LEN * (1f - ClashRules.PERFECT_FROM / (float) ClashRules.MAX));
    private static final int CARD = 24, HELPER = 16, CARD_GAP = 9;
    private static final int MAX_NAME_W = 48;
    private static final int COLD = 0xFFE6F0FF;
    /** Color de quien aún no ha llegado en el roster (un tick). */
    private static final int NO_COLOR = 0x40A0FF;
    /** Recorrido del punto de choque desde el centro, en fracción de la barra, y lo mínimo que se aparta al ganar o perder. */
    private static final float SPAN = 0.46f, PUSH = 0.3f;
    /** Franja del terreno: alto, y distancia por encima de la barra. */
    private static final int GROUND_H = 4, GROUND_UP = 19;
    private static final float PUSH_TICKS = 10f, SPARK_TICKS = 8f, NUMBERS_TICKS = 8f, SURGE_TICKS = 24f, FLASH_TICKS = 8f;

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;
        if (!ClashClientState.active() || ClashClientState.params() == null) return;

        GuiGraphics g = e.getGuiGraphics();
        float k = scale(mc);
        g.pose().pushPose();
        g.pose().scale(k, k, 1f);
        int w = Math.round(g.guiWidth() / k), h = Math.round(g.guiHeight() / k);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        double t = MinigameClientClock.now();
        if (ClientConfig.clashBarStyle() == 1) drawVertical(g, mc, w, h, t);
        else drawHorizontal(g, mc, w, h, k, t);

        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
        g.pose().popPose();
    }

    // ── Disposición ─────────────────────────────────────────────────────────────────────────

    private static void drawHorizontal(GuiGraphics g, Minecraft mc, int w, int h, float k, double t) {
        int cx = w / 2, x = cx - LEN / 2, y = barY(h, k, 102, 48);
        g.pose().pushPose();
        g.pose().translate(x, y, 0f);
        drawBar(g, LEN, t);
        g.pose().popPose();

        int cardY = y + THICK / 2 - CARD / 2;
        drawTeam(g, mc, true, x - CARD_GAP, cardY, -1);
        drawTeam(g, mc, false, x + LEN + CARD_GAP, cardY, 1);

        Font font = mc.font;
        Component below = belowText();
        if (below != null) label(g, font, below, cx, y + THICK + 13, belowColor());
        Component above = aboveText();
        if (above != null) label(g, font, above, cx, y - 36, pressedPerfect() ? GOLD : WHITE);
        if (opening()) drawTitle(g, font, cx, y - 30, t);
        else if (!showsPush()) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0f);
            drawGround(g, 0, LEN, -GROUND_UP);
            g.pose().popPose();
        }
        Component hint = comebackText();
        if (hint != null) label(g, font, hint, cx, y + THICK + 26, comebackColor(t));
        drawSurge(g, font, cx, y - 54);
        if (showsPush()) {
            label(g, font, total(true, t), x + 34, y - 15, sideColor(true));
            label(g, font, total(false, t), x + LEN - 34, y - 15, sideColor(false));
        }
    }

    /** Barra a la derecha de la mirilla: mi equipo abajo, el rival arriba, y los rótulos a su derecha. */
    private static void drawVertical(GuiGraphics g, Minecraft mc, int w, int h, double t) {
        int len = Math.min(LEN, h - 150), cx = w / 2 + 90, top = h / 2 - len / 2 - 10;
        g.pose().pushPose();
        // Local +x = arriba en pantalla, local +y = derecha.
        g.pose().translate(cx - THICK / 2f, top + len, 0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(-90f));
        drawBar(g, len, t);
        if (!opening() && !showsPush()) drawGround(g, 0, len, -GROUND_UP);
        g.pose().popPose();

        drawTeam(g, mc, true, cx - CARD / 2, top + len + CARD_GAP, 1);
        drawTeam(g, mc, false, cx - CARD / 2, top - CARD_GAP - CARD - 10, 1);

        Font font = mc.font;
        int tx = cx + 16;
        Component above = aboveText(), below = belowText();
        if (above != null) side(g, font, above, tx, h / 2 - 22, pressedPerfect() ? GOLD : WHITE);
        if (below != null) side(g, font, below, tx, h / 2 - 8, belowColor());
        Component hint = comebackText();
        if (hint != null) side(g, font, hint, tx, h / 2 + 6, comebackColor(t));
        drawSurge(g, font, w / 2, h / 2 + 40);
        if (opening()) drawTitle(g, font, w / 2, h / 2 + 40, t);
        if (showsPush()) {
            side(g, font, total(false, t), tx, top + 6, sideColor(false));
            side(g, font, total(true, t), tx, top + len - 14, sideColor(true));
        }
    }

    private static void side(GuiGraphics g, Font font, Component text, int x, int y, int color) {
        label(g, font, text, x + font.width(text) / 2, y, color);
    }

    // ── Textos ──────────────────────────────────────────────────────────────────────────────

    private static boolean pressedPerfect() {
        return ClashClientState.pressed() && ClashClientState.pressedValue() >= ClashRules.PERFECT_FROM;
    }

    /** Lo que marcó mi pulsación, en cuanto pulso: antes no se sabía hasta el final. */
    private static Component aboveText() {
        if (!ClashClientState.pressed() || ClashClientState.result() >= 0) return null;
        String v = ZenkaiNumbers.screen(Math.round(ClashClientState.pressedValue()));
        return pressedPerfect() ? Component.translatable("zenkai.clash.perfect", v) : Component.literal(v);
    }

    private static Component belowText() {
        int res = ClashClientState.result();
        if (res >= 0) return Component.translatable(switch (res) {
            case ClashResultPacket.WIN -> "zenkai.clash.win";
            case ClashResultPacket.LOSE -> "zenkai.clash.lose";
            default -> "zenkai.clash.tie";
        });
        if (opening()) return null;
        // La ronda que viene: tras cerrar una, o mientras espero porque entré con otra en marcha.
        if (ClashClientState.beforeStart()) {
            return Component.translatable("zenkai.clash.round", ZenkaiNumbers.screen(ClashClientState.round() + 1),
                    ZenkaiNumbers.screen(ClashRules.ROUNDS));
        }
        // Esperando también si MI barra acabó sin pulsar: el choque sigue hasta que termine la del último en llegar.
        return Component.translatable(ClashClientState.pressed() || ClashClientState.myBarOver()
                ? "zenkai.clash.waiting" : "zenkai.clash.press");
    }

    private static int belowColor() {
        return switch (ClashClientState.result()) {
            case ClashResultPacket.WIN -> GOLD;
            case ClashResultPacket.LOSE -> RED;
            case ClashResultPacket.TIE -> COLD;
            default -> ClashClientState.pressed() ? OFFWHITE : WHITE;
        };
    }

    /** Total de un equipo, con el bonus de potencia aparte («960 +100») para que se entienda de dónde sale. */
    private static Component total(boolean mine, double t) {
        int all = mine ? ClashClientState.mineValue() : ClashClientState.rivalValue();
        int bonus = mine ? ClashClientState.mineBonus() : ClashClientState.rivalBonus();
        float k = ClashClientState.result() < 0 ? 1f : clamp01((t - ClashClientState.resultAt()) / NUMBERS_TICKS);
        String s = ZenkaiNumbers.screen(Math.round(Math.max(0, all - bonus) * k));
        if (bonus != 0 && k >= 1f) s += (bonus > 0 ? " +" : " -") + ZenkaiNumbers.screen(Math.abs(bonus));
        return Component.literal(s);
    }

    private static int sideColor(boolean mine) {
        int s = state(mine);
        return s == 1 ? GOLD : s == 2 ? COLD : OFFWHITE;
    }

    /** «¡CHOQUE DE HACES!»: solo al empezar, no entre rondas. */
    private static boolean opening() {
        return ClashClientState.beforeStart() && ClashClientState.round() == 0;
    }

    /** ¿Se enseñan los dos haces empujándose, en vez de mi aguja? */
    private static boolean showsPush() {
        return ClashClientState.result() >= 0 || ClashClientState.revealing();
    }

    /** La remontada se enseña siempre, para que se sepa que existe: apagada hasta que sirve, dorada cuando se puede usar. */
    private static Component comebackText() {
        var key = com.hmc.zenkai.client.input.KeyBindings.CHARGE_KI;
        if (key == null || ClashClientState.result() >= 0 || opening()) return null;
        if (!ClashClientState.comebackLeft()) return Component.translatable("zenkai.clash.comeback.used");
        if (!ClashClientState.canPayComeback()) return Component.translatable("zenkai.clash.comeback.no_ki");
        if (!ClashClientState.losing()) return Component.translatable("zenkai.clash.comeback.later", key.getTranslatedKeyMessage());
        return Component.translatable("zenkai.clash.comeback", key.getTranslatedKeyMessage(),
                ZenkaiNumbers.screen(Math.round(100 * ClashRules.COMEBACK_KI)));
    }

    private static int comebackColor(double t) {
        if (ClashClientState.sinceDenied() < 6) return WHITE;   // contesta a la tecla
        if (!ClashClientState.comebackLeft()) return MUTED;
        if (!ClashClientState.canPayComeback()) return ClashClientState.losing() ? RED : MUTED;
        if (!ClashClientState.losing()) return MUTED;
        return Math.floorMod((long) (t / 8.0), 2L) == 0 ? GOLD : WHITE;
    }

    /** «¡REMONTADA!» sobre la barra, dorado si es mía y rojo si es del rival. */
    private static void drawSurge(GuiGraphics g, Font font, int cx, int y) {
        double since = ClashClientState.sinceSurge();
        if (since < 0 || since >= SURGE_TICKS) return;
        boolean mine = ClashClientState.surgeMine();
        float s = mine ? (since < 3 ? 2.25f : 2f) : 1f;
        g.pose().pushPose();
        g.pose().translate(cx, y, 0f);
        g.pose().scale(s, s, 1f);
        label(g, font, Component.translatable(mine ? "zenkai.clash.comeback.mine" : "zenkai.clash.comeback.rival"), 0, -4, mine ? GOLD : RED);
        g.pose().popPose();
    }

    private static void drawTitle(GuiGraphics g, Font font, int cx, int y, double t) {
        double since = t - ClashClientState.receivedAt();
        float s = since >= 5 && since < 7 ? 2.25f : 2f;
        g.pose().pushPose();
        g.pose().translate(cx, y, 0f);
        g.pose().scale(s, s, 1f);
        label(g, font, Component.translatable("zenkai.clash.contact"), 0, -4, GOLD);
        g.pose().popPose();
    }

    // ── Barra (espacio local: x a lo largo, 0..len; y a lo ancho, 0..THICK) ─────────────────

    private static void drawBar(GuiGraphics g, int len, double t) {
        frame(g, 0, 0, len, THICK);
        if (showsPush()) { drawPush(g, len, t); return; }

        int goal = Math.max(6, GOAL * len / LEN);
        zone(g, len - goal, 0, goal, THICK);
        int m = len - goal + goal / 2;
        for (int i = 0; i < 4; i++) box(g, m - 3 + i, -8 + i, 7 - 2 * i, 1, GOLD);   // flecha sobre la zona perfecta
        for (float q : new float[]{0.4f, 0.7f}) {
            box(g, (int) (len * q), 0, 1, 2, LINE);
            box(g, (int) (len * q), THICK - 2, 1, 2, LINE);
        }
        if (!ClashClientState.beforeStart()) {
            int nx = (int) Math.round(ClashClientState.cursorNow() / ClashRules.MAX * (len - 1));
            drawBeam(g, 0, nx, colorOf(ClashClientState.rosterMine()), 1, false, t);
            needle(g, nx, 0, THICK, pressedPerfect() ? GOLD : WHITE);
            double since = t - ClashClientState.pressedAt();
            if (pressedPerfect() && since < SPARK_TICKS) spark(g, nx, THICK / 2, clamp01(since / SPARK_TICKS));
        }
        // Tiempo: una línea que se encoge hacia el centro, roja al final. Sin cifra: la decisión es la aguja.
        float left = clamp01(1.0 - ClashClientState.elapsed() / ClashClientState.params().duration());
        int half = Math.round(len * left / 2f);
        box(g, -1, THICK + 5, len + 2, 4, VOID);
        box(g, len / 2 - half, THICK + 6, 2 * half, 2, left > 0.25f ? OFFWHITE : RED);
    }

    /** Resultado: los dos haces enteros y el punto de choque yéndose hacia el que pierde. */
    private static void drawPush(GuiGraphics g, int len, double t) {
        int res = ClashClientState.result();
        float at = ClashClientState.groundNow() * SPAN, k = 0f;
        if (res >= 0) {
            // Ganar por poco también se tiene que ver ganado.
            k = clamp01((t - ClashClientState.resultAt()) / PUSH_TICKS);
            float end = res == ClashResultPacket.WIN ? Math.max(at, PUSH) : res == ClashResultPacket.LOSE ? Math.min(at, -PUSH) : 0f;
            at += (end - at) * easeOut(k);
        }
        int x = Math.round(len * (0.5f + at));
        drawBeam(g, 0, x, colorOf(ClashClientState.rosterMine()), 1, res == ClashResultPacket.LOSE, t);
        drawBeam(g, x, len, colorOf(ClashClientState.rosterRival()), -1, res == ClashResultPacket.WIN, t);
        box(g, x - 5, -3, 10, THICK + 6, VOID);
        box(g, x - 4, -2, 8, THICK + 4, WHITE);
        if (res >= 0) spark(g, x, THICK / 2, k);
    }

    /** El terreno durante la ronda, en una franja fina: mi color hasta el punto de choque y el del rival desde ahí. */
    private static void drawGround(GuiGraphics g, int x0, int len, int y) {
        int x = x0 + Math.round(len * (0.5f + ClashClientState.groundNow() * SPAN));
        box(g, x0 - 1, y - 1, len + 2, GROUND_H + 2, VOID);
        box(g, x0, y, x - x0, GROUND_H, KiRamp.of(colorOf(ClashClientState.rosterMine())).color());
        box(g, x, y, x0 + len - x, GROUND_H, KiRamp.of(colorOf(ClashClientState.rosterRival())).color());
        // Remontada: el tramo de quien la usó se enciende en blanco y se apaga.
        double since = ClashClientState.sinceSurge();
        if (since >= 0 && since < FLASH_TICKS) {
            int glow = (int) (255 * (1.0 - since / FLASH_TICKS)) << 24 | 0xFFFFFF;
            if (ClashClientState.surgeMine()) box(g, x0, y, x - x0, GROUND_H, glow);
            else box(g, x, y, x0 + len - x, GROUND_H, glow);
        }
        box(g, x0 + len / 2 - 1, y - 2, 2, GROUND_H + 4, LINE);   // el centro, que es de donde se remonta
        box(g, x - 3, y - 3, 6, GROUND_H + 6, VOID);
        box(g, x - 2, y - 2, 4, GROUND_H + 4, WHITE);
    }

    private static int colorOf(List<ClashRosterPacket.Member> side) {
        return side.isEmpty() ? NO_COLOR : side.get(0).rgb();
    }

    /** Un haz: contorno oscuro, color, caliente y blanco, con vetas que avanzan. {@code dim} = el que pierde. */
    private static void drawBeam(GuiGraphics g, int x0, int x1, int rgb, int dir, boolean dim, double t) {
        if (x1 <= x0) return;
        KiRamp r = KiRamp.of(rgb);
        int[] c = dim ? new int[]{KiRamp.dim(r.dark(), 0.5), KiRamp.dim(r.color(), 0.55), KiRamp.dim(r.color(), 0.6),
                KiRamp.dim(r.color(), 0.75)} : new int[]{r.dark(), r.color(), r.hot(), WHITE};
        for (int i = 0; i < 4; i++) box(g, x0, i, x1 - x0, THICK - 2 * i, c[i]);
        int shift = (int) Math.floor(t * 1.5) * dir;
        for (int x = x0 + Math.floorMod(shift - x0, 17) - 17; x < x1; x += 17) {
            int a = Math.max(x0, x), b = Math.min(x1, x + 5);
            box(g, a, 1, b - a, 1, c[2]);
            box(g, a, THICK - 2, b - a, 1, c[2]);
        }
    }

    // ── Equipos ─────────────────────────────────────────────────────────────────────────────

    /** 0 en curso, 1 ganó, -1 perdió, 2 empate. */
    private static int state(boolean mine) {
        return switch (ClashClientState.result()) {
            case ClashResultPacket.WIN -> mine ? 1 : -1;
            case ClashResultPacket.LOSE -> mine ? -1 : 1;
            case ClashResultPacket.TIE -> 2;
            default -> 0;
        };
    }

    /** El líder junto a la barra y los ayudantes hacia fuera, más pequeños.
     *  @param x borde de la ficha del líder más cercano al centro @param dir hacia dónde crece el equipo */
    private static void drawTeam(GuiGraphics g, Minecraft mc, boolean mine, int x, int y, int dir) {
        var side = mine ? ClashClientState.rosterMine() : ClashClientState.rosterRival();
        int state = state(mine);
        for (int i = 0; i < side.size(); i++) {
            var m = side.get(i);
            int size = i == 0 ? CARD : HELPER, cardX = dir < 0 ? x - size : x, cardY = y + (CARD - size) / 2;
            boolean me = m.entityId() == mc.player.getId();
            boolean pressed = me ? ClashClientState.pressed() : m.pressed();
            drawCard(g, mc, cardX, cardY, size, faceOf(mc, m), m.rgb(), state, pressed && state == 0);
            if (i == 0) {
                String name = me ? Component.translatable("zenkai.clash.you").getString() : m.name();
                label(g, mc.font, Component.literal(fitName(mc.font, name, MAX_NAME_W)), cardX + size / 2, y + 31,
                        state == 1 ? GOLD : state == -1 ? MUTED : WHITE);
            } else if (showsPush()) {
                // Lo que aportó cada ayudante; un guion si no contó (se deja fuera a quien habría restado).
                label(g, mc.font, Component.literal(m.value() < 0 ? "-" : ZenkaiNumbers.screen(m.value())),
                        cardX + size / 2, cardY + size + 5, m.value() < 0 ? MUTED : OFFWHITE);
            }
            x += dir * (size + CARD_GAP);
        }
        float mult = mine ? ClashClientState.multMine() : ClashClientState.multRival();
        if (mult > 1.001f && !side.isEmpty()) {
            int cx = dir < 0 ? x + sumWidth(side.size()) - CARD / 2 : x - sumWidth(side.size()) + CARD / 2;
            label(g, mc.font, Component.literal("\u00D7" + ZenkaiNumbers.format((double) mult)), cx, y - 14, GOLD);
        }
    }

    private static int sumWidth(int members) { return CARD + CARD_GAP + (members - 1) * (HELPER + CARD_GAP); }

    private static void drawCard(GuiGraphics g, Minecraft mc, int x, int y, int size, Face face, int rgb, int state,
                                 boolean done) {
        box(g, x - 3, y - 3, size + 6, size + 6, VOID);
        box(g, x - 2, y - 2, size + 4, size + 4, state == 1 ? GOLD : state == -1 ? 0xFF464650 : KiRamp.of(rgb).color());
        box(g, x - 1, y - 1, size + 2, size + 2, VOID);
        if (face != null) face.draw(g, x, y, size);
        else {
            box(g, x, y, size, size, 0xFF2A2A33);
            g.drawCenteredString(mc.font, "?", x + size / 2, y + size / 2 - 4, 0xFFAAAAAA);
        }
        if (state == -1) box(g, x, y, size, size, PLATE);
        if (done) {   // ya fijó su barra: solo dice QUE pulsó, no dónde
            int cx = x + size - 5, cy = y + size - 5;
            box(g, cx - 1, cy - 1, 10, 9, VOID);
            int[] dy = {3, 4, 5, 4, 3, 2, 1};
            for (int i = 0; i < dy.length; i++) box(g, cx + i, cy + dy[i] - 1, 1, 2, WHITE);
        }
    }

    private static Face faceOf(Minecraft mc, ClashRosterPacket.Member m) {
        if (m.isPlayer()) {
            var conn = mc.getConnection();
            var info = conn == null ? null : conn.getPlayerInfo(m.uuid());
            return Face.of(info != null ? info.getSkin() : DefaultPlayerSkin.get(m.uuid()));
        }
        return mobFace(mc, m.entityId());
    }

    private static String fitName(Font font, String name, int maxW) {
        if (font.width(name) <= maxW) return name;
        String dots = "…";
        return font.plainSubstrByWidth(name, maxW - font.width(dots)).stripTrailing() + dots;
    }

    /**
     * Cara de la ficha: región 8x8 en (8,8) de una textura con el formato de la skin del jugador,
     * más la capa de sombrero en (40,8). Las coordenadas se escalan con el ancho real de la
     * textura (una de 128 px tiene la cara en (16,16)) y el alto se respeta (64x32 de las skins
     * antiguas y del esqueleto vanilla).
     * {@code hat} solo cuando el modelo PINTA esa capa: los rigs GeckoLib del mod no tienen hueso
     * de sombrero y en shadow_clone.png esa región es un relleno oscuro opaco que tapaba la cara.
     */
    private record Face(ResourceLocation tex, int texW, int texH, boolean hat) {
        static Face of(PlayerSkin skin) { return new Face(skin.texture(), 64, 64, true); }

        void draw(GuiGraphics g, int x, int y, int size) {
            int k = Math.max(1, texW / 64);
            g.blit(tex, x, y, size, size, 8 * k, 8 * k, 8 * k, 8 * k, texW, texH);
            if (hat) g.blit(tex, x, y, size, size, 40 * k, 8 * k, 8 * k, 8 * k, texW, texH);
        }
    }

    /** Medidas reales de cada textura de mob ya leída: se leen UNA vez del ResourceManager, no
     *  por frame. -1 en las que no se pudieron leer (no se reintenta). */
    private static final java.util.Map<ResourceLocation, int[]> TEX_SIZES = new java.util.HashMap<>();

    /**
     * Cara del rival si es un mob con el formato de skin humanoide: la Sombra
     * (lleva la skin de su dueño) y los mobs
     * vanilla que se renderizan con HumanoidModel (zombi, esqueleto, piglin…). Cualquier otro
     * modelo tiene la textura en otro formato y daría un recorte sin sentido: «?». También «?»
     * si la entidad no está cargada en el cliente.
     */
    private static Face mobFace(Minecraft mc, int entityId) {
        var entity = mc.level.getEntity(entityId);
        if (entity == null) return null;
        var typed = mc.getEntityRenderDispatcher().getRenderer(entity);
        // Vista sin captura para los instanceof: con EntityRenderer<? super Entity> javac rechaza
        // el cast a LivingEntityRenderer (su T extiende LivingEntity, no puede ser supertipo de
        // Entity). getTextureLocation sigue yendo por `typed`, que sí acepta la entidad.
        net.minecraft.client.renderer.entity.EntityRenderer<?> renderer = typed;
        boolean humanoid, geckolib = false;
        if (renderer instanceof software.bernie.geckolib.renderer.GeoEntityRenderer<?>) {
            geckolib = true;
            humanoid = entity instanceof com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
        } else {
            humanoid = renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?> lr
                    && lr.getModel() instanceof net.minecraft.client.model.HumanoidModel<?>;
        }
        if (!humanoid) return null;
        ResourceLocation tex = typed.getTextureLocation(entity);
        int[] size = TEX_SIZES.computeIfAbsent(tex, ClashBarOverlay::readSize);
        if (size[0] <= 0) return null;
        return new Face(tex, size[0], size[1], !geckolib);
    }

    private static int[] readSize(ResourceLocation tex) {
        try (var in = Minecraft.getInstance().getResourceManager().open(tex);
             var img = com.mojang.blaze3d.platform.NativeImage.read(in)) {
            return new int[]{img.getWidth(), img.getHeight()};
        } catch (Exception ex) {
            return new int[]{-1, -1};
        }
    }
}
