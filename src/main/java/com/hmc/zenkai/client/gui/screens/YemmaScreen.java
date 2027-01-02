package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.dialogue.DialogueChoicePayload;
import com.hmc.zenkai.feature.dialogue.DialogueSpeaker;
import com.hmc.zenkai.feature.dialogue.OpenYemmaScreenPayload;
import com.hmc.zenkai.feature.hfil.YemmaPenance;
import com.hmc.zenkai.feature.player.OtherworldManager;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Servicios de Yemma, con el marco de la pantalla de maestros (Yemma NO es maestro: no enseña nada ni sale en el árbol).
 * Se pinta del estado sincronizado, así que se actualiza sola tras cada compra; el servidor revalida cada pulsación.
 * Ningún texto se recorta: cabecera, filas, botón y retrato parten en líneas según el idioma, y la lista y el cuadro de
 * explicación crecen con el panel mientras haya ventana, y solo entonces ganan barra de scroll.
 */
public class YemmaScreen extends Screen {

    private static final int IDEAL_W = 360, IDEAL_H = 210, MARGIN = 8;
    private static final int PORTRAIT_W = 116, PADDING = 10;
    private static final int ROW_H = 20, ICON = 16, ICON_GAP = 5, DETAIL_MIN = 48, DETAIL_MAX = 128, LINE = 10;
    /** La fila señalada cambia cuando el ratón se para: cruzarlas camino del cuadro no le cambia el texto. */
    private static final long FOCUS_DELAY_MS = 180;
    /** Cuánto dura cada bloque en el icono de las regiones del HFIL. */
    private static final long REGION_ICON_MS = 1200;
    /**
     * Una fila: {@code action} es el id que se manda al servidor (null = solo informa), {@code why} lo que falta.
     * {@code header} = rótulo de grupo: ni se señala ni se explica.
     */
    private record Row(@Nullable String action, @Nullable Item icon, Component name, Component right, int rightColor,
                       Component description, @Nullable Component why, boolean header) {
        Row(@Nullable String action, @Nullable Item icon, Component name, Component right, int rightColor,
            Component description, @Nullable Component why) {
            this(action, icon, name, right, rightColor, description, why, false);
        }

        static Row section(Component name) {
            return new Row(null, null, name, Component.empty(), 0, Component.empty(), null, true);
        }

        boolean enabled() { return action != null && why == null; }
    }

    /** Un bloque propio de cada región, en el orden de {@link YemmaPenance#REGIONS}; van rotando. */
    private static Item regionIcon() {
        List<Item> icons = List.of(ModBlocks.HFIL_SCORCHED_STONE.get().asItem(), ModBlocks.HFIL_SPIKE_ROCK.get().asItem(),
                ModBlocks.HFIL_CINDER_SAND.get().asItem(), ModBlocks.HFIL_BLOOD_ICE.get().asItem(),
                ModBlocks.HFIL_CORRUPTED_FLESH.get().asItem());
        return icons.get((int) (System.currentTimeMillis() / REGION_ICON_MS % icons.size()));
    }

    private final int entityId;
    private final boolean canRenounce;
    private int bgW, bgH, left, top;
    private int focused = 0;
    private int hoverRow = -1;
    private long hoverSince;
    /** Dónde empieza la lista: depende de cuántas líneas haya ocupado la cabecera. */
    private int listTop;
    private int detailH = DETAIL_MIN;
    private final ScrollBar listBar = new ScrollBar(ScrollBar.Skin.DARK);
    private final ScrollBar detailBar = new ScrollBar(ScrollBar.Skin.DARK);
    private String detailShown = "";
    /** Se eligió algo que cierra la pantalla: el aviso de cierre cortaría la charla que viene detrás. */
    private boolean handedOver = false;

    public YemmaScreen(OpenYemmaScreenPayload p) {
        super(Component.translatable("entity.zenkai.yemma"));
        this.entityId = p.entityId();
        this.canRenounce = p.canRenounce();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        bgW = Math.min(IDEAL_W, width - 2 * MARGIN);
        bgH = Math.min(IDEAL_H, height - 2 * MARGIN);
        left = (width - bgW) / 2;
        top = (height - bgH) / 2;
    }

