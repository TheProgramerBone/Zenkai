package com.hmc.zenkai.event;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.ClientZenkaiPalTick;
import com.hmc.zenkai.client.aura.AuraClientState;
import com.hmc.zenkai.client.overlay.hud.HudBarsStyle;
import com.hmc.zenkai.client.overlay.hud.HudValueFormat;
import com.hmc.zenkai.client.overlay.hud.ModernStatsHud;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.client.InstantTransmissionClientState;
import com.hmc.zenkai.client.ParryClientState;
import com.hmc.zenkai.feature.combat.InCombatState;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

public final class ClientZenkaiHooks {

    private ClientZenkaiHooks() {}

    // =========================
    // Icons atlas
    // =========================
    public static final ResourceLocation ICONS_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");

    // =========================
    // Barras Body/Stamina/Ki (bars_empty.png / bars_full.png)
    // =========================
    // Generadas por tools/gen_bars.py (medidor de poder estilo escáner: paralelogramo inclinado
    // + punta de flecha, bordes duros) — ver ZenkaiUiCredits. Lienzo 256x64 CON alfa: cada barra
    // es un paralelogramo con esquinas transparentes (verificado a nivel de píxel), no un
    // rectángulo — cualquier overlay que se pinte encima tiene que respetar esa silueta (ver
    // drawTintedOverlay) o se sale por las esquinas inclinadas. bars_empty es el contorno/interior
    // vacío; bars_full es el mismo dibujo con el interior relleno de color sólido — el relleno
    // proporcional se hace recortando el ANCHO de origen de bars_full (igual que una barra de
    // maná/XP vanilla), así la punta derecha (el chevron) se queda vacía hasta que la barra está
    // casi llena, que es el efecto correcto sin tratarla como caso aparte.
    public static final ResourceLocation BARS_EMPTY_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/bars/bars_empty.png");
    public static final ResourceLocation BARS_FULL_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/bars/bars_full.png");

    // == tools/gen_bars.py (TEX_W/TEX_H/ROW_V/ROW_H): si esa geometría cambia ahí, regenerar el
    // PNG con el script y actualizar estas constantes a mano — el script no puede escribir aquí.
    private static final int BARS_TEX_W = 256;
    private static final int BARS_TEX_H = 64;
    private static final int BARS_SRC_V = 0;    // top del bloque de las 3 barras
    private static final int BARS_SRC_H = 64;   // alto del bloque completo
    private static final int BAR_ROW_H = 20;    // alto de cada banda individual
    private static final int ROW_V_BODY = 0;
    private static final int ROW_V_STAMINA = 22;
    private static final int ROW_V_KI = 44;
    // Ancho real de contenido por fila (SHEAR + BODY_W + TIP en el generador) — Body > Stamina >
    // Ki, la misma "cascada" que dibuja el contorno. drawStatBar centra el texto cur/max sobre
    // ESTE ancho (escalado), no sobre el ancho de bloque completo (igual para las 3 filas) — así
    // el número seca la misma escalera que la barra en vez de quedar alineado al mismo punto en
    // las tres filas. == tools/gen_bars.py ROW_CONTENT_W.
    private static final int ROW_CONTENT_W_BODY = 242;
    private static final int ROW_CONTENT_W_STAMINA = 224;
    private static final int ROW_CONTENT_W_KI = 206;

    public static final int C_BODY_KAIOKEN = 0xFFFF6633;  // quemando vida
    public static final int C_BODY_STRAIN  = 0xFF9966CC;  // fatiga, stats penalizadas
    /** Body crítico sin ningún otro estado activo: mismo lenguaje (lavado de color sobre el
     *  relleno) que Kaioken/strain, pero pulsando en vez de fijo para que llame la atención. */
    public static final int C_BODY_CRITICAL = 0xFFFF2A2A;
    public static final float BODY_CRITICAL_FRAC = 0.2f;

    public static final int ICONS_TEX_W = 256;
    public static final int ICONS_TEX_H = 256;

    private static final int ICON_CELL = 20;     // tamaño real de celda en el atlas
    public static final int ICON_DRAW = 20;     // tamaño al dibujar el icono
    private static final int BADGE_SIZE = 20;    // cuadrito contenedor
    private static final int BADGE_PAD = 2;

    // =========================
    // Layout HUD
    // =========================
    private static final int PANEL_X = 10;
    private static final int PANEL_Y = 10;

    /** Hueco a la izquierda del bloque de barras para la etiqueta (HP/STM/KI). */
    private static final int LABEL_GUTTER = 25;

    /** El texto de las barras (label, cur/max, PL) usaba SIEMPRE la fuente nativa de 9px, sin
     *  importar cuánto creciera hudBarsScale — el bloque se agrandaba y el texto se quedaba fijo,
     *  leyéndose cada vez más pequeño en proporción. Un primer intento ligó la escala de fuente a
     *  `barsScale * multiplicador` con un suelo de 1f (nunca por debajo de la fuente nativa) — eso
     *  es exactamente lo que rompía la alineación: con el slider bajo, la fila renderizada
     *  (rowDestH) podía quedar MÁS BAJA que esos 9px nativos, así que el suelo forzaba un texto
     *  más alto que su propia fila y `drawStatBar` lo clavaba arriba (offset 0) porque la resta
     *  daba negativa, desbordándose sobre la fila de abajo en vez de quedar centrado.
     *  computeTextScale() elimina el suelo: la fuente se deriva SIEMPRE del alto real de la fila
     *  ya escalada (rowDestH), así el texto encaja y queda centrado para cualquier valor del
     *  slider — crece o encoge exactamente igual que la textura, nunca por su cuenta. */
    private static final float TEXT_FILL_FRAC = 0.7f;

