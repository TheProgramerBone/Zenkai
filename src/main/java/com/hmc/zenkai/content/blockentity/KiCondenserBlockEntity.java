package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.KiCondenserMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.kicondenser.CondenserMath;
import com.hmc.zenkai.feature.sideconfig.PortGroup;
import com.hmc.zenkai.feature.sideconfig.PortSpec;
import com.hmc.zenkai.feature.sideconfig.TankView;
import com.hmc.zenkai.feature.telemetry.MachineHistory;
import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Condensador de Ki (0.7.2 §3.8): la fuente RENOVABLE de Ki Normal. Gasta FE y llena su tanque despacio, sin parar; la
 * lente y el entorno solo cambian la velocidad. En biomas ricos deja además trazas de Super en un tanque aparte. Divino y
 * Legendario no salen NUNCA de aquí: así el primero de cada uno viene siempre de un jugador transformado, que es lo que
 * exige la siembra del refinador.
 *
 * Tanque principal = Ki Normal (la base común); {@link #trace} = Super. Cuentas en {@link CondenserMath}.
 */
public class KiCondenserBlockEntity extends KiMachineBlockEntity {

    public static final int SLOT_LENS = UPGRADE_SLOTS;
    public static final int SLOTS = UPGRADE_SLOTS + 1;
    /** Mejoras que admite: ni tolerancia ni eficiencia de fluido (no consume fluido). */
    public static final int[] UPGRADES = {KiContainmentChamberBlockEntity.SLOT_SPEED,
            KiContainmentChamberBlockEntity.SLOT_STORAGE, SLOT_BATTERY};
    public static final int TRACE_CAPACITY = 1_000;
    /** Cada cuánto se vuelve a mirar el bioma y la hora. */
    private static final int ENVIRONMENT_EVERY = 20;

    private static final Limits LIMITS = new Limits(ServerConfig::kiCondenserFeCapacity,
            ServerConfig::kiCondenserMaxReceive, ServerConfig::kiCondenserTankCapacity);

    public static boolean validFor(int slot, ItemStack stack) {
        if (slot == SLOT_LENS) return stack.getItem() instanceof NamekLensItem;
        for (int u : UPGRADES) if (u == slot) return upgradeValid(slot, stack);
        return false;
    }

    public static int slotLimit(int slot) { return slot == SLOT_LENS ? 1 : upgradeLimit(slot); }

    private final FluidTank trace = new FluidTank(TRACE_CAPACITY, s -> KiEnergyType.ofFluid(s.getFluid()) == KiEnergyType.SUPER) {
        @Override protected void onContentsChanged() { setChanged(); }
    };

    private final MachineHistory history = new MachineHistory(MachineHistory.Mode.PER_SECOND);

    private boolean switchedOff, working, night;
    private CondenserMath.Environment environment = CondenserMath.Environment.NORMAL;
    private int environmentTimer;
    private long microAcc;
    private int traceAcc;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case KiCondenserMenu.D_TRACE -> trace.getFluidAmount();
                case KiCondenserMenu.D_ENVIRONMENT -> environment.ordinal();
                case KiCondenserMenu.D_NIGHT -> night ? 1 : 0;
                case KiCondenserMenu.D_ON -> switchedOff ? 0 : 1;
                case KiCondenserMenu.D_WORKING -> working ? 1 : 0;
                case KiCondenserMenu.D_RATE_LO -> rateCenti() & 0xFFFF;
                case KiCondenserMenu.D_RATE_HI -> (rateCenti() >>> 16) & 0xFFFF;
                default -> sharedData(i);
            };
        }
        @Override public void set(int i, int v) { }
        @Override public int getCount() { return KiCondenserMenu.DATA_SLOTS; }
    };

    public KiCondenserBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.KI_CONDENSER.get(), pos, state, LIMITS, SLOTS, KiCondenserBlockEntity::validFor,
                KiCondenserBlockEntity::validFor, KiCondenserBlockEntity::slotLimit,
                s -> KiEnergyType.ofFluid(s.getFluid()) == KiEnergyType.BASE);
        setFluidSlots(SlotFlow.FROM_TANK, () -> tank, SlotFlow.FROM_TANK, () -> trace);
    }

    // ── Accesos ──────────────────────────────────────────────────────────────
    public ContainerData containerData() { return data; }
    public FluidTank trace() { return trace; }
    public MachineHistory history() { return history; }
    public boolean switchedOff() { return switchedOff; }
    public CondenserMath.Environment environment() { return environment; }

    public void toggle() {
        switchedOff = !switchedOff;
        setChanged();
    }

    @Nullable
    public KiEnergyType lens() { return NamekLensItem.tierOf(items.getStackInSlot(SLOT_LENS)); }

    /** Producción actual en centésimas de mB/s (lo que se enseña, con las mejoras y el entorno). */
    private int rateCenti() {
        long micro = CondenserMath.microMbPerTick(ServerConfig.kiCondenserMbPerSecond(), lens(), environment, night, speedStep());
        return (int) Math.min(Integer.MAX_VALUE, micro * 20 / (CondenserMath.MICRO / 100));
    }

    // ── Puertos ──────────────────────────────────────────────────────────────
    @Override
    protected PortSpec portSpec() { return PortSpec.CONDENSER; }

    @Override
    public IFluidHandler fullFluid() { return TankView.of(tank, trace); }

    @Override
    public IFluidHandler fluidFor(PortGroup group) { return group == PortGroup.TRACE ? trace : tank; }

    // ── Tick ─────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state, KiCondenserBlockEntity be) {
        be.tickShared(level, pos);
        be.tickCondense(level, pos);
        be.history.tick();
        setLit(level, pos, state, be.working);
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
    }

    /** Relee bioma y hora (el tick, cada {@link #ENVIRONMENT_EVERY}; los gametests, a mano). */
    public void refreshEnvironment(Level level, BlockPos pos) {
        environment = CondenserMath.environment(level.getBiome(pos));
        night = CondenserMath.isNight(level);
    }

    private void tickCondense(Level level, BlockPos pos) {
        working = false;
        if (environmentTimer-- <= 0) {
            environmentTimer = ENVIRONMENT_EVERY;
            refreshEnvironment(level, pos);
        }
        if (switchedOff) { status = MachineStatus.PAUSED; return; }
        int room = tank.getCapacity() - tank.getFluidAmount();
        if (room <= 0) { status = MachineStatus.OUTPUT_FULL; return; }
        if (!energy.spend(ServerConfig.kiCondenserFePerTick() * speedStep())) { status = MachineStatus.NO_ENERGY; return; }
        working = true;
        status = MachineStatus.WORKING;
        microAcc += CondenserMath.microMbPerTick(ServerConfig.kiCondenserMbPerSecond(), lens(), environment, night, speedStep());
        int mb = (int) Math.min(room, microAcc / CondenserMath.MICRO);
        microAcc %= CondenserMath.MICRO;
        if (mb > 0) produce(mb);
        setChanged();
    }

    private void produce(int mb) {
        int made = tank.fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), mb), IFluidHandler.FluidAction.EXECUTE);
        history.add(0, made);
        if (!environment.traces()) return;
        CondenserMath.Traces t = CondenserMath.traces(traceAcc, made, trace.getCapacity() - trace.getFluidAmount());
        traceAcc = t.acc();
        if (t.superMb() > 0) {
            trace.fill(new FluidStack(KiEnergyType.SUPER.fluid().source().get(), t.superMb()), IFluidHandler.FluidAction.EXECUTE);
        }
    }

    // ── Persistencia ─────────────────────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        if (tag.contains("Trace")) trace.readFromNBT(reg, tag.getCompound("Trace"));
        switchedOff = tag.getBoolean("SwitchedOff");
        microAcc = tag.getLong("Acc");
        traceAcc = tag.getInt("TraceAcc");
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("Trace", trace.writeToNBT(reg, new CompoundTag()));
        tag.putBoolean("SwitchedOff", switchedOff);
        tag.putLong("Acc", microAcc);
        tag.putInt("TraceAcc", traceAcc);
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("screen.zenkai.ki_condenser.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new KiCondenserMenu(id, inv, this);
    }
}
