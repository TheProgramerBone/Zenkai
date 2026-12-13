package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Base de las pantallas de MÁQUINA: banco de scouter hoy, y lo que venga cuando el mod tenga
 * energía, cápsulas o procesado. Es a la familia tecnológica lo que ZenkaiPanelScreen es a la
 * familia de personaje.
 * QUÉ APORTA, y por qué no es una clase vacía con un blit dentro:
 *   - centrado y tamaño de panel únicos (256x256), para que dos máquinas no elijan distinto;
 *   - título sobre la placa oscura de cabecera, con el cian y la sombra ya decididos;
 *   - barra de progreso, indicador de segmentos y piloto, que es exactamente el vocabulario
 *     que repite cualquier máquina y que hoy cada pantalla se dibujaría a mano con g.fill;
 *   - tooltip con ICONO de ítem por línea. Vanilla no puede: renderComponentTooltip solo pinta
 *     texto y la ruta con iconos (renderTooltipInternal + ClientTooltipComponent) es privada.
 * NO trae layout: dónde va el slot o la lista es de cada máquina, porque va pegado a su
 * textura de fondo. Lo que sí es común es cómo se dibuja cada pieza.
 * REPARTO DEL RENDER (importa, porque el orden de vanilla no es obvio):
 *   renderBg()      → el fondo. Coordenadas ABSOLUTAS (leftPos/topPos incluidos).
 *   renderLabels()  → entero el contenido. La matriz ya está trasladada al panel, así que aquí
 *                     las coordenadas son LOCALES... pero el ratón que llega sigue siendo
 *                     ABSOLUTO. De ahí los helpers localMouseX/Y.
 *   renderFloating()→ lo que va por encima de completo, tooltips incluidos. Absolutas otra vez.
 */
