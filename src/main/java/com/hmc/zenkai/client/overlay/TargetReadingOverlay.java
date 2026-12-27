package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.ComboClientState;
import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.client.LockTargetInfoClientState;
import com.hmc.zenkai.feature.combat.DefenseCurve;
import com.hmc.zenkai.feature.combat.KiFist;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skills.SkillToggles;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.sense.SenseKiDataPacket;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.Locale;

/**
 * Panel del objetivo fijado (Ki Sense nivel 2+), pegado a él. Crece con el dominio: la vida (nivel 2, a cuartos), ki y
 * stamina (nivel 3) y, al nivel 5, los valores exactos con su porcentaje. Sin cifras sueltas ni estados: los estados
 * son los iconos de la llama.
 *
 * Sale con el sentido encendido o apagado: fijar a alguien basta para leerlo.
 *
 * Los datos los manda el servidor ya filtrados por nivel; aquí no hay gate que valga. Si el objetivo deja de venir en
 * los escaneos, su presencia caduca y el panel desaparece con ella.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class TargetReadingOverlay {
    private TargetReadingOverlay() {}

    private static final int W = 130;
    private static final int PAD = 5;
    private static final int STRIPE = 2;
    private static final int BAR_H = 4;
    private static final int LINE = 10;
    private static final int LABEL_W = 26;
    /** Aire entre el anillo del fijado y el panel. */
    private static final int RING_GAP = 6;
    /** Fila del combo y su separación del panel. */
    private static final int COMBO_H = 14, COMBO_GAP = 2;

    private static final int C_BG = 0xD9000000 | SenseKiOverlayRenderer.C_INK;
    private static final int C_TEXT = 0xFF000000 | SenseKiOverlayRenderer.C_CORE;
    private static final int C_DIM = 0xFF9BAFB9;
    private static final int C_TRACK = 0xFF2F434E;
    private static final int C_HEALTH = 0xFF000000 | SenseKiOverlayRenderer.C_LOW_HEALTH;
    private static final int C_KI = 0xFF000000 | SenseKiOverlayRenderer.C_KI;
    private static final int C_STAMINA = 0xFF000000 | SenseKiOverlayRenderer.C_STAMINA;

    /** Lo que suma la fila de veredictos (puño y ki) bajo las barras. */
    private static final int VERDICT_H = 12;
    private static final int ICON = 7;
    private static final String[] FIST_ICON = {".##.##.", "#..#..#", "#######", "######.", "#######", ".#####.", ".####.."};
    private static final String[] KI_ICON = {"...#...", "..###..", ".#####.", "#######", ".#####.", "..###..", "...#..."};
    private static final String[] SHIELD_ICON = {"#######", "#..#..#", "#..#..#", "#######", "#..#..#", ".#.#.#.", "..###.."};
    private static final int[] VERDICT_COLORS = {0xFF6EE66E, 0xFFFFE066, 0xFFFFA046, 0xFFFF5A5A};

    private static final String[] STRENGTH_KEYS = {
            "hud.zenkai.ki_sense.strength.faint",
            "hud.zenkai.ki_sense.strength.inferior",
            "hud.zenkai.ki_sense.strength.comparable",
            "hud.zenkai.ki_sense.strength.superior",
            "hud.zenkai.ki_sense.strength.overwhelming",
            "hud.zenkai.ki_sense.strength.colossal",
            "hud.zenkai.ki_sense.strength.unfathomable",
    };

    /** Lado del rival en el que quedó el panel (1 derecha, -1 izquierda): los números de daño salen por el otro. */
    private static int side = 1;

    static int side() { return side; }

    /** Lo último de la lectura: nada del Ki Sense se dibuja encima. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null) return;
        int id = LockOnClientState.targetId();
        if (id < 0 || !(mc.level.getEntity(id) instanceof LivingEntity le)) return;
        GuiGraphics g = e.getGuiGraphics();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(true);
        float chain = ComboClientState.left(partial);
        int below = chain > 0f ? COMBO_GAP + COMBO_H : 0;
        int[] at = panel(mc, g, le, id, partial, below);
        if (chain <= 0f) return;
        // Sin lectura (Ki Sense bajo) la fila del combo ocupa el sitio del panel.
        if (at == null) at = place(mc, g, le, id, partial, COMBO_H, 0);
        else at[1] += COMBO_GAP;
        if (at != null) combo(g, mc.font, at[0], at[1], chain);
    }

    /** Fila «COMBO ▬▬ x7»: la barra es el tiempo que queda para el siguiente golpe. */
    private static void combo(GuiGraphics g, Font font, int x, int y, float left) {
        g.fill(x, y, x + W, y + COMBO_H, C_BG);
        g.fill(x, y, x + STRIPE, y + COMBO_H, 0xFF000000 | SenseKiOverlayRenderer.C_GOLD);
        int tx = x + STRIPE + PAD, right = x + W - PAD;
        Component word = Component.translatable("hud.zenkai.combo.label");
        String count = "x" + ZenkaiNumbers.screen((long) ComboClientState.hits());
        g.drawString(font, word, tx, y + 3, C_DIM, false);
        g.drawString(font, count, right - font.width(count), y + 3, 0xFF000000 | SenseKiOverlayRenderer.C_GOLD, false);
        int x0 = tx + font.width(word) + 5, x1 = right - Math.max(font.width("x99"), font.width(count)) - 5;
        g.fill(x0, y + 5, x1, y + 5 + BAR_H, C_TRACK);
        g.fill(x0, y + 5, x0 + Math.round((x1 - x0) * Mth.clamp(left, 0f, 1f)), y + 5 + BAR_H, 0xFF000000 | SenseKiOverlayRenderer.C_GOLD);
    }

    /** Esquina de un cuadro de alto {@code h} junto al anillo del rival, dejando {@code below} píxeles libres debajo. */
    private static int[] place(Minecraft mc, GuiGraphics g, LivingEntity le, int id, float partial, int h, int below) {
        float[] ring = LockOnMarkerRenderer.ringOnScreen(mc, le, partial, g.guiWidth(), g.guiHeight());
        if (ring == null) return null;
        // A la derecha del rival, por fuera del anillo; si no cabe, a la izquierda.
        int gap = Math.max(48, Math.round(ring[2]) + RING_GAP);
        side = Math.round(ring[0]) + gap + W > g.guiWidth() - 4 ? -1 : 1;
        int x = Math.round(ring[0]) + (side > 0 ? gap : -gap - W);
        x = Mth.clamp(x, 4, Math.max(4, g.guiWidth() - W - 4));
        int y = Math.round(ring[1]) - h / 2;
        // De lejos el rival es pequeño y la fila de la llama y sus iconos cae a la altura del panel: este baja.
        float[] head = SenseKiClientState.flameHeightOver(id) > 0 ? HeadStack.base(le, partial, g.guiWidth(), g.guiHeight()) : null;
        if (head != null) y = Math.max(y, HeadStack.floor(id, head[1]) + 2);
        y = Mth.clamp(y, 4, Math.max(4, g.guiHeight() - h - below - 4));
        return new int[]{x, y};
    }

    /** Pinta la lectura. Devuelve {x, borde inferior}, o null si no hay nada que leer de este rival. */
    private static int[] panel(Minecraft mc, GuiGraphics g, LivingEntity le, int id, float partial, int below) {
        if (SenseKiClientState.level() < 2) return null;
        SenseKiDataPacket.Entry en = SenseKiClientState.entry(id);
        if (en == null || en.has(SenseKiDataPacket.FLAG_DIVINE_UNKNOWN) || !en.hasHealth()) return null;

        SenseKiDataPacket.TargetReading r = SenseKiClientState.reading();
        boolean exact = r != null && r.entityId() == id;
        float health = !exact ? en.healthFraction() : r.bodyMax() <= 0 ? 0f : r.body() / (float) r.bodyMax();
        int ki = exact ? r.ki() : en.ki();
        int stamina = exact ? r.stamina() : en.stamina();
        int h = PAD * 2 + LINE * (2 + (ki >= 0 ? 1 : 0) + (stamina >= 0 ? 1 : 0));

        DefenseCurve.Verdict[] verdicts = verdicts(mc, id);
        Component resisted = verdicts == null ? null : resisted(mc);
        if (verdicts != null) h += VERDICT_H;
        if (resisted != null) h += VERDICT_H;

        int[] at = place(mc, g, le, id, partial, h, below);
        if (at == null) return null;
        draw(g, mc.font, at[0], at[1], h, en.strength(), health, ki, stamina, exact, verdicts, resisted);
        return new int[]{at[0], at[1] + h};
    }

    /** {puño, ki} contra el fijado, o null si aún no llegó su defensa o el jugador no tiene raza. */
    private static DefenseCurve.Verdict[] verdicts(Minecraft mc, int targetId) {
        if (mc.player == null || !LockTargetInfoClientState.has(targetId)) return null;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(mc.player);
        if (!att.isRaceChosen()) return null;
        double def = LockTargetInfoClientState.defense();
        boolean asPlayer = LockTargetInfoClientState.playerRules();
        double melee = att.computeMeleeFinal(), kiPower = att.computeKiPowerFinal();
        double fist = melee <= 0 ? 0 : Math.max(DefenseCurve.afterDefense(melee, def, asPlayer) / melee,
                DefenseCurve.minFraction(asPlayer));
        double beam = kiPower <= 0 ? 0 : KiCombatServer.kiDamageVsTarget(kiPower, kiPower, def, asPlayer) / kiPower;
        return new DefenseCurve.Verdict[]{DefenseCurve.Verdict.of(fist), DefenseCurve.Verdict.of(beam)};
    }

    /** «Puño de Ki -50%» si el rival resiste el plus de ki que llevas puesto ahora mismo; null si no hay nada que avisar. */
    private static Component resisted(Minecraft mc) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(mc.player);
        var resist = LockTargetInfoClientState.resistance();
        var held = mc.player.getMainHandItem();
        boolean fist = KiFist.rawBonus(mc.player, att) > 0;
        // El arma se mira en el ítem: ATTACK_DAMAGE no se sincroniza y KiInfusion.hasWeapon siempre daría que no en el cliente.
        boolean armed = held.getItem() instanceof ProjectileWeaponItem || held.getAttributeModifiers().modifiers().stream()
                .anyMatch(m -> m.attribute().equals(Attributes.ATTACK_DAMAGE));
        boolean infuse = armed && SkillToggles.isOn(mc.player, SkillEffects.KI_INFUSE);
        float amount = fist ? resist.fist() : infuse ? resist.infuse() : 0f;
        if (amount <= 0f) return null;
        return Component.translatable("hud.zenkai.ki_sense.resists",
                Component.translatable(fist ? "skill.zenkai.ki_fist" : "skill.zenkai.ki_infuse"), ZenkaiNumbers.percent(amount));
    }

    private static void draw(GuiGraphics g, Font font, int x, int y, int h, int strength, float health,
                             int ki, int stamina, boolean percent, DefenseCurve.Verdict[] verdicts, Component resisted) {
        int s = Mth.clamp(strength, 0, STRENGTH_KEYS.length - 1);
        int accent = s >= SenseKiDataPacket.STRENGTH_SUPERIOR
                ? 0xFF000000 | SenseKiOverlayRenderer.C_CORAL : C_TEXT;
        g.fill(x, y, x + W, y + h, C_BG);
        g.fill(x, y, x + STRIPE, y + h, 0xFF000000 | SenseKiOverlayRenderer.C_GOLD);

        int tx = x + STRIPE + PAD;
        int tw = W - STRIPE - PAD * 2;
        int ty = y + PAD;
        g.drawString(font, Component.translatable(STRENGTH_KEYS[s]), tx, ty, accent, false);
        ty += LINE + 1;
        ty = row(g, font, tx, ty, tw, "hud.zenkai.ki_sense.health", health, C_HEALTH, percent);
        if (ki >= 0) ty = row(g, font, tx, ty, tw, "hud.zenkai.ki_sense.ki", ki / 1000f, C_KI, percent);
        if (stamina >= 0) row(g, font, tx, ty, tw, "hud.zenkai.ki_sense.stamina", stamina / 1000f, C_STAMINA, percent);

        if (verdicts == null) return;
        // Dos columnas iguales a cada lado de un divisor de 2 px, cada veredicto centrado en la suya.
        int vy = y + h - PAD - ICON - (resisted != null ? VERDICT_H : 0);
        int half = tw / 2 - 1;
        g.fill(tx, vy - 4, tx + tw, vy - 3, C_TRACK);
        g.fill(tx + half, vy - 1, tx + half + 2, vy + 8, C_TRACK);
        verdict(g, font, tx, vy, half, FIST_ICON, verdicts[0]);
        verdict(g, font, tx + half + 2, vy, half, KI_ICON, verdicts[1]);
        if (resisted != null) marked(g, font, tx, vy + VERDICT_H, tw, SHIELD_ICON, resisted, VERDICT_COLORS[2]);
    }

    private static void verdict(GuiGraphics g, Font font, int x, int y, int width, String[] icon,
                                DefenseCurve.Verdict v) {
        Component word = Component.translatable("hud.zenkai.ki_sense.verdict." + v.name().toLowerCase(Locale.ROOT));
        marked(g, font, x, y, width, icon, word, VERDICT_COLORS[v.ordinal()]);
    }

    /** Icono y texto centrados juntos en ese ancho. */
    private static void marked(GuiGraphics g, Font font, int x, int y, int width, String[] icon, Component word, int color) {
        int ix = x + Math.max(0, (width - (ICON + 3 + font.width(word) - 1)) / 2);
        for (int row = 0; row < ICON; row++) {
            for (int col = 0; col < ICON; col++) {
                if (icon[row].charAt(col) == '#') g.fill(ix + col, y + row, ix + col + 1, y + row + 1, color);
            }
        }
        g.drawString(font, word, ix + ICON + 3, y, color, false);
    }

    private static int row(GuiGraphics g, Font font, int x, int y, int width, String key, float frac, int color,
                           boolean percent) {
        float f = Mth.clamp(frac, 0f, 1f);
        g.drawString(font, Component.translatable(key), x, y, C_DIM, false);
        int bx = x + LABEL_W;
        int barW = width - LABEL_W - (percent ? font.width("100%") + 4 : 0);
        g.fill(bx, y + 2, bx + barW, y + 2 + BAR_H, C_TRACK);
        int fw = Math.round(barW * f);
        if (fw > 0) g.fill(bx, y + 2, bx + fw, y + 2 + BAR_H, color);
        if (percent) {
            String pct = ZenkaiNumbers.percent(f);
            g.drawString(font, pct, x + width - font.width(pct), y, C_TEXT, false);
        }
        return y + LINE;
    }
}
