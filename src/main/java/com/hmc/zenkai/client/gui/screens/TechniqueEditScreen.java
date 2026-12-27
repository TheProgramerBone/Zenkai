package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.util.ZenkaiNumbers;
import com.hmc.zenkai.client.gui.CommonPanel;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.render_and_model_entities.entity.KiVfxProjectileRenderer;
import com.hmc.zenkai.client.TechniqueAnimSets;
import com.hmc.zenkai.client.TechniqueIcons;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.buttons.ArrowIconButton;
import com.hmc.zenkai.client.gui.buttons.LockIconButton;
import com.hmc.zenkai.client.gui.buttons.PlayIconButton;
import com.hmc.zenkai.client.gui.buttons.TextOnlyButton;
import com.hmc.zenkai.client.gui.widgets.ColorPickerWidget;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxCompositeRenderer;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxGeometry;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxShape;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxProfile;
import com.hmc.zenkai.feature.player.MindBudget;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.*;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Editor de técnicas ki (crear con slot = -1, editar con slot >= 0), sobre common_screen.
 * DOS PESTAÑAS dentro del MISMO Screen (excepción a "un Screen por pestaña"): el borrador a
 * medio editar tiene que sobrevivir al cambio de pestaña, y partirlo en dos pantallas
 * obligaría a sacar ese estado fuera para nada.
 *   - COMBAT: tipo, efecto, tamaño + las previews de números.
 *   - STYLE:  color, sonido de carga, sonido de disparo, set de animación + preview.
 * El nombre y los botones viven fuera de las pestañas: aplican a las dos.
 * Guardar/Cancelar van FUERA del panel; la X de arriba cierra. Borrar NO comparte fila con
 * Guardar: es una papelera dentro del panel, en la esquina inferior izquierda, y necesita
 * dos pulsaciones.
 * El ColorPickerWidget se abre FUERA del panel (a la derecha, o a la izquierda si no cabe),
 * igual que en StyleSelectionScreen y AppearanceScreen. Antes se abría encima del bloque de
 * preview y obligaba a esconder media pestaña mientras estaba abierto.
 */
public class TechniqueEditScreen extends Screen {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/common_screen.png");
    private static final ResourceLocation TEX_BTN =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_wide.png");
    private static final ResourceLocation TEX_X =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_x.png");
    private static final ResourceLocation TEX_X_HL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_x_highlight.png");
    private static final ResourceLocation TEX_TRASH =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_trash.png");
    private static final ResourceLocation TEX_TRASH_HL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_trash_highlight.png");
    /** Copiar el código ZK1: (P8.4); tools/gen_share_icons.py. */
    private static final ResourceLocation TEX_COPY =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_copy.png");
    private static final ResourceLocation TEX_COPY_HL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_copy_highlight.png");

    private static final int BG_W = CommonPanel.IDEAL;
    private static final int BG_H = CommonPanel.IDEAL;
    private static final int MARGIN = 16;
    private static final int ROW_H = 18;
    /** Ancho del bloque etiqueta-valor de la pestaña Combate (lo que queda a su derecha es la vista previa). */
    private static final int INFO_COL_W = 124;
    private static final int ARROW_W = 12;

    private static final int BTN_W = CommonPanel.FOOTER_BTN_W;
    private static final int BTN_H = 25;
    private static final int X_SIZE = 12;

    private static final int Y_NAME  = ScreenTitle.CONTENT_TOP;
    private static final int Y_TABS  = Y_NAME + 20;
    private static final int Y_ROWS  = Y_TABS + 22;
    private static final int Y_BLOCK = 115;   // previews de combate
    // STYLE: color(58) → charge(76, con su ▶ de 20 px al final) → release(98, ídem) →
    // animación(120, 14 alto, acaba en 134). Los ▶ vivían en filas propias de 12 px y empujaron
    // Y_PREVIEW/Y_UNLOCK +10; al pasar a 20 px (regla: iconos de icons.png a su celda) van en la
    // fila del selector y esos dos vuelven a sus valores originales (140 y 214).
    private static final int PLAY_SIZE = 20;
    // Maqueta 2026-11-30 (aprobada): filas de 20 px con paso de 24 (4 px de aire entre iconos, antes 2 y el icono de
    // la técnica pisaba el ▶ de abajo), color/icono/color en espejo alrededor del centro y las tres flechas
    // derechas en la misma columna. Las y de las filas cuelgan de Y_ROWS (58): color 58, carga 83, disparo 107,
    // animación 134; la caja de animación baja a 156 y se queda en 50 de alto (acaba en 206, el candado sigue en 214).
    private static final int STYLE_ROW_CHARGE = 25;
    private static final int STYLE_ROW_RELEASE = 49;
    private static final int STYLE_ROW_ANIM = 76;
    private static final int COLOR_BTN_W = 62;
    private static final int SWATCH_W = 14;
    private static final int Y_PREVIEW = 156; // caja de animación (STYLE)
    private static final int PREVIEW_H = 50;
    private static final int Y_UNLOCK = 188; // fila «Desbloquear», bajo la segunda regla
    private static final int Y_BUTTONS = 214;      // Cancelar/Guardar DENTRO del panel (maqueta 2026-12-18)
    /** Paso entre las filas de selectores de Combate y entre sus cifras. */
    private static final int COMBAT_ROW = 14, INFO_ROW = 13;
    /** Borde derecho (desde el panel) de la columna de valores de los selectores. */
    private static final int VALUE_X = 184;
    private static final int TRASH_SIZE = 16;  // 32px de textura / 2 → reducción limpia
    private static final int COPY_SIZE = 12;   // btn_copy.png, a su tamaño (familia de btn_pencil)
    private static final int COPY_GAP = 8;

    private enum Tab { COMBAT, STYLE }

    private final Minecraft mc = Minecraft.getInstance();
    private final int slot; // -1 = crear
    /** Nombre de un borrador pegado (P8.4): el editor se abre en modo crear con los valores del código. */
    @Nullable private final String draftName;

    // ── Borrador ─────────────────────────────────────────────────────────────
    private KiTechniqueType type;
    private int rgb;
    /** Segundo color (interior), -1 = ninguno — ver KiVfxColors. */
    private int rgb2 = -1;
    private int size;
    private TechniqueEffect effect;
    private int chargeIdx;   // índice en soundList(true), 0 = ninguno
    private int releaseIdx;
    private int animSet;
    /** Bucle de animación del preview. Local, sin paquete: nadie más lo ve. */
    private final TechniqueAnimPreview animPreview = new TechniqueAnimPreview();

    private Tab tab = Tab.COMBAT;
    private boolean deleteArmed = false;
    /** Centro X de la papelera, para centrar sobre ella el aviso de confirmación (no sobre el panel: la papelera va a la derecha del botón de copiar). */
    private int trashCenterX;

    private EditBox nameBox;
    private LockIconButton unlockButton;
    private TextOnlyButton saveButton;

    @Nullable private ColorPickerWidget picker = null;
    /** Qué color edita el picker abierto: false = principal, true = interior (rgb2). */
    private boolean pickerInner = false;
    private int leftPos, topPos;

