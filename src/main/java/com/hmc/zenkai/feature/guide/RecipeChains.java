package com.hmc.zenkai.feature.guide;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity;
import com.hmc.zenkai.content.item.BloodItem;
import com.hmc.zenkai.feature.armor.ArmorFabricationRecipe;
import com.hmc.zenkai.feature.armor.ArmorImbuingRecipe;
import com.hmc.zenkai.feature.armor.ArmorSets;
import com.hmc.zenkai.feature.armor.KiInfusionRecipe;
import com.hmc.zenkai.feature.armor.TemplateDuplicationRecipe;
import com.hmc.zenkai.feature.crusher.CrushingRecipe;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cadena de fabricación hacia atrás para una «meta» del Manual técnico (P6.7, compat opcional con Patchouli): qué pasos,
 * en qué máquina y con qué materias primas. Lee las recetas REALES que se le pasan (en el cliente, las del
 * {@code RecipeManager} sincronizado por el servidor: un datapack que cambie una receta cambia la cadena tras {@code /reload}).
 * Sin tipos de cliente: la usan el libro y los gametests.
 *
 * Reglas para elegir la receta de cada material (decididas con el usuario, 2026-11-30):
 * <ul>
 *   <li>Solo tipos que el libro sabe dibujar: mesa, horno, alto horno, ahumador, cortapiedras y las máquinas de Zenkai
 *       (fabricación, infusión, duplicado de plantillas, trituración con salida segura). Recetas de otros mods: no (JEI).</li>
 *   <li>Sin bucles: se descarta una receta si alguna de sus entradas ya está en el camino (reciclaje ↔ fabricación), o si
 *       la entrada se fabrica a partir del propio producto (lingote ↔ bloque, lingote ↔ polvo).</li>
 *   <li>Excepción: una receta que multiplica su propia entrada (duplicar plantillas, 1 → 2) vale para la meta, y esa
 *       entrada cuenta como materia prima.</li>
 *   <li>Entre las que quedan, la de menos pasos hasta las materias primas; empate: la que menos FE gasta y luego el id.</li>
 *   <li>Los objetos de vanilla son materia prima (no se expanden), salvo la propia meta.</li>
 * </ul>
 */
public final class RecipeChains {
    private RecipeChains() {}

    /** Profundidad máxima y pasos máximos: una cadena más larga se corta (las metas de serie usan 3-4). */
    public static final int MAX_DEPTH = 6;
    public static final int MAX_STEPS = 10;

    /** Dónde se hace un paso. El icono es el bloque (se pinta sin placa de fondo, como el catalizador de JEI). */
    public enum Station {
        CRAFTING, SMELTING, BLASTING, SMOKING, STONECUTTING, FABRICATOR, IMBUING, INFUSER, CRUSHER;

        public ItemStack icon() {
            return new ItemStack(switch (this) {
                case CRAFTING -> Items.CRAFTING_TABLE;
                case SMELTING -> Items.FURNACE;
                case BLASTING -> Items.BLAST_FURNACE;
                case SMOKING -> Items.SMOKER;
                case STONECUTTING -> Items.STONECUTTER;
                case FABRICATOR -> ModBlocks.ARMOR_FABRICATOR.get().asItem();
                case IMBUING -> ModBlocks.IMBUING_STATION.get().asItem();
                case INFUSER -> ModBlocks.KI_INFUSER.get().asItem();
                case CRUSHER -> ModBlocks.CRUSHER.get().asItem();
            });
        }
    }

    /** Una entrada: opciones que valen (rotan en el libro), cuántas por receta y si se gasta (el patrón no). */
    public record Input(List<ItemStack> options, int count, boolean consumed) {
        public ItemStack shown() { return options.get(0); }
    }

    /**
     * Un paso: máquina, receta, entradas y salida POR RECETA, cuántas veces hay que hacerla ({@code crafts}), FE y tiempo
     * por receta, fluido de Ki (tipo y mB por receta) y {@code perPoint}: el imbuido, que se cobra por punto.
     */
    public record Step(Station station, @Nullable ResourceLocation recipeId, List<Input> inputs, ItemStack output,
                       int crafts, long energy, int ticks, @Nullable KiEnergyType ki, int mb, boolean perPoint) {}

    /** Materia prima total (stack de 1, cantidad aparte) y si su cantidad es «por punto» (la sangre del imbuido). */
    public record Raw(ItemStack stack, int count, boolean perPoint) {}

