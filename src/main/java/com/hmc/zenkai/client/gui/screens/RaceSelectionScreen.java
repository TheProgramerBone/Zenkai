package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.CommonPanel;
import com.hmc.zenkai.client.gui.RacePassiveText;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.feature.race.RacePassives;
import com.hmc.zenkai.client.gui.buttons.ArrowIconButton;
import com.hmc.zenkai.client.gui.buttons.TextOnlyButton;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.layer.GeoLayerArmorItem;
import com.hmc.zenkai.feature.race.layer.RaceLayerDiscovery;
import com.hmc.zenkai.feature.race.RaceSkinSlots;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

public class RaceSelectionScreen extends Screen {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/common_screen.png");

    private static final ResourceLocation TEX_BTN =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_wide.png");

    private static final int BG_W = CommonPanel.IDEAL;
    private static final int BG_H = CommonPanel.IDEAL;
    // Beige real de common_screen.png: x=12..243 (el marco ocupa 0..11 y 244..255). Antes era
    // 10/245, copiado de las pantallas viejas, y lo que va pegado al borde pisaba el marco. Ver gui.md.
    private static final int IN_X1 = CommonPanel.IN_X1;
    private static final int IN_Y1 = 10;
    private static final int IN_X2 = CommonPanel.IN_X2;
    private static final int IN_Y2 = 240;
    private static final int BTN_BAR_Y = 260;
    private static final int BTN_W     = CommonPanel.FOOTER_BTN_W;

    private static final int PAD     = 8;
    private static final int ARROW_W = 12;
    private static final int TITLE_H = 11;

    private static final int B1_TITLE_Y = ScreenTitle.CONTENT_TOP;
    private static final int B1_VALUE_Y = B1_TITLE_Y + TITLE_H;
    private static final int DIV1_Y     = B1_VALUE_Y + 14;
    private static final int B2_TITLE_Y = DIV1_Y + 6;
    private static final int B2_VALUE_Y = B2_TITLE_Y + TITLE_H;
    private static final int DIV2_Y     = B2_VALUE_Y + 14;
    /** Hueco tras DIV1 cuando NO hay bloque de Skin Mode (razas que no son Human/Saiyan):
     *  antes DIV2_Y se quedaba fijo igualmente y el bloque de arriba se limitaba a no
     *  dibujar su título/valor, dejando una banda beige vacía del tamaño de ese bloque entero
     *  (~31px) entre los dos separadores. Ahora, sin el bloque, no hay NADA que separar de
     *  nada: se pinta un solo separador (DIV1) y el resto sube para ocupar el hueco. */
    private static final int DIV2_Y_COLLAPSED = DIV1_Y + 16;

    // ── Preview y bloque de texto: DINÁMICOS, mismo sistema que HeadAppearanceScreen/
    // BodyColorsScreen — el hueco real que queda entre el segundo divisor y el texto se mide
    // (boxH), y tanto el ancho como el "size" (zoom) del preview se derivan de ahí con una
    // proporción + un suelo/techo, en vez de un valor fijo pensado para el peor caso. Antes
    // esta pantalla elegía entre dos constantes fijas (PREVIEW_SIZE/PREVIEW_SIZE_COLLAPSED)
    // según humanSaiyan, con un TEXT_BLOCK_H fijo (92, el peor caso de 2+3 líneas) que
    // desperdiciaba espacio en cualquier raza con descripción/pasiva más cortas. ──
    private static final float PREVIEW_W_RATIO    = 1.3f;   // centrado en el ancho fijo de antes (100px)
    private static final int   PREVIEW_W_MIN = 90, PREVIEW_W_MAX = 110;
    // Calibrado contra los dos valores fijos de antes (30 con boxH=70, 36 con boxH=85): las
    // dos proporciones salían ≈0.43, así que un único ratio reproduce casi exacto ambos casos.
    private static final float PREVIEW_SIZE_RATIO = 0.43f;
    private static final int   PREVIEW_SIZE_MIN = 30, PREVIEW_SIZE_MAX = 40;
    private static final int MAX_RACE_DESC_LINES    = 2;