    /**
     * Modo crear relleno con una técnica pegada como código ZK1: (P8.4). Nada se guarda hasta pulsar Guardar, que va por el
     * SAVE de siempre: el servidor valida el tipo, los huecos y los rangos igual que con una técnica hecha a mano.
     */
    public TechniqueEditScreen(KiTechnique draft) {
        super(Component.translatable("screen.zenkai.technique.edit_title"));
        this.slot = -1;
        this.draftName = draft.name();
        type = draft.type();
        rgb = draft.rgb();
        rgb2 = draft.rgb2();
        size = draft.size();
        effect = draft.effect();
        chargeIdx = indexOf(soundList(true), draft.chargeSound());
        releaseIdx = indexOf(soundList(false), draft.releaseSound());
        animSet = TechniqueAnimSets.clamp(draft.animSet());
    }

    public TechniqueEditScreen(int slot) {
        super(Component.translatable("screen.zenkai.technique.edit_title"));
        this.slot = slot;
        this.draftName = null;

        PlayerStatsAttachment att = att();
        KiTechnique existing = (att != null && slot >= 0) ? att.techniques().slot(slot) : null;
        if (existing != null) {
            type = existing.type();
            rgb = existing.rgb();
            rgb2 = existing.rgb2();
            size = existing.size();
            effect = existing.effect();
            chargeIdx = indexOf(soundList(true), existing.chargeSound());
            releaseIdx = indexOf(soundList(false), existing.releaseSound());
            animSet = TechniqueAnimSets.clamp(existing.animSet());
        } else {
            type = KiTechniqueType.BLAST;
            rgb = type.defaultRgb();
            rgb2 = type.defaultRgb2();
            size = KiTechnique.MIN_SIZE;
            effect = TechniqueEffect.NONE;
            chargeIdx = 0;
            releaseIdx = 0;
            animSet = 1;
        }
    }

    private PlayerStatsAttachment att() {
        return mc.player == null ? null : mc.player.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
    }

    /**
     * Sonidos elegibles. "Ninguno" YA NO es una opción (2026-10-02, petición del usuario): una
     * técnica muda no tenía sentido de juego y la fila se leía como un hueco sin rellenar. Una
     * técnica guardada antes con null cae en el primero de la lista (indexOf → 0) y se guarda
     * con él la próxima vez. El null solo sobrevive como red de seguridad si no hubiera ningún
     * sonido registrado con el prefijo, para que el ciclo (floorMod) no divida entre cero.
     */
    private static List<ResourceLocation> soundList(boolean charge) {
        List<ResourceLocation> out = new ArrayList<>(
                charge ? TechniqueAssets.chargeSounds() : TechniqueAssets.releaseSounds());
        if (out.isEmpty()) out.add(null);
        return out;
    }

    private static int indexOf(List<ResourceLocation> list, ResourceLocation id) {
        int i = list.indexOf(id);
        return Math.max(i, 0);
    }

    // ── Construcción ─────────────────────────────────────────────────────────

    @Override
    protected void init() {
        // rebuildWidgets() vacía la lista de hijos: la referencia al picker queda colgando.
        // Se anota si estaba abierto para reabrirlo al final y que ciclar un sonido no lo cierre.
        boolean reopenPicker = picker != null;
        picker = null;

        leftPos = (this.width - BG_W) / 2;
        // Misma altura que TechniquesScreen (la pantalla desde la que se abre): centrado a secas dejaba el panel 5 px
        // de GUI más abajo y saltaba al abrir el editor (medido con ScreenShots, 2026-10-29).
        topPos = com.hmc.zenkai.client.gui.CommonPanel.fitAxis(this.height, com.hmc.zenkai.client.gui.CommonPanel.TITLE_RESERVE, ZenkaiMenuScreen.TAB_RESERVE).pos();
        int x = leftPos + MARGIN;
        int contentW = BG_W - MARGIN * 2;

        // ── Nombre (común a las dos pestañas) ──
        String prevName = nameBox != null ? nameBox.getValue() : initialName();
        int nameX = x + this.font.width(
                Component.translatable("screen.zenkai.technique.name").append(":")) + 5;
        nameBox = new EditBox(this.font, nameX, topPos + Y_NAME, x + contentW - X_SIZE - 6 - nameX, 14,
                Component.translatable("screen.zenkai.technique.name"));
        nameBox.setMaxLength(KiTechnique.MAX_NAME_LENGTH);
        nameBox.setValue(prevName);
        addRenderableWidget(nameBox);

        // ── X de cerrar, esquina superior derecha del panel ──
        addRenderableWidget(new TextOnlyButton(
                leftPos + BG_W - MARGIN - X_SIZE, topPos + ScreenTitle.CONTENT_TOP, X_SIZE, X_SIZE,
                Component.empty(), TEX_X, TEX_X_HL, this::close));

        // ── Pestañas ──
        // .onPanel(): sin esto quedan con los colores por defecto de TextOnlyButton (blanco +
        // sombra), pensados para fondo oscuro — exactamente el "borrón sobre beige" que
        // ZenkaiPalette y PanelText documentan y que el resto de pantallas (Stats, Config) evita
        // llamando a esta función. Es lo que hacía que el editor se viera plano frente a Stats.
        int tabW = contentW / 2 - 2;
        addRenderableWidget(new TextOnlyButton(x, topPos + Y_TABS, tabW, 14,
                tabLabel(Tab.COMBAT), () -> switchTab(Tab.COMBAT)).onPanel());
        // Una técnica de maestro solo cambia de tamaño: sin nombre ni pestaña de estilo.
        boolean signature = !type.master().isEmpty();
        nameBox.setEditable(!signature);
        if (signature) tab = Tab.COMBAT;
        if (!signature) addRenderableWidget(new TextOnlyButton(x + tabW + 4, topPos + Y_TABS, tabW, 14,
                tabLabel(Tab.STYLE), () -> switchTab(Tab.STYLE)).onPanel());

        if (tab == Tab.COMBAT) initCombatTab(x, contentW);
        else initStyleTab(x, contentW);

        // ── Unlock (solo si el tipo está bloqueado) ──
        // UN CANDADO, no un botón ancho con el precio escrito dentro. El PanelButton anterior
        // llevaba su propio marco naranja —el mismo anillo que ya enmarca el panel, el motivo
        // por el que PartyScreen y TechniquesScreen pasaron sus acciones a iconos— y encima
        // "Unlock (6999 TP · 89 MND)" no le cabía: con TP/MND de cinco cifras el texto se
        // salía por los dos lados de su propio marco. El precio se va al tooltip, que es
        // donde puede crecer sin romper nada.
        unlockButton = new LockIconButton(
                tab == Tab.COMBAT
                        ? leftPos + MARGIN + this.font.width(Component.translatable("screen.zenkai.technique.unlock_row")) + 4
                        : leftPos + MARGIN,
                topPos + Y_UNLOCK,
                () -> PacketDistributor.sendToServer(TechniquePacket.unlock(type)));
        addRenderableWidget(unlockButton);

        initBottomBar();
        refreshButtons();

        if (reopenPicker && tab == Tab.STYLE) openPicker();
    }

