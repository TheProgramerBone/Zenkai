package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.compat.CuriosCompat;
import com.hmc.zenkai.content.blockentity.PauseReason;
import com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity;
import com.hmc.zenkai.content.item.ScouterItem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * Menú del banco de mejoras (scouter y Radar del Dragón).
 *
 * CINCO ZONAS, en este orden dentro de this.slots:
 *   0        banco      — el scouter o el radar que se está mejorando o reparando
 *   1        curio      — el hueco "scouter" de Curios (sin Curios: inactivo y oculto)
 *   2        casco      — el hueco de cabeza vanilla
 *   3..5     tintes     — rojo, verde y azul del tinte RGB (huecos 1..3 del banco; solo con el panel del tinte abierto)
 *   6..41    jugador    — inventario y hotbar
 * Los huecos de equipar y los de tinte comparten sitio bajo la etiqueta: el panel del tinte cambia unos por otros con
 * setTintMode (solo cliente: decide qué se pinta y qué recibe el ratón; el servidor no mira isActive).
 *
 * Los dos huecos de equipado están porque el scouter se puede llevar en cualquiera de los dos
 * y el jugador elige: ScouterStacks.equipped ya mira curio primero y casco después. Tenerlos
 * aquí evita cerrar el banco, abrir el inventario, quitarse el scouter y volver.
 *
 * Los botones NO llevan paquete propio: van por clickMenuButton, que es red vanilla del menú
 * y ya trae la validación de "este jugador tiene este menú abierto".
 *   id 0..N-1 = mejora por ordinal de ScouterUpgrade
 *   id 98     = subir de nivel el radar
 *   id 99     = reparar
 *   id 100    = cancelar
 *
 * LAS COORDENADAS DE SLOT SON PARTE DEL ASSET: cada una tiene su pozo pintado en
 * upgrade_bench.png, en (x-1, y-1) y de 18x18. Tocar un número de aquí obliga a cambiar también
 * tools/gen_upgrade_bench_screen.py y regenerar el fondo.
 */
public class UpgradeBenchMenu extends AbstractContainerMenu {

    public static final int BTN_REPAIR = UpgradeBenchBlockEntity.JOB_REPAIR;
    public static final int BTN_CANCEL = 100;

    /** Id del hueco de Curios donde vive el scouter. El mismo que lee ScouterStacks. */
    public static final String CURIOS_SLOT = "scouter";

    /** Índice del casco dentro de Inventory (36..39 son la armadura; 39 es la cabeza). */
    private static final int VANILLA_HELMET_INDEX = 39;

    // ── Layout de slots (debe coincidir con upgrade_bench.png, tools/gen_upgrade_bench_screen.py) ──
    // Rework de P6.3 (2026-11-29, maqueta aprobada): carcasa común de las máquinas. Columna izquierda con el scouter
    // del banco arriba y, bajo la etiqueta «EQUIPAR», los dos huecos de llevarlo puesto; el inventario en la bandeja
    // común (47,170 / 229), igual que el generador, el Triturador o la cámara.
    // Sin Curios no hay hueco de curio: el casco va centrado bajo el scouter (pedido del usuario, 2026-11-29). La decisión
    // sale de si Curios está cargado, igual en los dos lados, para que las posiciones de cliente y servidor coincidan.
    // Pareja centrada en la columna (centro x=71): scouter a la izquierda y batería a la derecha, pozos contiguos de 18 px.
    private static final int BENCH_X = 54, BENCH_Y = 33;
    public static final int BATTERY_X = 72, BATTERY_Y = 33;
    private static final int CURIOS_X = 50, CURIOS_Y = 69;
    private static final int HELMET_X = 76, HELMET_X_ALONE = 63, HELMET_Y = 69;
    public static final int DYE_X0 = 45, DYE_STEP = 18, DYE_Y = 69;
    private static final int INV_X = 47, INV_Y = 170, HOTBAR_Y = 229;

    /** Primer y último+1 índice del inventario del jugador dentro de this.slots. */
    public static final int SLOT_BENCH = 0;
    public static final int SLOT_CURIOS = 1;
    public static final int SLOT_HELMET = 2;
    public static final int SLOT_DYE_FIRST = 3;
    public static final int INV_FIRST = 6;
    public static final int INV_END = 42;
    /** Ranura de batería (0.7.2): la ÚLTIMA del menú, para no desplazar los índices de arriba. */
    public static final int SLOT_BATTERY = INV_END;

    /** Panel del tinte abierto (solo cliente): enseña los huecos de tinte en vez de los de equipar. */
    private boolean tintMode;
    /** ¿Hay hueco de Curios de verdad para este jugador? */
    private boolean curiosLive;

    public void setTintMode(boolean on) { tintMode = on; }
    public boolean tintMode() { return tintMode; }
    public boolean curiosLive() { return curiosLive; }



    private final Container container;
    private final ContainerData data;