    /** Escala de fuente que hace que el texto ocupe TEXT_FILL_FRAC del alto ya escalado de una
     *  fila de barra — ver el javadoc de TEXT_FILL_FRAC para por qué ya no hay un suelo fijo. */
    private static float computeTextScale(Minecraft mc, float barsScale) {
        int rowDestH = Math.round(BAR_ROW_H * barsScale);
        return (rowDestH * TEXT_FILL_FRAC) / mc.font.lineHeight;
    }

    // =========================
    // Íconos
    // =========================
    private static final IconUV ICON_FLY = IconUV.grid(3, 0);
    private static final IconUV ICON_POTENTIAL_UNLOCKED = IconUV.grid(6,3);
    public static final IconUV ICON_IN_COMBAT = IconUV.grid(0, 0);
    /** Estados: celdas que el jugador ya conoce del resto de la interfaz; no se dibuja arte nuevo para ellos. */
    public static final IconUV ICON_KI_CHARGE = IconUV.grid(0, 2);
    private static final IconUV ICON_TURBO = IconUV.grid(1, 2);
    public static final IconUV ICON_KAIOKEN = IconUV.grid(2, 2);
    public static final IconUV ICON_TRANSFORMING = IconUV.grid(4, 2);
    /** El de las técnicas de ki. */
    public static final IconUV ICON_PREPARING = IconUV.grid(2, 1);
    public static final IconUV ICON_SUPPRESSING = IconUV.grid(4, 7);
    /** La pesa de la pestaña de entrenamiento. */
    private static final IconUV ICON_OVERLOAD = IconUV.grid(11, 1);
    // "Majin" en el HUD es SOLO PlayerVisualAttachment.hasMajinMark (la maldición/
    // posesión, ver MajinEffect/PersistentEffectsSystem). PlayerStateFlags llegó a tener un
    // campo isMajin aparte que no representaba nada real; se eliminó para no confundir los dos.
    private static final IconUV ICON_STRAIN = IconUV.grid(10, 1);
    private static final IconUV ICON_MOON = IconUV.grid(6, 0);
    private static final IconUV ICON_MAJIN = IconUV.grid(4, 0);
    private static final IconUV ICON_REFORM = IconUV.grid(6, 8);
    /** Rasgos permanentes: siempre a la vista, además de la sección «Estado» de la pantalla de estadísticas. */
    private static final IconUV ICON_DIVINE = IconUV.grid(5, 0);
    private static final IconUV ICON_IMMORTAL = IconUV.grid(11, 0);
    private static final IconUV ICON_LEGENDARY = IconUV.grid(5, 2);
    /** Celda del cooldown de Transmisión Instantánea — mismo ícono que
     *  InstantTransmissionCrosshairOverlay pinta sobre la mira mientras se mantiene TAB (ver
     *  drawInstantTransmissionIcon, expuesto para que la otra clase no duplique esta celda por
     *  su cuenta). */
    /** Parry (fila v=160 del atlas, ver tools/gen_parry_icons.py): el fallido se pinta con su
     *  cuenta atrás mientras dura el cooldown tras una ventana sin acierto. */
    private static final IconUV ICON_PARRY_FAILED = IconUV.grid(1, 8);
    /** Aturdido (fila v=160, celda 2; ver tools/gen_stun_assets.py): estrellas, con la cuenta atrás. */
    public static final IconUV ICON_STUNNED = IconUV.grid(2, 8);
    /** Inmune al aturdimiento (celda 3 de la misma fila): escudo con estrella, con la cuenta atrás. */
    private static final IconUV ICON_STUN_IMMUNE = IconUV.grid(3, 8);
    /** Alma con aureola (tools/gen_visit_soul_icon.py): la visita temporal a la Tierra de un jugador muerto. */
    private static final IconUV ICON_EARTH_VISIT = IconUV.grid(4, 8);
    /** Por debajo de este margen (2 h de Minecraft) la cifra de la visita parpadea en rojo. */
    private static final long EARTH_VISIT_WARN_TICKS = 2000L;
    private static final IconUV ICON_INSTANT_TRANSMISSION = IconUV.grid(1, 5);
    private static final IconUV ICON_INSTANT_TRANSMISSION_CHARGED = IconUV.grid(2, 5);

    // =========================
    // Relleno "vivo": el valor mostrado se desliza hacia el real en vez de saltar de golpe cada
    // frame, para que perder/ganar Body/Stamina/Ki se sienta como un drenaje, no un corte.
    // Estado por-cliente, no por-jugador: solo existe el jugador local aquí.
    // =========================
    private static float dispBody = -1f, dispStamina = -1f, dispKi = -1f;
    private static float lastBodyMax = -1f, lastStaminaMax = -1f, lastKiMax = -1f;

    /** Fracción por frame que el valor mostrado recorre hacia el real. Dependiente de framerate
     *  a propósito (es un flourish visual, no un dato de gameplay) — a 60 FPS converge en pocos
     *  frames, que es justo el efecto buscado. */
    private static final float SMOOTH_RATE = 0.25f;