    /** Etiqueta del bloque. Antes 0x4A3726: el valor correcto pero SIN canal alfa. */
    private static final int COLOR_TITLE  = ZenkaiPalette.LABEL_ON_PANEL;
    /** Valor elegido. Era blanco CON sombra sobre el beige: ilegible. Ahora dorado
     *  quemado y sin sombra, como el resto de valores del mod. */
    private static final int COLOR_VALUE  = ZenkaiPalette.VALUE_ON_PANEL;
    /** Cabecera de sub-bloque (nombre de raza, "Passive: X") dentro del texto de descripción.
     *  Era un hex suelto (0xB5401A) inventado a ojo, a un pelo de BORDER_IN sin ser el mismo
     *  valor — se reusa el del marco en vez de mantener un tono casi-igual sin nombre. */
    private static final int COLOR_SECTION = ZenkaiPalette.BORDER_IN;
    /** Cuerpo de la descripción. Era 0x5A4636 suelto: el mismo valor que BODY_ON_PANEL, copiado
     *  a mano en vez de referenciado (StyleSelectionScreen tenía el mismo literal duplicado). */
    private static final int COLOR_DESC    = ZenkaiPalette.BODY_ON_PANEL;

    private int panelLeft, panelTop;
    private CompoundTag statsSnapshot, visualSnapshot;
    private boolean confirmed = false;
    private boolean goingNext = false;

    private final Race[] races = selectableRaces();

    /** Razas del carrusel: todas menos las de `banned_races` (ServerConfig); si se vetaran todas, salen todas. */
    private static Race[] selectableRaces() {
        Race[] ok = java.util.Arrays.stream(Race.values())
                .filter(r -> !com.hmc.zenkai.config.ServerConfig.isRaceBanned(r)).toArray(Race[]::new);
        return ok.length == 0 ? Race.values() : ok;
    }
    private int raceIndex = 0;
    /** Modo de cuerpo de Humano/Saiyan: 0 = raza, 1 = skin vanilla, 2 = skin vanilla + cabeza de Zenkai (2026-12-09). */
    private int skinMode = 0;
    private static final int SKIN_MODES = 3;

    // Recuerda la última raza aplicada para no resetear colores en cada repintado.
    private Race lastAppliedRace = null;

    private ArrowIconButton raceLeft, raceRight;
    private ArrowIconButton skinLeft, skinRight;

    public RaceSelectionScreen() {
        super(Component.translatable("screen.zenkai.race.title"));
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        this.clearWidgets();
        this.panelLeft = (this.width  - BG_W) / 2;
        this.panelTop  = (this.height - BG_H) / 2;
        goingNext = false;

        var stats  = mc.player.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        var visual = mc.player.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get());

        if (statsSnapshot == null) statsSnapshot  = stats.save();
        if (visualSnapshot == null) visualSnapshot = visual.save();

        Race cur = stats.getRace();
        for (int i = 0; i < races.length; i++) {
            if (races[i] == cur) { raceIndex = i; break; }
        }
        skinMode = !visual.shouldRenderRaceSkin() ? 1 : visual.isHeadOnly() ? 2 : 0;

        int pl = panelLeft;
        int pt = panelTop;

        int raceArrowY = pt + B1_VALUE_Y - 2;
        raceLeft  = new ArrowIconButton(pl + IN_X1 + PAD, raceArrowY,
                ArrowIconButton.Dir.LEFT,  () -> { raceIndex = (raceIndex - 1 + races.length) % races.length; applyPreview(); });
        raceRight = new ArrowIconButton(pl + IN_X2 - PAD - ARROW_W, raceArrowY,
                ArrowIconButton.Dir.RIGHT, () -> { raceIndex = (raceIndex + 1) % races.length; applyPreview(); });
        addRenderableWidget(raceLeft);
        addRenderableWidget(raceRight);

        int skinArrowY = pt + B2_VALUE_Y - 2;
        skinLeft  = new ArrowIconButton(pl + IN_X1 + PAD, skinArrowY,
                ArrowIconButton.Dir.LEFT,  () -> { skinMode = (skinMode + SKIN_MODES - 1) % SKIN_MODES; applyPreview(); });
        skinRight = new ArrowIconButton(pl + IN_X2 - PAD - ARROW_W, skinArrowY,
                ArrowIconButton.Dir.RIGHT, () -> { skinMode = (skinMode + 1) % SKIN_MODES; applyPreview(); });
        addRenderableWidget(skinLeft);
        addRenderableWidget(skinRight);