    private void initCombatTab(int x, int contentW) {
        int y = topPos + Y_ROWS;

        // El valor va en negrita y en dorado (VALUE_ON_PANEL), como el nombre de la forma en
        // Stats: sin esto "Type: Blast" era una sola línea plana y el ojo no distinguía la
        // etiqueta de lo que de verdad se está eligiendo.
        Component typeLabel = Component.translatable(type.nameKey())
                .withStyle(s -> s.withBold(true)
                        .withColor(TextColor.fromRgb(ZenkaiPalette.VALUE_ON_PANEL & 0xFFFFFF)));
        Component typeTooltip = com.hmc.zenkai.client.gui.TechniqueTips.joined(type.nameKey(), type.descKey());
        if (slot >= 0) {
            // Editando una técnica ya creada: el tipo NO se puede tocar aquí. Decide daño,
            // coste, animación y qué efectos admite, así que reasignarlo a mitad de vida es más
            // "borrar y crear otra" que "editar" — y el servidor lo rechaza igual
            // (TechniquePacket.handleSave ignora el tipo del paquete en modo edición), así que
            // dejar las flechas activas solo enseñaría un cambio que luego no se guarda. Sin
            // flechas y sin acción es el mismo lenguaje que ya usa este editor para "este campo
            // está fijo" (ver la fila de animación en initStyleTab cuando el tipo la impone).
            TextOnlyButton lockedType = new TextOnlyButton(x + contentW / 2, y,
                    VALUE_X - contentW / 2 - MARGIN, 14, typeLabel, () -> {}).onPanel();
            lockedType.setTooltip(Tooltip.create(typeTooltip));
            addRenderableWidget(lockedType);
        } else {
            statRow(x, y, contentW, typeLabel, typeTooltip,
                    dir -> {
                        // Las técnicas firma (master() != "") solo las concede el maestro
                        // correspondiente, no el editor genérico — igual que un tipo sin JSON
                        // (!enabled()), no deben ni aparecer como opción al crear una técnica
                        // nueva, no solo quedar con el botón de desbloqueo desactivado.
                        KiTechniqueType[] all = KiTechniqueType.values();
                        KiTechniqueType next = type;
                        for (int i = 0; i < all.length; i++) {
                            next = all[Math.floorMod(next.ordinal() + dir, all.length)];
                            if (selectable(next)) break;
                        }
                        if (!selectable(next)) return;
                        type = next;
                        rgb = type.defaultRgb();
                        rgb2 = type.defaultRgb2();
                        rebuildWidgets();
                    });
        }
        y += COMBAT_ROW;

        // Ciruela + negrita solo cuando hay un efecto elegido: mismo trato que SPECIAL_ON_PANEL
        // le da a la forma en Stats ("estado especial"). En NONE se queda apagado a propósito,
        // para que la fila misma diga "no hay nada especial aquí" sin necesidad de leer el texto.
        // Cada efecto con SU color, no un morado común para los cinco: el color es identidad
        // del efecto (ver TechniqueEffect.borderRgb, que ya pinta con él el marco de la casilla
        // en el HUD y en la barra de asignación), así que la fila que lo elige tiene que usar
        // el mismo lenguaje. panelRgb() y no borderRgb(): los de marco están calibrados para
        // fondo oscuro y sobre el beige del panel el cian de PIERCING y el amarillo de
        // FRAGMENTATION quedan literalmente invisibles (ratio de contraste 1.0).
        int effectColor = effect == TechniqueEffect.NONE
                ? ZenkaiPalette.VALUE_ON_PANEL : effect.panelRgb();
        if (!type.master().isEmpty()) {
            // Efecto de fábrica: se enseña fijo, como el tipo.
            TextOnlyButton lockedEffect = new TextOnlyButton(x + contentW / 2, y, VALUE_X - contentW / 2 - MARGIN, 14,
                    Component.translatable(effect.langKey()).withStyle(s -> s.withBold(true)
                            .withColor(TextColor.fromRgb(effectColor & 0xFFFFFF))), () -> {}).onPanel();
            lockedEffect.setTooltip(Tooltip.create(Component.translatable(effect.descKey())));
            addRenderableWidget(lockedEffect);
        } else statRow(x, y, contentW,
                Component.translatable(effect.langKey())
                        .withStyle(s -> s.withBold(true)
                                .withColor(TextColor.fromRgb(effectColor & 0xFFFFFF))),
                Component.translatable(effect.descKey()),
                dir -> {
                    // Salta los efectos que este tipo no admite: ciclar por opciones que el
                    // set() va a revertir a NONE es enseñar una elección que no existe.
                    TechniqueEffect[] all = TechniqueEffect.values();
                    TechniqueEffect next = effect;
                    for (int i = 0; i < all.length; i++) {
                        next = all[Math.floorMod(next.ordinal() + dir, all.length)];
                        if (type.allowsEffect(next)) break;
                    }
                    if (type.allowsEffect(next)) effect = next;
                    rebuildWidgets();
                });
        y += COMBAT_ROW;

        statRow(x, y, contentW,
                Component.literal(Integer.toString(size)).withStyle(st -> st.withBold(true)
                        .withColor(TextColor.fromRgb(ZenkaiPalette.VALUE_ON_PANEL & 0xFFFFFF))), null,
                dir -> {
                    int span = KiTechnique.MAX_SIZE - KiTechnique.MIN_SIZE + 1;
                    size = KiTechnique.MIN_SIZE
                            + Math.floorMod(size - KiTechnique.MIN_SIZE + dir, span);
                    rebuildWidgets();
                });
    }

    /**
     * ¿Puede el jugador ELEGIR este tipo al crear una técnica?
     * Sin JSON no existe (enabled()). Y una técnica firma (master() no vacío) tampoco se
     * fabrica aquí: la enseña su maestro ENTERA y su instancia se crea sola al aprenderla
     * (TechniquePacket.handleUnlock), así que ofrecerla en el selector solo enseñaba un tipo
     * que el editor nunca iba a poder guardar — el candado sale apagado, Save sale apagado, y
     * el jugador no tiene forma de saber desde aquí que el camino es ir a hablar con alguien.
     * Su sitio es la categoría "Maestro" de TechniquesScreen, que sí explica ese trato.
     */
    private static boolean selectable(KiTechniqueType t) {
        return t.enabled() && t.master().isEmpty();
    }