    /** Resultado. {@code truncated}: la cadena pasaba de {@link #MAX_STEPS} y se cortó. */
    public record Chain(ItemStack target, List<Step> steps, List<Raw> raw, long totalEnergy, boolean truncated) {
        public @Nullable Step perPointStep() {
            for (Step s : steps) if (s.perPoint()) return s;
            return null;
        }
    }

    /** Clave de un objeto con sus componentes (los patrones de armadura son un solo ítem con el set en un componente). */
    private record Key(Item item, DataComponentPatch patch) {
        static Key of(ItemStack s) { return new Key(s.getItem(), s.getComponentsPatch()); }
        ItemStack stack() {
            ItemStack s = new ItemStack(BuiltInRegistries.ITEM.wrapAsHolder(item), 1, patch);
            return s;
        }
    }

    private record Producer(ResourceLocation id, Station station, List<Input> inputs, ItemStack output, long energy,
                            int ticks, @Nullable KiEnergyType ki, int mb) {}

    /** Con las recetas del nivel (cliente o servidor). */
    public static Chain resolve(Level level, ItemStack target, boolean imbue) {
        return resolve(level.getRecipeManager().getRecipes(), level, target, imbue);
    }

    /** Con una lista de recetas cualquiera (gametests: añadir o quitar una receta sin tocar el datapack). */
    public static Chain resolve(Collection<RecipeHolder<?>> recipes, Level level, ItemStack target, boolean imbue) {
        HolderLookup.Provider regs = level.registryAccess();
        Map<Key, List<Producer>> index = new HashMap<>();
        for (RecipeHolder<?> h : recipes) {
            Producer p = producer(h, regs);
            if (p != null) index.computeIfAbsent(Key.of(p.output()), k -> new ArrayList<>()).add(p);
        }
        Planner pl = new Planner(index);
        Key root = Key.of(target);
        pl.plan(root, new ArrayList<>(), 0, true);

        // Orden: post-orden desde la meta (las materias primas primero, la meta al final).
        List<Key> order = new ArrayList<>();
        pl.visit(root, new HashSet<>(), order);

        // Demanda: de la meta hacia abajo (orden inverso), redondeando hacia arriba a recetas enteras.
        Map<Key, Integer> demand = new HashMap<>();
        Map<Key, Integer> crafts = new HashMap<>();
        Map<Key, Integer> selfRaw = new LinkedHashMap<>();
        demand.put(root, 1);
        for (int i = order.size() - 1; i >= 0; i--) {
            Key k = order.get(i);
            Producer p = pl.choice.get(k);
            int d = demand.getOrDefault(k, 0);
            if (p == null || d <= 0) continue;
            int c = (d + p.output().getCount() - 1) / p.output().getCount();
            crafts.put(k, c);
            for (Input in : p.inputs()) {
                Key ik = Key.of(in.shown());
                if (ik.equals(k)) { selfRaw.merge(k, c * in.count(), Integer::sum); continue; }
                if (in.consumed()) demand.merge(ik, c * in.count(), Integer::sum);
                else demand.merge(ik, in.count(), Math::max);
            }
        }

        List<Step> steps = new ArrayList<>();
        List<Raw> raw = new ArrayList<>();
        long total = 0;
        for (Key k : order) {
            Producer p = pl.choice.get(k);
            int d = demand.getOrDefault(k, 0);
            if (p == null) {
                if (d > 0) raw.add(new Raw(k.stack(), d, false));
                continue;
            }
            int c = crafts.getOrDefault(k, 0);
            if (c <= 0) continue;
            steps.add(new Step(p.station(), p.id(), p.inputs(), p.output(), c, p.energy(), p.ticks(), p.ki(), p.mb(), false));
            total += p.energy() * c;
        }
        for (Map.Entry<Key, Integer> e : selfRaw.entrySet()) raw.add(new Raw(e.getKey().stack(), e.getValue(), false));

        if (imbue) {
            // Imbuir no tiene salida en su receta (la pieza sale igual con el componente): paso propio, cobrado por punto.
            List<ItemStack> bloods = new ArrayList<>();
            for (Item it : BuiltInRegistries.ITEM) if (it instanceof BloodItem) bloods.add(new ItemStack(it));
            ItemStack piece = target.copyWithCount(1);
            KiEnergyType ki = ArmorImbuingRecipe.requiredFor(level, piece);
            List<Input> ins = new ArrayList<>();
            ins.add(new Input(List.of(piece), 1, true));
            if (!bloods.isEmpty()) ins.add(new Input(bloods, 1, true));
            steps.add(new Step(Station.IMBUING, null, List.copyOf(ins), piece, 1, Math.round(ServerConfig.imbueCostBase()),
                    0, ki, (int) ImbuingStationBlockEntity.IMBUE_MB_PER_POINT, true));
            if (!bloods.isEmpty()) raw.add(new Raw(bloods.get(0), 1, true));
        }
        boolean truncated = steps.size() > MAX_STEPS || pl.cut;
        if (steps.size() > MAX_STEPS) steps = new ArrayList<>(steps.subList(steps.size() - MAX_STEPS, steps.size()));
        return new Chain(target.copyWithCount(1), List.copyOf(steps), List.copyOf(raw), total, truncated);
    }

