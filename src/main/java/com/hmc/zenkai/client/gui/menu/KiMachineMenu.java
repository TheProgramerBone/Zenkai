package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiPredicate;
import java.util.function.IntUnaryOperator;

/**
 * Base de los menús de los talleres de armadura (Fabricadora y Estación de imbuido, separadas el 2026-11-23): las cuatro
 * ranuras de mejora en la columna derecha, el inventario del jugador, la lectura de FE y tanque (los nueve primeros
 * huecos de ContainerData, {@link KiMachineBlockEntity#sharedData}) y el shift-clic. Cada menú pone sus ranuras propias
 * y decide a dónde va un shift-clic del inventario ({@link #moveIntoMachine}).
 *
 * Las ranuras de una pestaña oculta se desactivan con Slot.isActive: ni se dibujan ni se pueden tocar. La pestaña vive en
 * el menú y se cambia en los DOS lados (el cliente la pone al pulsar, el servidor al recibir el botón vanilla).
 */
public abstract class KiMachineMenu extends AbstractContainerMenu
        implements com.hmc.zenkai.feature.telemetry.MachineHistory.Viewer {

    @Nullable private com.hmc.zenkai.feature.telemetry.MachineHistory.Sender historySender;
    private int[] history = new int[com.hmc.zenkai.feature.telemetry.MachineHistory.SAMPLES];

    /** Las máquinas con gráfica lo llaman al final de su constructor (en el cliente no hace nada). */
    protected void trackHistory(Player player) {
        if (!(player instanceof net.minecraft.server.level.ServerPlayer sp)) return;
        access.execute((l, p) -> {
            if (l.getBlockEntity(p) instanceof KiMachineBlockEntity be && be.history() != null) {
                historySender = new com.hmc.zenkai.feature.telemetry.MachineHistory.Sender(be.history(), sp);
            }
        });
    }

    /** Cliente: la serie de la gráfica (mB producidos por segundo). */
    public int[] history() { return history; }

    @Override
    public void acceptHistory(int[][] series) {
        if (series.length > 0) history = series[0];
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (historySender != null) historySender.broadcast(containerId);
    }

    public static final int D_FE_LO = 0, D_FE_HI = 1, D_FE_CAP_LO = 2, D_FE_CAP_HI = 3;
    public static final int D_TANK_LO = 4, D_TANK_HI = 5, D_CAP_LO = 6, D_CAP_HI = 7, D_TANK_TYPE = 8;

    // ── Layout común (== tools/gen_armor_fabricator_screen.py) ───────────────
    public static final int STEP = 18;   // paso de una rejilla de ranuras (la columna de mejoras UPG_X/UPG_Y se fue a la tira lateral)
    private static final int INV_X = 47, INV_Y = 170, HOTBAR_Y = 229;

    protected final ContainerData data;
    protected final ContainerLevelAccess access;
    private final BlockPos pos;
    private final int machineSlots;
    private final BiPredicate<Integer, ItemStack> valid;
    private final IntUnaryOperator limit;
    protected int tab;

    protected KiMachineMenu(@Nullable MenuType<?> type, int id, ContainerData data, ContainerLevelAccess access, BlockPos pos,
                             int machineSlots, BiPredicate<Integer, ItemStack> valid, IntUnaryOperator limit) {
        super(type, id);
        this.data = data;
        this.access = access;
        this.pos = pos;
        this.machineSlots = machineSlots;
        this.valid = valid;
        this.limit = limit;
    }

    /**
     * Las cinco de la base con la distribución de la «tira» (2026-12-09): la batería vive en el panel, bajo la barra de FE, y las
     * cuatro mejoras en la tira lateral (TechPanelScreen.SideTab), que las activa al terminar de abrirse. Las coordenadas de la
     * tira son parte del diseño: cabeza en y=22 de 26, cuerpo desde y=48, margen de 4 → primera ranura en (260, 52), paso 20.
     */
    protected void addUpgradeSlots(IItemHandler machine) {
        stripLayout = true;
        for (int i = 0; i < KiMachineBlockEntity.UPGRADE_SLOTS; i++) {
            if (i == KiMachineBlockEntity.SLOT_BATTERY) { addMachineSlot(machine, i, BATT_X, BATT_Y, -1); continue; }
            Slot s = addStripSlot(machine, i, STRIP_X, STRIP_Y + i * STRIP_STEP);
            stripSlots.add(s);
        }
    }

    /**
     * Ranura del contenedor de fluido (2026-12-09), bajo el tanque de Ki: a la MISMA altura que la batería bajo la barra de
     * FE (y=120), así las dos filas de debajo quedan simétricas. Se añade la ÚLTIMA (tras el inventario), como la batería de
     * la consola de gravedad, para no mover ningún índice de las ranuras de la máquina. Las máquinas de Ki la piden con
     * {@link #addFluidSlot()} después de {@link #addPlayerInventory}.
     */
    public static final int FLUID_X = 42;
    @Nullable private Slot fluidSlot;

    @Nullable public Slot fluidSlot() { return fluidSlot; }

    @Nullable private Slot fluidSlot2;

    @Nullable public Slot fluidSlot2() { return fluidSlot2; }

    public boolean isFluidSlot(Slot s) { return s != null && (s == fluidSlot || s == fluidSlot2); }

    /**
     * Ranuras de contenedor de las máquinas con varios tanques, en la columna {@code x} y {@code x2} (-1 = no hay
     * segunda). Lo que admite cada una lo decide el handler del block entity.
     */
    protected void addFluidSlots(int x, int x2) {
        fluidSlot = addContainerSlot(x, false);
        if (x2 >= 0) fluidSlot2 = addContainerSlot(x2, true);
    }

    private Slot addContainerSlot(int x, boolean second) {
        IItemHandler h = access.evaluate((l, p) -> l.getBlockEntity(p) instanceof KiMachineBlockEntity m
                        ? (IItemHandler) (second ? m.fluidSlot2() : m.fluidSlot()) : null)
                .orElseGet(() -> new net.neoforged.neoforge.items.ItemStackHandler(1));
        return addSlot(new SlotItemHandler(h, 0, x, BATT_Y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) { return containerFits(second, stack); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public int getMaxStackSize(@NotNull ItemStack stack) { return 1; }
        });
    }

    /** ¿Ese contenedor vale en la ranura? El cliente no tiene el handler real: cada menú lo repite aquí. */
    protected boolean containerFits(boolean second, ItemStack stack) { return KiMachineBlockEntity.isKiContainer(stack); }

    protected void addFluidSlot() { addFluidSlot(-1); }

    /** Lo mismo, existiendo solo en la pestaña {@code onTab} (la torreta: en su página del Módulo ahí va el botín). */
    protected void addFluidSlot(int onTab) {
        IItemHandler h = access.evaluate((l, p) -> l.getBlockEntity(p) instanceof KiMachineBlockEntity m ? (IItemHandler) m.fluidSlot() : null)
                .orElseGet(() -> new net.neoforged.neoforge.items.ItemStackHandler(1));
        fluidSlot = addSlot(new SlotItemHandler(h, 0, FLUID_X, BATT_Y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) { return KiMachineBlockEntity.isKiContainer(stack); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public int getMaxStackSize(@NotNull ItemStack stack) { return 1; }
            @Override public boolean isActive() { return onTab < 0 || onTab == tab; }
        });
    }

    public static final int STRIP_X = 260, STRIP_Y = 52, STRIP_STEP = 20, BATT_X = 18, BATT_Y = 120;
    /** Alto de las barras cuando bajo ellas hay una ranura (la batería): 84 en vez de 104. */
    public static final int BAR_H_STRIP = 84;
    private boolean stripLayout;
    private final java.util.Set<Slot> stripSlots = new java.util.HashSet<>();
    /** Cliente: la tira de mejoras está abierta (sus ranuras se dibujan y se pueden tocar). */
    public boolean stripOpen;

    /** ¿Usa la distribución con la batería en el panel y las mejoras en la tira? */
    public boolean hasStrip() { return stripLayout; }

    /** Cuántas ranuras lleva la tira (4 en las máquinas de la base, menos en las que usan solo algunas mejoras). */
    public int stripCount() { return stripSlots.size(); }

    private Slot addStripSlot(IItemHandler machine, int slot, int x, int y) {
        return addSlot(new SlotItemHandler(machine, slot, x, y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) { return valid.test(slot, stack); }
            @Override public int getMaxStackSize() { return limit.applyAsInt(slot); }
            @Override public int getMaxStackSize(@NotNull ItemStack stack) {
                return Math.min(stack.getMaxStackSize(), limit.applyAsInt(slot));
            }
            @Override public boolean isActive() { return stripOpen; }
        });
    }

    /**
     * Solo algunas mejoras (0.7.2: el tanque de recuperación no usa ki, así que ni tolerancia ni eficiencia de fluido). Las
     * ranuras del HANDLER siguen siendo las cinco de la base (índices 0..4, el NBT no cambia); en el menú se añaden solo
     * las pedidas, de arriba abajo y en el orden dado. Las demás del handler quedan sin ranura (nada entra en ellas).
     * {@link #upgradeSlotCount} dice cuántas hay al principio de this.slots, y el shift-clic y los tooltips leen el índice
     * del handler de cada ranura, no su posición en el menú.
     */
    protected void addUpgradeSlots(IItemHandler machine, int... handlerSlots) {
        addUpgradeSlotsBatteryOn(machine, -1, handlerSlots);
    }

    /**
     * Tira con la batería solo en la pestaña {@code batteryTab} (torreta y barrera, 2026-12-09: su segunda página no tiene la
     * barra de FE debajo de la que va la batería). Las de la tira valen en cualquier página: la tira está fuera del panel.
     */
    protected void addUpgradeSlotsBatteryOn(IItemHandler machine, int batteryTab, int... handlerSlots) {
        // Distribución de la tira (2026-12-09): la batería al panel y las demás a la tira, de arriba abajo y en el orden dado.
        int n = 0;
        for (int h : handlerSlots) {
            if (h == KiMachineBlockEntity.SLOT_BATTERY) { addMachineSlot(machine, h, BATT_X, BATT_Y, batteryTab); continue; }
            stripSlots.add(addStripSlot(machine, h, STRIP_X, STRIP_Y + n++ * STRIP_STEP));
        }
        stripLayout = n > 0;
        upgradeSlots = handlerSlots.length;
    }

    /** Cuántas ranuras de mejora abren this.slots (5 con {@link #addUpgradeSlots(IItemHandler)}). */
    public int upgradeSlotCount() { return upgradeSlots; }

    private int upgradeSlots = KiMachineBlockEntity.UPGRADE_SLOTS;

    /** Ranura de máquina; {@code onTab} = -1 siempre visible, o la pestaña en la que existe. */
    protected void addMachineSlot(IItemHandler machine, int slot, int x, int y, int onTab) {
        addSlot(new SlotItemHandler(machine, slot, x, y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) { return valid.test(slot, stack); }
            @Override public int getMaxStackSize() { return limit.applyAsInt(slot); }
            @Override public int getMaxStackSize(@NotNull ItemStack stack) {
                return Math.min(stack.getMaxStackSize(), limit.applyAsInt(slot));
            }
            @Override public boolean isActive() { return onTab < 0 || onTab == tab; }
        });
    }

    protected void addPlayerInventory(Inventory inv) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, INV_X + col * 18, HOTBAR_Y));
    }

    public BlockPos pos() { return pos; }
    public int tab() { return tab; }

    // ── Lectura ──────────────────────────────────────────────────────────────
    protected int wide(int lo, int hi) { return ((data.get(hi) & 0xFFFF) << 16) | (data.get(lo) & 0xFFFF); }

    public int energy() { return wide(D_FE_LO, D_FE_HI); }
    public int energyCapacity() { return Math.max(1, wide(D_FE_CAP_LO, D_FE_CAP_HI)); }
    public int tankAmount() { return wide(D_TANK_LO, D_TANK_HI); }
    public int tankCapacity() { return Math.max(1, wide(D_CAP_LO, D_CAP_HI)); }
    @Nullable public KiEnergyType tankType() { return KiEnergyType.byOrdinal(data.get(D_TANK_TYPE)); }
    public float energyFraction() { return Math.min(1f, energy() / (float) energyCapacity()); }
    public float tankFraction() { return Math.min(1f, tankAmount() / (float) tankCapacity()); }

    public boolean tolerates(KiEnergyType type) {
        return KiContainmentChamberBlockEntity.tolerates(this.slots.get(KiContainmentChamberBlockEntity.SLOT_TOLERANCE).getItem(), type);
    }

    /** Fluido de Ki que cuesta de verdad {@code mb} con las mejoras de eficiencia puestas (misma cuenta que el servidor). */
    public long fluidCost(long mb) {
        return KiMachineBlockEntity.discountedMb(mb, machineStack(KiMachineBlockEntity.SLOT_EFFICIENCY).getCount());
    }

    public ItemStack machineStack(int slot) { return this.slots.get(slot).getItem(); }

    /** Shift-clic de un stack del inventario hacia las ranuras propias de la máquina (sin las mejoras). */
    protected abstract boolean moveIntoMachine(ItemStack stack);

    /** Shift-clic. De la máquina al inventario siempre. Del inventario: mejoras a su ranura y el resto, lo que diga el menú. */
    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int invFirst = machineSlots, invEnd = machineSlots + 36;

        if (index < machineSlots || isFluidSlot(slot)) {
            if (!moveItemStackTo(stack, invFirst, invEnd, true)) return ItemStack.EMPTY;
        } else {
            boolean moved = false;
            for (int i = 0; i < upgradeSlots && !moved; i++) {
                if ((this.slots.get(i).isActive() || stripSlots.contains(this.slots.get(i))) && valid.test(this.slots.get(i).getSlotIndex(), stack)) moved = moveItemStackTo(stack, i, i + 1, false);
            }
            for (Slot fs : new Slot[]{fluidSlot, fluidSlot2}) {
                if (moved || fs == null || !fs.isActive() || fs.hasItem() || !fs.mayPlace(stack)) continue;
                moved = moveItemStackTo(stack, this.slots.indexOf(fs), this.slots.indexOf(fs) + 1, false);
            }
            if (!moved) moved = moveIntoMachine(stack);
            if (!moved) return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return original;
    }
}