    private void initStyleTab(int x, int contentW) {
        int y = topPos + Y_ROWS;

        // Fila de color en ESPEJO alrededor del centro del panel: [Color] ■ · icono · ■ [Inner]. El icono de la
        // técnica (resultado de los dos colores) queda en medio; la × de quitar el interior solo existe con
        // segundo color y cae en el hueco libre a la derecha del icono.
        int cx = leftPos + BG_W / 2;
        addRenderableWidget(new TextOnlyButton(x, y, COLOR_BTN_W, 14,
                Component.translatable("screen.zenkai.technique.color"), () -> togglePicker(false))
                .onPanel());
        // Segundo color (interior de la energía). Abre el MISMO picker apuntando a rgb2; la
        // primera vez parte del interior que se vería sin él (el derivado del principal), así
        // que abrirlo y cerrarlo sin tocar nada no cambia el aspecto. La X lo quita.
        TextOnlyButton inner = new TextOnlyButton(x + contentW - COLOR_BTN_W, y, COLOR_BTN_W, 14,
                Component.translatable("screen.zenkai.technique.color2"), () -> togglePicker(true))
                .onPanel();
        inner.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.technique.color2.desc")));
        addRenderableWidget(inner);
        if (rgb2 >= 0) {
            TextOnlyButton clear = new TextOnlyButton(cx + 15, y, 12, 14, Component.literal("×"), () -> {
                rgb2 = -1;
                if (pickerInner) closePicker();
                rebuildWidgets();
            }).onPanel();
            clear.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.technique.color2.clear")));
            addRenderableWidget(clear);
        }

        // El ▶ (20 px, la celda entera) va AL FINAL DE LA PROPIA FILA del selector y no en una fila
        // aparte: a 20 px no cabe una fila extra sin pisar la caja de animación, y así la lista de
        // sonidos se queda en dos filas en vez de cuatro.
        int cyclerW = contentW - PLAY_SIZE - 4;
        y = topPos + Y_ROWS + STYLE_ROW_CHARGE;
        List<ResourceLocation> charges = soundList(true);
        cyclerRow(x, y, cyclerW,
                Component.translatable("screen.zenkai.technique.sound_charge").append(": ")
                        .append(soundLabel(charges.get(Math.floorMod(chargeIdx, charges.size())))),
                dir -> { chargeIdx = Math.floorMod(chargeIdx + dir, charges.size()); rebuildWidgets(); });
        playButton(x + contentW - PLAY_SIZE, y, charges.get(Math.floorMod(chargeIdx, charges.size())));
        y = topPos + Y_ROWS + STYLE_ROW_RELEASE;

        List<ResourceLocation> releases = soundList(false);
        cyclerRow(x, y, cyclerW,
                Component.translatable("screen.zenkai.technique.sound_release").append(": ")
                        .append(soundLabel(releases.get(Math.floorMod(releaseIdx, releases.size())))),
                dir -> { releaseIdx = Math.floorMod(releaseIdx + dir, releases.size()); rebuildWidgets(); });
        playButton(x + contentW - PLAY_SIZE, y, releases.get(Math.floorMod(releaseIdx, releases.size())));
        y = topPos + Y_ROWS + STYLE_ROW_ANIM;

        List<Integer> sets = TechniqueAnimSets.available();

        // El ORIGEN va en la misma fila que el set, no en una línea aparte: son el mismo dato.
        // Desde que la posición dejó de ser elegible es una consecuencia del set, y enseñarla
        // justo donde se cicla hace visible esa relación — cambias de animación y ves cambiar
        // de dónde sale. Además no hay hueco para una línea aparte (fila en 134..148, caja del
        // preview en Y_PREVIEW = 156, y por debajo de la caja está Y_UNLOCK).
        // Mismo ancho que las filas de sonido (cyclerW): así las flechas de las tres filas caen en las
        // MISMAS dos columnas y la derecha de esta fila queda libre en vez de desalinear la flecha.
        // BARRIER no tiene set (su visual es 0), así que su origen sale de la constante.
        // El tipo puede IMPONER su animación (barrera, explosión). En ese caso no hay nada que
        // ciclar: en vez de una fila muerta con flechas que no hacen nada, se enseña el nombre
        // de la técnica y su origen como texto plano. Ocultarla dejaría al jugador sin
        // saber por qué esa técnica no tiene la opción que sí tienen las demás.
        TechniqueAnimOverride ov = type.animOverride();
        boolean stream = type.fireMode() == com.hmc.zenkai.feature.technique.KiFireMode.STREAM;
        Component animLabel = ov != null || stream
                ? Component.translatable("screen.zenkai.technique.anim",
                        Component.translatable(type.nameKey()))
                .append(" · ")
                .append(Component.translatable(
                        TechniqueAnimSet.BARRIER_POSITION.langKey()))
                : Component.translatable("screen.zenkai.technique.anim",
                        Component.translatable(TechniqueAnimSet.byNumber(animSet).langKey()))
                .append(" · ")
                .append(Component.translatable(
                        TechniqueAnimSet.positionOf(animSet).langKey()));

        // El botón central mide contentW - (ARROW_W + 2) * 2. Con nombres largos el texto se
        // sale de la fila, así que se recorta con el mismo criterio que el resto del mod.
        Component fitted = PanelText.fit(this.font, animLabel, cyclerW - (ARROW_W + 2) * 2 - 6);

        if (ov != null || stream) {
            // Sin flechas y sin acción: la fila queda como etiqueta.
            addRenderableWidget(new TextOnlyButton(x + ARROW_W + 2, y,
                    cyclerW - (ARROW_W + 2) * 2, 14, fitted, () -> {}).onPanel());
        } else {
            cyclerRow(x, y, cyclerW, fitted,
                    dir -> {
                        int i = sets.indexOf(animSet);
                        if (i < 0) i = 0;
                        animSet = sets.get(Math.floorMod(i + dir, sets.size()));
                        rebuildWidgets();
                    });
        }
    }

    /** Cancelar | papelera | Guardar, FUERA del panel. */
    private void initBottomBar() {
        int y = topPos + Y_BUTTONS;
        trashCenterX = leftPos + BG_W / 2;

        addRenderableWidget(new TextOnlyButton(
                leftPos + MARGIN, y, BTN_W, BTN_H,
                Component.translatable("gui.cancel"), TEX_BTN, null, this::close));

        if (slot >= 0) {
            // Copiar (P8.4) a la izquierda de la papelera y la pareja centrada en el panel; una técnica de maestro no
            // se comparte (no se puede crear en el editor), así que ahí la papelera sigue sola en el centro.
            boolean canCopy = type.master().isEmpty();
            int groupW = canCopy ? COPY_SIZE + COPY_GAP + TRASH_SIZE : TRASH_SIZE;
            int gx = leftPos + (BG_W - groupW) / 2;
            if (canCopy) {
                TextOnlyButton[] copy = new TextOnlyButton[1];
                copy[0] = new TextOnlyButton(gx, y + (BTN_H - COPY_SIZE) / 2, COPY_SIZE, COPY_SIZE,
                        Component.empty(), TEX_COPY, TEX_COPY_HL, () -> copyCode(copy[0]));
                copy[0].setTooltip(Tooltip.create(Component.translatable("gui.zenkai.technique.share.copy")));
                addRenderableWidget(copy[0]);
                gx += COPY_SIZE + COPY_GAP;
            }
            trashCenterX = gx + TRASH_SIZE / 2;
            addRenderableWidget(new TextOnlyButton(
                    gx, y + (BTN_H - TRASH_SIZE) / 2,
                    TRASH_SIZE, TRASH_SIZE,
                    Component.empty(), TEX_TRASH, TEX_TRASH_HL, this::confirmDelete));
        }

        saveButton = new TextOnlyButton(
                leftPos + BG_W - MARGIN - BTN_W, y, BTN_W, BTN_H,
                Component.translatable("screen.zenkai.technique.save"), TEX_BTN, null, this::save);
        addRenderableWidget(saveButton);
    }

