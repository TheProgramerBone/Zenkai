package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.KiRefinerMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.KiRefinerBlock;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.kirefine.KiRefiningRecipe;
import com.hmc.zenkai.feature.sideconfig.PortGroup;
import com.hmc.zenkai.feature.sideconfig.PortSpec;
import com.hmc.zenkai.feature.sideconfig.TankView;
import com.hmc.zenkai.feature.telemetry.MachineHistory;
import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Refinador de Ki (0.7.2 §3.8): sube un tipo de Ki con pérdida o lo baja 1:1, según recetas {@code zenkai:ki_refining}.
 * La lente es el TIER (hasta dónde llega) y el cristal el catalizador. Tres tanques que no se mezclan nunca: entrada (el
 * de la base común), siembra y salida, cada uno con sus caras.
 *
 * La siembra es una LLAVE, no un ingrediente: para hacer Divino o Legendario hay que tener 50 mB de ese tipo, y no se
 * gastan. Así alguien tuvo que transformarse al menos una vez. Nada del interior la llena desde la salida.
 */
public class KiRefinerBlockEntity extends KiMachineBlockEntity {

    public static final int SLOT_LENS = UPGRADE_SLOTS, SLOT_CATALYST = UPGRADE_SLOTS + 1;
    public static final int SLOTS = UPGRADE_SLOTS + 2;
    /** Velocidad, almacenamiento y batería: la eficiencia recortaría la pérdida, que es el balance. */
    public static final int[] UPGRADES = KiCondenserBlockEntity.UPGRADES;
    public static final int SEED_CAPACITY = 1_000;
    /** mB de siembra con los que la escotilla se enciende (el mínimo de las recetas de serie). */
    public static final int SEED_LIT_MB = 50;

    private static final Limits LIMITS = new Limits(ServerConfig::kiRefinerFeCapacity, ServerConfig::kiRefinerMaxReceive,
            ServerConfig::kiRefinerTankCapacity);

    public static boolean validFor(int slot, ItemStack stack) {
        if (slot == SLOT_LENS) return stack.getItem() instanceof NamekLensItem;
        if (slot == SLOT_CATALYST) return !(stack.getItem() instanceof NamekLensItem);   // la receta decide
        for (int u : UPGRADES) if (u == slot) return upgradeValid(slot, stack);
        return false;
    }

    public static int slotLimit(int slot) {
        if (slot == SLOT_LENS) return 1;
        if (slot == SLOT_CATALYST) return 64;
        return upgradeLimit(slot);
    }

    /** ¿Ese tipo puede ser siembra? Solo los dos que exigen haberse transformado. */
    public static boolean isSeedType(@Nullable KiEnergyType t) { return t == KiEnergyType.DIVINE || t == KiEnergyType.LEGENDARY; }

    /** Por qué la máquina no trabaja (o READY). Lo comparten el tick, la pantalla y los gametests. */
    public enum State {
        READY, OFF, NO_LENS, NO_INPUT, NO_TARGET, LENS_TOO_LOW, SEED_MISSING, SEED_MISMATCH, NO_CATALYST,
        NOT_ENOUGH_INPUT, OUTPUT_OTHER, OUTPUT_FULL, NO_ENERGY
    }

    /** Lo que hay en la máquina ahora mismo (el cliente lo arma con lo que sincroniza el menú). */
    public record Contents(boolean on, @Nullable KiEnergyType lens, @Nullable KiEnergyType input, int inputAmount,
                           @Nullable KiEnergyType seed, int seedAmount, @Nullable KiEnergyType output, int outputRoom,
                           ItemStack catalyst, int catalystLeft, int energy) {}

