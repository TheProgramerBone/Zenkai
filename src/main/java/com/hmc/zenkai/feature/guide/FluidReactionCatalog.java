package com.hmc.zenkai.feature.guide;

import com.hmc.zenkai.feature.fluidreact.FluidReactions;
import com.hmc.zenkai.feature.fluidreact.FluidReactions.BlockReaction;
import com.hmc.zenkai.feature.fluidreact.FluidReactions.Family;
import com.hmc.zenkai.feature.fluidreact.FluidReactions.Placement;
import com.hmc.zenkai.feature.hfil.HfilWaterInteractions;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.kichamber.KiFluidInteractions;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lo que el Manual técnico (compat opcional con Patchouli, P6.7) enseña de cada fluido del mod: con qué otro fluido
 * reacciona y qué hace junto a cada bloque. NO hay datos propios: cada fila sale de las mismas funciones y tablas que usa
 * el juego ({@link KiFluidInteractions}, {@link HfilWaterInteractions}, {@link FluidReactions}), así que una regla cambiada
 * en el código cambia el libro. Sin tipos de cliente: vale en un servidor dedicado y en los gametests.
 */
public final class FluidReactionCatalog {
    private FluidReactionCatalog() {}

    /** Prefijo de las claves de lang del libro. */
    public static final String LANG = "book.zenkai.tecnologia.";

    /**
     * Una pareja de fluidos: el otro fluido (clave de lang e iconos, varios si rota: «otro ki»), el bloque que queda
     * ({@code null} = se evapora sin dejar nada) y quién cambia ({@code selfChanges}: el fluido de la entrada, no el otro).
     */
    public record FluidPair(String otherKey, List<Item> otherIcons, @Nullable Block result, boolean selfChanges) {}

    /**
     * Una fila de «junto a un bloque». Las variantes de una misma regla (los 16 colores, escaleras/losas/muros) se juntan
     * en una sola fila que rota entre ellas: {@code from} y {@code to} van en paralelo.
     */
    public record BlockRow(List<Block> from, List<Block> to, double seconds, Placement placement) {}