    /**
     * Copia al portapapeles el código del BORRADOR (lo que se ve, aunque no esté guardado). La confirmación va en el
     * tooltip del propio botón, que el ratón ya tiene encima: ZenkaiNotice es para rechazos.
     */
    private void copyCode(TextOnlyButton button) {
        KiTechnique t = new KiTechnique(KiTechnique.sanitizeName(nameBox.getValue()), type, rgb, size, effect,
                currentSound(true), currentSound(false), animSet);
        t.setRgb2(rgb2);
        mc.keyboardHandler.setClipboard(TechniqueShareCode.encode(t));
        button.setTooltip(Tooltip.create(Component.translatable("gui.zenkai.technique.share.copied")));
    }

    @Nullable
    private ResourceLocation currentSound(boolean charge) {
        List<ResourceLocation> list = soundList(charge);
        return list.get(Math.floorMod(charge ? chargeIdx : releaseIdx, list.size()));
    }

    private void confirmDelete() {
        if (!deleteArmed) { deleteArmed = true; return; }
        PlayerStatsAttachment a = att();
        if (a != null) a.techniques().removeSlot(slot);
        PacketDistributor.sendToServer(TechniquePacket.delete(slot));
        close();
    }

    private void save() {
        List<ResourceLocation> charges = soundList(true);
        List<ResourceLocation> releases = soundList(false);
        ResourceLocation cs = charges.get(Math.floorMod(chargeIdx, charges.size()));
        ResourceLocation rs = releases.get(Math.floorMod(releaseIdx, releases.size()));
        String n = KiTechnique.sanitizeName(nameBox.getValue());

        PlayerStatsAttachment a = att();
        if (a != null) {
            if (slot < 0) {
                KiTechnique created = new KiTechnique(n, type, rgb, size, effect, cs, rs, animSet);
                created.setRgb2(rgb2);
                a.techniques().addSlot(created);
            } else {
                KiTechnique ex = a.techniques().slot(slot);
                if (ex != null) {
                    ex.set(n, type, rgb, size, effect, cs, rs, animSet);
                    ex.setRgb2(rgb2);
                }
            }
        }
        PacketDistributor.sendToServer(TechniquePacket.save(
                slot, type, nameBox.getValue(), rgb, size, effect, cs, rs, animSet, rgb2));
        close();
    }

    private void switchTab(Tab t) {
        if (tab == t) return;
        tab = t;
        closePicker();
        rebuildWidgets();
    }

    // ── Color picker, fuera del panel ────────────────────────────────────────

    private void togglePicker(boolean inner) {
        boolean sameOpen = picker != null && pickerInner == inner;
        closePicker();
        if (sameOpen) return;
        pickerInner = inner;
        if (inner && rgb2 < 0) {
            // Punto de partida = el interior que ya se veía (capa caliente derivada).
            float[] h = com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxColors.derivedHot(
                    ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f);
            rgb2 = (Math.round(h[0] * 255) << 16) | (Math.round(h[1] * 255) << 8) | Math.round(h[2] * 255);
            rebuildWidgets(); // enseña la X de quitar (el picker ya estaba cerrado: se abre abajo)
            openPicker();
            return;
        }
        openPicker();
    }

    private void openPicker() {
        closePicker();
        int px = leftPos + BG_W + 8;
        if (px + ColorPickerWidget.TOTAL_W > this.width - 4)
            px = leftPos - ColorPickerWidget.TOTAL_W - 8;
        picker = pickerInner
                ? new ColorPickerWidget(px, topPos + Y_ROWS, 0xFF000000 | Math.max(0, rgb2),
                        "Inner Color", argb -> rgb2 = argb & 0xFFFFFF)
                : new ColorPickerWidget(px, topPos + Y_ROWS, 0xFF000000 | rgb,
                        "Ki Color", argb -> rgb = argb & 0xFFFFFF);
        addRenderableWidget(picker);
    }

    private void closePicker() {
        if (picker != null) { removeWidget(picker); picker = null; }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (picker != null) {
            boolean inside = mx >= picker.getX() && mx < picker.getX() + ColorPickerWidget.TOTAL_W
                    && my >= picker.getY() && my < picker.getY() + ColorPickerWidget.TOTAL_H;
            if (!inside) closePicker();
        }
        return super.mouseClicked(mx, my, button);
    }

    private Component tabLabel(Tab t) {
        Component c = Component.translatable(t == Tab.COMBAT
                ? "screen.zenkai.technique.tab.combat"
                : "screen.zenkai.technique.tab.style");
        return tab == t ? c.copy().withStyle(ChatFormatting.BOLD) : c;
    }

    /** Nombre legible del sonido ("screen.zenkai.technique.sound.<path>" en el lang). Un sonido
     *  nuevo descubierto por prefijo (TechniqueAssets) sin su línea de lang sigue apareciendo,
     *  con el path en crudo, en vez de enseñar la clave sin traducir. */
    private Component soundLabel(ResourceLocation id) {
        if (id == null) return Component.translatable("screen.zenkai.technique.sound.none");
        String key = "screen.zenkai.technique.sound." + id.getPath();
        return net.minecraft.client.resources.language.I18n.exists(key)
                ? Component.translatable(key)
                : Component.literal(id.getPath());
    }

    private void cyclerRow(int x, int y, int w, Component label,
                           java.util.function.IntConsumer onCycle) {
        cyclerRow(x, y, w, label, null, onCycle);
    }

    /** Igual, con un tooltip opcional (qué hace el valor actual) puesto en las tres piezas de
     *  la fila — flechas incluidas, para que no haga falta acertar el pelo de texto exacto
     *  para que aparezca. */
    private void cyclerRow(int x, int y, int w, Component label, @Nullable Component tooltip,
                           java.util.function.IntConsumer onCycle) {
        ArrowIconButton left = new ArrowIconButton(x, y, ArrowIconButton.Dir.LEFT,
                () -> onCycle.accept(-1));
        TextOnlyButton mid = new TextOnlyButton(x + ARROW_W + 2, y, w - (ARROW_W + 2) * 2, 14,
                label, () -> onCycle.accept(1)).onPanel();
        ArrowIconButton right = new ArrowIconButton(x + w - ARROW_W, y, ArrowIconButton.Dir.RIGHT,
                () -> onCycle.accept(1));
        if (tooltip != null) {
            Tooltip t = Tooltip.create(tooltip);
            left.setTooltip(t);
            mid.setTooltip(t);
            right.setTooltip(t);
        }
        addRenderableWidget(left);
        addRenderableWidget(mid);
        addRenderableWidget(right);
    }

