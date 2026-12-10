package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Menú de la cámara de contención de ki. DOS ZONAS dentro de this.slots:
 *   0..7    ranuras de la máquina: tolerancia, velocidad y almacenamiento (en la tira lateral), batería y los
 *           cuatro cebos. El orden es el de las constantes SLOT_* de KiContainmentChamberBlockEntity (una sola
 *           tolerancia desde el 2026-11-23; el cebo, 0.7.2; cuatro cebos desde el 2026-12-09).
 *   8..43   inventario y hotbar del jugador
 * LAS COORDENADAS DE LAS RANURAS SON PARTE DEL ASSET: cada una tiene su pozo pintado en
 * ki_chamber.png (tools/gen_ki_chamber_screen.py), en (x-1, y-1) y de 18x18.
 *
 * LAS CIFRAS VIAJAN PARTIDAS EN DOS: el paquete de ContainerData de vanilla manda cada valor como
 * un SHORT (16 bits), así que un tanque de 16 000 mB cabría por poco y un búfer de 100 000 FE
 * llegaría al cliente convertido en un número negativo. Cada cifra grande ocupa dos huecos
 * (mitad baja y mitad alta) y {@link #wide} las recompone.
 *
 * Los botones van por clickMenuButton, que es red vanilla del menú y ya valida que el jugador
 * tenga ESTE contenedor abierto: no hace falta packet propio (mismo criterio que ScouterBenchMenu).
 */
public class KiChamberMenu extends AbstractContainerMenu implements com.hmc.zenkai.feature.telemetry.MachineHistory.Viewer {

    // ── Huecos del ContainerData (un solo sitio para los dos lados) ──────────
    public static final int D_TANK_LO = 0, D_TANK_HI = 1;
    public static final int D_CAP_LO = 2, D_CAP_HI = 3;
    /** Ordinal de KiEnergyType del fluido del tanque; -1 = vacío. */
    public static final int D_TANK_TYPE = 4;
    public static final int D_FE_LO = 5, D_FE_HI = 6;
    public static final int D_FE_CAP_LO = 7, D_FE_CAP_HI = 8;
    public static final int D_FLAGS = 9;
    public static final int D_RATE_LO = 10, D_RATE_HI = 11;
    public static final int D_FE_RATE = 12;
    /** Calor de sobrecarga, 0..100. */
    public static final int D_HEAT = 13;
    /** Cupo: columnas ocupadas por las sesiones y columnas totales de la cámara (0.7.2). */
    public static final int D_CUPO = 14, D_CUPO_MAX = 15, D_PLAN_DOOR = 16;
    /** El plano del cupo (CupoView) empieza aquí. */
    public static final int D_PLAN = 17;
    public static final int DATA_SLOTS = D_PLAN + com.hmc.zenkai.feature.chamber.CupoView.SLOTS;

    public static final int F_CHARGING = 1, F_FORCING = 2, F_CONVERT = 4;
    /** Puerta abierta, ajuste Forzar encendido y alguien sujeto dentro. */
    public static final int F_OPEN = 8, F_FORCE_SET = 16, F_OCCUPIED = 32;

    public static final int BTN_DOOR = 0, BTN_FORCE = 1, BTN_CONVERT = 2, BTN_DUMP = 3;
    /** Vista de la pantalla (P6.4): solo para que la cámara la recuerde al reabrir, como la consola de gravedad. */
    public static final int BTN_VIEW_READING = 4, BTN_VIEW_GRAPH = 5;

    public static final int MACHINE_SLOTS = KiContainmentChamberBlockEntity.UPGRADE_SLOTS;
    public static final int INV_FIRST = MACHINE_SLOTS, INV_END = MACHINE_SLOTS + 36;

    // ── Layout (debe coincidir con ki_chamber.png, que hereda la bandeja del generador) ──
    /**
     * Distribución de la tira (2026-12-09): tolerancia, velocidad y almacenamiento van a la tira lateral (260, 52 + 20·i,
     * activas solo con ella abierta); la batería, bajo la barra de FE (18, 120). Los CUATRO cebos (2026-12-09, pedido del
     * usuario: hasta cuatro tipos distintos) en rejilla 2x2 bajo los botones, centrada en ellos (x = 89, igual que el centro
     * entre el tanque y el panel de lectura) y con la fila de abajo a la altura de la batería y del contenedor de fluido
     * (y = 120), para que la fila inferior se lea como una sola.
     */
    private static final int[][] SLOT_POS = {{KiMachineMenu.STRIP_X, KiMachineMenu.STRIP_Y},
            {KiMachineMenu.STRIP_X, KiMachineMenu.STRIP_Y + KiMachineMenu.STRIP_STEP},
            {KiMachineMenu.STRIP_X, KiMachineMenu.STRIP_Y + 2 * KiMachineMenu.STRIP_STEP},
            {KiMachineMenu.BATT_X, KiMachineMenu.BATT_Y},
            {72, 102}, {90, 102}, {72, 120}, {90, 120}};
    /** Cuántas de las primeras ranuras van en la tira. */
    public static final int STRIP_SLOTS = 3;
    /** Cliente: la tira de mejoras está abierta. */
    public boolean stripOpen;
    @Nullable private Slot fluidSlot;
    @Nullable public Slot fluidSlot() { return fluidSlot; }

    public static int slotX(int slot) { return SLOT_POS[slot][0]; }
    public static int slotY(int slot) { return SLOT_POS[slot][1]; }
    private static final int INV_X = 47, INV_Y = 170, HOTBAR_Y = 229;

    private final ContainerData data;
    private final ContainerLevelAccess access;
    private final BlockPos pos;
    @Nullable private final KiContainmentChamberBlockEntity be;
    /** Servidor: manda la gráfica (P6.4) a quien tiene la pantalla abierta. Null en el cliente. */
    @Nullable private final com.hmc.zenkai.feature.telemetry.MachineHistory.Sender historySender;
    /** Cliente: la última gráfica recibida, un array por canal (KiContainmentChamberBlockEntity.HISTORY_*). */
    private int[][] history = new int[2][com.hmc.zenkai.feature.telemetry.MachineHistory.SAMPLES];
    /** Cliente: vista con que se abrió (la guarda la cámara). */
    private boolean graphView;

    /** Cliente: el block entity no se usa; las lecturas llegan por ContainerData. */
    public KiChamberMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, null, new ItemStackHandler(MACHINE_SLOTS), new SimpleContainerData(DATA_SLOTS),
                ContainerLevelAccess.NULL, buf.readBlockPos());
        this.graphView = buf.readBoolean();   // KiContainmentChamberBlockEntity.openMenuFor la escribe tras la posición
    }

    public KiChamberMenu(int id, Inventory inv, KiContainmentChamberBlockEntity be) {
        this(id, inv, be, be.upgradeHandler(), be.containerData(),
                ContainerLevelAccess.create(Objects.requireNonNull(be.getLevel()), be.getBlockPos()),
                be.getBlockPos());
    }

    private KiChamberMenu(int id, Inventory inv, @Nullable KiContainmentChamberBlockEntity be,
                          IItemHandler machine, ContainerData data, ContainerLevelAccess access, BlockPos pos) {
        super(ModMenuTypes.KI_CHAMBER.get(), id);
        this.be = be;
        this.data = data;
        this.access = access;
        this.pos = pos;
        this.historySender = be != null && inv.player instanceof ServerPlayer sp
                ? new com.hmc.zenkai.feature.telemetry.MachineHistory.Sender(be.history(), sp) : null;

        // El filtro y el tope van en el Slot y no solo en el handler: en cliente el handler es
        // uno vacío sin reglas, y sin esto la pantalla dejaría soltar cualquier ítem (el servidor
        // lo rechazaría, pero el jugador vería el ítem parpadear dentro de la ranura).
        for (int i = 0; i < MACHINE_SLOTS; i++) {
            final int slot = i;
            addSlot(new SlotItemHandler(machine, slot, slotX(slot), slotY(slot)) {
                @Override
                public boolean mayPlace(@NotNull ItemStack stack) {
                    return KiContainmentChamberBlockEntity.validFor(slot, stack);
                }

                @Override public boolean isActive() { return slot >= STRIP_SLOTS || stripOpen; }

                @Override
                public int getMaxStackSize() { return KiContainmentChamberBlockEntity.slotLimit(slot); }

                @Override
                public int getMaxStackSize(@NotNull ItemStack stack) {
                    return Math.min(stack.getMaxStackSize(), KiContainmentChamberBlockEntity.slotLimit(slot));
                }
            });
        }

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inv, col, INV_X + col * 18, HOTBAR_Y));
        }
        // Contenedor de fluido bajo el tanque (2026-12-09): la última ranura, a la altura de la batería (simetría).
        fluidSlot = addSlot(new SlotItemHandler(be != null ? be.fluidSlot() : new ItemStackHandler(1), 0,
                KiMachineMenu.FLUID_X, KiMachineMenu.BATT_Y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) { return com.hmc.zenkai.content.blockentity.KiMachineBlockEntity.isKiContainer(stack); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public int getMaxStackSize(@NotNull ItemStack stack) { return 1; }
        });

        addDataSlots(data);
    }

    /** Posición de la mitad inferior de la cámara (la del block entity). */
    public BlockPos pos() { return pos; }

    // ── Lectura para la pantalla ─────────────────────────────────────────────

    /** Recompone una cifra partida en mitad baja y mitad alta. */
    private int wide(int lo, int hi) {
        return ((data.get(hi) & 0xFFFF) << 16) | (data.get(lo) & 0xFFFF);
    }

    public int tankAmount()   { return wide(D_TANK_LO, D_TANK_HI); }
    public int tankCapacity() { return Math.max(1, wide(D_CAP_LO, D_CAP_HI)); }
    public int energy()       { return wide(D_FE_LO, D_FE_HI); }
    public int energyCapacity() { return Math.max(1, wide(D_FE_CAP_LO, D_FE_CAP_HI)); }
    public int mbPerSecond()  { return wide(D_RATE_LO, D_RATE_HI); }
    public int fePerTick()    { return data.get(D_FE_RATE); }

    @Nullable
    public KiEnergyType tankType() { return KiEnergyType.byOrdinal(data.get(D_TANK_TYPE)); }

    public boolean isCharging()   { return (data.get(D_FLAGS) & F_CHARGING) != 0; }
    public boolean isForcing()    { return (data.get(D_FLAGS) & F_FORCING) != 0; }
    public boolean isConverting() { return (data.get(D_FLAGS) & F_CONVERT) != 0; }
    public boolean isOpen()       { return (data.get(D_FLAGS) & F_OPEN) != 0; }
    public boolean isForceSet()   { return (data.get(D_FLAGS) & F_FORCE_SET) != 0; }
    public boolean isOccupied()   { return (data.get(D_FLAGS) & F_OCCUPIED) != 0; }

    /** Calor de sobrecarga, 0..100. */
    public int heat() { return data.get(D_HEAT); }
    public int cupoUsed() { return data.get(D_CUPO); }
    public boolean doorOpenData() { return data.get(D_PLAN_DOOR) != 0; }
    /** Lector del plano del cupo (índices de CupoView). */
    public int cupoData(int k) { return data.get(D_PLAN + k); }
    public int cupoMax() { return Math.max(1, data.get(D_CUPO_MAX)); }

    /** ¿La máquina tolera este tipo? Se lee de la ranura de tolerancia, que ya se sincroniza sola. */
    public boolean tolerates(KiEnergyType type) {
        return KiContainmentChamberBlockEntity.tolerates(
                this.slots.get(KiContainmentChamberBlockEntity.SLOT_TOLERANCE).getItem(), type);
    }

    public float tankFraction()   { return Math.min(1f, tankAmount() / (float) tankCapacity()); }
    public float energyFraction() { return Math.min(1f, energy() / (float) energyCapacity()); }

    public boolean graphView() { return graphView; }

    /** Cliente: un canal de la gráfica (mB/s de Ki o FE/t del conversor) de los últimos MachineHistory.SAMPLES segundos. */
    public int[] history(int channel) { return history[channel]; }

    @Override
    public void acceptHistory(int[][] series) {
        if (series.length >= 2) history = series;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (historySender != null) historySender.broadcast(containerId);
    }

    // ── Red ──────────────────────────────────────────────────────────────────

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (be == null || !(player instanceof ServerPlayer sp)) return false;
        switch (id) {
            case BTN_DOOR -> be.toggleDoor(sp);
            case BTN_FORCE -> be.toggleForce();
            case BTN_CONVERT -> be.toggleConvert();
            case BTN_DUMP -> be.dumpTank();
            case BTN_VIEW_READING -> be.setGraphView(false);
            case BTN_VIEW_GRAPH -> be.setGraphView(true);
            default -> { return false; }
        }
        return true;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
    }

    /**
     * Shift-clic. De la máquina al inventario siempre; del inventario, a la PRIMERA ranura que
     * acepte ese ítem (cada mejora tiene una sola ranura posible, así que no hay ambigüedad).
     * Lo que no es mejora ni batería no se mueve.
     */
    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();

        if (index < MACHINE_SLOTS || slot == fluidSlot) {
            if (!moveItemStackTo(stack, INV_FIRST, INV_END, true)) return ItemStack.EMPTY;
        } else {
            boolean moved = false;
            for (int i = 0; i < MACHINE_SLOTS && !moved; i++) {
                if (KiContainmentChamberBlockEntity.validFor(i, stack)) moved = moveItemStackTo(stack, i, i + 1, false);
            }
            if (!moved && fluidSlot != null && com.hmc.zenkai.content.blockentity.KiMachineBlockEntity.isKiContainer(stack) && !fluidSlot.hasItem()) {
                moved = moveItemStackTo(stack, this.slots.indexOf(fluidSlot), this.slots.indexOf(fluidSlot) + 1, false);
            }
            if (!moved) return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();

        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return original;
    }
}