    // ── Estado ───────────────────────────────────────────────────────────────

    private int soulsHeld() {
        int n = 0;
        var inv = minecraft.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(ModItems.SOUL.get())) n += s.getCount();
        }
        return n;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("screen.zenkai.yemma." + key, args);
    }

    /**
     * Qué hace la fila de regiones y, una por línea, cómo va cada una: las pisadas con su nombre y las que faltan solo con
     * una pista, en el color de su paisaje.
     */
    private static Component regionsDetail(int visited) {
        int[] colors = {ZenkaiPalette.HFIL_BLOOD_SHORE, ZenkaiPalette.HFIL_NEEDLE_WASTES, ZenkaiPalette.HFIL_CINDER_DUNES,
                ZenkaiPalette.HFIL_FROZEN_LAKE, ZenkaiPalette.HFIL_JANEMBA_RIFT};
        MutableComponent out = tr("regions.desc", YemmaPenance.REGION_PERCENT).copy();
        for (int i = 0; i < YemmaPenance.REGIONS.size(); i++) {
            ResourceLocation id = YemmaPenance.REGIONS.get(i).location();
            boolean seen = (visited & (1 << i)) != 0;
            Component line = seen
                    ? Component.literal("✔ ").append(Component.translatable(id.toLanguageKey("biome"))).withColor(ZenkaiPalette.OK)
                    : Component.literal("◆ ").append(tr("regions.hint." + id.getPath()).copy().withStyle(ChatFormatting.ITALIC))
                            .withColor(colors[i]);
            out.append("\n").append(line);
        }
        return out;
    }

    private List<Row> rows() {
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(minecraft.player);
        PlayerStateFlags f = stats.flags();
        List<Row> out = new ArrayList<>();
        boolean dead = stats.isInOtherworld();
        if (ServerConfig.PERMADEATH_ENABLED.get()) {
            out.add(new Row("renounce", null, tr("renounce"), Component.empty(), 0, tr("renounce.desc"),
                    canRenounce ? null : tr("why.no_race")));
            out.add(new Row(null, null, tr("others"), Component.empty(), 0, tr("others.desc"), null));
            return out;
        }
        long now = minecraft.level.getGameTime();
        if (dead) {
            long left = YemmaPenance.remaining(stats, now);
            out.add(new Row("revive", Items.TOTEM_OF_UNDYING, tr("revive"),
                    left > 0 ? tr("in", ZenkaiNumbers.clock(left)) : Component.empty(), ZenkaiPalette.DENIED,
                    tr("revive.desc"), left > 0 ? tr("why.wait", ZenkaiNumbers.clock(left)) : null));
        }

        // Lo que sirve a ambos grupos va antes de ellos.
        int held = soulsHeld();
        out.add(new Row("deposit", ModItems.SOUL.get(), tr("deposit"), tr("held", ZenkaiNumbers.screen((long) held)), ZenkaiPalette.TEXT,
                tr("deposit.desc"), held > 0 ? null : tr("why.no_souls")));

        out.add(Row.section(tr("section.permanent")));
        boolean complete = f.getYemmaMeritSouls() >= YemmaPenance.MERIT_SOULS;
        Component noSouls = f.getSoulBalance() > 0 ? null : tr("why.no_balance");
        out.add(new Row("merit", ModItems.SOUL.get(), tr("merit", f.getYemmaMeritSouls(), YemmaPenance.MERIT_SOULS),
                complete ? tr("complete") : tr("cost.merit", YemmaPenance.MERIT_PERCENT),
                complete ? ZenkaiPalette.OK : ZenkaiPalette.TP_ON_DARK,
                tr("merit.desc", YemmaPenance.MERIT_PERCENT), complete ? tr("why.complete") : noSouls));
        int regions = YemmaPenance.regionsVisited(f);
        out.add(new Row(null, regionIcon(), tr("regions", regions, YemmaPenance.REGIONS.size()),
                Component.literal("-" + regions * YemmaPenance.REGION_PERCENT + "%"), ZenkaiPalette.OK,
                regionsDetail(f.getHfilRegions()), null));

        // El alma de una sola muerte aparece al completar el MÉRITO (las regiones no hacen falta): así nadie la gasta
        // ahí por error. En vida se ve apagada.
        if (complete) {
            out.add(Row.section(tr("section.temporary")));
            boolean paid = dead && f.isYemmaDeathPaid();
            Component why = !dead ? tr("why.alive") : paid ? tr("why.paid") : noSouls != null ? noSouls
                    : YemmaPenance.remaining(stats, now) > 0 ? null : tr("why.ready");
            out.add(new Row("soul_now", ModItems.SOUL.get(), tr("soul_now", YemmaPenance.DEATH_PERCENT),
                    paid ? tr("paid") : tr("cost.one"), paid ? ZenkaiPalette.OK : ZenkaiPalette.TP_ON_DARK,
                    tr("soul_now.desc", YemmaPenance.DEATH_PERCENT), why));
        }
        return out;
    }

    // ── Geometría ────────────────────────────────────────────────────────────

    private int listLeft()   { return left + PORTRAIT_W + PADDING; }
    private int areaRight()  { return left + bgW - PADDING; }
    /** Fin del texto de una fila: el canalón de la barra se reserva siempre, se dibuje o no. */
    private int listRight()  { return areaRight() - ScrollBar.W - 4; }
    private int detailTop()  { return top + bgH - PADDING - detailH; }
    private int listBottom() { return detailTop() - 5; }

    /** Una fila ya partida en líneas: el alto lo pone la columna que más ocupe. */
    private record Laid(List<FormattedCharSequence> name, List<FormattedCharSequence> right, int height) {}

    private Laid lay(Row row) {
        if (row.header()) {
            List<FormattedCharSequence> title = font.split(row.name(), listRight() - listLeft() - 24);
            return new Laid(title, List.of(), title.size() * LINE + 6);
        }
        int textW = listRight() - listLeft() - ICON - ICON_GAP;
        List<FormattedCharSequence> right = row.right().getString().isEmpty() ? List.of() : font.split(row.right(), textW / 2);
        int rightW = 0;
        for (FormattedCharSequence l : right) rightW = Math.max(rightW, font.width(l));
        List<FormattedCharSequence> name = font.split(row.name(), textW - (rightW > 0 ? rightW + 6 : 0));
        return new Laid(name, right, Math.max(ROW_H, Math.max(name.size(), right.size()) * LINE + 10));
    }

    private int rowAt(double mx, double my, List<Laid> laid) {
        if (mx < listLeft() - 2 || mx >= listRight() + 2 || my < listTop || my >= listBottom()) return -1;
        int y = listTop - listBar.value();
        for (int i = 0; i < laid.size(); i++) {
            y += laid.get(i).height();
            if (my < y) return i;
        }
        return -1;
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        MasterScreen.blitFrame(g, left, top, bgW, bgH);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (minecraft == null || minecraft.player == null || minecraft.level == null) return;
        renderPortrait(g, mouseX, mouseY);
        listTop = renderHeader(g);

        List<Row> rows = rows();
        List<Laid> laid = rows.stream().map(this::lay).toList();
        fitHeight(rows, laid);
        int view = Math.max(ROW_H, listBottom() - listTop);
        listBar.setBounds(areaRight() - ScrollBar.W, listTop, view);
        listBar.setRange(laid.stream().mapToInt(Laid::height).sum(), view);

        int hovered = rowAt(mouseX, mouseY, laid);
        if (hovered != hoverRow) {
            hoverRow = hovered;
            hoverSince = System.currentTimeMillis();
        }
        if (hovered >= 0 && !rows.get(hovered).header() && System.currentTimeMillis() - hoverSince >= FOCUS_DELAY_MS) focused = hovered;
        focused = Math.min(focused, rows.size() - 1);
        // Las filas cambian solas (al completar el mérito salen otras): un rótulo nunca va el último.
        if (rows.get(focused).header()) focused++;

        int x0 = listLeft() - 2, x1 = listRight() + 2;
        g.enableScissor(x0, listTop, x1, listTop + view);
        int y = listTop - listBar.value();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            Laid l = laid.get(i);
            if (row.header()) {
                renderSection(g, l, y);
                y += l.height();
                continue;
            }
            if (i == focused || i == hovered) g.fill(x0, y, x1, y + l.height() - 1, ZenkaiPalette.HOVER_VEIL);
            g.fill(x0, y + l.height() - 1, x1, y + l.height(), ZenkaiPalette.SEPARATOR_DARK);
            if (row.icon() != null) {
                g.renderItem(new ItemStack(row.icon()), listLeft(), y + (l.height() - 1 - ICON) / 2);
            }
            int color = row.enabled() ? (i == hovered ? ZenkaiPalette.TEXT_HOVER : ZenkaiPalette.OK)
                    : row.action() == null ? ZenkaiPalette.TEXT : ZenkaiPalette.TEXT_OFF;
            int ty = y + (l.height() - l.name().size() * LINE) / 2 + 1;
            for (FormattedCharSequence line : l.name()) {
                g.drawString(font, line, listLeft() + ICON + ICON_GAP, ty, color, true);
                ty += LINE;
            }
            ty = y + (l.height() - l.right().size() * LINE) / 2 + 1;
            for (FormattedCharSequence line : l.right()) {
                g.drawString(font, line, listRight() - font.width(line), ty, row.rightColor(), true);
                ty += LINE;
            }
            y += l.height();
        }
        g.disableScissor();
        listBar.render(g, mouseX, mouseY);
        renderDetail(g, rows.get(focused), mouseX, mouseY);
    }

    /** Rótulo de grupo: centrado, con una raya a cada lado. */
    private void renderSection(GuiGraphics g, Laid l, int y) {
        int x0 = listLeft() - 2, x1 = listRight() + 2, mid = (x0 + x1) / 2;
        int ty = y + 4;
        for (FormattedCharSequence line : l.name()) {
            int w = font.width(line), tx = mid - w / 2;
            g.drawString(font, line, tx, ty, ZenkaiPalette.GOLD, true);
            g.fill(x0, ty + 3, tx - 6, ty + 4, ZenkaiPalette.SEPARATOR_DARK);
            g.fill(tx + w + 6, ty + 3, x1, ty + 4, ZenkaiPalette.SEPARATOR_DARK);
            ty += LINE;
        }
    }

    /**
     * Da al panel el alto que pide su contenido, hasta donde llegue la ventana (se aplica en el fotograma siguiente). Se mide
     * con la fila de explicación más larga, no con la señalada: el marco no salta al mover el ratón.
     */
    private void fitHeight(List<Row> rows, List<Laid> laid) {
        int width = areaRight() - listLeft() + 4 - 10;
        int lines = 0;
        for (Row row : rows) lines = Math.max(lines, detailLines(row, width).size());
        int detail = Mth.clamp(lines * LINE + 8, DETAIL_MIN, DETAIL_MAX);
        int body = listTop - top + laid.stream().mapToInt(Laid::height).sum() + 5 + PADDING;
        int max = height - 2 * MARGIN;
        int next = Mth.clamp(body + detail, Math.min(IDEAL_H, max), max);
        // Con ventana corta, el cuadro cede antes que la lista.
        detailH = Mth.clamp(next - body, DETAIL_MIN, detail);
        if (next != bgH) {
            bgH = next;
            top = (height - bgH) / 2;
        }
    }

    /** Escribe {@code text} en las líneas que pida, pegado a un borde. Devuelve la Y siguiente. */
    private int wrapped(GuiGraphics g, Component text, int y, int color, boolean alignRight) {
        for (FormattedCharSequence line : font.split(text, areaRight() - listLeft())) {
            g.drawString(font, line, alignRight ? areaRight() - font.width(line) : listLeft(), y, color, true);
            y += LINE;
        }
        return y;
    }

    /** Nombre, saldo, tiempos y barra. Devuelve la Y donde puede empezar la lista. */
    private int renderHeader(GuiGraphics g) {
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(minecraft.player);
        int x = listLeft(), r = areaRight(), w = r - x;
        int y = top + PADDING;
        Component name = ScreenTitle.styled(title);
        boolean permadeath = ServerConfig.PERMADEATH_ENABLED.get();
        if (permadeath) return wrapped(g, name.copy().withColor(ZenkaiPalette.GOLD), y, ZenkaiPalette.GOLD, false) + 4;

        // Saldo: «Saldo [alma] ×N» junto al nombre; si no caben los dos, baja a su propia línea.
        Component label = tr("balance");
        String count = "×" + ZenkaiNumbers.screen((long) stats.flags().getSoulBalance());
        int tail = font.width(count) + 18;
        int balanceW = font.width(label) + 3 + tail;
        int afterName = wrapped(g, name, y, ZenkaiPalette.GOLD, false);
        if (font.width(name) + 8 + balanceW > w) y = afterName + 2;
        if (balanceW > w) y = wrapped(g, label, y, ZenkaiPalette.TEXT_OFF, true) + 2;
        PanelText.rightOnDark(g, font, Component.literal(count), r, y, ZenkaiPalette.TEXT);
        int iconX = r - tail;
        g.renderItem(new ItemStack(ModItems.SOUL.get()), iconX, y - 5);
        if (balanceW <= w) PanelText.rightOnDark(g, font, label, iconX - 3, y, ZenkaiPalette.TEXT_OFF);
        y = Math.max(y + 12, afterName + 1);

        long base = OtherworldManager.reviveDelayTicks();
        if (base <= 0) return y + 3;
        long wait = YemmaPenance.waitTicks(stats.flags());
        long remaining = YemmaPenance.remaining(stats, minecraft.level.getGameTime());
        boolean dead = stats.isInOtherworld();
        Component time = !dead ? null : remaining > 0 ? tr("left", ZenkaiNumbers.clock(remaining)) : tr("ready");
        Component discount = tr("discount", YemmaPenance.percent(stats.flags()),
                ZenkaiNumbers.clock(base), ZenkaiNumbers.clock(wait));
        int timeColor = remaining > 0 ? ZenkaiPalette.TEXT : ZenkaiPalette.OK;
        if (time != null && font.width(time) + 8 + font.width(discount) <= w) {
            PanelText.onDark(g, font, time, x, y, timeColor);
            y = wrapped(g, discount, y, ZenkaiPalette.OK, true);
        } else {
            if (time != null) y = wrapped(g, time, y, timeColor, false);
            y = wrapped(g, discount, y, ZenkaiPalette.OK, true);
        }

        // Barra sobre la espera completa: relleno = lo ya esperado, rayado = lo que el descuento se ahorra.
        y += 1;
        MasterScreen.frame(g, x, y, w, 7, ZenkaiPalette.MASTER_DIALOG_PANEL, ZenkaiPalette.MASTER_BORDER_MID);
        int inner = w - 2;
        int cut = (int) (inner * wait / base);
        if (dead) {
            int done = (int) (inner * Math.max(0L, wait - Math.max(0L, remaining)) / base);
            g.fill(x + 1, y + 1, x + 1 + done, y + 6, ZenkaiPalette.MASTER_BORDER_OUT);
        }
        for (int i = cut; i < inner; i += 3) g.fill(x + 1 + i, y + 1, x + 2 + i, y + 6, ZenkaiPalette.TEXT_OFF);
        return y + 12;
    }

    /** Qué hace la fila y, primero y en rojo, qué falta. Lo que no quepa se lee con la barra. */
    private void renderDetail(GuiGraphics g, Row row, int mouseX, int mouseY) {
        int x = listLeft() - 2, y = detailTop(), w = areaRight() - x + 2;
        MasterScreen.frame(g, x, y, w, detailH, ZenkaiPalette.MASTER_DIALOG_PANEL, ZenkaiPalette.MASTER_BORDER_IN);
        int room = (detailH - 8) / LINE;
        int full = w - 10, narrow = full - ScrollBar.W - 4;
        boolean scrolls = detailLines(row, full).size() > room;
        var lines = detailLines(row, scrolls ? narrow : full);
        detailBar.setBounds(x + w - ScrollBar.W - 2, y + 2, detailH - 4);
        detailBar.setRange(lines.size(), room);
        String shown = row.name().getString() + row.description().getString();
        if (!shown.equals(detailShown)) {
            detailShown = shown;
            detailBar.setValue(0);
        }
        int ty = y + 5;
        for (int i = detailBar.value(); i < Math.min(lines.size(), detailBar.value() + room); i++, ty += LINE) {
            g.drawString(font, lines.get(i).getKey(), x + 5, ty, lines.get(i).getValue(), true);
        }
        detailBar.render(g, mouseX, mouseY);
    }

    private List<Map.Entry<FormattedCharSequence, Integer>> detailLines(Row row, int width) {
        List<Map.Entry<FormattedCharSequence, Integer>> out = new ArrayList<>();
        if (row.why() != null) {
            for (FormattedCharSequence l : font.split(row.why(), width)) out.add(Map.entry(l, ZenkaiPalette.DENIED));
        }
        for (FormattedCharSequence l : font.split(row.description(), width)) out.add(Map.entry(l, ZenkaiPalette.TEXT));
        return out;
    }

    /** El mismo encuadre de cabeza y hombros que el diálogo: entero, Yemma no cabe. */
    private void renderPortrait(GuiGraphics g, int mouseX, int mouseY) {
        Entity e = minecraft.level.getEntity(entityId);
        if (!(e instanceof LivingEntity le) || !(le instanceof DialogueSpeaker sp)) return;
        List<FormattedCharSequence> name = font.split(le.getDisplayName(), PORTRAIT_W - PADDING);
        int nameTop = top + bgH - PADDING - name.size() * LINE;
        int cyTop = top + PADDING, cyBot = nameTop - 4;
        int midX = left + (PORTRAIT_W + PADDING / 2) / 2, midY = (cyTop + cyBot) / 2;
        float baseH = Math.max(0.3f, le.getBbHeight() / Math.max(0.1f, le.getScale()));
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, left + PADDING / 2, cyTop, left + PORTRAIT_W, cyBot,
                Math.max(1, (int) (104 / sp.portraitHeight())), sp.portraitFocus() - baseH / 2f,
                Mth.clamp(mouseX, midX - 22, midX + 22), Mth.clamp(mouseY, midY - 10, midY + 10), le);
        for (FormattedCharSequence line : name) {
            g.drawString(font, line, left + PORTRAIT_W / 2 - font.width(line) / 2, nameTop, ZenkaiPalette.TEXT, true);
            nameTop += LINE;
        }
    }

    // ── Entrada ──────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && minecraft != null && minecraft.player != null && minecraft.level != null) {
            if (listBar.mouseClicked(mouseX, mouseY, button) || detailBar.mouseClicked(mouseX, mouseY, button)) return true;
            List<Row> rows = rows();
            int i = rowAt(mouseX, mouseY, rows.stream().map(this::lay).toList());
            if (i >= 0 && rows.get(i).enabled()) {
                choose(rows.get(i).action());
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return listBar.mouseDragged(mouseX, mouseY, button) || detailBar.mouseDragged(mouseX, mouseY, button)
                || super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return listBar.mouseReleased(button) | detailBar.mouseReleased(button) || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseY >= detailTop() && detailBar.mouseScrolled(scrollY, 1)) return true;
        return listBar.mouseScrolled(scrollY, LINE) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void choose(String action) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        PacketDistributor.sendToServer(new DialogueChoicePayload(entityId, action));
        // Volver y reencarnar siguen en el mundo (sello, confirmación): la pantalla se aparta.
        if ("revive".equals(action) || "renounce".equals(action)) {
            handedOver = true;
            onClose();
        }
    }

    @Override
    public void removed() {
        super.removed();
        if (!handedOver && minecraft != null && minecraft.getConnection() != null) {
            PacketDistributor.sendToServer(new DialogueChoicePayload(entityId, "leave"));
        }
    }
}