    /** Fila de la pestaña Combate: la etiqueta se pinta en renderCombatTab; aquí solo las flechas y el valor,
     *  en la segunda columna. */
    private void statRow(int x, int y, int w, Component value, @Nullable Component tooltip,
                         java.util.function.IntConsumer onCycle) {
        ArrowIconButton left = new ArrowIconButton(x, y, ArrowIconButton.Dir.LEFT, () -> onCycle.accept(-1));
        TextOnlyButton mid = new TextOnlyButton(x + w / 2, y, VALUE_X - w / 2 - MARGIN, 14,
                value, () -> onCycle.accept(1)).onPanel();
        ArrowIconButton right = new ArrowIconButton(x + w - ARROW_W, y, ArrowIconButton.Dir.RIGHT,
                () -> onCycle.accept(1));
        if (tooltip != null) {
            Tooltip t = Tooltip.create(tooltip);
            left.setTooltip(t);
            mid.setTooltip(t);
            right.setTooltip(t);
        }
        addRenderableWidget(left);
        addRenderableWidget(mid);
        addRenderableWidget(right);
    }

    /**
     * Triángulo "▶" al final de una fila de sonido (Charge/Fire), para poder escuchar el sonido
     * sin salir del editor. Se apaga (gris, sin acción) cuando la opción elegida es "sin sonido"
     * (id == null): no hay nada que reproducir, y un botón activo que no hace nada al pulsarlo
     * es peor que uno apagado que explica por qué. Centrado en vertical contra la fila (14 px
     * de botón de texto) y a PLAY_SIZE = 20, la celda de icons.png: cualquier otro tamaño escala
     * sin suavizado y se come píxeles del badge.
     */
    private void playButton(int x, int y, ResourceLocation soundId) {
        PlayIconButton play = new PlayIconButton(
                x, y - (PLAY_SIZE - 14) / 2, PLAY_SIZE, () -> previewSound(soundId));
        play.active = soundId != null;
        play.setTooltip(Tooltip.create(Component.translatable(soundId != null
                ? "screen.zenkai.technique.sound_preview"
                : "screen.zenkai.technique.sound_preview_none")));
        addRenderableWidget(play);
    }