    private static final class Planner {
        final Map<Key, List<Producer>> index;
        final Map<Key, Producer> choice = new HashMap<>();
        final Map<Key, Integer> cost = new HashMap<>();
        boolean cut;

        Planner(Map<Key, List<Producer>> index) { this.index = index; }

        int plan(Key k, List<Key> path, int depth, boolean isTarget) {
            Integer known = cost.get(k);
            if (known != null) return known;
            String ns = BuiltInRegistries.ITEM.getKey(k.item()).getNamespace();
            if (!isTarget && "minecraft".equals(ns)) { cost.put(k, 0); return 0; }
            if (depth >= MAX_DEPTH) { cut = true; cost.put(k, 0); return 0; }
            List<Producer> cands = index.getOrDefault(k, List.of());
            path.add(k);
            Producer best = null;
            int bestCost = Integer.MAX_VALUE;
            for (Producer p : cands) {
                if (!acceptable(p, k, path, isTarget)) continue;
                int c = 1;
                for (Input in : p.inputs()) {
                    Key ik = Key.of(in.shown());
                    if (ik.equals(k)) continue;   // entrada que la receta multiplica: materia prima
                    c += plan(ik, path, depth + 1, false);
                }
                // Empate de pasos: la que menos FE gasta (el horno antes que el triturador para el cristal), luego el id.
                boolean better = c < bestCost;
                if (!better && c == bestCost && best != null) {
                    better = p.energy() < best.energy()
                            || (p.energy() == best.energy() && p.id().toString().compareTo(best.id().toString()) < 0);
                }
                if (better) {
                    best = p; bestCost = c;
                }
            }
            path.remove(path.size() - 1);
            if (best != null) choice.put(k, best);
            int result = best == null ? 0 : bestCost;
            cost.put(k, result);
            return result;
        }

        boolean acceptable(Producer p, Key k, List<Key> path, boolean isTarget) {
            for (Input in : p.inputs()) {
                for (ItemStack opt : in.options()) {
                    Key ok = Key.of(opt);
                    if (ok.equals(k)) {
                        // Solo se acepta si multiplica (salen más de las que entran) y es la meta.
                        if (!(isTarget && p.output().getCount() > in.count())) return false;
                        continue;
                    }
                    if (path.contains(ok)) return false;
                }
                // Reversible: la entrada se fabrica a partir de este producto (lingote ↔ bloque, lingote ↔ polvo).
                Key ik = Key.of(in.shown());
                if (ik.equals(k)) continue;
                for (Producer back : index.getOrDefault(ik, List.of())) {
                    for (Input bi : back.inputs()) {
                        for (ItemStack o : bi.options()) if (Key.of(o).equals(k)) return false;
                    }
                }
            }
            return true;
        }

        void visit(Key k, Set<Key> seen, List<Key> order) {
            if (!seen.add(k)) return;
            Producer p = choice.get(k);
            if (p != null) {
                for (Input in : p.inputs()) {
                    Key ik = Key.of(in.shown());
                    if (!ik.equals(k)) visit(ik, seen, order);
                }
            }
            order.add(k);
        }
    }

    // ───────────────────────────── recetas → productor ─────────────────────────────