    /** Las seis entradas del libro, por nombre de familia en minúsculas (id del JSON del libro). */
    public static @Nullable Family family(String id) {
        try {
            return Family.valueOf(id.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static @Nullable KiEnergyType kiOf(Family f) {
        return switch (f) {
            case KI_BASE -> KiEnergyType.BASE;
            case KI_SUPER -> KiEnergyType.SUPER;
            case KI_DIVINE -> KiEnergyType.DIVINE;
            case KI_LEGENDARY -> KiEnergyType.LEGENDARY;
            default -> null;
        };
    }

    public static Item bucket(Family f) {
        KiEnergyType ki = kiOf(f);
        if (ki != null) return ki.fluid().source().get().getBucket();
        return f == Family.HEALING ? ModItems.HEALING_WATER_BUCKET.get() : ModItems.HFIL_BOILING_WATER_BUCKET.get();
    }

    /** Reacciones con otro fluido, en el orden de la guía (agua, lava, curativa, hirviendo, ki). */
    public static List<FluidPair> fluidPairs(Family f) {
        List<FluidPair> out = new ArrayList<>();
        Item water = Items.WATER_BUCKET, lava = Items.LAVA_BUCKET;
        Item healing = ModItems.HEALING_WATER_BUCKET.get(), boiling = ModItems.HFIL_BOILING_WATER_BUCKET.get();
        KiEnergyType ki = kiOf(f);
        if (ki != null) {
            // El ki es siempre el que se vuelve sólido (es el escaso): ver KiFluidInteractions.
            out.add(new FluidPair(LANG + "fluid.water", List.of(water), KiFluidInteractions.withWater(ki).getBlock(), true));
            out.add(new FluidPair(LANG + "fluid.lava", List.of(lava), KiFluidInteractions.withLava(ki).getBlock(), true));
            out.add(new FluidPair(LANG + "fluid.healing", List.of(healing), KiFluidInteractions.withHealing(ki).getBlock(), true));
            out.add(new FluidPair(LANG + "fluid.boiling", List.of(boiling), null, true));
            List<Item> others = new ArrayList<>();
            KiEnergyType firstOther = null;
            for (KiEnergyType o : KiEnergyType.values()) {
                if (o == ki) continue;
                if (firstOther == null) firstOther = o;
                others.add(o.fluid().source().get().getBucket());
            }
            out.add(new FluidPair(LANG + "fluid.other_ki", others, KiFluidInteractions.mixed(ki, firstOther).getBlock(), true));
            return out;
        }
        List<Item> kiBuckets = new ArrayList<>();
        for (KiEnergyType o : KiEnergyType.values()) kiBuckets.add(o.fluid().source().get().getBucket());
        if (f == Family.BOILING) {
            out.add(new FluidPair(LANG + "fluid.water", List.of(water), null, false));
            out.add(new FluidPair(LANG + "fluid.lava_source", List.of(lava), HfilWaterInteractions.boilingLava(true).getBlock(), false));
            out.add(new FluidPair(LANG + "fluid.lava_flowing", List.of(lava), HfilWaterInteractions.boilingLava(false).getBlock(), false));
            out.add(new FluidPair(LANG + "fluid.healing", List.of(healing), HfilWaterInteractions.boilingHealingMix().getBlock(), true));
            out.add(new FluidPair(LANG + "fluid.ki", kiBuckets, null, false));
        } else {
            out.add(new FluidPair(LANG + "fluid.lava_source", List.of(lava), HfilWaterInteractions.healingLava(true).getBlock(), false));
            out.add(new FluidPair(LANG + "fluid.lava_flowing", List.of(lava), HfilWaterInteractions.healingLava(false).getBlock(), false));
            out.add(new FluidPair(LANG + "fluid.boiling", List.of(boiling), HfilWaterInteractions.boilingHealingMix().getBlock(), true));
            out.add(new FluidPair(LANG + "fluid.ki", kiBuckets,
                    KiFluidInteractions.withHealing(KiEnergyType.BASE).getBlock(), false));
        }
        return out;
    }

    /** Reacciones junto a un bloque sólido, con las variantes de color y de forma juntas en una fila. */
    public static List<BlockRow> blockRows(Family f) {
        Map<String, List<BlockReaction>> groups = new LinkedHashMap<>();
        for (BlockReaction r : FluidReactions.blockReactions(f)) {
            String key = base(r.from()) + ">" + base(r.to()) + "@" + r.seconds() + "/" + r.placement();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
        }
        List<BlockRow> out = new ArrayList<>();
        for (List<BlockReaction> g : groups.values()) {
            List<Block> from = new ArrayList<>(), to = new ArrayList<>();
            for (BlockReaction r : g) { from.add(r.from()); to.add(r.to()); }
            out.add(new BlockRow(List.copyOf(from), List.copyOf(to), g.get(0).seconds(), g.get(0).placement()));
        }
        return out;
    }

    /** Id sin color delante ni forma detrás: «red_stained_glass» → «stained_glass», «mossy_cobblestone_slab» → «mossy_cobblestone». */
    private static String base(Block b) {
        String id = BuiltInRegistries.BLOCK.getKey(b).toString();
        for (DyeColor c : DyeColor.values()) {
            String p = ":" + c.getName() + "_";
            int i = id.indexOf(p);
            if (i >= 0) { id = id.substring(0, i + 1) + id.substring(i + p.length()); break; }
        }
        for (String suf : new String[]{"_stairs", "_slab", "_wall"}) {
            if (id.endsWith(suf)) { id = id.substring(0, id.length() - suf.length()); break; }
        }
        // «stone_brick_stairs» → «stone_brick»: la base completa es «stone_bricks»
        if (id.endsWith("_brick")) id = id + "s";
        return id;
    }
}