    /**
     * Desliza `prevDisplayed` hacia `target`, o SALTA directo si es la primera vez, si `max`
     * cambió (cambio de forma/raza, no es un drenaje real) o si el salto es demasiado grande
     * para leerse como un drenaje continuo (login, revivir, teletransporte) — sin esto un salto
     * de 0 a full tras reconectar tardaría segundos en "rellenarse" en vez de aparecer ya lleno.
     */
    /** Máximo que representa la barra ENTERA: con «Genes rebrotando» es el de sin rebote, y lo que sobra se ve bloqueado. */
    public static int barKiMax(PlayerStatsAttachment s) {
        return s.pools().isRebound() ? Math.max(s.getEnergyMax(), s.pools().getRawEnergyMax()) : s.getEnergyMax();
    }

    public static int barStaminaMax(PlayerStatsAttachment s) {
        return s.pools().isRebound() ? Math.max(s.getStaminaMax(), s.pools().getRawStaminaMax()) : s.getStaminaMax();
    }

    public static float smoothTowards(float prevDisplayed, float target, float max, float prevMax) {
        if (prevDisplayed < 0f || max != prevMax || Math.abs(target - prevDisplayed) > max * 0.5f) {
            return target;
        }
        float next = prevDisplayed + (target - prevDisplayed) * SMOOTH_RATE;
        return Math.abs(next - target) < 0.05f ? target : next;
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        com.hmc.zenkai.client.overlay.hud.BadgeTooltips.clear();

        // F1: ocultar HUD vanilla → también ocultar el tuyo
        if (mc.options.hideGui) return;

        PlayerFormAttachment form = mc.player.getData(ZenkaiDataAttachments.PLAYER_FORM.get());

        PlayerStatsAttachment stats = mc.player.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        if (!stats.isRaceChosen()) return;

        GuiGraphics g = e.getGuiGraphics();

        // Dos estilos elegibles en la config de cliente (pedido del usuario, 2026-10-09): el
        // MODERNO vive en su propia clase; lo de abajo es el MINIMALISTA de siempre, sin cambios.
        if (ClientConfig.hudBarsStyle() == HudBarsStyle.MODERN) {
            ModernStatsHud.render(g, mc, stats, form);
            return;
        }

        // ========================
        // Barras (sin recuadro de fondo detrás: el propio arte de bars_empty.png ya hace de
        // fondo de cada barra individual — un recuadro extra alrededor de las 3 solo añadía un
        // segundo marco que no aportaba nada).
        // ========================
        float barsScale = ClientConfig.hudBarsScaleFrac();
        float textScale = computeTextScale(mc, barsScale);
        int barsDestW = Math.round(BARS_TEX_W * barsScale);
        int barsDestH = Math.round(BARS_SRC_H * barsScale);

        int panelH = barsDestH;

        // Layout interno. LABEL_GUTTER se escala con textScale (no con barsScale) porque lo que
        // tiene que caber ahí es el ANCHO DEL TEXTO ("STM"), que crece con textScale — a
        // textScale > 1 un hueco fijo se quedaría corto y el label invadiría el borde izquierdo
        // de la barra (a textScale < 1 sigue siendo válido, solo encoge el hueco de más).
        int barBlockX = PANEL_X + Math.round(LABEL_GUTTER * textScale);
        int barBlockY = PANEL_Y;

        // Fondo (contorno + puntas) de las 3 barras, una sola vez.
        g.blit(BARS_EMPTY_TEX, barBlockX, barBlockY, barsDestW, barsDestH,
                0f, BARS_SRC_V, BARS_TEX_W, BARS_SRC_H, BARS_TEX_W, BARS_TEX_H);

        long now = mc.player.level().getGameTime();
        KaiokenTier tier = form.getKaioken();
        boolean strained = form.isStrained(now);
        // El relleno ya es el color propio de cada barra (rojo/verde/cian, ver tools/gen_bars.py)
        // — no se puede reteñir limpio como la silueta gris de TechniqueIcons — así que
        // Kaioken/strain/crítico se avisan con un lavado translúcido encima del relleno
        // (drawTintedFill respeta la silueta real del paralelogramo, no un rectángulo).
        float bodyMax = stats.getBodyMax();
        float bodyPctRaw = bodyMax > 0 ? Mth.clamp(stats.getBody() / bodyMax, 0f, 1f) : 0f;
        int bodyOverlay = tier.isOn() ? (0x80000000 | (C_BODY_KAIOKEN & 0xFFFFFF))
                : strained ? (0x80000000 | (C_BODY_STRAIN & 0xFFFFFF))
                : (bodyPctRaw > 0f && bodyPctRaw <= BODY_CRITICAL_FRAC) ? criticalPulseColor() : 0;

        dispBody = smoothTowards(dispBody, stats.getBody(), bodyMax, lastBodyMax);
        lastBodyMax = bodyMax;
        dispStamina = smoothTowards(dispStamina, stats.getStamina(), barStaminaMax(stats), lastStaminaMax);
        lastStaminaMax = barStaminaMax(stats);
        dispKi = smoothTowards(dispKi, stats.getEnergy(), barKiMax(stats), lastKiMax);
        lastKiMax = barKiMax(stats);

        // ========================
        // 1) BODY
        // ========================
        drawStatBar(g, barBlockX, barBlockY, barsDestW, ROW_CONTENT_W_BODY, barsScale, textScale, ROW_V_BODY,
                pctOf(dispBody, bodyMax), stats.getBody(), (int) bodyMax, "HP", bodyOverlay, 1f);

        // ========================
        // 2) STAMINA
        // ========================
        drawStatBar(g, barBlockX, barBlockY, barsDestW, ROW_CONTENT_W_STAMINA, barsScale, textScale, ROW_V_STAMINA,
                pctOf(dispStamina, barStaminaMax(stats)), stats.getStamina(), stats.getStaminaMax(), "STM", 0,
                stats.getStaminaMax() / (float) barStaminaMax(stats));

        // ========================
        // 3) KI
        // ========================
        drawStatBar(g, barBlockX, barBlockY, barsDestW, ROW_CONTENT_W_KI, barsScale, textScale, ROW_V_KI,
                pctOf(dispKi, barKiMax(stats)), stats.getEnergy(), stats.getEnergyMax(), "KI", 0,
                stats.getEnergyMax() / (float) barKiMax(stats));

        // El % de poder en uso ya lo enseña KiChargeGaugeOverlay (el anillo sobre la hotbar) —
        // aquí solo queda el PL, en el mismo sitio de siempre (mismo textScale que las barras).
        int plY = PANEL_Y + panelH + 4;
        drawScaledString(g, mc, "PL " + ZenkaiNumbers.format(com.hmc.zenkai.client.CombatModeClientState.shownPowerLevel(mc, stats)),
                PANEL_X, plY, textScale, 0xFFFFE066);
        int plTextH = Math.round(mc.font.lineHeight * textScale);

        // ========================
        // CADA ICONO EN UNA SOLA LÍNEA (debajo del panel; el PL ya puede ocupar más alto que los
        // 9px nativos si textScale > 1, así que el hueco se calcula a partir de su altura real
        // en vez de un +12 fijo, para no solaparse con la fila de badges).
        // ========================
        int iconX = PANEL_X;
        int iconY = plY + plTextH + 4;
        boolean anyLabel = false;
        for (Badge b : collectBadges(mc, stats, form, tier, strained, now)) {
            if (b.label() != null && !b.label().isEmpty()) anyLabel = true;
            drawBadge(g, iconX, iconY, b);
            drawBadgeLabel(g, iconX, iconY, b.label(), b.labelColor());
            // Si la etiqueta es más ancha que el cuadro, el paso crece para no pisar la siguiente.
            int labelW = b.label() == null ? 0 : mc.font.width(b.label());
            iconX += Math.max(BADGE_SIZE, labelW) + BADGE_PAD;
        }
        // Medidores de Ultra Instinto / Ultra Ego en su propia fila, centrada bajo el PL y justo debajo de las insignias
        // (y de sus etiquetas si las hay).
        int rowW = com.hmc.zenkai.client.overlay.TransformMeterIcons.rowWidth(mc);
        if (rowW > 0) {
            int plW = Math.round(mc.font.width("PL " + ZenkaiNumbers.format(com.hmc.zenkai.client.CombatModeClientState.shownPowerLevel(mc, stats))) * textScale);
            int mx = PANEL_X + (com.hmc.zenkai.client.overlay.TransformMeterIcons.count(mc) == 1 ? Math.max(0, (plW - rowW) / 2) : 0);
            com.hmc.zenkai.client.overlay.TransformMeterIcons.render(g, mc, mx, iconY + BADGE_SIZE + (anyLabel ? 12 : 4));
        }
    }

