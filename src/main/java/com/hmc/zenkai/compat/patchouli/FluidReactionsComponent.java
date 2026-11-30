package com.hmc.zenkai.compat.patchouli;

import com.hmc.zenkai.feature.fluidreact.FluidReactions;
import com.hmc.zenkai.feature.fluidreact.FluidReactions.Family;
import com.hmc.zenkai.feature.fluidreact.FluidReactions.Placement;
import com.hmc.zenkai.feature.guide.FluidReactionCatalog;
import com.hmc.zenkai.feature.guide.FluidReactionCatalog.BlockRow;
import com.hmc.zenkai.feature.guide.FluidReactionCatalog.FluidPair;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Página de interacciones de un fluido del mod en el Manual técnico (P6.7, pedida por el usuario el 2026-11-30): {@code side}
 * «fluids» = qué pasa al tocar otro fluido; «blocks» = qué hace junto a cada bloque, con su tiempo medio. Las filas salen de
 * {@link FluidReactionCatalog}, que lee las mismas tablas que el juego. Si no caben, la página lleva «‹ 1/3 ›» propio.
 *
 * <pre>{ "type": "patchouli:custom", "class": "com.hmc.zenkai.compat.patchouli.FluidReactionsComponent",
 *   "fluid": "ki_super", "side": "blocks", "title": "fluid.zenkai.ki_super" }</pre>
 */
public class FluidReactionsComponent implements ICustomComponent {
    String fluid = "";
    String side = "fluids";
    String title = "";

    private transient int x, y;
    private transient @Nullable Family family;