public abstract class TechPanelScreen<M extends AbstractContainerMenu>
        extends AbstractContainerScreen<M> {

    public static final int PANEL_W = 256;
    public static final int PANEL_H = 256;

    /** Piloto de la familia: atlas de 32x16, dos celdas de 16x16 (apagado, encendido). */
    protected static final ResourceLocation LED =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/tech_led.png");
    protected static final int LED_SIZE = 16;

    protected TechPanelScreen(M menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
    }

    /** Fondo de esta máquina. 256x256, con los pozos y las zonas ya pintados. */
    protected abstract ResourceLocation background();

    @Override
    protected void init() {
        super.init();
        this.leftPos = (this.width - PANEL_W) / 2;
        this.topPos = (this.height - PANEL_H) / 2;
    }

    @Override
    protected void renderBg(@NotNull GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 1f);
        g.blit(background(), leftPos, topPos, 0, 0, PANEL_W, PANEL_H, PANEL_W, PANEL_H);
        drawSideTabs(g, mouseX, mouseY);
        drawSlotGhosts(g);
    }

    /**
     * Silueta de una ranura de máquina vacía (2026-11-24, como los iconos de ranura de Curios del mod y el escudo o la
     * armadura vacíos del inventario vanilla; PNG de tools/gen_slot_icons.py): {@code handlerIndex} es la ranura de la máquina; null = sin icono. Se dibuja en renderBg, o sea DEBAJO
     * de los ítems y del resalte, y desaparece al poner algo.
     */
    @org.jetbrains.annotations.Nullable
    protected ResourceLocation slotGhost(int handlerIndex) { return null; }

    /** Igual con la ranura entera, para pantallas donde dos handlers repiten índice (cámara de gravedad). */
    @org.jetbrains.annotations.Nullable
    protected ResourceLocation slotGhost(net.minecraft.world.inventory.Slot slot) { return slotGhost(slot.getSlotIndex()); }

    /** Líneas que se añaden al tooltip del ítem de una ranura (p. ej. el bonus actual de una mejora). Por defecto, ninguna. */
    protected List<Component> slotBoostLines(net.minecraft.world.inventory.Slot slot) { return List.of(); }

    @Override
    protected List<Component> getTooltipFromContainerItem(net.minecraft.world.item.ItemStack stack) {
        List<Component> tip = new java.util.ArrayList<>(super.getTooltipFromContainerItem(stack));
        if (hoveredSlot != null && hoveredSlot.getItem() == stack) tip.addAll(slotBoostLines(hoveredSlot));
        return tip;
    }

    protected void drawSlotGhosts(GuiGraphics g) {
        for (net.minecraft.world.inventory.Slot s : menu.slots) {
            if (!(s instanceof net.neoforged.neoforge.items.SlotItemHandler) || s.hasItem() || !s.isActive()) continue;
            ResourceLocation tex = slotGhost(s);
            if (tex == null) continue;
            g.blit(tex, leftPos + s.x, topPos + s.y, 0, 0, 16, 16, 16, 16);
        }
        g.setColor(1f, 1f, 1f, 1f);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        cutLabels.clear();
        renderBackground(g, mouseX, mouseY, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
        // Tooltip del ÍTEM bajo el cursor. Sin esta línea los slots no dicen ni el nombre.
        // Va antes de renderFloating para que el tooltip propio quede por encima si ambos
        // cayeran en el mismo punto.
        renderTooltip(g, mouseX, mouseY);
        renderFloating(g, mouseX, mouseY);
        drawCutLabelTooltip(g, mouseX, mouseY);
        drawLockButton(g, mouseX, mouseY);
        drawSideTabTooltips(g, mouseX, mouseY);
    }

    // ── Pestañas laterales: la «tira» de la máquina (0.7.2) ──────────────────
    // Decisión del usuario (2026-12-09): lo que se consulta a ratos (mejoras, cupo…) vive en una tira extra pegada al panel y
    // el panel se queda para lo que se mira siempre. Forma de «L invertida» (tira A de las maquetas, cabeza cian y icono
    // propio de 20x20): la CABEZA (34x26, placa oscura con borde cian, como la del título) sobresale por arriba y por fuera y
    // al pulsarla se despliega, hacia abajo, el CUERPO (bandeja gris con margen de 4 px, luz arriba, sombra abajo y remaches).
    // Una cabeza empuja a las de debajo mientras su cuerpo está desplegado. Solo hay una abierta a la vez. Se dibuja en
    // renderBg (debajo de ranuras e ítems: el cuerpo de las mejoras LLEVA ranuras de verdad).

    /** Una pestaña de la tira: su icono (celda 20x20 de icons.png), el tamaño de su cuerpo y lo que dibuja dentro. */
    public interface SideTab {
        /** Ancho EXTERIOR del cuerpo: margen 4 + contenido + margen 4 + borde 2 (los 4 de la izquierda son el lado del panel). */
        int bodyW();
        /** Alto del CONTENIDO (sin los 4 + 4 de margen ni los bordes). */
        int bodyH();
        default int iconU() { return 220; }
        default int iconV() { return 40; }
        /** Icono de la cabeza en su celda de 20x20 (x, y = esquina). Por defecto, el de icons.png; el cupo dibuja su plano. */
        default void drawIcon(GuiGraphics g, int x, int y) {
            g.blit(ICONS, x, y, iconU(), iconV(), 20, 20, 256, 256);
        }
        /** Punto de aviso en la esquina de la cabeza (algo que atender). */
        default boolean alert() { return false; }
        Component title();
        /** Contenido: (x, y) es la esquina del área interior (tras el margen); (mx, my) el ratón, absolutos. */
        void drawBody(GuiGraphics g, int x, int y, int mx, int my);
        /** Clic dentro del cuerpo abierto; true si lo gasta (si no, pasa a las ranuras de debajo). */
        default boolean click(int x, int y, int mx, int my) { return false; }
        /** El cuerpo ha terminado de abrirse (true) o empieza a cerrarse (false): las ranuras propias se activan o no. */
        default void openChanged(boolean open) { }
    }

    /** Pestañas de esta pantalla, de arriba abajo. Por defecto, ninguna. */
    protected List<SideTab> sideTabs() { return List.of(); }

    public static final int HEAD_W = 34, HEAD_H = 26, TAB_TOP = 22, TAB_PAD = 4, ANIM_MS = 150;
    private static final int TRAY = 0xFFC4C2BB, EDGE_DARK = 0xFF1E2021, CHASSIS_HI = 0xFFF0EFEA, CHASSIS_SHADE = 0xFFB9B7B0;
    private int openTab = -1;
    private float[] tabProgress = new float[0];
    private boolean[] tabNotified = new boolean[0];
    private long tabLastMs;

    /** Solo para las capturas de desarrollo: abre la pestaña i de la tira. */
    public void devOpenSideTab(int i) { openTab = i; }

    private float ease(float t) { return 1f - (1f - t) * (1f - t); }

    /** Alto exterior del cuerpo de una pestaña. */
    private int bodyOuterH(SideTab t) { return t.bodyH() + 2 * TAB_PAD + 4; }

    /** Esquina superior de la cabeza de la pestaña i (cada una se empuja por los cuerpos desplegados de las de arriba). */
    private int headY(int i, List<SideTab> tabs) {
        int y = topPos + TAB_TOP;
        for (int j = 0; j < i; j++) y += HEAD_H + Math.round((bodyOuterH(tabs.get(j)) - 2) * ease(tabProgress[j]));
        return y;
    }

    private int tabX() { return leftPos + PANEL_W; }

    private void tickTabs(List<SideTab> tabs) {
        if (tabProgress.length != tabs.size()) { tabProgress = new float[tabs.size()]; tabNotified = new boolean[tabs.size()]; }
        long now = net.minecraft.Util.getMillis();
        float dt = tabLastMs == 0 ? 0 : (now - tabLastMs) / (float) ANIM_MS;
        tabLastMs = now;
        for (int i = 0; i < tabs.size(); i++) {
            tabProgress[i] = i == openTab ? Math.min(1f, tabProgress[i] + dt) : Math.max(0f, tabProgress[i] - dt);
            boolean fully = tabProgress[i] >= 1f;
            if (fully != tabNotified[i]) { tabNotified[i] = fully; tabs.get(i).openChanged(fully); }
        }
    }

    private void drawSideTabs(GuiGraphics g, int mouseX, int mouseY) {
        List<SideTab> tabs = sideTabs();
        if (tabs.isEmpty()) return;
        tickTabs(tabs);
        int x = tabX();
        for (int i = 0; i < tabs.size(); i++) {
            SideTab t = tabs.get(i);
            int y = headY(i, tabs);
            float e = ease(tabProgress[i]);
            int vis = Math.round((bodyOuterH(t) - 2) * e);
            if (vis > 0) {
                int by = y + HEAD_H - 2, bw = t.bodyW(), bh = vis + 2;
                g.enableScissor(x, by, x + bw, by + bh);
                int full = bodyOuterH(t);
                g.fill(x, by, x + bw, by + full, EDGE_DARK);                        // borde (arriba, derecha y abajo)
                g.fill(x, by + 2, x + bw - 2, by + full - 2, TRAY);                // bandeja; a la izquierda sin borde (el panel)
                g.fill(x, by + 2, x + bw - 2, by + 3, CHASSIS_HI);                 // luz de arriba
                g.fill(x, by + full - 3, x + bw - 2, by + full - 2, CHASSIS_SHADE); // sombra de abajo
                int steel = 0xFF6E788C;
                for (int[] r : new int[][]{{x + 3, by + 4}, {x + bw - 5, by + 4}, {x + 3, by + full - 6}, {x + bw - 5, by + full - 6}}) {
                    g.fill(r[0], r[1], r[0] + 2, r[1] + 2, steel);
                }
                t.drawBody(g, x + TAB_PAD, by + 2 + TAB_PAD, mouseX, mouseY);
                g.disableScissor();
            }
            // Cabeza: borde oscuro de 2, 1 px de pantalla, línea cian oscura de 1 y el fondo de pantalla.
            boolean hover = mouseX >= x && mouseX < x + HEAD_W && mouseY >= y && mouseY < y + HEAD_H;
            g.fill(x, y, x + HEAD_W, y + HEAD_H, EDGE_DARK);
            g.fill(x + 2, y + 2, x + HEAD_W - 2, y + HEAD_H - 2, ZenkaiTechPalette.SCREEN_BG);
            g.fill(x + 3, y + 3, x + HEAD_W - 3, y + HEAD_H - 3, ZenkaiTechPalette.CYAN_DARK);
            g.fill(x + 4, y + 4, x + HEAD_W - 4, y + HEAD_H - 4, ZenkaiTechPalette.SCREEN_BG);
            if (hover) g.fill(x + 4, y + 4, x + HEAD_W - 4, y + HEAD_H - 4, 0x20FFFFFF);
            RenderSystem.enableBlend();
            g.setColor(1f, 1f, 1f, 1f);
            t.drawIcon(g, x + (HEAD_W - 20) / 2, y + (HEAD_H - 20) / 2);
            if (t.alert()) g.fill(x + HEAD_W - 8, y + 5, x + HEAD_W - 5, y + 8, 0xFFE6B428);
        }
    }

    private void drawSideTabTooltips(GuiGraphics g, int mouseX, int mouseY) {
        List<SideTab> tabs = sideTabs();
        if (tabs.isEmpty() || tabProgress.length != tabs.size()) return;
        int x = tabX();
        for (int i = 0; i < tabs.size(); i++) {
            int y = headY(i, tabs);
            if (i != openTab && mouseX >= x && mouseX < x + HEAD_W && mouseY >= y && mouseY < y + HEAD_H) {
                drawTooltip(g, mouseX, mouseY, List.of(TipLine.of(tabs.get(i).title().copy().withStyle(ChatFormatting.BOLD))));
            }
        }
    }

    /** ¿El punto cae en alguna cabeza o cuerpo? (para que un clic ahí no cuente como «fuera» y suelte lo que se lleva). */
    private boolean overSideTabs(double mx, double my) {
        List<SideTab> tabs = sideTabs();
        if (tabs.isEmpty() || tabProgress.length != tabs.size()) return false;
        int x = tabX();
        for (int i = 0; i < tabs.size(); i++) {
            SideTab t = tabs.get(i);
            int y = headY(i, tabs);
            if (mx >= x && mx < x + HEAD_W && my >= y && my < y + HEAD_H) return true;
            int vis = Math.round((bodyOuterH(t) - 2) * ease(tabProgress[i]));
            if (vis > 0 && mx >= x && mx < x + t.bodyW() && my >= y + HEAD_H - 2 && my < y + HEAD_H + vis) return true;
        }
        return false;
    }

    /**
     * Rectángulos (absolutos) que ocupa la tira lateral ahora mismo: cada cabeza y el cuerpo abierto (o abriéndose). Los lee
     * la compat de JEI (JeiCompat, getGuiExtraAreas) para que la lista de ingredientes se aparte y no se pinte encima ni
     * debajo de la tira (captura del usuario, 2026-12-09: el cupo abierto quedaba sobre los bloques de JEI). Columna entera
     * de la tira con el ancho del cuerpo más ancho: así JEI no recoloca su rejilla a cada fotograma de la animación.
     */
    public List<net.minecraft.client.renderer.Rect2i> sideTabAreas() {
        List<SideTab> tabs = sideTabs();
        if (tabs.isEmpty()) return List.of();
        int x = tabX();
        int maxW = HEAD_W, bottom = topPos + TAB_TOP;
        for (int i = 0; i < tabs.size(); i++) {
            SideTab t = tabs.get(i);
            maxW = Math.max(maxW, t.bodyW());
            bottom += HEAD_H;
            if (i == openTab) bottom += bodyOuterH(t) - 2;   // el abierto, ya desplegado entero: JEI se aparta antes de la animación
        }
        return List.of(new net.minecraft.client.renderer.Rect2i(x, topPos + TAB_TOP, maxW, bottom - (topPos + TAB_TOP)));
    }

    @Override
    protected boolean hasClickedOutside(double mx, double my, int left, int top, int button) {
        return super.hasClickedOutside(mx, my, left, top, button) && !overSideTabs(mx, my);
    }

    private boolean sideTabsClick(double mouseX, double mouseY) {
        List<SideTab> tabs = sideTabs();
        if (tabs.isEmpty() || tabProgress.length != tabs.size()) return false;
        int x = tabX();
        for (int i = 0; i < tabs.size(); i++) {
            SideTab t = tabs.get(i);
            int y = headY(i, tabs);
            if (mouseX >= x && mouseX < x + HEAD_W && mouseY >= y && mouseY < y + HEAD_H) {
                openTab = openTab == i ? -1 : i;
                return true;
            }
            if (i == openTab && tabProgress[i] >= 1f && mouseX >= x && mouseX < x + t.bodyW()
                    && mouseY >= y + HEAD_H - 2 && mouseY < y + HEAD_H + bodyOuterH(t) - 2) {
                return t.click(x + TAB_PAD, y + HEAD_H - 2 + 2 + TAB_PAD, (int) mouseX, (int) mouseY);
            }
        }
        return false;
    }

    // ── Candado del dueño (P6.2) ─────────────────────────────────────────────

    /** Atlas de iconos: los tres candados están en (160|180|200, 40), tools/gen_machine_lock_icons.py. */
    private static final ResourceLocation ICONS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");
    private static final int LOCK_U = 160, LOCK_V = 40, LOCK_SIZE = 20;

    /**
     * ¿Esta pantalla es de una máquina con dueño ({@code LockableMachine})? Las que digan que sí enseñan el botón del
     * candado al DUEÑO; los tanques y el motor no lo tienen.
     */
    protected boolean lockable() { return false; }

    /**
     * Esquina del botón, local al panel: la columna vacía a la izquierda de la rejilla del inventario (que empieza en
     * x=47 en cada máquina), centrada entre la etiqueta «Inventory» y el sello «ZK-…». Fija para las ocho pantallas y en
     * cualquier idioma. Se probó en la cabecera (2026-11-29, capturas del puente): arriba a la derecha pisaba las líneas de
     * adorno horneadas en cada fondo, y tras el LED los títulos en español («CÁMARA DE GRAVEDAD», «GENERADOR DE ENERGÍA»)
     * lo empujaban encima de esas líneas o del botón Drones.
     */
    protected int lockX() { return 16; }
    protected int lockY() { return 205; }

    private boolean lockVisible() {
        return lockable() && com.hmc.zenkai.client.machinelock.ClientMachineLock.ownerView();
    }

    private boolean overLock(double mouseX, double mouseY) {
        double lx = mouseX - leftPos - lockX(), ly = mouseY - topPos - lockY();
        return lx >= 0 && lx < LOCK_SIZE && ly >= 0 && ly < LOCK_SIZE;
    }

    /** Encima de completo (coordenadas absolutas), con su tooltip; el icono siempre a 20×20, el tamaño de su celda. */
    private void drawLockButton(GuiGraphics g, int mouseX, int mouseY) {
        if (!lockVisible()) return;
        var mode = com.hmc.zenkai.client.machinelock.ClientMachineLock.mode();
        int x = leftPos + lockX(), y = topPos + lockY();
        boolean hover = overLock(mouseX, mouseY);
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 300f);
        if (hover) g.fill(x + 1, y + 1, x + LOCK_SIZE - 1, y + LOCK_SIZE - 1, 0x40FFFFFF);
        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 1f);
        g.blit(ICONS, x, y, LOCK_U + mode.ordinal() * LOCK_SIZE, LOCK_V, LOCK_SIZE, LOCK_SIZE, 256, 256);
        g.pose().popPose();
        if (hover) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.machine_lock.title",
                            Component.translatable(mode.langKey())).withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable(mode.langKey() + ".desc")),
                    TipLine.of(Component.translatable("screen.zenkai.machine_lock.click").withStyle(ChatFormatting.GRAY))));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && sideTabsClick(mouseX, mouseY)) return true;
        if (button == 0 && lockVisible() && overLock(mouseX, mouseY)) {
            net.minecraft.core.BlockPos pos = com.hmc.zenkai.client.machinelock.ClientMachineLock.pos();
            if (pos != null) {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new com.hmc.zenkai.feature.machinelock.MachineLockCyclePacket(pos));
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Encima de completo: tooltips propios. Coordenadas absolutas. Por defecto, nada. */
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) { }

    protected int localMouseX(int mouseX) { return mouseX - leftPos; }
    protected int localMouseY(int mouseY) { return mouseY - topPos; }

    // ── Vocabulario común de máquina (coordenadas LOCALES) ───────────────────

    /**
     * Título en mayúsculas y negrita sobre la placa oscura de cabecera. Cian y CON sombra:
     * la placa es fondo oscuro, así que aquí manda la regla de _ON_SCREEN aunque el resto de
     * la carcasa sea clara.
     */
    protected void drawTitle(GuiGraphics g, int x, int y) {
        Component styled = Component.literal(title.getString().toUpperCase(Locale.ROOT))
                .withStyle(ChatFormatting.BOLD);
        PanelText.onDark(g, font, styled, x, y, ZenkaiTechPalette.TITLE);
    }

    /**
     * Cabecera de la familia desde el 2026-11-23: placa al ancho del título y LED suelto a la derecha, sin aro y centrado
     * ({@link com.hmc.zenkai.client.gui.TechHeader}). {@code led} null = sin piloto (tanques).
     */
    protected void drawHeader(GuiGraphics g, @Nullable Boolean led) {
        com.hmc.zenkai.client.gui.TechHeader.draw(g, font, title, led);
    }

    /** Etiqueta "Inventory" sobre la bandeja. Bandeja = carcasa: oscuro y sin sombra. */
    protected void drawInventoryLabel(GuiGraphics g, int x, int y) {
        PanelText.onPanel(g, font, playerInventoryTitle, x, y,
                ZenkaiTechPalette.MUTED_ON_CHASSIS);
    }

    /**
     * Barra de progreso continua. El canal se dibuja SIEMPRE, aunque la fracción sea 0: una
     * barra que aparece y desaparece mueve el resto de la lectura cada vez que arranca un
     * trabajo.
     */
    protected void drawBar(GuiGraphics g, int x, int y, int w, int h, float fraction) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, ZenkaiTechPalette.BAR_FRAME);
        g.fill(x, y, x + w, y + h, ZenkaiTechPalette.BAR_BG);
        int filled = Math.round(w * Math.max(0f, Math.min(1f, fraction)));
        if (filled > 0) {
            g.fill(x, y, x + filled, y + h, ZenkaiTechPalette.BAR_FILL);
        }
    }

    /**
     * Barra vertical, llena de abajo arriba. Es la orientación de un depósito: la energía
     * "sube" y "baja", y una barra horizontal para eso se lee como progreso.
     */
    protected void drawVBar(GuiGraphics g, int x, int y, int w, int h, float fraction, int fill) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, ZenkaiTechPalette.BAR_FRAME);
        g.fill(x, y, x + w, y + h, ZenkaiTechPalette.BAR_BG);
        int filled = Math.round(h * Math.max(0f, Math.min(1f, fraction)));
        if (filled > 0) g.fill(x, y + h - filled, x + w, y + h, fill);
    }

    /** Cristal del tanque de ki: 16x26 con alfa (reflejo y marcas). tools/gen_ki_fluids.py. */
    protected static final ResourceLocation TANK_GLASS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/tech_tank.png");
    protected static final int TANK_GLASS_W = 16, TANK_GLASS_H = 26;

    /**
     * Tanque de fluido de Ki: hermano de drawVBar (mismo marco y fondo), con el sprite del fluido
     * dentro y el cristal encima. Especificación en .claude/docs/gui/gui-tecnologia.md («Tanque de fluido de Ki»).
     * Tres capas: marco y fondo; el sprite still del fluido repetido en celdas de 16 px desde
     * abajo, SIN tinte (el color ya viene en el sprite); y el cristal tech_tank.png repetido de
     * abajo arriba, de modo que con 104 px de alto las marcas mayores caen en 1/4, 1/2 y 3/4.
     * El tanque vacío se dibuja igual: uno que aparece y desaparece mueve la lectura.
     * El recorte del fluido va con scissor, que trabaja en coordenadas ABSOLUTAS aunque la matriz
     * de renderLabels esté trasladada: por eso se le suma leftPos/topPos aquí dentro.
     *
     * @param stillSprite sprite del fluido en el atlas de bloques (zenkai:block/ki_base_still…),
     *                    o null con el tanque vacío
     */
    protected void drawKiTank(GuiGraphics g, int x, int y, int w, int h, float fraction,
                              @Nullable ResourceLocation stillSprite) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, ZenkaiTechPalette.BAR_FRAME);
        g.fill(x, y, x + w, y + h, ZenkaiTechPalette.BAR_BG);

        int filled = Math.round(h * Math.max(0f, Math.min(1f, fraction)));
        if (filled > 0 && stillSprite != null && minecraft != null) {
            net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = minecraft
                    .getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(stillSprite);
            g.enableScissor(leftPos + x, topPos + y + h - filled, leftPos + x + w, topPos + y + h);
            for (int cy = y + h - 16; cy > y + h - filled - 16; cy -= 16) {
                for (int cx = x; cx < x + w; cx += 16) {
                    g.blit(cx, cy, 0, 16, 16, sprite);
                }
            }
            g.disableScissor();
        }

        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 1f);
        for (int gy = y + h - TANK_GLASS_H; gy >= y; gy -= TANK_GLASS_H) {
            // La repetición de arriba se pinta sin su fila 0: ahí la marca mayor caería sobre el borde.
            int skip = gy == y ? 1 : 0;
            g.blit(TANK_GLASS, x, gy + skip, 0, skip, Math.min(w, TANK_GLASS_W), TANK_GLASS_H - skip,
                    TANK_GLASS_W, TANK_GLASS_H);
        }
    }

    /**
     * Medidor de CUALQUIER fluido (subido aquí desde TankScreen en la 0.7.2 para el tanque de recuperación): mismo marco,
     * fondo y cristal que {@link #drawKiTank}, con la textura still del fluido y el TINTE de su tipo (el agua viene gris en
     * el atlas y se tiñe). Los fluidos de Ki traen el color en el sprite y su tinte es blanco, así que también valen aquí.
     */
    protected void drawFluidTank(GuiGraphics g, int x, int y, int w, int h,
                                 net.minecraft.world.level.material.Fluid fluid, float fraction) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, ZenkaiTechPalette.BAR_FRAME);
        g.fill(x, y, x + w, y + h, ZenkaiTechPalette.BAR_BG);
        int filled = Math.round(h * Math.max(0f, Math.min(1f, fraction)));
        if (filled > 0 && fluid != net.minecraft.world.level.material.Fluids.EMPTY && minecraft != null) {
            var ext = net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(fluid);
            var stack = new net.neoforged.neoforge.fluids.FluidStack(fluid, 1000);
            net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = minecraft
                    .getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(ext.getStillTexture(stack));
            int tint = ext.getTintColor(stack);
            g.setColor(((tint >> 16) & 0xFF) / 255f, ((tint >> 8) & 0xFF) / 255f, (tint & 0xFF) / 255f, 1f);
            g.enableScissor(leftPos + x, topPos + y + h - filled, leftPos + x + w, topPos + y + h);
            for (int cy = y + h - 16; cy > y + h - filled - 16; cy -= 16) {
                for (int cx = x; cx < x + w; cx += 16) g.blit(cx, cy, 0, 16, 16, sprite);
            }
            g.disableScissor();
            g.setColor(1f, 1f, 1f, 1f);
        }
        RenderSystem.enableBlend();
        for (int gy = y + h - TANK_GLASS_H; gy >= y; gy -= TANK_GLASS_H) {
            int skip = gy == y ? 1 : 0;
            g.blit(TANK_GLASS, x, gy + skip, 0, skip, Math.min(w, TANK_GLASS_W), TANK_GLASS_H - skip,
                    TANK_GLASS_W, TANK_GLASS_H);
        }
    }

    /**
     * Indicador de carga por segmentos: celdas pegadas con 1 px de separación.
     * `max` = 1 sale como un solo segmento sin ningún caso especial — una mejora binaria es
     * una de un nivel, no otra clase de cosa.
     */
    protected void drawSegments(GuiGraphics g, int x, int y, int max, int filled,
                                int segW, int segH, boolean dim) {
        for (int i = 0; i < max; i++) {
            int sx = x + i * (segW + 1);
            g.fill(sx, y, sx + segW, y + segH, ZenkaiTechPalette.BAR_FRAME);
            int color = i < filled
                    ? (dim ? ZenkaiTechPalette.DIM_ON_SCREEN : ZenkaiTechPalette.SEG_ON)
                    : ZenkaiTechPalette.SEG_OFF;
            g.fill(sx + 1, y + 1, sx + segW - 1, y + segH - 1, color);
        }
    }

    // ── Gráfica histórica (P6.4) ─────────────────────────────────────────────

    /** Verde oscuro del cuerpo de una gráfica de producción (el de la etiqueta OK sobre carcasa: ya está en la paleta). */
    protected static final int HISTORY_GREEN_BODY = ZenkaiTechPalette.OK_ON_CHASSIS;

    /**
     * Gráfica de columnas de 1 px por muestra, la más nueva a la DERECHA. Mismo marco y fondo que drawVBar (la familia
     * de las barras); línea de puntos a media altura para leer «la mitad del tope»; cada columna con su cuerpo oscuro y
     * un píxel claro arriba, como el borde de un fluido. Si hay menos muestras que ancho, lo que falta queda vacío a la
     * izquierda. La altura sale de MachineHistory.barHeight, la misma regla que comprueban los gametests: un valor > 0
     * se ve siempre (1 px), así «parada» y «casi parada» no se confunden.
     */
    protected void drawHistory(GuiGraphics g, int x, int y, int w, int h, int[] samples, int scale, int body, int top) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, ZenkaiTechPalette.BAR_FRAME);
        g.fill(x, y, x + w, y + h, ZenkaiTechPalette.BAR_BG);
        for (int gx = x; gx < x + w; gx += 2) g.fill(gx, y + h / 2, gx + 1, y + h / 2 + 1, ZenkaiTechPalette.SEG_OFF);
        int n = Math.min(w, samples.length);
        int x0 = x + w - n;
        for (int i = 0; i < n; i++) {
            int bh = com.hmc.zenkai.feature.telemetry.MachineHistory.barHeight(samples[samples.length - n + i], scale, h);
            if (bh <= 0) continue;
            int cx = x0 + i;
            if (bh > 1) g.fill(cx, y + h - bh + 1, cx + 1, y + h, body);
            g.fill(cx, y + h - bh, cx + 1, y + h - bh + 1, top);
        }
    }

    /** Máximo de una serie (para la escala). */
    protected static int historyMax(int[] samples) {
        int m = 0;
        for (int v : samples) m = Math.max(m, v);
        return m;
    }

    /**
     * Tooltip de la columna bajo el ratón (coordenadas absolutas del ratón, rectángulo LOCAL de la gráfica): cuánto hace
     * y el valor EXACTO con su unidad. Devuelve false si el ratón no está sobre la gráfica.
     */
    protected boolean historyTooltip(GuiGraphics g, int mouseX, int mouseY, int x, int y, int w, int h,
                                     int[] samples, String unit, int color) {
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        if (lmx < x || lmx >= x + w || lmy < y - 1 || lmy > y + h) return false;
        int n = Math.min(w, samples.length);
        int i = lmx - (x + w - n);
        if (i < 0) return false;
        int ago = n - 1 - i;
        int v = samples[samples.length - n + i];
        Component when = ago == 0 ? Component.translatable("screen.zenkai.history.now")
                : Component.translatable("screen.zenkai.history.ago", com.hmc.zenkai.util.ZenkaiNumbers.screen((long) ago + 1));
        drawTooltip(g, mouseX, mouseY, List.of(
                TipLine.of(when.copy().withStyle(ChatFormatting.GRAY)),
                TipLine.of(Component.literal(com.hmc.zenkai.util.ZenkaiNumbers.exact((long) v) + " " + unit)
                        .withStyle(s -> s.withColor(color & 0xFFFFFF)))));
        return true;
    }

    /**
     * Cabecera y pie de una gráfica dentro del panel oscuro: etiqueta a la izquierda y valor actual a la derecha encima;
     * debajo, la ventana («100 s») y el tope del eje («máx 2 000»). Cada cifra por ZenkaiNumbers.screen (compacta desde
     * 20 000; el exacto sale en el tooltip de la columna).
     */
    protected void drawHistoryFrame(GuiGraphics g, int left, int right, int headY, int footY,
                                    Component label, @Nullable Component current, int currentColor, int scale) {
        // Con cifras de 5 dígitos «Ki producido 19999 mB/s» no cabe en los 110 px del panel: la etiqueta se recorta ante
        // la cifra (la cifra manda) y el texto entero sale al pasar el ratón (regla «texto recortado = tooltip»).
        int avail = right - left - (current == null ? 0 : font.width(current) + 4);
        if (PanelText.overflows(font, label, avail)) {
            cutLabels.add(new CutLabel(left, headY, avail, label));
            PanelText.onDark(g, font, PanelText.fit(font, label, avail), left, headY, ZenkaiTechPalette.DIM_ON_SCREEN);
        } else {
            PanelText.onDark(g, font, label, left, headY, ZenkaiTechPalette.DIM_ON_SCREEN);
        }
        if (current != null) PanelText.rightOnDark(g, font, current, right, headY, currentColor);
        if (footY >= 0) {
            PanelText.onDark(g, font, Component.translatable("screen.zenkai.history.span",
                    com.hmc.zenkai.util.ZenkaiNumbers.screen((long) com.hmc.zenkai.feature.telemetry.MachineHistory.SAMPLES)),
                    left, footY, ZenkaiTechPalette.DIM_ON_SCREEN);
            PanelText.rightOnDark(g, font, Component.translatable("screen.zenkai.history.max",
                    com.hmc.zenkai.util.ZenkaiNumbers.screen((long) scale)), right, footY, ZenkaiTechPalette.DIM_ON_SCREEN);
        }
    }

    /** Etiqueta de gráfica recortada en este fotograma (local al panel), para su tooltip. */
    private record CutLabel(int x, int y, int w, Component full) {}
    private final java.util.List<CutLabel> cutLabels = new java.util.ArrayList<>();

    private void drawCutLabelTooltip(GuiGraphics g, int mouseX, int mouseY) {
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        for (CutLabel c : cutLabels) {
            if (lmx >= c.x() && lmx < c.x() + c.w() && lmy >= c.y() - 1 && lmy < c.y() + font.lineHeight) {
                drawTooltip(g, mouseX, mouseY, List.of(TipLine.of(c.full())));
                return;
            }
        }
    }

    /** Piloto de estado. Celda 0 apagado, celda 1 encendido. */
    protected void drawLed(GuiGraphics g, int x, int y, boolean on) {
        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 1f);
        g.blit(LED, x, y, on ? LED_SIZE : 0, 0, LED_SIZE, LED_SIZE, LED_SIZE * 2, LED_SIZE);
    }

    // ── Tooltip con iconos ───────────────────────────────────────────────────

    /** Una línea de tooltip: icono opcional a la izquierda y texto ya estilizado. */
    public record TipLine(@Nullable ItemStack icon, Component text) {
        public static TipLine of(Component text) { return new TipLine(null, text); }
    }

    /**
     * Tooltip de la familia. Fondo oscuro, así que el texto va CON sombra.
     * Se dibuja desde renderFloating(), después de super.render(), para quedar por encima de
     * los slots y del ítem que el jugador lleve agarrado.
     */
    protected void drawTooltip(GuiGraphics g, int mouseX, int mouseY, List<TipLine> lines) {
        if (lines.isEmpty()) return;

        // Cada línea decide sola cuántos renglones necesita (TooltipText.maxWidth, menos la sangría del icono).
        record Row(@Nullable ItemStack icon, net.minecraft.util.FormattedCharSequence text, boolean indent, boolean first) {}
        int maxW = com.hmc.zenkai.client.gui.TooltipText.maxWidth(this.width);
        List<Row> rows = new java.util.ArrayList<>();
        for (TipLine l : lines) {
            boolean ic = l.icon() != null;
            List<net.minecraft.util.FormattedCharSequence> parts = font.split(l.text(), Math.max(40, maxW - (ic ? 20 : 0)));
            if (parts.isEmpty()) parts = List.of(net.minecraft.util.FormattedCharSequence.EMPTY);
            for (int i = 0; i < parts.size(); i++) rows.add(new Row(i == 0 ? l.icon() : null, parts.get(i), ic, i == 0));
        }

        int w = 0;
        int h = 0;
        for (Row r : rows) {
            w = Math.max(w, (r.indent() ? 20 : 0) + font.width(r.text()));
            h += r.icon() != null ? 18 : 11;
        }

        int x = mouseX + 12;
        int y = mouseY - 12;
        if (x + w + 5 > this.width) x = Math.max(5, mouseX - w - 16);
        if (y + h + 5 > this.height) y = this.height - h - 5;
        if (y < 5) y = 5;

        g.pose().pushPose();
        g.pose().translate(0f, 0f, 400f);

        g.fill(x - 4, y - 4, x + w + 4, y + h + 4, ZenkaiTechPalette.TOOLTIP_BG);
        g.fill(x - 4, y - 5, x + w + 4, y - 4, ZenkaiTechPalette.TOOLTIP_EDGE);
        g.fill(x - 4, y + h + 4, x + w + 4, y + h + 5, ZenkaiTechPalette.TOOLTIP_EDGE);
        g.fill(x - 5, y - 4, x - 4, y + h + 4, ZenkaiTechPalette.TOOLTIP_EDGE);
        g.fill(x + w + 4, y - 4, x + w + 5, y + h + 4, ZenkaiTechPalette.TOOLTIP_EDGE);

        int cy = y;
        for (Row r : rows) {
            if (r.icon() != null) {
                g.renderFakeItem(r.icon(), x, cy);
                g.drawString(font, r.text(), x + 20, cy + 4, ZenkaiTechPalette.TEXT_ON_SCREEN, true);
                cy += 18;
            } else {
                g.drawString(font, r.text(), x + (r.indent() ? 20 : 0), cy, ZenkaiTechPalette.TEXT_ON_SCREEN, true);
                cy += 11;
            }
        }

        g.pose().popPose();
    }

    /** El título va dibujado por drawTitle desde la hija: aquí no se pinta nada por defecto. */
    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) { }
}