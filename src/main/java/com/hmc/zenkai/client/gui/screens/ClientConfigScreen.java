package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.StatsTips;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.buttons.ArrowIconButton;
import com.hmc.zenkai.client.gui.buttons.PanelButton;
import com.hmc.zenkai.client.gui.buttons.TextOnlyButton;
import com.hmc.zenkai.client.gui.widgets.ColorPickerWidget;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.config.ClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pestaña de configuración de cliente.
 * Las filas salen de ClientConfig.entries(), así que añadir una opción no toca este archivo.
 * Entry es una interfaz sellada de cuatro casos (el cuarto, ColorEntry, abre ColorPickerWidget) y el switch los cubre por completo: si algún día aparece
 * un cuarto tipo, el compilador obliga a pasar por aquí. Ese es el punto de que sea sellada —
 * una opción sin control visible existiría en el toml y sería invisible en la GUI.
 * ═══ TEXTO SIN SOMBRA SOBRE EL BEIGE ═══
 * El dibujo pasa por PanelText. La versión anterior usaba GuiGraphics#drawCenteredString
 * para el aviso de cambios, y esa firma dibuja SIEMPRE con sombra: una sombra negra bajo un
 * dorado quemado sobre beige claro es un borrón. El helper no deja equivocarse porque el
 * proceso obvio ya hace lo correcto.
 * ═══ LA DESCRIPCIÓN COMPLETA ESTÁ EN EL TOOLTIP ═══
 * En la fila solo cabe una línea, y recortarla dejaba frases a medias ("Show model and
 * texture…"). El texto entero aparece al pasar el ratón por la fila, reutilizando la MISMA
 * clave: una segunda clave para la versión larga se desincronizaría de la corta al primer
 * retoque, y además obligaría a traducir dos veces lo mismo.
 * ═══ LISTA POR PÍXELES (2026-12-02) ═══
 * Antes la lista saltaba de fila en fila con filas de 30 px, y como el alto no era múltiplo de
 * la fila quedaba un hueco de casi dos filas antes de Save; además la barra de scroll caía encima
 * del marco naranja. Ahora la lista llega hasta Save y se desplaza por píxeles con ScrollBar: los
 * widgets de cada fila se crean una vez, se recolocan al moverse (layoutRows) y se dibujan a mano
 * dentro de un scissor, así que la última fila asoma cortada en vez de dejar hueco. Un clic fuera
 * de la ventana de la lista nunca llega a un widget de fila (ver mouseClicked).
 */
public class ClientConfigScreen extends ZenkaiMenuScreen {

    private static final int MARGIN = 15; // = StatsScreen/PartyScreen (era 20: el contenido quedaba más metido que en las demás pestañas)
    /** Una línea por opción: la explicación vive en el tooltip de la fila. */
    private static final int ROW_H = 15;
    /** Cabecera de carpeta: su texto y la regla de debajo. */
    private static final int GROUP_H = 16;
    /** Franja del buscador encima de la lista. */
    private static final int SEARCH_H = 20;
    private static final int SAVE_W = 84, SAVE_H = 20;
    /** Hueco entre la lista y Save. */
    private static final int FOOT_GAP = 4;
    /** Separación entre la columna de texto y el control de la fila. */
    private static final int TEXT_GAP = 6;
    /** Ancho reservado al control de la derecha. Era 64 y el valor de un ciclador tenía 32 px:
     *  "Modern"/"Numbers" salían como "Mode…"/"Numb…" (visto en juego, 2026-10-09). A 88 caben
     *  enteros; el título pierde ese ancho, pero su texto completo ya está en el tooltip. */
    private static final int CONTROL_W = 88;
    /** Muestra de color de una ColorEntry (a su izquierda va el hexadecimal). */
    private static final int SWATCH_W = 22, SWATCH_H = 11;
    /** Lado real del icono de la flecha. */
    private static final int ARROW_W = 14;
    /** Separación entre la flecha y el valor. */
    private static final int ARROW_GAP = 2;

    /** Pantalla desde la que se abrió, si vino de la lista de mods. Null si es una pestaña. */
    @Nullable private final Screen returnTo;

    /**
     * Valor en edición de cada opción, sin escribir todavía en el toml.
     * Object y no Boolean porque hay tres tipos de opción. El tipo real se recupera del Entry
     * correspondiente.
     */
    private final List<Object> staged = new ArrayList<>();

    /** Rect de cada fila visible, para el tooltip. Se rehace en cada render. */
    private record RowArea(int index, int y) {}
    private final List<RowArea> rowAreas = new ArrayList<>();

    /** Widget de una fila y su Y sin desplazar: layoutRows() lo recoloca restando el scroll. */
    private record RowWidget(AbstractWidget widget, int baseY) {}
    private final List<RowWidget> rowWidgets = new ArrayList<>();
    /** Y (relativa al principio de la lista) de cada elemento de view, y el alto total. */
    private int[] tops = new int[0];
    private int contentHeight;

    /** Sobrevive a rehacer los widgets: el scroll en píxeles es su value(). */
    private final ScrollBar scrollBar = new ScrollBar(ScrollBar.Skin.PANEL).onChange(v -> layoutRows());
    private PanelButton saveButton;
    @Nullable private net.minecraft.client.gui.components.Tooltip unsavedTip;

    // ── Buscador y carpetas ──────────────────────────────────────────────────
    // Había ya demasiadas opciones en una sola lista. Arriba van un buscador (título y descripción
    // traducidos) y un selector de carpeta; con "Todas" las opciones salen agrupadas bajo una
    // cabecera por carpeta. Una carpeta = el primer tramo de la ruta de la opción en el toml
    // (ClientConfig.categoryOf), así que una opción nueva cae sola en su carpeta.
    /** Valor de la vista: la fila de acción (colocar el HUD). Las cabeceras de carpeta valen -(2 + índice). */
    private static final int ACTION = -1;
    /** ORDEN preferido de las carpetas conocidas. No es un filtro: una sección nueva del toml (primer tramo de la ruta)
     *  sin sitio aquí tiene carpeta propia igualmente, detrás de estas (ver {@link #GROUPS}). Hasta el 2026-12-11 esta
     *  lista SÍ filtraba y lo que no estaba caía en "other": la cámara al hombro (camera.*) acabó en «Otras» sin avisar. */
    private static final List<String> GROUP_ORDER = List.of("combat", "transformation", "ki", "aura", "fx",
            "flight_fx", "face", "hud", "lock_on", "camera", "sense", "skill_tree", "meditation");

    /** Carpetas en el orden en que se muestran: las de {@link #GROUP_ORDER} que tengan opciones, luego cualquier
     *  sección nueva en el orden de declaración de ClientConfig. Se calcula de ClientConfig.entries(), así que una opción
     *  nueva cae sola en su carpeta (y una carpeta vacía no sale en el selector). */
    private static final List<String> GROUPS = computeGroups();

    private static List<String> computeGroups() {
        java.util.LinkedHashSet<String> present = new java.util.LinkedHashSet<>();
        for (var e : ClientConfig.entries()) present.add(groupOf(e));
        present.add("hud"); // la fila de acción (colocar el HUD) vive en su carpeta aunque no hubiera opciones
        List<String> out = new ArrayList<>();
        for (String g : GROUP_ORDER) if (present.remove(g)) out.add(g);
        out.addAll(present);
        return List.copyOf(out);
    }

    /** Carpeta elegida ("" = todas) y texto buscado. Sobreviven a rehacer los widgets. */
    private String groupFilter = "";
    private String searchText = "";
    @Nullable private EditBox search;
    private boolean searchFocused;
    private boolean pendingRebuild;
    /** Lo que se ve ahora, en orden: índice de opción (>= 0), ACTION o cabecera de carpeta (<= -2). */
    private final List<Integer> view = new ArrayList<>();

    /** Selector de color abierto (flota junto al panel, como en BodyColorsScreen) y la fila a la
     *  que pertenece, o -1. El índice sobrevive a rebuild(): clearWidgets() se lleva el widget,
     *  así que initContent() lo vuelve a crear si sigue abierto. */
    @Nullable private ColorPickerWidget picker;
    private int pickerIndex = -1;

    public ClientConfigScreen() { this(null); }

    public ClientConfigScreen(@Nullable Screen returnTo) {
        super(Component.translatable("screen.zenkai.client_config.title"));
        this.returnTo = returnTo;
        for (var e : ClientConfig.entries()) staged.add(currentValueOf(e));
        refreshView();
    }

    @Override
    protected ZenkaiTab currentTab() { return ZenkaiTab.CONFIG; }

    // ── Geometría ────────────────────────────────────────────────────────────

    private int headerTop() { return panelTop + CONTENT_TOP; }
    private int listTop()    { return headerTop() + SEARCH_H; }
    private int footY()      { return panelTop + BG_H - MARGIN - SAVE_H; }
    private int listBottom() { return footY() - FOOT_GAP; }
    private int listHeight() { return listBottom() - listTop(); }
    /** Barra DENTRO del beige (12..243 en el PNG de 256): 3 px de beige a su derecha, igual que el
     *  texto a la izquierda (MARGIN 15). Antes iba a BG_W - 10 y pisaba el marco naranja. */
    private int scrollX()    { return panelLeft + BG_W - 21; }
    private int rowRight()   { return scrollX() - 3; }
    private int bandLeft()   { return panelLeft + 13; }
    private int bandRight()  { return scrollX() - 2; }
    /** Ancho del control de la fila: un «Sí/No» necesita menos que un ciclador y el título aprovecha la diferencia. */
    private int controlWidth(int item) {
        if (item >= 0 && ClientConfig.entries().get(item) instanceof ClientConfig.BoolEntry) return 30;
        return CONTROL_W;
    }
    /** Lo que le queda al título: hasta donde empieza el valor REAL de la fila (un «Tecla» corto no reserva
     *  la columna entera; los selectores numéricos sí la ocupan). */
    private int textWidth(int item) {
        int w = controlWidth(item);
        if (item == ACTION) {
            w = this.font.width(Component.translatable("screen.zenkai.client_config.hud_layout.open")) + 12;
        } else if (item >= 0 && ClientConfig.entries().get(item) instanceof ClientConfig.EnumEntry<?>) {
            w = this.font.width(Component.translatable(enumNameKey((Enum<?>) staged.get(item))));
        }
        return rowRight() - Math.min(w, CONTROL_W) - TEXT_GAP - (panelLeft + MARGIN);
    }
    /** Filas de la pantalla = opciones + UNA fila de acción al final (colocar el HUD).
     *  La fila de acción NO está en ClientConfig.entries(): ese modelo es de valores con buffer
     *  y guardado, y una acción no tiene ninguna de las dos cosas. La lista visual es cosa de
     *  la pantalla; el modelo de configuración se queda limpio. */
    private int rowCount()   { return view.size(); }
    private static int itemHeight(int item) { return item <= -2 ? GROUP_H : ROW_H; }

    private void computeTops() {
        tops = new int[view.size()];
        int y = 0;
        for (int k = 0; k < view.size(); k++) {
            tops[k] = y;
            y += itemHeight(view.get(k));
        }
        contentHeight = y;
    }

    // ── Construcción ─────────────────────────────────────────────────────────

    @Override
    protected void initContent() {
        var entries = ClientConfig.entries();
        computeTops();
        scrollBar.setBounds(scrollX(), listTop(), listHeight());
        scrollBar.setRange(contentHeight, listHeight());

        addSearchHeader();

        // Save y créditos ANTES que las filas: los hijos se recorren en orden al hacer clic, así
        // que con una fila asomando bajo la lista manda el botón.
        int footY = footY();
        saveButton = PanelButton.primary(panelLeft + (BG_W - SAVE_W) / 2, footY,
                Component.translatable("screen.zenkai.gui.save"), this::save);
        addRenderableWidget(saveButton);
        addCreditsButton(footY);

        rowWidgets.clear();
        for (int k = 0; k < rowCount(); k++) {
            final int item = view.get(k);
            int rowY = listTop() + tops[k];
            if (item == ACTION) addActionRow(rowY);
            else if (item >= 0) addControlFor(entries.get(item), item, rowY);
        }
        layoutRows();

        if (pickerIndex >= 0) openPicker(pickerIndex);
    }

    /** Registra un widget de fila: recibe eventos (addWidget) pero NO va a renderables, porque se
     *  dibuja a mano dentro del scissor de la lista. */
    private <T extends AbstractWidget> void addRow(T widget) {
        addWidget(widget);
        rowWidgets.add(new RowWidget(widget, widget.getY()));
    }

    /** Recoloca los widgets de fila según el scroll; los que quedan fuera de la ventana se ocultan
     *  (un widget invisible no recibe clics ni hover). */
    private void layoutRows() {
        int off = scrollBar.value();
        int top = listTop(), bottom = listBottom();
        for (RowWidget r : rowWidgets) {
            int y = r.baseY() - off;
            r.widget().setY(y);
            r.widget().visible = y + r.widget().getHeight() > top && y < bottom;
        }
    }

    // ── Carpetas y búsqueda ──────────────────────────────────────────────────

    /** Carpeta de una opción: las rutas afines se juntan en una sola. */
    private static String groupOf(ClientConfig.Entry e) {
        String c = ClientConfig.categoryOf(e);
        c = switch (c) {
            case "clash", "parry" -> "combat";
            case "party_hud", "ui" -> "hud";
            case "sense_ki", "scouter" -> "sense";
            default -> c;
        };
        return c;
    }

    /** Nombre de la carpeta: su clave config.zenkai.group.*, o la propia sección legible si aún no tiene traducción
     *  («new_section» → «New section»), para que una carpeta nueva nunca salga como clave cruda. */
    private static Component groupName(String group) {
        String fallback = group.isEmpty() ? group
                : Character.toUpperCase(group.charAt(0)) + group.substring(1).replace('_', ' ');
        return Component.translatableWithFallback(groupKey(group), fallback);
    }

    private static String groupKey(String group) { return "config.zenkai.group." + group; }

    /** Texto en el que busca el filtro: título, descripción y nombre de la carpeta, ya traducidos. */
    private static String haystack(String titleKey, String group) {
        StringBuilder sb = new StringBuilder(net.minecraft.client.resources.language.I18n.get(titleKey));
        String descKey = titleKey + ".desc";
        if (net.minecraft.client.resources.language.I18n.exists(descKey)) {
            sb.append(' ').append(net.minecraft.client.resources.language.I18n.get(descKey));
        }
        sb.append(' ').append(groupName(group).getString());
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /** Todas las palabras buscadas deben aparecer (en cualquier orden). */
    private static boolean matches(String query, String hay) {
        if (query.isEmpty()) return true;
        for (String token : query.split("\\s+")) {
            if (!token.isEmpty() && !hay.contains(token)) return false;
        }
        return true;
    }

    /** Recalcula la vista según la carpeta y el texto. Con "Todas", una cabecera por carpeta. */
    private void refreshView() {
        view.clear();
        var entries = ClientConfig.entries();
        String q = searchText.trim().toLowerCase(Locale.ROOT);
        for (int g = 0; g < GROUPS.size(); g++) {
            String group = GROUPS.get(g);
            if (!groupFilter.isEmpty() && !groupFilter.equals(group)) continue;
            List<Integer> rows = new ArrayList<>();
            for (int i = 0; i < entries.size(); i++) {
                var e = entries.get(i);
                if (groupOf(e).equals(group) && matches(q, haystack(e.titleKey(), group))) rows.add(i);
            }
            if (group.equals("hud") && matches(q, haystack("screen.zenkai.client_config.hud_layout", group))) {
                rows.add(ACTION);
            }
            if (rows.isEmpty()) continue;
            if (groupFilter.isEmpty()) view.add(-(2 + g));
            view.addAll(rows);
        }
        scrollBar.setValue(0);
    }

    /** Buscador a la izquierda y selector de carpeta [<] nombre [>] en la columna de controles. */
    private void addSearchHeader() {
        int y = headerTop() + (SEARCH_H - 14) / 2;
        int x = rowRight() - CONTROL_W;
        int boxW = rowRight() - CONTROL_W - TEXT_GAP - (panelLeft + MARGIN);
        if (search == null) {
            search = new EditBox(this.font, panelLeft + MARGIN, y, boxW, 14,
                    Component.translatable("screen.zenkai.client_config.search"));
            search.setMaxLength(32);
            search.setHint(Component.translatable("screen.zenkai.client_config.search")
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
            search.setResponder(text -> {
                searchText = text;
                refreshView();
                searchFocused = true;
                pendingRebuild = true;
            });
        } else {
            search.setX(panelLeft + MARGIN);
            search.setY(y);
            search.setWidth(boxW);
        }
        addRenderableWidget(search);
        if (searchFocused) {
            setFocused(search);
            search.setFocused(true);
        }

        int labelW = CONTROL_W - (ARROW_W + ARROW_GAP) * 2;
        addRenderableWidget(new ArrowIconButton(x, y + 1, ArrowIconButton.Dir.LEFT, () -> cycleGroup(-1)));
        addRenderableWidget(new TextOnlyButton(x + ARROW_W + ARROW_GAP, y, labelW, 14,
                Component.empty(), () -> cycleGroup(1)) {
            @Override
            public @NotNull Component getMessage() {
                Component name = groupFilter.isEmpty()
                        ? Component.translatable("config.zenkai.group.all") : groupName(groupFilter);
                return PanelText.fit(ClientConfigScreen.this.font, name, labelW - 2);
            }
        }.onPanel());
        addRenderableWidget(new ArrowIconButton(rowRight() - ARROW_W, y + 1,
                ArrowIconButton.Dir.RIGHT, () -> cycleGroup(1)));
    }

    /** "Todas" y luego cada carpeta, con vuelta. Rehacer los widgets se aplaza al siguiente render. */
    private void cycleGroup(int dir) {
        int at = groupFilter.isEmpty() ? 0 : GROUPS.indexOf(groupFilter) + 1;
        at = Math.floorMod(at + dir, GROUPS.size() + 1);
        groupFilter = at == 0 ? "" : GROUPS.get(at - 1);
        searchFocused = false;
        refreshView();
        pendingRebuild = true;
    }

    /** Celda de icons.png de la estrella de créditos (tools/gen_credits_icon.py). */
    private static final int CREDITS_U = 120, CREDITS_V = 80;

    /**
     * Créditos dejó de ser pestaña en la 0.6.0 (su pantalla está muy desactualizada): queda
     * "oculta pero accesible" detrás de este icono. Va FUERA del panel, pegado a su esquina
     * superior derecha: dentro no hay hueco (la lista empieza en CONTENT_TOP y la columna de
     * controles llega al margen) y encima del panel solo quedan los 14 px del título. Si la
     * ventana es tan estrecha que no cabe fuera, baja al pie, a la derecha de Save.
     */
    private void addCreditsButton(int footY) {
        int x = panelLeft + BG_W + 2;
        int y = panelTop;
        if (x + 20 > this.width) {
            x = rowRight() - 20;
            y = footY;
        }
        var credits = new com.hmc.zenkai.client.gui.buttons.AtlasIconButton(x, y, CREDITS_U, CREDITS_V,
                () -> mc.setScreen(new CreditsScreen()));
        credits.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.translatable("screen.zenkai.credits.title")));
        addRenderableWidget(credits);
    }

    /** Fila de acción: rótulo a la izquierda como cualquier opción y el verbo en la columna de valores. */
    private void addActionRow(int rowY) {
        addRow(new ValueText(rowRight() - CONTROL_W, rowY + 1, CONTROL_W,
                () -> Component.translatable("screen.zenkai.client_config.hud_layout.open").append(" \u00bb"),
                () -> ZenkaiPalette.ACCENT_ON_PANEL,
                dir -> mc.setScreen(new HudPlacementScreen(this))));
    }

    /** Crea el control de una fila según su tipo. */
    private void addControlFor(ClientConfig.Entry entry, int index, int rowY) {
        switch (entry) {
            case ClientConfig.BoolEntry ignored -> addRow(new ValueText(rowRight() - 30, rowY + 1, 30,
                    () -> boolName((Boolean) staged.get(index)),
                    () -> (Boolean) staged.get(index) ? ZenkaiPalette.OK_ON_PANEL : ZenkaiPalette.DENIED_ON_PANEL,
                    dir -> staged.set(index, !(Boolean) staged.get(index))));
            case ClientConfig.EnumEntry<?> e -> addCycler(e, index, rowY);
            case ClientConfig.IntEntry e -> addStepper(e, index, rowY);
            case ClientConfig.ColorEntry ignored -> addColorSwatch(index, rowY);
        }
    }

    /** Fila de color: "#RRGGBB" + muestra; clic en cualquiera de los dos abre el selector. */
    private void addColorSwatch(int index, int rowY) {
        int y = rowY + (ROW_H - SWATCH_H) / 2;
        addRow(new ColorSwatch(rowRight() - CONTROL_W, y, CONTROL_W, SWATCH_H,
                () -> (Integer) staged.get(index), () -> openPicker(index)));
    }

    private void openPicker(int index) {
        if (picker != null) removeWidget(picker);
        pickerIndex = index;
        // Junto al panel, por la derecha si cabe (mismo criterio que BodyColorsScreen).
        int x = panelLeft + BG_W + 8;
        if (x + ColorPickerWidget.TOTAL_W > this.width - 4) x = panelLeft - ColorPickerWidget.TOTAL_W - 8;
        int y = Mth.clamp(listTop(), 4, Math.max(4, this.height - ColorPickerWidget.TOTAL_H - 4));
        picker = new ColorPickerWidget(x, y, 0xFF000000 | (Integer) staged.get(index),
                Component.translatable(ClientConfig.entries().get(index).titleKey()).getString(),
                argb -> staged.set(index, argb & 0xFFFFFF));
        addRenderableWidget(picker);
    }

    private void closePicker() {
        if (picker != null) removeWidget(picker);
        picker = null;
        pickerIndex = -1;
    }

    /** Muestra de color con su hexadecimal, en el lenguaje del panel beige (sin sombra). */
    private final class ColorSwatch extends AbstractWidget {
        private final java.util.function.IntSupplier rgb;
        private final Runnable onPress;

        ColorSwatch(int x, int y, int w, int h, java.util.function.IntSupplier rgb, Runnable onPress) {
            super(x, y, w, h, Component.empty());
            this.rgb = rgb;
            this.onPress = onPress;
        }

        @Override
        protected void renderWidget(@NotNull GuiGraphics g, int mx, int my, float pt) {
            int c = rgb.getAsInt() & 0xFFFFFF;
            int sx = getX() + getWidth() - SWATCH_W;
            int ink = isHovered() ? ZenkaiPalette.VALUE_ON_PANEL : ZenkaiPalette.LABEL_ON_PANEL;
            g.fill(sx, getY(), sx + SWATCH_W, getY() + SWATCH_H, ink);
            g.fill(sx + 1, getY() + 1, sx + SWATCH_W - 1, getY() + SWATCH_H - 1, 0xFF000000 | c);
            Component hex = Component.literal(String.format("#%06X", c));
            int tx = sx - 4 - ClientConfigScreen.this.font.width(hex);
            PanelText.onPanel(g, ClientConfigScreen.this.font, hex, tx, getY() + (SWATCH_H - 8) / 2, ink);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            // Sustituye a onClick(double,double) (deprecada): mismo comportamiento que AbstractWidget.mouseClicked.
            if (this.active && this.visible && isValidClickButton(button) && clicked(mx, my)) {
                playDownSound(net.minecraft.client.Minecraft.getInstance().getSoundManager());
                onPress.run();
                return true;
            }
            return false;
        }

        @Override
        protected void updateWidgetNarration(@NotNull NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** Enumerado: el valor en color; clic avanza y clic derecho retrocede.
     *  Genérico auxiliar para poder nombrar el tipo del enum (EnumEntry&lt;?&gt; no deja llamar a cycle()). */
    private <T extends Enum<T>> void addCycler(ClientConfig.EnumEntry<T> entry, int index, int rowY) {
        addRow(new ValueText(rowRight() - CONTROL_W, rowY + 1, CONTROL_W,
                () -> Component.translatable(enumNameKey(stagedEnum(entry, index))),
                () -> ZenkaiPalette.ACCENT_ON_PANEL,
                dir -> cycleStaged(entry, index, dir)));
    }

    private static Component boolName(boolean on) {
        return Component.translatable(on ? "screen.zenkai.client_config.yes" : "screen.zenkai.client_config.no");
    }

    /** Valor de una fila, alineado a la derecha; lo que no cabe se recorta (el tooltip de la fila lo da entero). */
    private final class ValueText extends AbstractWidget {
        private final java.util.function.Supplier<Component> text;
        private final java.util.function.IntSupplier color;
        private final java.util.function.IntConsumer onPress;

        ValueText(int x, int y, int w, java.util.function.Supplier<Component> text,
                  java.util.function.IntSupplier color, java.util.function.IntConsumer onPress) {
            super(x, y, w, 12, Component.empty());
            this.text = text;
            this.color = color;
            this.onPress = onPress;
        }

        @Override
        protected void renderWidget(@NotNull GuiGraphics g, int mx, int my, float pt) {
            Component value = PanelText.fit(ClientConfigScreen.this.font, text.get(), getWidth());
            int tx = getX() + getWidth() - ClientConfigScreen.this.font.width(value);
            PanelText.onPanel(g, ClientConfigScreen.this.font, value, tx, getY() + 2, color.getAsInt());
            if (isHovered()) g.fill(tx, getY() + 11, getX() + getWidth(), getY() + 12, color.getAsInt());
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (this.active && this.visible && (button == 0 || button == 1) && clicked(mx, my)) {
                playDownSound(net.minecraft.client.Minecraft.getInstance().getSoundManager());
                onPress.accept(button == 0 ? 1 : -1);
                return true;
            }
            return false;
        }

        @Override
        public @NotNull Component getMessage() { return text.get(); }

        @Override
        protected void updateWidgetNarration(@NotNull NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** Selector numérico: [<] valor [>], saltando de step en step y sin dar la vuelta. */
    private void addStepper(ClientConfig.IntEntry entry, int index, int rowY) {
        int y = rowY + (ROW_H - 14) / 2;
        int x = rowRight() - CONTROL_W;
        int labelW = CONTROL_W - (ARROW_W + ARROW_GAP) * 2;

        addRow(new ArrowIconButton(x, y + 1, ArrowIconButton.Dir.LEFT,
                () -> stepStaged(entry, index, -entry.step())));

        addRow(new TextOnlyButton(x + ARROW_W + ARROW_GAP, y, labelW, 14,
                Component.empty(), () -> {}) {
            @Override
            public @NotNull Component getMessage() {
                return Component.literal(String.valueOf((Integer) staged.get(index)));
            }
        }.textColors(ZenkaiPalette.LABEL_ON_PANEL, ZenkaiPalette.LABEL_ON_PANEL,
                ZenkaiPalette.MUTED_ON_PANEL).noShadow());

        addRow(new ArrowIconButton(rowRight() - ARROW_W, y + 1,
                ArrowIconButton.Dir.RIGHT, () -> stepStaged(entry, index, entry.step())));
    }

    @SuppressWarnings("unchecked")
    private <T extends Enum<T>> T stagedEnum(ClientConfig.EnumEntry<T> entry, int index) {
        return (T) staged.get(index);
    }

    private <T extends Enum<T>> void cycleStaged(ClientConfig.EnumEntry<T> entry, int index, int dir) {
        staged.set(index, entry.cycle(stagedEnum(entry, index), dir));
    }

    /** Los números NO dan la vuelta: pasar de 100 a 0 por un clic de más sería una trampa. */
    private void stepStaged(ClientConfig.IntEntry entry, int index, int delta) {
        int v = (Integer) staged.get(index) + delta;
        staged.set(index, Mth.clamp(v, entry.min(), entry.max()));
    }

    /** Clave de traducción del valor de un enum. Los enums del HUD la exponen ellos mismos. */
    private static String enumNameKey(Enum<?> value) {
        if (value instanceof com.hmc.zenkai.client.overlay.HudAnchor a) return a.nameKey();
        if (value instanceof com.hmc.zenkai.client.overlay.HudOrientation o) return o.nameKey();
        return "config.zenkai.value." + value.name().toLowerCase();
    }

    private static Object currentValueOf(ClientConfig.Entry e) {
        return switch (e) {
            case ClientConfig.BoolEntry b -> b.value().get();
            case ClientConfig.EnumEntry<?> en -> en.value().get();
            case ClientConfig.IntEntry i -> i.value().get();
            case ClientConfig.ColorEntry c -> c.value().get();
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void writeValue(ClientConfig.Entry e, Object staged) {
        switch (e) {
            case ClientConfig.BoolEntry b -> b.value().set((Boolean) staged);
            case ClientConfig.EnumEntry en -> en.value().set((Enum) staged);
            case ClientConfig.IntEntry i -> i.value().set((Integer) staged);
            case ClientConfig.ColorEntry c -> c.value().set((Integer) staged);
        }
    }

    // ── Interacción ──────────────────────────────────────────────────────────

    /** Clic fuera del selector lo cierra (mismo criterio que BodyColorsScreen). */
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (picker != null) {
            boolean inside = mx >= picker.getX() && mx < picker.getX() + ColorPickerWidget.TOTAL_W
                    && my >= picker.getY() && my < picker.getY() + ColorPickerWidget.TOTAL_H;
            if (!inside) closePicker();
        }
        if (scrollBar.mouseClicked(mx, my, button)) return true;
        // Una fila que asoma cortada sigue teniendo su rect entero: fuera de la ventana de la
        // lista se ocultan un instante para que el clic no la alcance por la parte recortada.
        boolean inList = my >= listTop() && my < listBottom();
        if (!inList) for (RowWidget r : rowWidgets) r.widget().visible = false;
        try {
            return super.mouseClicked(mx, my, button);
        } finally {
            if (!inList) layoutRows();
        }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (scrollBar.mouseDragged(mx, my, button)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (scrollBar.mouseReleased(button)) return true;
        return super.mouseReleased(mx, my, button);
    }

    /** Una fila por muesca, como antes; pero ahora el resto de la lista se ve moverse. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollBar.mouseScrolled(scrollY, ROW_H)) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** init() es final en la base, así que refrescar pasa por rehacer los widgets. */
    private void rebuild() {
        this.clearWidgets();
        this.rebuildWidgets();
    }

    private boolean isDirty() {
        var entries = ClientConfig.entries();
        for (int i = 0; i < entries.size(); i++) {
            if (!currentValueOf(entries.get(i)).equals(staged.get(i))) return true;
        }
        return false;
    }

    private void save() {
        var entries = ClientConfig.entries();
        for (int i = 0; i < entries.size(); i++) {
            if (!currentValueOf(entries.get(i)).equals(staged.get(i))) {
                writeValue(entries.get(i), staged.get(i));
            }
        }
        ClientConfig.SPEC.save();
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void render(@NotNull GuiGraphics g, int mx, int my, float pt) {
        if (pendingRebuild) {
            pendingRebuild = false;
            rebuild();
        }
        boolean dirty = isDirty();
        if (saveButton != null) {
            saveButton.active = dirty;
            // El aviso de "sin guardar" tenía su propia línea roja sobre Save (14 px de lista).
            // Save solo se activa con cambios, así que el aviso pasa a su tooltip.
            if (dirty && unsavedTip == null) {
                unsavedTip = net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("screen.zenkai.client_config.unsaved"));
            }
            saveButton.setTooltip(dirty ? unsavedTip : null);
        }

        super.render(g, mx, my, pt);
        ScreenTitle.drawAbovePanel(g, this.font, this.title, panelLeft + BG_W / 2, panelTop);

        var entries = ClientConfig.entries();
        rowAreas.clear();

        if (view.isEmpty()) {
            PanelText.centeredOnPanel(g, this.font,
                    Component.translatable("screen.zenkai.client_config.no_results"),
                    panelLeft + BG_W / 2, listTop() + 12, ZenkaiPalette.MUTED_ON_PANEL);
        }

        int top = listTop(), bottom = listBottom(), off = scrollBar.value();
        boolean mouseInList = my >= top && my < bottom;
        g.enableScissor(bandLeft(), top, bandRight(), bottom);
        int band = 0;
        for (int k = 0; k < rowCount(); k++) {
            int index = view.get(k);
            int rowY = top + tops[k] - off;
            if (index <= -2) band = 0; // cada carpeta empieza su alternancia
            if (rowY + itemHeight(index) <= top || rowY >= bottom) {
                if (index > -2) band++;
                continue;
            }

            if (index <= -2) { // cabecera de carpeta
                Component name = groupName(GROUPS.get(-2 - index));
                PanelText.onPanel(g, this.font, name, panelLeft + MARGIN, rowY + 4,
                        ZenkaiPalette.VALUE_ON_PANEL);
                g.fill(bandLeft(), rowY + GROUP_H - 2, bandRight(), rowY + GROUP_H - 1, ZenkaiPalette.BAR_BG);
                continue;
            }
            rowAreas.add(new RowArea(index, rowY));

            // Banda alterna: sin fondo, el ojo pierde qué control pertenece a qué texto en
            // cuanto hay más de tres opciones.
            if ((band++ & 1) == 0) {
                g.fill(bandLeft(), rowY, bandRight(), rowY + ROW_H - 1, ZenkaiPalette.ROW_BAND);
            }

            String titleKey = index == ACTION ? "screen.zenkai.client_config.hud_layout" : entries.get(index).titleKey();
            // Título recortado si sobrepasa el ancho disponible antes del valor
            Component titleComp = PanelText.fit(this.font, Component.translatable(titleKey), textWidth(index));
            PanelText.onPanel(g, this.font, titleComp,
                    panelLeft + MARGIN, rowY + 3, ZenkaiPalette.LABEL_ON_PANEL);
        }
        // Widgets de fila, recortados a la misma ventana. Con el ratón fuera de la lista se les
        // pasa una posición imposible: si no, una fila cortada se resaltaría por su parte oculta.
        int wmx = mouseInList ? mx : -1, wmy = mouseInList ? my : -1;
        for (RowWidget r : rowWidgets) {
            if (r.widget().visible) r.widget().render(g, wmx, wmy, pt);
        }
        g.disableScissor();

        scrollBar.render(g, mx, my);

        // Fuera del panel: aquí el fondo es el mundo, así que este SÍ lleva sombra.
        if (!ModList.get().isLoaded("configured")) {
            PanelText.centeredOnDark(g, this.font,
                    Component.translatable("screen.zenkai.client_config.more_options"),
                    this.width / 2, panelTop + BG_H + 26, ZenkaiPalette.TEXT_OFF);
        }

        if (mouseInList && !scrollBar.dragging()) renderRowTooltip(g, mx, my);
    }

    /**
     * Ficha de la fila al pasar el ratón: nombre entero, explicación, valor actual y cómo se cambia.
     * La explicación ya no va en la fila, así que aquí está el único sitio donde se lee.
     */
    private void renderRowTooltip(GuiGraphics g, int mx, int my) {
        if (mx < panelLeft + MARGIN || mx > rowRight()) return;

        var entries = ClientConfig.entries();
        for (RowArea area : rowAreas) {
            if (my < area.y() || my >= area.y() + ROW_H - 1) continue;
            boolean action = area.index() == ACTION;
            ClientConfig.Entry e = action ? null : entries.get(area.index());
            String titleKey = action ? "screen.zenkai.client_config.hud_layout" : e.titleKey();

            var tip = StatsTips.title(Component.translatable(titleKey), ZenkaiPalette.MAXED);
            if (hasTranslation(titleKey + ".desc")) StatsTips.body(tip, Component.translatable(titleKey + ".desc"));
            Component value = switch (e) {
                case ClientConfig.BoolEntry ignored -> boolName((Boolean) staged.get(area.index()));
                case ClientConfig.EnumEntry<?> ignored ->
                        Component.translatable(enumNameKey((Enum<?>) staged.get(area.index())));
                case null, default -> null;
            };
            if (value != null) {
                StatsTips.line(tip, Component.translatable("screen.zenkai.client_config.current")
                        .withStyle(net.minecraft.ChatFormatting.DARK_GRAY)
                        .append(" ").append(value.copy().withStyle(net.minecraft.ChatFormatting.WHITE)));
            }
            if (e instanceof ClientConfig.EnumEntry<?>) {
                StatsTips.note(tip, Component.translatable("screen.zenkai.client_config.cycle_hint"));
            }
            com.hmc.zenkai.client.gui.TooltipText.render(g, this.font, tip, mx, my);
            return;
        }
    }

    private boolean hasTranslation(String key) {
        return net.minecraft.client.resources.language.I18n.exists(key);
    }

    @Override
    public void onClose() {
        if (returnTo != null && this.minecraft != null) this.minecraft.setScreen(returnTo);
        else super.onClose();
    }
}