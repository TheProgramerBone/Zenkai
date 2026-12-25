package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.feature.technique.InnateTechniques;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.PhysicalIcons;
import com.hmc.zenkai.client.TechniqueIcons;
import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.buttons.ArrowIconButton;
import com.hmc.zenkai.client.gui.buttons.AtlasIconButton;
import com.hmc.zenkai.client.gui.buttons.ConfirmIconButton;
import com.hmc.zenkai.client.gui.buttons.PlusIconButton;
import com.hmc.zenkai.client.gui.buttons.TextOnlyButton;
import com.hmc.zenkai.client.gui.buttons.VArrowButton;
import com.hmc.zenkai.client.gui.widgets.BindBar;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.client.gui.widgets.SlotCell;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.hmc.zenkai.feature.player.MindBudget;
import com.hmc.zenkai.feature.player.PlayerTechniques;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiTechnique;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.feature.technique.PhysicalTechniquePacket;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.feature.technique.TechniquePacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Pestaña TÉCNICAS: una sola pantalla para las tres familias (ki, físicas y de maestro).
 *
 * POR QUÉ UNA SOLA. Antes eran cuatro clases — un hub de tres filas más una pantalla por
 * familia — y el jugador tenía que ir y venir entre ellas para montar un loadout que en
 * realidad es UNO: las nueve posiciones de PlayerTechniques.bindings son compartidas, una
 * técnica física y una de ki compiten por la misma tecla. Peor aún, cada pantalla resolvía la
 * misma acción de forma distinta (la ✕ desasignaba en físicas y BORRABA en ki; desasignar una
 * de ki solo se podía haciendo clic en su casilla), así que el mismo icono significaba dos
 * cosas según en qué pestaña estuvieras. Aquí la barra de posiciones y el vocabulario de fila
 * son los mismos siempre y lo único que cambia es QUÉ LISTA se muestra, mediante el selector
 * de categoría (flechas + icono) centrado bajo la barra.
 *
 * VOCABULARIO DE FILA, idéntico en las tres categorías:
 *   [ Assign ]  arriba a la derecha — arma la técnica; luego clic en una casilla o tecla 1-9.
 *   lápiz / aspa / papelera, abajo a la derecha — editar, DESASIGNAR (nunca borra), y
 *   borrar u olvidar. Las flechas verticales, a la izquierda, solo en ki: mueven la técnica
 *   dentro de la lista.
 * El aspa solo aparece si la técnica está asignada, y la papelera pide confirmación
 * (ConfirmIconButton).
 *
 * ORDEN DE LA LISTA vs ORDEN DE LAS CASILLAS: son dos cosas distintas y las dos son
 * ajustables. Las flechas verticales mueven la técnica dentro del INVENTARIO (y arrastran su
 * asignación con ella, ver PlayerTechniques.swapSlots); arrastrar una casilla sobre otra en la
 * barra reordena las CASILLAS (BindBar). Solo las de ki tienen flechas: las físicas y las de
 * maestro salen del enum/datapack, no de una lista que el jugador posea.
 *
 * La categoría es STATIC a propósito: ZenkaiMenuScreen.createScreen() construye una Screen
 * NUEVA cada vez que se entra a la pestaña (mismo caso que StatsScreen.showStats), así que un
 * campo de instancia devolvería siempre a Ki al volver de otra pestaña o del editor.
 */
public class TechniquesScreen extends ZenkaiMenuScreen {

    // ── Categorías ───────────────────────────────────────────────────────────

    /** Las tres familias. Los (u,v) son las mismas celdas de icons.png que pintaba el hub. */
    private enum Category {
        KI(40, 20, "screen.zenkai.techniques.category.ki"),
        PHYSICAL(120, 20, "screen.zenkai.techniques.category.physical"),
        MASTER(0, 80, "screen.zenkai.techniques.category.master"),
        /** Lo que no es un golpe ni un ataque de ki al uso: evasiva, agarre y las innatas de raza
         *  (absorción del Majin). Sitio previsto también para Fake Moon, sellado, Hakai... */
        SPECIAL(60, 100, "screen.zenkai.techniques.category.special"),
        /** Maestría de técnicas (ki, físicas y Kaioken). Vivía en la pestaña MASTERY, que
         *  desapareció con el skill tree de transformaciones (0.6.0): la maestría de FORMAS
         *  pasó al panel de cada nodo del árbol, y la de técnicas vino aquí con el icono del
         *  cerebro (la misma celda 160,20 que tenía la pestaña). Filas sin botones: solo leen. */
        MASTERY(160, 20, "screen.zenkai.techniques.category.mastery");

        final int u, v;
        final String labelKey;

        Category(int u, int v, String labelKey) { this.u = u; this.v = v; this.labelKey = labelKey; }
    }

    /** Orden de la lista. Se recuerda POR categoría (static, como la categoría): Mastery arranca
     *  alfabética y Ki en «reciente», porque es el único orden en que sus flechas de subir/bajar
     *  tienen sentido (ver moveKi). */
    private enum Sort {
        ALPHA("screen.zenkai.techniques.sort.alpha_full"),
        MASTERY("screen.zenkai.techniques.sort.mastery_full"),
        RECENT("screen.zenkai.techniques.sort.recent_full");

        final String fullKey;

        Sort(String fullKey) { this.fullKey = fullKey; }
    }

    /** Una fila de la lista. MasterKi lleva el índice de su instancia, o -1 si no existe
     *  (borrada con la papelera): esa es la única rama que ofrece recrearla. */
    private sealed interface Row {
        record Ki(int index, KiTechnique tech) implements Row {}
        record Phys(PhysicalTechnique tech, boolean fromMaster) implements Row {}
        record MasterKi(KiTechniqueType type, int index) implements Row {}
        /** Fila de maestría: ki, física, o Kaioken (las dos a null). El % se lee en cada
         *  frame del attachment, no se guarda aquí: sube sola con cada sync. */
        record Mastery(@Nullable KiTechniqueType ki, @Nullable PhysicalTechnique phys) implements Row {}
    }

    /** Widget de una fila con su desplazamiento vertical dentro de ella y si debe poder
     *  pulsarse cuando la fila se ve — layoutRows lo necesita para no reactivar por error una
     *  flecha que estaba apagada por ser la primera o la última fila. */
    private record RowWidget(AbstractWidget widget, int dy, boolean enabled) {}

    /** Tooltip que hay que pintar A MANO porque su widget puede estar inactivo, y un widget
     *  inactivo no enseña su Tooltip — justo el caso en el que hace falta leerlo. El
     *  Supplier se evalúa cada frame: el texto depende del TP/MND del momento. */
    private record HoverTip(AbstractWidget widget, Supplier<List<Component>> lines) {}

    // ── Geometría ────────────────────────────────────────────────────────────

    /** 34 y no 30: con 4 técnicas sobraba un hueco abajo y las flechas y la papelera se leían pegadas a las reglas. */
    private static final int ROW_H = 34;
    /** Aire que se suma arriba de cada fila: el diseño de los renglones sigue medido para 28 px útiles
     *  y así queda CENTRADO en los 32 que hay entre regla y regla (ROW_H - 2). */
    private static final int ROW_PAD = 2;
    private static final int BAR_Y_OFF = CONTENT_TOP + 19; // 2 px entre la cabecera y la placa de casillas = los 2 px de la cabecera al marco
    // 7 = 4 de la placa de casillas + 3 de aire (el círculo de orden, de 20 px, tocaba la placa: solapamiento)
    private static final int CAT_Y_OFF = BAR_Y_OFF + SlotCell.SIZE + 7;
    private static final int CAT_H = 20;
    private static final int LIST_Y_OFF = CAT_Y_OFF + CAT_H + 3; // 3 arriba + 3 abajo: la lista no se mueve
    /**
     * Banda de pie, IGUAL en las tres categorías. Antes ki reservaba 34 px para un
     * PanelButton "New technique" a lo ancho y las otras dos solo 16, así que ki enseñaba una
     * fila MENOS que sus hermanas sin ninguna razón de contenido.
     * En esta banda conviven el "+" y el aviso de asignación, LOS DOS CENTRADOS y encima el uno
     * del otro cuando hay algo armado. Es una decisión del usuario, no un descuido: la banda
     * mide 9 px útiles (la lista acaba en y=234 y el beige de common_screen.png en y=242,
     * muestreado), así que no caben lado a lado ni cabe uno entero, y probada la alternativa
     * —el "+" arriba a la derecha, junto a los contadores— dijo que ahí "se pierde mucho".
     * El aviso se dibuja DESPUÉS de super.render(), así que en el solape gana el texto.
     */
    private static final int LIST_BOTTOM = 22;
    private static final int SCROLLBAR_W = ScrollBar.W;

    private static final int ICON = 18;
    private static final int ARROW = 12;
    private static final int ICON_BTN = 12;
    private static final int TRASH = 16;
    /** Lado del botón "+" de nueva técnica (PlusIconButton es 12x12). */
    private static final int PLUS = 12;
    /** Última fila de beige del panel, muestreada sobre common_screen.png. El "+" se ancla a
     *  ella y no a footerY(): pegado al final de la lista se salía por debajo, encima del
     *  marco naranja. Anclado aquí muerde 4 px del último renglón de la lista —vacíos: los
     *  controles de una fila acaban en ROW_H-2— en vez de morder el marco. */
    private static final int PANEL_BEIGE_BOTTOM = 242;
    /** Celda de icons.png (256x256, rejilla de 20) para el icono de la categoria. */
    private static final int CAT_ICON = 20;

    /**
     * Reparto de una fila (alto ROW_H). Las bandas verticales son SEMIABIERTAS y NUNCA se
     * solapan: AbstractWidget acepta el clic con {@code mouseY >= getY() && mouseY < getY()+h},
     * así que dos widgets que compartan columna y un solo píxel de altura se roban el clic
     * entre ellos según cuál se registró antes — un fallo que no da error, solo un botón que
     * "a veces no responde".
     *   y+2  ..y+16   botón de acción (h 14) y flecha de subir
     *   y+16 ..y+28   lápiz, aspa y flecha de bajar (h 12)
     *   y+7  ..y+23   papelera (h 16), en su PROPIA columna a la derecha del resto
     * La papelera está centrada en la fila entera en vez de en un renglón porque no cabe en
     * ninguno de los dos: con 16 px se salía por abajo sobre la línea separadora. Al darle
     * columna propia (el botón de acción termina a su izquierda, ver xActionRight) el solape
     * horizontal con ese botón desaparece y su altura deja de importar.
     */
    private static final int DY_ACTION = 2;
    private static final int DY_ICONS = 16;
    /** Papelera, lápiz y aspa comparten LÍNEA CENTRAL: la del centro útil de la fila (14 con ROW_PAD ya sumado). */
    private static final int DY_TRASH = 14 - TRASH / 2;
    private static final int DY_MID = 14 - ICON_BTN / 2;
    /** Flechas de subir/bajar: 12 px cada una con 2 de hueco, centradas en la misma línea. */
    private static final int DY_UP = 1, DY_DOWN = 15;
    private static final int ACTION_H = 14;
    /** Aire real entre botones. La versión anterior los pegaba (los corchetes de [ Assign ] y
     *  [ Edit ] se tocaban) y metía el aspa encima del borde del panel. */
    private static final int BTN_GAP = 6;
    private static final int BTN_PAD = 6;
    /** Mitad FIJA del selector de categoría: si dependiera del ancho de la etiqueta, las
     *  flechas saltarían de sitio al cambiar de categoría (mismo criterio que
     *  StyleSelectionScreen.KI_ROW_HALF). */
    private static final int CAT_HALF = 66;

