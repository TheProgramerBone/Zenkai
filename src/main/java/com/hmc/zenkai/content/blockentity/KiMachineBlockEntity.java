package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiPredicate;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;

/**
 * Base de las máquinas de Ki que CONSUMEN FE y fluido de Ki (2026-11-23; nació al separar la máquina de fabricación y se
 * generalizó para que hacer una máquina nueva sea rellenar huecos). Hoy la usan la Fabricadora, la Estación de imbuido y
 * la Infusora de Ki. Guía paso a paso: docs/tecnologia/maquinas-y-energia.md, «Base común de las máquinas».
 *
 * Lo que da hecho:
 * - Ranuras 0..3 = las cuatro mejoras de la cámara de contención con su mismo significado (tolerancia, velocidad,
 *   almacenamiento, batería que DESCARGA en la máquina); el resto de ranuras las define cada máquina con sus
 *   validFor/slotLimit, sobre un {@link MachineItemHandler} (vuelve al tamaño actual al cargar y suelta lo que no encaja).
 * - Búfer de FE de solo entrada ({@link MachineEnergy}) y tanque de fluido de Ki, ambos ampliados por la mejora de
 *   almacenamiento; las capacidades base las da cada máquina (claves de ServerConfig propias).
 * - Los nueve primeros huecos de ContainerData (FE, tanque y su tipo: {@link #sharedData}) y los tooltips/barras que los
 *   leen en KiMachineMenu/TechPanelScreen.
 * - Persistencia de ranuras, tanque, FE y pestaña recordada; soltar el contenido al romperse; estado LIT del bloque;
 *   salida con apilado ({@link #fitsOutput}/{@link #pushOutput}); paso por tick con las mejoras de velocidad.
 *
 * Lo que queda para cada máquina: sus ranuras, su ContainerData propio a partir de {@link #SHARED_DATA}, el tick de su
 * trabajo (llamando antes a {@link #tickShared}), su menú y su nombre.
 */