    /** Huecos del ContainerData: progreso, duración, trabajo, motivo de pausa, energía,
     *  capacidad. Un único número para los dos lados, para que no se separen otra vez. */
    public static final int DATA_SLOTS = 8;

    /** Cliente: contenedor y datos ficticios; el servidor los rellena por sincronización.
     *  EL TAMAÑO TIENE QUE COINCIDIR con UpgradeBenchBlockEntity.data.getCount(). Si el
     *  servidor manda más valores de los que hay aquí, setData revienta con
     *  IndexOutOfBounds al llegar el paquete y la pantalla se cae al renderizar. */
    public UpgradeBenchMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new SimpleContainer(UpgradeBenchBlockEntity.SLOTS), new SimpleContainerData(DATA_SLOTS));
    }

    public UpgradeBenchMenu(int id, Inventory inv, Container container, ContainerData data) {
        super(ModMenuTypes.UPGRADE_BENCH.get(), id);
        checkContainerSize(container, UpgradeBenchBlockEntity.SLOTS);
        this.container = container;
        this.data = data;

        addSlot(new Slot(container, 0, BENCH_X, BENCH_Y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) {
                return UpgradeBenchBlockEntity.accepts(stack);
            }
            @Override public int getMaxStackSize() { return 1; }
        });

        addCuriosSlot(inv);

        // Casco vanilla. Un scouter ROTO también entra: la grieta se lleva puesta, y poder
        // verla desde el banco es justo el motivo de tener este hueco aquí.
        Slot helmet = new Slot(inv, VANILLA_HELMET_INDEX, CuriosCompat.isLoaded() ? HELMET_X : HELMET_X_ALONE, HELMET_Y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) {
                return stack.getItem() instanceof ScouterItem;
            }
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean isActive() { return !tintMode; }
        };
        // El yelmo gris de vanilla, el mismo sprite que el inventario del jugador. Vanilla lo
        // dibuja solo con el hueco vacío, que es justo lo que hace falta: un icono horneado
        // en el fondo asomaría por detrás del scouter puesto.
        helmet.setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_HELMET);
        addSlot(helmet);

        // Tintes rojo, verde y azul del tinte RGB: solo con el panel del tinte abierto.
        for (int c = 0; c < 3; c++) {
            final int slot = UpgradeBenchBlockEntity.SLOT_DYE_RED + c;
            addSlot(new Slot(container, slot, DYE_X0 + c * DYE_STEP, DYE_Y) {
                @Override public boolean mayPlace(@NotNull ItemStack stack) { return UpgradeBenchBlockEntity.dyeFits(slot, stack); }
                @Override public boolean isActive() { return tintMode; }
            });
        }
        addPlayerInventory(inv);
        addSlot(new Slot(container, UpgradeBenchBlockEntity.SLOT_BATTERY, BATTERY_X, BATTERY_Y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) {
                return com.hmc.zenkai.content.blockentity.KiMachineBlockEntity.isDrainableBattery(stack);
            }
            @Override public int getMaxStackSize() { return 1; }
        });
        addDataSlots(data);
    }

    /**
     * Hueco de Curios. SIEMPRE se añade un slot, aunque no haya handler: el número de slots
     * tiene que ser idéntico en cliente y servidor o los índices del resto se
     * desplazan y el menú se desincroniza. Si no hay handler, el slot queda muerto
     * (mayPlace false) sobre un contenedor de usar y tirar.
     *
     * ICurioStacksHandler.getStacks() devuelve un IItemHandlerModifiable.
     */
    private void addCuriosSlot(Inventory inv) {
        Optional<IItemHandlerModifiable> found = CuriosCompat.handler(inv.player, CURIOS_SLOT);
        IItemHandlerModifiable handler = found.orElseGet(() -> new ItemStackHandler(1));
        final boolean live = found.isPresent();
        curiosLive = live;

        addSlot(new SlotItemHandler(handler, 0, CURIOS_X, CURIOS_Y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) {
                return live && stack.getItem() instanceof ScouterItem;
            }
            @Override public int getMaxStackSize() { return 1; }
            // Sin Curios (o sin su hueco de scouter) no se pinta ni recibe el ratón: el slot sigue existiendo para que los
            // índices de cliente y servidor cuadren.
            @Override public boolean isActive() { return live && !tintMode; }
        });
    }

    private void addPlayerInventory(Inventory inv) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inv, col, INV_X + col * 18, HOTBAR_Y));
        }
    }

    public ItemStack scouter()  { return container.getItem(0); }
    /** El contenedor del banco (scouter y tintes): de aquí cobra el tinte. En cliente, el espejo sincronizado. */
    public Container benchContainer() { return container; }
    /** Gasto de FE fuera del ciclo de trabajo. Solo servidor: en cliente el contenedor es
     *  ficticio y devuelve false, que es justo lo que debe pasar. */
    public boolean spendEnergy(int amount) {
        return container instanceof UpgradeBenchBlockEntity be && be.spendEnergyNow(amount);
    }

    /** El scouter cambió sin pasar por un slot (lo tiñó el paquete de tinte). Hay que avisar
     *  o el modelo de la mesa se queda con el color anterior. */
    public void setScouterChanged() {
        container.setChanged();
        broadcastChanges();
    }
    public int progress()       { return data.get(0); }
    public int duration()       { return Math.max(1, data.get(1)); }
    public int job()            { return data.get(2); }
    public int energy()         { return wide(4, 6); }
    public int energyCapacity() { return Math.max(1, wide(5, 7)); }

    /**
     * Recompone una cifra que viaja partida en dos huecos (mitad baja y mitad alta).
     * El paquete de ContainerData de vanilla manda cada valor como un SHORT (16 bits). En un
     * mundo de un jugador no se nota, porque la conexión local pasa el objeto sin serializarlo,
     * pero en un servidor dedicado 100 000 FE llegaban al cliente como un número negativo y la
     * barra se quedaba vacía con el búfer lleno (arreglado el 2026-11-16).
     */
    private int wide(int lo, int hi) {
        return ((data.get(hi) & 0xFFFF) << 16) | (data.get(lo) & 0xFFFF);
    }

    public PauseReason pauseReason() { return PauseReason.byId(data.get(3)); }
    public boolean isPaused()        { return pauseReason().isPaused(); }
    public boolean isWorking()       { return job() != UpgradeBenchBlockEntity.JOB_NONE; }

    /** 0..1 para la barra de progreso. */
    public float progressFraction() {
        return isWorking() ? Math.min(1f, progress() / (float) duration()) : 0f;
    }

    /** 0..1 para la barra de energía. */
    public float energyFraction() {
        return Math.min(1f, energy() / (float) energyCapacity());
    }

    /** Segundos que faltan, redondeando hacia arriba. 0 si no hay trabajo. */
    public int secondsLeft() {
        if (!isWorking()) return 0;
        int ticks = Math.max(0, duration() - progress());
        return (ticks + 19) / 20;
    }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (!(player instanceof ServerPlayer sp)) return false;
        if (!(container instanceof UpgradeBenchBlockEntity be)) return false;

        if (id == BTN_CANCEL) {
            be.cancelJob();
            return true;
        }
        return be.startJob(sp, id);
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack raw = slot.getItem();
        ItemStack copy = raw.copy();

        if (index == SLOT_BATTERY) {
            if (!moveItemStackTo(raw, INV_FIRST, INV_END, true)) return ItemStack.EMPTY;
        } else if (index < INV_FIRST) {
            // Banco, curio o casco -> jugador.
            if (!moveItemStackTo(raw, INV_FIRST, INV_END, true)) return ItemStack.EMPTY;
        } else if (raw.getItem() instanceof ScouterItem) {
            // Del inventario: primero al banco, y si está ocupado a los huecos de equipado.
            // El orden importa — quien abre el banco viene a mejorar, no a vestirse.
            if (!moveItemStackTo(raw, 0, SLOT_DYE_FIRST, false)) return ItemStack.EMPTY;
        } else if (UpgradeBenchBlockEntity.isRadar(raw)) {
            if (!moveItemStackTo(raw, SLOT_BENCH, SLOT_BENCH + 1, false)) return ItemStack.EMPTY;
        } else if (isDye(raw)) {
            // Un tinte rojo, verde o azul va a su hueco (mayPlace filtra cuál).
            if (!moveItemStackTo(raw, SLOT_DYE_FIRST, INV_FIRST, false)) return ItemStack.EMPTY;
        } else if (com.hmc.zenkai.content.blockentity.KiMachineBlockEntity.isDrainableBattery(raw)) {
            if (!moveItemStackTo(raw, SLOT_BATTERY, SLOT_BATTERY + 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY; // los materiales se quedan en el inventario, no se meten
        }

        if (raw.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    private static boolean isDye(ItemStack s) {
        for (int i = UpgradeBenchBlockEntity.SLOT_DYE_RED; i <= UpgradeBenchBlockEntity.SLOT_DYE_BLUE; i++) {
            if (UpgradeBenchBlockEntity.dyeFits(i, s)) return true;
        }
        return false;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return container.stillValid(player);
    }

    /** Libera la reserva de uso al cerrar la GUI (ver UpgradeBenchBlockEntity.viewer/closedBy)
     *  — sin esto la mesa se quedaba "ocupada" para cualquier otro jugador mientras un trabajo
     *  en curso seguía su camino en segundo plano, aunque nadie tuviera el menú abierto de
     *  verdad. El trabajo en sí no se ve afectado: sigue corriendo solo. */
    @Override
    public void removed(@NotNull Player player) {
        super.removed(player);
        if (container instanceof UpgradeBenchBlockEntity be) be.closedBy(player);
    }
}