        // Reencarnando no hay vuelta atrás: sin Cancelar (y Escape no cierra, ver shouldCloseOnEsc).
        if (!com.hmc.zenkai.client.ReincarnationGate.active()) {
            addRenderableWidget(new TextOnlyButton(
                    pl + IN_X1, pt + BTN_BAR_Y, BTN_W, 20,
                    Component.translatable("screen.zenkai.cancel"),
                    TEX_BTN, null,
                    () -> { confirmed = false; goingNext = false; restoreSnapshots(); mc.setScreen(null); }));
        }

        addRenderableWidget(new TextOnlyButton(
                pl + IN_X2 - BTN_W, pt + BTN_BAR_Y, BTN_W, 20,
                Component.translatable("screen.zenkai.next"),
                TEX_BTN, null,
                () -> { goingNext = true; mc.setScreen(new AppearanceScreen(this, statsSnapshot, visualSnapshot)); }));

        applyPreview();
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        int pl = panelLeft;
        int pt = panelTop;
        Race r = races[raceIndex];
        boolean humanSaiyan = (r == Race.HUMAN || r == Race.SAIYAN);
        int cx = pl + BG_W / 2;

        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.blit(BG, pl, pt, 0, 0, BG_W, BG_H);

        ScreenTitle.drawAbovePanel(g, mc.font, this.title, cx, pt);

        drawCenteredNoShadow(g, Component.translatable("screen.zenkai.label.race"),
                cx, pt + B1_TITLE_Y, COLOR_TITLE);
        PanelText.centeredOnPanel(g, mc.font,
                Component.translatable("screen.zenkai.race." + r.name().toLowerCase()),
                cx, pt + B1_VALUE_Y, COLOR_VALUE);

        g.fill(pl + IN_X1 + PAD, pt + DIV1_Y, pl + IN_X2 - PAD, pt + DIV1_Y + 1, ZenkaiPalette.SEPARATOR);

        // Sin Skin Mode no hay un segundo bloque que cerrar con su propio separador: una raza
        // como Arcosian solo tiene UN separador (tras Race), no dos con nada en medio.
        int div2Y = humanSaiyan ? DIV2_Y : DIV2_Y_COLLAPSED;
        if (humanSaiyan) {
            drawCenteredNoShadow(g, Component.translatable("screen.zenkai.label.skin"),
                    cx, pt + B2_TITLE_Y, COLOR_TITLE);
            PanelText.centeredOnPanel(g, mc.font,
                    Component.translatable(switch (skinMode) {
                        case 1 -> "screen.zenkai.skin.vanilla";
                        case 2 -> "screen.zenkai.skin.head_only";
                        default -> "screen.zenkai.skin.custom";
                    }),
                    cx, pt + B2_VALUE_Y, COLOR_VALUE);
            g.fill(pl + IN_X1 + PAD, pt + div2Y, pl + IN_X2 - PAD, pt + div2Y + 1, ZenkaiPalette.SEPARATOR);
        }

        int descX = pl + IN_X1 + PAD + 2;
        int descW = IN_X2 - IN_X1 - PAD * 2;
        String key = r.name().toLowerCase();

        // Cuántas líneas usa REALMENTE la descripción/pasiva de esta raza (capadas a los
        // máximos de siempre) — de ahí sale cuánto alto reserva el bloque de texto, en vez de
        // un TEXT_BLOCK_H fijo pensado para el peor caso (2+3 líneas).
        int nDescLines    = Math.min(wrapText(Component.translatable("screen.zenkai.race." + key + ".desc").getString(), mc.font, descW).length, MAX_RACE_DESC_LINES);
        // Bloque de texto: etiqueta de la raza (12) + descripción + separador (10) + etiqueta de pasivas (12) + fila
        // de iconos (16) + márgenes. Las pasivas ya no llevan texto debajo: solo iconos, con el detalle en el tooltip.
        int textBlockH = 56 + nDescLines * 10;