    private static final int ROW_H = 21;
    private static final int NAV_Y = 128;
    /** Flecha de navegación bajo el ratón en el último fotograma (-1, 0, +1): el clic la usa tal cual. */
    private transient int navHover;
    private static final String L = FluidReactionCatalog.LANG;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider regs) {
        fluid = lookup.apply(IVariable.wrap(fluid)).asString();
        side = lookup.apply(IVariable.wrap(side)).asString();
        title = lookup.apply(IVariable.wrap(title)).asString();
        family = FluidReactionCatalog.family(fluid);
    }

    private boolean blocks() {
        return "blocks".equals(side);
    }

    private String key() {
        return "fluid:" + fluid + ":" + side;
    }

    private int rowCount() {
        if (family == null) return 0;
        return blocks() ? FluidReactionCatalog.blockRows(family).size() : FluidReactionCatalog.fluidPairs(family).size();
    }

    /** Filas por hoja: sin navegación caben 5 (más la nota del ki); con navegación, 4. */
    private int perSheet(boolean nav) {
        int avail = (nav ? NAV_Y - 4 : GuideRender.BOTTOM) - (GuideRender.TOP + 12) - (hasNote() ? 10 : 0);
        return Math.max(1, avail / ROW_H);
    }

    private boolean hasNote() {
        return blocks() && family != null && FluidReactionCatalog.kiOf(family) != null;
    }

    private int pages() {
        int n = rowCount();
        if (n <= perSheet(false)) return 1;
        return (n + perSheet(true) - 1) / perSheet(true);
    }

    @Override
    public void render(GuiGraphics g, IComponentRenderContext ctx, float pticks, int mouseX, int mouseY) {
        if (family == null) return;
        int mx = mouseX - x, my = mouseY - y;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        GuideRender.header(g, ctx, Component.translatable(title), mx, my);
        g.drawString(GuideRender.font(), GuideRender.styled(ctx, Component.translatable(L + (blocks() ? "with_block" : "with_fluid"))),
                2, GuideRender.TOP, GuideRender.MUTED, false);
        int pages = pages();
        int page = Math.min(GuideCache.page(key()), pages - 1);
        int per = perSheet(pages > 1);
        int from = page * per, yy = GuideRender.TOP + 12;
        if (blocks()) {
            List<BlockRow> rows = FluidReactionCatalog.blockRows(family);
            for (int i = from; i < Math.min(rows.size(), from + per); i++, yy += ROW_H) drawBlockRow(g, ctx, rows.get(i), yy, mx, my);
            if (hasNote() && page == pages - 1) {
                String pct = ZenkaiNumbers.screen(FluidReactions.kiSpentChance() * 100.0);
                GuideRender.centered(g, ctx, Component.translatable(L + "ki_spent", pct), yy + 1, GuideRender.MUTED);
            }
        } else {
            List<FluidPair> rows = FluidReactionCatalog.fluidPairs(family);
            for (int i = from; i < Math.min(rows.size(), from + per); i++, yy += ROW_H) drawPair(g, ctx, rows.get(i), yy, mx, my);
        }
        navHover = 0;
        if (pages > 1) {
            GuideRender.nav(g, ctx, NAV_Y, page, pages);
            navHover = GuideRender.navHit(ctx, mx, my, NAV_Y, pages, page);
        }
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(IComponentRenderContext ctx, double mouseX, double mouseY, int button) {
        int pages = pages();
        if (pages <= 1) return false;
        int page = Math.min(GuideCache.page(key()), pages - 1);
        // Las coordenadas del clic, por isAreaHovered (las mismas que al pintar); la flecha vista al pintar, de respaldo.
        int hit = GuideRender.navHit(ctx, mouseX - x, mouseY - y, NAV_Y, pages, page);
        if (hit == 0) hit = navHover;
        if (hit == 0) return false;
        GuideCache.setPage(key(), Math.max(0, Math.min(pages - 1, page + hit)));
        return true;
    }

    private static <T> T pick(IComponentRenderContext ctx, List<T> list) {
        return list.get((ctx.getTicksInBook() / 20) % list.size());
    }

    private void drawPair(GuiGraphics g, IComponentRenderContext ctx, FluidPair p, int yy, int mx, int my) {
        int sx = 3;
        GuideRender.slot(g, sx, yy);
        GuideRender.item(g, ctx, new ItemStack(pick(ctx, p.otherIcons())), sx, yy, mx, my);
        GuideRender.arrow(g, sx + 20, yy + 8);
        Component result;
        if (p.result() != null) {
            GuideRender.slot(g, sx + 30, yy);
            GuideRender.item(g, ctx, new ItemStack(p.result().asItem()), sx + 30, yy, mx, my);
            result = p.result().getName();
        } else {
            GuideRender.emptySlot(g, sx + 30, yy);
            result = Component.translatable(L + (p.selfChanges() ? "evaporates_self" : "evaporates_other"));
        }
        int tx = sx + 52, tw = GuideRender.W - tx;
        GuideRender.fitText(g, ctx, Component.translatable(p.otherKey()), tx, yy - 1, tw, GuideRender.BODY, mx, my);
        GuideRender.fitText(g, ctx, result, tx, yy + 9, tw, GuideRender.MUTED, mx, my);
    }

    private void drawBlockRow(GuiGraphics g, IComponentRenderContext ctx, BlockRow r, int yy, int mx, int my) {
        int sx = 3;
        int i = (ctx.getTicksInBook() / 20) % r.from().size();
        Block from = r.from().get(i), to = r.to().get(i);
        GuideRender.slot(g, sx, yy);
        GuideRender.item(g, ctx, new ItemStack(from.asItem()), sx, yy, mx, my);
        GuideRender.arrow(g, sx + 20, yy + 8);
        GuideRender.slot(g, sx + 30, yy);
        Item toItem = to.asItem();
        if (toItem != net.minecraft.world.item.Items.AIR) GuideRender.item(g, ctx, new ItemStack(toItem), sx + 30, yy, mx, my);
        String s = r.seconds() <= 0 ? Component.translatable(L + "instant").getString() : ZenkaiNumbers.screen(r.seconds()) + " s";
        int w = GuideRender.chipWidth(s, false);
        int cx = GuideRender.W - 3 - w;
        GuideRender.chip(g, cx, yy + 3, s, null);
        // Lado del fluido y resultado «aire» (se derrite/evapora): en el tooltip de la fila, sin ocupar sitio.
        if (ctx.isAreaHovered(mx, my, sx + 50, yy, cx - sx - 50, 16) || ctx.isAreaHovered(mx, my, cx, yy + 3, w, 11)) {
            List<Component> tip = new java.util.ArrayList<>();
            tip.add(Component.translatable(L + "placement." + r.placement().name().toLowerCase(java.util.Locale.ROOT)));
            if (toItem == net.minecraft.world.item.Items.AIR) tip.add(Component.translatable(L + "melts").withStyle(ChatFormatting.GRAY));
            if (r.placement() != Placement.ANY || toItem == net.minecraft.world.item.Items.AIR) ctx.setHoverTooltipComponents(tip);
        }
    }
}
