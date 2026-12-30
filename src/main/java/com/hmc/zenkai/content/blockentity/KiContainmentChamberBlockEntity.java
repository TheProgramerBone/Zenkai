package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.KiChamberMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.KiContainmentChamberBlock;
import com.hmc.zenkai.feature.kichamber.KiChamberSessions;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * Cámara de contención de ki (0.7.0, Fase 2a): el jugador entra, su ki se drena y sale convertido
 * en un FLUIDO de Ki del tipo de su forma (ver KiEnergyType). Desde la 0.7.2 es MULTIBLOQUE (ChamberBlock): cada pieza
 * tiene este block entity, pero con la cámara formada solo trabaja el del bloque guía (esquina de abajo, oeste y norte) y
 * las demás piezas le delegan capabilities, pantalla y telemetría (ver Zenkai.registerCapabilities y ChamberPiece).
 *
 * UNA SESIÓN = alguien SUJETO dentro con la puerta cerrada (rediseñado el 2026-11-16 a petición
 * del usuario). Clic derecho abre la puerta; con la puerta abierta, el primer ser vivo que entra
 * andando (jugador o mob, también empujado) queda atrapado: la puerta se cierra sola, se le
 * inmoviliza (StunState.hold sin estrellas, y además se le clava en el centro cada tick) y la
 * extracción ARRANCA SOLA. Otro clic derecho, de quien sea y también del ocupante, abre la puerta,
 * corta y lo libera. Al terminar por su cuenta (reserva, tanque lleno, sobrecarga) la puerta se
 * abre sola. El liberado no vuelve a ser atrapado hasta que salga de la columna. La pantalla se
 * abre agachado + clic derecho y ya no hace falta estar dentro: Forzar y Convertir son ajustes
 * de la MÁQUINA. No se guarda en disco: tras un reinicio no hay nadie sujeto.
 *
 * VARIOS OCUPANTES (0.7.2, cámara multibloque): uno por columna de la base, cada uno con su sesión (Session); uno grande
 * ocupa el cuadrado de columnas que pisa (ChamberGroup.footprint/freeSquare) si cabe en la cámara y queda un hueco así. El que entra
 * se sienta en la columna libre más al fondo; la puerta solo se cierra sola cuando no queda columna libre (en la 1x1x2,
 * con el primero: lo de arriba). El clic derecho los libera a todos; el que termina por su cuenta sale solo y la puerta se
 * abre para él (los demás siguen sujetos). Tanque, búfer, calor y conversor son de la máquina: uno.
 *
 * MIENTRAS ESTÁ DENTRO el jugador no hace nada: ni técnicas (KiChamberSessions → ActionContext),
 * ni cargar ki con la tecla, ni regenerar ki pasivo (KiChargeSystem y RegenSystem lo saltan; con
 * Meditación el regen igualaba al drenaje y la carga no acababa nunca). Se le pone isChargingKi
 * para que se vea la pose y el aura de cargar: es solo visual.
 *
 * UN MOB da Ki Base a cambio de VIDA (un % de su vida máxima por segundo) y se detiene en 1 de
 * vida, sin matarlo. Al salir queda con «Genes rebrotando» MOB_REBOUND_TICKS: no cría ni se le vuelve a extraer, y
 * recupera la vida poco a poco mientras dure (GenesRebrotandoEffect).
 *
 * LA CARGA drena un % por segundo del ki MÁXIMO (quien tiene más reserva da más fluido) y para
 * sola al llegar a la reserva (20 %). NO HAY BLOQUEO (rediseño del 2026-12-07; antes había un cooldown que solo ponía
 * llegar a la reserva, así que saliendo al 21 % no costaba nada, y una carga en cooldown cobraba vida sin avisar):
 *   - siempre se puede cargar; lo que frena es «Genes rebrotando» (ki y stamina máximos y regeneración reducidos);
 *   - CUALQUIER corte de una carga que haya drenado algo (reserva, salir, cambiar de forma, tanque lleno, sobrecarga,
 *     desconectarse) suma tiempo de rebote en proporción a lo entregado (ver applyRebound), acumulable con tope;
 *   - el ajuste FORZAR solo actúa por debajo de la reserva: gasta el ki hasta 0 y DESPUÉS la vida, con aviso. La vida
 *     se escribe directa en el pool y se detiene en 1: nunca pasa por un evento de daño ni por die() (regla dura de
 *     combate-y-muerte.md), así que forzar no puede matar.
 * El tipo de fluido se fija al EMPEZAR la carga; cambiar de forma a mitad la corta (decisión de
 * diseño del 2026-11-16), no la convierte.
 *
 * PUERTOS, sin cables propios como el generador: el tanque de fluido (se puede sacar Y meter
 * fluido de Ki por tubería: así una cámara sirve de generador del Ki que produjo otra) y FE. El conversor interno pasa mB a FE con
 * la tasa del tipo (1/8/24/32 por defecto) hasta un tope por tick, y la FE se empuja a los vecinos
 * de las dos mitades. Con el conversor apagado el tanque se guarda entero para las tuberías.
 *
 * MEJORAS (Fase 2b; compactadas a cuatro el 2026-11-23): UNA ranura de tolerancia que acepta la
 * Súper, la Divina o la Legendaria, y cada una absorbe a las de debajo (la de Normal viene de
 * serie), velocidad (hasta 3: multiplica el tope de FE por tick), almacenamiento (hasta 4:
 * amplía tanque y búfer) y una BATERÍA, que se carga del búfer antes de empujar a los vecinos.
 * La velocidad NO acelera el drenaje de ki: ese ritmo es el freno anti-exploit.
 *
 * SOBRECARGA: cargar un tipo de Ki sin su mejora de tolerancia NO está prohibido, se paga. La
 * máquina acumula CALOR mientras dure esa carga: primero humo, desde el 40 % alarma y aviso al
 * jugador, y al 100 % explota. La explosión vacía el tanque y le quita vida a quien cargaba
 * (escrita en el pool, con suelo en 1: no mata, igual que forzar; a ese jugador se le excluye
 * del daño normal de la explosión para que la regla no dependa de su armadura). Si rompe bloques
 * lo decide la gamerule zenkai_kiOverloadGriefing. El calor baja solo al dejar de cargar.
 *
 * DOS NIVELES DE «ALGO CAMBIÓ», como el banco: markDirty() cada tick de trabajo (solo guardar) y
 * syncToClient() cuando cambia lo que ve el renderer sin la GUI (si carga y de qué tipo). Las
 * cifras van por ContainerData, solo a quien tiene la pantalla abierta.
 */
