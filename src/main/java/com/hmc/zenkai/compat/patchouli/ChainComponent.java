package com.hmc.zenkai.compat.patchouli;

import com.hmc.zenkai.feature.guide.FluidReactionCatalog;
import com.hmc.zenkai.feature.guide.RecipeChains;
import com.hmc.zenkai.feature.guide.RecipeChains.Chain;
import com.hmc.zenkai.feature.guide.RecipeChains.Input;
import com.hmc.zenkai.feature.guide.RecipeChains.Raw;
import com.hmc.zenkai.feature.guide.RecipeChains.Step;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Página de cadena del Manual técnico (P6.7, variante B «lista de pasos» elegida por el usuario el 2026-11-30): cada paso con
 * su número, la máquina, la receta centrada y sus cifras; al final las materias primas y el total de FE.
 *
 * Se usa en dos páginas de una entrada ({@code part} 0 = izquierda, 1 = derecha). La cadena se divide en hojas del alto de una
 * página; si salen más de dos, la página derecha lleva «‹ 1/2 ›» y las dos avanzan juntas (Patchouli no deja cambiar el número
 * de páginas de una entrada desde código, y una cadena cambiada por datapack puede crecer).
 *
 * JSON (lo instancia Patchouli con Gson; los campos se rellenan por nombre):
 * <pre>{ "type": "patchouli:custom", "class": "com.hmc.zenkai.compat.patchouli.ChainComponent",
 *   "target": "zenkai:frieza_force_armor_chestplate", "imbue": "true", "part": "0", "title": "book.zenkai.tecnologia.meta.imbued_armor" }</pre>
 */
public class ChainComponent implements ICustomComponent {
    // Texto a propósito: en la plantilla llegan como variables de Patchouli («#imbue») y se resuelven en onVariablesAvailable.
    String target = "";
    String imbue = "false";
    String part = "0";
    String title = "";

    private transient boolean imbueOn;
    private transient int side;

    private transient int x, y;
    private transient ItemStack stack = ItemStack.EMPTY;
    private transient @Nullable Chain laidOut;
    private transient int laidGen = -1;
    private transient List<List<Object>> sheets = List.of();

    private static final int GAP = 7;
    private static final int NAV_Y = 128;
    /** Flecha de navegación bajo el ratón en el último fotograma (-1, 0, +1): el clic la usa tal cual. */
    private transient int navHover;
    private static final String L = FluidReactionCatalog.LANG;