public abstract class KiMachineBlockEntity extends BlockEntity implements MenuProvider, LockableMachine,
        com.hmc.zenkai.feature.sideconfig.PortMachine {

    /** Dueño y candado (P6.2): ver MachineLock. */
    protected final MachineLock machineLock = new MachineLock(this::setChanged);

    @Override
    public MachineLock machineLock() { return machineLock; }

    /** Rastreador de avisos de telemetría (P6.3): ver MachineTelemetry. */
    protected final com.hmc.zenkai.feature.telemetry.MachineTelemetry telemetry = new com.hmc.zenkai.feature.telemetry.MachineTelemetry();

    @Override
    public com.hmc.zenkai.feature.telemetry.MachineTelemetry telemetry() { return telemetry; }


    /**
     * Orden de las mejoras (2026-11-24, pedido del usuario: la batería siempre la última): tolerancia, velocidad y
     * almacenamiento (0..2, como la cámara de contención), eficiencia de fluido (3) y batería (4).
     */
    public static final int SLOT_EFFICIENCY = 3, SLOT_BATTERY = 4;
    public static final int UPGRADE_SLOTS = 5;
    /** Cuántas mejoras de eficiencia caben y cuánto recorta cada una del fluido de Ki que gasta la máquina. */
    public static final int MAX_EFFICIENCY = 4;
    public static final double EFFICIENCY_PER_UPGRADE = 0.15;
    /** Avance extra por cada mejora de velocidad (1 = +100 %). */
    public static final double SPEED_PER_UPGRADE = 1.0;
    /** ¿Qué ítem vale en una ranura de mejora de una máquina de Ki? Las cuatro de la cámara más la de eficiencia. */
    public static boolean upgradeValid(int slot, ItemStack stack) {
        if (slot == SLOT_EFFICIENCY) return stack.is(com.hmc.zenkai.registry.ModItems.MACHINE_EFFICIENCY_UPGRADE.get());
        if (slot == SLOT_BATTERY) return isDrainableBattery(stack);
        return KiContainmentChamberBlockEntity.validFor(slot, stack);
    }

    /**
     * ¿Vale como batería de alimentación? CUALQUIER ítem con la capability estándar de energía de ítem que deje sacar FE
     * (la nuestra, las de Mekanism, Thermal, Powah…), no solo la de Zenkai: {@code drainBattery} ya la vacía por esa
     * capability, así que lo único que cerraba la puerta era esta comprobación.
     */
    public static boolean isDrainableBattery(ItemStack stack) {
        if (stack.isEmpty()) return false;
        IEnergyStorage cell = stack.getCapability(Capabilities.EnergyStorage.ITEM);
        return cell != null && cell.canExtract();
    }

    public static int upgradeLimit(int slot) {
        if (slot == SLOT_EFFICIENCY) return MAX_EFFICIENCY;
        return slot == SLOT_BATTERY ? 1 : KiContainmentChamberBlockEntity.slotLimit(slot);
    }

    /**
     * Fluido de Ki que cuesta de verdad una operación de {@code mb} con {@code n} mejoras de eficiencia: cada una quita
     * un 15 % y nunca baja de 1 mB (una operación con coste no se vuelve gratis). Estática para que las pantallas
     * calculen lo mismo que el servidor con la ranura sincronizada.
     */
    public static long discountedMb(long mb, int n) {
        if (mb <= 0 || n <= 0) return mb;
        double f = 1.0 - Math.min(MAX_EFFICIENCY, n) * EFFICIENCY_PER_UPGRADE;
        return Math.max(1L, Math.round(mb * f));
    }

    /** Ranuras de ContainerData que ocupa {@link #sharedData} (los menús empiezan sus datos propios aquí). */
    public static final int SHARED_DATA = 9;

    /** Capacidades base de una máquina (claves de ServerConfig), antes de las mejoras de almacenamiento. */
    public record Limits(IntSupplier feCapacity, IntSupplier maxReceive, IntSupplier tankCapacity) {}

    /** Las de la antigua máquina de fabricación, que heredan sus dos mitades (sin claves nuevas: regla de pocas opciones). */
    public static final Limits WORKSHOP_LIMITS = new Limits(ServerConfig::armorFabricatorFeCapacity,
            ServerConfig::armorFabricatorMaxReceive, ServerConfig::armorFabricatorTankCapacity);

    protected final MachineItemHandler items;
    protected final FluidTank tank;
    protected final MachineEnergy energy;
    private final Limits limits;

    /** Última pestaña abierta (cada menú define sus TAB_*), para reabrir en la misma. */
    protected int lastTab;

    protected KiMachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Limits limits, int slots,
                                   BiPredicate<Integer, ItemStack> valid, BiPredicate<Integer, ItemStack> keep,
                                   IntUnaryOperator limit) {
        this(type, pos, state, limits, slots, valid, keep, limit, KiMachineBlockEntity::isKiFluid);
    }

    /**
     * Con filtro de fluido propio (0.7.2): el tanque de recuperación usa agua o agua curativa en vez de fluido de Ki. Las
     * máquinas de Ki usan el constructor corto ({@link #isKiFluid}); ojo, {@link #tankType} solo sabe leer fluidos de Ki.
     */
    protected KiMachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Limits limits, int slots,
                                   BiPredicate<Integer, ItemStack> valid, BiPredicate<Integer, ItemStack> keep,
                                   IntUnaryOperator limit, java.util.function.Predicate<FluidStack> fluidFilter) {
        super(type, pos, state);
        this.limits = limits;
        this.items = new MachineItemHandler(slots, valid, keep, limit, this::setChanged);
        this.tank = new FluidTank(limits.tankCapacity().getAsInt(), fluidFilter) {
            @Override protected void onContentsChanged() { setChanged(); }
        };
        setFluidSlots(SlotFlow.INTO_TANK, () -> this.tank, null, null);
        // Sin recorte al cargar: la mejora de almacenamiento amplía la capacidad y aún no la ha fijado al leer el NBT.
        this.energy = new MachineEnergy(MachineEnergy.Io.INPUT, limits.feCapacity(), limits.maxReceive(), false,
                this::setChanged);
    }

    /** Filtro del tanque de las máquinas de Ki: solo los cuatro fluidos de Ki. */
    public static boolean isKiFluid(FluidStack s) { return KiEnergyType.ofFluid(s.getFluid()) != null; }

    // ── Puertos (PortMachine) ────────────────────────────────────────────────
    private com.hmc.zenkai.feature.sideconfig.PortConfig portConfig;

    /** Qué puertos tiene esta máquina; las que mueven ítems o no llevan tanque lo sobrescriben. */
    protected com.hmc.zenkai.feature.sideconfig.PortSpec portSpec() {
        return com.hmc.zenkai.feature.sideconfig.PortSpec.FLUID_MACHINE;
    }

    @Override
    public com.hmc.zenkai.feature.sideconfig.PortConfig ownPorts() {
        if (portConfig == null) portConfig = new com.hmc.zenkai.feature.sideconfig.PortConfig(portSpec());
        return portConfig;
    }

    @Override
    public IEnergyStorage fullEnergy() { return energy; }

    @Override
    public IFluidHandler fullFluid() { return tank; }

    /** Gráfica de la pantalla (P6.4); las máquinas que la tengan lo sobrescriben. */
    @Nullable
    public com.hmc.zenkai.feature.telemetry.MachineHistory history() { return null; }

    // ── Accesos ──────────────────────────────────────────────────────────────
    public ItemStackHandler items() { return items; }
    public IFluidHandler fluidHandler() { return tank; }
    public FluidTank tank() { return tank; }
    public IEnergyStorage energyHandler() { return energy; }
    public int energyStored() { return energy.get(); }
    public int lastTab() { return lastTab; }

    public void setLastTab(int tab) {
        if (tab == lastTab) return;
        lastTab = tab;
        setChanged();
    }

    public boolean tolerates(KiEnergyType type) {
        return KiContainmentChamberBlockEntity.tolerates(items.getStackInSlot(KiContainmentChamberBlockEntity.SLOT_TOLERANCE), type);
    }

    @Nullable
    public KiEnergyType tankType() {
        return tank.isEmpty() ? null : KiEnergyType.ofFluid(tank.getFluid().getFluid());
    }

    /** Los nueve números de FE y tanque que viajan por ContainerData, en el orden de {@code KiMachineMenu.D_FE_LO..D_TANK_TYPE}. */
    protected int sharedData(int i) {
        return switch (i) {
            case 0 -> energy.get() & 0xFFFF;
            case 1 -> (energy.get() >>> 16) & 0xFFFF;
            case 2 -> energy.capacity() & 0xFFFF;
            case 3 -> (energy.capacity() >>> 16) & 0xFFFF;
            case 4 -> tank.getFluidAmount() & 0xFFFF;
            case 5 -> (tank.getFluidAmount() >>> 16) & 0xFFFF;
            case 6 -> tank.getCapacity() & 0xFFFF;
            case 7 -> (tank.getCapacity() >>> 16) & 0xFFFF;
            case 8 -> {
                KiEnergyType t = tankType();
                yield t == null ? -1 : t.ordinal();
            }
            default -> 0;
        };
    }

    // ── Ranura de contenedor de fluido (2026-12-09) ──────────────────────────
    // Un cubo (o cualquier contenedor con la capability de fluido de ítem) lleno de fluido de Ki se vacía solo en el tanque,
    // poco a poco; el contenedor vacío se queda en la ranura para que el jugador lo recoja. Ranura APARTE de `items` (no
    // cambia los índices ni el NBT de ninguna máquina): se guarda en la clave «FluidSlot». Solo la usan las máquinas de Ki
    // (el menú de las demás no la añade).

    /** mB por tick que pasa del contenedor al tanque. */
    public static final int FLUID_SLOT_RATE = 500;

    /** ¿Es un contenedor con fluido de Ki dentro? (lo único que vale en la ranura). */
    public static boolean isKiContainer(ItemStack stack) {
        if (stack.isEmpty()) return false;
        IFluidHandlerItem cap = stack.getCapability(Capabilities.FluidHandler.ITEM);
        if (cap == null) return false;
        for (int i = 0; i < cap.getTanks(); i++) if (isKiFluid(cap.getFluidInTank(i))) return true;
        return false;
    }

    /** Qué hace una ranura de contenedor: vaciar en su tanque, llenarse desde él, o lo que toque según lo que metas. */
    public enum SlotFlow { INTO_TANK, FROM_TANK, BOTH }

    /**
     * Una ranura de contenedor atada a un tanque. En las de ambos sentidos, el sentido se decide AL METER el contenedor
     * (lleno = se vacía, vacío = se llena) y no cambia mientras siga dentro: si no, un cubo recién vaciado volvería a
     * llenarse al tick siguiente.
     */
    protected final class ContainerSlot {
        private final SlotFlow flow;
        private final Supplier<FluidTank> target;
        private boolean moving;
        /** 0 = sin decidir, 1 = vaciando, 2 = llenando. */
        private byte way;
        private final ItemStackHandler handler = new ItemStackHandler(1) {
            @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                if (flow == SlotFlow.INTO_TANK) return isKiContainer(stack);
                return isKiOrEmptyContainer(stack) && (flow != SlotFlow.BOTH || fitsTank(stack, target.get()));
            }
            @Override public int getSlotLimit(int slot) { return 1; }
            @Override protected void onContentsChanged(int slot) {
                if (!moving) way = 0;
                setChanged();
            }
        };

        private ContainerSlot(SlotFlow flow, Supplier<FluidTank> target) {
            this.flow = flow;
            this.target = target;
        }

        private void put(ItemStack stack) {
            moving = true;
            handler.setStackInSlot(0, stack);
            moving = false;
        }

        private void tick() {
            ItemStack st = handler.getStackInSlot(0);
            if (st.isEmpty()) return;
            IFluidHandlerItem cap = st.copyWithCount(1).getCapability(Capabilities.FluidHandler.ITEM);
            if (cap == null) return;
            if (flow == SlotFlow.INTO_TANK) way = 1;
            else if (flow == SlotFlow.FROM_TANK) way = 2;
            else if (way == 0) way = (byte) (cap.drain(FLUID_SLOT_RATE_FILL, IFluidHandler.FluidAction.SIMULATE).isEmpty() ? 2 : 1);
            if (way == 1) drain(cap);
            else fill(st);
        }

        private void drain(IFluidHandlerItem cap) {
            FluidTank into = target.get();
            // Un cubo solo suelta los 1000 mB de golpe: se le piden enteros y, si no caben, se prueba con menos.
            FluidStack avail = cap.drain(FLUID_SLOT_RATE_FILL, IFluidHandler.FluidAction.SIMULATE);
            if (avail.isEmpty() || into.fill(avail, IFluidHandler.FluidAction.SIMULATE) < avail.getAmount()) {
                avail = cap.drain(Math.min(FLUID_SLOT_RATE, into.getCapacity() - into.getFluidAmount()),
                        IFluidHandler.FluidAction.SIMULATE);
            }
            if (avail.isEmpty()) return;
            int ok = into.fill(avail, IFluidHandler.FluidAction.SIMULATE);
            if (ok <= 0) return;
            FluidStack got = cap.drain(ok, IFluidHandler.FluidAction.EXECUTE);
            if (got.isEmpty()) return;
            into.fill(got, IFluidHandler.FluidAction.EXECUTE);
            put(cap.getContainer());
        }

        private void fill(ItemStack stack) {
            FluidTank from = target.get();
            if (from.isEmpty()) return;
            var result = FluidUtil.tryFillContainer(stack, from, FLUID_SLOT_RATE_FILL, null, true);
            if (result.isSuccess()) put(result.getResult());
        }

        private void save(CompoundTag tag, HolderLookup.Provider reg, String key) {
            if (handler.getStackInSlot(0).isEmpty()) return;
            CompoundTag t = handler.serializeNBT(reg);
            t.putByte("Way", way);
            tag.put(key, t);
        }

        private void load(CompoundTag tag, HolderLookup.Provider reg, String key) {
            if (!tag.contains(key)) return;
            CompoundTag t = tag.getCompound(key);
            moving = true;
            handler.deserializeNBT(reg, t);
            moving = false;
            way = t.getByte("Way");
        }
    }

    /** mB de una pasada al llenar o vaciar entero un cubo. */
    private static final int FLUID_SLOT_RATE_FILL = 1000;

    private ContainerSlot fluidSlot;
    @Nullable private ContainerSlot fluidSlot2;

    /** Para las máquinas con tanques propios: cambia la ranura de serie y, si la quieren, añade una segunda. */
    protected final void setFluidSlots(SlotFlow flow, Supplier<FluidTank> target,
                                       @Nullable SlotFlow flow2, @Nullable Supplier<FluidTank> target2) {
        fluidSlot = new ContainerSlot(flow, target);
        fluidSlot2 = flow2 == null || target2 == null ? null : new ContainerSlot(flow2, target2);
    }

    public ItemStackHandler fluidSlot() { return fluidSlot.handler; }

    @Nullable public ItemStackHandler fluidSlot2() { return fluidSlot2 == null ? null : fluidSlot2.handler; }

    private static boolean fitsTank(ItemStack stack, FluidTank into) {
        IFluidHandlerItem cap = stack.copyWithCount(1).getCapability(Capabilities.FluidHandler.ITEM);
        for (int i = 0; cap != null && i < cap.getTanks(); i++) {
            FluidStack in = cap.getFluidInTank(i);
            if (!in.isEmpty() && !into.isFluidValid(in)) return false;
        }
        return true;
    }

    /** ¿Contenedor vacío o con Ki? (lo que vale en una ranura que se llena desde un tanque). */
    public static boolean isKiOrEmptyContainer(ItemStack stack) {
        if (stack.isEmpty()) return false;
        IFluidHandlerItem cap = stack.copyWithCount(1).getCapability(Capabilities.FluidHandler.ITEM);
        if (cap == null) return false;
        for (int i = 0; i < cap.getTanks(); i++) {
            FluidStack in = cap.getFluidInTank(i);
            if (!in.isEmpty() && !isKiFluid(in)) return false;
        }
        return true;
    }

    // ── Tick común ───────────────────────────────────────────────────────────

    /** Lo que cada tick hace cualquier máquina antes de su trabajo propio. Servidor. */
    protected void tickShared(Level level, BlockPos pos) {
        items.dropSpill(level, pos);   // lo que no encajó al cargar una máquina con la distribución vieja
        applyUpgradeLimits();
        fluidSlot.tick();
        if (fluidSlot2 != null) fluidSlot2.tick();
        drainBattery();
        com.hmc.zenkai.feature.sideconfig.Ports.serverTick(this);
    }

    /** Enciende o apaga la cara frontal (propiedad LIT, si el bloque la tiene) solo cuando cambia. */
    protected static void setLit(Level level, BlockPos pos, BlockState state, boolean lit) {
        if (state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT) != lit) {
            level.setBlock(pos, state.setValue(BlockStateProperties.LIT, lit), 3);
            // Arranque/fin sonoro (0.7.2): el cliente no se entera de un cambio de blockstate por sí solo.
            if (state.getBlock() instanceof com.hmc.zenkai.content.block.KiMachineBlock<?> b && b.soundKind() != null) {
                b.soundKind().notifyChange(level, pos, lit);
            }
        }
    }

    protected int speedUpgrades() {
        return Math.min(KiContainmentChamberBlockEntity.MAX_SPEED,
                items.getStackInSlot(KiContainmentChamberBlockEntity.SLOT_SPEED).getCount());
    }

    protected int efficiencyUpgrades() {
        return Math.min(MAX_EFFICIENCY, items.getStackInSlot(SLOT_EFFICIENCY).getCount());
    }

    /** Lo que cuesta realmente {@code mb} de fluido con las mejoras de eficiencia puestas. */
    protected long fluidCost(long mb) { return discountedMb(mb, efficiencyUpgrades()); }

    /** Pasos por tick de una carga o un trabajo con las mejoras de velocidad puestas. */
    protected int speedStep() {
        return 1 + (int) Math.round(speedUpgrades() * SPEED_PER_UPGRADE);
    }

    /**
     * Enganche para mejoras PROPIAS de una máquina (pregunta del usuario 2026-11-23: una mejora concreta no obliga a salir de
     * MachineEnergy). Multiplica la capacidad de FE y de tanque encima de la mejora de almacenamiento común; por defecto 1.
     * Para el caudal o el coste, la máquina ajusta su propio trabajo (p. ej. su paso o lo que pasa a energy.spend).
     */
    protected double extraCapacityFactor() { return 1.0; }

    /** Tanques propios que la mejora de almacenamiento también amplía ({@code f} = multiplicador). */
    protected void applyExtraTanks(double f) { }

    private void applyUpgradeLimits() {
        int n = Math.min(KiContainmentChamberBlockEntity.MAX_STORAGE,
                items.getStackInSlot(KiContainmentChamberBlockEntity.SLOT_STORAGE).getCount());
        double f = (1.0 + n * ServerConfig.kiChamberStoragePercent() / 100.0) * extraCapacityFactor();
        int tankCap = (int) Math.min(Integer.MAX_VALUE / 2, limits.tankCapacity().getAsInt() * f);
        if (tank.getCapacity() != tankCap) {
            tank.setCapacity(tankCap);
            if (tank.getFluidAmount() > tankCap) tank.setFluid(new FluidStack(tank.getFluid().getFluid(), tankCap));
        }
        energy.setCapacity((int) Math.min(Integer.MAX_VALUE / 2, limits.feCapacity().getAsInt() * f));
        applyExtraTanks(f);
    }

    private void drainBattery() {
        ItemStack battery = items.getStackInSlot(SLOT_BATTERY);
        if (battery.isEmpty() || energy.isFull()) return;
        IEnergyStorage cell = battery.getCapability(Capabilities.EnergyStorage.ITEM);
        if (cell == null || !cell.canExtract()) return;
        int room = Math.min(energy.space(), limits.maxReceive().getAsInt());
        int got = cell.extractEnergy(room, false);
        if (got > 0) { energy.generate(got); setChanged(); }
    }

    /** Cobra FE y fluido de una operación ya validada. */
    protected void pay(long fe, long mb) {
        energy.drain(fe);
        if (mb > 0) tank.drain((int) mb, IFluidHandler.FluidAction.EXECUTE);
    }

    // ── Salida ───────────────────────────────────────────────────────────────

    /**
     * ¿Cabe {@code result} en la ranura de salida? Vacía, o el mismo ítem con los mismos componentes y sitio (lo apilable
     * se apila; una armadura nunca, por su tope de 1).
     */
    protected boolean fitsOutput(int slot, ItemStack result) {
        ItemStack cur = items.getStackInSlot(slot);
        if (cur.isEmpty()) return true;
        return ItemStack.isSameItemSameComponents(cur, result) && cur.getCount() + result.getCount() <= cur.getMaxStackSize();
    }

    /** Mete {@code out} en la salida (comprobado antes con {@link #fitsOutput}). */
    protected void pushOutput(int slot, ItemStack out) {
        ItemStack cur = items.getStackInSlot(slot);
        if (cur.isEmpty()) items.setStackInSlot(slot, out);
        else { cur.grow(out.getCount()); setChanged(); }
    }

    // ── Persistencia ─────────────────────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        machineLock.load(tag);
        if (tag.contains("Items")) {
            items.deserializeNBT(reg, tag.getCompound("Items"));
        }
        fluidSlot.load(tag, reg, "FluidSlot");
        if (fluidSlot2 != null) fluidSlot2.load(tag, reg, "FluidSlot2");
        if (tag.contains("Tank")) tank.readFromNBT(reg, tag.getCompound("Tank"));
        energy.load(tag);
        lastTab = tag.getInt("LastTab");
        ownPorts().load(tag);
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        machineLock.save(tag);
        tag.put("Items", items.serializeNBT(reg));
        fluidSlot.save(tag, reg, "FluidSlot");
        if (fluidSlot2 != null) fluidSlot2.save(tag, reg, "FluidSlot2");
        tag.put("Tank", tank.writeToNBT(reg, new CompoundTag()));
        energy.save(tag);
        tag.putInt("LastTab", lastTab);
        ownPorts().save(tag);
    }

    public void dropContents(Level level, BlockPos pos) {
        items.dropSpill(level, pos);
        Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), fluidSlot().getStackInSlot(0));
        if (fluidSlot2 != null) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), fluidSlot2.handler.getStackInSlot(0));
        for (int i = 0; i < items.getSlots(); i++) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), items.getStackInSlot(i));
        }
    }

    /** Estado de telemetría que deja el tick de cada máquina (P6.3); IDLE hasta el primer tick. */
    protected MachineStatus status = MachineStatus.IDLE;

    @Override
    public MachineStatus telemetryStatus() { return status; }

    /** Solo para gametests: llena el búfer. */
    public void fillEnergyForTests(int fe) { energy.setForTests(fe); }
}