    /** Sonido de UI puro (SimpleSoundInstance.forUI): sin posición, mismo trato que ya usa
     *  MeditationScreen/TargetPracticeScreen para su propio feedback de nota — se oye igual sin
     *  importar dónde mire o esté el jugador, porque no es un evento del mundo, es del menú. */
    private void previewSound(@Nullable ResourceLocation soundId) {
        var sound = TechniqueAssets.soundOf(soundId);
        if (sound == null) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f, 1.0f));
    }

    private String initialName() {
        if (draftName != null) return draftName;
        PlayerStatsAttachment att = att();
        KiTechnique existing = (att != null && slot >= 0) ? att.techniques().slot(slot) : null;
        return existing != null ? existing.name() : "";
    }

    private void refreshButtons() {
        PlayerStatsAttachment att = att();
        boolean unlocked = att != null && att.techniques().isUnlocked(type);
        unlockButton.visible = !unlocked && type.enabled();
        // Técnica firma (type.master() no vacío): el desbloqueo genérico por TP SIEMPRE lo
        // rechaza el servidor (TechniquePacket.handleUnlock exige el masterId del maestro
        // real, y este botón manda "" — ver TechniquePacket.unlock(type) de 1 argumento).
        // Sin este chequeo el botón quedaba activo y clickeable, fallando en silencio: el
        // jugador no recibía ningún aviso de que hacía falta ir a hablar con su maestro.
        unlockButton.active = !unlocked && type.enabled() && type.master().isEmpty() && att != null
                && att.getTP() >= type.tpCost()
                && MindBudget.canUnlock(att, type);
        saveButton.active = unlocked && type.enabled();
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        refreshButtons();
        infoTips.clear();

        ScreenTitle.drawAbovePanel(g, this.font, this.title, leftPos + BG_W / 2, topPos);
        PanelText.onPanel(g, this.font,
                Component.translatable("screen.zenkai.technique.name").append(":"),
                leftPos + MARGIN, topPos + Y_NAME + 3, ZenkaiPalette.LABEL_ON_PANEL);

        // Pestaña activa: subrayado naranja bajo su nombre (antes iba entre corchetes).
        int tabW = (BG_W - MARGIN * 2) / 2 - 2;
        int tabX = leftPos + MARGIN + (tab == Tab.COMBAT ? 0 : tabW + 4);
        int lineW = this.font.width(tabLabel(tab));
        g.fill(tabX + (tabW - lineW) / 2, topPos + Y_TABS + 13,
                tabX + (tabW + lineW) / 2, topPos + Y_TABS + 15, ZenkaiPalette.BORDER_MID);

        if (tab == Tab.COMBAT) renderCombatTab(g, partialTick);
        else renderStyleTab(g, mouseX, mouseY);

        if (deleteArmed && slot >= 0) {
            PanelText.centeredOnDark(g, this.font,
                    Component.translatable("screen.zenkai.technique.delete_confirm"),
                    trashCenterX, topPos + BG_H + 6, ZenkaiPalette.ERROR); // fuera del panel: dentro no queda renglón libre
        }

        for (InfoTip t : infoTips) {
            if (mouseX >= t.x() && mouseX < t.x() + t.w() && mouseY >= t.y() && mouseY < t.y() + this.font.lineHeight) {
                com.hmc.zenkai.client.gui.TooltipText.render(g, this.font, Component.translatable("screen.zenkai.technique.tip_exact_value", t.exact()),
                        mouseX, mouseY);
            }
        }

        // Un widget INACTIVO no muestra su Tooltip.create() propio (mismo hallazgo que
        // TechniquesScreen.drawHoverTips), y aquí el tooltip es justo lo que hay que poder
        // leer con el candado apagado: cuánto cuesta y qué te falta. Por eso se dibuja a mano
        // en los DOS estados, en vez de dejárselo al widget.
        if (unlockButton.visible
                && mouseX >= unlockButton.getX() && mouseX < unlockButton.getX() + unlockButton.getWidth()
                && mouseY >= unlockButton.getY() && mouseY < unlockButton.getY() + unlockButton.getHeight()) {
            g.renderComponentTooltip(this.font, unlockTip(), mouseX, mouseY);
        }
    }

    /**
     * Qué cuesta desbloquear este tipo y, si no se puede, por qué.
     * Mismo contenido y mismo orden que TechniquesScreen.unlockTip para las filas bloqueadas:
     * las dos pantallas enseñan el mismo trato, así que tienen que decirlo igual. Solo se
     * enumera lo que FALTA — leer "necesitas 6 MND" teniendo 10 es ruido.
     */
    private List<Component> unlockTip() {
        PlayerStatsAttachment att = att();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(type.nameKey()));
        lines.add((type.mindReq() > 0
                ? Component.translatable("screen.zenkai.technique.unlock_mnd",
                        type.tpCost(), type.mindReq())
                : Component.translatable("screen.zenkai.technique.unlock", type.tpCost()))
                .withStyle(ChatFormatting.GRAY));

        if (!type.master().isEmpty()) {
            // El bloqueo real es "ve a hablar con tu maestro", no TP/MND: enseñar un déficit
            // de fondos aquí sería engañoso porque puede sobrarle de sobra y seguir sin poder.
            lines.add(Component.translatable("screen.zenkai.technique.masterOnly",
                    com.hmc.zenkai.feature.technique.TechniqueDef.masterNames(type.master()))
                    .withStyle(ChatFormatting.RED));
            return lines;
        }
        if (att == null) return lines;
        if (att.getTP() < type.tpCost()) {
            lines.add(Component.translatable("screen.zenkai.physical.need_tp",
                    type.tpCost() - att.getTP()).withStyle(ChatFormatting.RED));
        }
        int mindCost = MindBudget.costOf(type);
        if (MindBudget.free(att) < mindCost) {
            lines.add(Component.translatable("screen.zenkai.physical.need_mnd",
                    mindCost - MindBudget.free(att)).withStyle(ChatFormatting.RED));
        }
        return lines;
    }

    private void renderCombatTab(GuiGraphics g, float partialTick) {
        PlayerStatsAttachment att = att();
        if (att == null) return;

        double kiPower = att.computeKiPowerFinal();
        // BARRIER no hace daño (damage_mult 0.0 en su datapack): "Damage: 0" no le dice nada
        // útil al jugador. Muestra su vida/absorción real en el mismo hueco — mismo patrón que
        // speedLabel() ya usa (type.defensive(), no una comparación literal al tipo).
        boolean isBarrier = type.defensive();
        double dmg = isBarrier ? 0
                : KiCombatServer.volleyDamage(kiPower, type, size);
        // 1.0 = referencia a carga normal (100%, sin sobrecarga), mismo criterio que dmg de
        // arriba (computeDamage sin multiplicar por ratio): el editor enseña el número base,
        // no una sobrecarga que el jugador aún no ha elegido.
        double life = isBarrier ? KiCombatServer.barrierPool(kiPower, size, 1.0) : 0;
        int cost = KiCombatServer.previewCost(att, type, size, effect);
        // Un chorro no tiene «un disparo»: sus cifras son por segundo.
        String per = type.fireMode() == com.hmc.zenkai.feature.technique.KiFireMode.STREAM ? "/s" : "";

        String[] rowKeys = {"screen.zenkai.technique.type", "screen.zenkai.technique.effect",
                "screen.zenkai.technique.size_label"};
        for (int i = 0; i < rowKeys.length; i++) {
            PanelText.onPanel(g, this.font, Component.translatable(rowKeys[i]),
                    leftPos + 72, topPos + Y_ROWS + i * COMBAT_ROW + 3, ZenkaiPalette.LABEL_ON_PANEL);
        }
        g.fill(leftPos + MARGIN, topPos + Y_BLOCK - 6, leftPos + BG_W - MARGIN, topPos + Y_BLOCK - 5,
                ZenkaiPalette.BAR_BG);

        int iy = topPos + Y_BLOCK;
        double shown = isBarrier ? life : dmg;
        info(g, iy,
                isBarrier ? "screen.zenkai.technique.life" : "screen.zenkai.technique.damage",
                Component.literal(ZenkaiNumbers.screen(shown) + per),
                isBarrier ? ZenkaiPalette.OK_ON_PANEL : ZenkaiPalette.DENIED_ON_PANEL,
                ZenkaiNumbers.isCompacted(shown) ? ZenkaiNumbers.exact(Math.round(shown)) : null);
        info(g, iy += INFO_ROW, "screen.zenkai.technique.cost", Component.literal(ZenkaiNumbers.screen(cost) + per),
                ZenkaiPalette.ACCENT_ON_PANEL,
                ZenkaiNumbers.isCompacted(cost) ? ZenkaiNumbers.exact((long) cost) : null);
        info(g, iy += INFO_ROW, "screen.zenkai.technique.speed", speedLabel(), ZenkaiPalette.VALUE_ON_PANEL, null);
        info(g, iy += INFO_ROW, "screen.zenkai.technique.casttime",
                switch (type.fireMode()) {
                    case TAP -> Component.translatable("screen.zenkai.technique.cast_tap");
                    case STREAM -> Component.translatable("screen.zenkai.technique.cast_stream");
                    case CHARGE -> Component.literal(fmt(KiCombatServer.chargeTicksFor(type, size) / 20.0) + " s");
                },
                ZenkaiPalette.SPECIAL_ON_PANEL, null);
        info(g, iy += INFO_ROW, "screen.zenkai.technique.cooldown",
                Component.literal(fmt(KiCombatServer.cooldownTicksFor(type, size) / 20.0) + " s"
                        + (type.charges() > 1 ? " \u00D7" + ZenkaiNumbers.screen(type.charges()) : "")),
                ZenkaiPalette.SPECIAL_ON_PANEL, null);

        // Segunda regla y la fila del desbloqueo: a la izquierda qué se hace, a la derecha con qué se paga.
        g.fill(leftPos + MARGIN, topPos + Y_UNLOCK - 4, leftPos + BG_W - MARGIN, topPos + Y_UNLOCK - 3,
                ZenkaiPalette.BAR_BG);
        boolean unlocked = att.techniques().isUnlocked(type);
        PanelText.onPanel(g, this.font,
                Component.translatable(unlocked ? "screen.zenkai.technique.unlocked_row" : "screen.zenkai.technique.unlock_row"),
                leftPos + MARGIN, topPos + Y_UNLOCK + 6,
                unlocked ? ZenkaiPalette.OK_ON_PANEL : ZenkaiPalette.LABEL_ON_PANEL);
        Component tp = Component.translatable("screen.zenkai.technique.tp_available", ZenkaiNumbers.screen(att.getTP()));
        PanelText.rightOnPanel(g, this.font, tp, leftPos + BG_W - MARGIN, topPos + Y_UNLOCK + 6,
                ZenkaiPalette.TP_ON_PANEL);
        if (ZenkaiNumbers.isCompacted(att.getTP())) {
            int w = this.font.width(tp);
            infoTips.add(new InfoTip(leftPos + BG_W - MARGIN - w, topPos + Y_UNLOCK + 6, w,
                    ZenkaiNumbers.exact((long) att.getTP())));
        }

        renderTechniquePreview(g, partialTick);
    }

    private void renderStyleTab(GuiGraphics g, int mouseX, int mouseY) {
        int sy = topPos + Y_ROWS;
        int right = leftPos + BG_W - MARGIN;
        KiTechnique previewTech = new KiTechnique(" ", type, rgb, size, effect);
        int cx = leftPos + BG_W / 2;
        // Espejo exacto alrededor de cx: [Color] ■ · icono · ■ [Inner]. Cada swatch pegado a su botón (4 px).
        int sxMain = leftPos + MARGIN + COLOR_BTN_W + 4;
        int sxInner = right - COLOR_BTN_W - 4 - SWATCH_W;
        g.fill(sxMain, sy + 1, sxMain + SWATCH_W, sy + 13, ZenkaiPalette.BORDER_IN);
        g.fill(sxMain + 1, sy + 2, sxMain + SWATCH_W - 1, sy + 12, 0xFF000000 | rgb);
        // Swatch del interior; hueco (solo marco) sin segundo color.
        g.fill(sxInner, sy + 1, sxInner + SWATCH_W, sy + 13, ZenkaiPalette.BORDER_IN);
        g.fill(sxInner + 1, sy + 2, sxInner + SWATCH_W - 1, sy + 12,
                rgb2 >= 0 ? 0xFF000000 | rgb2 : ZenkaiPalette.BEIGE_DEEP);
        TechniqueIcons.drawContoured(g, cx - 10, sy - 3, previewTech);

        int top = topPos + Y_PREVIEW;
        g.fill(cx - 44, top, cx + 44, top + PREVIEW_H, ZenkaiPalette.BEIGE_DEEP);
        // Borde de la placa de TP/MND del skill tree (2 px), por FUERA del interior.
        NineSlice.plateBorder(g, cx - 46, top - 2, 92, PREVIEW_H + 4);
        if (mc.player != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    g, cx - 40, top + 2, cx + 40, top + PREVIEW_H - 2,
                    24, 0.0625f, (float) mouseX, (float) mouseY, mc.player);
        }
    }

    /** Etiqueta a la izquierda y valor en su columna, alineado a la derecha y con el color del dato.
     *  {@code exactTip}: valor exacto para el tooltip cuando la cifra se enseña compactada (ver ZenkaiNumbers). */
    private void info(GuiGraphics g, int y, String key, Component value, int color, @Nullable String exactTip) {
        PanelText.onPanel(g, this.font, Component.translatable(key), leftPos + MARGIN, y, ZenkaiPalette.BODY_ON_PANEL);
        PanelText.rightOnPanel(g, this.font, value.copy().withStyle(st -> st.withBold(true)),
                leftPos + MARGIN + INFO_COL_W, y, color);
        if (exactTip != null) {
            infoTips.add(new InfoTip(leftPos + MARGIN, y, INFO_COL_W, exactTip));
        }
    }

    /** Zona de una cifra compactada y su valor exacto; se rellena en cada fotograma al pintar. */
    private record InfoTip(int x, int y, int w, String exact) {}
    private final List<InfoTip> infoTips = new ArrayList<>();

    private Component speedLabel() {
        String k = type.defensive() ? "screen.zenkai.technique.speed.none"
                : type.speed() <= 0.9f ? "screen.zenkai.technique.speed.slow"
                : type.speed() <= 1.4f ? "screen.zenkai.technique.speed.average"
                : "screen.zenkai.technique.speed.fast";
        return Component.translatable(k);
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, v == Math.floor(v) ? "%.0f" : "%.1f", v);
    }

    /**
     * Cuerpo REAL de KiVfxCompositeRenderer, el mismo que ves cargando en el mundo
     * (KiVfxChargeRenderer): esfera con el shader de energía de tres bandas si está disponible,
     * cáscara + núcleo si no. La malla es la esfera desnuda de la carga
     * (KiVfxGeometry.chargeSphere()) para casi cualquier tipo — cargando, la energía todavía no
     * tiene forma — salvo DISK, que es la única excepción también en KiVfxChargeRenderer: un
     * disco ya se reconoce como disco desde que se condensa, así que aquí también usa su malla
     * real y el mismo ladeo (KiVfxProjectileRenderer.DISK_CANT_DEGREES — una sola constante para
     * las tres vistas: cargar, volar y esta previsualización) para que la vista previa no mienta
     * sobre lo que se ve al cargar.
     * SIN proyección propia: el PoseStack de GuiGraphics ya sirve para geometría 3D dentro de la
     * GUI — es el mismo truco que usa InventoryScreen.renderEntityInInventory (translate + scale,
     * sin cámara real), y el shader de energía no depende de nada del mundo (ver ki_energy.json:
     * solo ModelViewMat/ProjMat que la propia GuiGraphics ya sube).
     */
    private void renderTechniquePreview(GuiGraphics g, float partialTick) {
        float t = (mc.player != null ? mc.player.tickCount : 0) + partialTick;
        float cr = ((rgb >> 16) & 0xFF) / 255f;
        float cg = ((rgb >> 8) & 0xFF) / 255f;
        float cb = (rgb & 0xFF) / 255f;

        int cx = leftPos + 208;
        int cy = topPos + Y_BLOCK + 26;

        // Mismo pulso que antes (respiración suave), no el de KiVfxChargeRenderer: aquí no hay un
        // progreso de carga que animar, es una foto fija de "así se ve esta técnica".
        float pulse = 1f + 0.06f * (float) Math.sin(t * 0.3);
        float diameterPx = (16 + 4 * size) * pulse;

        KiVfxProfile visual = KiVfxProfile.of(type);
        // DISK: sin una dirección real que mirar (esto es un icono fijo, no hay mundo ni cámara),
        // el ladeo se aplica sobre el eje fijo de la GUI y se deja girar despacio con `t` — no
        // hay marco de referencia (suelo, trayectoria) contra el que pueda leerse "mal orientado".
        boolean asDisk = visual.shape() == KiVfxShape.DISK;

        g.pose().pushPose();
        g.pose().translate(cx, cy, 100.0);
        // Z invertida, igual que renderEntityInInventory: mantiene la misma quiralidad que usa
        // el resto del juego para geometría 3D metida en la GUI. La esfera es simétrica así que
        // no CAMBIA su silueta, pero el shader lee normales contra la cámara y conviene no
        // improvisar un espacio distinto al que ya está probado.
        g.pose().scale(1f, 1f, -1f);
        if (asDisk) {
            g.pose().mulPose(Axis.XP.rotationDegrees(KiVfxProjectileRenderer.DISK_CANT_DEGREES));
            g.pose().mulPose(Axis.ZP.rotationDegrees(t * 8f));
        }
        com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxColors.begin(rgb2);
        KiVfxCompositeRenderer.render(g.bufferSource(), visual,
                asDisk ? KiVfxGeometry.shell(visual) : KiVfxGeometry.chargeSphere(),
                g.pose(), diameterPx, cr, cg, cb);
        g.flush();
        com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxColors.begin(-1);
        g.pose().popPose();
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.blit(BG, leftPos, topPos, 0, 0, BG_W, BG_H);
    }

    private void close() {
        // TechniquesScreen recuerda su categoría en un campo estático, así que el jugador
        // vuelve a la lista de la que salió sin que haya que pasársela por el constructor.
        mc.setScreen(new TechniquesScreen());
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        super.tick();
        animPreview.tick(animSet, type.animOverride(), type.fireMode() == com.hmc.zenkai.feature.technique.KiFireMode.STREAM);
    }

    @Override
    public void removed() {
        super.removed();
        animPreview.stop();
    }
}