    private static final ResourceLocation ICONS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");
    private static final ResourceLocation TEX_X =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_x.png");
    private static final ResourceLocation TEX_X_HL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_x_highlight.png");
    private static final ResourceLocation TEX_PENCIL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_pencil.png");
    private static final ResourceLocation TEX_PENCIL_HL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_pencil_highlight.png");
    private static final ResourceLocation TEX_TRASH =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_trash.png");
    private static final ResourceLocation TEX_TRASH_HL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_trash_highlight.png");
    /** Pegar un código ZK1: (P8.4); tools/gen_share_icons.py. */
    private static final ResourceLocation TEX_PASTE =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_paste.png");
    private static final ResourceLocation TEX_PASTE_HL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_paste_highlight.png");
    /** Hueco entre el "+" y el botón de pegar; la pareja va centrada donde antes iba el "+" solo. */
    private static final int PLUS_GAP = 6;

    // ── Estado ───────────────────────────────────────────────────────────────

    private static Category category = Category.KI;
    private static final java.util.EnumMap<Category, Sort> SORTS = new java.util.EnumMap<>(Category.class);

    private static Sort sort() {
        return SORTS.getOrDefault(category, category == Category.KI ? Sort.RECENT : Sort.ALPHA);
    }

    /** Índice de la técnica ki armada para asignar; -1 = ninguna. */
    private int armedKi = -1;
    /** Técnica física armada para asignar, o null. Nunca hay las dos a la vez. */
    private PhysicalTechnique armedPhys = null;

    /** Fila superior visible (barra común). Moverla con el ratón cancela un arrastre del BindBar
     *  en curso: las filas se mueven bajo el cursor y el destino dejaría de ser el que el jugador
     *  estaba mirando. layoutRows() recoloca los widgets en cada render, así que no hay que
     *  rehacer nada al desplazarse. */
    private final ScrollBar scrollBar = new ScrollBar(ScrollBar.Skin.PANEL).onChange(v -> {
        if (this.bindBar != null) this.bindBar.cancelDrag();
    });
    /** Huella del estado con el que se construyeron los widgets: si cambia, hay que
     *  reconstruir (llegó un sync con más o menos técnicas, o cambió el TP y con él qué se
     *  puede pagar). */
    private long builtSignature = Long.MIN_VALUE;

    private BindBar bindBar;
    private final List<Row> rows = new ArrayList<>();
    private final List<List<RowWidget>> rowWidgets = new ArrayList<>();
    private final List<HoverTip> hoverTips = new ArrayList<>();

    public TechniquesScreen() {
        super(Component.translatable(ZenkaiTab.TECHNIQUES.titleKey()));
    }

    @Override
    protected ZenkaiTab currentTab() { return ZenkaiTab.TECHNIQUES; }

    // ── Geometría derivada ───────────────────────────────────────────────────

    /**
     * Borde derecho del CONTENIDO. Deja libre el canalón de la barra de scroll, que se reserva
     * SIEMPRE aunque no haya scroll para que la fila no se encoja al pasar de 5 técnicas.
     * Muestreando los píxeles de common_screen.png, el beige del panel va de x=12 a x=243 y de
     * ahí en adelante empieza el marco naranja. La barra heredada de las pantallas viejas se
     * dibujaba en BG_W-10 = 246, o sea ENCIMA del marco — no se notaba porque ninguna de
     * aquellas listas llegaba a scrollear en la práctica, y aquí sí (12 técnicas de ki y 5
     * filas visibles). Con el contenido acabando en 238 la barra cabe entera sobre beige.
     */
    private int rightEdge()  { return frameR() - SCROLLBAR_W - 2; }
    /** Borde izquierdo de las reglas y de la placa de la barra: el mismo que usa drawHeader. */
    private int contentLeft()  { return frameL(); }
    /**
     * Cajas SIMÉTRICAS de las placas y la regla (cabecera, barra de casillas, regla bajo el selector, botón de
     * orden): el beige va de 12 a 243 (se mide: 4 px de aire a cada lado = 16..239, borde derecho exclusivo en
     * 240). El contenido de la lista (14..238) lleva el canalón del scroll a la derecha y por eso queda 3 px
     * más a la izquierda del centro: las placas NO deben heredarlo (se leía como márgenes desiguales).
     */
    private int frameL() { return panelLeft + 16; }
    private int frameR() { return panelLeft + 240; }
    /** Las nueve casillas centradas en el ANCHO DEL CONTENIDO (reglas y lista), no en el panel: el
     *  canalón del scroll deja el contenido 2 px a la izquierda del centro del panel. */
    private int barLeft()      { return (frameL() + frameR() - BindBar.WIDTH) / 2; }
    /** Esquina del "+" de nueva técnica: centrado y pegado al último píxel de beige. */
    private int xPlus()      { return panelLeft + (BG_W - (PLUS + PLUS_GAP + PLUS)) / 2; }
    /** Pegar técnica (P8.4), a la derecha del "+". */
    private int xPaste()     { return xPlus() + PLUS + PLUS_GAP; }
    /** Con la lista de ki vacía el "+" sube bajo el mensaje, que es donde se mira; con técnicas vuelve al pie. */
    private int yPlus() {
        return category == Category.KI && rows.isEmpty()
                ? listTop() + viewHeight() / 2 + 10
                : panelTop + PANEL_BEIGE_BOTTOM - PLUS;
    }
    /** X de la barra de scroll: pegada al borde del contenido, sobre el beige. */
    private int scrollbarX() { return frameR() - SCROLLBAR_W; }
    /** +2 de aire entre la regla y el nombre de la primera fila. NO toca
     *  listHeight/visibleRows: siguen siendo 5 filas exactas; solo la lista baja 2 px. */
    private static final int LIST_PAD = 2;
    private int listTop()    { return panelTop + LIST_Y_OFF + LIST_PAD; }
    private int listHeight() { return BG_H - LIST_Y_OFF - LIST_BOTTOM; }
    private int visibleRows(){ return Math.max(1, listHeight() / ROW_H); }
    private int viewHeight() { return visibleRows() * ROW_H; }
    private int rowTop(int i){ return listTop() + (i - scrollBar.value()) * ROW_H; }
    /** Y del aviso de asignación, lo único que queda en la banda de pie. Pegado a la lista y
     *  no centrado en la banda: los 9 px útiles no dan para centrar 8 px de texto sin que los
     *  trazos de abajo (la 'p' de "press") se coman el marco. */
    private int footerY()    { return listTop() - LIST_PAD + viewHeight() + 1; }
    private boolean onScreen(int i) { int r = i - scrollBar.value(); return r >= 0 && r < visibleRows(); }

    /**
     * Canalón de las flechas verticales. Solo ki lo usa, así que las demás categorías empiezan
     * más a la izquierda y su sub-línea gana esos píxeles.
     * El canalón arranca en panelLeft+15 y no en +6: el marco de common_screen.png ocupa los
     * primeros 14 px del panel, así que a +6 las flechas se dibujaban ENCIMA del borde naranja,
     * fuera de la zona de contenido. 14 es la misma sangría que ya usan la regla de la cabecera
     * y rightEdge() por el otro lado (256-242).
     */
    private static final int CONTENT_INSET = 16; // = frameL: flechas y barra de scroll caen DENTRO de las placas, mismo margen a los dos lados
    private int gutter()  { return category == Category.KI ? ARROW + 3 : 0; }
    private int xArrows() { return panelLeft + CONTENT_INSET; }
    private int xIcon()   { return panelLeft + CONTENT_INSET + 1 + gutter(); }
    private int xText()   { return xIcon() + ICON + 4; }

    private int xTrash()    { return rightEdge() - TRASH; }
    private int xUnassign() { return xTrash() - BTN_GAP - ICON_BTN; }
    private int xEdit()     { return xUnassign() - BTN_GAP - ICON_BTN; }
    /**
     * Borde derecho del botón de acción: se detiene antes del cluster de iconos ENTERO, no
     * solo de la papelera.
     * Terminaba en xTrash()-BTN_GAP, o sea justo encima del lápiz y del aspa, y los tres
     * quedaban apilados en la misma columna de 30 px — se leía como un amasijo aunque las
     * cajas de clic no se tocaran. Retrasándolo hasta xEdit() los iconos se quedan con una
     * columna limpia y sin nada encima. El precio es ancho de NOMBRE, que se compensa con el
     * tooltip de la fila: ahí va el nombre completo sin recortar.
     */
    private int xActionRight() { return xEdit() - BTN_GAP; }

    // ── Construcción ─────────────────────────────────────────────────────────

    @Override
    protected void initContent() {
        rows.clear();
        rowWidgets.clear();
        hoverTips.clear();
        if (att == null) return;

        buildRows();
        builtSignature = signature();
        scrollBar.setBounds(scrollbarX(), listTop(), viewHeight());
        scrollBar.setRange(rows.size(), visibleRows());

        bindBar = BindBar.create(
                barLeft(), panelTop + BAR_Y_OFF,
                att,
                () -> armedKi >= 0 || armedPhys != null,
                this::onPositionClicked,
                this::addRenderableWidget);

        buildCategorySelector();

        for (int i = 0; i < rows.size(); i++) {
            List<RowWidget> bucket = new ArrayList<>();
            rowWidgets.add(bucket);
            buildRow(bucket, i, rows.get(i));
        }

        // "Nueva técnica" como icono y no como botón ancho: el botón de PanelButton lleva su
        // propio marco naranja, el MISMO anillo que ya enmarca el panel, y dentro del panel se
        // lee como un segundo contorno compitiendo con el primero (mismo motivo por el que
        // PartyScreen pasó sus acciones a iconos, Guía: gui/gui.md). Además liberó los 12 px que
        // hacían que ki enseñara una fila menos que las otras categorías.
        if (category == Category.KI
                && att.techniques().customSlotCount() < ServerConfig.techniqueMaxSlots()) {
            PlusIconButton add = new PlusIconButton(xPlus(), yPlus(),
                    () -> mc.setScreen(new TechniqueEditScreen(-1)));
            add.setTooltip(Tooltip.create(
                    Component.translatable("screen.zenkai.technique.create")));
            addRenderableWidget(add);
            TextOnlyButton paste = new TextOnlyButton(xPaste(), yPlus(), PLUS, PLUS, Component.empty(),
                    TEX_PASTE, TEX_PASTE_HL, this::pasteTechnique);
            paste.setTooltip(Tooltip.create(Component.translatable("gui.zenkai.technique.share.paste")));
            addRenderableWidget(paste);
        }
    }