        int boxTop    = pt + div2Y + 6;
        int boxBottom = pt + IN_Y2 - textBlockH;
        int boxH      = Math.max(1, boxBottom - boxTop);
        int previewW    = Mth.clamp(Math.round(boxH * PREVIEW_W_RATIO), PREVIEW_W_MIN, PREVIEW_W_MAX);
        int previewSize = Mth.clamp(Math.round(boxH * PREVIEW_SIZE_RATIO), PREVIEW_SIZE_MIN, PREVIEW_SIZE_MAX);
        InventoryScreen.renderEntityInInventoryFollowsMouse(
                g,
                cx - previewW / 2, boxTop,
                cx + previewW / 2, boxBottom,
                previewSize, 0.0625f,
                (float) mouseX, (float) mouseY, mc.player);

        int y = pt + IN_Y2 - textBlockH + 4;

        // Bloque 1: qué es la raza.
        g.drawString(mc.font, Component.translatable("screen.zenkai.race." + key),
                descX, y, COLOR_SECTION, false);
        y += 12;
        y = drawWrapped(g, mc.font,
                Component.translatable("screen.zenkai.race." + key + ".desc").getString(),
                descX, y, descW, MAX_RACE_DESC_LINES);

        // Bloque 2: qué HACE la raza. Separado del anterior a propósito: la descripción es
        // sabor y la pasiva es mecánica, y el jugador está eligiendo por lo segundo.
        y += 4;
        g.fill(descX, y, descX + descW, y + 1, ZenkaiPalette.SEPARATOR);
        y += 5;
        g.drawString(mc.font, Component.translatable("screen.zenkai.race.passives_label"),
                descX, y, COLOR_SECTION, false);
        y += 12;
        // Una fila de iconos de pasiva (16 px, celda de skill_icons.png): el texto vive solo en el tooltip, para que
        // cada efecto salga una vez y se puedan añadir más pasivas sin tocar el diseño.
        RacePassiveText.Passive hovered = null;
        int iconX = descX;
        for (RacePassiveText.Passive p : RacePassiveText.passives(r, 1)) {
            boolean hov = mouseX >= iconX && mouseX < iconX + 16 && mouseY >= y && mouseY < y + 16;
            com.hmc.zenkai.client.gui.screens.skilltree.SkillTreeScreen.drawRacePassiveIcon(g, p.iconRace(), iconX, y);
            if (hov) {
                g.renderOutline(iconX - 1, y - 1, 18, 18, ZenkaiPalette.BORDER_IN);
                hovered = p;
            }
            iconX += 20;
        }

        super.render(g, mouseX, mouseY, partialTick);
        // Tooltip al final, por encima de todo, y partido por TooltipText (regla de tooltips del mod).
        if (hovered != null) {
            java.util.List<Component> tip = new java.util.ArrayList<>();
            tip.add(hovered.name().copy().withStyle(net.minecraft.ChatFormatting.GOLD));
            for (Component line : hovered.lines()) tip.add(line.copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            com.hmc.zenkai.client.gui.TooltipText.render(g, mc.font, tip, mouseX, mouseY);
        }
    }

    @Override public void renderBackground(@NotNull GuiGraphics g, int mx, int my, float pt) {}
    @Override public boolean shouldCloseOnEsc() { return !com.hmc.zenkai.client.ReincarnationGate.active(); }
    public void markConfirmed() { this.confirmed = true; }

    /** Delega en PanelText: la regla de sombra vive en un solo sitio. */
    private void drawCenteredNoShadow(GuiGraphics g, Component text, int cx, int y, int color) {
        PanelText.centeredOnPanel(g, Minecraft.getInstance().font, text, cx, y, color);
    }

    @Override
    public void removed() {
        if (!confirmed && !goingNext) restoreSnapshots();
        super.removed();
    }

