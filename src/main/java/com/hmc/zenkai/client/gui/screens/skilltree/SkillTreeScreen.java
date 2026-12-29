package com.hmc.zenkai.client.gui.screens.skilltree;

import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.buttons.AtlasIconButton;
import com.hmc.zenkai.client.gui.widgets.TutorialOverlay;
import com.hmc.zenkai.client.gui.screens.ZenkaiMenuScreen;
import com.hmc.zenkai.client.gui.screens.ZenkaiTab;
import com.hmc.zenkai.client.gui.screens.skilltree.SkillTreeArt.Frame;
import com.hmc.zenkai.client.gui.screens.skilltree.SkillTreeArt.Theme;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.PotentialUnlock;
import com.hmc.zenkai.feature.player.MindBudget;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.skills.SkillDef;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.feature.skilltree.FormGlimpse;
import com.hmc.zenkai.feature.race.RacePassives;
import com.hmc.zenkai.feature.skilltree.SkillTreeBuyPacket;
import com.hmc.zenkai.feature.skilltree.SkillTreeData;
import com.hmc.zenkai.feature.skilltree.SkillTreeMigration;
import com.hmc.zenkai.feature.skilltree.SkillTreeNodes;
import com.hmc.zenkai.feature.skilltree.SkillTreeNodes.Eval;
import com.hmc.zenkai.feature.skilltree.SkillTreeNodes.Kind;
import com.hmc.zenkai.feature.skilltree.SkillTreeNodes.Node;
import com.hmc.zenkai.feature.skilltree.SkillTreeNodes.State;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pestaña TRANSFORMACIONES: el skill tree de transformaciones de TU raza más las rutas
 * universales (diseño: Notas: archivo/2026-10-22-pendientes-0.6.0-previo/skill-tree-transformaciones.md; F2 la pantalla
 * base, F2b su aspecto, §9).
 *
 *  - El lienzo galáctico tapa el beige ENTERO del panel (x=12..243, y=13..242, ver docs/gui/gui.md);
 *    no hay panel de información aparte: TP y MND van en placas dentro del lienzo y lo demás en
 *    el tooltip del nodo (maestría incluida, lo que era la pestaña MASTERY).
 *  - Fondo por RAMA (técnica de la pestaña de advancements de Alex's Caves, ver
 *    skill-tree-referencia-alexscaves.md): cada nodo pertenece a un {@link Theme}; pasar el
 *    ratón por cualquier nodo visible, seleccionarlo o centrar cambia el fondo con un fundido,
 *    y con el ratón en vacío se queda el último (pegajoso). Capas: fondo opaco a 1/4 del pan y
 *    plano medio recortado a 1/2; NO escalan con el zoom (el pixel-art del fondo no se estira).
 *  - Pan arrastrando; zoom con la rueda en ESCALONES enteros respecto del arte (0,5x/1x/2x: los
 *    iconos de 32x32 a 16 px de GUI salen 1:1 con GUI Scale 2, y 1,5x los deformaría).
 *  - Nodos SECRETOS (SkillTreeNodes.secret) no se dibujan ni dejan hueco hasta revelarse; la
 *    primera vez que aparecen, una animación de revelado (F3) que se recuerda en ClientConfig.
 *  - Mientras God Ki no está conseguido, una CADENA vertical con su sello cruza el lienzo y a su
 *    derecha solo hay fondo velado (muro). SELLADA sin audiencia: la cadena pasa por la columna
 *    de God Ki y lo tapa. HABILITADA (audiencia del maestro, F5): God Ki asoma delante de la
 *    cadena, que tiembla rompible; lo divino sigue detrás hasta conseguirlo.
 *  - Tooltip tipo advancement (F3): requisitos en verde/rojo y la pista con humor de la forma.
 *  - Clic derecho en una forma que ya se puede usar: la oculta o muestra en la rueda de poder (sustituyó al antiguo
 *    «marcar ruta», retirado el 2026-11-08 por poco útil: las cadenas por raza son casi lineales).
 *  - Efectos animados (F6): resplandor suave de los nodos, deriva y titileo del fondo, pulso de
 *    los marcos según FormDef.Tier; ClientConfig.skillTreeReducedFx los apaga.
 *  - Tutorial (F7): la primera vez, y con el botón «?» de abajo a la izquierda.
 *  - Compra con dos clics: el primero sobre un nodo comprable lo arma (anillo dorado y el
 *    tooltip pide confirmar), el segundo compra. Sin reembolso, de ahí la confirmación; el
 *    segundo clic debe llegar pasado {@link #CONFIRM_MIN_MS} para que un doble clic no compre.
 *
 * El estado de cada nodo sale de SkillTreeNodes.evaluate, la MISMA función con la que el
 * servidor valida SkillTreeBuyPacket: lo que se pinta comprable es lo que se puede comprar.
 *
 * Pan, zoom, selección y fondo son STATIC (mismo motivo que TechniquesScreen.category):
 * ZenkaiMenuScreen.createScreen() construye una pantalla nueva en cada visita a la pestaña.
 */
public class SkillTreeScreen extends TreeCanvasScreen {

    // ── Geometría (píxeles de un panel de 256; el beige real va de x=12 a x=243, y de 13 a 242) ──

    private static final int PLATE_H = 14;

    /** Medidas en coordenadas de MUNDO (zoom 1 = px de GUI). */
    private static final int NODE = 24;
    private static final int ICON = 16;
    /** Los iconos de técnica (textures/gui/technique_physical) miden 20 y se pintan 1:1. */
    private static final int TECH_ICON = 20;
    /** Lado de un nodo de técnica: el hueco del marco es el lado menos 8, justo para el icono de 20. */
    private static final int TECH_NODE = TECH_ICON + 8;
    private static final int COL = 46;
    /** 48 y no 40: entre un nodo y el de debajo tienen que caber los dos renglones de su letrero (19 px). */
    private static final int ROW = 48;
    private static final long DOUBLE_CLICK_MS = 300L;
    private static final long CONFIRM_MIN_MS = 250L;
    /** Duración de cada fundido entre fondos: lento y continuo, como un difuminado (petición del usuario). */
    /** Un fondo nuevo solo se pide si el ratón lleva este rato sobre un nodo de esa rama: al barrer el cursor
     *  por nodos de ramas distintas no se apilan fundidos a medias que parecen saltos. */
    private static final long HOVER_THEME_MS = 100L;
    private static final long FADE_MS = 3200L;
    /** Capas de fondo apiladas como máximo (cambios de rama muy seguidos). */
    private static final int MAX_LAYERS = 6;
    private static final float MID_ALPHA = 0.7f;
    /** Media anchura de la cadena en px de GUI: ahí empieza su zona de muro. */
    private static final int CHAIN_HALF = 6;
    /** Mínimo que la cadena queda a la derecha del centro del lienzo al arrastrar. */
    private static final int CHAIN_STOP = 40;

    /** Celdas de icons.png: la lupa (gen_appearance_icons.py) y el busto "yo" de la fila v=80. */
    private static final int ZOOM_U = 0, ZOOM_V = 100;
    private static final int CENTER_U = 40, CENTER_V = 80;

    // ── Colores (lienzo oscuro: aquí no valen los *_ON_PANEL) ──

    private static final int EDGE_OFF = 0xC04A4462;
    /** Hilo de la rama de Ultra Ego (el aura_rgb de ultra_ego.json). */
    private static final int ULTRA_EGO_EDGE = 0xFF9A3CFF;
    private static final int AVAILABLE_RING = ZenkaiPalette.OK;
    private static final int SELECT_RING = 0xFFFFFFFF;
    private static final int CONFIRM_RING = ZenkaiPalette.GOLD;
    private static final int LABEL_BG = 0xD0100C1C;
    private static final int VEIL = 0xA8080410;
    /** Ruta marcada con clic derecho (F3): cian, ajeno a los acentos de raza. */
    private static final int TIP_BG = 0xF0100C1C;
    private static final int TIP_BORDER = 0xFFE8901C;
    private static final int TIP_NAME = 0xFFFFE070;
    private static final int TIP_BODY = 0xFFE0DCEC;
    private static final int TIP_MUTED = 0xFFA8A4B8;
    private static final int TIP_SPECIAL = 0xFFC8A0FF;
    private static final int TIP_HINT = 0xFFB8C8E0;
    /** Ancho máximo de las líneas largas del tooltip (pista, descripción de la pasiva). */
    private static final int TIP_WRAP = 190;

    // ── Estado que sobrevive entre visitas a la pestaña ──

    private static int zoomIdx = DEFAULT_ZOOM;
    private static float panX, panY;

    // Lo que pide TreeCanvasScreen: el pan y el zoom son static de ESTA pantalla (la vista sobrevive entre visitas a la pestaña).
    @Override protected float panX() { return panX; }
    @Override protected float panY() { return panY; }
    @Override protected void setPan(float x, float y) { panX = x; panY = y; }
    @Override protected int zoomIndex() { return zoomIdx; }
    @Override protected void onCanvasClick(double mx, double my) { onNodeClicked(nodeAt(mx, my)); }
    private static @Nullable Race viewRace;
    private static @Nullable ResourceLocation selected;
    /**
     * Pila de fondos: el de abajo se pinta opaco y cada capa superior aparece desde alfa 0 con su propio
     * fundido; al llegar una a 1 se descartan las de debajo. Un cambio de rama NUNCA corta ni reinicia el
     * fundido en curso: añade otra capa encima y todas siguen avanzando (cambios seguidos se encadenan).
     */
    private static final java.util.List<Theme> layerTheme = new java.util.ArrayList<>(java.util.List.of(Theme.COSMOS));
    private static final java.util.List<Float> layerAlpha = new java.util.ArrayList<>(java.util.List.of(1f));
    private static long layerClock;
    private Theme hoverTheme;
    private long hoverSince;
    /** Animaciones de revelado en curso: nodo → instante de inicio. */
    private static final Map<ResourceLocation, Long> REVEALS = new HashMap<>();
    private static final long REVEAL_MS = 1600L;

    // ── Estado de la instancia ──

    private final List<Node> nodes = new ArrayList<>();
    private final Map<ResourceLocation, Node> byId = new HashMap<>();
    /** Centro de cada nodo VISIBLE en coordenadas de mundo. */
    private final Map<ResourceLocation, float[]> pos = new LinkedHashMap<>();
    /** Nodos del árbol de la raza (no de las doctrinas universales), para "centrar". */
    private final List<ResourceLocation> raceTree = new ArrayList<>();
    /** Doctrina universal de la que cuelga cada nodo (o él mismo si es una); fuera de las
     *  doctrinas no hay entrada. Decide su fondo y su marco plateado. */
    private final Map<ResourceLocation, ResourceLocation> doctrineOf = new HashMap<>();
    /** Nodos que cuelgan de God Ki: la parte divina que tapa la cadena. */
    private final Set<ResourceLocation> divine = new HashSet<>();
    /** Nodos que faltan en la ruta marcada (destino incluido); vacío sin ruta. */
    private @Nullable ResourceLocation confirming;
    private long armedAt;
    /** God Ki sin conseguir: la cadena hace de muro (se recalcula al construir y en cada frame). */
    private boolean sealed;
    /** Audiencia concedida sin God Ki todavía: la cadena sigue, pero God Ki asoma delante. */
    private boolean chainEnabled;
    private long lastCenterClick;
    /** Tutorial de la pantalla (F7): sale la primera vez y con el botón «?». */
    /** Destino de la cámara (mundo) mientras el tutorial la lleva a un nodo; null = quieta. */
    private static final int HELP_BTN = 20;

    // ── Crónica de Rage Forms (vista alternativa del mismo visor; ver RageChroniclePanel) ──
    /** Celda del pergamino en icons.png: la escribe tools/gen_chronicle_icon.py (mismos valores). */
    private static final int CHRONICLE_U = 0, CHRONICLE_V = 200;
    private final RageChroniclePanel chronicle = new RageChroniclePanel();
    /** Instancia, no static: cada visita a la pestaña vuelve al árbol. */
    private boolean chronicleOpen;
    private @Nullable AtlasIconButton chronicleBtn;
    private @Nullable com.hmc.zenkai.client.gui.buttons.BackIconButton chronicleBack;
    private @Nullable AtlasIconButton zoomBtn, centerBtn;
    private @Nullable com.hmc.zenkai.client.gui.buttons.HelpIconButton helpBtn;

    /** Y del icono del botón de la crónica: abajo a la derecha del visor, espejo de la lupa de arriba. */
    private int chronicleBtnY() { return vpBottom() - 4 - ICON_BTN; }

    private void openChronicle() {
        chronicleOpen = true;
        chronicle.resetScroll();
        com.hmc.zenkai.feature.rage.RageChronicleClientState.reset();   // que no se vea la del mundo anterior mientras llega
        PacketDistributor.sendToServer(new com.hmc.zenkai.feature.rage.RageChronicleRequestPacket());
        applyChronicleState();
    }

    private void closeChronicle() {
        chronicleOpen = false;
        applyChronicleState();
    }

    /** Qué botones se ven y cuáles están activos según la vista: en la crónica el árbol no se toca (lupa, centrar y «?» apagados). */
    private void applyChronicleState() {
        if (chronicleBtn != null) chronicleBtn.visible = !chronicleOpen;
        if (chronicleBack != null) chronicleBack.visible = chronicleOpen;
        if (zoomBtn != null) zoomBtn.active = !chronicleOpen;
        if (centerBtn != null) centerBtn.active = !chronicleOpen;
        if (helpBtn != null) helpBtn.active = !chronicleOpen;
    }

    /** Solo para la herramienta de desarrollo SkillTreeShots: ratón simulado (null = el real). */
    public static int @Nullable [] devMouse;

    public SkillTreeScreen() {
        super(Component.translatable(ZenkaiTab.TRANSFORMATIONS.titleKey()));
    }

    @Override
    protected ZenkaiTab currentTab() { return ZenkaiTab.TRANSFORMATIONS; }

    // ── Construcción ─────────────────────────────────────────────────────────

    @Override
    protected void initContent() {
        nodes.clear();
        byId.clear();
        pos.clear();
        raceTree.clear();
        doctrineOf.clear();
        divine.clear();
        discipline.clear();
        if (att == null || !att.isRaceChosen() || mc.player == null) return;
        Race race = att.getRace();
        // Un nodo secreto sin revelar no existe para la pantalla, y lo que cuelga de él en el
        // dibujo tampoco. Se repite hasta que no entra nadie más: el padre de dibujo (SSJ4 bajo
        // Súper Oozaru) no tiene por qué venir antes que el hijo en el orden de build().
        List<Node> pending = new ArrayList<>();
        for (Node n : SkillTreeNodes.build(race)) {
            if (SkillTreeNodes.revealed(mc.player, n)) pending.add(n);
        }
        // Disciplina del Humano: tres formas compradas en orden, un solo nodo de tres grados en el árbol.
        for (ResourceLocation id : DISCIPLINE) {
            for (Node n : pending) if (n.id().equals(id)) discipline.add(n);
        }
        if (discipline.size() == DISCIPLINE.size()) pending.removeAll(discipline.subList(1, discipline.size()));
        else discipline.clear();
        boolean added = true;
        while (added) {
            added = false;
            for (var it = pending.iterator(); it.hasNext(); ) {
                Node n = it.next();
                if (drawParent(n) != null && !byId.containsKey(drawParent(n))) continue;
                nodes.add(n);
                byId.put(n.id(), n);
                it.remove();
                added = true;
            }
        }
        layout();
        sealed = computeSealed();
        startReveals();

        if (viewRace != race || selected == null || !byId.containsKey(selected)) {
            viewRace = race;
            zoomIdx = DEFAULT_ZOOM;
            ResourceLocation target = centerTarget();
            selected = target;
            centerOn(target);
            Node t = byId.get(target);
            if (t != null) {
                resetThemes(themeOf(t));
            }
        }

        AtlasIconButton zoomReset = new AtlasIconButton(zoomBtnX(), btnY(), ZOOM_U, ZOOM_V,
                () -> setZoom(DEFAULT_ZOOM));
        zoomReset.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.skill_tree.reset_zoom")));
        addRenderableWidget(zoomReset);
        zoomBtn = zoomReset;
        AtlasIconButton center = new AtlasIconButton(centerBtnX(), btnY(), CENTER_U, CENTER_V,
                this::onCenterPressed);
        center.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.skill_tree.center")));
        addRenderableWidget(center);
        centerBtn = center;

        var help = new com.hmc.zenkai.client.gui.buttons.HelpIconButton(helpX(), helpY(), HELP_BTN,
                () -> { if (tutorial != null) tutorial.start(); });
        help.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.tutorial.replay")));
        addRenderableWidget(help);
        helpBtn = help;

        // Crónica de Rage Forms: abajo a la derecha, y en su lugar la flecha de volver mientras está abierta.
        chronicleBtn = new AtlasIconButton(zoomBtnX(), chronicleBtnY(), CHRONICLE_U, CHRONICLE_V, this::openChronicle);
        chronicleBtn.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.rage.open")));
        addRenderableWidget(chronicleBtn);
        chronicleBack = new com.hmc.zenkai.client.gui.buttons.BackIconButton(zoomBtnX(), chronicleBtnY(), this::closeChronicle);
        chronicleBack.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.rage.back")));
        addRenderableWidget(chronicleBack);
        applyChronicleState();
        tutorial = new TutorialOverlay("skill_tree", tutorialSteps());
        tutorial.startIfFirstTime();
    }

    /** El «?» vive en la franja de arriba, junto a los botones de centrar y zoom (donde ya no hay nodos que se le
     *  solapen): abajo a la izquierda los letreros de los nodos pasaban por debajo al hacer pan. */
    /** A 6 px del botón de centrar: la misma separación que hay entre centrar y zoom (placa 24 + 2 − icono 20). */
    private int helpX() { return centerBtnX() - HELP_BTN - 6; }
    private int helpY() { return btnY() + (ICON_BTN - HELP_BTN) / 2; }

    /** Pasos del tutorial (F7). Las zonas se recalculan en cada frame: el panel puede moverse. */
    private List<TutorialOverlay.Step> tutorialSteps() {
        List<TutorialOverlay.Step> out = new ArrayList<>();
        out.add(step(1, () -> new int[]{vpLeft(), vpTop(), vpRight() - vpLeft(), vpBottom() - vpTop()}));
        // Los pasos que señalan un nodo LLEVAN LA CÁMARA a él al empezar (si no, el recuadro caía donde «debería»
        // estar el nodo aunque el lienzo estuviese desplazado y resaltaba otra cosa o nada).
        out.add(step(2, () -> nodeRect(SkillTreeNodes.ROOT), () -> focusTutorialNode(SkillTreeNodes.ROOT)));
        out.add(step(3, () -> new int[]{vpLeft() + 2, vpTop() + 3,
                plateWidth(tpText()) + 6 + plateWidth(mindText()), PLATE_H + 4}));
        out.add(step(4, () -> new int[]{vpLeft(), vpTop(), vpRight() - vpLeft(), vpBottom() - vpTop()}));
        out.add(step(5, () -> new int[]{vpLeft(), vpTop(), vpRight() - vpLeft(), vpBottom() - vpTop()}));
        out.add(step(6, () -> new int[]{centerBtnX() - 3, btnY() - 3, zoomBtnX() + ICON_BTN + 3 - (centerBtnX() - 3), ICON_BTN + 6}));
        if (byId.containsKey(SkillTreeMigration.NODE_GOD_KI)) {
            out.add(step(7, () -> sealed ? new int[]{chainX() - 8, vpTop(), 16, vpBottom() - vpTop()}
                    : nodeRect(SkillTreeMigration.NODE_GOD_KI), () -> focusTutorialGodKi()));
        }
        out.add(step(8, () -> new int[]{helpX() - 2, helpY() - 2, HELP_BTN + 4, HELP_BTN + 4}));
        return out;
    }

    private static TutorialOverlay.Step step(int n, java.util.function.Supplier<int[]> rect) {
        return step(n, rect, null);
    }

    private static TutorialOverlay.Step step(int n, java.util.function.Supplier<int[]> rect, @Nullable Runnable onEnter) {
        String k = "screen.zenkai.tutorial.skill_tree." + n;
        return new TutorialOverlay.Step(Component.translatable(k + ".title"), Component.translatable(k), rect, onEnter);
    }

    /** Lleva la cámara a un nodo con el zoom por defecto (el recuadro del tutorial es legible a 1x). */
    private void focusTutorialNode(ResourceLocation id) {
        float[] p = pos.get(id);
        if (p == null) return;
        zoomIdx = DEFAULT_ZOOM;
        camGoal = new float[]{p[0], p[1]};
    }

    /** God Ki sellado: la cámara va a la cadena (a la altura de God Ki); si no, al propio nodo. */
    private void focusTutorialGodKi() {
        float[] p = pos.get(SkillTreeMigration.NODE_GOD_KI);
        if (p == null) return;
        zoomIdx = DEFAULT_ZOOM;
        camGoal = new float[]{sealed ? chainWorldX() - CHAIN_STOP / zoom() : p[0], p[1]};
    }


    /** Rectángulo en pantalla de un nodo visible, o null. */
    private int @Nullable [] nodeRect(ResourceLocation id) {
        float[] p = pos.get(id);
        if (p == null) return null;
        int s = Math.round(nodeSize(byId.get(id)) * zoom()) + 4;
        return new int[]{Math.round(toScreenX(p[0])) - s / 2, Math.round(toScreenY(p[1])) - s / 2, s, s};
    }

    /**
     * Columnas por profundidad y filas por hojas: cada hoja ocupa su fila y un padre se centra
     * entre su primer y su último hijo. Las doctrinas universales cuelgan del nodo que las abre
     * (SkillTreeNodes.build), así que su columna sale de su tier; si quedara más de una raíz
     * (datapack raro), cada una se apila debajo de la anterior con media fila de aire.
     */
    private void layout() {
        Map<ResourceLocation, List<Node>> kids = new HashMap<>();
        List<Node> roots = new ArrayList<>();
        for (Node n : nodes) {
            if (drawParent(n) == null || !byId.containsKey(drawParent(n))) roots.add(n);
            else kids.computeIfAbsent(drawParent(n), k -> new ArrayList<>()).add(n);
        }
        float[] cursor = {0f};
        for (Node r : roots) {
            place(r, null, 0, cursor, kids, false);
            cursor[0] += 0.5f;
        }
        pushDivinePastMortals();
    }

    /**
     * Lo divino (God Ki y lo que cuelga de él) empieza SIEMPRE una columna por detrás de la última
     * forma mortal. La cadena de God Ki es un muro vertical a lo alto del lienzo en la columna de
     * God Ki, y esa columna la comparten a veces formas mortales hermanas de God Ki (Indomitable
     * Spirit del Humano, Harmony/Chaos del Majin) o la rama de Mystic: sin este desplazamiento
     * quedaban tapadas e imposibles de pulsar.
     */
    private void pushDivinePastMortals() {
        float[] g = pos.get(SkillTreeMigration.NODE_GOD_KI);
        if (g == null) return;
        float maxMortal = Float.NEGATIVE_INFINITY;
        for (var e : pos.entrySet()) {
            if (SkillTreeMigration.NODE_GOD_KI.equals(e.getKey()) || divine.contains(e.getKey())) continue;
            maxMortal = Math.max(maxMortal, e.getValue()[0]);
        }
        float shift = maxMortal + COL - g[0];
        if (shift <= 0) return;
        g[0] += shift;
        for (ResourceLocation id : divine) pos.get(id)[0] += shift;
    }

    private float place(Node n, @Nullable ResourceLocation doctrine, int depth, float[] cursor,
                        Map<ResourceLocation, List<Node>> kids, boolean underGodKi) {
        if (isDoctrine(n.id())) doctrine = n.id();
        if (doctrine == null) raceTree.add(n.id());
        else doctrineOf.put(n.id(), doctrine);
        if (underGodKi) divine.add(n.id());
        boolean childDivine = underGodKi || SkillTreeMigration.NODE_GOD_KI.equals(n.id());
        List<Node> children = kids.getOrDefault(n.id(), List.of());
        float row;
        if (children.isEmpty()) {
            row = cursor[0]++;
        } else {
            float first = Float.NaN, last = 0f;
            for (Node c : children) {
                float r = place(c, doctrine, depth + 1, cursor, kids, childDivine);
                if (Float.isNaN(first)) first = r;
                last = r;
            }
            row = (first + last) / 2f;
        }
        pos.put(n.id(), new float[]{depth * COL, row * ROW});
        return row;
    }

    // ── Clasificación de nodos (tema, marco, ornamento) ──────────────────────

    private static boolean isDoctrine(ResourceLocation id) {
        return SkillTreeMigration.NODE_POTENTIAL_UNLOCK.equals(id) || SkillTreeMigration.NODE_ULTRA_INSTINCT.equals(id)
                || SkillTreeMigration.NODE_ULTRA_EGO.equals(id);
    }

    private Theme themeOf(Node n) {
        ResourceLocation root = doctrineOf.get(n.id());
        if (SkillTreeMigration.NODE_POTENTIAL_UNLOCK.equals(root)) return Theme.MYSTIC;
        if (SkillTreeMigration.NODE_ULTRA_INSTINCT.equals(root)) return Theme.ULTRA_INSTINCT;
        if (SkillTreeMigration.NODE_ULTRA_EGO.equals(root)) return Theme.ULTRA_EGO;
        if (n.kind() == Kind.ROOT || SkillTreeMigration.NODE_ARCOSIAN_POWER.equals(n.id())
                || FormIds.OOZARU.equals(n.form()) || FormIds.SUPER_OOZARU.equals(n.form())) {
            return Theme.COSMOS;
        }
        if (n.form() != null && n.form().getPath().startsWith("ssj_green")) return Theme.LEGENDARY;
        if (SkillTreeMigration.NODE_GOD_KI.equals(n.id()) || divine.contains(n.id())) return Theme.DIVINE;
        FormDef d = n.form() == null ? null : FormDef.get(n.form());
        if (d != null && d.divineTier()) return Theme.DIVINE;
        if (d != null && d.tier() != FormDef.Tier.NONE) return Theme.ASCENDED;
        return Theme.energy(att.getRace());
    }

    private Frame frameOf(Node n) {
        // Potencial Desatado es secreto pero universal: conserva el marco de su ruta.
        if (SkillTreeNodes.secret(n) && raceTree.contains(n.id())) return Frame.SECRET;
        // La rama de Ultra Ego (doctrina y sus formas) lleva marco morado propio.
        if (SkillTreeMigration.NODE_ULTRA_EGO.equals(doctrineOf.get(n.id()))) return Frame.ULTRA_EGO;
        return raceTree.contains(n.id()) ? SkillTreeArt.frameOf(att.getRace()) : Frame.UNIVERSAL;
    }

    /**
     * Color del hilo encendido que llega a un nodo: el acento de su marco, salvo la rama de
     * Ultra Ego, que va en morado (petición del usuario: el blanco/plateado es de Ultra Instinct).
     */
    private int edgeColor(Node n) {
        if (SkillTreeMigration.NODE_ULTRA_EGO.equals(doctrineOf.get(n.id()))) return ULTRA_EGO_EDGE;
        return SkillTreeArt.accent(frameOf(n));
    }

    /** Marco ornamentado: formas con tier, divinas, y los nodos con niveles (doctrinas, God Ki). */
    private static boolean ornate(Node n) {
        if (n.kind() == Kind.LEVELED || n.kind() == Kind.PASSIVE) return true;
        FormDef d = n.form() == null ? null : FormDef.get(n.form());
        return d != null && (d.divineTier() || d.tier() != FormDef.Tier.NONE);
    }

    private static int nodeSize(@Nullable Node n) {
        return n != null && n.kind() == Kind.TECHNIQUE ? TECH_NODE : NODE;
    }

    // ── Geometría derivada ───────────────────────────────────────────────────

    private int centerBtnX() { return zoomBtnX() - BTN_PLATE - 2; }


    /** Zona de las placas de TP/MND y de los botones de la esquina: ahí no se elige nodo. */
    private boolean overHud(double x, double y) {
        if (y >= vpTop() + 2 && y < vpTop() + 6 + BTN_PLATE) {
            if (x >= helpX() - 3) return true;
            if (x < vpLeft() + 6 + plateWidth(tpText()) + 4 + plateWidth(mindText())) return true;
        }
        if (!chronicleOpen) {
            int[] r = longPlateRect();
            if (x >= r[0] - 2 && x < r[0] + r[2] + 2 && y >= r[1] - 2 && y < r[1] + r[3] + 2) return true;
        }
        return false;
    }

    // ── Centrar, zoom y fondo ────────────────────────────────────────────────

    /** Mi forma actual si tiene nodo; si estoy en Base, el nodo poseído más profundo del árbol
     *  de mi raza (el "último comprado": la cadena es lineal, así que coinciden). */
    private ResourceLocation centerTarget() {
        PlayerFormAttachment form = mc.player == null ? null
                : mc.player.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        ResourceLocation cur = form == null ? null : form.getFormId();
        if (cur != null && !discipline.isEmpty() && DISCIPLINE.contains(cur)) return FormIds.HUMAN_DISCIPLINE_1;
        if (cur != null && !FormIds.BASE.equals(cur) && byId.containsKey(cur)) return cur;
        if (FormIds.POTENTIAL_UNLOCK.equals(cur) && byId.containsKey(SkillTreeMigration.NODE_POTENTIAL_UNLOCK)) {
            return SkillTreeMigration.NODE_POTENTIAL_UNLOCK;
        }
        ResourceLocation best = SkillTreeNodes.ROOT;
        float bestX = -1f;
        for (ResourceLocation id : raceTree) {
            Node n = byId.get(id);
            float[] p = pos.get(id);
            if (n == null || p == null || n.kind() == Kind.ROOT) continue;
            if (SkillTreeNodes.owned(mc.player, n) && p[0] > bestX) {
                bestX = p[0];
                best = id;
            }
        }
        return best;
    }

    private void centerOn(ResourceLocation id) {
        float[] p = pos.get(id);
        if (p == null) return;
        panX = p[0];
        panY = p[1];
        clampPan();
    }

    // ── Revelado y ruta (F3) ─────────────────────────────────────────────────

    /** Los nodos secretos que se ven por primera vez arrancan su animación de revelado. */
    private void startReveals() {
        long now = Util.getMillis();
        for (Node n : nodes) {
            if (!SkillTreeNodes.secret(n)) continue;
            String key = n.id().toString();
            if (ClientConfig.treeRevealSeen(key)) continue;
            ClientConfig.markTreeRevealSeen(key);
            REVEALS.put(n.id(), now);
            selected = n.id();
            centerOn(n.id());
        }
    }

    /** 0..1 del revelado de ese nodo (1 = sin animación o terminada). */
    private static float revealProgress(ResourceLocation id) {
        Long t = REVEALS.get(id);
        if (t == null) return 1f;
        float p = (Util.getMillis() - t) / (float) REVEAL_MS;
        if (p >= 1f) {
            REVEALS.remove(id);
            return 1f;
        }
        return p;
    }

    /** @return true si el nodo era una forma usable y se alternó su visibilidad en la rueda. */
    private boolean toggleWheelHidden(@Nullable ResourceLocation id) {
        Node shown = id == null ? null : byId.get(id);
        Node n = shown == null ? null : held(shown);
        if (n == null || n.form() == null || mc.player == null || !FormAccess.usable(mc.player, n.form())) return false;
        boolean hidden = ClientConfig.toggleWheelFormHidden(n.form().toString());
        if (merged(shown)) {   // un solo nodo: sus grados se ocultan o enseñan a la vez
            for (Node g : discipline) {
                String other = g.form().toString();
                if (ClientConfig.wheelFormHidden(other) != hidden) ClientConfig.toggleWheelFormHidden(other);
            }
        }
        mc.player.displayClientMessage(Component.translatable(hidden ? "screen.zenkai.skill_tree.wheel_hidden"
                : "screen.zenkai.skill_tree.wheel_shown", nameOf(n)), true);
        return true;
    }

    private boolean wheelHidden(Node n) {
        return n.form() != null && ClientConfig.wheelFormHidden(n.form().toString());
    }

    private void onCenterPressed() {
        long now = Util.getMillis();
        if (now - lastCenterClick < DOUBLE_CLICK_MS) zoomIdx = DEFAULT_ZOOM;
        lastCenterClick = now;
        ResourceLocation t = centerTarget();
        centerOn(t);
        select(t);
    }

    private void setZoom(int idx) {
        zoomIdx = Math.max(0, Math.min(ZOOMS.length - 1, idx));
    }

    private void select(@Nullable ResourceLocation id) {
        selected = id;
        Node n = id == null ? null : byId.get(id);
        if (n != null) setTheme(themeOf(n));
    }

    /** Fondo inicial sin fundido (al abrir la pantalla o cambiar de raza). */
    private static void resetThemes(Theme t) {
        layerTheme.clear();
        layerAlpha.clear();
        layerTheme.add(t);
        layerAlpha.add(1f);
        layerClock = Util.getMillis();
    }

    /** Pide el fondo de una rama: se difumina lentamente sobre el actual, sin cortes ni esperas. */
    private static void setTheme(Theme t) {
        if (layerTheme.get(layerTheme.size() - 1) == t) return;
        if (layerTheme.size() >= MAX_LAYERS) { layerTheme.remove(0); layerAlpha.remove(0); layerAlpha.set(0, 1f); }
        layerTheme.add(t);
        layerAlpha.add(0f);
    }

    /** Avanza el fundido de cada capa superior con el tiempo real y descarta lo que ya queda tapado. */
    private static void advanceThemes() {
        long now = Util.getMillis();
        float dt = Math.min(100L, Math.max(0L, now - layerClock)) / (float) FADE_MS;
        layerClock = now;
        for (int i = 1; i < layerAlpha.size(); i++) layerAlpha.set(i, Math.min(1f, layerAlpha.get(i) + dt));
        for (int i = layerAlpha.size() - 1; i > 0; i--) {
            if (layerAlpha.get(i) >= 1f) {
                for (int k = 0; k < i; k++) { layerTheme.remove(0); layerAlpha.remove(0); }
                break;
            }
        }
    }

    // ── Ratón ────────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (tutorial != null && tutorial.mouseClicked()) return true;
        if (super.mouseClicked(mx, my, button)) return true;
        // En la crónica el visor es solo lectura: se traga el clic (sin arrastre, sin rutas, sin compra).
        if (chronicleOpen) return chronicle.mouseClicked(mx, my, button) || inViewport(mx, my);
        if (button == 0 && overLongPlate(mx, my)) {
            ClientConfig.setAlwaysLongTransform(!ClientConfig.alwaysLongTransform());
            return true;
        }
        if (button == 1 && inViewport(mx, my) && !overHud(mx, my)) {
            // Clic derecho en una forma que ya se puede usar: la oculta o muestra en la rueda (sustituyó al antiguo «marcar ruta»).
            toggleWheelHidden(nodeAt(mx, my));
            return true;
        }
        if (button == 0 && inViewport(mx, my) && !overHud(mx, my)) {
            pressedInViewport = true;
            dragging = false;
            pressX = mx;
            pressY = my;
            return true;
        }
        return false;
    }




    /** Arrastre de la barra de la crónica (la vista del árbol no pasa por aquí: no arma pressedInViewport). */
    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (chronicleOpen && chronicle.mouseDragged(mx, my, button)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (chronicleOpen && chronicle.mouseReleased(button)) return true;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (chronicleOpen) {
            if (sy != 0 && chronicle.inList(mx, my)) chronicle.scrollBy(sy);   // la rueda desplaza la lista, no hace zoom
            return inViewport(mx, my);
        }
        if (sy != 0 && inViewport(mx, my)) {
            // Zoom alrededor del cursor: el punto de mundo bajo el ratón se queda donde estaba.
            camGoal = null;
            float wx = toWorldX(mx), wy = toWorldY(my);
            int before = zoomIdx;
            setZoom(zoomIdx + (sy > 0 ? 1 : -1));
            if (zoomIdx != before) {
                panX = wx - (float) ((mx - vpCx()) / zoom());
                panY = wy - (float) ((my - vpCy()) / zoom());
                clampPan();
            }
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    private @Nullable ResourceLocation nodeAt(double mx, double my) {
        if (chronicleOpen || !inViewport(mx, my) || overHud(mx, my) || pastChain(mx)) return null;
        float wx = toWorldX(mx), wy = toWorldY(my);
        for (var e : pos.entrySet()) {
            if (behindChain(e.getKey())) continue;
            float half = nodeSize(byId.get(e.getKey())) / 2f;
            float[] p = e.getValue();
            if (Math.abs(wx - p[0]) <= half && Math.abs(wy - p[1]) <= half) return e.getKey();
        }
        return null;
    }

    // ── Disciplina (un nodo, tres grados) ────────────────────────────────────

    private static final List<ResourceLocation> DISCIPLINE =
            List.of(FormIds.HUMAN_DISCIPLINE_1, FormIds.HUMAN_DISCIPLINE_2, FormIds.HUMAN_INDOMITABLE);
    /** Los tres nodos REALES (I, II, III) cuando el árbol los funde en el primero; vacía en las demás razas. */
    private final List<Node> discipline = new ArrayList<>();

    private boolean merged(Node n) {
        return !discipline.isEmpty() && FormIds.HUMAN_DISCIPLINE_1.equals(n.id());
    }

    /** El padre del que cuelga en el DIBUJO: lo que colgaba del grado II o III cuelga del nodo fundido. */
    private @Nullable ResourceLocation drawParent(Node n) {
        ResourceLocation parent = n.parent();
        return !discipline.isEmpty() && parent != null && DISCIPLINE.contains(parent) ? FormIds.HUMAN_DISCIPLINE_1 : parent;
    }

    private int disciplineOwned() {
        int out = 0;
        for (Node g : discipline) if (SkillTreeNodes.owned(mc.player, g)) out++;
        return out;
    }

    /** El nodo que se compra al pulsar: el siguiente grado (o el III si ya están). */
    private Node next(Node n) {
        return merged(n) ? discipline.get(Math.min(disciplineOwned(), discipline.size() - 1)) : n;
    }

    /** El grado más alto que se tiene (o el I): de él salen la maestría y el nombre. */
    private Node held(Node n) {
        return merged(n) ? discipline.get(Math.max(0, disciplineOwned() - 1)) : n;
    }

    // ── Compra ───────────────────────────────────────────────────────────────

    /** Primer clic en un nodo comprable: lo arma. Segundo clic en el mismo: compra. */
    private void onNodeClicked(@Nullable ResourceLocation id) {
        Node n = id == null ? null : byId.get(id);
        if (n == null || mc.player == null) {
            confirming = null;
            return;
        }
        SkillTreeNodes.Eval ev = SkillTreeNodes.evaluate(mc.player, next(n));
        boolean purchasable = ev.purchasable();
        long now = Util.getMillis();
        if (purchasable && id.equals(confirming)) {
            if (now - armedAt < CONFIRM_MIN_MS) return; // doble clic: no cuenta como confirmación
            confirming = null;
            PacketDistributor.sendToServer(new SkillTreeBuyPacket(next(n).id()));
            return;
        }
        // P6.1: el primer clic solo selecciona (para leer el panel); insistir en un nodo que no se puede comprar dice por qué.
        if (!purchasable && id.equals(selected)) noticeWhyNot(ev);
        select(id);
        confirming = purchasable ? id : null;
        armedAt = now;
    }

    /** Aviso de error (ZenkaiNotice) con el motivo por el que un nodo no se compra; poseído no avisa. */
    private void noticeWhyNot(SkillTreeNodes.Eval ev) {
        var st = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(mc.player);
        Component msg = switch (ev.state()) {
            case NEED_TP -> Component.translatable("screen.zenkai.notice.need_tp",
                    com.hmc.zenkai.util.ZenkaiNumbers.screen(Math.max(1, ev.cost() - st.getTP())));
            case NEED_MIND -> Component.translatable("screen.zenkai.notice.need_mind",
                    com.hmc.zenkai.util.ZenkaiNumbers.screen(Math.max(1, ev.mindDelta() - st.mindFree())));
            case NEED_MASTER -> Component.translatable("screen.zenkai.notice.need_master");
            case NEED_REQS -> Component.translatable("screen.zenkai.notice.need_reqs");
            case LOCKED -> Component.translatable("screen.zenkai.notice.locked");
            case CONDITION -> Component.translatable("screen.zenkai.notice.condition");
            default -> null;
        };
        if (msg != null) com.hmc.zenkai.client.overlay.ZenkaiNotice.show(msg);
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        // El lienzo va AQUÍ y no en render(): así los botones de la esquina (lupa, centrar) se
        // dibujan encima al pintarse los widgets en super.render().
        drawCanvas(g, mx, my);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mx, int my, float pt) {
        if (devMouse != null) {
            mx = devMouse[0];
            my = devMouse[1];
        }
        sealed = computeSealed();
        stepCamera();
        clampPan();
        ResourceLocation hover = dragging ? null : nodeAt(mx, my);
        if (hover != null && byId.containsKey(hover)) {
            Theme ht = themeOf(byId.get(hover));
            long nowMs = Util.getMillis();
            if (ht != hoverTheme) { hoverTheme = ht; hoverSince = nowMs; }
            else if (nowMs - hoverSince >= HOVER_THEME_MS) setTheme(ht);
        } else {
            hoverTheme = null;
        }
        if (confirming != null && (mc.player == null || byId.get(confirming) == null
                || !SkillTreeNodes.evaluate(mc.player, next(byId.get(confirming))).purchasable())) {   // next: en Disciplina se compra el grado siguiente
            confirming = null; // ya comprado, o dejó de poder comprarse
        }

        super.render(g, mx, my, pt);
        ScreenTitle.drawAbovePanel(g, this.font, this.title, panelLeft + BG_W / 2, panelTop);
        if (att == null || !att.isRaceChosen()) {
            PanelText.centeredOnPanel(g, this.font, Component.translatable("screen.zenkai.skill_tree.empty"),
                    panelLeft + BG_W / 2, panelTop + BG_H / 2 - 4, ZenkaiPalette.MUTED_ON_PANEL);
            return;
        }
        if (tutorial != null && tutorial.active()) {
            tutorial.render(g, this.font, this.width, this.height);
            return;
        }
        if (chronicleOpen) {
            // La lista va DESPUÉS de los widgets (super.render) para que su tooltip tape también los botones.
            chronicle.layout(vpLeft(), vpTop(), vpRight(), vpBottom());
            chronicle.render(g, this.font, mx, my, this.width, this.height, Math.round(vpCx()), vpTop());
            return;
        }
        if (hover != null && !isOverWidget(mx, my)) {
            Node hn = byId.get(hover);
            if (hn != null) drawTooltip(g, hn, mx, my);
        } else if (overSeal(mx, my)) {
            drawSealTooltip(g, mx, my);
        } else if (overLongPlate(mx, my)) {
            drawTipBox(g, List.of(new TipLine(Component.translatable("screen.zenkai.skill_tree.always_long"), TIP_NAME),
                    new TipLine(Component.translatable("screen.zenkai.skill_tree.always_long_tip"), TIP_HINT)), -1f, -1, TIP_WRAP, mx, my);
        }
    }

    /** Solo SkillTreeShots: abre la crónica como el botón (con la petición real al servidor). */
    public void devOpenChronicle() { openChronicle(); }

    /** Solo SkillTreeShots: centro en pantalla de la fila {@code i} de la crónica, para simular el ratón. */
    public int[] devChronicleRow(int i) { return chronicle.devRowCenter(i); }

    /** Solo SkillTreeShots: centra el lienzo en un nodo visible y devuelve su centro en
     *  pantalla (para simular hover sobre él), o null si no está a la vista. */
    public int @Nullable [] devFocus(ResourceLocation id) {
        centerOn(id);
        float[] p = pos.get(id);
        return p == null ? null : new int[]{Math.round(toScreenX(p[0])), Math.round(toScreenY(p[1]))};
    }


    // ── Lienzo ───────────────────────────────────────────────────────────────

    private void drawCanvas(GuiGraphics g, int mx, int my) {
        if (nodes.isEmpty()) return;
        int x1 = vpLeft(), y1 = vpTop(), x2 = vpRight(), y2 = vpBottom();
        g.enableScissor(x1, y1, x2, y2);
        drawBackground(g, x1, y1, x2, y2);
        if (chronicleOpen) {
            // Crónica: el mismo cielo de fondo y la cabecera (TP/MIND), sin nodos ni hilos.
            drawHeader(g);
            g.disableScissor();
            return;
        }

        var pose = g.pose();
        pose.pushPose();
        pose.translate(originX(), originY(), 0);
        pose.scale(zoom(), zoom(), 1f);
        for (Node n : nodes) {
            if (drawParent(n) == null || behindChain(n.id())) continue;
            float[] a = pos.get(drawParent(n)), b = pos.get(n.id());
            if (a == null || b == null) continue;
            boolean lit = SkillTreeNodes.owned(mc.player, n);
            drawEdge(g, a, b, lit ? edgeColor(n) : EDGE_OFF, lit);
        }
        ResourceLocation hover = dragging ? null : nodeAt(mx, my);
        labels.clear();
        for (Node n : nodes) {
            if (!behindChain(n.id())) drawNode(g, n, n.id().equals(hover));
        }
        pose.popPose();
        drawLabels(g);

        drawGodKiSeal(g, x1, y1, x2, y2);
        drawHeader(g);
        g.disableScissor();
    }

    /** Dos temas superpuestos con fundido; cada uno, fondo opaco a 1/4 y plano medio a 1/2. */
    private void drawBackground(GuiGraphics g, int x1, int y1, int x2, int y2) {
        advanceThemes();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        for (int i = 0; i < layerTheme.size(); i++) {
            float a = layerAlpha.get(i);
            float eased = i == 0 ? 1f : a * a * (3f - 2f * a); // smoothstep: entra y sale suave
            drawTheme(g, layerTheme.get(i), eased, x1, y1, x2, y2);
        }
    }

    private void drawTheme(GuiGraphics g, Theme t, float alpha, int x1, int y1, int x2, int y2) {
        drawLayer(g, t.back, 0.25f, alpha, x1, y1, x2, y2);
        // El plano medio a 3/4: opaco robaba protagonismo a los nodos (filamentos casi blancos).
        drawLayer(g, t.mid, 0.5f, alpha * MID_ALPHA, x1, y1, x2, y2);
        if (!ClientConfig.skillTreeReducedFx()) {
            twinkle(g, t, alpha, x1, y1, x2, y2);
            spinStars(g, t, alpha, x1, y1, x2, y2);
        }
    }

    /**
     * Estrellas que titilan (F6): puntos de 1 px repartidos con una semilla fija por tema, que se
     * encienden y apagan cada uno a su ritmo. Por código y no en el PNG: el arte aprobado no se toca.
     */
    private void twinkle(GuiGraphics g, Theme t, float alpha, int x1, int y1, int x2, int y2) {
        long now = Util.getMillis();
        int sx = Math.round(panX * zoom() * 0.35f), sy = Math.round(panY * zoom() * 0.35f);
        int w = x2 - x1, h = y2 - y1;
        java.util.Random rnd = new java.util.Random(t.ordinal() * 7919L);
        for (int i = 0; i < 90; i++) {
            int px = x1 + Math.floorMod(rnd.nextInt(4096) - sx, Math.max(1, w));
            int py = y1 + Math.floorMod(rnd.nextInt(4096) - sy, Math.max(1, h));
            // Pulso lento y suave (nada de parpadeo seco): periodo de 2,5 a 6 s.
            double phase = rnd.nextDouble() * Math.PI * 2, speed = 400 + rnd.nextInt(550);
            boolean big = rnd.nextInt(6) == 0;
            double b = 0.5 + 0.5 * Math.sin(now / speed + phase);
            int a = (int) (alpha * 200 * b * b);
            if (a < 16) continue;
            int col = (a << 24) | t.star;
            g.fill(px, py, px + 1, py + 1, col);
            if (big && a > 90) { // las estrellas grandes sueltan un destello en cruz al encenderse
                int h2 = (a / 3) << 24 | t.star;
                g.fill(px - 1, py, px, py + 1, h2);
                g.fill(px + 1, py, px + 2, py + 1, h2);
                g.fill(px, py - 1, px + 1, py, h2);
                g.fill(px, py + 1, px + 1, py + 2, h2);
            }
        }
    }

    /**
     * Estrellas grandes que giran despacio y laten (petición del usuario 2026-10-22): cruz de cuatro
     * puntas con sus diagonales cortas, cuya inclinación avanza con el tiempo y cuyo brillo y largo
     * pulsan a su ritmo. Cada punto se redondea a píxel de GUI para que siga siendo pixel-art. Semilla
     * fija por tema; se mueven con el pan a un parallax intermedio entre fondo y plano medio.
     */
    private void spinStars(GuiGraphics g, Theme t, float alpha, int x1, int y1, int x2, int y2) {
        long now = Util.getMillis();
        int sx = Math.round(panX * zoom() * 0.4f), sy = Math.round(panY * zoom() * 0.4f);
        int w = Math.max(1, x2 - x1), h = Math.max(1, y2 - y1);
        java.util.Random rnd = new java.util.Random(t.ordinal() * 104729L + 17);
        for (int i = 0; i < 14; i++) {
            int px = x1 + Math.floorMod(rnd.nextInt(4096) - sx, w);
            int py = y1 + Math.floorMod(rnd.nextInt(4096) - sy, h);
            double phase = rnd.nextDouble() * Math.PI * 2;
            double pulse = 1800 + rnd.nextInt(2600);
            double turn = (rnd.nextBoolean() ? 1 : -1) * (9000 + rnd.nextInt(9000));
            int reach = 3 + rnd.nextInt(4);
            double b = 0.5 + 0.5 * Math.sin(now / pulse + phase);
            int a = (int) (alpha * (60 + 170 * b * b));
            if (a < 20) continue;
            int len = Math.max(2, (int) Math.round(reach * (0.55 + 0.45 * b)));
            double ang = now / turn * Math.PI * 2 + phase;
            int arm = (a << 24) | t.star;
            for (int k = 0; k < 4; k++) {
                double aa = ang + k * Math.PI / 2;
                for (int d = 1; d <= len; d++) {
                    int fade = (int) (a * (1.0 - 0.6 * d / (len + 1)));
                    g.fill(px + (int) Math.round(Math.cos(aa) * d), py + (int) Math.round(Math.sin(aa) * d),
                            px + (int) Math.round(Math.cos(aa) * d) + 1, py + (int) Math.round(Math.sin(aa) * d) + 1,
                            (fade << 24) | t.star);
                }
                // diagonal corta entre brazos
                double ad = aa + Math.PI / 4;
                int dx = (int) Math.round(Math.cos(ad) * 1.5), dy = (int) Math.round(Math.sin(ad) * 1.5);
                g.fill(px + dx, py + dy, px + dx + 1, py + dy + 1, ((a / 3) << 24) | t.star);
            }
            g.fill(px, py, px + 1, py + 1, (Math.min(255, a + 40) << 24) | 0xFFFFFF);
        }
    }

    private void drawLayer(GuiGraphics g, ResourceLocation tex, float parallax, float alpha,
                           int x1, int y1, int x2, int y2) {
        final int tile = SkillTreeArt.BG_TILE;
        // Sin deriva propia (el usuario se mareaba, 2026-10-21): el fondo solo se mueve cuando se
        // hace pan, con el parallax de cada capa. La vida la dan las estrellas que titilan en su sitio.
        int sx = Math.round(panX * zoom() * parallax), sy = Math.round(panY * zoom() * parallax);
        int startX = x1 + Math.floorMod(-sx, tile) - tile;
        int startY = y1 + Math.floorMod(-sy, tile) - tile;
        // Alfa por COLOR DE VÉRTICE y no con g.setColor + g.blit: con eso el fundido entre fondos no se
        // mezclaba (el color cambiaba de golpe; medido con SkillTreeShots «fade»). Ver docs/gui/gui-skill-trees.md.
        if (alpha <= 0.003f) return;
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        org.joml.Matrix4f m = g.pose().last().pose();
        com.mojang.blaze3d.vertex.BufferBuilder bb = com.mojang.blaze3d.vertex.Tesselator.getInstance()
                .begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int x = startX; x < x2; x += tile) {
            for (int y = startY; y < y2; y += tile) {
                bb.addVertex(m, x, y + tile, 0f).setUv(0f, 1f).setColor(1f, 1f, 1f, alpha);
                bb.addVertex(m, x + tile, y + tile, 0f).setUv(1f, 1f).setColor(1f, 1f, 1f, alpha);
                bb.addVertex(m, x + tile, y, 0f).setUv(1f, 0f).setColor(1f, 1f, 1f, alpha);
                bb.addVertex(m, x, y, 0f).setUv(0f, 0f).setColor(1f, 1f, 1f, alpha);
            }
        }
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(bb.buildOrThrow());
    }

    /**
     * Codo: horizontal hasta la mitad, vertical, horizontal hasta el hijo. 2 px de mundo; la
     * arista encendida lleva un halo translúcido a cada lado (la "constelación" de la referencia).
     */
    private void drawEdge(GuiGraphics g, float[] a, float[] b, int color, boolean lit) {
        int ax = Math.round(a[0] + NODE / 2f), ay = Math.round(a[1]) - 1;
        int bx = Math.round(b[0] - NODE / 2f), by = Math.round(b[1]) - 1;
        int mid = (ax + bx) / 2;
        if (lit) {
            int glow = (0x50 << 24) | (color & 0xFFFFFF);
            g.fill(ax, ay - 1, mid + 3, ay + 3, glow);
            g.fill(mid - 1, Math.min(ay, by) - 1, mid + 3, Math.max(ay, by) + 3, glow);
            g.fill(mid - 1, by - 1, bx, by + 3, glow);
        }
        g.fill(ax, ay, mid + 2, ay + 2, color);
        g.fill(mid, Math.min(ay, by), mid + 2, Math.max(ay, by) + 2, color);
        g.fill(mid, by, bx, by + 2, color);
    }

    private void drawNode(GuiGraphics g, Node n, boolean hovered) {
        float[] p = pos.get(n.id());
        if (p == null) return;
        Eval e = SkillTreeNodes.evaluate(mc.player, next(n));
        boolean owned = e.state() == State.OWNED || e.level() > 0 || merged(n) && disciplineOwned() > 0;
        Frame frame = frameOf(n);
        int accent = SkillTreeArt.accent(frame);
        int size = nodeSize(n);
        int x = Math.round(p[0] - size / 2f), y = Math.round(p[1] - size / 2f);
        boolean fx = !ClientConfig.skillTreeReducedFx();
        float reveal = revealProgress(n.id());

        // Resplandor suave (F6, «difuminar los cuadrados»): capas de alfa decreciente con las
        // esquinas recortadas en vez de un cuadrado plano detrás del marco.
        if (owned) softGlow(g, x, y, size, accent, 0x50);
        int tier = tierLevel(n);
        if (tier > 0 && (owned || e.state() == State.AVAILABLE)) {
            // Formas poderosas: el halo late, más fuerte y más rápido cuanto más alto el tier.
            int a = fx ? (int) (0x28 + tier * 0x14 * (0.5 + 0.5 * Math.sin(Util.getMillis() / (900.0 - tier * 180.0))))
                    : 0x30 + tier * 0x0C;
            softGlow(g, x - 1, y - 1, size, accent, a);
        }

        if (n.id().equals(confirming)) {
            ring(g, x - 2, y - 2, size + 4, pulse(CONFIRM_RING, 500L));
        } else if (n.id().equals(selected)) {
            ring(g, x - 2, y - 2, size + 4, SELECT_RING);
        } else if (e.state() == State.AVAILABLE) {
            ring(g, x - 2, y - 2, size + 4, pulse(AVAILABLE_RING, 1200L));
        }

        // Marco (oscurecido si no se posee) e icono (más oscuro cuanto más lejos esté).
        float fb = owned ? 1f : 0.55f;
        if (size == NODE) {
            SkillTreeArt.blitTinted(g, SkillTreeArt.FRAMES, x, y, frame.ordinal() * SkillTreeArt.FRAME_TEX,
                    ornate(n) ? SkillTreeArt.FRAME_TEX : 0, SkillTreeArt.FRAME_TEX, SkillTreeArt.FRAME_TEX,
                    SkillTreeArt.FRAMES_W, SkillTreeArt.FRAMES_H, fb, fb, fb * 1.05f, reveal);
        } else {
            SkillTreeArt.frame(g, frame, ornate(n), x, y, size, fb, fb, fb * 1.05f, reveal);
        }
        float ib = owned ? 1f : switch (e.state()) {
            case AVAILABLE, NEED_TP, NEED_MIND -> 0.8f;
            case CONDITION, NEED_REQS -> 0.55f;
            default -> 0.35f;
        };
        // Formas: textura propia > celda del atlas > icon_default del JSON > «?» (SkillTreeArt.formIcon). El resto de nodos, igual que siempre.
        SkillTreeArt.FormIcon formIcon = n.form() != null && n.kind() != Kind.ROOT ? SkillTreeArt.formIcon(n.form()) : null;
        int icon = formIcon != null ? formIcon.cell() : SkillTreeArt.iconIndex(n, att.getRace());
        // Pasiva de la raza: su icono vive en skill_icons.png (a color pleno, solo con el brillo del estado).
        int passiveIcon = n.kind() == Kind.PASSIVE ? SkillTreeArt.passiveIconIndex(att.getRace()) : -1;
        float ir = ib, ig = ib, ibl = ib;
        if (passiveIcon < 0 && icon == SkillTreeArt.UNKNOWN_ICON && (formIcon == null || formIcon.texture() == null)) {
            int tint = n.kind() == Kind.PASSIVE ? accent : SkillTreeArt.unknownTint(n);
            ir *= ((tint >> 16) & 0xFF) / 255f;
            ig *= ((tint >> 8) & 0xFF) / 255f;
            ibl *= (tint & 0xFF) / 255f;
        }
        if (undiscovered(n)) { ir = 0.06f; ig = 0.06f; ibl = 0.09f; }   // silueta: la forma existe, aún no se conoce
        int inset = (size - ICON) / 2;
        if (n.kind() == Kind.ROOT && mc.player != null) {
            // La Base es la cara de la SKIN del jugador (no la del modelo de su raza), pedido del usuario.
            net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, mc.player.getSkin(), x + inset, y + inset, ICON);
        } else if (n.kind() == Kind.TECHNIQUE) {
            // Icono de la técnica a sus 20 px (sin escalar), centrado en el nodo y con el brillo del estado.
            PhysicalTechnique t = PhysicalTechnique.byName(n.skill());
            if (t != null) {
                RenderSystem.enableBlend();
                g.setColor(ib, ib, ib, 1f);
                g.blit(ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID,
                        "textures/gui/technique_physical/" + t.id() + ".png"),
                        x + (size - TECH_ICON) / 2, y + (size - TECH_ICON) / 2, 0f, 0f, TECH_ICON, TECH_ICON, TECH_ICON, TECH_ICON);
                g.setColor(1f, 1f, 1f, 1f);
            }
        } else {
            if (passiveIcon >= 0) SkillTreeArt.skillIcon(g, passiveIcon, x + inset, y + inset, ib);
            else if (formIcon != null && formIcon.texture() != null) SkillTreeArt.customIcon(g, formIcon, x + inset, y + inset, ir, ig, ibl);
            else SkillTreeArt.icon(g, icon, x + inset, y + inset, ir, ig, ibl);
        }
        int veil = size - 8;
        if (hovered) g.fill(x + 4, y + 4, x + 4 + veil, y + 4 + veil, ZenkaiPalette.HOVER_VEIL);

        // Destellos que orbitan los marcos de tier alto (ULTRA el que más).
        if (fx && tier >= 2 && owned) sparkles(g, x, y, size, tier, accent, n.id().hashCode());

        // Revelado (F3): el nodo aparece con un destello que se abre y se apaga.
        if (reveal < 1f) {
            int grow = Math.round(reveal * 14f);
            int a = (int) (0xC0 * (1f - reveal));
            ring(g, x - 2 - grow, y - 2 - grow, size + 4 + grow * 2, (a << 24) | 0xFFFFFF);
            softGlow(g, x, y, size, 0xFFFFFF, (int) (0x90 * (1f - reveal)));
        }

        // Insignia de estado en la esquina inferior derecha.
        if (e.state() == State.LOCKED || e.state() == State.NEED_MASTER || e.state() == State.NEED_REQS) {
            SkillTreeArt.blit(g, SkillTreeArt.HUD, x + size - 8, y + size - 9, SkillTreeArt.LOCK_U,
                    SkillTreeArt.LOCK_V, SkillTreeArt.LOCK_W, SkillTreeArt.LOCK_H,
                    SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
        } else if (e.state() == State.CONDITION && !owned) {
            SkillTreeArt.blit(g, SkillTreeArt.HUD, x + size - 8, y + size - 9, SkillTreeArt.QUESTION_U,
                    SkillTreeArt.QUESTION_V, SkillTreeArt.QUESTION_W, SkillTreeArt.QUESTION_H,
                    SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
        }

        // Forma oculta de la rueda: una barra diagonal roja en la esquina superior derecha.
        if (wheelHidden(held(n))) {
            for (int i = 0; i < 9; i++) {
                int px = x + size - 11 + i, py = y + 2 + i;
                g.fill(px - 1, py - 1, px + 2, py + 2, 0xCC000000);
            }
            for (int i = 0; i < 9; i++) g.fill(x + size - 11 + i, y + 2 + i, x + size - 10 + i, y + 3 + i, 0xFFE05050);
        }

        // Progreso de un nodo con niveles (doctrinas, pasiva): barrita bajo el marco.
        int labelY = y + size + 2;
        boolean leveled = (n.kind() == Kind.LEVELED || n.kind() == Kind.PASSIVE) && e.maxLevel() > 1;
        if (leveled || merged(n)) {
            int w = size - 4;
            g.fill(x + 2, labelY, x + 2 + w, labelY + 2, 0xFF000000);
            float part = merged(n) ? disciplineOwned() / (float) discipline.size() : e.level() / (float) e.maxLevel();
            int filled = Math.round(w * Math.min(1f, part));
            if (filled > 0) g.fill(x + 2, labelY, x + 2 + filled, labelY + 2, accent);
            labelY += 3;
        }

        // Forma prestada (vistazo): barrita dorada bajo el marco que se vacía con el tiempo.
        int left = glimpseSecondsLeft(n);
        if (left > 0) {
            int w = size - 4;
            int total = Math.max(1, com.hmc.zenkai.config.ServerConfig.FORM_GLIMPSE_SECONDS.get());
            g.fill(x + 2, labelY, x + 2 + w, labelY + 2, 0xFF000000);
            g.fill(x + 2, labelY, x + 2 + Math.round(w * Math.min(1f, left / (float) total)), labelY + 2, 0xFFFFD060);
            labelY += 3;
        }

        if (zoom() >= 1f) labels.add(new Label(p[0], labelY, shortName(n), accent, owned));
    }

    /** Resplandor sin esquinas duras: tres marcos concéntricos de alfa decreciente, cada uno con
     *  las esquinas recortadas, alrededor del nodo, y un velo tenue detrás. */
    private static void softGlow(GuiGraphics g, int x, int y, int size, int rgb, int alpha) {
        if (alpha <= 0) return;
        for (int i = 3; i >= 1; i--) {
            int a = Math.max(0, Math.min(255, alpha * (4 - i) / 4));
            int c = (a << 24) | (rgb & 0xFFFFFF);
            int x1 = x - i, y1 = y - i, x2 = x + size + i, y2 = y + size + i;
            g.fill(x1 + i + 1, y1, x2 - i - 1, y1 + 1, c);
            g.fill(x1 + i + 1, y2 - 1, x2 - i - 1, y2, c);
            g.fill(x1, y1 + i + 1, x1 + 1, y2 - i - 1, c);
            g.fill(x2 - 1, y1 + i + 1, x2, y2 - i - 1, c);
        }
        g.fill(x, y, x + size, y + size, ((Math.min(255, alpha) / 2) << 24) | (rgb & 0xFFFFFF));
    }

    /** Píxeles brillantes que dan la vuelta al marco; más y más rápidos con el tier. */
    private static void sparkles(GuiGraphics g, int x, int y, int size, int tier, int rgb, int seed) {
        int count = tier * 2;
        double t = Util.getMillis() / (2600.0 - tier * 500.0);
        int per = 4 * (size + 2);
        for (int i = 0; i < count; i++) {
            int d = Math.floorMod((int) ((t + i / (double) count) * per) + seed, per);
            int sx, sy;
            if (d < size + 2) { sx = x - 1 + d; sy = y - 1; }
            else if (d < 2 * (size + 2)) { sx = x + size; sy = y - 1 + d - (size + 2); }
            else if (d < 3 * (size + 2)) { sx = x + size - (d - 2 * (size + 2)); sy = y + size; }
            else { sx = x - 1; sy = y + size - (d - 3 * (size + 2)); }
            g.fill(sx, sy, sx + 1, sy + 1, 0xFFFFFFFF);
            g.fill(sx - 1, sy, sx, sy + 1, (0x90 << 24) | (rgb & 0xFFFFFF));
        }
    }

    /** Intensidad de los efectos de un nodo según el tier de su forma (0 sin tier). */
    private static int tierLevel(Node n) {
        FormDef d = n.form() == null ? null : FormDef.get(n.form());
        if (d == null) return 0;
        return switch (d.tier()) {
            case GOD -> 1;
            case EVOLUTION -> 2;
            case ULTRA -> 3;
            default -> 0;
        };
    }


    /** Letrero pendiente de dibujar, con su ancla en coordenadas de mundo. */
    private record Label(float wx, float wy, Component name, int accent, boolean owned) {}

    private final List<Label> labels = new ArrayList<>();

    /**
     * Letreros con el nombre, en espacio de PANTALLA: con el zoom se mueven con su nodo pero la
     * letra no crece (a 2x salían enormes y se pisaban). A 0,5x no se leen y no se dibujan.
     */
    private void drawLabels(GuiGraphics g) {
        for (Label l : labels) {
            List<Component> lines = labelLines(l.name(), Math.round(COL * zoom()) - 4);
            int w = 0;
            for (Component line : lines) w = Math.max(w, this.font.width(line));
            w += 4;
            int h = lines.size() * 8 + 1;
            int lx = Math.round(toScreenX(l.wx()) - w / 2f);
            int ly = Math.round(toScreenY(l.wy()));
            g.fill(lx - 1, ly - 1, lx + w + 1, ly + h + 1,
                    (0xFF << 24) | darken(l.accent(), l.owned() ? 0.6f : 0.3f));
            g.fill(lx, ly, lx + w, ly + h, LABEL_BG);
            int ty = ly + 1;
            for (Component line : lines) {
                g.drawString(this.font, line, lx + (w - this.font.width(line)) / 2, ty,
                        l.owned() ? 0xFFFFFFFF : TIP_MUTED, false);
                ty += 8;
            }
        }
        labels.clear();
    }




    // ── Cadena de God Ki ─────────────────────────────────────────────────────

    /**
     * ¿Hay cadena? Mientras falte God Ki. Con la audiencia concedida (F5) queda HABILITADA: la
     * cadena se corre media columna a la derecha, God Ki asoma delante (se puede mirar, su
     * tooltip dice cómo conseguirlo) y lo divino sigue detrás.
     */
    private boolean computeSealed() {
        Node gk = byId.get(SkillTreeMigration.NODE_GOD_KI);
        boolean chained = gk != null && mc.player != null && pos.containsKey(gk.id())
                && SkillTreeNodes.evaluate(mc.player, gk).level() <= 0;
        chainEnabled = chained && att != null && att.hasGodKiAudience();
        return chained;
    }

    /** X de MUNDO por donde pasa la cadena. */
    private float chainWorldX() {
        float gx = pos.get(SkillTreeMigration.NODE_GOD_KI)[0];
        return chainEnabled ? gx + COL / 2f : gx;
    }

    /**
     * God Ki, lo que cuelga de él y cualquier nodo de su columna o más allá, mientras la cadena
     * está puesta: ni se dibuja ni se toca. Lo de la columna cubre a un hermano de God Ki (una
     * rama de datapack que cuelgue del mismo peldaño) que si no asomaría tras el velo.
     */
    private boolean behindChain(ResourceLocation id) {
        if (!sealed) return false;
        boolean godKi = SkillTreeMigration.NODE_GOD_KI.equals(id);
        if (godKi) return !chainEnabled;
        if (divine.contains(id)) return true;
        float[] p = pos.get(id);
        return p != null && p[0] >= chainWorldX();
    }

    private int chainX() {
        return Math.round(toScreenX(chainWorldX()));
    }

    /** De la cadena a la derecha el ratón no encuentra nada: es un muro, no un velo. */
    private boolean pastChain(double mx) {
        return sealed && mx >= chainX() - CHAIN_HALF;
    }

    /** Con la cadena puesta el lienzo no se lleva más allá de ella: se queda, como mucho, un
     *  poco a la derecha del centro. */
    @Override
    protected void clampPan() {
        if (!sealed) return;
        float max = chainWorldX() - CHAIN_STOP / zoom();
        if (panX > max) panX = max;
    }

    private boolean overSeal(double mx, double my) {
        if (!sealed || !inViewport(mx, my) || overHud(mx, my)) return false;
        int cy = Math.round(toScreenY(pos.get(SkillTreeMigration.NODE_GOD_KI)[1])) + (chainEnabled ? 18 : 0);
        return Math.abs(mx - chainX()) <= SkillTreeArt.SEAL_W / 4 + 1
                && Math.abs(my - cy) <= SkillTreeArt.SEAL_H / 4 + 1;
    }

    /** Lo único que enseña el sello: de quién es y que está sellado (nada de lo de detrás). */
    private void drawSealTooltip(GuiGraphics g, int mx, int my) {
        Node gk = byId.get(SkillTreeMigration.NODE_GOD_KI);
        List<TipLine> lines = List.of(new TipLine(nameOf(gk), TIP_NAME),
                new TipLine(Component.translatable(chainEnabled ? "screen.zenkai.skill_tree.chain_enabled"
                        : "screen.zenkai.skill_tree.sealed"), TIP_SPECIAL));
        drawTipBox(g, lines, -1f, -1, TIP_WRAP, mx, my);
    }

    /**
     * Cadena de God Ki (visual de F5 adelantado a F2b): mientras God Ki no está conseguido, la
     * cadena cruza el lienzo de arriba abajo por la columna de God Ki con el sello a su altura, y
     * a su derecha solo queda fondo velado: ni God Ki ni la parte divina se dibujan ni responden
     * al ratón, para ninguna raza (petición del usuario: que actúe como cadena de verdad). Va en
     * espacio de PANTALLA (no escala con el zoom: es arte de eslabones), anclada a la columna del
     * nodo y desplazándose con el pan vertical.
     */
    private void drawGodKiSeal(GuiGraphics g, int x1, int y1, int x2, int y2) {
        if (!sealed) return;
        float[] gp = pos.get(SkillTreeMigration.NODE_GOD_KI);
        int cx = chainX();
        if (cx < x2) g.fill(Math.max(x1, cx), y1, x2, y2, VEIL);
        // Habilitada: la cadena tiembla y se ve más tenue (ya se puede romper).
        if (chainEnabled) {
            if (!ClientConfig.skillTreeReducedFx()) cx += (int) Math.round(Math.sin(Util.getMillis() / 70.0) * 0.8);
            g.setColor(1f, 1f, 1f, 0.75f);
        }

        // Eslabones: los de canto primero, los de frente encima (asoman por su hueco).
        int linkW = SkillTreeArt.LINK_W / 2;
        int step = 12;
        int phase = Math.floorMod(Math.round(toScreenY(0)), step * 2);
        for (int pass = 0; pass < 2; pass++) {
            for (int y = y1 - step * 2 + phase + (pass == 0 ? step : 0); y < y2; y += step * 2) {
                if (pass == 0) {
                    SkillTreeArt.blit(g, SkillTreeArt.HUD, cx - SkillTreeArt.LINK_SIDE_W / 4f, y,
                            SkillTreeArt.LINK_SIDE_U, SkillTreeArt.LINK_V, SkillTreeArt.LINK_SIDE_W,
                            SkillTreeArt.LINK_H, SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
                } else {
                    SkillTreeArt.blit(g, SkillTreeArt.HUD, cx - linkW / 2f, y, SkillTreeArt.LINK_U,
                            SkillTreeArt.LINK_V, SkillTreeArt.LINK_W, SkillTreeArt.LINK_H,
                            SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
                }
            }
        }
        int sy = Math.round(toScreenY(gp[1]));
        if (chainEnabled) sy += 18; // el sello se aparta: God Ki queda a la vista delante
        SkillTreeArt.blit(g, SkillTreeArt.HUD, cx - SkillTreeArt.SEAL_W / 4f, sy - SkillTreeArt.SEAL_H / 4f,
                SkillTreeArt.SEAL_U, SkillTreeArt.SEAL_V, SkillTreeArt.SEAL_W, SkillTreeArt.SEAL_H,
                SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
        g.setColor(1f, 1f, 1f, 1f);
    }

    // ── Placas de TP/MND y botones (dentro del lienzo) ───────────────────────


    private Component longPlateText() {
        return Component.translatable(ClientConfig.alwaysLongTransform() ? "screen.zenkai.skill_tree.always_long_on"
                : "screen.zenkai.skill_tree.always_long_off");
    }

    /** Rectángulo {x, y, ancho, alto} de la placa de la secuencia larga: abajo a la izquierda del visor. */
    private int[] longPlateRect() {
        return new int[]{vpLeft() + 4, vpBottom() - 4 - PLATE_H, plateWidth(longPlateText()), PLATE_H};
    }

    private boolean overLongPlate(double mx, double my) {
        int[] r = longPlateRect();
        return !chronicleOpen && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    private Component mindText() {
        return att == null ? Component.empty() : Component.translatable("screen.zenkai.physical.mnd_free",
                MindBudget.free(att), MindBudget.total(att));
    }


    private void drawHeader(GuiGraphics g) {
        int x = vpLeft() + 4, y = vpTop() + 5;
        x += drawPlate(g, x, y, tpText(), ZenkaiPalette.TP_ON_DARK) + 4;
        int free = MindBudget.free(att);
        drawPlate(g, x, y, mindText(), free < 0 ? ZenkaiPalette.DENIED : ZenkaiPalette.MIND_ON_DARK);
        // Interruptor de la secuencia larga (preferencia de este cliente), abajo a la izquierda: la cabecera no tiene sitio.
        if (!chronicleOpen) {
            int[] r = longPlateRect();
            drawPlate(g, r[0], r[1], longPlateText(), ClientConfig.alwaysLongTransform() ? ZenkaiPalette.OK : TIP_MUTED);
        }
        // Platos redondos detrás de la lupa y del botón de centrar (los widgets van encima).
        for (int bx : new int[]{zoomBtnX(), centerBtnX()}) {
            SkillTreeArt.blit(g, SkillTreeArt.HUD, bx - (BTN_PLATE - ICON_BTN) / 2f, btnY() - (BTN_PLATE - ICON_BTN) / 2f,
                    SkillTreeArt.BUTTON_U, SkillTreeArt.BUTTON_V, SkillTreeArt.BUTTON_TEX, SkillTreeArt.BUTTON_TEX,
                    SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
        }
        // Y el de la crónica / volver, abajo a la derecha (espejo de la lupa).
        SkillTreeArt.blit(g, SkillTreeArt.HUD, zoomBtnX() - (BTN_PLATE - ICON_BTN) / 2f,
                chronicleBtnY() - (BTN_PLATE - ICON_BTN) / 2f,
                SkillTreeArt.BUTTON_U, SkillTreeArt.BUTTON_V, SkillTreeArt.BUTTON_TEX, SkillTreeArt.BUTTON_TEX,
                SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
    }

    /** Escape en la crónica vuelve al árbol en vez de cerrar la pantalla. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && chronicleOpen && !(tutorial != null && tutorial.active())) {
            closeChronicle();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** Placa de tres trozos (izquierda, centro repetido, derecha) con su texto. */
    private int drawPlate(GuiGraphics g, int x, int y, Component text, int color) {
        int w = plateWidth(text);
        int piece = SkillTreeArt.PLATE_PIECE / 2;
        SkillTreeArt.blit(g, SkillTreeArt.HUD, x, y, SkillTreeArt.PLATE_U, SkillTreeArt.PLATE_V,
                SkillTreeArt.PLATE_PIECE, SkillTreeArt.PLATE_H, SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
        for (int mx = x + piece; mx < x + w - piece; mx += piece) {
            int cut = Math.min(piece, x + w - piece - mx);
            SkillTreeArt.blit(g, SkillTreeArt.HUD, mx, y, SkillTreeArt.PLATE_U + SkillTreeArt.PLATE_PIECE,
                    SkillTreeArt.PLATE_V, cut * 2, SkillTreeArt.PLATE_H, SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
        }
        SkillTreeArt.blit(g, SkillTreeArt.HUD, x + w - piece, y, SkillTreeArt.PLATE_U + 2 * SkillTreeArt.PLATE_PIECE,
                SkillTreeArt.PLATE_V, SkillTreeArt.PLATE_PIECE, SkillTreeArt.PLATE_H, SkillTreeArt.HUD_W, SkillTreeArt.HUD_H);
        g.drawString(this.font, text, x + 5, y + 3, color, true);
        return w;
    }

    // ── Tooltip del nodo ─────────────────────────────────────────────────────


    /**
     * Tooltip propio (no el vanilla): lleva la barra de maestría. Contiene lo que antes iba en
     * el panel inferior: estado, coste, números de la forma y su maestría, y la confirmación de
     * compra.
     */
    private void drawTooltip(GuiGraphics g, Node n, int mx, int my) {
        Node next = next(n);
        Eval e = SkillTreeNodes.evaluate(mc.player, next);
        List<TipLine> lines = new ArrayList<>();
        Component level = merged(n) ? Component.translatable("screen.zenkai.skill_tree.level", disciplineOwned(), discipline.size())
                : (n.kind() == Kind.LEVELED || n.kind() == Kind.PASSIVE) && e.maxLevel() > 1
                ? Component.translatable("screen.zenkai.skill_tree.level", e.level(), e.maxLevel())
                : null;
        Component title = merged(n) ? Component.translatable("skill_tree.zenkai.node.discipline") : nameOf(n);
        lines.add(new TipLine((level == null ? title.copy() : title.copy().append("  ").append(level))
                .withStyle(net.minecraft.ChatFormatting.BOLD), TIP_NAME));
        lines.add(new TipLine(e.state() == State.OWNED
                ? Component.literal("\u2714 ").append(stateLine(next, e)) : stateLine(next, e), stateColor(e.state())));
        // Qué grado se compra: el estado de arriba habla de él, no del que ya se tiene.
        if (merged(n) && e.state() != State.OWNED) {
            lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.next_grade", nameOf(next)), TIP_MUTED));
        }
        // Descubrimiento de formas: desconocida, prestada (con su cuenta atrás) o descubierta (con su descuento).
        if (n.form() != null && n.kind() == Kind.FORM && e.state() != State.OWNED && FormGlimpse.isGlimpseForm(n.form())) {
            int left = glimpseSecondsLeft(n);
            if (left > 0) {
                lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.glimpse_on",
                        String.format("%d:%02d", left / 60, left % 60)), 0xFFFFD060));
            }
            double disc = FormGlimpse.discount(att, n.form());
            if (disc > 0) {
                lines.add(new TipLine(Component.translatable(disc >= FormGlimpse.DISCOUNT_RAGE
                        ? "screen.zenkai.skill_tree.discovered_rage" : "screen.zenkai.skill_tree.discovered",
                        Math.round(disc * 100)), ZenkaiPalette.OK));
            } else if (att == null || !att.flags().isDiscovered(n.form().toString())) {
                // Solo las vías que la forma declara de verdad: SSJ1 solo por furia; SSJ3, Golden y Black solo entrenando la anterior.
                boolean byHold = FormGlimpse.viaOf(n.form(), SkillTreeData.GLIMPSE_HOLD);
                FormDef fd = FormDef.get(n.form());
                Component parentName = fd == null || fd.parent() == null ? Component.empty()
                        : Component.translatable(FormDef.nameKey(fd.parent()));
                String key = byHold && FormGlimpse.viaOf(n.form(), SkillTreeData.GLIMPSE_RAGE) ? "both" : byHold ? "hold"
                        : FormGlimpse.viaOf(n.form(), SkillTreeData.GLIMPSE_FUSION) ? "fusion" : "rage";
                if (byHold && FormGlimpse.holdDiscount(n.form()) <= 0) key += "_full";   // entrenando: a precio completo
                for (var seq : this.font.split(Component.translatable("screen.zenkai.skill_tree.undiscovered_tip." + key, parentName,
                        Math.round(FormGlimpse.minMastery(n.form()))), TIP_WRAP)) {
                    lines.add(new TipLine(seqToComponent(seq), TIP_MUTED));
                }
            }
        }
        // Forma de un datapack de addon: de qué pack viene (dos autores pueden colgar ramas del mismo padre).
        if (n.form() != null && !com.hmc.zenkai.Zenkai.MOD_ID.equals(n.form().getNamespace())) {
            lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.source", n.form().getNamespace()), TIP_HINT));
        }
        if (n.kind() == Kind.PASSIVE) addPassiveLines(lines, e);
        if (n.kind() == Kind.TECHNIQUE) {
            PhysicalTechnique t = PhysicalTechnique.byName(n.skill());
            if (t != null) {
                for (Component c : com.hmc.zenkai.client.gui.TechniqueTips.body(t.nameKey(), t.descKey())) lines.add(new TipLine(c, TIP_BODY));
            }
        }
        if (SkillTreeMigration.NODE_SATIETY.equals(n.id()) && mc.player != null) {
            for (Component c : com.hmc.zenkai.client.gui.TechniqueTips.satiety(mc.player)) lines.add(new TipLine(c, TIP_BODY));
        }
        if (SkillTreeMigration.NODE_NAMEK_FUSION.equals(n.id())) {
            for (Component c : com.hmc.zenkai.client.gui.TechniqueTips.fusion(e.level())) lines.add(new TipLine(c, TIP_BODY));
        }
        if (SkillTreeMigration.NODE_ARCOSIAN_POWER.equals(n.id()) && e.level() > 0) addPowerPointLines(lines);

        // Requisitos tipo advancement (F3): verde lo cumplido, rojo (con su aspa) lo que falta.
        var reqs = SkillTreeNodes.requirementLines(mc.player, next);
        if (reqs.size() > 1) lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.requires"), TIP_MUTED));
        for (SkillTreeNodes.ReqLine r : reqs) {
            int color = r.met() ? ZenkaiPalette.OK : ZenkaiPalette.ERROR;
            Component text = Component.literal(r.met() ? "" : "\u2718 ").append(r.text())
                    .withStyle(s -> s.withColor(color & 0xFFFFFF));
            lines.add(new TipLine(reqs.size() > 1 ? text : Component.translatable("screen.zenkai.skill_tree.requires")
                    .append(" ").append(text), TIP_MUTED));
        }
        if (SkillTreeMigration.NODE_GOD_KI.equals(n.id()) && e.state() != State.OWNED) addGodKiLines(lines);

        float mastery = -1f;
        Node held = held(n);
        ResourceLocation form = masteryForm(held);
        if (form != null) mastery = addMasteryLines(lines, held, form);
        boolean dominion = SkillTreeMigration.NODE_GOD_KI.equals(n.id()) && e.state() == State.OWNED;
        if (dominion) mastery = addDominionLine(lines);
        int barAfter = lines.size();
        if (dominion) addDominionPerks(lines, mastery);

        // Pista con humor (F3): visible desde el inicio en los nodos con candado; los secretos
        // solo llegan aquí ya revelados.
        String hint = dominion ? null : hintKey(n);   // con God Ki ya roto manda el Dominio
        if (hint != null) {
            for (var seq : this.font.split(Component.translatable(hint).withStyle(net.minecraft.ChatFormatting.ITALIC), TIP_WRAP)) {
                lines.add(new TipLine(seqToComponent(seq), TIP_HINT));
            }
        }

        if (n.id().equals(confirming)) {
            lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.confirm"), CONFIRM_RING));
        } else if (e.purchasable()) {
            lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.buy"), ZenkaiPalette.OK));
        }
        if (held.form() != null && mc.player != null && FormAccess.usable(mc.player, held.form())) {
            lines.add(new TipLine(Component.translatable(wheelHidden(held) ? "screen.zenkai.skill_tree.wheel_hint_hidden"
                    : "screen.zenkai.skill_tree.wheel_hint"), TIP_MUTED));
        }
        drawTipBox(g, lines, mastery, barAfter, TIP_WRAP, mx, my);
    }

    /** Clave de la pista del nodo si el idioma la tiene (God Ki cambia de pista al habilitarse). */
    private @Nullable String hintKey(Node n) {
        String key = SkillTreeData.hintKey(n.id());
        if (SkillTreeMigration.NODE_GOD_KI.equals(n.id()) && chainEnabled) key = key + "_enabled";
        return Language.getInstance().has(key) ? key : null;
    }

    private static Component seqToComponent(net.minecraft.util.FormattedCharSequence seq) {
        StringBuilder sb = new StringBuilder();
        seq.accept((i, style, cp) -> { sb.appendCodePoint(cp); return true; });
        return Component.literal(sb.toString()).withStyle(net.minecraft.ChatFormatting.ITALIC);
    }

    /** Pasiva de raza (F4): qué hace a su nivel actual y qué hará en el siguiente, con los
     *  números reales de su curva. */
    /** Power Points del arcosiano en cifras (en la HUD solo se ve el porcentaje): tanque actual / máximo y cómo se carga y se gasta. */
    private void addPowerPointLines(List<TipLine> lines) {
        double max = com.hmc.zenkai.event.tick.ArcosianPowerSystem.ppMax(mc.player);
        if (max <= 0.0) return;
        double pp = att == null ? 0.0 : Math.min(max, att.getArcosianPp());
        lines.add(new TipLine(Component.translatable("skill_tree.zenkai.pp.tank",
                Math.round(pp), Math.round(max), Math.round(pp / max * 100.0)), ZenkaiPalette.OK));
        for (var seq : this.font.split(Component.translatable("skill_tree.zenkai.pp.how"), TIP_WRAP)) {
            lines.add(new TipLine(seqToComponent(seq), TIP_MUTED));
        }
    }

    /** Dominio divino: la cifra; debajo va la barra. */
    private float addDominionLine(List<TipLine> lines) {
        double d = com.hmc.zenkai.feature.forms.DivineDominion.of(att);
        lines.add(new TipLine(Component.translatable("skill_tree.zenkai.divine_dominion"), TIP_BODY,
                Component.empty(), 0, Component.literal(f1(d) + "%"), d >= 100.0 ? ZenkaiPalette.MAXED : ZenkaiPalette.VALUE));
        return (float) d;
    }

    /** Qué da el Dominio divino en cada escalón (en verde lo ya conseguido) y cómo sube. */
    private void addDominionPerks(List<TipLine> lines, float d) {
        for (int step : new int[]{25, 50, 100}) {
            boolean got = d >= step;
            boolean first = true;
            for (var seq : this.font.split(Component.translatable("skill_tree.zenkai.divine_dominion." + step), TIP_WRAP - 12)) {
                lines.add(new TipLine(Component.literal(first ? (got ? "\u2714 " : "\u2022 ") : "   ").append(plain(seq)), got ? ZenkaiPalette.OK : TIP_MUTED));
                first = false;
            }
        }
        if (d >= 100f) return;
        for (var seq : this.font.split(Component.translatable("skill_tree.zenkai.divine_dominion.how"), TIP_WRAP)) {
            lines.add(new TipLine(seqToComponent(seq), TIP_BODY));
        }
    }

    private static Component plain(net.minecraft.util.FormattedCharSequence seq) {
        return seqToComponent(seq).copy().withStyle(s -> s.withItalic(false));
    }

    private void addPassiveLines(List<TipLine> lines, Eval e) {
        Race race = att.getRace();
        lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.passive.now"), TIP_BODY));
        addPassiveEffects(lines, race, e.level(), TIP_BODY);
        Component cooldown = com.hmc.zenkai.client.gui.RacePassiveText.zenkaiCooldownLine(mc.player);
        if (cooldown != null) lines.add(new TipLine(cooldown, ZenkaiPalette.OK));
        if (e.level() < e.maxLevel()) {
            lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.passive.next"), ZenkaiPalette.VALUE));
            addPassiveEffects(lines, race, e.level() + 1, ZenkaiPalette.VALUE);
        }
    }

    /** Un efecto por línea (texto de {@code RacePassiveText}), partido al ancho del tooltip. */
    private void addPassiveEffects(List<TipLine> lines, Race race, int level, int color) {
        for (Component effect : com.hmc.zenkai.client.gui.RacePassiveText.lines(race, level)) {
            for (var seq : this.font.split(effect, TIP_WRAP)) {
                lines.add(new TipLine(seqToComponent(seq), color));
            }
        }
    }

    /** Pinta el icono de la pasiva de la raza (16 px de GUI, celda de 32 texeles a 1:1) para otras pantallas,
     *  p. ej. el selector de raza. No pinta nada si la raza aún no tiene celda. */
    public static void drawRacePassiveIcon(GuiGraphics g, Race race, int x, int y) {
        int idx = SkillTreeArt.passiveIconIndex(race);
        if (idx >= 0) SkillTreeArt.skillIcon(g, idx, x, y, 1f);
    }

    /** God Ki sin conseguir: las tres vías (§5) y en cuál está el jugador. */
    private void addGodKiLines(List<TipLine> lines) {
        boolean audience = att.hasGodKiAudience();
        lines.add(new TipLine(Component.literal(audience ? "\u2714 " : "\u2718 ")
                .append(Component.translatable("skill_tree.zenkai.req.flag.god_ki_audience")),
                audience ? ZenkaiPalette.OK : ZenkaiPalette.ERROR));
        lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.god_ki.via_trial"), TIP_SPECIAL));
        lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.god_ki.via_ritual",
                com.hmc.zenkai.config.ServerConfig.godKiRitualParticipants()), TIP_SPECIAL));
    }

    /** Forma cuya maestría se enseña en el tooltip del nodo (la doctrina de Mystic ES su forma). */
    private static @Nullable ResourceLocation masteryForm(Node n) {
        if (n.kind() == Kind.FORM) return n.form();
        if (SkillTreeMigration.NODE_POTENTIAL_UNLOCK.equals(n.id())) return FormIds.POTENTIAL_UNLOCK;
        return null;
    }

    /**
     * Lo que antes era una fila de la pestaña MASTERY: multiplicador y drenaje actual → al 100 %,
     * tiempo de transformación, y la maestría con su barra. Sin poseerla se enseñan igual los
     * números (es lo que dará), pero no la maestría. Devuelve la maestría si hay que pintar la
     * barra, o -1.
     */
    private float addMasteryLines(List<TipLine> lines, Node n, ResourceLocation formId) {
        PlayerFormAttachment form = mc.player.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        float m = form.getFormMastery(formId);
        boolean owned = SkillTreeNodes.owned(mc.player, n) || SkillTreeNodes.evaluate(mc.player, n).level() > 0;
        // Tabla «ahora / dominada»: una fila por dato, para no descifrar flechas.
        if (FormIds.POTENTIAL_UNLOCK.equals(formId)) {
            double ceiling = form.getPuCeiling();
            addTableHeader(lines);
            lines.add(tableRow("multiplier", multiplier(PotentialUnlock.statPercent(ceiling, m)),
                    multiplier(ceiling * PotentialUnlock.MASTERY_CEIL_FACTOR), ZenkaiPalette.OK));
            lines.add(tableRow("drain", "0 ki/s", "0 ki/s", ZenkaiPalette.MAXED));
        } else {
            FormDef d = FormDef.get(formId);
            if (d == null) return -1f;
            addTableHeader(lines);
            // Con la escala universal de la raza (F8): UI/UE/Beast rinden según el techo de cada raza.
            lines.add(tableRow("multiplier", multiplier(d.statPercent(att.getRace(), m)),
                    multiplier(d.statPercentMastered(att.getRace())), ZenkaiPalette.OK));
            lines.add(tableRow("drain", ZenkaiNumbers.format(d.kiDrainPerSecond(m, att)) + " ki/s",
                    ZenkaiNumbers.format(d.kiDrainPerSecond(100.0, att)) + " ki/s", ZenkaiPalette.MAXED));
            if (owned && d.holdTicks() > 0) {
                double mastered = Math.max(1, Math.round(d.holdTicks() * PlayerFormAttachment.MASTERED_HOLD_FACTOR));
                lines.add(tableRow("time", f1(form.holdTicksFor(d) / 20.0) + " s", f1(mastered / 20.0) + " s",
                        ZenkaiPalette.SECTION_TRAINING));
            }
        }
        if (!owned) return -1f;
        int color = m >= 100f ? ZenkaiPalette.MAXED : ZenkaiPalette.VALUE;
        lines.add(new TipLine(Component.translatable("screen.zenkai.skill_tree.form.mastery"), TIP_BODY,
                Component.empty(), 0, Component.literal(f1(m) + "%"), color));
        return m;
    }

    private void addTableHeader(List<TipLine> lines) {
        lines.add(new TipLine(Component.empty(), TIP_MUTED,
                Component.translatable("screen.zenkai.skill_tree.form.now"), TIP_MUTED,
                Component.translatable("screen.zenkai.skill_tree.form.mastered"), TIP_NAME));
    }

    private static TipLine tableRow(String key, String now, String mastered, int masteredColor) {
        return new TipLine(Component.translatable("screen.zenkai.skill_tree.form." + key), TIP_MUTED,
                Component.literal(now), TIP_BODY, Component.literal(mastered), masteredColor);
    }

    private static String multiplier(double percent) {
        return "x" + ZenkaiNumbers.fmt2(1.0 + percent);
    }

    /**
     * Descubrimiento de formas (FormGlimpse): una forma por descubrir que el jugador ni posee ni ha visto aún se dibuja como
     * SILUETA y sin nombre (queda la pista). Con el vistazo o la furia pasa a «descubierta»: nombre, icono y precio rebajado.
     */
    private boolean undiscovered(Node n) {
        if (n.form() == null || n.kind() != Kind.FORM || att == null || !FormGlimpse.isGlimpseForm(n.form())) return false;
        if (SkillTreeNodes.owned(mc.player, n)) return false;
        return !att.flags().isDiscovered(n.form().toString());
    }

    /** Segundos que le quedan al préstamo de esta forma (0 si no la lleva prestada). */
    private int glimpseSecondsLeft(Node n) {
        if (n.form() == null || att == null || mc.level == null) return 0;
        var f = att.flags();
        if (!f.getGlimpseForm().equals(n.form().toString())) return 0;
        return (int) Math.max(0L, (f.getGlimpseUntil() - mc.level.getGameTime() + 19L) / 20L);
    }

    private Component nameOf(Node n) {
        if (undiscovered(n)) return Component.translatable("screen.zenkai.skill_tree.undiscovered");
        if (n.kind() == Kind.ROOT) {
            Race r = att.getRace();
            return Component.translatable("screen.zenkai.skill_tree.root",
                    Component.translatable("screen.zenkai.race." + r.name().toLowerCase(Locale.ROOT)));
        }
        if (n.kind() == Kind.PASSIVE) return Component.translatable(RacePassives.nameKey(att.getRace()));
        if (n.form() != null) return Component.translatable(FormDef.nameKey(n.form()));
        if (n.kind() == Kind.TECHNIQUE) return Component.translatable("physical.zenkai." + n.skill());
        SkillDef def = n.skill() == null ? null : SkillDef.get(n.skill());
        return def == null ? Component.literal(n.id().toString()) : Component.translatable(def.nameKey());
    }

    /** Letrero bajo el nodo: la raíz se llama "Base" a secas (el nombre largo va en el tooltip). */
    private Component shortName(Node n) {
        if (n.kind() == Kind.ROOT) return Component.translatable("form.zenkai.base");
        if (merged(n)) return Component.translatable("skill_tree.zenkai.node.discipline");
        // En el lienzo manda el nombre corto ({@code form.<ns>.<id>.short}): «SSJ2» en vez de «Súper…».
        if (n.form() != null && !undiscovered(n)) {
            String key = FormDef.nameKey(n.form()) + ".short";
            if (net.minecraft.client.resources.language.I18n.exists(key)) return Component.translatable(key);
        }
        return nameOf(n);
    }

    private Component stateLine(Node n, Eval e) {
        return switch (e.state()) {
            case OWNED -> Component.translatable(n.kind() == Kind.LEVELED || n.kind() == Kind.PASSIVE
                    ? "screen.zenkai.skill_tree.state.maxed" : "screen.zenkai.skill_tree.state.owned");
            case AVAILABLE -> Component.translatable("screen.zenkai.skill_tree.state.available",
                    ZenkaiNumbers.format(e.cost()), e.mindDelta());
            case NEED_TP -> Component.translatable("screen.zenkai.skill_tree.state.need_tp",
                    ZenkaiNumbers.format(e.cost()));
            case NEED_MIND -> Component.translatable("screen.zenkai.skill_tree.state.need_mind", e.mindDelta(),
                    ZenkaiNumbers.format(e.cost()));
            case NEED_MASTER -> Component.translatable("screen.zenkai.skill_tree.state.need_master", mastersOf(e));
            case NEED_REQS -> Component.translatable("screen.zenkai.skill_tree.state.need_reqs");
            case LOCKED -> Component.translatable("screen.zenkai.skill_tree.state.locked");
            case CONDITION -> conditionLine(n);
        };
    }

    private Component conditionLine(Node n) {
        if (SkillTreeMigration.NODE_GOD_KI.equals(n.id())) {
            return Component.translatable(chainEnabled ? "screen.zenkai.skill_tree.state.condition_god_ki_enabled"
                    : "screen.zenkai.skill_tree.state.condition_god_ki");
        }
        SkillTreeData data = SkillTreeData.get(n.id());
        if (data != null && data.hasSpecialVia() && !data.purchasableWithTp()) {
            return Component.translatable("screen.zenkai.skill_tree.state.condition_via."
                    + data.acquisition().iterator().next());
        }
        if (n.form() != null && FormGlimpse.viaOf(n.form(), SkillTreeData.GLIMPSE_RAGE)) {
            return Component.translatable("screen.zenkai.skill_tree.state.condition_via."
                    + (FormGlimpse.viaOf(n.form(), SkillTreeData.GLIMPSE_HOLD) ? "both" : "rage"));
        }
        if (FormIds.OOZARU.equals(n.form())) {
            return Component.translatable("screen.zenkai.skill_tree.state.condition_oozaru");
        }
        if (n.form() != null) {
            int lvl = SkillTreeNodes.doctrineLevelFor(n.form());
            Node parent = n.parent() == null ? null : byId.get(n.parent());
            if (lvl > 0) {
                // La doctrina es el nodo raíz de esta rama (Sign cuelga de UI, UI de Sign).
                Node doctrine = parent;
                while (doctrine != null && doctrine.kind() != Kind.LEVELED) {
                    doctrine = doctrine.parent() == null ? null : byId.get(doctrine.parent());
                }
                if (doctrine != null) {
                    return Component.translatable("screen.zenkai.skill_tree.state.condition_doctrine",
                            nameOf(doctrine), lvl);
                }
            }
        }
        return Component.translatable("screen.zenkai.skill_tree.state.condition");
    }

    private static Component mastersOf(Eval e) {
        SkillDef def = e.skill() == null ? null : SkillDef.get(e.skill());
        if (def == null || def.masters() == null || def.masters().isEmpty()) return Component.literal("?");
        var out = Component.empty();
        for (int i = 0; i < def.masters().size(); i++) {
            if (i > 0) out.append(", ");
            out.append(Component.translatable("master.zenkai." + def.masters().get(i)));
        }
        return out;
    }

    private static int stateColor(State s) {
        return switch (s) {
            case OWNED -> ZenkaiPalette.OK;
            case AVAILABLE -> ZenkaiPalette.VALUE;
            case NEED_TP, NEED_MIND, NEED_REQS -> ZenkaiPalette.ERROR;
            case NEED_MASTER, CONDITION -> TIP_SPECIAL;
            case LOCKED -> TIP_MUTED;
        };
    }

    private static String f1(double d) { return String.format(Locale.ROOT, "%.1f", d); }
}