    private void buildRows() {
        PlayerTechniques tech = att.techniques();
        switch (category) {
            case KI -> {
                List<KiTechnique> slots = tech.slots();
                for (int i = 0; i < slots.size(); i++) {
                    // Las instancias de TÉCNICA FIRMA no salen aquí: su sitio es la categoría
                    // Maestro y se quedan ahí también después de aprenderlas. Antes aparecían
                    // en las DOS listas (la de maestro las lista por tipo, esta por instancia)
                    // y la misma técnica se leía como dos cosas distintas — encima se "movía"
                    // de pestaña justo al desbloquearla, que es cuando el jugador la está
                    // buscando donde la vio. Siguen contando para el límite de instancias
                    // (el contador "Ki n/max" es del presupuesto, no de esta lista).
                    if (!slots.get(i).type().master().isEmpty()) continue;
                    rows.add(new Row.Ki(i, slots.get(i)));
                }
            }
            case PHYSICAL -> {
                for (PhysicalTechnique t : PhysicalTechnique.values()) {
                    // Una técnica INNATA de otra raza ni se enseña (TechniqueDef.innateRace).
                    // Las de maestro (espada de Tori-Bot incluidas) viven en SU categoría y las
                    // especiales en la suya: antes salían también aquí y la misma técnica se
                    // leía en dos listas.
                    if (t.enabled() && InnateTechniques.availableTo(t, att.getRace())
                            && t.master().isEmpty() && !t.special()) rows.add(new Row.Phys(t, false));
                }
            }
            case SPECIAL -> {
                for (PhysicalTechnique t : PhysicalTechnique.values()) {
                    if (t.enabled() && InnateTechniques.availableTo(t, att.getRace()) && t.special()
                            && (com.hmc.zenkai.feature.skilltree.SkillTreeData.forTechnique(t.id()) == null || tech.isUnlocked(t))) {
                        rows.add(new Row.Phys(t, false));
                    }
                }
            }
            case MASTER -> {
                // Solo lo que el jugador YA TIENE: olvidar una técnica de maestro la hace
                // desaparecer de aquí y solo el maestro puede volver a enseñarla (antes la
                // papelera solo borraba la instancia y [ Create ] la recuperaba gratis).
                for (KiTechniqueType t : KiTechniqueType.values()) {
                    int idx = instanceIndexOf(t);
                    if (!t.master().isEmpty() && tech.isUnlocked(t) && idx >= 0) rows.add(new Row.MasterKi(t, idx));
                }
                for (PhysicalTechnique t : PhysicalTechnique.values()) {
                    if (!t.master().isEmpty() && !t.special() && tech.isUnlocked(t)
                            && InnateTechniques.availableTo(t, att.getRace())) rows.add(new Row.Phys(t, true));
                }
            }
            case MASTERY -> {
                // Solo lo que el jugador YA TIENE, en orden de desbloqueo (mismo criterio que
                // la vieja MasteryScreen: un registro de progreso, no un catálogo).
                if (com.hmc.zenkai.feature.skills.SkillEffects.level(mc.player, "kaioken") > 0) {
                    rows.add(new Row.Mastery(null, null));
                }
                for (KiTechniqueType t : tech.unlockedTypesOrdered()) {
                    if (t.enabled()) rows.add(new Row.Mastery(t, null));
                }
                for (PhysicalTechnique t : tech.unlockedPhysicalOrdered()) {
                    // Una innata de otra raza (absorción sin ser Majin) no se puede aprender: no
                    // tiene sentido enseñar su maestría.
                    if (t.enabled() && InnateTechniques.availableTo(t, att.getRace())) rows.add(new Row.Mastery(null, t));
                }
            }
        }
        sortRows(tech);
    }

    /** Ordena {@link #rows} según el orden de la categoría. Alfabético por el nombre TRADUCIDO (con
     *  Collator: la Á y la A van juntas); maestría, de mayor a menor; reciente, lo último
     *  desbloqueado/creado primero y lo bloqueado al final. Los empates caen al nombre. */
    private void sortRows(PlayerTechniques tech) {
        java.text.Collator coll = java.text.Collator.getInstance();
        Comparator<Row> byName = (a, b) -> coll.compare(rowName(a), rowName(b));
        switch (sort()) {
            case ALPHA -> rows.sort(byName);
            case MASTERY -> rows.sort(Comparator.<Row>comparingDouble(r -> -rowMastery(r)).thenComparing(byName));
            case RECENT -> rows.sort(Comparator.<Row>comparingInt(r -> -rowRecency(r, tech)).thenComparing(byName));
        }
    }

    private String rowName(Row r) {
        return switch (r) {
            case Row.Ki k -> k.tech().displayName().getString();
            case Row.MasterKi m -> Component.translatable(m.type().nameKey()).getString();
            case Row.Phys p -> Component.translatable(p.tech().nameKey()).getString();
            case Row.Mastery m -> m.ki() != null ? Component.translatable(m.ki().nameKey()).getString()
                    : m.phys() != null ? Component.translatable(m.phys().nameKey()).getString()
                    : Component.translatable("screen.zenkai.mastery.kaioken_row").getString();
        };
    }