    /** Un icono de estado del HUD: celda del atlas + etiqueta corta opcional ("x20", "12s").
     *  Los dos estilos (minimalista y ModernStatsHud) pintan la MISMA lista, cada uno a su manera. */
    public record Badge(String id, IconUV icon, String label, int labelColor, ResourceLocation form) {
        public Badge(String id, IconUV icon, String label, int labelColor) { this(id, icon, label, labelColor, null); }
        static Badge of(String id, IconUV icon) { return new Badge(id, icon, null, 0, null); }
        /** Insignia con el ICONO DE LA FORMA del atlas del árbol (se actualiza sola si cambia el arte) y un número debajo. */
        static Badge ofForm(String id, ResourceLocation form, String label, int labelColor) {
            return new Badge(id, null, label, labelColor, form);
        }
    }

    private static final java.util.function.Supplier<net.minecraft.world.item.ItemStack> WHIS_HALO =
            com.google.common.base.Suppliers.memoize(() -> new net.minecraft.world.item.ItemStack(
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "whis_robe_helmet"))));

    /** Dibuja una insignia: el icono del atlas de la HUD o, si es de una forma, el del atlas del árbol. */
    public static void drawBadge(GuiGraphics g, int x, int y, Badge b) {
        com.hmc.zenkai.client.overlay.hud.BadgeTooltips.track(g, x, y, ICON_DRAW, b.id());
        if (b.form() != null) {
            com.hmc.zenkai.feature.forms.FormDef d = com.hmc.zenkai.feature.forms.FormDef.get(b.form());
            com.hmc.zenkai.client.gui.screens.skilltree.FormIcons.draw(g, b.form(), x, y, ICON_DRAW,
                    d != null && d.auraRgb() >= 0 ? d.auraRgb() : -1);
        } else if ("whis_ward".equals(b.id())) {
            // Salvaguarda de Whis: el ítem de su halo (decisión del usuario: su cara llenaba el recuadro).
            g.renderItem(WHIS_HALO.get(), x + 2, y + 2);
        } else if ("yemma_wait".equals(b.id())) {
            g.renderItem(new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.SOUL.get()), x + 2, y + 2);
        } else if ("saiyan_pride".equals(b.id())) {
            // El mismo dibujo del efecto (18x18), centrado en la celda de 20.
            g.blit(x + 1, y + 1, 0, 18, 18, Minecraft.getInstance().getMobEffectTextures().get(com.hmc.zenkai.registry.ModEffects.SAIYAN_PRIDE));
        } else if (b.icon() == null) {
            // Armada de Freezer: su insignia es el scouter que da, el arte del ítem centrado en la celda.
            g.renderItem(new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.SCOUTER.get()), x + 2, y + 2);
        } else {
            drawBadge(g, x, y, b.icon());
        }
    }

    /**
     * Qué iconos de estado salen ahora y en qué orden. Un único sitio para los dos estilos de
     * HUD: si se añade un estado nuevo aquí, aparece en los dos sin duplicar condiciones.
     */
    public static java.util.List<Badge> collectBadges(Minecraft mc, PlayerStatsAttachment stats,
            PlayerFormAttachment form, KaiokenTier tier, boolean strained, long now) {
        java.util.List<Badge> out = new java.util.ArrayList<>();

        // --- Estados "especiales" (antes de acciones, misma altura) ---
        if (form.isTransforming()) out.add(Badge.of("transforming", ICON_TRANSFORMING));
        // Rasgos permanentes y marca Majin: se enseñan siempre. El efecto Majin se aplica sin icono propio, así que esta
        // insignia es lo único que lo avisa en el HUD.
        if (mc.player.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get()).hasMajinMark()) {
            out.add(Badge.of("majin", ICON_MAJIN));
        }
        if (stats.isFriezaForce()) out.add(Badge.of("frieza_force", null));
        long ward = com.hmc.zenkai.feature.master.WhisWard.ticksLeft(stats, mc.player.level().getGameTime());
        if (ward > 0) {
            out.add(new Badge("whis_ward", null, com.hmc.zenkai.feature.player.EarthVisit.remainingLabel(ward), 0xFFC8EBFF));
        }
        int pride = com.hmc.zenkai.content.effect.SaiyanPrideEffect.ticksLeft(mc.player);
        if (pride > 0) {
            boolean warn = pride <= 200 && System.currentTimeMillis() / 350 % 2 == 0;
            out.add(new Badge("saiyan_pride", null, com.hmc.zenkai.feature.skilltree.FormGlimpse.timeLabel(pride),
                    warn ? 0xFFFF4040 : 0xFFC8EBFF));
        }
        if (stats.isDivine()) out.add(Badge.of("divine", ICON_DIVINE));
        if (stats.isImmortal()) out.add(Badge.of("immortal", ICON_IMMORTAL));
        if (stats.isLegendary()) out.add(Badge.of("legendary", ICON_LEGENDARY));
        if (com.hmc.zenkai.feature.weights.WeightSystem.isOverloaded(stats.getWeightLoad())) {
            out.add(Badge.of("overload", ICON_OVERLOAD));
        }
        if (AuraClientState.localTurbo) out.add(Badge.of("turbo", ICON_TURBO));

        // Visita a la Tierra (muerte permanente): el tiempo que queda, en días y, con menos de uno, en horas de
        // Minecraft. El último tramo parpadea en rojo para que el regreso al Otherworld no pille por sorpresa.
        long visitLeft = stats.flags().getEarthVisitTicksLeft();
        if (visitLeft > 0L && stats.flags().isInOtherworld()) {
            boolean warn = visitLeft <= EARTH_VISIT_WARN_TICKS;
            int color = !warn ? 0xFFC8EBFF : (System.currentTimeMillis() / 350 % 2 == 0 ? 0xFFFF4040 : 0xFF9A1E1E);
            out.add(new Badge("earth_visit", ICON_EARTH_VISIT, com.hmc.zenkai.feature.player.EarthVisit.remainingLabel(visitLeft), color));
        }

        // Espera de Yemma (muerte no permanente): lo que falta, ya con el descuento de la penitencia.
        if (visitLeft <= 0L && stats.flags().isInOtherworld() && !stats.isHardcoreDeath()
                && com.hmc.zenkai.feature.hfil.YemmaPenance.active()) {
            long wait = com.hmc.zenkai.feature.hfil.YemmaPenance.remaining(stats, mc.player.level().getGameTime());
            if (wait > 0L) {
                out.add(new Badge("yemma_wait", null, com.hmc.zenkai.util.ZenkaiNumbers.clock(wait), 0xFFC8EBFF));
            }
        }

        // Forma prestada (vistazo, FormGlimpse): su icono con el tiempo que queda; en los últimos 10 s parpadea en rojo.
        ResourceLocation loaned = com.hmc.zenkai.feature.skilltree.FormGlimpse.activeForm(mc.player);
        if (loaned != null) {
            long left = com.hmc.zenkai.feature.skilltree.FormGlimpse.ticksLeft(mc.player);
            boolean warn = left <= 200L && System.currentTimeMillis() / 350 % 2 == 0;
            out.add(Badge.ofForm("glimpse", loaned, com.hmc.zenkai.feature.skilltree.FormGlimpse.timeLabel(left),
                    warn ? 0xFFFF4040 : 0xFFFFD060));
        }

        // Excluyentes por construcción: el strain nace en el instante en que el kaioken se
        // apaga por agotamiento, así que nunca coinciden y comparten hueco en la fila.
        if (tier.isOn()) {
            out.add(new Badge("kaioken", ICON_KAIOKEN, tier.label(), 0xFFFF8866));
        } else if (strained) {
            out.add(new Badge("strain", ICON_STRAIN, Math.round(form.strainSecondsLeft(now)) + "s", C_BODY_STRAIN));
        }

        // (El rebote de genes de la cámara no tiene insignia aquí: lo enseña el icono del efecto «Genes rebrotando».)

        // Formas Legendarias: su icono del atlas del árbol y debajo el número que importa de cada una.
        ResourceLocation fid = form.getFormId();
        if (com.hmc.zenkai.feature.forms.FormIds.isHumanDivine(fid)) {
            // Voluntad colectiva (human_god): bono de stats de aliados / impulso (sincronizado desde el servidor).
            out.add(Badge.ofForm("will", fid, "+" + Math.round(form.getWillBonus() * 100.0) + "%", 0xFFFFE680));
        }
        // Oozaru/Super Oozaru: se dispara solo por la luna (OozaruSystem), no por la rueda, así
        // que el jugador necesita un aviso propio — también mientras el gui de transformación
        // automática está en curso (oozaruForced), antes incluso de que formId cambie.
        ResourceLocation formId = form.getFormId();
        if (form.isOozaruForced() || FormIds.OOZARU.equals(formId) || FormIds.SUPER_OOZARU.equals(formId)) {
            out.add(Badge.of("moon", ICON_MOON));
        }

        if (InCombatState.isInCombat(mc.player)) {
            out.add(new Badge("combat", ICON_IN_COMBAT, InCombatState.secondsLeft(mc.player) + "s", 0xFFFF8866));
        }

        // Aturdido (StunState): estrellas con los segundos que faltan, con un decimal.
        // La inmovilidad de la escena de transformación (stun sin visual) no enseña el icono.
        int stunLeft = com.hmc.zenkai.client.combat.StunClientState.showsStun(mc.player.getId())
                ? com.hmc.zenkai.client.combat.StunClientState.remainingTicks(mc.player.getId()) : 0;
        // Sujeto por un agarre no hay cuenta atrás que enseñar (dura lo que dure el agarre): solo el icono.
        if (stunLeft > com.hmc.zenkai.client.combat.GrabBodyFx.HOLD_TICKS) {
            out.add(Badge.of("stunned", ICON_STUNNED));
        } else if (stunLeft > 0) {
            out.add(new Badge("stunned", ICON_STUNNED,
                    String.format(java.util.Locale.ROOT, "%.1f", stunLeft / 20.0f), 0xFFFFE066));
        } else {
            // Inmunidad posterior: explica por qué un golpe a la guardia rota ya no aturde.
            int immune = com.hmc.zenkai.client.combat.StunClientState.immunityRemainingTicks(mc.player.getId());
            if (immune > 0) {
                out.add(new Badge("stun_immune", ICON_STUN_IMMUNE,
                        String.format(java.util.Locale.ROOT, "%.1f", immune / 20.0f), 0xFF9BE8FF));
            }
        }

        // --- Acciones (misma altura) ---
        if (ClientZenkaiPalTick.fastFlightMode && SkillEffects.canFly(mc.player)) out.add(Badge.of("fly", ICON_FLY));
        if (stats.isChargingKi()) out.add(Badge.of("ki_charge", ICON_KI_CHARGE));

        if (InstantTransmissionClientState.onCooldown()) {
            int secondsLeft = (InstantTransmissionClientState.cooldownTicks() + 19) / 20;
            out.add(new Badge("transmission", ICON_INSTANT_TRANSMISSION, secondsLeft + "s", 0xFFAAAAFF));
        }

        // Reforma del Majin recargándose: desaparece cuando vuelve a estar lista.
        long reform = com.hmc.zenkai.feature.race.MajinReform.cooldownLeft(mc.player);
        if (reform > 0 && stats.getRace() == com.hmc.zenkai.feature.Race.MAJIN) {
            out.add(new Badge("majin_reform", ICON_REFORM, ZenkaiNumbers.screen((reform + 19) / 20) + "s", 0xFFFF8FC8));
        }

        // Parry FALLIDO: la ventana se cerró sin parar nada (o se pulsó en cooldown). Mano tachada
        // con los segundos que faltan, con un decimal: la cuenta es corta (2 s por defecto) y
        // «2s» a secas no dejaba ver cuándo vuelve.
        int parryCd = ParryClientState.cooldownTicks();
        if (parryCd > 0) {
            out.add(new Badge("parry_failed", ICON_PARRY_FAILED,
                    String.format(java.util.Locale.ROOT, "%.1f", parryCd / 20.0f), 0xFFFF6666));
        }
        return out;
    }

    // =========================================================
    // Helpers (Barras / Panel / Badges)
    // =========================================================

    /** cur/max -> fracción 0..1, con guarda de max<=0 (evita NaN mientras stats.getXMax() está
     *  sin inicializar en el primer frame tras elegir raza). */
    public static float pctOf(float cur, float max) {
        return max > 0f ? Mth.clamp(cur / max, 0f, 1f) : 0f;
    }

    /**
     * Texto dentro de una barra según ClientConfig hud.bars_values, el MISMO para los dos estilos
     * de HUD: "cur{sep}max" o "NN%". El porcentaje se redondea HACIA ABAJO para que nunca diga
     * 100 % sin estar llena, y con algo de valor nunca baja de 1 % (un 0 % con la barra viva se
     * lee como "agotado").
     */
    public static String barValueText(float cur, float max, String sep) {
        if (ClientConfig.hudBarsValues() == HudValueFormat.PERCENT) {
            int pct = (int) Math.floor(pctOf(cur, max) * 100f);
            if (pct == 0 && cur > 0f) pct = 1;
            return pct + "%";
        }
        return ZenkaiNumbers.format((int) cur) + sep + ZenkaiNumbers.format((int) max);
    }

    /** Color del pulso de Body crítico: mismo ARGB base (C_BODY_CRITICAL) con el alfa
     *  respirando con el reloj real (no el tick de juego, para que sea fluido a cualquier TPS). */
    public static int criticalPulseColor() {
        float t = (System.currentTimeMillis() % 900) / 900f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * Math.PI * 2);
        int alpha = 0x50 + Math.round(pulse * 0x50); // ~0x50..0xA0
        return (alpha << 24) | (C_BODY_CRITICAL & 0xFFFFFF);
    }

    /**
     * Dibuja una fila (Body/Stamina/Ki) del bloque de barras: etiqueta a la izquierda, relleno
     * proporcional recortado de bars_full.png sobre el fondo ya pintado por el llamador, texto
     * cur/max CENTRADO dentro de la propia barra (mismo lenguaje que las referencias pedidas:
     * el número vive en medio de la barra entera, no pegado a un borde), y un lavado de color
     * opcional encima del relleno (Kaioken/strain/crítico).
     *
     * @param blockX  X del bloque de las 3 barras (ya pintado el fondo con bars_empty.png).
     * @param blockY  Y del bloque.
     * @param destW   ancho de destino del BLOQUE COMPLETO (ya escalado por hudBarsScale) — usado
     *                solo para posicionar/pintar el fondo (bars_empty.png) en el llamador; el
     *                relleno NO se recorta contra esto (ver rowContentW).
     * @param rowContentW ancho NATIVO (sin escalar) del contenido real de ESTA fila
     *                (ROW_CONTENT_W_BODY/STAMINA/KI) — es el denominador real tanto del recorte
     *                del relleno (fillSrcW/fillDestW) como del centrado del texto cur/max, así el
     *                relleno cubre 0..100% exactamente el ancho visible de ESTA fila (sin tramo
     *                muerto al final) y el número sigue la misma cascada que el contorno de la
     *                barra, en vez de medirse contra el bloque completo (igual para las 3 filas).
     * @param scale   mismo factor de escala, para pasar de píxeles de origen a píxeles de fila.
     * @param textScale escala de fuente para label/cur-max de esta fila (ver computeTextScale) —
     *                  crece con `scale` para que el texto no se quede fijo en 9px nativos
     *                  mientras la barra que lo rodea sí se agranda.
     * @param rowV    V de origen de esta fila en el atlas (ROW_V_BODY/STAMINA/KI).
     * @param fillPct fracción 0..1 a rellenar — YA suavizada (ver smoothTowards), distinta del
     *                cur/max real que se enseña como texto para que el número nunca mienta
     *                mientras la barra todavía está deslizándose hacia él.
     * @param overlayColor ARGB traslúcido a superponer sobre el relleno, o 0 para ninguno.
     */
    private static ResourceLocation barsMask;

    /**
     * bars_full.png con los rellenos en blanco (el contorno oscuro se respeta): permite pintar un tramo de un color propio
     * sin salirse de la silueta. Teñir la barra original solo la oscurecía (el tinte multiplica el azul y el verde).
     */
    private static ResourceLocation barsMask() {
        if (barsMask != null) return barsMask;
        Minecraft mc = Minecraft.getInstance();
        try (var in = mc.getResourceManager().open(BARS_FULL_TEX)) {
            var img = com.mojang.blaze3d.platform.NativeImage.read(in);
            for (int x = 0; x < img.getWidth(); x++) {
                for (int y = 0; y < img.getHeight(); y++) {
                    int abgr = img.getPixelRGBA(x, y);
                    int brightest = Math.max(abgr & 0xFF, Math.max((abgr >> 8) & 0xFF, (abgr >> 16) & 0xFF));
                    if (brightest >= 90) img.setPixelRGBA(x, y, abgr | 0x00FFFFFF);
                }
            }
            barsMask = mc.getTextureManager().register("zenkai_bars_mask",
                    new net.minecraft.client.renderer.texture.DynamicTexture(img));
        } catch (java.io.IOException e) {
            barsMask = BARS_FULL_TEX;
        }
        return barsMask;
    }

    private static void drawStatBar(GuiGraphics g, int blockX, int blockY, int destW, int rowContentW,
            float scale, float textScale, int rowV, float fillPct, int cur, int max, String label, int overlayColor,
            float usable) {
        Minecraft mc = Minecraft.getInstance();
        int rowOffsetDest = Math.round((rowV - BARS_SRC_V) * scale);
        int rowDestH = Math.round(BAR_ROW_H * scale);
        int rowY = blockY + rowOffsetDest;
        int textH = Math.round(mc.font.lineHeight * textScale);
        int textY = rowY + Math.max(0, (rowDestH - textH) / 2) + 1;

        drawScaledString(g, mc, label, PANEL_X, textY, textScale, 0xFFFFFFFF);

        // Recorte medido contra el ancho REAL de contenido de esta fila (rowContentW), no contra
        // el lienzo completo (BARS_TEX_W=256): más allá de rowContentW el atlas ya es transparente
        // (relleno para que las 3 filas cascadeen en distinto ancho), así que medir contra 256
        // hacía que fillSrcW alcanzara ese límite ANTES de fillPct=1 (87.5% en Stamina, 80.5% en
        // Ki, 94.5% en Body) — la barra se veía llena entre ese % y el 100% real, sin ningún cambio
        // visual en ese tramo. Con rowContentW como denominador, 0..1 de fillPct cubre exactamente
        // el ancho visible, sin tramo muerto al final; la punta (chevron) sigue siendo la última en
        // rellenarse por sí sola, solo por ser la parte más a la derecha del contenido.
        int contentDestW = Math.round(rowContentW * scale);
        int fillSrcW = Math.round(rowContentW * fillPct);
        int fillDestW = Math.round(contentDestW * fillPct);
        if (fillSrcW > 0 && fillDestW > 0) {
            g.blit(BARS_FULL_TEX, blockX, rowY, fillDestW, rowDestH,
                    0f, (float) rowV, fillSrcW, BAR_ROW_H, BARS_TEX_W, BARS_TEX_H);
            if (overlayColor != 0) {
                // Reteñido del MISMO recorte, no un g.fill() rectangular: la barra es un
                // paralelogramo con esquinas transparentes (ver el javadoc de clase), así que un
                // rectángulo se saldría por esas esquinas. RenderSystem.setShaderColor multiplica
                // el texel (color + su propio alfa) por este tinte, así el lavado queda recortado
                // exactamente a la silueta real sin necesitar una segunda textura de máscara.
                float a = ((overlayColor >>> 24) & 0xFF) / 255f;
                float r = ((overlayColor >> 16) & 0xFF) / 255f;
                float gr = ((overlayColor >> 8) & 0xFF) / 255f;
                float b = (overlayColor & 0xFF) / 255f;
                RenderSystem.setShaderColor(r, gr, b, a);
                g.blit(BARS_FULL_TEX, blockX, rowY, fillDestW, rowDestH,
                        0f, (float) rowV, fillSrcW, BAR_ROW_H, BARS_TEX_W, BARS_TEX_H);
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            }
        }

        // Tramo bloqueado por el rebote: la silueta de la barra en morado a rayas.
        if (usable < 1f) {
            int from = Math.round(rowContentW * usable);
            for (int x = from; x < rowContentW; x += 2) {
                int w = Math.min(2, rowContentW - x);
                boolean light = ((x - from) / 2) % 2 == 0;
                RenderSystem.setShaderColor(light ? 0.62f : 0.28f, light ? 0.34f : 0.12f, light ? 0.80f : 0.38f, 1f);
                g.blit(barsMask(), blockX + Math.round(x * scale), rowY,
                        Math.max(1, Math.round((x + w) * scale) - Math.round(x * scale)), rowDestH,
                        (float) x, (float) rowV, w, BAR_ROW_H, BARS_TEX_W, BARS_TEX_H);
            }
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }

        // texto cur/max, CENTRADO sobre el ancho real de ESTA barra (rowContentW ya escalado) —
        // no sobre el bloque completo, para que el número "escalone" igual que el contorno.
        String txt = barValueText(cur, max, "/");
        int textW = Math.round(mc.font.width(txt) * textScale);
        int textX = blockX + Math.round((contentDestW - textW) / 2f);
        drawScaledString(g, mc, txt, textX, textY, textScale, 0xFFFFFFFF);
    }

    /**
     * Dibuja texto escalado (label/cur-max de las barras, PL), mismo patrón que
     * ScouterOverlay.drawScaled: traslada el origen y escala el PoseStack, así el string se pinta
     * en (0,0) del espacio ya escalado y (x,y) se mantiene como su esquina superior izquierda en
     * coordenadas de pantalla reales — permite alinear texto escalado igual que uno sin escalar.
     */
    public static void drawScaledString(GuiGraphics g, Minecraft mc, String text, int x, int y,
            float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(mc.font, Component.literal(text), 0, 0, color);
        g.pose().popPose();
    }

    public static void drawBadge(GuiGraphics g, int x, int y, IconUV icon) {
        g.blit(ICONS_TEX, x, y, icon.u(), icon.v(), ICON_DRAW, ICON_DRAW, ICONS_TEX_W, ICONS_TEX_H);
    }

    /** Dibuja el MISMO ícono que el badge de cooldown de esta clase (ICON_INSTANT_TRANSMISSION,
     *  o su variante YA PINTADA con aura ICON_INSTANT_TRANSMISSION_CHARGED si {@code charged})
     *  — expuesto para que InstantTransmissionCrosshairOverlay pinte exactamente el mismo ícono
     *  sobre la mira mientras se mantiene TAB, sin duplicar la celda del atlas por su cuenta.
     *  Esa duplicación (dos constantes con la misma pareja u/v repetida a mano en dos clases)
     *  fue justo lo que hizo que las dos pantallas dejaran de coincidir la última vez que esta
     *  celda se movió — con este único punto de dibujo, un futuro cambio de celda solo se toca
     *  aquí y las dos vistas siguen mostrando lo mismo automáticamente.
     *  {@code charged} reemplaza al marco dorado que dibujaba antes InstantTransmissionCrosshairOverlay
     *  alrededor del ícono normal para avisar "menú armado": un marco cuadrado de bordes duros
     *  sobre una silueta redondeada (puño) se leía como una "vaina" ajena pegada al ícono, así
     *  que en vez de decorarlo por fuera se cambia la celda entera por una versión ya pintada
     *  con aura. */
    public static void drawInstantTransmissionIcon(GuiGraphics g, int x, int y, boolean charged) {
        drawBadge(g, x, y, charged ? ICON_INSTANT_TRANSMISSION_CHARGED : ICON_INSTANT_TRANSMISSION);
    }

    public record IconUV(int u, int v) {
        static IconUV grid(int col, int row) {
            return new IconUV(col * ICON_CELL, row * ICON_CELL);
        }
    }

    /** Etiqueta corta ("x20", "12s") DEBAJO del badge y centrada, como en ModernStatsHud: pegada
     *  a la esquina tapaba el dibujo del icono. */
    public static void drawBadgeLabel(GuiGraphics g, int x, int y, String text, int color) {
        if (text == null || text.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        int w = mc.font.width(text);
        g.drawString(mc.font, text, x + (BADGE_SIZE - w) / 2, y + BADGE_SIZE + 2, color, true);
    }
}