    private void applyPreview() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        var stats  = mc.player.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        var visual = mc.player.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get());
        Race r = races[raceIndex];
        boolean humanSaiyan = (r == Race.HUMAN || r == Race.SAIYAN);
        stats.setRaceChosen(true);
        visual.onRaceChanged(stats.getRace(), r);
        stats.setRace(r);

        // Al CAMBIAR de raza, fija los colores por defecto de ESA raza (cada raza tiene su look base).
        // Esto también arregla el tinte de boca/nariz (que usa skinColorRgb).
        if (r != lastAppliedRace) {
            lastAppliedRace = r;
            // Limpia overrides de capas de la raza anterior (si no, p.ej. el Detail de Namek
            // en layerColors[1] se aplicaría a la capa 1 de la nueva raza).
            visual.clearLayerColors();
            // Piel: default del JSON de la capa 0 de la raza (data-driven); fallback al valor en código.
            // Los demás colores por capa ya NO se siembran aquí: salen del JSON de cada capa
            // (layerColors vacío => cada capa usa su default) tras el clearLayerColors() de arriba.
            visual.setSkinColorRgb(seedSkinColorFor(mc.player, r));
            if (r == Race.MAJIN) visual.setHairColorRgb(visual.getSkinColorRgb()); // el pelo del Majin = su piel
            // Majin entra aquí con Namek/Arcosian: su color ES la identidad del personaje
            // (rosa, azul, gordo) y arrancar en tono de piel humano no tiene sentido.
            visual.setCustomSkinColor(r == Race.NAMEKIAN || r == Race.ARCOSIAN || r == Race.MAJIN);
        }

        setVisible(skinLeft, humanSaiyan);
        setVisible(skinRight, humanSaiyan);
        if (!humanSaiyan) skinMode = 0;
        if (humanSaiyan) {
            // El modo solo cabeza lleva el «skin de raza» encendido (cara, pelo, ojos) y el cuerpo vanilla a la vista.
            visual.setRenderRaceSkin(skinMode != 1);
            visual.setHideVanillaBody(skinMode == 0);
            visual.setHeadOnly(skinMode == 2);
        } else {
            visual.setRenderRaceSkin(true);
            visual.setHideVanillaBody(true);
            visual.setHeadOnly(false);
        }
    }

    /**
     * Color de piel inicial de la raza: el "color" del JSON de su capa 0
     * (<base>_layer_0.json). Si la raza no tiene capas, cae al default en código.
     * NOTA: stats.setRace(r) debe llamarse ANTES (el slot resuelve el item por la raza actual).
     */
    private static int seedSkinColorFor(Player player, Race r) {
        ItemStack body = RaceSkinSlots.getVirtualRaceArmor(player, EquipmentSlot.CHEST);
        if (body.getItem() instanceof GeoLayerArmorItem gi) {
            for (RaceLayerDiscovery.Layer L : RaceLayerDiscovery.layersFor(gi)) {
                if (L.index() == 0) return L.defaultRgb();
            }
        }
        return PlayerVisualAttachment.defaultSkinColorFor(r);
    }

    void restoreSnapshots() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        var stats  = mc.player.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        var visual = mc.player.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get());
        if (statsSnapshot  != null) stats.load(statsSnapshot);
        if (visualSnapshot != null) visual.load(visualSnapshot);
    }

    private static void setVisible(ArrowIconButton w, boolean v) {
        if (w == null) return; w.visible = v; w.active = v;
    }

    private String[] wrapText(String text, net.minecraft.client.gui.Font font, int maxWidth) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        for (String w : words) {
            String test = line.isEmpty() ? w : line + " " + w;
            if (font.width(test) > maxWidth && !line.isEmpty()) {
                lines.add(line.toString()); line = new StringBuilder(w);
            } else line = new StringBuilder(test);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines.toArray(new String[0]);
    }

    /** Pinta el texto envuelto y devuelve la Y siguiente. El tope de líneas no es estético:
     *  sin él una traducción larga se sale por debajo del panel y no hay forma de leerla. */
    private int drawWrapped(GuiGraphics g, net.minecraft.client.gui.Font font, String text,
                            int x, int y, int maxWidth, int maxLines) {
        String[] lines = wrapText(text, font, maxWidth);
        int n = Math.min(lines.length, maxLines);
        for (int i = 0; i < n; i++) {
            String s = (i == maxLines - 1 && lines.length > maxLines) ? lines[i] + "..." : lines[i];
            g.drawString(font, Component.literal(s), x, y + i * 10, COLOR_DESC, false);
        }
        return y + n * 10;
    }

    @Override public boolean isPauseScreen() { return false; }
}