    /**
     * Las reglas, en el orden en que se enseñan. {@code recipe} es la de {@link KiRefiningRecipe#select}, o null;
     * {@code anyRecipe} dice si hay alguna para esa entrada con otra lente. {@code cost} es la FE de este tick.
     */
    public static State evaluate(Contents c, @Nullable KiRefiningRecipe recipe, boolean anyRecipe, int cost) {
        if (!c.on()) return State.OFF;
        if (c.lens() == null) return State.NO_LENS;
        if (c.input() == null || c.inputAmount() <= 0) return State.NO_INPUT;
        if (recipe == null) return anyRecipe ? State.LENS_TOO_LOW : State.NO_TARGET;
        if (recipe.seed().isPresent()) {
            KiRefiningRecipe.KiAmount need = recipe.seed().get();
            if (c.seed() != null && c.seedAmount() > 0 && c.seed() != need.ki()) return State.SEED_MISMATCH;
            if (c.seed() != need.ki() || c.seedAmount() < need.amount()) return State.SEED_MISSING;
        }
        if (recipe.catalyst().isPresent() && c.catalystLeft() <= 0 && !recipe.catalyst().get().test(c.catalyst())) {
            return State.NO_CATALYST;
        }
        if (c.inputAmount() < recipe.inputAmount()) return State.NOT_ENOUGH_INPUT;
        if (c.output() != null && c.output() != recipe.outputKi()) return State.OUTPUT_OTHER;
        if (c.outputRoom() < recipe.outputAmount()) return State.OUTPUT_FULL;
        if (c.energy() < cost) return State.NO_ENERGY;
        return State.READY;
    }

    /** FE de los {@code step} ticks que siguen a {@code progress}: el total del lote sale exacto a cualquier velocidad. */
    public static int cost(KiRefiningRecipe r, int progress, int step) {
        return (int) ((long) r.energy() * (progress + step) / r.ticks() - (long) r.energy() * progress / r.ticks());
    }

    private final FluidTank seed = new FluidTank(SEED_CAPACITY, s -> isSeedType(KiEnergyType.ofFluid(s.getFluid()))) {
        @Override protected void onContentsChanged() { setChanged(); }
    };
    private final FluidTank output = new FluidTank(ServerConfig.kiRefinerTankCapacity(), KiMachineBlockEntity::isKiFluid) {
        @Override protected void onContentsChanged() { setChanged(); }
    };

    private final MachineHistory history = new MachineHistory(MachineHistory.Mode.PER_SECOND);
    private boolean switchedOff, working, up = true;
    private int progress, maxProgress;
    /**
     * Lotes que le quedan al cristal ya gastado. Se guarda aparte de la receta: con las de serie el catalizador es el
     * mismo en las tres de subir, así que el resto de uno sirve para cualquiera de ellas.
     */
    private int catalystLeft;
    @Nullable private ResourceLocation runningId;

