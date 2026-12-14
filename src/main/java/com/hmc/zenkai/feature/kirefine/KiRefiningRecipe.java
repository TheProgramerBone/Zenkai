package com.hmc.zenkai.feature.kirefine;

import com.hmc.zenkai.feature.armor.ArmorImbuingRecipe;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModRecipes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Receta del Refinador de Ki (0.7.2 §3.8), por datapack al estilo de {@code zenkai:ki_infusion}:
 * <pre>{ "type": "zenkai:ki_refining",
 *   "input":  { "ki": "super", "amount": 4000 },
 *   "output": { "ki": "divine", "amount": 500 },
 *   "catalyst": { "item": "zenkai:namek_crystal" },     // opcional
 *   "catalyst_batches": 4,                              // lotes que rinde cada uno (1 si falta)
 *   "seed": { "ki": "divine", "amount": 50 },           // opcional: se comprueba, NO se gasta
 *   "energy": 120000, "ticks": 400, "min_lens": "divine" }</pre>
 * No hay campo de modo: una receta es de BAJAR si su salida tiene un escalón ({@link KiEnergyType#rank()}) menor que la
 * entrada, y de SUBIR si no. {@code energy} es el FE total del lote, cobrado por tick.
 */
public record KiRefiningRecipe(KiEnergyType inputKi, int inputAmount, KiEnergyType outputKi, int outputAmount,
                               Optional<Ingredient> catalyst, Optional<KiAmount> seed, int energy, int ticks,
                               KiEnergyType minLens, int catalystBatches) implements Recipe<KiRefiningRecipe.Input> {

    /** Un tipo de ki y una cantidad en mB. */
    public record KiAmount(KiEnergyType ki, int amount) {
        static final Codec<KiAmount> CODEC = RecordCodecBuilder.create(i -> i.group(
                ArmorImbuingRecipe.KI_CODEC.fieldOf("ki").forGetter(KiAmount::ki),
                Codec.intRange(1, 1_000_000).fieldOf("amount").forGetter(KiAmount::amount)
        ).apply(i, KiAmount::new));
    }

    /** La máquina no usa el emparejado de vanilla: la búsqueda es {@link #select}. */
    public record Input(ItemStack stack) implements RecipeInput {
        @Override public @NotNull ItemStack getItem(int index) { return stack; }
        @Override public int size() { return 1; }
    }

    public static final MapCodec<KiRefiningRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            KiAmount.CODEC.fieldOf("input").forGetter(r -> new KiAmount(r.inputKi, r.inputAmount)),
            KiAmount.CODEC.fieldOf("output").forGetter(r -> new KiAmount(r.outputKi, r.outputAmount)),
            Ingredient.CODEC_NONEMPTY.optionalFieldOf("catalyst").forGetter(KiRefiningRecipe::catalyst),
            KiAmount.CODEC.optionalFieldOf("seed").forGetter(KiRefiningRecipe::seed),
            Codec.intRange(0, 1_000_000_000).fieldOf("energy").forGetter(KiRefiningRecipe::energy),
            Codec.intRange(1, 30_000).fieldOf("ticks").forGetter(KiRefiningRecipe::ticks),
            ArmorImbuingRecipe.KI_CODEC.fieldOf("min_lens").forGetter(KiRefiningRecipe::minLens),
            Codec.intRange(1, 1_000).optionalFieldOf("catalyst_batches", 1).forGetter(KiRefiningRecipe::catalystBatches)
    ).apply(i, (in, out, cat, seed, fe, t, lens, uses) -> new KiRefiningRecipe(in.ki(), in.amount(), out.ki(), out.amount(),
            cat, seed, fe, t, lens, uses)));

    public static final StreamCodec<RegistryFriendlyByteBuf, KiRefiningRecipe> STREAM_CODEC = StreamCodec.of(
            (buf, r) -> {
                buf.writeEnum(r.inputKi);
                ByteBufCodecs.VAR_INT.encode(buf, r.inputAmount);
                buf.writeEnum(r.outputKi);
                ByteBufCodecs.VAR_INT.encode(buf, r.outputAmount);
                buf.writeBoolean(r.catalyst.isPresent());
                r.catalyst.ifPresent(c -> Ingredient.CONTENTS_STREAM_CODEC.encode(buf, c));
                buf.writeBoolean(r.seed.isPresent());
                r.seed.ifPresent(s -> {
                    buf.writeEnum(s.ki());
                    ByteBufCodecs.VAR_INT.encode(buf, s.amount());
                });
                ByteBufCodecs.VAR_INT.encode(buf, r.energy);
                ByteBufCodecs.VAR_INT.encode(buf, r.ticks);
                buf.writeEnum(r.minLens);
                ByteBufCodecs.VAR_INT.encode(buf, r.catalystBatches);
            },
            buf -> {
                KiEnergyType in = buf.readEnum(KiEnergyType.class);
                int inAmount = ByteBufCodecs.VAR_INT.decode(buf);
                KiEnergyType out = buf.readEnum(KiEnergyType.class);
                int outAmount = ByteBufCodecs.VAR_INT.decode(buf);
                Optional<Ingredient> cat = buf.readBoolean()
                        ? Optional.of(Ingredient.CONTENTS_STREAM_CODEC.decode(buf)) : Optional.empty();
                Optional<KiAmount> seed = buf.readBoolean()
                        ? Optional.of(new KiAmount(buf.readEnum(KiEnergyType.class), ByteBufCodecs.VAR_INT.decode(buf)))
                        : Optional.empty();
                int energy = ByteBufCodecs.VAR_INT.decode(buf);
                int ticks = ByteBufCodecs.VAR_INT.decode(buf);
                return new KiRefiningRecipe(in, inAmount, out, outAmount, cat, seed, energy, ticks,
                        buf.readEnum(KiEnergyType.class), ByteBufCodecs.VAR_INT.decode(buf));
            });

    public boolean downgrade() { return outputKi.rank() < inputKi.rank(); }

    /**
     * ¿Llega esa lente? Un escalón por encima del mínimo, o el MISMO tipo: Divina y Legendaria comparten escalón y
     * ninguna hace lo de la otra (ramas paralelas).
     */
    public boolean lensAllows(@Nullable KiEnergyType lens) {
        return lens != null && (lens == minLens || lens.rank() > minLens.rank());
    }

    /**
     * Invariante de FE: lo gastado (energía más lo que valía la entrada) debe ser MAYOR que lo que vale la salida; si no,
     * el refinador más un conversor crearía FE.
     */
    public boolean keepsFeInvariant() {
        return energy + (long) inputAmount * inputKi.fePerMb() > (long) outputAmount * outputKi.fePerMb();
    }

    // ── Búsquedas (las comparten máquina, pantalla, JEI y gametests) ──────────

    private static List<RecipeHolder<KiRefiningRecipe>> all(RecipeManager rm) {
        return rm.getAllRecipesFor(ModRecipes.KI_REFINING.get()).stream()
                .sorted(Comparator.comparing(h -> h.id().toString())).toList();
    }

    /** La receta para ese modo, esa entrada y esa lente; vacío si no hay ninguna a su alcance. */
    public static Optional<RecipeHolder<KiRefiningRecipe>> select(RecipeManager rm, boolean up, @Nullable KiEnergyType input,
                                                                  @Nullable KiEnergyType lens) {
        if (input == null) return Optional.empty();
        return all(rm).stream().filter(h -> h.value().inputKi == input && h.value().downgrade() != up
                && h.value().lensAllows(lens)).findFirst();
    }

    /** ¿Hay alguna receta de ese modo para esa entrada, con la lente que sea? (distingue «no llega» de «no hay»). */
    public static boolean anyFor(RecipeManager rm, boolean up, @Nullable KiEnergyType input) {
        return input != null && all(rm).stream().anyMatch(h -> h.value().inputKi == input && h.value().downgrade() != up);
    }

    /** ¿Algún lote usa ese ítem de catalizador? (filtro de la automatización). */
    public static boolean isCatalyst(RecipeManager rm, ItemStack stack) {
        return !stack.isEmpty() && all(rm).stream().anyMatch(h -> h.value().catalyst.map(c -> c.test(stack)).orElse(false));
    }

    @Override public boolean matches(@NotNull Input in, @NotNull Level level) {
        return catalyst.map(c -> c.test(in.stack())).orElse(true);
    }
    @Override public @NotNull ItemStack assemble(@NotNull Input in, HolderLookup.@NotNull Provider regs) { return ItemStack.EMPTY; }
    @Override public boolean canCraftInDimensions(int w, int h) { return true; }
    @Override public @NotNull ItemStack getResultItem(HolderLookup.@NotNull Provider regs) { return ItemStack.EMPTY; }
    @Override public boolean isSpecial() { return true; }
    @Override public @NotNull RecipeSerializer<?> getSerializer() { return ModRecipes.KI_REFINING_SERIALIZER.get(); }
    @Override public @NotNull RecipeType<?> getType() { return ModRecipes.KI_REFINING.get(); }

    public static final class Serializer implements RecipeSerializer<KiRefiningRecipe> {
        @Override public @NotNull MapCodec<KiRefiningRecipe> codec() { return CODEC; }
        @Override public @NotNull StreamCodec<RegistryFriendlyByteBuf, KiRefiningRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