    private float rowMastery(Row r) {
        return switch (r) {
            case Row.Ki k -> att.getTechniqueMastery(k.tech().type().name());
            case Row.MasterKi m -> att.getTechniqueMastery(m.type().name());
            case Row.Phys p -> att.getTechniqueMastery(p.tech().name());
            case Row.Mastery m -> m.ki() != null ? att.getTechniqueMastery(m.ki().name())
                    : m.phys() != null ? att.getTechniqueMastery(m.phys().name())
                    : mc.player.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).getKaiokenMastery();
        };
    }

    /** Mayor = más reciente; -1 = bloqueada (sin fecha). La instancia de ki va por su posición en la
     *  lista, que crece con cada una nueva. */
    private int rowRecency(Row r, PlayerTechniques tech) {
        return switch (r) {
            case Row.Ki k -> k.index();
            case Row.MasterKi m -> indexIn(tech.unlockedTypesOrdered(), m.type());
            case Row.Phys p -> indexIn(tech.unlockedPhysicalOrdered(), p.tech());
            case Row.Mastery m -> m.ki() != null ? indexIn(tech.unlockedTypesOrdered(), m.ki())
                    : m.phys() != null ? indexIn(tech.unlockedPhysicalOrdered(), m.phys()) : 0;
        };
    }

    private static <T> int indexIn(java.util.Collection<T> ordered, T item) {
        int i = 0;
        for (T t : ordered) {
            if (t == item) return i;
            i++;
        }
        return -1;
    }

    /** Primera instancia creada de ese tipo, o -1. Una técnica firma se crea sola al
     *  aprenderla (TechniquePacket.handleUnlock), así que normalmente existe. */
    private int instanceIndexOf(KiTechniqueType type) {
        List<KiTechnique> slots = att.techniques().slots();
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).type() == type) return i;
        }
        return -1;
    }

    private void buildCategorySelector() {
        int cx = catCx();
        int y = panelTop + CAT_Y_OFF;
        addRenderableWidget(new ArrowIconButton(cx - CAT_HALF - ARROW, y + (CAT_H - ARROW) / 2,
                ArrowIconButton.Dir.LEFT, () -> cycleCategory(-1)));
        // El centro también cicla al pulsarlo, igual que TechniqueEditScreen.cyclerRow: el
        // icono y la etiqueta se pintan en render() dentro de esta caja invisible.
        addRenderableWidget(new TextOnlyButton(cx - CAT_HALF + 2, y, CAT_HALF * 2 - 4, CAT_H,
                Component.empty(), () -> cycleCategory(1)));
        addRenderableWidget(new ArrowIconButton(cx + CAT_HALF, y + (CAT_H - ARROW) / 2,
                ArrowIconButton.Dir.RIGHT, () -> cycleCategory(1)));
        // Orden de la lista: botón de icono (20 px, celda de icons.png) al final de la fila del selector;
        // el tooltip dice el orden actual y la pulsación pasa al siguiente.
        AtlasIconButton sortBtn = new AtlasIconButton(frameR() - SORT_ICON + 2, y, // +2: la celda de 20 px lleva ~2 px transparentes a cada lado; así el círculo visible llega al borde de las placas
                
                SORT_U, SORT_V, this::cycleSort);
        sortBtn.setTooltip(Tooltip.create(sortChipText()));
        addRenderableWidget(sortBtn);
    }

    /** Y de la regla bajo el selector (la lista empieza 2 px más abajo). */
    // +2 de aire sobre el chip de orden: pegado al selector de categoría se leía como un solapamiento (2026-10-29).
    private int sepY() { return panelTop + CAT_Y_OFF + CAT_H + 3; }

    /** Centro del selector de categoría: el del hueco entre el borde izquierdo y el círculo de orden, así las
     *  flechas quedan a la MISMA distancia del borde y del círculo (antes estaba centrado en el panel y el
     *  círculo solo cargaba el lado derecho). */
    private int catCx() { return (frameL() + frameR() - SORT_ICON) / 2; }

    private Component sortChipText() {
        return Component.translatable("screen.zenkai.techniques.sort.chip", Component.translatable(sort().fullKey));
    }

    /** Celda del icono de orden en icons.png (tools/gen_sort_icon.py); siempre a 20 px. */
    private static final int SORT_U = 20, SORT_V = 180, SORT_ICON = 20;

    private void cycleSort() {
        Sort[] all = Sort.values();
        SORTS.put(category, all[(sort().ordinal() + 1) % all.length]);
        scrollBar.setValue(0);
        rebuildWidgets();
    }

    private void cycleCategory(int dir) {
        Category[] all = Category.values();
        category = all[Math.floorMod(category.ordinal() + dir, all.length)];
        clearArmed();
        scrollBar.setValue(0);
        rebuildWidgets();
    }

    private void clearArmed() {
        armedKi = -1;
        armedPhys = null;
    }

    // ── Filas ────────────────────────────────────────────────────────────────

    private void buildRow(List<RowWidget> bucket, int index, Row row) {
        PlayerTechniques tech = att.techniques();

        if (row instanceof Row.Ki(int slot, KiTechnique ignored)) {
            addRow(bucket, actionButton(assignLabel(armedKi == slot), () -> toggleKi(slot)),
                    DY_ACTION, true);

            VArrowButton up = new VArrowButton(xArrows(), 0, VArrowButton.Dir.UP,
                    () -> moveKi(index, slot, -1));
            up.setTooltip(Tooltip.create(
                    Component.translatable("screen.zenkai.technique.reorder_up")));
            VArrowButton down = new VArrowButton(xArrows(), 0, VArrowButton.Dir.DOWN,
                    () -> moveKi(index, slot, 1));
            down.setTooltip(Tooltip.create(
                    Component.translatable("screen.zenkai.technique.reorder_down")));
            // Las flechas mueven la técnica en la lista REAL; solo se corresponden con lo que se ve
            // en «reciente» (ver moveKi), en los otros órdenes subir/bajar no significaría nada.
            boolean arrows = sort() == Sort.RECENT;
            addRow(bucket, up, DY_UP, arrows && index > 0);
            addRow(bucket, down, DY_DOWN, arrows && index < rows.size() - 1);

            buildKiIcons(bucket, slot, tech, true, null);

        } else if (row instanceof Row.MasterKi(KiTechniqueType type, int slot)) {
            addRow(bucket, actionButton(assignLabel(armedKi == slot), () -> toggleKi(slot)),
                    DY_ACTION, true);
            // Sin lápiz: una técnica firma no se edita (ver buildKiIcons). Y su papelera OLVIDA
            // el tipo entero, no solo la instancia.
            buildKiIcons(bucket, slot, tech, false, type);

        } else if (row instanceof Row.Phys(PhysicalTechnique t, boolean ignored)) {
            if (!tech.isUnlocked(t)) {
                buildUnlockButton(bucket, t);
                return;
            }
            addRow(bucket, actionButton(assignLabel(armedPhys == t), () -> togglePhys(t)),
                    DY_ACTION, true);
            if (tech.positionOf(t) >= 0) {
                addRow(bucket, iconButton(xUnassign(), TEX_X, TEX_X_HL, ICON_BTN,
                        "screen.zenkai.technique.unassign", () -> unbindPhys(t)), DY_MID, true);
            }
            // Olvidar una física DEVUELVE el TP (PhysicalTechniquePacket.forget), a diferencia
            // de borrar una instancia de ki, que solo la destruye: el tipo de ki ya se pagó
            // aparte y no se pierde al borrar una de sus instancias.
            addRow(bucket, trashButton(
                    Component.translatable("screen.zenkai.physical.forget", t.tpCost()),
                    Component.translatable("screen.zenkai.physical.forget_confirm"),
                    () -> forgetPhys(t)), DY_TRASH, true);
        }
    }

    /**
     * Aspa y papelera de una instancia de ki, más el lápiz si es EDITABLE.
     * Una técnica firma no lo es: la enseña un maestro entera y por eso el jugador no la
     * fabrica ni la retoca — solo la desbloquea y la equipa. El lápiz simplemente no se
     * construye en esa fila (el servidor lo respalda: TechniquePacket.handleSave rechaza
     * editar una instancia de un tipo con maestro, así que un cliente modificado tampoco
     * puede). La papelera SÍ se queda en las dos: borrar la instancia no cambia la técnica,
     * solo libera uno de los huecos de la lista de ki, y la categoría de maestro ofrece
     * recrearla gratis con [ Create ].
     * El hueco que deja el lápiz no se recupera a propósito: xUnassign()/xTrash() son columnas
     * FIJAS y moverlas solo en estas filas rompería la alineación del cluster entre filas
     * vecinas — que es justo el defecto que este layout ya arregló una vez.
     */
    private void buildKiIcons(List<RowWidget> bucket, int slot, PlayerTechniques tech,
                              boolean editable, @Nullable KiTechniqueType forgetType) {
        if (editable) {
            addRow(bucket, iconButton(xEdit(), TEX_PENCIL, TEX_PENCIL_HL, ICON_BTN,
                    "screen.zenkai.technique.edit",
                    () -> mc.setScreen(new TechniqueEditScreen(slot))), DY_MID, true);
        }

        if (tech.positionOf(slot) >= 0) {
            addRow(bucket, iconButton(xUnassign(), TEX_X, TEX_X_HL, ICON_BTN,
                    "screen.zenkai.technique.unassign", () -> unbindKi(slot)), DY_MID, true);
        }
        if (forgetType != null) {
            // Técnica de maestro: la papelera es OLVIDAR (reembolso, y desaparece hasta que el maestro
            // la enseñe otra vez). Borrar solo la instancia dejaba el tipo desbloqueado y [ Create ]
            // la devolvía gratis.
            addRow(bucket, trashButton(
                    Component.translatable("screen.zenkai.physical.forget", forgetType.tpCost()),
                    Component.translatable("screen.zenkai.physical.forget_confirm"),
                    () -> forgetKi(forgetType)), DY_TRASH, true);
            return;
        }
        addRow(bucket, trashButton("screen.zenkai.technique.delete",
                "screen.zenkai.technique.delete_confirm", () -> deleteKi(slot)), DY_TRASH, true);
    }

    /**
     * Botón de desbloqueo de una física. Heredado del que tenía la antigua PhysicalScreen,
     * incluida su razón de ser: una técnica firma (master() no vacío) se compra DELANTE del
     * maestro (MasterScreen manda el masterId que el servidor exige), así que aquí queda
     * siempre apagada — sin este chequeo se veía clickeable y fallaba en silencio.
     */
    private void buildUnlockButton(List<RowWidget> bucket, PhysicalTechnique t) {
        boolean afford = t.master().isEmpty()
                && att.getTP() >= t.tpCost() && MindBudget.canUnlock(att, t);
        addUnlockButton(bucket, afford,
                () -> PacketDistributor.sendToServer(PhysicalTechniquePacket.unlock(t)),
                () -> unlockTip(Component.translatable(t.nameKey()), t.master(),
                        t.tpCost(), t.mindReq(), MindBudget.costOf(t)));
    }

    private void addUnlockButton(List<RowWidget> bucket, boolean afford, Runnable onClick,
                                 Supplier<List<Component>> tip) {
        TextOnlyButton unlock = actionButton(
                Component.translatable("screen.zenkai.physical.unlock_action"), onClick)
                .textColors(
                        // El color ES la respuesta rápida; el tooltip, la detallada.
                        afford ? ZenkaiPalette.TP_ON_PANEL : ZenkaiPalette.MUTED_ON_PANEL,
                        afford ? ZenkaiPalette.VALUE_ON_PANEL : ZenkaiPalette.MUTED_ON_PANEL,
                        ZenkaiPalette.MUTED_ON_PANEL);
        unlock.active = afford;
        addRow(bucket, unlock, DY_ACTION, afford);
        hoverTips.add(new HoverTip(unlock, tip));
    }

    /**
     * Requisitos de una técnica bloqueada. Toma los números sueltos en vez del enum porque
     * KiTechniqueType y PhysicalTechnique no comparten ninguna interfaz común pese a exponer
     * los mismos accesores (tpCost/mindReq/master): un tipo común solo para esto obligaría a
     * tocar los dos enums del datapack por una línea de tooltip.
     * Solo enumera lo que FALTA: leer "necesitas 6 MND" teniendo 10 es ruido que compite con
     * el dato que importa.
     */
    private List<Component> unlockTip(Component name, String master, int tpCost, int mindReq,
                                      int mindCost) {
        List<Component> lines = new ArrayList<>();
        lines.add(name);
        lines.add((mindReq > 0
                ? Component.translatable("screen.zenkai.physical.unlock_mnd", tpCost, mindReq)
                : Component.translatable("screen.zenkai.physical.unlock", tpCost))
                .withStyle(ChatFormatting.GRAY));

        if (!master.isEmpty()) {
            // El bloqueo real es "ve a hablar con tu maestro", no TP/MND — enseñar un déficit
            // de fondos aquí sería engañoso: puede sobrarle de sobra y seguir sin poder.
            lines.add(Component.translatable("screen.zenkai.technique.masterOnly",
                    com.hmc.zenkai.feature.technique.TechniqueDef.masterNames(master))
                    .withStyle(ChatFormatting.RED));
            return lines;
        }
        if (att.getTP() < tpCost) {
            lines.add(Component.translatable("screen.zenkai.physical.need_tp",
                    tpCost - att.getTP()).withStyle(ChatFormatting.RED));
        }
        if (MindBudget.free(att) < mindCost) {
            lines.add(Component.translatable("screen.zenkai.physical.need_mnd",
                    mindCost - MindBudget.free(att)).withStyle(ChatFormatting.RED));
        }
        return lines;
    }

    private Component assignLabel(boolean armed) {
        return Component.translatable(armed
                ? "screen.zenkai.technique.assigning" : "screen.zenkai.technique.assign");
    }

    /**
     * Botón de acción anclado a la DERECHA y del ancho de su propio texto: con un ancho fijo
     * el texto quedaba centrado en una caja invisible mucho mayor y se leía descolgado del
     * borde. Se suma lo que añade asAction() (corchetes + negrita) o el texto se saldría de la
     * zona clicable.
     * El hover NO usa .onPanel(): esa variante lo pinta en DENIED_ON_PANEL (granate), que en la
     * tabla de ZenkaiPalette significa "no puedes pagarlo" — un rol equivocado para Assign o
     * Edit. Aquí el hover es oro quemado, el color de "valor destacado".
     */
    private TextOnlyButton actionButton(Component label, Runnable onClick) {
        int w = this.font.width(Component.literal("[ ").append(label).append(" ]")) + 2 + BTN_PAD;
        return new TextOnlyButton(xActionRight() - w, 0, w, ACTION_H, label, onClick)
                .textColors(ZenkaiPalette.LABEL_ON_PANEL, ZenkaiPalette.VALUE_ON_PANEL,
                        ZenkaiPalette.MUTED_ON_PANEL)
                .noShadow().asAction();
    }

    /** Icono de acción no destructiva (lápiz o aspa). El aspa es la del mod, no el glifo
     *  Unicode: ese dependía de la fuente instalada y a GUI Scale bajo salía de otro tamaño
     *  que el resto de iconos. */
    /**
     * Pegar técnica (P8.4): lee el portapapeles, decodifica el código ZK1: y abre el editor RELLENO en modo crear. Nada
     * llega al servidor hasta Guardar (que valida como siempre); un código malo o de otra versión solo saca su aviso.
     */
    private void pasteTechnique() {
        try {
            KiTechnique draft = com.hmc.zenkai.feature.technique.TechniqueShareCode.decode(mc.keyboardHandler.getClipboard());
            mc.setScreen(new TechniqueEditScreen(draft));
        } catch (com.hmc.zenkai.feature.technique.TechniqueShareCode.InvalidCode e) {
            com.hmc.zenkai.client.overlay.ZenkaiNotice.show(e.component());
        }
    }

    private TextOnlyButton iconButton(int x, ResourceLocation tex, ResourceLocation hl,
                                      int size, String tooltipKey, Runnable onClick) {
        TextOnlyButton b = new TextOnlyButton(x, 0, size, size, Component.empty(), tex, hl, onClick);
        b.setTooltip(Tooltip.create(Component.translatable(tooltipKey)));
        return b;
    }

    private ConfirmIconButton trashButton(String idleKey, String confirmKey, Runnable onConfirm) {
        return trashButton(Component.translatable(idleKey), Component.translatable(confirmKey),
                onConfirm);
    }

    private ConfirmIconButton trashButton(Component idle, Component confirm, Runnable onConfirm) {
        return new ConfirmIconButton(xTrash(), 0, TRASH, TEX_TRASH, TEX_TRASH_HL,
                idle, confirm, onConfirm);
    }

    private void addRow(List<RowWidget> bucket, AbstractWidget w, int dy, boolean enabled) {
        bucket.add(new RowWidget(w, dy, enabled));
        addRenderableWidget(w);
    }

    // ── Acciones ─────────────────────────────────────────────────────────────

    private void toggleKi(int slot) {
        armedPhys = null;
        armedKi = (armedKi == slot) ? -1 : slot;
        rebuildWidgets();
    }

    private void togglePhys(PhysicalTechnique t) {
        armedKi = -1;
        armedPhys = (armedPhys == t) ? null : t;
        rebuildWidgets();
    }

    private void unbindKi(int slot) {
        att.techniques().bind(-1, slot);                                 // optimista
        PacketDistributor.sendToServer(TechniquePacket.bind(slot, -1));
        rebuildWidgets();
    }

    private void unbindPhys(PhysicalTechnique t) {
        att.techniques().bindPhysical(-1, t);                            // optimista
        PacketDistributor.sendToServer(PhysicalTechniquePacket.bind(t, -1));
        rebuildWidgets();
    }

    private void deleteKi(int slot) {
        att.techniques().removeSlot(slot);                               // optimista
        PacketDistributor.sendToServer(TechniquePacket.delete(slot));
        clearArmed();
        rebuildWidgets();
    }

    private void forgetPhys(PhysicalTechnique t) {
        // Sin optimista: el reembolso de TP lo calcula el servidor, y adelantarlo aquí dejaría
        // la cabecera enseñando un número que aún no es cierto si el paquete se rechaza. El
        // sync de vuelta cambia la huella y tick() reconstruye solo.
        PacketDistributor.sendToServer(PhysicalTechniquePacket.forget(t));
        if (armedPhys == t) armedPhys = null;
    }

    private void forgetKi(KiTechniqueType type) {
        // Sin optimista, igual que forgetPhys: el reembolso lo calcula el servidor y el sync de vuelta
        // reconstruye la lista (la fila desaparece sola).
        clearArmed();
        PacketDistributor.sendToServer(TechniquePacket.forget(type));
    }

    /**
     * Mueve una técnica ki dentro de la lista. La asignación viaja CON ella (swapSlots
     * reescribe los bindings), así que subir una técnica no le cambia la tecla.
     */
    private void moveKi(int rowIndex, int slot, int dir) {
        // La lista va en «reciente» (la creada última, arriba), o sea AL REVÉS que los slots: subir en
        // pantalla es ir al slot siguiente. Las flechas solo están activas en ese orden.
        int dest = neighbourKiSlot(slot, -dir);
        if (dest < 0) return;
        if (!att.techniques().swapSlots(slot, dest)) return;             // optimista
        PacketDistributor.sendToServer(TechniquePacket.move(slot, dest - slot));
        if (armedKi == slot) armedKi = dest;
        else if (armedKi == dest) armedKi = slot;
        // Que el destino no se vaya fuera de la ventana visible: si el jugador empuja una fila
        // contra el borde del scroll, la lista lo acompaña en vez de perderla de vista.
        // Se razona en FILAS y no en slots: desde que las técnicas firma no se listan aquí,
        // el índice de slot y el de fila dejaron de ser el mismo número.
        int destRow = rowIndex + dir;
        int first = scrollBar.value();
        if (destRow < first) scrollBar.setValue(destRow);
        else if (destRow >= first + visibleRows()) scrollBar.setValue(destRow - visibleRows() + 1);
        rebuildWidgets();
    }

    /**
     * Slot con el que intercambiar al pulsar una flecha: el siguiente en esa dirección que SE
     * VEA en esta lista. Puede estar a más de una posición si en medio hay una instancia de
     * técnica firma (no listada aquí, ver buildRows) — saltar por encima de ella es lo que
     * evita que la flecha parezca rota: intercambiar con algo invisible no mueve nada en
     * pantalla y no hay forma de saber por qué. -1 si no hay ninguno (la fila ya es el
     * extremo, y su flecha va apagada de todas formas).
     */
    private int neighbourKiSlot(int slot, int dir) {
        List<KiTechnique> slots = att.techniques().slots();
        for (int i = slot + dir; i >= 0 && i < slots.size(); i += dir) {
            if (slots.get(i).type().master().isEmpty()) return i;
        }
        return -1;
    }

    /** Clic en una casilla: asigna lo armado, o desasigna al ocupante si no hay nada armado. */
    private void onPositionClicked(int pos) {
        if (att == null) return;
        PlayerTechniques tech = att.techniques();
        if (armedKi >= 0) {
            tech.bind(pos, armedKi);                                     // optimista
            PacketDistributor.sendToServer(TechniquePacket.bind(armedKi, pos));
            armedKi = -1;
            rebuildWidgets();
            return;
        }
        if (armedPhys != null) {
            tech.bindPhysical(pos, armedPhys);                           // optimista
            PacketDistributor.sendToServer(PhysicalTechniquePacket.bind(armedPhys, pos));
            armedPhys = null;
            rebuildWidgets();
            return;
        }
        PhysicalTechnique occPhys = tech.physicalBinding(pos);
        if (occPhys != null) { unbindPhys(occPhys); return; }
        int occKi = tech.binding(pos);
        if (occKi >= 0) unbindKi(occKi);
        // Casilla vacía y nada armado: NO se reconstruye. Hacerlo siempre reseteaba el foco y
        // el hover en cada clic en vacío.
    }

    // ── Ciclo de vida ────────────────────────────────────────────────────────

    /** Lo que obliga a reconstruir: cuántas técnicas hay, cuántas desbloqueadas, y el TP/MND
     *  (deciden qué botón de desbloqueo puede pulsarse y con qué color se pinta). */
    private long signature() {
        if (att == null) return Long.MIN_VALUE;
        PlayerTechniques tech = att.techniques();
        long s = tech.slotCount();
        s = s * 31 + tech.unlockedTypesOrdered().size();
        s = s * 31 + tech.unlockedPhysicalOrdered().size();
        s = s * 31 + att.getTP();
        s = s * 31 + MindBudget.free(att);
        // Las asignaciones también: se desasigna desde la barra de arriba y la fila (su aspa) tiene
        // que enterarse, o se queda un botón de desasignar para algo que ya no lo está.
        for (int pos = 0; pos < PlayerTechniques.BIND_POSITIONS; pos++) {
            PhysicalTechnique ph = tech.physicalBinding(pos);
            s = s * 31 + tech.binding(pos) * 17 + (ph == null ? 0 : ph.ordinal() + 1);
        }
        return s;
    }

    @Override
    public void tick() {
        super.tick();
        if (att != null && signature() != builtSignature) this.rebuildWidgets();
    }

    // ── Ratón: el BindBar mira primero ───────────────────────────────────────
    // Tiene que interceptar ANTES que super porque distinguir un clic de un arrastre exige
    // esperar al mouseReleased, y AbstractWidget dispara su acción ya en el mouseClicked.

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (scrollBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (bindBar != null && bindBar.mouseClicked(att, mouseX, mouseY, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (scrollBar.mouseDragged(mouseX, mouseY, button)) return true;
        if (bindBar != null && bindBar.mouseDragged(att, mouseX, mouseY)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        // true = era un arrastre y ya está resuelto. false = era un clic simple, y entonces se
        // deja pasar a super para que la celda ejecute su acción normal.
        if (scrollBar.mouseReleased(button)) return true;
        if (bindBar != null && bindBar.mouseReleased(att, mouseX, mouseY)) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // Un arrastre del BindBar en curso se cancela en el onChange de la barra.
        if (scrollBar.mouseScrolled(scrollY, 1)) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /**
     * Teclas 1-9 mientras hay algo armado. Es el mismo gesto que dispara la técnica en
     * combate, así que asignar con la tecla que la va a lanzar deja la asociación hecha en la
     * cabeza del jugador. Fuera del modo asignación los números no deben hacer nada aquí.
     */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (armedKi >= 0 || armedPhys != null) {
            // 49..57 = teclas 1..9 de la fila superior; 321..329 = las del teclado numérico.
            int pos = (key >= 49 && key <= 57) ? key - 49
                    : (key >= 321 && key <= 329) ? key - 321
                    : -1;
            if (pos >= 0) {
                onPositionClicked(pos);
                return true;
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    // ── Dibujo ───────────────────────────────────────────────────────────────

    /** Coloca los widgets ANTES de super.render(): es super quien los dibuja, y ajustarlos
     *  después los dejaría un frame por detrás del scroll. */
    private void layoutRows() {
        for (int i = 0; i < rowWidgets.size(); i++) {
            boolean vis = onScreen(i);
            int top = rowTop(i);
            for (RowWidget rw : rowWidgets.get(i)) {
                rw.widget().setY(top + ROW_PAD + rw.dy());
                rw.widget().visible = vis;
                rw.widget().active = vis && rw.enabled();
            }
        }
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (att != null) layoutRows();

        super.render(g, mouseX, mouseY, partialTick);
        ScreenTitle.drawAbovePanel(g, this.font, this.title, panelLeft + BG_W / 2, panelTop);
        if (att == null) return;

        drawHeader(g, mouseX, mouseY);
        drawCategorySelector(g, mouseX, mouseY);

        if (bindBar != null) {
            bindBar.refreshIcons(att);
            bindBar.renderFrame(g, this.font, null, frameL(), frameR());
            // La placa es OPACA y super.render() ya pintó las casillas: la placa las tapaba, con sus
            // iconos. Se vuelven a pintar encima (y no la placa antes de super, porque super dibuja
            // primero el fondo del panel y la taparía a ella).
            for (var cell : bindBar.cells()) cell.render(g, mouseX, mouseY, partialTick);
        }

        Component hovered = drawRows(g, mouseX, mouseY);
        scrollBar.render(g, mouseX, mouseY);

        if (armedKi >= 0 || armedPhys != null) {
            // Centrado en el ancho ENTERO del contenido, sin esquivar el "+": los dos comparten
            // el centro de la banda a propósito (ver LIST_BOTTOM). Se recorta a ese ancho
            // porque la longitud del aviso depende del idioma.
            int hintRight = rightEdge();
            int hintLeft = panelLeft + CONTENT_INSET;
            PanelText.centeredOnPanel(g, this.font,
                    PanelText.fit(this.font,
                            Component.translatable("screen.zenkai.technique.assign_hint"),
                            hintRight - hintLeft),
                    (hintLeft + hintRight) / 2, footerY(), ZenkaiPalette.TP_ON_PANEL);
        }

        // Los tooltips van FUERA del scissor o se recortarían con la lista.
        if (headerTip != null) com.hmc.zenkai.client.gui.TooltipText.render(g, this.font, Component.literal(headerTip), mouseX, mouseY);
        Component barTip = (bindBar != null) ? bindBar.tooltipAt(att, mouseX, mouseY) : null;
        if (barTip != null) {
            com.hmc.zenkai.client.gui.TooltipText.render(g, this.font, barTip, mouseX, mouseY);
        } else if (!drawHoverTips(g, mouseX, mouseY)) {
            if (rowTooltip != null) g.renderComponentTooltip(this.font, rowTooltip, mouseX, mouseY);
            else if (hovered != null) g.renderTooltip(this.font, hovered, mouseX, mouseY);
        }

        // El icono que viaja con el cursor va el ÚLTIMO: por encima de las celdas, de la lista
        // y de los tooltips.
        if (bindBar != null) bindBar.renderDragGhost(g, mouseX, mouseY);
    }

    /** Glifos de la cabecera: están en hud.png del skill tree (pesa = TP, llama azul = MND,
     *  orbe = Ki; la misma tira que usa tools/gen_skill_tree_art.py). 16 texeles pintados a 8 px. */
    private static final ResourceLocation HUD_GLYPHS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/skill_tree/hud.png");
    private static final int GLYPH_V = 32, GLYPH_TP_V = 48, GLYPH_TP_U = 184, GLYPH_MND_U = 200, GLYPH_KI_U = 232;
    private static final int GLYPH_TEX = 16, GLYPH_PX = 8;
    private static final int CHIP_GAP = 4, CHIP_H = 10, MND_W = 92;

    /**
     * Cabecera en tres placas iguales (la placa de TP/MND del skill tree, NineSlice.plateFrame): glifo,
     * etiqueta tenue y valor. Solo el valor lleva color de recurso, así que la jerarquía la da la
     * posición y no tres tintas sin relación. Ki y físicas comparten las nueve casillas, por eso los
     * tres contadores van siempre, en las tres categorías. MND enseña libre/total: con MIND finito lo
     * que decide una compra es lo que queda, y restar de cabeza es pedirle la cuenta que ya hace el
     * servidor. Las placas son OPACAS y van tras super.render() (no hay widgets debajo).
     */
    private void drawHeader(GuiGraphics g, int mouseX, int mouseY) {
        // MND sin icono y con la etiqueta siempre: pide más sitio ("3159/5000" mide 54 px), así que su placa es la ancha.
        int sideW = (frameR() - frameL() - 2 * CHIP_GAP - MND_W) / 2;
        int y = panelTop + CONTENT_TOP + 1; // alto interior de la placa; el marco queda 2 px por fuera
        int free = MindBudget.free(att), total = MindBudget.total(att);
        headerTip = null;
        drawChip(g, frameL(), y, sideW, GLYPH_TP_U, GLYPH_TP_V, "TP:", compact(att.getTP()),
                ZenkaiPalette.TP_ON_DARK, ZenkaiNumbers.exact(att.getTP()), mouseX, mouseY);
        drawChip(g, frameL() + sideW + CHIP_GAP, y, MND_W, -1, 0, Component.translatable("screen.zenkai.techniques.chip_mnd").getString(),
                compact(free) + "/" + compact(total),
                free < 0 ? ZenkaiPalette.DENIED : ZenkaiPalette.MIND_ON_DARK,
                ZenkaiNumbers.exact(free) + " / " + ZenkaiNumbers.exact(total), mouseX, mouseY);
        drawChip(g, frameR() - sideW, y, sideW, -1, 0, Component.translatable("screen.zenkai.techniques.chip_count").getString(),
                att.techniques().customSlotCount() + "/" + ServerConfig.techniqueMaxSlots(),
                0xFFFFFFFF, Component.translatable("screen.zenkai.techniques.chip_count.desc").getString() + ": "
                        + att.techniques().customSlotCount() + "/" + ServerConfig.techniqueMaxSlots(), mouseX, mouseY);
    }

    /** Convención del mod (ver ZenkaiNumbers): exacto por debajo de 20 000, compacto por encima. */
    private static String compact(long v) {
        return ZenkaiNumbers.screen(v);
    }

    /** Valor exacto de la placa bajo el cursor, si su cifra se enseña compactada. */
    private @Nullable String headerTip;

    /** Una placa: x es su borde exterior; el interior (opaco) mide outerW-4 x CHIP_H. */
    private void drawChip(GuiGraphics g, int x, int y, int outerW, int glyphU, int glyphV, String label, String value,
                          int valueColor, @Nullable String exact, int mouseX, int mouseY) {
        int ix = x + 2, iw = outerW - 4;
        NineSlice.plateFrame(g, ix, y, iw, CHIP_H);
        var pose = g.pose();
        boolean glyph = glyphU >= 0;
        // Cada glifo ocupa su celda de 16 texeles entera, pero el CUERPO visible no empieza en el mismo texel
        // (la gota arranca en 2, el orbe tiene rayos finos hasta 3): se compensa para que los tres queden con el
        // mismo margen respecto a su placa, medido sobre el cuerpo y no sobre la celda.
        float shift = glyphU == GLYPH_MND_U ? -1.0F : glyphU == GLYPH_KI_U ? -1.5F : 0F;
        if (glyph) {
            pose.pushPose();
            pose.translate(ix + 4 + shift, y + 1, 0);
            pose.scale(0.5F, 0.5F, 1F);
            g.blit(HUD_GLYPHS, 0, 0, glyphU, glyphV, GLYPH_TEX, GLYPH_TEX, 256, 128);
            pose.popPose();
        }
        int ty = y + (CHIP_H - 8) / 2 + 1;
        int lx = glyph ? ix + 4 + GLYPH_PX + 3 : ix + 4;
        int vx = ix + iw - 3 - this.font.width(value);
        // Si la cifra entera pisaría el glifo (MND con cuatro cifras a cada lado), se compacta: 3,2K/5K.
        if (vx < lx + this.font.width(label) + 3 && value.contains("/")) {
            String[] parts = value.split("/");
            try {
                value = ZenkaiNumbers.format(Long.parseLong(parts[0])) + "/" + ZenkaiNumbers.format(Long.parseLong(parts[1]));
                vx = ix + iw - 3 - this.font.width(value);
            } catch (NumberFormatException ignored) { }
        }
        g.drawString(this.font, label, lx, ty, valueColor, true);
        g.drawString(this.font, value, vx, ty, valueColor, true);
        if (exact != null && !exact.equals(value) && mouseX >= x && mouseX < x + outerW
                && mouseY >= y - 2 && mouseY < y + CHIP_H + 2) {
            headerTip = exact;
        }
    }

    /**
     * El icono y la etiqueta se pintan a mano dentro de la caja clicable invisible que monta
     * buildCategorySelector (así el grupo entero queda centrado, en vez de centrar solo el
     * texto y dejar el icono colgando a un lado). Como el TextOnlyButton de debajo no dibuja
     * nada, el realce del cursor hay que resolverlo aquí: sin él la caja se pulsa pero no
     * parece pulsable, y las dos flechas de al lado sí se encienden — la incoherencia se lee
     * como "el centro no hace nada".
     */
    private void drawCategorySelector(GuiGraphics g, int mouseX, int mouseY) {
        int cx = catCx();
        int y = panelTop + CAT_Y_OFF;
        Component label = PanelText.fit(this.font, Component.translatable(category.labelKey),
                CAT_HALF * 2 - CAT_ICON - 10);
        int groupW = CAT_ICON + 4 + this.font.width(label);
        int x = cx - groupW / 2;
        boolean hover = mouseX >= cx - CAT_HALF + 2 && mouseX < cx + CAT_HALF - 2
                && mouseY >= y && mouseY < y + CAT_H;
        if (hover) g.setColor(1.15F, 1.15F, 1.15F, 1.0F);
        g.blit(ICONS, x, y, category.u, category.v, CAT_ICON, CAT_ICON, 256, 256);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        PanelText.onPanel(g, this.font, label, x + CAT_ICON + 4, y + (CAT_H - 8) / 2,
                hover ? ZenkaiPalette.VALUE_ON_PANEL : ZenkaiPalette.LABEL_ON_PANEL);
        g.fill(frameL(), sepY(), frameR(), sepY() + 1, ZenkaiPalette.SEPARATOR);
    }

    /**
     * Tooltip de la fila bajo el cursor, resuelto en drawRows y pintado después del scissor.
     * Es una LISTA y no un Component suelto porque las filas de ki y las físicas necesitan
     * varias líneas con estilos distintos (el efecto va con su propio color).
     */
    private @Nullable List<Component> rowTooltip;

    /** Dibuja la lista y devuelve el tooltip simple de la fila señalada, o null. */
    private @Nullable Component drawRows(GuiGraphics g, int mouseX, int mouseY) {
        rowTooltip = null;
        if (rows.isEmpty()) {
            // Icono de la categoría, atenuado, sobre el mensaje: dice DÓNDE estás aunque la lista esté vacía.
            int iconY = listTop() + viewHeight() / 2 - 4 - CAT_ICON - 8;
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            g.setColor(1.0F, 1.0F, 1.0F, 0.4F);
            g.blit(ICONS, panelLeft + (BG_W - CAT_ICON) / 2, iconY, category.u, category.v,
                    CAT_ICON, CAT_ICON, 256, 256);
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            // Se parte en renglones al ancho de las placas: la frase de maestro medía más que el panel y se
            // salía por los dos lados. El bloque sube medio renglón por cada línea extra para seguir centrado.
            Component msg = Component.translatable(switch (category) {
                case KI -> "screen.zenkai.technique.empty";
                case PHYSICAL -> "screen.zenkai.physical.empty";
                case MASTER -> "screen.zenkai.master_techniques.empty";
                case SPECIAL -> "screen.zenkai.special.empty";
                case MASTERY -> "screen.zenkai.mastery.empty";
            });
            List<net.minecraft.network.chat.FormattedText> lines = this.font.getSplitter()
                    .splitLines(msg, frameR() - frameL() - 8, net.minecraft.network.chat.Style.EMPTY);
            int ly = listTop() + viewHeight() / 2 - 4 - (lines.size() - 1) * 5;
            for (net.minecraft.network.chat.FormattedText line : lines) {
                PanelText.centeredOnPanel(g, this.font, Component.literal(line.getString()),
                        panelLeft + BG_W / 2, ly, ZenkaiPalette.BODY_ON_PANEL); // MUTED era casi invisible sobre el beige
                ly += 10;
            }
            return null;
        }

        Component hovered = null;
        g.enableScissor(panelLeft + 4, listTop(), panelLeft + BG_W - 4, listTop() + viewHeight());

        int first = scrollBar.value();
        int last = Math.min(rows.size(), first + visibleRows());
        for (int i = first; i < last; i++) {
            int y = rowTop(i);
            Component tip = drawRow(g, i, rows.get(i), y + ROW_PAD);

            // El tooltip de la fila solo se ofrece sobre la ZONA DE TEXTO, no sobre el cluster
            // de botones: cada botón tiene ya su propio Tooltip, y como este se pinta después
            // de super.render() acabaría encima del suyo, dos tooltips solapados sobre el
            // mismo cursor.
            if (mouseX >= xIcon() && mouseX < xEdit() - BTN_GAP
                    && mouseY >= y && mouseY < y + ROW_H - 2) {
                hovered = tip;
                rowTooltip = rowTooltipFor(rows.get(i));
            }

            // La regla va por DEBAJO del cluster (los iconos ocupan hasta y+ROW_H-2): dibujarla
            // una fila de píxeles más arriba la pintaba encima del borde inferior del lápiz y
            // el aspa, porque esta lista se dibuja DESPUÉS de super.render().
            if (i < last - 1) {
                g.fill(xIcon(), y + ROW_H - 2, rightEdge(), y + ROW_H - 1, ZenkaiPalette.SEPARATOR);
            }
        }
        g.disableScissor();
        return hovered;
    }

    private @Nullable Component drawRow(GuiGraphics g, int index, Row row, int y) {
        PlayerTechniques tech = att.techniques();
        int nameX = xText();
        // Ancho útil de cada renglón: el de arriba lo limita el botón de acción y el de abajo
        // el cluster de iconos, y los dos empiezan más a la derecha en las filas sin flechas.
        int topRight = actionLeft(index) - BTN_GAP;
        int botRight = rowIconsLeft(index) - BTN_GAP;

        if (row instanceof Row.Ki(int slot, KiTechnique t)) {
            if (armedKi == slot) veil(g, y);
            TechniqueIcons.draw(g, xIcon(), y + 5, ICON, t);
            drawNameAndSlot(g, nameX, y, topRight, t.displayName(), tech.positionOf(slot), true);
            PanelText.onPanel(g, this.font,
                    PanelText.fit(this.font, kiRowStats(t), botRight - nameX),
                    nameX, y + DY_ICONS + 1, ZenkaiPalette.BODY_ON_PANEL);
            return null;   // el tooltip de esta fila es compuesto, ver kiRowTooltip
        }

        if (row instanceof Row.MasterKi(KiTechniqueType type, int slot)) {
            boolean unlocked = tech.isUnlocked(type);
            if (slot >= 0 && armedKi == slot) veil(g, y);
            TechniqueIcons.draw(g, xIcon(), y + 5, ICON, type, type.defaultRgb());
            Component name = Component.translatable(type.nameKey());
            PanelText.onPanel(g, this.font, PanelText.fit(this.font, name, topRight - nameX),
                    nameX, y + 4,
                    unlocked ? ZenkaiPalette.OWNED_ON_PANEL : ZenkaiPalette.MUTED_ON_PANEL);
            Component master = com.hmc.zenkai.feature.technique.TechniqueDef.masterNames(type.master());
            // Con instancia ya creada la sub-línea enseña sus NÚMEROS, igual que cualquier otra
            // fila de ki; quién la enseña pasa al tooltip. Sin instancia (bloqueada, o borrada)
            // el dato que falta es justo el maestro, así que ese ocupa la sub-línea.
            KiTechnique inst = slot >= 0 ? tech.slot(slot) : null;
            Component sub = inst != null
                    ? kiRowStats(inst)
                    : Component.translatable(unlocked
                            ? "screen.zenkai.master_techniques.taught_by"
                            : "screen.zenkai.master_techniques.locked", master);
            PanelText.onPanel(g, this.font, PanelText.fit(this.font, sub, botRight - nameX),
                    nameX, y + DY_ICONS + 1,
                    unlocked ? ZenkaiPalette.BODY_ON_PANEL : ZenkaiPalette.DENIED_ON_PANEL);
            return inst != null ? null : name;
        }

        if (row instanceof Row.Mastery m) {
            drawMasteryRow(g, m, y);
            return null;
        }

        if (row instanceof Row.Phys(PhysicalTechnique t, boolean fromMaster)) {
            boolean unlocked = tech.isUnlocked(t);
            if (armedPhys == t) veil(g, y);
            PhysicalIcons.draw(g, xIcon(), y + 5, ICON, t);
            Component name = Component.translatable(t.nameKey());
            PanelText.onPanel(g, this.font, PanelText.fit(this.font, name, topRight - nameX),
                    nameX, y + 4,
                    unlocked ? ZenkaiPalette.OWNED_ON_PANEL : ZenkaiPalette.MUTED_ON_PANEL);

            // La marca [n] va pegada al nombre, no en columna fija: con nombres de ancho
            // distinto quedaba un salto vacío y se leía suelta de lo que anuncia.
            int pos = tech.positionOf(t);
            if (pos >= 0) {
                PanelText.onPanel(g, this.font, Component.literal("[" + (pos + 1) + "]"),
                        nameX + this.font.width(name) + 5, y + 4, ZenkaiPalette.OK_ON_PANEL);
            }

            // En la categoría de maestro la sub-línea dice QUIÉN la enseña: los números se
            // pueden consultar en la categoría Physical y aquí el dato que falta es otro.
            Component sub = fromMaster
                    ? Component.translatable(unlocked
                            ? "screen.zenkai.master_techniques.taught_by"
                            : "screen.zenkai.master_techniques.locked",
                            com.hmc.zenkai.feature.technique.TechniqueDef.masterNames(t.master()))
                    : physRowStats(t);
            PanelText.onPanel(g, this.font, PanelText.fit(this.font, sub, botRight - nameX),
                    nameX, y + DY_ICONS + 1,
                    unlocked ? ZenkaiPalette.BODY_ON_PANEL
                             : (fromMaster ? ZenkaiPalette.DENIED_ON_PANEL
                                           : ZenkaiPalette.MUTED_ON_PANEL));
            return null;   // tooltip compuesto, ver physRowTooltip
        }
        return null;
    }

    /**
     * Fila de la categoría Mastery: icono, nombre y % arriba; detalle (lo que da la maestría
     * ahora) abajo; barra fina al pie. Los factores salen de ServerConfig igual que en la
     * vieja MasteryScreen: la pantalla evalúa las curvas, no las reimplementa.
     */
    private void drawMasteryRow(GuiGraphics g, Row.Mastery row, int y) {
        int x = xIcon();
        Component name;
        float mastery;
        Component detail;
        if (row.ki() != null) {
            TechniqueIcons.draw(g, x, y + 5, ICON, row.ki(), row.ki().defaultRgb());
            name = Component.translatable(row.ki().nameKey());
            mastery = att.getTechniqueMastery(row.ki().name());
            detail = techMasteryDetail(mastery, true);
        } else if (row.phys() != null) {
            PhysicalIcons.draw(g, x, y + 5, ICON, row.phys());
            name = Component.translatable(row.phys().nameKey());
            mastery = att.getTechniqueMastery(row.phys().name());
            detail = techMasteryDetail(mastery, false);
        } else {
            // El icono de la habilidad Kaioken (icons.png, celda 200,0), a 20x20 y sin escalar.
            g.blit(ICONS, x - 1, y + 4, 200, 0, 20, 20, 256, 256);
            var form = mc.player.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get());
            mastery = form.getKaiokenMastery();
            name = Component.translatable("screen.zenkai.mastery.kaioken_row");
            // Una sola fila: la maestría es general; lo que cambia entre escalones es el ritmo
            // de ganancia, no el progreso.
            detail = Component.translatable("screen.zenkai.mastery.kaioken_detail",
                    String.format(Locale.ROOT, "%.0f%%",
                            (1.0 - com.hmc.zenkai.event.tick.KaiokenSystem.masteryFactor(form)) * 100.0));
        }
        boolean maxed = mastery >= 100f;
        String pct = ZenkaiNumbers.screen((double) mastery) + "%";
        int right = rightEdge();
        PanelText.rightOnPanel(g, this.font, Component.literal(pct), right, y + 2,
                maxed ? ZenkaiPalette.MAXED_ON_PANEL : ZenkaiPalette.LABEL_ON_PANEL);
        int nameX = xText();
        PanelText.onPanel(g, this.font,
                PanelText.fit(this.font, name, right - this.font.width(pct) - 6 - nameX),
                nameX, y + 2, ZenkaiPalette.OWNED_ON_PANEL);
        PanelText.onPanel(g, this.font, PanelText.fit(this.font, detail, right - nameX),
                nameX, y + 12, ZenkaiPalette.BODY_ON_PANEL);
        com.hmc.zenkai.client.gui.StatBar.draw(g, nameX, y + 22, right - nameX, 3, mastery, 100.0,
                maxed ? ZenkaiPalette.MAXED_ON_PANEL : ZenkaiPalette.BAR_MASTERY);
    }

    /** «+12% daño  -8% costo  -5% carga»: lo que da la maestría AHORA (al 100 % es el valor de config). */
    private static Component techMasteryDetail(float mastery, boolean ki) {
        double m = mastery / 100.0;
        String damage = ZenkaiNumbers.percent(ServerConfig.masteryTechDamageBonus() * m);
        String cost = ZenkaiNumbers.percent(ServerConfig.masteryTechCostReduction() * m);
        return ki
                ? Component.translatable("screen.zenkai.mastery.tech_detail_ki", damage, cost,
                        ZenkaiNumbers.percent(ServerConfig.masteryTechCastReduction() * m))
                : Component.translatable("screen.zenkai.mastery.tech_detail", damage, cost);
    }

    /** Nombre + la tecla asignada, pegada a él. En columna fija quedaba un salto vacío entre
     *  los dos y el "[1]" se leía suelto, sin relación visual con lo que anuncia. */
    private void drawNameAndSlot(GuiGraphics g, int nameX, int y, int right,
                                 Component name, int pos, boolean owned) {
        Component fitted = PanelText.fit(this.font, name,
                right - nameX - (pos >= 0 ? this.font.width(" [9]") : 0));
        PanelText.onPanel(g, this.font, fitted, nameX, y + 4,
                owned ? ZenkaiPalette.OWNED_ON_PANEL : ZenkaiPalette.MUTED_ON_PANEL);
        if (pos >= 0) {
            PanelText.onPanel(g, this.font, Component.literal(" [" + (pos + 1) + "]"),
                    nameX + this.font.width(fitted), y + 4, ZenkaiPalette.OK_ON_PANEL);
        }
    }

    /**
     * Sub-línea de una técnica de ki: DAÑO y COSTE reales a carga 100 %, no el tamaño.
     * El tamaño es una entrada de la fórmula, no un resultado: "Size: 5" no dice si la técnica
     * pega más o menos que la de al lado ni si el jugador puede permitírsela. Los dos números
     * salen de KiCombatServer, la misma autoridad que cobra el disparo — el cliente no
     * reimplementa la fórmula (ver el javadoc de chargeTicksFor sobre los doce sitios que
     * tienen que pasar por ahí). El tamaño sigue disponible, en el tooltip.
     * BARRIER no hace daño (damage_mult 0.0 en su datapack), así que enseña su absorción, el
     * mismo caso especial que TechniqueEditScreen.renderCombatTab ya resuelve con
     * type.defensive().
     */
    private Component kiRowStats(KiTechnique t) {
        return kiRowStats(t, false);
    }

    /** {@code exact}: cifras completas con separador de miles, para el tooltip de una fila compactada. */
    private Component kiRowStats(KiTechnique t, boolean exact) {
        double kiPower = att.computeKiPowerFinal();
        int cost = KiCombatServer.previewCost(att, t.type(), t.size(), t.effect());
        if (t.type().defensive()) {
            return Component.translatable("screen.zenkai.technique.row_ki_barrier",
                    num(KiCombatServer.barrierPool(kiPower, t.size(), 1.0), exact), num(cost, exact));
        }
        double dmg = KiCombatServer.volleyDamage(kiPower, t.type(), t.size());
        return Component.translatable(t.type().fireMode() == com.hmc.zenkai.feature.technique.KiFireMode.STREAM
                ? "screen.zenkai.technique.row_ki_stream" : "screen.zenkai.technique.row_ki", num(dmg, exact), num(cost, exact));
    }

    /** Cifra de una fila: convención del mod (ZenkaiNumbers.screen) o, para el tooltip, el valor exacto. */
    private static String num(double v, boolean exact) {
        return exact ? ZenkaiNumbers.exact(Math.round(v)) : ZenkaiNumbers.screen(v);
    }

    /** Línea de tooltip con las cifras exactas de la sub-línea, solo si alguna se enseña compactada. */
    private static void addExactLine(List<Component> lines, boolean compacted, Component exactRow) {
        if (compacted) {
            lines.add(Component.translatable("screen.zenkai.technique.tip_exact", exactRow)
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    /** Sub-línea de una física: daño y estamina REALES del jugador, no los multiplicadores del
     *  datapack. "x1.2 dmg · 220% stam" no dice nada sin saber contra qué se multiplican; los
     *  multiplicadores pasan al tooltip, que es donde sirven para comparar entre técnicas. */
    private Component physRowStats(PhysicalTechnique t) {
        return physRowStats(t, false);
    }

    private Component physRowStats(PhysicalTechnique t, boolean exact) {
        return Component.translatable("screen.zenkai.technique.row_phys",
                num(PhysicalCombatServer.previewDamage(att, t), exact),
                num(PhysicalCombatServer.staminaCost(att, t), exact));
    }

    /**
     * Qué tooltip le toca a cada fila. Solo las que TIENEN instancia o están desbloqueadas
     * llevan ficha: en una bloqueada el dato que importa (quién la enseña, qué falta para
     * pagarla) ya está en la sub-línea o en el tooltip del propio botón de desbloqueo, y
     * duplicarlo taparía ese con este.
     */
    private @Nullable List<Component> rowTooltipFor(Row row) {
        PlayerTechniques tech = att.techniques();
        if (row instanceof Row.Ki(int slot, KiTechnique t)) return kiRowTooltip(t);
        if (row instanceof Row.MasterKi(KiTechniqueType type, int slot)) {
            KiTechnique inst = slot >= 0 ? tech.slot(slot) : null;
            if (inst == null) return null;
            List<Component> lines = kiRowTooltip(inst);
            lines.add(Component.translatable("screen.zenkai.master_techniques.taught_by",
                            com.hmc.zenkai.feature.technique.TechniqueDef.masterNames(type.master()))
                    .withStyle(ChatFormatting.GRAY));
            return lines;
        }
        if (row instanceof Row.Phys(PhysicalTechnique t, boolean ignored)) {
            return tech.isUnlocked(t) ? physRowTooltip(t) : null;
        }
        return null;
    }

    /** Ancho (px) al que se parte una descripción larga dentro de un tooltip. */
    private static final int TIP_WRAP_W = 190;

    /** Parte un texto largo en líneas del ancho dado, en gris, para un tooltip de varias líneas. */
    private List<Component> wrapped(Component text, int width) {
        List<Component> out = new ArrayList<>();
        for (net.minecraft.network.chat.FormattedText part
                : this.font.getSplitter().splitLines(text, width, net.minecraft.network.chat.Style.EMPTY)) {
            out.add(Component.literal(part.getString()).withStyle(ChatFormatting.GRAY));
        }
        return out;
    }

    /** Tooltip de una fila de ki: lo que ya no cabe en la sub-línea. El efecto va con SU color
     *  (TechniqueEffect.panelRgb, la variante legible sobre el beige) porque el color es su
     *  identidad — el mismo criterio con el que el editor pinta esa fila. */
    private List<Component> kiRowTooltip(KiTechnique t) {
        List<Component> lines = new ArrayList<>();
        lines.add(t.displayName());
        // Qué ES esta técnica (la descripción de su tipo): antes el tooltip solo traía números.
        lines.addAll(wrapped(Component.translatable(t.type().descKey()), TIP_WRAP_W));
        lines.add(Component.translatable("screen.zenkai.technique.tip_size", t.size())
                .withStyle(ChatFormatting.GRAY));
        if (t.effect() != TechniqueEffect.NONE) {
            lines.add(Component.translatable(t.effect().langKey()).withStyle(
                    st -> st.withColor(TextColor.fromRgb(t.effect().panelRgb() & 0xFFFFFF))));
        }
        String cooldown = fmt(KiCombatServer.cooldownTicksFor(t.type(), t.size()) / 20.0);
        lines.add(switch (t.type().fireMode()) {
            case TAP -> Component.translatable("screen.zenkai.technique.tip_tap", cooldown);
            case STREAM -> Component.translatable("screen.zenkai.technique.tip_stream", cooldown);
            case CHARGE -> Component.translatable("screen.zenkai.technique.tip_charge",
                    fmt(KiCombatServer.chargeTicksFor(t.type(), t.size()) / 20.0), cooldown);
        });
        lines.set(lines.size() - 1, lines.getLast().copy()
                .withStyle(ChatFormatting.GRAY));
        if (t.type().charges() > 1) {
            lines.add(Component.translatable("screen.zenkai.technique.tip_charges", ZenkaiNumbers.screen(t.type().charges()))
                    .withStyle(ChatFormatting.GRAY));
        }
        double kiPower = att.computeKiPowerFinal();
        double shown = t.type().defensive()
                ? KiCombatServer.barrierPool(kiPower, t.size(), 1.0)
                : KiCombatServer.volleyDamage(kiPower, t.type(), t.size());
        addExactLine(lines, ZenkaiNumbers.isCompacted(shown)
                        || ZenkaiNumbers.isCompacted(KiCombatServer.previewCost(att, t.type(), t.size(), t.effect())),
                kiRowStats(t, true));
        return lines;
    }

    /** Tooltip de una física: los multiplicadores crudos y el resto de la ficha técnica.
     *  El porcentaje se redondea ANTES de formatear: 2.2 * 100 da 220.00000000000003 en coma
     *  flotante, así que fmt() lo veía como no-entero y escribía "220.0%" mientras 2.5 * 100
     *  salía limpio y daba "250%" — dos formatos en la misma columna. */
    private List<Component> physRowTooltip(PhysicalTechnique t) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(t.nameKey()));
        lines.addAll(wrapped(Component.translatable(t.descKey()), TIP_WRAP_W));
        lines.add(Component.translatable("screen.zenkai.technique.tip_phys",
                        fmt(t.dmgMult()), fmt(t.cooldownTicks() / 20.0), fmt(t.range()))
                .withStyle(ChatFormatting.GRAY));
        int hits = PhysicalCombatServer.hitsPerUse(t);
        if (hits > 1) {
            // Sin esto el x0.3 de BARRAGE se lee como una técnica inútil: su daño por impacto
            // es bajo porque golpea seis veces.
            lines.add(Component.translatable("screen.zenkai.technique.tip_hits", hits)
                    .withStyle(ChatFormatting.GRAY));
        }
        addExactLine(lines,
                ZenkaiNumbers.isCompacted(PhysicalCombatServer.previewDamage(att, t))
                        || ZenkaiNumbers.isCompacted(PhysicalCombatServer.staminaCost(att, t)),
                physRowStats(t, true));
        return lines;
    }

    /** Realce de la fila armada. Se ciñe a la zona de beige (ver rightEdge): a panelLeft+10,
     *  como estaba heredado, el velo dorado se derramaba sobre el marco naranja del panel. */
    private void veil(GuiGraphics g, int y) {
        g.fill(panelLeft + CONTENT_INSET - 3, y - ROW_PAD, scrollbarX() + SCROLLBAR_W, y - ROW_PAD + ROW_H - 2,
                ZenkaiPalette.SELECT_VEIL);
    }

    /** X donde empieza el botón de acción de esa fila, o su columna si no lo tiene: hasta ahí
     *  puede llegar el nombre. Cada botón mide lo que mide su propia etiqueta, así que no vale
     *  una columna fija. */
    private int actionLeft(int index) {
        if (index < rowWidgets.size()) {
            for (RowWidget rw : rowWidgets.get(index)) {
                if (rw.dy() == DY_ACTION && rw.widget() instanceof TextOnlyButton b) {
                    return b.getX();
                }
            }
        }
        return xActionRight();
    }

    /**
     * X del widget más a la izquierda del CLUSTER DERECHO de esa fila (lápiz, aspa, papelera),
     * o el borde si no tiene ninguno: hasta ahí puede llegar la sub-línea.
     * Filtra por COLUMNA y no por renglón: la flecha de bajar comparte renglón con el cluster
     * pero vive en el canalón IZQUIERDO, así que incluirla devolvía la X de la flecha y dejaba
     * la sub-línea con un ancho negativo.
     */
    private int rowIconsLeft(int index) {
        if (index >= rowWidgets.size()) return rightEdge();
        int left = rightEdge();
        for (RowWidget rw : rowWidgets.get(index)) {
            int x = rw.widget().getX();
            if (x >= xEdit()) left = Math.min(left, x);
        }
        return left;
    }

    /** Tooltips de widgets que pueden estar inactivos (desbloqueo, recrear). Devuelve true si
     *  pintó alguno, para que no compita con el de la fila. */
    private boolean drawHoverTips(GuiGraphics g, int mouseX, int mouseY) {
        for (HoverTip tip : hoverTips) {
            AbstractWidget w = tip.widget();
            if (!w.visible) continue;
            if (mouseX < w.getX() || mouseX >= w.getX() + w.getWidth()
                    || mouseY < w.getY() || mouseY >= w.getY() + w.getHeight()) continue;
            g.renderComponentTooltip(this.font, tip.lines().get(), mouseX, mouseY);
            return true;
        }
        return false;
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, v == Math.floor(v) ? "%.0f" : "%.1f", v);
    }
}