    /** Bloque de resumen (materias primas y totales). */
    private record Summary(Chain chain) {}
    /** Bloque de paso con su número en la cadena. */
    private record Numbered(Step step, int n) {}

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider regs) {
        target = lookup.apply(IVariable.wrap(target)).asString();
        title = lookup.apply(IVariable.wrap(title)).asString();
        imbueOn = Boolean.parseBoolean(lookup.apply(IVariable.wrap(imbue)).asString("false"));
        try {
            side = Integer.parseInt(lookup.apply(IVariable.wrap(part)).asString("0"));
        } catch (NumberFormatException e) {
            side = 0;
        }
        ResourceLocation id = ResourceLocation.tryParse(target);
        stack = id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(id));
    }

    private String key() {
        return "chain:" + target + (imbueOn ? "#imbue" : "");
    }

    @Override
    public void render(GuiGraphics g, IComponentRenderContext ctx, float pticks, int mouseX, int mouseY) {
        Chain chain = GuideCache.chain(stack, imbueOn);
        if (chain != laidOut || laidGen != GuideCache.generation()) {
            sheets = layout(chain);
            laidOut = chain;
            laidGen = GuideCache.generation();
        }
        int mx = mouseX - x, my = mouseY - y;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        GuideRender.header(g, ctx, Component.translatable(title), mx, my);
        int spreads = (sheets.size() + 1) / 2;
        int page = Math.min(GuideCache.page(key()), Math.max(0, spreads - 1));
        int idx = page * 2 + side;
        if (chain == null || chain.steps().isEmpty()) {
            if (side == 0) GuideRender.centered(g, ctx, Component.translatable(L + "no_recipe"), GuideRender.TOP + 4, GuideRender.MUTED);
        } else if (idx < sheets.size()) {
            int yy = GuideRender.TOP;
            for (Object b : sheets.get(idx)) {
                if (b instanceof Numbered s) drawStep(g, ctx, s.step(), s.n(), yy, mx, my);
                else if (b instanceof Summary s) drawSummary(g, ctx, s.chain(), yy, mx, my);
                yy += height(b) + GAP;
            }
        }
        navHover = 0;
        if (side == 1 && spreads > 1) {
            GuideRender.nav(g, ctx, NAV_Y, page, spreads);
            navHover = GuideRender.navHit(ctx, mx, my, NAV_Y, spreads, page);
        }
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(IComponentRenderContext ctx, double mouseX, double mouseY, int button) {
        int spreads = (sheets.size() + 1) / 2;
        if (side != 1 || spreads <= 1) return false;
        int page = Math.min(GuideCache.page(key()), spreads - 1);
        // Las coordenadas del clic, por isAreaHovered (las mismas que al pintar); la flecha vista al pintar, de respaldo.
        int hit = GuideRender.navHit(ctx, mouseX - x, mouseY - y, NAV_Y, spreads, page);
        if (hit == 0) hit = navHover;
        if (hit == 0) return false;
        GuideCache.setPage(key(), Math.max(0, Math.min(spreads - 1, page + hit)));
        return true;
    }

    // ───────────────────────────── maquetación ─────────────────────────────

    private static List<List<Object>> layout(@Nullable Chain chain) {
        if (chain == null || chain.steps().isEmpty()) return List.of();
        List<Object> blocks = new ArrayList<>();
        int n = 1;
        for (Step s : chain.steps()) blocks.add(new Numbered(s, n++));
        blocks.add(new Summary(chain));
        List<List<Object>> sheets = paginate(blocks, GuideRender.BOTTOM - GuideRender.TOP);
        if (sheets.size() > 2) sheets = paginate(blocks, NAV_Y - 4 - GuideRender.TOP);
        // Una sola hoja con pasos y resumen: el resumen pasa a la página derecha (no dejarla vacía).
        if (sheets.size() == 1 && sheets.get(0).size() > 1) {
            List<Object> first = new ArrayList<>(sheets.get(0));
            Object last = first.remove(first.size() - 1);
            sheets = List.of(first, List.of(last));
        }
        return sheets;
    }

    private static List<List<Object>> paginate(List<Object> blocks, int avail) {
        List<List<Object>> out = new ArrayList<>();
        List<Object> cur = new ArrayList<>();
        int used = 0;
        for (Object b : blocks) {
            int h = height(b);
            int need = cur.isEmpty() ? h : used + GAP + h;
            if (!cur.isEmpty() && need > avail) {
                out.add(cur);
                cur = new ArrayList<>();
                need = h;
            }
            cur.add(b);
            used = need;
        }
        if (!cur.isEmpty()) out.add(cur);
        return out;
    }

    private static int height(Object b) {
        if (b instanceof Numbered s) {
            Step st = s.step();
            return 10 + 4 + 16 + (st.inputs().size() > 3 ? 20 : 0) + 4 + 11 + (st.perPoint() ? 11 : 0);
        }
        Chain c = ((Summary) b).chain();
        int rows = (c.raw().size() + 4) / 5;
        return 1 + 4 + 9 + 4 + rows * 20 + 13 + (c.truncated() ? 10 : 0);
    }

    // ───────────────────────────── dibujo ─────────────────────────────

    private static ItemStack rotate(IComponentRenderContext ctx, List<ItemStack> options, int count) {
        ItemStack s = options.get((ctx.getTicksInBook() / 20) % options.size());
        return s.copyWithCount(Math.max(1, count));
    }

    private void drawStep(GuiGraphics g, IComponentRenderContext ctx, Step st, int n, int yy, int mx, int my) {
        GuideRender.badge(g, 2, yy, n);
        GuideRender.fitText(g, ctx, st.station().icon().getHoverName(), 15, yy + 1, GuideRender.W - 15, GuideRender.LABEL, mx, my);
        int rowY = yy + 14;
        List<ItemStack> ins = new ArrayList<>();
        for (Input in : st.inputs()) ins.add(rotate(ctx, in.options(), in.consumed() ? in.count() * st.crafts() : in.count()));
        ItemStack out = st.output().copyWithCount(Math.max(1, st.output().getCount() * st.crafts()));

        List<GuideRender.Part> row = GuideRender.parts();
        final int ry = rowY;
        if (ins.size() > 3) {
            for (ItemStack s : ins) row.add(slotPart(g, ctx, s, ry, mx, my));
            GuideRender.row(row, 3);
            row = GuideRender.parts();
            rowY += 20;
        } else {
            for (ItemStack s : ins) row.add(slotPart(g, ctx, s, ry, mx, my));
        }
        final int ry2 = rowY;
        row.add(new GuideRender.Part(7, px -> GuideRender.arrow(g, px, ry2 + 8)));
        row.add(new GuideRender.Part(16, px -> GuideRender.item(g, ctx, st.station().icon(), px, ry2, mx, my)));
        row.add(new GuideRender.Part(7, px -> GuideRender.arrow(g, px, ry2 + 8)));
        row.add(slotPart(g, ctx, out, ry2, mx, my));
        GuideRender.row(row, 3);

        int chipY = rowY + 20;
        List<GuideRender.Part> chips = GuideRender.parts();
        boolean timed = st.ticks() > 0;
        if (timed) {
            String secs = ZenkaiNumbers.screen(st.ticks() / 20.0) + " s";
            String s = st.crafts() > 1 ? st.crafts() + " x " + secs : secs;
            chips.add(chipPart(g, ctx, s, null, chipY, mx, my, null));
        } else if (st.crafts() > 1) {
            chips.add(chipPart(g, ctx, "x" + st.crafts(), null, chipY, mx, my, null));
        }
        if (st.energy() > 0) {
            long fe = st.perPoint() ? st.energy() : st.energy() * st.crafts();
            chips.add(chipPart(g, ctx, ZenkaiNumbers.screen(fe) + " FE", null, chipY, mx, my,
                    ZenkaiNumbers.isCompacted(fe) ? Component.literal(ZenkaiNumbers.exact(fe) + " FE") : null));
        }
        if (st.ki() != null && st.mb() > 0) {
            long mb = st.perPoint() ? st.mb() : (long) st.mb() * st.crafts();
            chips.add(chipPart(g, ctx, ZenkaiNumbers.screen(mb) + " mB", st.ki().argb(), chipY, mx, my,
                    Component.translatable(st.ki().langKey()).append(": " + ZenkaiNumbers.exact(mb) + " mB")));
        }
        if (!chips.isEmpty()) GuideRender.row(chips, 8);
        if (st.perPoint()) GuideRender.centered(g, ctx, Component.translatable(L + "per_point"), chipY + 13, GuideRender.MUTED);
    }

    private void drawSummary(GuiGraphics g, IComponentRenderContext ctx, Chain c, int yy, int mx, int my) {
        // Al principio de una hoja ya está la raya de la cabecera justo encima: no se dobla.
        if (yy > GuideRender.TOP) g.fill(8, yy, GuideRender.W - 8, yy + 1, GuideRender.SHADE);
        g.drawString(GuideRender.font(), GuideRender.styled(ctx, Component.translatable(L + "raw")), 2, yy + 5, GuideRender.LABEL, false);
        int rowY = yy + 18;
        List<Raw> raws = c.raw();
        for (int i = 0; i < raws.size(); i += 5) {
            List<GuideRender.Part> row = GuideRender.parts();
            final int ry = rowY;
            for (Raw r : raws.subList(i, Math.min(raws.size(), i + 5))) {
                row.add(slotPart(g, ctx, r.stack().copyWithCount(r.count()), ry, mx, my));
            }
            GuideRender.row(row, 5);
            rowY += 20;
        }
        int chipY = rowY;
        List<GuideRender.Part> chips = GuideRender.parts();
        if (c.totalEnergy() > 0) {
            chips.add(chipPart(g, ctx, ZenkaiNumbers.screen(c.totalEnergy()) + " FE", null, chipY, mx, my,
                    ZenkaiNumbers.isCompacted(c.totalEnergy()) ? Component.literal(ZenkaiNumbers.exact(c.totalEnergy()) + " FE") : null));
        }
        Map<KiEnergyType, Long> fluids = new EnumMap<>(KiEnergyType.class);
        for (Step s : c.steps()) {
            if (s.ki() != null && s.mb() > 0 && !s.perPoint()) fluids.merge(s.ki(), (long) s.mb() * s.crafts(), Long::sum);
        }
        for (Map.Entry<KiEnergyType, Long> e : fluids.entrySet()) {
            chips.add(chipPart(g, ctx, ZenkaiNumbers.screen(e.getValue()) + " mB", e.getKey().argb(), chipY, mx, my,
                    Component.translatable(e.getKey().langKey()).append(": " + ZenkaiNumbers.exact(e.getValue()) + " mB")));
        }
        if (c.perPointStep() != null) {
            Component plus = GuideRender.styled(ctx, Component.translatable(L + "plus_imbue"));
            int w = GuideRender.font().width(plus);
            chips.add(new GuideRender.Part(w, px -> g.drawString(GuideRender.font(), plus, px, chipY + 2, GuideRender.MUTED, false)));
        }
        if (!chips.isEmpty()) GuideRender.row(chips, 8);
        if (c.truncated()) GuideRender.centered(g, ctx, Component.translatable(L + "truncated"), chipY + 14, GuideRender.MUTED);
    }

    private static GuideRender.Part slotPart(GuiGraphics g, IComponentRenderContext ctx, ItemStack s, int ry, int mx, int my) {
        return new GuideRender.Part(16, px -> {
            GuideRender.slot(g, px, ry);
            GuideRender.item(g, ctx, s, px, ry, mx, my);
        });
    }

    private static GuideRender.Part chipPart(GuiGraphics g, IComponentRenderContext ctx, String s, @Nullable Integer swatch,
                                             int cy, int mx, int my, @Nullable Component tip) {
        int w = GuideRender.chipWidth(s, swatch != null);
        return new GuideRender.Part(w, px -> {
            GuideRender.chip(g, px, cy, s, swatch);
            if (tip != null && ctx.isAreaHovered(mx, my, px, cy, w, 11)) {
                ctx.setHoverTooltipComponents(List.of(tip.copy().withStyle(ChatFormatting.GRAY)));
            }
        });
    }
}