    /** Automatización: solo entra el catalizador (la lente, a mano: una tolva no cambia el tier a mitad). */
    private final IItemHandler automation = new IItemHandler() {
        @Override public int getSlots() { return 1; }
        @Override public @NotNull ItemStack getStackInSlot(int slot) { return items.getStackInSlot(SLOT_CATALYST); }
        @Override public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return isItemValid(slot, stack) ? items.insertItem(SLOT_CATALYST, stack, simulate) : stack;
        }
        @Override public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return level != null && KiRefiningRecipe.isCatalyst(level.getRecipeManager(), stack);
        }
    };

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case KiRefinerMenu.D_SEED -> seed.getFluidAmount();
                case KiRefinerMenu.D_SEED_TYPE -> ordinalOf(typeOf(seed));
                case KiRefinerMenu.D_OUT_LO -> output.getFluidAmount() & 0xFFFF;
                case KiRefinerMenu.D_OUT_HI -> (output.getFluidAmount() >>> 16) & 0xFFFF;
                case KiRefinerMenu.D_OUT_CAP_LO -> output.getCapacity() & 0xFFFF;
                case KiRefinerMenu.D_OUT_CAP_HI -> (output.getCapacity() >>> 16) & 0xFFFF;
                case KiRefinerMenu.D_OUT_TYPE -> ordinalOf(typeOf(output));
                case KiRefinerMenu.D_PROGRESS -> progress;
                case KiRefinerMenu.D_MAX_PROGRESS -> maxProgress;
                case KiRefinerMenu.D_WORKING -> working ? 1 : 0;
                case KiRefinerMenu.D_ON -> switchedOff ? 0 : 1;
                case KiRefinerMenu.D_UP -> up ? 1 : 0;
                case KiRefinerMenu.D_CATALYST_LEFT -> catalystLeft;
                default -> sharedData(i);
            };
        }
        @Override public void set(int i, int v) { }
        @Override public int getCount() { return KiRefinerMenu.DATA_SLOTS; }
    };

    private static int ordinalOf(@Nullable KiEnergyType t) { return t == null ? -1 : t.ordinal(); }

    @Nullable
    private static KiEnergyType typeOf(FluidTank t) { return t.isEmpty() ? null : KiEnergyType.ofFluid(t.getFluid().getFluid()); }

    public KiRefinerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.KI_REFINER.get(), pos, state, LIMITS, SLOTS, KiRefinerBlockEntity::validFor,
                KiRefinerBlockEntity::validFor, KiRefinerBlockEntity::slotLimit);
        setFluidSlots(SlotFlow.INTO_TANK, () -> tank, SlotFlow.BOTH, () -> seed);
    }

    // ── Accesos ──────────────────────────────────────────────────────────────
    public ContainerData containerData() { return data; }
    public FluidTank seedTank() { return seed; }
    public FluidTank outputTank() { return output; }
    @Override public MachineHistory history() { return history; }
    public boolean upMode() { return up; }
    public int progress() { return progress; }
    public int catalystLeft() { return catalystLeft; }

    public void toggle() {
        switchedOff = !switchedOff;
        setChanged();
    }

    /** Subir ↔ Bajar: el lote a medias se pierde (es otra receta). */
    public void toggleMode() {
        up = !up;
        reset();
        setChanged();
    }

    @Nullable
    public KiEnergyType lens() { return NamekLensItem.tierOf(items.getStackInSlot(SLOT_LENS)); }

    // ── Puertos ──────────────────────────────────────────────────────────────
    @Override
    protected PortSpec portSpec() { return PortSpec.REFINER; }

    @Override
    public IFluidHandler fullFluid() { return TankView.of(tank, seed, output); }

    @Override
    public IFluidHandler fluidFor(PortGroup group) {
        return group == PortGroup.SEED ? seed : group == PortGroup.OUTPUT ? output : tank;
    }

    @Override
    public IItemHandler fullItems() { return automation; }

    @Override
    protected void applyExtraTanks(double f) {
        int cap = (int) Math.min(Integer.MAX_VALUE / 2, ServerConfig.kiRefinerTankCapacity() * f);
        if (output.getCapacity() == cap) return;
        output.setCapacity(cap);
        if (output.getFluidAmount() > cap) output.setFluid(output.getFluid().copyWithAmount(cap));
    }

    // ── Tick ─────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state, KiRefinerBlockEntity be) {
        be.tickShared(level, pos);
        be.tickRefine(level);
        be.history.tick();
        BlockState now = be.updateHatch(level, pos, state);
        setLit(level, pos, now, be.working);
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
    }

    /** La escotilla de arriba enseña la siembra: el bloque solo cambia al cambiar de tipo o cruzar los 50 mB. */
    private BlockState updateHatch(Level level, BlockPos pos, BlockState state) {
        KiRefinerBlock.Hatch hatch = seed.getFluidAmount() < SEED_LIT_MB ? KiRefinerBlock.Hatch.EMPTY
                : KiRefinerBlock.Hatch.of(typeOf(seed));
        if (!state.hasProperty(KiRefinerBlock.HATCH) || state.getValue(KiRefinerBlock.HATCH) == hatch) return state;
        BlockState next = state.setValue(KiRefinerBlock.HATCH, hatch);
        level.setBlock(pos, next, 3);
        return next;
    }

    private Contents contents() {
        return new Contents(!switchedOff, lens(), tankType(), tank.getFluidAmount(), typeOf(seed), seed.getFluidAmount(),
                typeOf(output), output.getCapacity() - output.getFluidAmount(), items.getStackInSlot(SLOT_CATALYST),
                catalystLeft, energy.get());
    }

    private void tickRefine(Level level) {
        working = false;
        var rm = level.getRecipeManager();
        KiEnergyType in = tankType();
        RecipeHolder<KiRefiningRecipe> h = KiRefiningRecipe.select(rm, up, in, lens()).orElse(null);
        KiRefiningRecipe r = h == null ? null : h.value();
        if (h != null && !h.id().equals(runningId)) {
            runningId = h.id();
            progress = 0;
        }
        int step = r == null ? 0 : Math.max(0, Math.min(speedStep(), r.ticks() - progress));
        int cost = r == null ? 0 : cost(r, progress, step);
        State s = evaluate(contents(), r, r != null || KiRefiningRecipe.anyFor(rm, up, in), cost);
        maxProgress = r == null ? 0 : r.ticks();
        status = switch (s) {
            case READY, NO_INPUT -> MachineStatus.IDLE;
            case OFF -> MachineStatus.PAUSED;
            case NO_LENS, LENS_TOO_LOW -> MachineStatus.NO_LENS;
            case NO_TARGET -> MachineStatus.BLOCKED;
            case SEED_MISSING, SEED_MISMATCH -> MachineStatus.NO_SEED;
            case NO_CATALYST -> MachineStatus.NO_CATALYST;
            case NOT_ENOUGH_INPUT -> MachineStatus.NO_FLUID;
            case OUTPUT_OTHER, OUTPUT_FULL -> MachineStatus.OUTPUT_FULL;
            case NO_ENERGY -> MachineStatus.NO_ENERGY;
        };
        if (s != State.READY || r == null) return;   // se para conservando el avance
        if (!energy.spend(cost)) { status = MachineStatus.NO_ENERGY; return; }
        working = true;
        status = MachineStatus.WORKING;
        progress += step;
        if (progress >= r.ticks()) {
            telemetry.completed(level.getGameTime());
            finish(r);
        }
        setChanged();
    }

    private void finish(KiRefiningRecipe r) {
        tank.drain(r.inputAmount(), IFluidHandler.FluidAction.EXECUTE);
        if (r.catalyst().isPresent()) {
            if (catalystLeft <= 0) {
                items.extractItem(SLOT_CATALYST, 1, false);
                catalystLeft = r.catalystBatches();
            }
            catalystLeft--;
        }
        int made = output.fill(new FluidStack(r.outputKi().fluid().source().get(), r.outputAmount()),
                IFluidHandler.FluidAction.EXECUTE);
        history.add(0, made);
        progress = 0;
    }

    @Override
    public float telemetryProgress() { return maxProgress > 0 && progress > 0 ? progress / (float) maxProgress : -1f; }

    private void reset() {
        progress = 0;
        maxProgress = 0;
        runningId = null;
    }

    // ── Persistencia ─────────────────────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        if (tag.contains("Seed")) seed.readFromNBT(reg, tag.getCompound("Seed"));
        if (tag.contains("Output")) output.readFromNBT(reg, tag.getCompound("Output"));
        switchedOff = tag.getBoolean("SwitchedOff");
        up = !tag.getBoolean("Down");
        catalystLeft = tag.getInt("CatalystLeft");
        progress = tag.getInt("Progress");
        maxProgress = tag.getInt("MaxProgress");
        runningId = tag.contains("Recipe") ? ResourceLocation.tryParse(tag.getString("Recipe")) : null;
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("Seed", seed.writeToNBT(reg, new CompoundTag()));
        tag.put("Output", output.writeToNBT(reg, new CompoundTag()));
        tag.putBoolean("SwitchedOff", switchedOff);
        tag.putBoolean("Down", !up);
        if (catalystLeft > 0) tag.putInt("CatalystLeft", catalystLeft);
        tag.putInt("Progress", progress);
        tag.putInt("MaxProgress", maxProgress);
        if (runningId != null) tag.putString("Recipe", runningId.toString());
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("screen.zenkai.ki_refiner.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new KiRefinerMenu(id, inv, this);
    }
}