public class KiContainmentChamberBlockEntity extends BlockEntity implements MenuProvider, GeoBlockEntity, LockableMachine,
        com.hmc.zenkai.feature.chamber.ChamberPiece,
        com.hmc.zenkai.feature.sideconfig.PortMachine {

    // ── Multibloque (0.7.2, ChamberBlock / ChamberFormation) ─────────────────
    // Cada pieza tiene este block entity; con la cámara formada SOLO el guía trabaja (el ticker sale en los demás) y
    // guarda el contenido entero. Las demás no tocan sus campos de máquina: el bloque, las capabilities, la pantalla y
    // la telemetría van al guía. Ver la regla de las partes en ChamberPiece.
    @Nullable private com.hmc.zenkai.feature.chamber.ChamberGroup chamberGroup;
    /** Lo que tenía el guía al empezar a deshacerse la cámara: base del reparto (ChamberPiece#chamberDissolving). */
    private FluidStack releaseFluid = FluidStack.EMPTY;
    private int releaseFe;

    /** Colocada con la regla de armado por clic (ver ChamberPiece#chamberManual). Se guarda. */
    private boolean chamberManual;
    @Override public boolean chamberManual() { return chamberManual; }
    @Override public void setChamberManual(boolean m) { chamberManual = m; setChanged(); }

    @Override public @Nullable com.hmc.zenkai.feature.chamber.ChamberGroup chamberGroup() { return chamberGroup; }
    @Override public void setChamberGroup(@Nullable com.hmc.zenkai.feature.chamber.ChamberGroup g) { chamberGroup = g; }
    @Override public @Nullable UUID chamberOwner() { return machineLock.owner(); }
    @Override public FluidStack chamberFluid() { return tank.getFluid(); }

    /** La cámara formada de esta pieza (solo servidor). Los usos de la máquina corren en el guía, que siempre la tiene. */
    private com.hmc.zenkai.feature.chamber.ChamberGroup group() { return chamberGroup; }

    @Override
    public void chamberAbsorb(com.hmc.zenkai.feature.chamber.ChamberPiece member) {
        if (!(member instanceof KiContainmentChamberBlockEntity m) || level == null) return;
        if (!m.tank.isEmpty()) {
            // Sin pasar por fill: la capacidad de la cámara entera aún no está fijada (chamberFormed) y fill recortaría.
            int sum = tank.getFluidAmount() + m.tank.getFluidAmount();
            tank.setFluid(new FluidStack(m.tank.getFluid().getFluid(), sum));
            m.tank.setFluid(FluidStack.EMPTY);
        }
        energy.setStored(energy.get() + m.energy.get());
        m.energy.setStored(0);
        feCarry += m.feCarry;
        m.feCarry = 0;
        heat = Math.max(heat, m.heat);
        m.heat = 0.0;
        TransportBlockEntity.moveSlots(m.upgrades, upgrades, level, m.worldPosition);
        com.hmc.zenkai.feature.sideconfig.Ports.absorb(this, m);
        m.markDirty();
        markDirty();
    }

    @Override
    public void chamberDissolving() {
        endAllSessions();
        releaseFluid = tank.getFluid().copy();
        releaseFe = energy.get();
    }

    @Override
    public void chamberRelease(com.hmc.zenkai.feature.chamber.ChamberPiece member, int index, int count, boolean successor) {
        if (!(member instanceof KiContainmentChamberBlockEntity m) || level == null) return;
        int mb = com.hmc.zenkai.feature.chamber.ChamberGroup.share(releaseFluid.getAmount(), count, index);
        m.tank.setFluid(mb > 0 ? releaseFluid.copyWithAmount(mb) : FluidStack.EMPTY);
        m.energy.setStored(com.hmc.zenkai.feature.chamber.ChamberGroup.share(releaseFe, count, index));
        if (successor && m != this) {
            // El guía se va (lo rompen): mejoras, cebo y ajustes siguen en la cámara que quede.
            TransportBlockEntity.moveSlots(upgrades, m.upgrades, level, m.worldPosition);
            com.hmc.zenkai.feature.sideconfig.Ports.handOver(this, m);
            m.convert = convert;
            m.forceSetting = forceSetting;
            m.graphView = graphView;
            m.heat = heat;
            m.machineLock.setMode(machineLock.mode());
        }
        m.markDirty();
    }

    @Override
    public void chamberFormed() {
        applyUpgradeLimits();
        markDirty();
    }

    @Override
    public void chamberDropContents() { dropContents(); }

    @Override
    public boolean chamberHoldsContent() { return !tank.isEmpty() || energy.get() > 0; }

    /** Piezas de la cámara (1 si está suelta): capacidad = la de la config × piezas / 2 (la 1x1x2 queda igual que antes). */
    private int pieces() {
        return chamberGroup != null && chamberGroup.valid() ? chamberGroup.size() : 1;
    }

    /** Dueño y candado (P6.2): ver MachineLock. */
    protected final MachineLock machineLock = new MachineLock(this::setChanged);

    @Override
    public MachineLock machineLock() { return machineLock; }

    /** Rastreador de avisos de telemetría (P6.3): ver MachineTelemetry. */
    private final com.hmc.zenkai.feature.telemetry.MachineTelemetry telemetry = new com.hmc.zenkai.feature.telemetry.MachineTelemetry();

    @Override
    public com.hmc.zenkai.feature.telemetry.MachineTelemetry telemetry() { return telemetry; }

    /** Cargando a alguien o convirtiendo fluido en FE = trabajando. No avisa: no tiene estados de «parada». */
    @Override
    public MachineStatus telemetryStatus() {
        return anyCharging() || lastFePerTick > 0 ? MachineStatus.WORKING : MachineStatus.IDLE;
    }

    @Override
    public void telemetryExtras(java.util.List<net.minecraft.network.chat.Component> out) {
        // Pieza suelta o sobrante (la telemetría solo llega a una pieza inerte: la de una formada va al guía).
        if (!com.hmc.zenkai.content.block.ChamberBlock.isFormed(getBlockState())) {
            out.add(net.minecraft.network.chat.Component.translatable("telemetry.zenkai.extra.chamber_incomplete"));
            return;
        }
        if (lastFePerTick > 0) out.add(net.minecraft.network.chat.Component.translatable("telemetry.zenkai.extra.output",
                com.hmc.zenkai.util.ZenkaiNumbers.screen((long) lastFePerTick)));
    }


    // Animaciones del bloque por celdas (tools/gen_ki_chamber_model.py): el aro sube hasta cerca del techo, así que su
    // recorrido depende del alto de la cámara (charging por alto); la puerta mueve las hojas de cualquier alto.
    private static final RawAnimation[] CHARGING = new RawAnimation[5];
    static { for (int h = 1; h <= 4; h++) CHARGING[h] = RawAnimation.begin().thenLoop("cells_charging_h" + h); }
    private static final RawAnimation DOOR_OPEN = RawAnimation.begin().thenLoop("cells_door_open");
    private static final RawAnimation DOOR_CLOSED = RawAnimation.begin().thenLoop("cells_door_closed");

    // ── Ranuras de mejora (un solo sitio para block entity, menú y pantalla) ──
    // UNA sola ranura de tolerancia (idea del usuario, 2026-11-23; antes una por tipo): cada nivel absorbe a los de
    // debajo. Las dos ranuras que se liberaron se QUITARON (decisión del usuario): las máquinas quedan con cuatro.
    public static final int SLOT_TOLERANCE = 0, SLOT_SPEED = 1, SLOT_STORAGE = 2, SLOT_BATTERY = 3;
    /**
     * Cebo (0.7.2): {@link #BAIT_SLOTS} ranuras seguidas desde SLOT_BAIT, cada una con hasta BAIT_MAX de un ítem (pedido del
     * usuario 2026-12-09: hasta cuatro cebos distintos a la vez, en el hueco bajo los botones). No son mejoras pero comparten
     * handler y guardado; las cámaras guardadas con una sola ranura crecen solas (MachineItemHandler tolera el tamaño viejo).
     */
    public static final int SLOT_BAIT = 4, BAIT_SLOTS = 4;
    public static final int UPGRADE_SLOTS = SLOT_BAIT + BAIT_SLOTS;

    /** ¿Es una de las ranuras de cebo? */
    public static boolean isBaitSlot(int slot) { return slot >= SLOT_BAIT && slot < SLOT_BAIT + BAIT_SLOTS; }
    public static final int MAX_SPEED = 3, MAX_STORAGE = 4;

    /** Calor de sobrecarga: 0 fría, HEAT_ALARM empieza la alarma, HEAT_MAX explota. */
    public static final double HEAT_MAX = 100.0, HEAT_ALARM = 40.0;


    /** ¿Qué ítem vale en cada ranura? Lo usan el handler, los Slot del menú y el shift-clic. */
    public static boolean validFor(int slot, ItemStack stack) {
        return switch (slot) {
            case SLOT_TOLERANCE -> toleranceLevel(stack) != null;
            case SLOT_SPEED -> stack.is(com.hmc.zenkai.registry.ModItems.MACHINE_SPEED_UPGRADE.get());
            case SLOT_STORAGE -> stack.is(com.hmc.zenkai.registry.ModItems.MACHINE_STORAGE_UPGRADE.get());
            // La cámara CARGA la batería con su búfer: vale cualquier ítem de cualquier mod al que se le pueda meter FE.
            case SLOT_BATTERY -> EnergyGeneratorBlockEntity.acceptsEnergy(stack) || CreativeEnergyTankBlockEntity.isInfinite(stack);
            default -> isBaitSlot(slot) && isBaitItem(stack);
        };
    }

    /** Cuántos caben en cada ranura: una tolerancia basta, velocidad y almacenamiento se apilan. */
    public static int slotLimit(int slot) {
        return switch (slot) {
            case SLOT_SPEED -> MAX_SPEED;
            case SLOT_STORAGE -> MAX_STORAGE;
            default -> isBaitSlot(slot) ? BAIT_MAX : 1;
        };
    }

    /** Nivel que tolera una mejora de tolerancia, o null si el ítem no es una. */
    @Nullable
    public static KiEnergyType toleranceLevel(ItemStack stack) {
        if (stack.isEmpty()) return null;
        if (stack.is(com.hmc.zenkai.registry.ModItems.KI_TOLERANCE_SUPER.get())) return KiEnergyType.SUPER;
        if (stack.is(com.hmc.zenkai.registry.ModItems.KI_TOLERANCE_DIVINE.get())) return KiEnergyType.DIVINE;
        if (stack.is(com.hmc.zenkai.registry.ModItems.KI_TOLERANCE_LEGENDARY.get())) return KiEnergyType.LEGENDARY;
        return null;
    }

    /**
     * ¿Con esta mejora en la ranura de tolerancia se tolera ese tipo? Normal (BASE) siempre, de serie. El resto, si la
     * mejora es de ese nivel o de uno superior: Legendaria tolera Divino, Súper y Normal; Divina, Divino, Súper y Normal;
     * Súper, Súper y Normal. La comparten las tres máquinas y sus menús (en cliente se lee la ranura sincronizada).
     */
    public static boolean tolerates(ItemStack toleranceStack, KiEnergyType type) {
        if (type == KiEnergyType.BASE) return true;
        KiEnergyType lvl = toleranceLevel(toleranceStack);
        return lvl != null && lvl.ordinal() >= type.ordinal();
    }


    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private final FluidTank tank = new FluidTank(16_000, s -> KiEnergyType.ofFluid(s.getFluid()) != null) {
        @Override
        protected void onContentsChanged() { markDirty(); }
    };

    private final ChamberEnergy energy = new ChamberEnergy();

    private final MachineItemHandler upgrades = new MachineItemHandler(UPGRADE_SLOTS,
            KiContainmentChamberBlockEntity::validFor, KiContainmentChamberBlockEntity::validFor,
            KiContainmentChamberBlockEntity::slotLimit, this::markDirty);

    // ── Sesiones (no se guardan) ─────────────────────────────────────────────
    /**
     * UN OCUPANTE POR COLUMNA de la base (0.7.2, pieza 3 del plan de cámaras multibloque): cada uno con su carga, sus
     * restos y su rebote, como si estuviera solo en una cámara de 1x1x2 (el ritmo por ocupante no cambia). Lo que es de
     * la MÁQUINA (tanque, búfer, calor, conversor) sigue siendo uno.
     */
    private final class Session {
        final UUID id;
        /** Columnas (posiciones del suelo) que ocupa: una, o el cuadrado que pisa un ocupante grande (pieza 4). */
        final java.util.List<BlockPos> columns;
        /** Entró con correa («aunque no quepa»): no se le saca por tamaño. */
        boolean leashed;
        /** Fijado en su columna pero SIN cargar: espera a que se cierre la puerta ({@link #closeAndStart}). */
        boolean waiting;
        int waitTicks;
        /**
         * Terminó (reserva, tanque lleno, vida en 1…) pero sigue sentado en su columna: la puerta solo se abre cuando han
         * terminado TODOS (pedido del usuario 2026-12-09; antes se abría por cada uno y los mobs que aún cargaban veían la
         * puerta abierta). Entonces salen todos por la puerta ({@link #release}).
         */
        boolean done;
        boolean charging, forcing;
        /** ¿La carga en curso llegó a drenar algo? Decide si al cortarse deja rebote. */
        boolean drainedSomething;
        /** Ki entregado en esta sesión y lo que vale una carga entera (fijado al empezar): escalan el rebote. */
        double kiDelivered, fullDraw = 1.0;
        /** ¿Ya se avisó en esta sesión de que ahora se paga con la vida? */
        boolean lifeWarned;
        @Nullable KiEnergyType type;
        @Nullable ResourceLocation form;
        /** Restos fraccionales: el ki y el body son enteros y un 5 %/s repartido en 20 ticks casi
         *  nunca da un entero. Sin acumulador, una reserva pequeña no drenaría nada. */
        double kiCarry, mbCarry, bodyCarry;
        /** Puntos de body entregados en esta sesión (fase de vida del forzado): alargan el rebote. */
        int bodySpent;
        /** Lectura del último tick para la pantalla (la pantalla enseña la suma). */
        int lastMbPerSecond;

        Session(UUID id, java.util.List<BlockPos> columns) { this.id = id; this.columns = java.util.List.copyOf(columns); }

        Vec3 seat() { return com.hmc.zenkai.feature.chamber.ChamberGroup.seatOf(columns); }
    }

    private final java.util.List<Session> sessions = new java.util.ArrayList<>();
    /** A quién NO volver a atrapar mientras siga dentro: los recién liberados y los rechazados. */
    private final java.util.Set<UUID> ignored = new java.util.HashSet<>();
    /** FE que sobró del último mB convertido (KiConversion): menos de un mB, se guarda en el NBT. */
    private int feCarry;
    /** Lectura del último tick del conversor para la pantalla. */
    private int lastFePerTick;

    private boolean anyCharging() {
        for (Session s : sessions) if (s.charging) return true;
        return false;
    }

    private boolean anyForcing() {
        for (Session s : sessions) if (s.forcing) return true;
        return false;
    }

    private int totalMbPerSecond() {
        int sum = 0;
        for (Session s : sessions) sum += s.lastMbPerSecond;
        return sum;
    }

    @Nullable
    private Session sessionOf(UUID id) {
        for (Session s : sessions) if (s.id.equals(id)) return s;
        return null;
    }

    /** Canales de la gráfica de la pantalla (P6.4). */
    public static final int HISTORY_KI = 0, HISTORY_FE = 1;
    /**
     * Gráfica: mB de Ki que entraron al tanque por la carga (suma de cada segundo) y FE del conversor (media por tick).
     * El Ki se mide como diferencia del tanque alrededor de la carga, así cuentan las tres vías (jugador, forzado con
     * la vida y mobs) y no cuenta lo que llega por tubería, que no es producción de esta cámara.
     */
    private final com.hmc.zenkai.feature.telemetry.MachineHistory history = new com.hmc.zenkai.feature.telemetry.MachineHistory(
            com.hmc.zenkai.feature.telemetry.MachineHistory.Mode.PER_SECOND,
            com.hmc.zenkai.feature.telemetry.MachineHistory.Mode.PER_TICK);

    public com.hmc.zenkai.feature.telemetry.MachineHistory history() { return history; }

    // ── Monitor del bloque (P6.5): % del tanque en la pantalla trasera y en la tira del frente ──
    /** Mínimo de ticks entre dos envíos del % (como mucho dos por segundo); 0 % y 100 % salen siempre al momento. */
    private static final int MONITOR_SYNC_TICKS = 10;
    /** Lo último que se mandó (servidor) o se recibió (cliente). -1 = nada todavía. */
    private int monitorPct = -1, monitorType = -1;
    private long monitorSentAt;

    /**
     * % del tanque para el monitor: 0 solo si está vacío y 100 solo si está lleno (un tanque con 3 mB enseña 1 %, uno
     * al que le falta 1 mB enseña 99 %), así el número nunca miente sobre «vacío» o «lleno».
     */
    public static int monitorPercent(int amount, int capacity) {
        if (amount <= 0 || capacity <= 0) return 0;
        if (amount >= capacity) return 100;
        return Math.max(1, Math.min(99, (int) ((long) amount * 100 / capacity)));
    }

    /** Cliente: % recibido (0 si aún no llegó nada). */
    public int displayPercent() { return Math.max(0, monitorPct); }

    /** Cliente: tipo del fluido del tanque, o null si está vacío. */
    @Nullable
    public KiEnergyType displayType() { return KiEnergyType.byOrdinal(monitorType); }

    // ── Plano del monitor trasero (opción C del cupo, 2026-12-09) y tira de luz de la puerta ──
    /** Estado de cada columna en el monitor y en la tira de la puerta: libre, de pie o fijada esperando, cargando, terminada. */
    public static final int PLAN_FREE = 0, PLAN_STANDING = 1, PLAN_WORKING = 2, PLAN_DONE = 3;
    /** Cada cuántos ticks se recalcula el plano (busca a los de pie: una consulta de entidades). */
    private static final int PLAN_PERIOD = 5;
    /** Lo último que se mandó (servidor) o se recibió (cliente), por casilla del plano (ChamberGroup#planCell). */
    private int[] monitorPlan = new int[com.hmc.zenkai.feature.chamber.CupoView.CELLS];

    /**
     * El plano para el monitor: una casilla por columna en el orden de ChamberGroup#planCell (fila 0 = la de la puerta,
     * de izquierda a derecha mirando hacia dentro). Las sesiones mandan; a quien está de pie (libre aún) se le marca en la
     * columna que pisa.
     */
    private int[] computeMonitorPlan() {
        int[] out = new int[com.hmc.zenkai.feature.chamber.CupoView.CELLS];
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        for (Session s : sessions) {
            int code = s.waiting ? PLAN_STANDING : s.done || !s.charging ? PLAN_DONE : PLAN_WORKING;
            for (BlockPos c : s.columns) {
                int cell = g == null ? 0 : g.planCell(c);
                if (cell >= 0 && cell < out.length) out[cell] = code;
            }
        }
        if (isOpen()) {
            for (LivingEntity e : standing()) {
                BlockPos c = g == null ? worldPosition : g.columnOf(e);
                if (c == null) continue;
                int cell = g == null ? 0 : g.planCell(c);
                if (cell >= 0 && cell < out.length && out[cell] == PLAN_FREE) out[cell] = PLAN_STANDING;
            }
        }
        return out;
    }

    /** Cliente: el plano recibido (casillas de ChamberGroup#planCell; ver PLAN_*). */
    public int[] displayPlan() { return monitorPlan; }

    /** Servidor, cada tick: manda el paquete de bloque si el %, el tipo o el plano cambiaron, con el tope de ritmo de arriba. */
    private void tickMonitor(Level level) {
        int pct = monitorPercent(tank.getFluidAmount(), tank.getCapacity());
        KiEnergyType t = tankType();
        int type = t == null ? -1 : t.ordinal();
        if (level.getGameTime() % PLAN_PERIOD == 0) {
            int[] plan = computeMonitorPlan();
            if (!java.util.Arrays.equals(plan, monitorPlan)) {   // quien entra o termina se ve al momento
                monitorPlan = plan;
                monitorPct = pct;
                monitorType = type;
                monitorSentAt = level.getGameTime();
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
                return;
            }
        }
        if (pct == monitorPct && type == monitorType) return;
        long now = level.getGameTime();
        boolean edge = pct == 0 || pct == 100 || type != monitorType;
        if (!edge && now - monitorSentAt < MONITOR_SYNC_TICKS) return;
        monitorPct = pct;
        monitorType = type;
        monitorSentAt = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Última vista de la pantalla (true = Gráfica, P6.4). Guardada: la cámara reabre en la vista en que se dejó. */
    private boolean graphView;

    public boolean graphView() { return graphView; }

    public void setGraphView(boolean v) {
        if (graphView == v) return;
        graphView = v;
        setChanged();
    }

    // ── Estado guardado ──────────────────────────────────────────────────────
    private boolean convert = true;
    /** Ajuste «Forzar» de la máquina: con él se carga por debajo de la reserva: ki hasta 0 y después vida. */
    private boolean forceSetting;
    /**
     * CEBO (0.7.2): las ranuras {@link #SLOT_BAIT}.. (hasta cuatro ítems distintos, {@link #BAIT_MAX} de cada uno), dibujados
     * en montones al FONDO del suelo de la máquina (KiChamberRenderer#renderBaits). Con la puerta abierta, los animales a
     * los que alguno de ellos les sirve de comida (Animal#isFood) se acercan a la puerta; cada uno que entra gasta una
     * unidad del primero que come. No alimenta nada más.
     */
    /** Lo último que se mandó al cliente para dibujarlo: el servidor solo reenvía el bloque si cambia. */
    private final ItemStack[] baitSent = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    public static final int BAIT_MAX = 64;
    /** Radio (bloques) en el que el cebo atrae, y cada cuántos ticks se reordena el camino (barato). */
    private static final double LURE_RADIUS = 8.0;
    private static final int LURE_PERIOD = 10;
    /** Duración del rebote de un MOB que sale de la cámara: 5 min sin poder criar (constante, no config). */
    public static final int MOB_REBOUND_TICKS = 6000;
    /** Calor de sobrecarga (0..HEAT_MAX). Se guarda: recargar el chunk no enfría la máquina. */
    private double heat;

    /** Tipo que brilla en el modelo; -1 = apagado. Es lo único que viaja en el paquete de bloque. */
    private int glowType = -1;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case KiChamberMenu.D_TANK_LO -> tank.getFluidAmount() & 0xFFFF;
                case KiChamberMenu.D_TANK_HI -> tank.getFluidAmount() >>> 16;
                case KiChamberMenu.D_CAP_LO -> tank.getCapacity() & 0xFFFF;
                case KiChamberMenu.D_CAP_HI -> tank.getCapacity() >>> 16;
                case KiChamberMenu.D_TANK_TYPE -> {
                    KiEnergyType t = tankType();
                    yield t == null ? -1 : t.ordinal();
                }
                case KiChamberMenu.D_FE_LO -> energy.get() & 0xFFFF;
                case KiChamberMenu.D_FE_HI -> energy.get() >>> 16;
                case KiChamberMenu.D_FE_CAP_LO -> energy.capacity() & 0xFFFF;
                case KiChamberMenu.D_FE_CAP_HI -> energy.capacity() >>> 16;
                case KiChamberMenu.D_FLAGS -> (anyCharging() ? KiChamberMenu.F_CHARGING : 0)
                        | (anyForcing() ? KiChamberMenu.F_FORCING : 0)
                        | (convert ? KiChamberMenu.F_CONVERT : 0)
                        | (isOpen() ? KiChamberMenu.F_OPEN : 0)
                        | (forceSetting ? KiChamberMenu.F_FORCE_SET : 0)
                        | (!sessions.isEmpty() ? KiChamberMenu.F_OCCUPIED : 0);
                case KiChamberMenu.D_RATE_LO -> totalMbPerSecond() & 0xFFFF;
                case KiChamberMenu.D_RATE_HI -> totalMbPerSecond() >>> 16;
                case KiChamberMenu.D_FE_RATE -> Math.min(lastFePerTick, Short.MAX_VALUE);
                case KiChamberMenu.D_HEAT -> (int) Math.round(heat);
                case KiChamberMenu.D_CUPO -> cupoUsed();
                case KiChamberMenu.D_CUPO_MAX -> group() != null ? group().columnsRearFirst().size() : 1;
                case KiChamberMenu.D_PLAN_DOOR -> isOpen() ? 1 : 0;
                default -> i >= KiChamberMenu.D_PLAN ? cupoSnapshot()[i - KiChamberMenu.D_PLAN] : 0;
            };
        }

        @Override public void set(int i, int v) { /* solo lectura desde el cliente */ }
        @Override public int getCount() { return KiChamberMenu.DATA_SLOTS; }
    };

    // ── Puertos (PortMachine) ────────────────────────────────────────────────
    private final com.hmc.zenkai.feature.sideconfig.PortConfig portConfig = new com.hmc.zenkai.feature.sideconfig.PortConfig(com.hmc.zenkai.feature.sideconfig.PortSpec.CONTAINMENT);

    @Override
    public com.hmc.zenkai.feature.sideconfig.PortConfig ownPorts() { return portConfig; }

    @Override
    public IEnergyStorage fullEnergy() { return energy; }

    @Override
    public IFluidHandler fullFluid() { return tank; }

    public KiContainmentChamberBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.KI_CONTAINMENT_CHAMBER.get(), pos, state);
    }

    // ── Accesos ──────────────────────────────────────────────────────────────

    /** El puerto de fluido ES el tanque: acepta solo fluidos de Ki (su validador) y de un tipo a la vez. */
    public IFluidHandler fluidHandler() { return tank; }
    public boolean isForceSet() { return forceSetting; }
    public IEnergyStorage energyHandler() { return energy; }
    public FluidTank tank() { return tank; }
    public ChamberEnergy energyBuffer() { return energy; }
    public ContainerData containerData() { return data; }
    /** ¿Alguien está cargando? (cualquiera de los ocupantes) */
    public boolean isCharging() { return anyCharging(); }
    public boolean isForcing() { return anyForcing(); }
    /** Ocupantes sujetos ahora mismo. */
    public int occupantCount() { return sessions.size(); }
    /** Foto del plano del cupo para la pantalla (ver CupoView). */
    private int[] cupoSnapshot() {
        java.util.List<com.hmc.zenkai.feature.chamber.CupoView.Occupant> occ = new java.util.ArrayList<>();
        for (Session s : sessions) {
            LivingEntity e = occupantEntity(s);
            occ.add(new com.hmc.zenkai.feature.chamber.CupoView.Occupant(s.columns, s.waiting, e == null ? -1 : e.getId()));
        }
        return com.hmc.zenkai.feature.chamber.CupoView.snapshot(group(), worldPosition, standingCount(), occ);
    }

    /** Columnas ocupadas por las sesiones (una forma grande ocupa varias). */
    public int cupoUsed() { int n = 0; for (Session s : sessions) n += s.columns.size(); return n; }
    public boolean isConverting() { return convert; }
    public ItemStackHandler upgradeHandler() { return upgrades; }

    // Ranura de contenedor de fluido (2026-12-09): misma función que en KiMachineBlockEntity (un cubo con fluido de Ki se
    // vacía solo en el tanque y el vacío se queda para recogerlo), aparte de las mejoras para no tocar sus índices ni su NBT.
    private final ItemStackHandler fluidSlot = new ItemStackHandler(1) {
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) { return KiMachineBlockEntity.isKiContainer(stack); }
        @Override public int getSlotLimit(int slot) { return 1; }
        @Override protected void onContentsChanged(int slot) { markDirty(); }
    };

    public ItemStackHandler fluidSlot() { return fluidSlot; }

    private void drainFluidSlot() {
        ItemStack st = fluidSlot.getStackInSlot(0);
        if (st.isEmpty()) return;
        IFluidHandlerItem cap = st.getCapability(Capabilities.FluidHandler.ITEM);
        if (cap == null) return;
        FluidStack avail = cap.drain(KiMachineBlockEntity.FLUID_SLOT_RATE, IFluidHandler.FluidAction.SIMULATE);
        if (avail.isEmpty()) return;
        int ok = tank.fill(avail, IFluidHandler.FluidAction.SIMULATE);
        if (ok <= 0) return;
        tank.fill(cap.drain(ok, IFluidHandler.FluidAction.EXECUTE), IFluidHandler.FluidAction.EXECUTE);
        fluidSlot.setStackInSlot(0, cap.getContainer());
    }
    public double heat() { return heat; }

    /** ¿La máquina tolera este tipo de Ki? Base siempre; los demás, con su mejora puesta. */
    public boolean tolerates(KiEnergyType type) {
        return tolerates(upgrades.getStackInSlot(SLOT_TOLERANCE), type);
    }

    /** Tope de FE por tick con las mejoras de velocidad puestas. */
    public int feMaxPerTick() {
        int n = Math.min(MAX_SPEED, upgrades.getStackInSlot(SLOT_SPEED).getCount());
        double v = ServerConfig.kiChamberFeMaxPerTick() * Math.pow(ServerConfig.kiChamberSpeedMult(), n);
        return (int) Math.min(Integer.MAX_VALUE / 2, Math.max(1.0, v));
    }

    /** Factor de capacidad (tanque y búfer) con las mejoras de almacenamiento puestas. */
    private double storageFactor() {
        int n = Math.min(MAX_STORAGE, upgrades.getStackInSlot(SLOT_STORAGE).getCount());
        return 1.0 + n * ServerConfig.kiChamberStoragePercent() / 100.0;
    }

    /** Aplica al tanque y al búfer los límites que dan las mejoras. Barato: se llama cada tick. */
    private void applyUpgradeLimits() {
        double f = storageFactor() * pieces() / 2.0;
        int tankCap = (int) Math.min(Integer.MAX_VALUE / 2, ServerConfig.kiChamberTankCapacity() * f);
        if (tank.getCapacity() != tankCap) {
            tank.setCapacity(tankCap);
            // Quitar una mejora con el tanque lleno pierde lo que ya no cabe (como el búfer de FE).
            if (tank.getFluidAmount() > tankCap) {
                tank.setFluid(new FluidStack(tank.getFluid().getFluid(), tankCap));
            }
        }
        energy.setLimits((int) Math.min(Integer.MAX_VALUE / 2, ServerConfig.kiChamberFeCapacity() * f), feMaxPerTick());
    }

    /** Tipo del fluido que hay en el tanque, o null si está vacío. */
    @Nullable
    public KiEnergyType tankType() {
        return tank.isEmpty() ? null : KiEnergyType.ofFluid(tank.getFluid().getFluid());
    }

    /** Tipo que debe brillar en el modelo (cliente), o null si la cámara está apagada. */
    @Nullable
    public KiEnergyType glowType() { return KiEnergyType.byOrdinal(glowType); }

    // ── Sesión ───────────────────────────────────────────────────────────────

    /** ¿Vacía? (nadie sujeto dentro) */
    public boolean isFree() { return sessions.isEmpty(); }

    public boolean isOccupant(Entity e) { return sessionOf(e.getUUID()) != null; }

    /**
     * La columna libre más al FONDO (los ocupantes avanzan hasta ella, decisión del usuario 2026-12-09), o null si no
     * queda ninguna. Suelta (gametests sin formar), la propia pieza.
     */
    @Nullable
    private BlockPos freeColumn() {
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        java.util.List<BlockPos> cols = g != null ? g.columnsRearFirst() : java.util.List.of(worldPosition);
        for (BlockPos c : cols) if (!taken(c)) return c;
        return null;
    }

    private boolean taken(BlockPos c) {
        for (Session s : sessions) if (s.columns.contains(c)) return true;
        return false;
    }

    /**
     * Columnas para este ocupante (pieza 4): el cuadrado libre más al fondo de su tamaño, o null si no hay. Con correa
     * («aunque no quepa», 0.7.2) su huella se recorta al ancho de la cámara. Suelta (gametests sin formar), la propia pieza.
     */
    @Nullable
    private java.util.List<BlockPos> squareFor(LivingEntity e, boolean leashed) {
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        if (g == null) return taken(worldPosition) ? null : java.util.List.of(worldPosition);
        int n = com.hmc.zenkai.feature.chamber.ChamberGroup.footprint(e);
        if (leashed) n = Math.min(n, g.width());
        return g.freeSquare(n, this::taken);
    }

    /** null = hay sitio para él; si no, la clave del aviso: no cabe en esta cámara (aunque esté vacía) o no queda hueco. */
    @Nullable
    private String sizeReason(LivingEntity e, boolean leashed) {
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        if (g != null && !leashed && !g.fits(e)) return "messages.zenkai.ki_chamber.too_big";
        return squareFor(e, leashed) == null ? "messages.zenkai.ki_chamber.no_room" : null;
    }

    public boolean isOpen() {
        BlockState st = getBlockState();
        return st.hasProperty(KiContainmentChamberBlock.OPEN) && st.getValue(KiContainmentChamberBlock.OPEN);
    }

    /**
     * Centro de la columna delantera más centrada, A RAS DEL BLOQUE: adonde el cebo llama a los animales (la puerta).
     * Cada ocupante se sienta en SU columna (Session#seat), igual de a ras: el suelo del modelo es una placa de 1 px y
     * no hay colisión de suelo, así que pisa el bloque de debajo y un jugador de 1,8 cabe bajo la tapa.
     */
    private Vec3 doorSeat() {
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        return com.hmc.zenkai.feature.chamber.ChamberGroup.seatOf(g != null ? g.frontColumn() : worldPosition);
    }

    /** Frente de la cámara (el de su guía). */
    private Direction facing() {
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        return g != null ? g.facing() : getBlockState().getValue(KiContainmentChamberBlock.FACING);
    }

    /** Volumen de la cámara (la pieza sola si no está formada). */
    private AABB chamberBox() {
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        return g != null ? g.box() : new AABB(worldPosition);
    }

    /**
     * Abre la pantalla (agachado + clic derecho) si el candado del dueño lo deja (P6.2). La PUERTA no tiene candado:
     * meter a alguien dentro alimenta la cámara del dueño, y el de dentro tiene que poder salir siempre.
     */
    public void openMenuFor(ServerPlayer sp) {
        if (!com.hmc.zenkai.feature.machinelock.MachineLocks.tryOpen(sp, this)) return;
        sp.openMenu(this, buf -> {
            buf.writeBlockPos(worldPosition);
            buf.writeBoolean(graphView);   // KiChamberMenu la lee para reabrir en la misma vista
        });
    }

    /** Para los gametests y el botón de la pantalla: lo mismo que el clic de alguien de fuera. */
    public void toggleDoor() { toggleDoor(null); }

    /**
     * Clic derecho (reglas comunes en {@link com.hmc.zenkai.feature.chamber.ChamberDoor}). Puerta ABIERTA: la cierra y
     * arranca a quien esté de pie dentro, sin soltar a nadie (antes soltaba al ocupante). Puerta CERRADA: la abre y libera;
     * un ocupante que hace clic se va solo él y los demás siguen.
     */
    public void toggleDoor(@Nullable ServerPlayer by) {
        if (isOpen()) { closeAndStart(by); return; }
        Session mine = by == null ? null : sessionOf(by.getUUID());
        if (mine != null && sessions.size() > 1) { eject(mine); return; }   // se va él solo, por la puerta y sin abrirla
        if (!sessions.isEmpty()) { release(); return; }
        // Abrir a mano «olvida» a los rechazados: se les vuelve a contar al cerrar.
        ignored.clear();
        setOpen(true);
    }

    private void setOpen(boolean open) {
        if (level != null) com.hmc.zenkai.feature.chamber.ChamberDoor.setOpen(level, worldPosition, group(), open);
    }

    /** Ticks seguidos con el cupo lleno de gente de pie y la puerta abierta (cierre automático). */
    private int autoCloseTicks;

    /**
     * Cierra la puerta y sienta a los de pie válidos: es lo que arranca la carga (0.7.2, decisión del usuario del
     * 2026-12-09: «puerta cerrada = trabajando»). A cada rechazado se le avisa; sin nadie válido la puerta se cierra
     * igual, vacía.
     */
    public boolean closeAndStart(@Nullable ServerPlayer by) {
        if (level == null) return false;
        java.util.List<LivingEntity> valid = new java.util.ArrayList<>();
        for (LivingEntity e : standing()) {
            String reason = denyReason(e);
            if (reason == null) {
                String size = sizeReason(e, false);
                if (size != null) reason = e instanceof ServerPlayer ? size : "";
            }
            if (reason == null) { valid.add(e); continue; }
            ignored.add(e.getUUID());
            if (e instanceof ServerPlayer sp && !reason.isEmpty()) deny(sp, reason);
        }
        // Sin nadie dentro la puerta también se cierra (pedido del usuario 2026-12-09): antes se quedaba abierta con un
        // aviso. Cerrada y vacía no hace nada (la tira de luz se apaga) y el siguiente clic la abre.
        setOpen(false);
        for (LivingEntity e : valid) hold(e, true);
        // Cerrada la puerta, arrancan todos los que esperan (los mobs fijados al entrar y los que acaban de sentarse).
        for (Session s : java.util.List.copyOf(sessions)) if (s.waiting) startSession(s);
        autoCloseTicks = 0;
        return true;
    }

    /** Vivos DE PIE dentro (el centro bien dentro, no en el umbral), libres aún: sin sesión y sin estar rechazados. */
    private java.util.List<LivingEntity> standing() {
        if (level == null) return java.util.List.of();
        AABB b = chamberBox();
        AABB inner = new AABB(b.minX + 0.25, b.minY - 0.1, b.minZ + 0.25, b.maxX - 0.25, b.minY + 1.0, b.maxZ - 0.25);
        return level.getEntitiesOfClass(LivingEntity.class, inner,
                e -> extractable(e) && inner.contains(e.getX(), e.getY(), e.getZ()));
    }

    /** Los de pie que podrían empezar (sin avisos: los da {@link #closeAndStart}). */
    private java.util.List<LivingEntity> validStanding() {
        java.util.List<LivingEntity> out = new java.util.ArrayList<>();
        for (LivingEntity e : standing()) {
            if (denyReason(e) == null && sizeReason(e, false) == null) out.add(e);
        }
        return out;
    }

    /** Cuántos hay de pie dentro y válidos (para el cupo de la pantalla y el monitor). */
    public int standingCount() { return validStanding().size(); }

    /** Cierre automático: con todas las columnas cubiertas por gente de pie, tras un segundo de gracia. */
    private void autoClose() {
        if (level == null) return;
        java.util.List<LivingEntity> valid = validStanding();
        boolean waiting = anyWaiting();
        if ((valid.isEmpty() && !waiting)
                || !com.hmc.zenkai.feature.chamber.ChamberDoor.wouldFill(group(), worldPosition, valid, this::taken, waiting)) {
            autoCloseTicks = 0;
            return;
        }
        if (++autoCloseTicks >= com.hmc.zenkai.feature.chamber.ChamberDoor.FILL_GRACE_TICKS) closeAndStart(null);
    }

    /** ¿El centro de los pies de la entidad está dentro del volumen de la cámara? */
    private boolean insideColumn(Entity e) {
        AABB b = chamberBox();
        return e.getX() >= b.minX && e.getX() <= b.maxX && e.getZ() >= b.minZ && e.getZ() <= b.maxZ
                && e.getY() >= b.minY - 0.1 && e.getY() < b.maxY;
    }

    /** Jugadores y mobs vivos. Ni soportes de armadura ni espectadores. */
    private boolean extractable(LivingEntity e) {
        return e.isAlive() && !e.isSpectator() && (e instanceof ServerPlayer || e instanceof Mob)
                && !ignored.contains(e.getUUID()) && sessionOf(e.getUUID()) == null;
    }

    // ── Cebo y correa ────────────────────────────────────────────────────────

    /** La primera ranura de cebo (gametests y sondas de una sola ranura). */
    public ItemStack bait() { return upgrades.getStackInSlot(SLOT_BAIT); }

    /** Las ranuras de cebo, en orden (vacías incluidas): lo que dibuja el cliente. */
    public java.util.List<ItemStack> baits() {
        java.util.List<ItemStack> out = new java.util.ArrayList<>(BAIT_SLOTS);
        for (int i = 0; i < BAIT_SLOTS; i++) out.add(upgrades.getStackInSlot(SLOT_BAIT + i));
        return out;
    }

    /** ¿Hay algún cebo puesto? */
    public boolean hasBait() {
        for (int i = 0; i < BAIT_SLOTS; i++) if (!upgrades.getStackInSlot(SLOT_BAIT + i).isEmpty()) return true;
        return false;
    }

    /** La ranura del primer cebo que este animal come, o -1. */
    private int baitSlotFor(Animal a) {
        for (int i = 0; i < BAIT_SLOTS; i++) {
            ItemStack b = upgrades.getStackInSlot(SLOT_BAIT + i);
            if (!b.isEmpty() && a.isFood(b)) return SLOT_BAIT + i;
        }
        return -1;
    }

    /**
     * ¿Vale este ítem como cebo? Solo comida de animales (etiqueta {@code zenkai:ki_chamber_bait}). Antes valía lo que no
     * fuera un bloque, y la espada, la llave o las correas acababan dentro en vez de abrir la puerta; con shift-clic, las
     * mejoras sobrantes también.
     */
    public static boolean isBaitItem(ItemStack s) {
        return !s.isEmpty() && s.is(com.hmc.zenkai.registry.ModTags.Items.KI_CHAMBER_BAIT);
    }

    /**
     * Clic derecho con un ítem en la mano: rellena hasta 64 la ranura que ya tiene ese ítem, o lo pone en la primera
     * vacía. Con las cuatro ocupadas por otros cebos, cambia el de la ÚLTIMA y el anterior vuelve al inventario.
     * @return true si hizo algo (el bloque entonces consume el clic).
     */
    public boolean useBait(ServerPlayer sp, ItemStack held) {
        if (!isBaitItem(held)) return false;
        boolean creative = sp.getAbilities().instabuild;
        int same = -1, empty = -1;
        for (int i = SLOT_BAIT; i < SLOT_BAIT + BAIT_SLOTS; i++) {
            ItemStack cur = upgrades.getStackInSlot(i);
            if (cur.isEmpty()) { if (empty < 0) empty = i; }
            else if (same < 0 && ItemStack.isSameItemSameComponents(cur, held) && cur.getCount() < BAIT_MAX) same = i;
        }
        if (same >= 0) {
            ItemStack cur = upgrades.getStackInSlot(same);
            int move = Math.min(held.getCount(), BAIT_MAX - cur.getCount());
            upgrades.setStackInSlot(same, cur.copyWithCount(cur.getCount() + move));
            if (!creative) held.shrink(move);
            return true;
        }
        int target = empty >= 0 ? empty : SLOT_BAIT + BAIT_SLOTS - 1;
        ItemStack prev = upgrades.getStackInSlot(target);
        // Las cuatro llenas del mismo ítem que se lleva en la mano: no hay nada que cambiar.
        if (!prev.isEmpty() && ItemStack.isSameItemSameComponents(prev, held)) return false;
        ItemStack put = held.copyWithCount(Math.min(BAIT_MAX, held.getCount()));
        upgrades.setStackInSlot(target, put);
        if (!creative) held.shrink(put.getCount());
        if (!prev.isEmpty()) sp.getInventory().placeItemBackInInventory(prev);
        return true;
    }

    /** Servidor, cada tick: si algún cebo cambió (clic, pantalla o un animal), reenvía el bloque para dibujarlo. Barato. */
    private void syncBait() {
        boolean changed = false;
        for (int i = 0; i < BAIT_SLOTS; i++) {
            ItemStack now = upgrades.getStackInSlot(SLOT_BAIT + i);
            if (!ItemStack.matches(now, baitSent[i])) { baitSent[i] = now.copy(); changed = true; }
        }
        if (changed && level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Hacia la puerta: a cada animal cercano que come el cebo se le manda al centro del hueco. */
    private void lureAnimals() {
        if (level == null || !canTakeMob() || freeColumn() == null) return;
        Vec3 seat = doorSeat();
        AABB box = new AABB(seat, seat).inflate(LURE_RADIUS, 2.0, LURE_RADIUS);
        for (Animal a : level.getEntitiesOfClass(Animal.class, box, this::lurable)) {
            a.getNavigation().moveTo(seat.x, seat.y, seat.z, 1.0);
        }
    }

    /** Un mob da Ki Base: sin hueco, o con otro tipo en el tanque, no tiene sentido llamarlo a la puerta. */
    public boolean canTakeMob() {
        KiEnergyType inTank = tankType();
        return tank.getSpace() > 0 && (inTank == null || inTank == KiEnergyType.BASE);
    }

    private boolean lurable(Animal a) {
        return extractable(a) && baitSlotFor(a) >= 0 && !a.isPassenger() && a.getLeashHolder() == null
                && !a.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO) && a.getHealth() > 1f;
    }

    /**
     * Correa: quien lleva mobs atados (el más cercano) los mete sin que tengan que caber por la puerta, también
     * los grandes. @return true si metió alguno (el bloque entonces no abre ni cierra la puerta).
     */
    public boolean captureLeashed(ServerPlayer sp) {
        if (level == null || freeColumn() == null) return false;
        Mob best = null;
        double bestD = Double.MAX_VALUE;
        for (Mob m : leashedBy(sp)) {
            double d = m.distanceToSqr(doorSeat());
            if (d < bestD) { bestD = d; best = m; }
        }
        if (best == null) return false;
        if (!extractable(best) || denyReason(best) != null) {
            deny(sp, "messages.zenkai.ki_chamber.mob_unfit");
            return true;
        }
        if (sizeReason(best, true) != null) {          // grande y sin un hueco libre de su tamaño (pieza 4)
            deny(sp, "messages.zenkai.ki_chamber.no_room");
            return true;
        }
        best.dropLeash(true, !sp.getAbilities().instabuild);
        ignored.remove(best.getUUID());
        hold(best, false);
        return true;
    }

    /** Los mobs que esta persona lleva atados cerca. Lo usan la correa y el bloque (la correa manda sobre el cebo). */
    public static java.util.List<Mob> leashedBy(Player p) {
        return p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(12.0), m -> m.getLeashHolder() == p);
    }

    /**
     * FIJA a quien entró: lo sienta en la columna libre más al fondo y lo deja EN ESPERA (0.7.2, decisión del usuario del
     * 2026-12-09: los mobs se fijan al entrar, así se ve cuántos caben, pero la máquina no arranca hasta que se cierre la
     * puerta: {@link #closeAndStart}). Si no puede cargar, lo deja estar y devuelve null.
     */
    @Nullable
    private Session hold(LivingEntity e, boolean walkedIn) {
        if (level == null) return null;
        if (freeColumn() == null) return null;
        String reason = denyReason(e);
        // Tamaño (pieza 4): el aviso solo a jugadores; un mob que no cabe se rechaza en silencio, como el de poca vida.
        if (reason == null) {
            String size = sizeReason(e, !walkedIn);
            if (size != null) reason = e instanceof ServerPlayer ? size : "";
        }
        if (reason != null) {
            ignored.add(e.getUUID());        // no se le vuelve a preguntar hasta que salga
            if (e instanceof ServerPlayer sp && !reason.isEmpty()) deny(sp, reason);
            return null;
        }
        java.util.List<BlockPos> columns = squareFor(e, !walkedIn);
        if (columns == null) return null;
        Session s = new Session(e.getUUID(), columns);
        s.leashed = !walkedIn;
        s.waiting = true;
        sessions.add(s);
        ignored.remove(e.getUUID());
        // Un animal que ENTRÓ andando y come alguno de los cebos gasta una unidad del primero (uno por cabeza). Con la correa no.
        if (walkedIn && e instanceof Animal a) {
            int slot = baitSlotFor(a);
            if (slot >= 0) {
                upgrades.getStackInSlot(slot).shrink(1);
                markDirty();
            }
        }
        if (e instanceof ServerPlayer sp) KiChamberSessions.enter(sp, this);
        // Asiento y sujeción comunes de las cámaras (MachineOccupant): sin andar, sin saltar, sin técnicas. Se suelta en
        // endSession; el tick lo devuelve a su columna.
        com.hmc.zenkai.feature.machine.MachineOccupant.sit(e, (ServerLevel) level, s.seat(), facing());
        markDirty();
        return s;
    }

    /** Arranca la carga de una sesión en espera (la puerta ya está cerrada). Si dejó de poder cargar, se le suelta. */
    private void startSession(Session s) {
        LivingEntity e = occupantEntity(s);
        if (e == null) { endSession(s); return; }
        String reason = denyReason(e);
        if (reason != null) {
            if (e instanceof ServerPlayer sp && !reason.isEmpty()) deny(sp, reason);
            eject(s);   // la puerta ya está cerrada: sale por ella
            return;
        }
        s.waiting = false;
        s.waitTicks = 0;
        begin(s, e);
        markDirty();
    }

    private boolean anyWaiting() {
        for (Session s : sessions) if (s.waiting) return true;
        return false;
    }

    /** Ticks que un mob fijado espera a que alguien cierre la puerta antes de soltarlo (2 min). */
    public static final int WAIT_TIMEOUT_TICKS = 2400;

    /**
     * Con la puerta abierta: el mob (o el animal del cebo) que ha entrado queda fijado en la columna libre más al fondo y
     * espera. Los jugadores no: se quedan de pie hasta que se cierre la puerta.
     */
    private void holdArrivals() {
        for (LivingEntity e : standing()) {
            if (freeColumn() == null) return;
            if (e instanceof ServerPlayer) continue;
            hold(e, true);
        }
    }

    /** Tipo de Ki que da quien entra: el de su forma si es jugador; Base si es un mob. */
    @Nullable
    private static KiEnergyType typeOf(LivingEntity e) {
        return e instanceof Player p ? KiEnergyType.of(p) : KiEnergyType.BASE;
    }

    /** null = puede cargar; si no, la clave del aviso (vacía = rechazo silencioso, para mobs). */
    @Nullable
    private String denyReason(LivingEntity e) {
        if (level == null) return "";
        KiEnergyType type = typeOf(e);
        if (type == null) return "messages.zenkai.ki_chamber.no_energy";
        KiEnergyType inTank = tankType();
        if (inTank != null && inTank != type) return "messages.zenkai.ki_chamber.wrong_fluid";
        if (tank.getSpace() <= 0) return "messages.zenkai.ki_chamber.full";
        if (e instanceof ServerPlayer sp) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            if (att.getKiCurrent() <= reserve(att)) {
                // Forzar existe para saltarse la reserva. Con ki 0 sigue valiendo: la máquina pasa a funcionar con la vida.
                if (!forceSetting) return "messages.zenkai.ki_chamber.low_ki";
                if (att.getBody() <= 1 && att.getKiCurrent() <= 0) return "messages.zenkai.ki_chamber.exhausted";
            }
            return null;
        }
        // Un mob que ya tiene el rebote no se vuelve a sacar (silencioso, como el de poca vida).
        if (e.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO)) return "";
        return e.getHealth() > 1f ? null : "";
    }

    private void begin(Session s, LivingEntity e) {
        s.done = false;
        s.charging = true;
        s.forcing = false;
        s.lifeWarned = false;
        s.kiDelivered = 0.0;
        s.form = null;
        if (e instanceof ServerPlayer sp && level != null) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            s.forcing = att.getKiCurrent() <= reserve(att);
            s.fullDraw = Math.max(1.0, att.pools().getRawEnergyMax() * (1.0 - ServerConfig.kiChamberReservePercent() / 100.0));
            s.form = formOf(sp);
        }
        s.drainedSomething = false;
        s.type = typeOf(e);
        s.kiCarry = s.mbCarry = s.bodyCarry = 0.0;
        s.bodySpent = 0;
        setGlow(s.type);
    }

    /** Devuelve al ocupante a su columna y mantiene la pose de cargar. Cada tick mientras está sujeto. */
    private void pin(Session s, LivingEntity e) {
        com.hmc.zenkai.feature.machine.MachineOccupant.keepSeated(e, s.seat(), facing());
        if (e instanceof ServerPlayer sp) {
            PlayerStatsAttachment.get(sp).setChargingKi(true);   // pose, aura y sonido; no recarga (KiChargeSystem)
        }
    }

    /**
     * Corta la carga de UN ocupante y le avisa. Se queda SENTADO y sin cargar hasta que terminen los demás: la puerta se
     * abre y salen todos juntos cuando no queda nadie trabajando (serverTick → {@link #release}). Un jugador que no quiera
     * esperar sale con un clic en la puerta (toggleDoor: se va solo él, por la puerta).
     */
    private void finish(Session s, @Nullable LivingEntity e, @Nullable String key) {
        ServerPlayer sp = e instanceof ServerPlayer p ? p : null;
        stopCharge(s, sp);
        if (sp != null && key != null) deny(sp, key);
        s.done = true;
        if (sp != null) PlayerStatsAttachment.get(sp).setChargingKi(false);
        markDirty();
    }

    /** ¿Hay ocupantes y han terminado todos? (nadie cargando ni a la espera de que se cierre la puerta) */
    private boolean allDone() {
        if (sessions.isEmpty()) return false;
        for (Session s : sessions) if (!s.done) return false;
        return true;
    }

    /**
     * Saca a UN ocupante ya: corta, lo suelta y lo pone fuera, delante de la puerta (mini teletransporte, ChamberDoor
     * #exitThroughDoor), sin abrirla. Para quien crece dentro o se va él solo con otros dentro.
     */
    private void eject(Session s) {
        LivingEntity e = occupantEntity(s);
        endSession(s);
        exitThroughDoor(e);
    }

    /** Pone fuera por la puerta a quien siga dentro del volumen de la cámara (si ya salió por su cuenta, nada). */
    private void exitThroughDoor(@Nullable LivingEntity e) {
        if (e == null || !e.isAlive() || !(level instanceof ServerLevel sl) || !insideColumn(e)) return;
        com.hmc.zenkai.feature.chamber.ChamberDoor.exitThroughDoor(sl, chamberBox(), facing(), e);
    }

    /** Libera a TODOS los de dentro: salen por la puerta y se abre. */
    public void release() {
        java.util.List<LivingEntity> out = new java.util.ArrayList<>();
        for (Session s : sessions) { LivingEntity e = occupantEntity(s); if (e != null) out.add(e); }
        endAllSessions();
        for (LivingEntity e : out) exitThroughDoor(e);
        setOpen(true);
    }

    /** Cierra cada sesión sin tocar la puerta. */
    public void endAllSessions() {
        for (Session s : java.util.List.copyOf(sessions)) endSession(s);
    }

    /** Cierra la sesión de ese ocupante, si está dentro (desconexión: KiChamberSessions). */
    public void endSession(UUID id) {
        Session s = sessionOf(id);
        if (s != null) endSession(s);
    }

    /**
     * Cierra una sesión: corta la carga y suelta al ocupante. No toca la puerta ni lo mueve. El liberado queda en
     * «ignored» para que la puerta no lo vuelva a atrapar en el mismo tick en que se abre.
     */
    private void endSession(Session s) {
        if (!sessions.contains(s)) return;
        LivingEntity e = occupantEntity(s);
        ServerPlayer sp = e instanceof ServerPlayer p ? p : null;
        // Si se fue a otra dimensión ya no está en este nivel, pero el rebote le llega igual.
        ServerPlayer away = sp == null && level instanceof ServerLevel sl
                ? sl.getServer().getPlayerList().getPlayer(s.id) : null;
        stopCharge(s, sp != null ? sp : away);
        if (e != null) com.hmc.zenkai.feature.machine.MachineOccupant.free(e);
        if (sp != null) PlayerStatsAttachment.get(sp).setChargingKi(false);
        KiChamberSessions.leave(s.id);
        ignored.add(s.id);
        sessions.remove(s);
        markDirty();
    }

    @Nullable
    private LivingEntity occupantEntity(Session s) {
        if (!(level instanceof ServerLevel sl)) return null;
        return sl.getEntity(s.id) instanceof LivingEntity e ? e : null;
    }

    // ── Botones del menú ─────────────────────────────────────────────────────

    /** Ajuste «Forzar». Es de la máquina: lo toca quien tenga la pantalla abierta. */
    public void toggleForce() {
        forceSetting = !forceSetting;
        markDirty();
    }

    /**
     * Vacía el tanque de ki (botón de la papelera). Sirve para quitar un tipo que no se quiere: con
     * el tanque lleno de Base no se puede cargar Super, y no hay otra salida que el conversor.
     * El ki se pierde: no devuelve nada ni al jugador ni al búfer de FE.
     */
    public void dumpTank() {
        if (tank.isEmpty()) return;
        tank.setFluid(FluidStack.EMPTY);
        markDirty();
    }

    /** Ajuste «Convertir a FE». */
    public void toggleConvert() {
        convert = !convert;
        markDirty();
    }

    /** Segundos de rebote por una carga entera (del 100 % a la reserva). Proporcional a lo entregado. */
    public static final int REBOUND_FULL_SECONDS = 90;
    /** Segundos extra por entregar el 100 % de la vida forzando. */
    public static final int REBOUND_LIFE_SECONDS = 300;
    /** Tope acumulado: 10 min. */
    public static final int REBOUND_MAX_TICKS = 12_000;

    /** Corta la carga; si llegó a drenar algo, quien la daba se lleva su rebote. */
    private void stopCharge(Session s, @Nullable ServerPlayer sp) {
        if (!s.charging) return;
        s.charging = false;
        s.forcing = false;
        s.lastMbPerSecond = 0;
        if (s.drainedSomething) {
            if (sp != null) applyRebound(s, sp);
            else if (occupantEntity(s) instanceof Mob m) applyMobRebound(m);
        }
        s.bodySpent = 0;
        s.kiDelivered = 0.0;
        s.drainedSomething = false;
        s.type = null;
        s.form = null;
        if (!anyCharging()) setGlow(null);   // con otro ocupante cargando, la cámara sigue encendida
    }

    /**
     * «Genes rebrotando»: suma a lo que quede un tiempo proporcional al ki entregado, más el extra por la vida, con tope.
     * Con «Genes estabilizados» (vacuna) lo que suma esta carga se divide entre 2. Los debuffs de ki y stamina máximos se
     * ponen al instante, sin esperar al siguiente segundo de RegenSystem.
     */
    private void applyRebound(Session s, ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        double seconds = REBOUND_FULL_SECONDS * (s.kiDelivered / s.fullDraw)
                + REBOUND_LIFE_SECONDS * ((double) s.bodySpent / Math.max(1, att.getBodyMax()));
        long ticks = Math.round(seconds * 20.0);
        if (ticks <= 0) return;
        if (sp.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_ESTABILIZADOS)) {
            sp.removeEffect(com.hmc.zenkai.registry.ModEffects.GENES_ESTABILIZADOS);
            ticks = Math.max(1, ticks / 2);
        }
        var cur = sp.getEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
        long left = cur == null ? 0 : cur.getDuration();
        long total = Math.max(left, Math.min(REBOUND_MAX_TICKS, left + ticks));
        sp.removeEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
        sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO, (int) total, 0, false, true, true));
        att.pools().setRebound(true);
        com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp,
                com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.GENES_REBOUND);
        // Logro oculto: el tope no sale de un solo forzado (≈7 min como mucho); hay que curarse y volver a entrar.
        if (total >= REBOUND_MAX_TICKS) {
            com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp,
                    com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.GENES_LIMIT);
        }
    }

    /** Rebote del MOB: no cría (KiChamberBreeding) ni se vuelve a extraer, y se cura poco a poco. La vacuna lo acorta a la mitad. */
    private void applyMobRebound(Mob m) {
        int ticks = MOB_REBOUND_TICKS;
        if (m.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_ESTABILIZADOS)) {
            m.removeEffect(com.hmc.zenkai.registry.ModEffects.GENES_ESTABILIZADOS);
            ticks /= 2;
        }
        m.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO, ticks, 0, false, true, true));
        if (m instanceof Animal an) an.resetLove();
    }

    /** Rechazo: aviso de error (P6.1), visible con la pantalla de la cámara abierta. */
    private static boolean deny(ServerPlayer sp, String key) {
        com.hmc.zenkai.feature.notice.NoticePacket.send(sp, Component.translatable(key));
        return false;
    }

    private static double reserve(PlayerStatsAttachment att) {
        // Sobre el máximo SIN rebote: si bajara con él, recién llegado a la reserva se podría volver a entrar a sacar más.
        return att.pools().getRawEnergyMax() * ServerConfig.kiChamberReservePercent() / 100.0;
    }

    private static ResourceLocation formOf(Player p) {
        PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        return form.getFormId();
    }

    // ── Tick ─────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  KiContainmentChamberBlockEntity be) {
        // Multibloque: la pieza suelta intenta formarse; solo el guía de una cámara formada trabaja.
        if (!com.hmc.zenkai.feature.chamber.ChamberFormation.tick(be) || !be.isChamberLeader()) return;
        be.upgrades.dropSpill(level, pos);   // lo que no encajó al cargar una cámara con la distribución vieja
        be.applyUpgradeLimits();
        be.drainFluidSlot();
        be.syncBait();

        int tankBefore = be.tank.getFluidAmount();
        for (Session s : java.util.List.copyOf(be.sessions)) {
            if (!be.sessions.contains(s)) continue;   // una sesión anterior de este tick la cerró (sobrecarga)
            LivingEntity e = be.occupantEntity(s);
            if (!be.sessionValid(e)) {
                be.endSession(s);            // murió, se fue o se desconectó: la puerta se queda como está
            } else if (!be.stillFits(s, e)) {
                // Creció dentro (una forma más grande, otro mod, una cría que se hace adulta): sale por la puerta.
                // Decisión del usuario (2026-12-09): sacarlo antes que buscarle otro hueco. Con más gente dentro la
                // puerta sigue cerrada (solo se abre cuando terminan todos); si era el último, se abre.
                if (e instanceof ServerPlayer sp) deny(sp, "messages.zenkai.ki_chamber.outgrew");
                be.eject(s);
                if (be.sessions.isEmpty()) be.setOpen(true);
            } else if (s.done) {
                // Terminó: sentado y quieto hasta que acaben los demás (sin pose de cargar).
                com.hmc.zenkai.feature.machine.MachineOccupant.keepSeated(e, s.seat(), be.facing());
            } else if (s.waiting) {
                // Fijado a la espera de que se cierre la puerta: se queda en su columna, sin cargar ni pose de cargar.
                com.hmc.zenkai.feature.machine.MachineOccupant.keepSeated(e, s.seat(), be.facing());
                if (++s.waitTicks > WAIT_TIMEOUT_TICKS) be.eject(s);   // nadie cerró: se le suelta, por la puerta
            } else {
                be.pin(s, e);
                if (e instanceof ServerPlayer p) be.tickCharge(s, p);
                else be.tickMob(s, e);
            }
        }
        // Han terminado TODOS: salen por la puerta y se abre (nunca antes, aunque alguno acabe pronto).
        if (!be.isOpen() && be.allDone()) be.release();
        if (be.isOpen()) {
            be.holdArrivals();
            be.autoClose();
            if (be.hasBait() && level.getGameTime() % LURE_PERIOD == 0) be.lureAnimals();
        } else {
            be.autoCloseTicks = 0;
        }
        if (!be.ignored.isEmpty() && level instanceof ServerLevel sl) {
            be.ignored.removeIf(id -> !(sl.getEntity(id) instanceof Entity ig) || !be.insideColumn(ig));
        }
        be.tickHeat();

        be.history.add(HISTORY_KI, be.tank.getFluidAmount() - tankBefore);

        be.tickConvert();
        be.history.add(HISTORY_FE, be.lastFePerTick);
        be.history.tick();
        be.chargeBattery();
        be.pushToNeighbours(level, pos);
        com.hmc.zenkai.feature.sideconfig.Ports.serverTick(be);
        be.tickMonitor(level);
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
    }

    /** ¿Sigue cabiendo en su cuadrado y en la cámara? El que entró con correa no se mira (entró «aunque no quepa»). */
    private boolean stillFits(Session s, LivingEntity e) {
        if (s.leashed) return true;
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        if (g == null) return true;
        int side = (int) Math.round(Math.sqrt(s.columns.size()));
        return com.hmc.zenkai.feature.chamber.ChamberGroup.footprint(e) <= side && e.getBbHeight() <= g.height() + 0.01;
    }

    private boolean sessionValid(@Nullable LivingEntity e) {
        return e != null && e.isAlive() && level != null && e.level() == level && insideColumn(e);
    }

    /** Un tick de extracción a un mob: vida → Ki Base, con suelo en 1 de vida. */
    private void tickMob(Session s, LivingEntity e) {
        if (!s.charging) return;
        int space = tank.getSpace();
        float hp = e.getHealth();
        KiEnergyType inTank = tankType();
        if (space <= 0 || hp <= 1f || (inTank != null && inTank != KiEnergyType.BASE)) {
            finish(s, e, null);
            return;
        }
        double perSecond = e.getMaxHealth() * ServerConfig.kiChamberMobHealthPercent() / 100.0;
        float drain = (float) Math.min(hp - 1f, perSecond / 20.0);
        e.setHealth(hp - drain);
        if (drain > 0f) s.drainedSomething = true;
        s.mbCarry += drain * ServerConfig.kiChamberMbPerMobHealth();
        int mb = (int) s.mbCarry;
        s.mbCarry -= mb;
        if (mb > 0) {
            tank.fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), Math.min(mb, space)),
                    IFluidHandler.FluidAction.EXECUTE);
        }
        s.lastMbPerSecond = (int) Math.round(perSecond * ServerConfig.kiChamberMbPerMobHealth());
        markDirty();
    }

    /** Un tick de carga de ese jugador. Público para los gametests, que no tienen un menú abierto de verdad. */
    public void tickCharge(ServerPlayer sp) {
        Session s = sessionOf(sp.getUUID());
        if (s != null) tickCharge(s, sp);
    }

    private void tickCharge(Session s, ServerPlayer sp) {
        if (!s.charging || level == null || s.type == null) return;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);

        // Cambió de forma a mitad: se corta, no se convierte.
        if (!formOf(sp).equals(s.form)) {
            finish(s, sp, "messages.zenkai.ki_chamber.form_changed");
            return;
        }

        // Alguien metió por tubería otro tipo de Ki con el tanque vacío: no se mezclan.
        KiEnergyType inTank = tankType();
        if (inTank != null && inTank != s.type) {
            finish(s, sp, "messages.zenkai.ki_chamber.wrong_fluid");
            return;
        }

        int space = tank.getSpace();
        if (space <= 0) {                       // tanque lleno
            finish(s, sp, "messages.zenkai.ki_chamber.full");
            return;
        }

        double want = att.getKiPool() * ServerConfig.kiChamberChargePercent() / 100.0 / 20.0;
        if (!s.forcing && att.getKiCurrent() - reserve(att) <= 0) {
            // Reserva alcanzada. Con el ajuste Forzar la carga SIGUE: primero el ki que queda y después la vida.
            if (forceSetting && (att.getBody() > 1 || att.getKiCurrent() > 0)) {
                s.forcing = true;
            } else {
                finish(s, sp, "messages.zenkai.ki_chamber.cooldown_started");
                return;
            }
        }
        double available;
        if (s.forcing) {
            // Forzar, fase 1: el ki baja hasta 0 sin coste de vida. Fase 2 (ki a 0): la máquina sigue con
            // el body, que se convierte en Ki y se detiene en 1 sin matar (con ki 0 la máquina pararía
            // igualmente, así que cobrar vida mientras queda ki no tenía sentido).
            available = att.getKiCurrent();
            if (available <= 0) {
                if (att.getBody() <= 1) {
                    finish(s, sp, "messages.zenkai.ki_chamber.exhausted");
                    return;
                }
                if (!s.lifeWarned) {
                    s.lifeWarned = true;
                    deny(sp, "messages.zenkai.ki_chamber.life");
                }
                int bodyMax = Math.max(1, att.getBodyMax());
                s.bodyCarry += bodyMax * ServerConfig.kiChamberForceBodyDrain() / 100.0 / 20.0;
                int bodyDrain = (int) Math.min(s.bodyCarry, att.getBody() - 1);
                if (bodyDrain > 0) {
                    s.bodyCarry -= bodyDrain;
                    att.setBody(att.getBody() - bodyDrain);
                    s.bodySpent += bodyDrain;
                    // Un punto de body vale lo que un bodyMax-ésimo del pool de ki: mismo ritmo que la carga normal.
                    s.mbCarry += bodyDrain * ((double) att.getKiPool() / bodyMax) * ServerConfig.kiChamberMbPerKi();
                    int mb = (int) s.mbCarry;
                    s.mbCarry -= mb;
                    s.drainedSomething = true;
                    if (mb > 0) {
                        int filled = tank.fill(new FluidStack(s.type.fluid().source().get(), Math.min(mb, space)),
                                IFluidHandler.FluidAction.EXECUTE);
                        if (filled > 0 && glowType != s.type.ordinal()) setGlow(s.type);
                    }
                }
                s.lastMbPerSecond = (int) Math.round(att.getKiPool() * ServerConfig.kiChamberForceBodyDrain() / 100.0
                        * ServerConfig.kiChamberMbPerKi());
                markDirty();
                return;
            }
        } else {
            available = att.getKiCurrent() - reserve(att);
        }

        s.kiCarry += Math.min(want, available);
        int kiDrain = (int) Math.min(s.kiCarry, available);
        if (kiDrain <= 0) { s.lastMbPerSecond = mbPerSecond(want); return; }

        s.mbCarry += kiDrain * ServerConfig.kiChamberMbPerKi();
        int mb = (int) s.mbCarry;
        s.mbCarry -= mb;
        s.kiCarry -= kiDrain;
        att.addKi(-kiDrain);
        s.kiDelivered += kiDrain;
        s.drainedSomething = true;
        if (mb > 0) {
            int filled = tank.fill(new FluidStack(s.type.fluid().source().get(), Math.min(mb, space)),
                    IFluidHandler.FluidAction.EXECUTE);
            if (filled > 0 && glowType != s.type.ordinal()) setGlow(s.type);
        }
        s.lastMbPerSecond = mbPerSecond(want);
        markDirty();
    }

    private static int mbPerSecond(double kiPerTick) {
        return (int) Math.round(kiPerTick * 20.0 * ServerConfig.kiChamberMbPerKi());
    }

    /** Conversor: mB del tanque → FE, con la tasa del tipo y el tope por tick. */
    private void tickConvert() {
        lastFePerTick = 0;
        if (!convert || tank.isEmpty()) return;
        KiEnergyType type = tankType();
        if (type == null) return;
        var step = com.hmc.zenkai.feature.kichamber.KiConversion.step(
                Math.min(feMaxPerTick(), energy.space()), type.fePerMb(), feCarry, tank.getFluidAmount());
        if (step.fe() <= 0 && step.mb() <= 0) return;
        if (step.mb() > 0) tank.drain(step.mb(), IFluidHandler.FluidAction.EXECUTE);
        feCarry = step.carry();
        lastFePerTick = energy.generate(step.fe());
        markDirty();
    }

    /** Carga la batería de la ranura con el búfer, al ritmo de la máquina y al que acepte la batería. */
    private void chargeBattery() {
        ItemStack battery = upgrades.getStackInSlot(SLOT_BATTERY);
        if (CreativeEnergyTankBlockEntity.isInfinite(battery)) {   // esta ranura carga baterías; el tanque infinito hace lo contrario
            if (energy.space() > 0) { energy.generate(Math.min(feMaxPerTick(), energy.space())); markDirty(); }
            return;
        }
        if (battery.isEmpty() || energy.getEnergyStored() <= 0) return;
        IEnergyStorage cell = battery.getCapability(Capabilities.EnergyStorage.ITEM);
        if (cell == null || !cell.canReceive()) return;
        int accepted = cell.receiveEnergy(Math.min(feMaxPerTick(), energy.getEnergyStored()), false);
        if (accepted > 0) {
            energy.extractEnergy(accepted, false);
            markDirty();
        }
    }

    // ── Sobrecarga ───────────────────────────────────────────────────────────

    /**
     * Sube el calor mientras se carga un tipo sin tolerancia y lo baja el resto del tiempo (a la
     * mitad de ritmo: enfriar cuesta el doble que calentar). Avisos por tramos y, al tope, explosión.
     */
    private void tickHeat() {
        if (level == null) return;
        double step = HEAT_MAX / (ServerConfig.kiChamberOverloadSeconds() * 20.0);
        // Calienta si CUALQUIER ocupante carga un tipo sin tolerancia (el calor es de la máquina, uno solo).
        boolean heating = false;
        for (Session s : sessions) if (s.charging && s.type != null && !tolerates(s.type)) { heating = true; break; }
        if (!heating) {
            if (heat > 0.0) { heat = Math.max(0.0, heat - step * 0.5); markDirty(); }
            return;
        }
        heat = Math.min(HEAT_MAX, heat + step);
        markDirty();

        long t = level.getGameTime();
        if (level instanceof ServerLevel sl && t % 5 == 0) {
            // Humo desde el primer momento, más denso cuanto más caliente.
            int count = 1 + (int) (heat / 20.0);
            AABB b = chamberBox();
            sl.sendParticles(heat >= HEAT_ALARM ? net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE
                            : net.minecraft.core.particles.ParticleTypes.SMOKE,
                    b.getCenter().x, b.maxY + 0.05, b.getCenter().z,
                    count, 0.25 * b.getXsize(), 0.05, 0.25 * b.getZsize(), 0.01);
        }
        if (heat >= HEAT_ALARM && t % 10 == 0) {
            // Alarma cada vez más aguda, y el aviso en la action bar de cada jugador de dentro.
            float pitch = 0.8f + (float) ((heat - HEAT_ALARM) / (HEAT_MAX - HEAT_ALARM)) * 1.0f;
            level.playSound(null, worldPosition, com.hmc.zenkai.registry.ModSounds.CHAMBER_ALARM.get(),
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.9f, pitch);
            for (ServerPlayer sp : occupantPlayers()) {
                sp.displayClientMessage(Component.translatable("messages.zenkai.ki_chamber.overload",
                        (int) Math.round(heat)).withStyle(net.minecraft.ChatFormatting.RED), true);
            }
        }
        if (heat >= HEAT_MAX) {
            overload(null, com.hmc.zenkai.registry.ModGameRules.kiOverloadGriefing(level.getServer()));
        }
    }

    /** Los jugadores sujetos ahora mismo en esta cámara (cargados en este nivel). */
    private java.util.List<ServerPlayer> occupantPlayers() {
        java.util.List<ServerPlayer> out = new java.util.ArrayList<>();
        for (Session s : sessions) if (occupantEntity(s) instanceof ServerPlayer sp) out.add(sp);
        return out;
    }

    /**
     * La explosión de sobrecarga. Pagan (vida escrita en el pool, suelo en 1) los JUGADORES de dentro y {@code charger}
     * si se pasa. Público para los gametests (que pasan grief=false: una explosión que rompe bloques se llevaría por
     * delante las parcelas de los tests vecinos).
     */
    public void overload(@Nullable ServerPlayer charger, boolean grief) {
        if (level == null) return;
        heat = 0.0;
        tank.setFluid(FluidStack.EMPTY);
        java.util.Set<ServerPlayer> paying = new java.util.LinkedHashSet<>(occupantPlayers());
        if (charger != null) paying.add(charger);
        for (Session s : java.util.List.copyOf(sessions)) {
            stopCharge(s, occupantEntity(s) instanceof ServerPlayer p ? p : null);   // lo entregado deja su rebote
        }
        release();

        for (ServerPlayer p : paying) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
            int loss = (int) Math.round(att.getBodyMax() * ServerConfig.kiChamberOverloadBodyPercent() / 100.0);
            att.setBody(Math.max(1, att.getBody() - loss));
            deny(p, "messages.zenkai.ki_chamber.exploded");
        }

        float power = (float) ServerConfig.kiChamberOverloadPower();
        if (power <= 0f) return;
        // Quien estaba dentro ya pagó arriba, con suelo en 1: se le excluye del daño normal para que
        // la explosión no pueda matarlo según la armadura que lleve.
        net.minecraft.world.level.ExplosionDamageCalculator calc = new net.minecraft.world.level.ExplosionDamageCalculator() {
            @Override
            public boolean shouldDamageEntity(@NotNull net.minecraft.world.level.Explosion explosion,
                                              @NotNull net.minecraft.world.entity.Entity entity) {
                return !paying.contains(entity);
            }
        };
        Vec3 c = chamberBox().getCenter();
        level.explode(null, level.damageSources().explosion(null, null), calc, c.x, c.y, c.z,
                power, false, grief ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
    }
    /** Suelta mejoras y batería al romper el bloque. Vacía las ranuras además de soltar. */
    public void dropContents() {
        if (level == null) return;
        upgrades.dropSpill(level, worldPosition);
        if (!fluidSlot.getStackInSlot(0).isEmpty()) {
            net.minecraft.world.level.block.Block.popResource(level, worldPosition, fluidSlot.getStackInSlot(0));
            fluidSlot.setStackInSlot(0, ItemStack.EMPTY);
        }
        for (int i = 0; i < UPGRADE_SLOTS; i++) {
            ItemStack stack = upgrades.getStackInSlot(i);
            if (!stack.isEmpty()) {
                net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack);
                upgrades.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
    }

    /** Reparte FE a los vecinos de CADA pieza de la cámara (misma lógica que el generador). */
    private void pushToNeighbours(Level level, BlockPos pos) {
        if (energy.getEnergyStored() <= 0) return;
        int budget = feMaxPerTick();
        com.hmc.zenkai.feature.chamber.ChamberGroup g = group();
        java.util.List<BlockPos> from = new java.util.ArrayList<>();
        if (g == null) from.add(pos);
        else for (com.hmc.zenkai.feature.chamber.ChamberPiece m : g.members()) from.add(m.self().getBlockPos());
        for (BlockPos fp : from) {
            if (budget <= 0) return;
            for (Direction dir : Direction.values()) {
                if (budget <= 0 || energy.getEnergyStored() <= 0) return;
                BlockPos to = fp.relative(dir);
                if (to.equals(pos) || (g != null && g.contains(to))) continue;   // otra pieza de la misma cámara
                if (!ejectsTo(Channel.ENERGY, dir)) continue;
                IEnergyStorage target = level.getCapability(
                        Capabilities.EnergyStorage.BLOCK, to, dir.getOpposite());
                if (target == null || !target.canReceive()) continue;
                int accepted = target.receiveEnergy(Math.min(budget, energy.getEnergyStored()), false);
                if (accepted > 0) {
                    energy.extractEnergy(accepted, false);
                    budget -= accepted;
                    markDirty();
                }
            }
        }
    }

    // ── Menú ─────────────────────────────────────────────────────────────────

    @Override
    public @NotNull Component getDisplayName() {
        // Título CORTO para la placa de cabecera (8..140 px): el nombre entero del bloque en mayúsculas
        // y negrita se salía de la placa y pisaba el piloto.
        return Component.translatable("screen.zenkai.ki_chamber.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new KiChamberMenu(id, inv, this);
    }

    // ── Persistencia y sincronización ────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        feCarry = Math.max(0, tag.getInt("FeCarry"));
        super.loadAdditional(tag, reg);
        chamberManual = tag.getBoolean("ChamberManual");
        machineLock.load(tag);
        portConfig.load(tag);
        // El paquete de bloque trae SOLO GlowType (ver getUpdateTag): cada lectura tolera que falte el resto.
        if (tag.contains("Tank")) tank.readFromNBT(reg, tag.getCompound("Tank"));
        if (tag.contains("Energy")) energy.load(tag);
        if (tag.contains("Convert")) convert = tag.getBoolean("Convert");
        if (tag.contains("Force")) forceSetting = tag.getBoolean("Force");
        graphView = tag.getBoolean("GraphView");
        if (tag.contains("Upgrades")) upgrades.deserializeNBT(reg, tag.getCompound("Upgrades"));
        if (tag.contains("FluidSlot")) fluidSlot.deserializeNBT(reg, tag.getCompound("FluidSlot"));
        if (tag.contains("Heat")) heat = tag.getDouble("Heat");
        glowType = tag.contains("GlowType") ? tag.getInt("GlowType") : -1;
        if (!tag.contains("Upgrades")) {   // paquete de bloque (cliente): solo trae los cebos, para dibujarlos en el suelo
            net.minecraft.nbt.ListTag list = tag.getList("Baits", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int i = 0; i < BAIT_SLOTS; i++) {
                upgrades.setStackInSlot(SLOT_BAIT + i,
                        i < list.size() ? ItemStack.parseOptional(reg, list.getCompound(i)) : ItemStack.EMPTY);
            }
        }
        if (tag.contains("MonPct")) {   // solo en el paquete de bloque (cliente)
            monitorPct = tag.getInt("MonPct");
            monitorType = tag.getInt("MonType");
            int[] plan = tag.getIntArray("MonPlan");
            monitorPlan = java.util.Arrays.copyOf(plan, com.hmc.zenkai.feature.chamber.CupoView.CELLS);
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        if (feCarry > 0) tag.putInt("FeCarry", feCarry);
        super.saveAdditional(tag, reg);
        if (chamberManual) tag.putBoolean("ChamberManual", true);
        machineLock.save(tag);
        portConfig.save(tag);
        // Regla de las partes (ChamberPiece): formada, cada pieza (el guía también) guarda SU parte del total del guía.
        com.hmc.zenkai.feature.chamber.ChamberGroup g = chamberGroup;
        if (g != null && g.valid() && g.leader() instanceof KiContainmentChamberBlockEntity l) {
            int n = g.size(), i = Math.max(0, g.indexOf(this));
            int mb = com.hmc.zenkai.feature.chamber.ChamberGroup.share(l.tank.getFluidAmount(), n, i);
            FluidTank part = new FluidTank(Integer.MAX_VALUE);
            if (mb > 0) part.setFluid(l.tank.getFluid().copyWithAmount(mb));
            tag.put("Tank", part.writeToNBT(reg, new CompoundTag()));
            tag.putInt("Energy", com.hmc.zenkai.feature.chamber.ChamberGroup.share(l.energy.get(), n, i));
        } else {
            tag.put("Tank", tank.writeToNBT(reg, new CompoundTag()));
            energy.save(tag);
        }
        tag.putBoolean("Convert", convert);
        tag.putBoolean("Force", forceSetting);
        tag.putBoolean("GraphView", graphView);
        tag.put("Upgrades", upgrades.serializeNBT(reg));
        tag.put("FluidSlot", fluidSlot.serializeNBT(reg));
        tag.putDouble("Heat", heat);
        // GlowType NO se guarda: al recargar no hay sesión, así que la cámara arranca apagada.
    }

    @Override
    public @NotNull CompoundTag getUpdateTag(HolderLookup.@NotNull Provider reg) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("GlowType", glowType);
        if (hasBait()) {   // el cliente los dibuja en el suelo; la posición en la lista es la de la ranura
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (ItemStack b : baits()) list.add(b.isEmpty() ? new CompoundTag() : b.save(reg));
            tag.put("Baits", list);
        }
        // Monitor (P6.5): el % se calcula aquí y no se lee de monitorPct, para que un jugador que carga el chunk lo vea
        // aunque el servidor aún no haya mandado nada.
        tag.putInt("MonPct", monitorPercent(tank.getFluidAmount(), tank.getCapacity()));
        KiEnergyType t = tankType();
        tag.putInt("MonType", t == null ? -1 : t.ordinal());
        tag.putIntArray("MonPlan", computeMonitorPlan());
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** El chunk se descarga con alguien sujeto: se le suelta, o se quedaría inmóvil para siempre. */
    @Override
    public void onChunkUnloaded() {
        endAllSessions();
        com.hmc.zenkai.feature.chamber.ChamberFormation.pieceUnloaded(this);
        super.onChunkUnloaded();
    }

    /** Solo marca para guardar. Lo llaman el drenaje y el conversor, que corren cada tick. */
    private void markDirty() {
        if (level != null) level.blockEntityChanged(worldPosition);
    }

    /** Enciende o apaga el modelo: blockstate ACTIVE (animación) y tipo de brillo (paquete de bloque). */
    private void setGlow(@Nullable KiEnergyType type) {
        int next = type == null ? -1 : type.ordinal();
        if (level == null || level.isClientSide) { glowType = next; return; }
        boolean changed = glowType != next;
        glowType = next;
        BlockState st = getBlockState();
        boolean active = type != null;
        if (st.hasProperty(KiContainmentChamberBlock.ACTIVE)
                && st.getValue(KiContainmentChamberBlock.ACTIVE) != active) {
            level.setBlock(worldPosition, st.setValue(KiContainmentChamberBlock.ACTIVE, active), 3);
            com.hmc.zenkai.feature.machinesound.MachineSounds.CONTAINMENT.notifyChange(level, worldPosition, active);
        }
        if (changed) {
            markDirty();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    // ── GeckoLib ─────────────────────────────────────────────────────────────

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 5, state -> {
            BlockState st = getBlockState();
            boolean active = st.hasProperty(KiContainmentChamberBlock.ACTIVE)
                    && st.getValue(KiContainmentChamberBlock.ACTIVE);
            if (!active) return PlayState.STOP;
            int h = 1;   // alto de la cámara que se ve (cliente: solo estados de bloque)
            if (level != null && com.hmc.zenkai.content.block.ChamberBlock.isFormed(st)) {
                h = Math.max(1, Math.min(4, com.hmc.zenkai.content.block.ChamberBlock.sizeAt(level, com.hmc.zenkai.content.block.ChamberBlock.controllerPos(level, worldPosition))[1]));
            }
            return state.setAndContinue(CHARGING[h]);
        }));
        // Puerta: dos poses fijas; los 8 ticks de transición del controlador son el giro de las hojas.
        controllers.add(new AnimationController<>(this, "door", 8,
                state -> state.setAndContinue(isOpen() ? DOOR_OPEN : DOOR_CLOSED)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override
    public double getTick(Object object) {
        return this.level != null ? this.level.getGameTime() : 0;
    }

    // ── Solo para el arnés de capturas y los gametests ───────────────────────

    /** Fuerza en CLIENTE el tipo que brilla (client/dev/ScreenShots, modo «chamber»). No toca lógica. */
    public void devSetGlow(int typeOrdinal) { glowType = typeOrdinal; }


    /**
     * Arranca una carga sin puerta ni teletransporte, con el ajuste Forzar que se pida. Devuelve
     * false si la cámara lo habría rechazado. Los tests llaman después a tickCharge.
     */
    public boolean testStartCharge(ServerPlayer sp, boolean force) {
        forceSetting = force;
        return testStart(sp);
    }

    /** Lo mismo con un mob; después se llama a testMobTick. */
    public boolean testStartMob(LivingEntity e) { return testStart(e); }

    private boolean testStart(LivingEntity e) {
        if (denyReason(e) != null) return false;
        Session s = sessionOf(e.getUUID());
        if (s == null) {
            if (sizeReason(e, false) != null) return false;
            s = new Session(e.getUUID(), squareFor(e, false));
            sessions.add(s);
        }
        begin(s, e);
        return true;
    }

    public void testMobTick(LivingEntity e) {
        Session s = sessionOf(e.getUUID());
        if (s != null) tickMob(s, e);
    }

    /**
     * Cierra la puerta como el clic y sienta a los de pie válidos (0.7.2: entrar ya no arranca solo, lo hace el cierre).
     * Se puede repetir con la puerta cerrada para sentar a los siguientes.
     */
    public void testDetect() { closeAndStart(null); }

    /** Un tick de «fijar al mob que entra» (puerta abierta). */
    public void testHoldArrivals() { holdArrivals(); }

    /** ¿Está fijado pero sin cargar, esperando a que se cierre la puerta? */
    public boolean testIsWaiting(LivingEntity e) { Session s = sessionOf(e.getUUID()); return s != null && s.waiting; }

    /** Un tick de la detección del cierre automático (cupo lleno de gente de pie). */
    public void testAutoCloseTick() { autoClose(); }

    /** Un tick de calor de sobrecarga; devuelve el calor resultante. */
    public double testHeatTick(ServerPlayer sp) {
        tickHeat();
        return heat;
    }

    /** Aplica los límites de las mejoras y carga la batería una vez. */
    public void testUpgradeTick() {
        applyUpgradeLimits();
        chargeBattery();
    }

    /** Un tick del conversor, para probar tasas y tope sin esperar al ticker del bloque. */
    public int testConvertTick() {
        tickConvert();
        return lastFePerTick;
    }
}