    private static @Nullable Producer producer(RecipeHolder<?> h, HolderLookup.Provider regs) {
        Recipe<?> r = h.value();
        ResourceLocation id = h.id();
        if (r instanceof ArmorFabricationRecipe f) {
            List<ItemStack> mat = options(f.material());
            if (mat.isEmpty() || f.result().isEmpty()) return null;
            return new Producer(id, Station.FABRICATOR, List.of(
                    new Input(List.of(ArmorSets.pattern(f.pattern())), 1, false),
                    new Input(mat, f.count(), true)), f.result(), f.energy(), f.time(), null, 0);
        }
        if (r instanceof KiInfusionRecipe k) {
            List<ItemStack> in = options(k.input().ingredient());
            if (in.isEmpty() || k.output().isEmpty()) return null;
            return new Producer(id, Station.INFUSER, List.of(new Input(in, k.input().count(), true)), k.output(),
                    k.energy(), k.time(), k.ki(), k.fluidAmount());
        }
        if (r instanceof TemplateDuplicationRecipe t) {
            List<ItemStack> tpl = options(t.template()), mat = options(t.material());
            if (tpl.isEmpty() || mat.isEmpty() || t.result().isEmpty()) return null;
            return new Producer(id, Station.FABRICATOR, List.of(new Input(tpl, 1, true), new Input(mat, t.count(), true)),
                    t.result(), t.energy(), t.time(), null, 0);
        }
        if (r instanceof CrushingRecipe c) {
            // Solo la salida segura (probabilidad 1): las extras no se pueden contar para una cadena.
            List<ItemStack> in = options(c.ingredient());
            if (in.isEmpty() || c.infusionAware()) return null;   // reciclaje: su salida depende de la pieza
            for (CrushingRecipe.Output o : c.results()) {
                if (o.chance() >= 1f && !o.stack().isEmpty()) {
                    return new Producer(id, Station.CRUSHER, List.of(new Input(in, c.count(), true)), o.stack(),
                            c.energy(), c.time(), null, 0);
                }
            }
            return null;
        }
        if (r instanceof AbstractCookingRecipe ck) {
            Station st = ck instanceof BlastingRecipe ? Station.BLASTING : ck instanceof SmokingRecipe ? Station.SMOKING
                    : ck instanceof SmeltingRecipe ? Station.SMELTING : null;
            if (st == null || ck.getIngredients().isEmpty()) return null;   // hoguera: no
            List<ItemStack> in = options(ck.getIngredients().get(0));
            ItemStack out = ck.getResultItem(regs);
            if (in.isEmpty() || out.isEmpty()) return null;
            return new Producer(id, st, List.of(new Input(in, 1, true)), out, 0, ck.getCookingTime(), null, 0);
        }
        if (r instanceof StonecutterRecipe sc) {
            List<ItemStack> in = sc.getIngredients().isEmpty() ? List.of() : options(sc.getIngredients().get(0));
            ItemStack out = sc.getResultItem(regs);
            if (in.isEmpty() || out.isEmpty()) return null;
            return new Producer(id, Station.STONECUTTING, List.of(new Input(in, 1, true)), out, 0, 0, null, 0);
        }
        if (r instanceof CraftingRecipe cr && !cr.isSpecial()) {
            ItemStack out = cr.getResultItem(regs);
            if (out.isEmpty()) return null;
            // Ingredientes iguales se juntan en una entrada con su cantidad (la rejilla no se dibuja: cabe en 116 px).
            Map<String, Input> agg = new LinkedHashMap<>();
            for (Ingredient ing : cr.getIngredients()) {
                if (ing.isEmpty()) continue;
                List<ItemStack> opts = options(ing);
                if (opts.isEmpty()) return null;
                String key = signature(opts);
                Input prev = agg.get(key);
                agg.put(key, new Input(opts, prev == null ? 1 : prev.count() + 1, true));
            }
            if (agg.isEmpty()) return null;
            return new Producer(id, Station.CRAFTING, List.copyOf(agg.values()), out, 0, 0, null, 0);
        }
        return null;
    }

    private static List<ItemStack> options(Ingredient ing) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : ing.getItems()) if (!s.isEmpty()) out.add(s.copyWithCount(1));
        return List.copyOf(out);
    }

    private static String signature(List<ItemStack> opts) {
        StringBuilder b = new StringBuilder();
        for (ItemStack s : opts) b.append(BuiltInRegistries.ITEM.getKey(s.getItem())).append(s.getComponentsPatch()).append(';');
        return b.toString();
    }
}
