package com.hmc.zenkai.client.overlay.hud;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.event.tick.OverlayMetersSystem;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinAbsorption;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Nombre y explicación de los iconos de estado del HUD al pasar el ratón. Jugando el ratón está atrapado, así que se ve
 * con el chat o un inventario abiertos. Cada icono deja aquí su rectángulo al dibujarse (vale para los dos estilos de
 * HUD, con o sin escala). Claves de lang: {@code hud.zenkai.badge.<id>.name} y {@code .desc}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class BadgeTooltips {
    private BadgeTooltips() {}

    private static final int WRAP = 180;

    private record Area(float x1, float y1, float x2, float y2, String id) {}

    private static final List<Area> AREAS = new ArrayList<>();

    public static void clear() { AREAS.clear(); }

    public static void track(GuiGraphics g, int x, int y, int size, String id) {
        var pose = g.pose().last().pose();
        Vector3f a = pose.transformPosition(new Vector3f(x, y, 0));
        Vector3f b = pose.transformPosition(new Vector3f(x + size, y + size, 0));
        AREAS.add(new Area(a.x, a.y, b.x, b.y, id));
    }

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post e) {
        if (!(e.getScreen() instanceof ChatScreen || e.getScreen() instanceof AbstractContainerScreen<?>)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        for (Area a : AREAS) {
            if (e.getMouseX() >= a.x1() && e.getMouseX() < a.x2() && e.getMouseY() >= a.y1() && e.getMouseY() < a.y2()) {
                List<FormattedCharSequence> lines = new ArrayList<>();
                lines.add(Component.translatable("hud.zenkai.badge." + a.id() + ".name")
                        .withStyle(Style.EMPTY.withColor(color(a.id())).withBold(true)).getVisualOrderText());
                lines.addAll(mc.font.split(Component.translatable("hud.zenkai.badge." + a.id() + ".desc",
                        args(mc.player, a.id())), WRAP));
                e.getGuiGraphics().renderTooltip(mc.font, lines, e.getMouseX(), e.getMouseY());
                return;
            }
        }
    }

    private static int color(String id) {
        return switch (id) {
            case "will", "glimpse" -> 0xFFE680;
            case "strain", "parry_failed", "overload" -> 0xFF6666;
            case "kaioken", "combat" -> 0xFF8866;
            case "mass", "stolen", "majin_reform" -> 0xFF8FC8;
            case "stunned" -> 0xFFE066;
            case "moon", "transmission" -> 0xAAAAFF;
            case "legendary", "meter_pp" -> 0xFFE680;
            case "immortal" -> 0x8CE08C;
            case "divine", "meter_ue" -> 0xE090FF;
            default -> 0x9BE8FF;
        };
    }

    /** Las cifras que la explicación de cada icono lleva dentro. */
    private static Object[] args(LocalPlayer p, String id) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        return switch (id) {
            case "kaioken" -> new Object[]{ZenkaiNumbers.fmt2(com.hmc.zenkai.feature.mastery.MasteryEffects.kaiokenBonus(p, form.getKaioken()))};
            case "will" -> new Object[]{ZenkaiNumbers.fmt2(form.getWillBonus())};
            case "combat" -> new Object[]{mult(ServerConfig.inCombatBodyRegenMult())};
            case "glimpse" -> {
                var f = com.hmc.zenkai.feature.skilltree.FormGlimpse.activeForm(p);
                yield new Object[]{f == null ? "" : Component.translatable(com.hmc.zenkai.feature.forms.FormDef.nameKey(f)),
                        com.hmc.zenkai.feature.skilltree.FormGlimpse.timeLabel(com.hmc.zenkai.feature.skilltree.FormGlimpse.ticksLeft(p))};
            }
            case "earth_visit" -> new Object[]{com.hmc.zenkai.feature.player.EarthVisit
                    .remainingLabel(att.flags().getEarthVisitTicksLeft())};
            case "whis_ward" -> new Object[]{com.hmc.zenkai.feature.player.EarthVisit.remainingLabel(
                    com.hmc.zenkai.feature.master.WhisWard.ticksLeft(att, p.level().getGameTime()))};
            case "saiyan_pride" -> new Object[]{mult(com.hmc.zenkai.content.effect.SaiyanPrideEffect.STAT_MULT),
                    com.hmc.zenkai.feature.skilltree.FormGlimpse.timeLabel(com.hmc.zenkai.content.effect.SaiyanPrideEffect.ticksLeft(p))};
            case "legendary" -> new Object[]{mult(1.0 + ServerConfig.legendaryStateStatBonus())};
            case "meter_ui" -> new Object[]{percent(1.0 - att.getUiHeat() / 100.0), percent(att.flags().getUiDominion() / 100.0),
                    percent(OverlayMetersSystem.dodgeChance(att, OverlayMetersSystem.isUiForm(form.getFormId())) / 100.0)};
            case "meter_ue" -> new Object[]{percent(att.getUeCharge() / 100.0)};
            case "meter_pp" -> new Object[]{ZenkaiNumbers.screen((long) att.getArcosianPp()),
                    ZenkaiNumbers.screen((long) com.hmc.zenkai.event.tick.ArcosianPowerSystem.ppMax(p))};
            default -> new Object[0];
        };
    }

    private static String percent(double frac) {
        return Math.round(Math.max(0.0, Math.min(1.0, frac)) * 100.0) + "%";
    }

    private static String mult(double v) { return "x" + ZenkaiNumbers.fmt2(v); }
}
