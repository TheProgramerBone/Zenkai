package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.RecoveryTankMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.ChamberBlock;
import com.hmc.zenkai.feature.machine.MachineOccupant;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PoolHealing;
import com.hmc.zenkai.feature.recovery.RecoveryTankSessions;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ModFluids;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Tanque de recuperación (0.7.2; diseño §3.8 de pendientes-0.7.0, cifras aprobadas por el usuario el 2026-12-07). Sobre
 * {@link KiMachineBlockEntity} con su tanque filtrado a agua o agua curativa (no usa ki: sin tolerancia, sobrecarga ni
 * eficiencia de fluido) y solo dos mejoras, almacenamiento y batería.
 *
 * Con la puerta abierta, el JUGADOR que entra hasta el centro queda sentado y sujeto (MachineOccupant, lo mismo que la
 * cámara de contención) y la puerta se cierra. Mientras tenga FE y fluido se le cura body y stamina un % del máximo por
 * segundo: agua 4 %, agua curativa 8 %, ×1,5 con un cristal de Namek ardiendo (máximo 12 %). Lleno = la puerta se abre sola.
 *
 * Multibloque (0.7.2): un paciente por columna de la base; cada uno se sienta en la columna libre más al fondo y paga su
 * FE y su agua; la puerta se cierra sola cuando ya no queda columna libre y se abre cuando sale uno.
 *
 * Reglas decididas: entra de pie y uno por columna; un derribado no entra y si lo derriban dentro sale (el tanque NO toca
 * el sistema de derribo); los mobs no entran. Se gasta FE, agua y cristal SOLO curando (con el paciente lleno no se paga).
 * Desconectarse, descargar el chunk o romper el bloque cierran la sesión (RecoveryTankSessions), como en la cámara.
 */
public class RecoveryTankBlockEntity extends KiMachineBlockEntity implements com.hmc.zenkai.feature.chamber.ChamberPiece {

    // ── Multibloque (0.7.2, ChamberBlock / ChamberFormation; mismo esquema que la cámara de contención) ──
    @Nullable private com.hmc.zenkai.feature.chamber.ChamberGroup chamberGroup;
    private FluidStack releaseFluid = FluidStack.EMPTY;
    private int releaseFe;

    /** Colocada con la regla de armado por clic (ver ChamberPiece#chamberManual). Se guarda. */
    private boolean chamberManual;
    @Override protected com.hmc.zenkai.feature.sideconfig.PortSpec portSpec() { return com.hmc.zenkai.feature.sideconfig.PortSpec.RECOVERY; }

    @Override public boolean chamberManual() { return chamberManual; }
    @Override public void setChamberManual(boolean m) { chamberManual = m; setChanged(); }

    @Override public @Nullable com.hmc.zenkai.feature.chamber.ChamberGroup chamberGroup() { return chamberGroup; }
    @Override public void setChamberGroup(@Nullable com.hmc.zenkai.feature.chamber.ChamberGroup g) { chamberGroup = g; }
    @Override public @Nullable UUID chamberOwner() { return machineLock.owner(); }
    @Override public FluidStack chamberFluid() { return tank.getFluid(); }

    @Override
    public void chamberAbsorb(com.hmc.zenkai.feature.chamber.ChamberPiece member) {
        if (!(member instanceof RecoveryTankBlockEntity m) || level == null) return;
        if (!m.tank.isEmpty()) {
            int sum = tank.getFluidAmount() + m.tank.getFluidAmount();
            tank.setFluid(new FluidStack(m.tank.getFluid().getFluid(), sum));
            m.tank.setFluid(FluidStack.EMPTY);
        }
        energy.setStored(energy.get() + m.energy.get());
        m.energy.setStored(0);
        crystalTicks = Math.max(crystalTicks, m.crystalTicks);
        m.crystalTicks = 0;
        TransportBlockEntity.moveSlots(m.items, items, level, m.worldPosition);
        com.hmc.zenkai.feature.sideconfig.Ports.absorb(this, m);
        m.setChanged();
        setChanged();
    }

    @Override
    public void chamberDissolving() {
        endSession();
        releaseFluid = tank.getFluid().copy();
        releaseFe = energy.get();
    }

    @Override
    public void chamberRelease(com.hmc.zenkai.feature.chamber.ChamberPiece member, int index, int count, boolean successor) {
        if (!(member instanceof RecoveryTankBlockEntity m) || level == null) return;
        int mb = com.hmc.zenkai.feature.chamber.ChamberGroup.share(releaseFluid.getAmount(), count, index);
        m.tank.setFluid(mb > 0 ? releaseFluid.copyWithAmount(mb) : FluidStack.EMPTY);
        m.energy.setStored(com.hmc.zenkai.feature.chamber.ChamberGroup.share(releaseFe, count, index));
        if (successor && m != this) {
            TransportBlockEntity.moveSlots(items, m.items, level, m.worldPosition);
            com.hmc.zenkai.feature.sideconfig.Ports.handOver(this, m);
            m.crystalTicks = crystalTicks;
            m.machineLock.setMode(machineLock.mode());
        }
        m.setChanged();
    }

    @Override public void chamberFormed() { setChanged(); }

    /** Pieza suelta o sobrante: la telemetría lo dice (la de una cámara formada va al guía). */
    @Override
    public void telemetryExtras(java.util.List<Component> out) {
        if (!ChamberBlock.isFormed(getBlockState())) out.add(Component.translatable("telemetry.zenkai.extra.chamber_incomplete"));
    }

    @Override public void chamberDropContents() { if (level != null) dropContents(level, worldPosition); }

    @Override public boolean chamberHoldsContent() { return !tank.isEmpty() || energy.get() > 0; }

    /** Capacidad de tanque y búfer = la de la config × piezas / 2 (la 1x1x2 queda igual que antes). */
    @Override
    protected double extraCapacityFactor() {
        return (chamberGroup != null && chamberGroup.valid() ? chamberGroup.size() : 1) / 2.0;
    }

    private net.minecraft.core.Direction facing() {
        return chamberGroup != null ? chamberGroup.facing() : getBlockState().getValue(ChamberBlock.FACING);
    }

    private AABB chamberBox() {
        return chamberGroup != null ? chamberGroup.box() : new AABB(worldPosition);
    }

    /** Ranura del cristal de Namek (turbo opcional), tras las cinco de mejora de la base. */
    public static final int SLOT_CRYSTAL = UPGRADE_SLOTS;
    public static final int SLOTS = SLOT_CRYSTAL + 1;
    /** Mejoras que existen en este tanque (índices del handler de la base): almacenamiento y batería. */
    public static final int[] UPGRADES = { KiContainmentChamberBlockEntity.SLOT_STORAGE, SLOT_BATTERY };

    /** Cada cuántos ticks cura y cobra (como el agua curativa del mundo). */
    public static final int HEAL_INTERVAL = 10;

    public static final Limits LIMITS = new Limits(ServerConfig::recoveryTankFeCapacity,
            ServerConfig::recoveryTankMaxReceive, ServerConfig::recoveryTankTankCapacity);

    public static boolean validFor(int slot, ItemStack stack) {
        if (slot == KiContainmentChamberBlockEntity.SLOT_STORAGE || slot == SLOT_BATTERY) return upgradeValid(slot, stack);
        return slot == SLOT_CRYSTAL && stack.is(ModItems.NAMEK_CRYSTAL.get());
    }

    public static int slotLimit(int slot) {
        if (slot < UPGRADE_SLOTS) return upgradeLimit(slot);
        return 64;
    }

    /** Agua o agua curativa (fuente; la fluyente no entra en un tanque). */
    public static boolean acceptsFluid(FluidStack s) {
        return s.getFluid() == Fluids.WATER || s.getFluid() == ModFluids.HEALING_WATER.get();
    }

    /**
     * UN PACIENTE POR COLUMNA de la base (0.7.2, pieza 3 del plan de cámaras multibloque). Cada uno cura a su ritmo y
     * paga su FE y su agua (decisión del usuario 2026-12-09: el tanque cobra por cada paciente que está curando); el
     * cristal de Namek es de la máquina y arde una vez para todos.
     */
    private static final class Patient {
        final UUID id;
        /** Columnas que ocupa: una, o el cuadrado que pisa una forma grande (pieza 4). */
        final java.util.List<BlockPos> columns;
        /** Ticks curando en su sesión: marca cuándo se cobra el agua y cuándo se cura. Contador propio y no la hora
         *  del mundo, para que se pague y se cure por tiempo curando de verdad (y los gametests, que tickean seguido, cuadren). */
        int healTicks;
        boolean healing;
        /** Ya está curado del todo: espera dentro a que acaben los demás y se vacíe el tanque (ciclo de la máquina). */
        boolean healed;
        /** Mob fijado al entrar que espera a que se cierre la puerta (0.7.2): no cuenta para el ciclo hasta entonces. */
        boolean waiting;
        int waitTicks;

        Patient(UUID id, java.util.List<BlockPos> columns) { this.id = id; this.columns = java.util.List.copyOf(columns); }

        net.minecraft.world.phys.Vec3 seat() { return com.hmc.zenkai.feature.chamber.ChamberGroup.seatOf(columns); }
    }

    /**
     * CICLO DE LA MÁQUINA (0.7.2, decisión del usuario 2026-12-09): al cerrarse la puerta el tanque se LLENA del fluido
     * (se paga una vez, {@link #FILL_MB_PER_PIECE} por pieza), después CURA a todos y, cuando el último está curado, se
     * VACÍA, se abre la puerta y los pacientes salen. Es de la máquina y no de cada paciente porque la cavidad es una.
     */
    public enum Phase { IDLE, FILL, HEAL, DRAIN }

    /** Ticks que tarda en llenarse y en vaciarse (3 s); abortar con un clic vacía en {@link #FAST_DRAIN_TICKS}. */
    public static final int FILL_TICKS = 60, DRAIN_TICKS = 60, FAST_DRAIN_TICKS = 20;
    /** mB que cuesta llenar la cavidad, por pieza (la 1x1x2 = 2 piezas). Se consumen: el vaciado no los devuelve. */
    public static final int FILL_MB_PER_PIECE = 10;

    private Phase phase = Phase.IDLE;
    /** FILL: ticks llenando (solo cuenta una vez pagado el fluido). */
    private int phaseTicks;
    /** DRAIN: ticks que faltan. */
    private int drainLeft;
    private boolean fillPaid;
    /** Ticks seguidos con el cupo lleno de gente de pie y la puerta abierta (cierre automático). */
    private int autoCloseTicks;

    public Phase phase() { return phase; }

    // ── Nivel de fluido en el cristal (solo para el renderer; viaja en el paquete de bloque, no se guarda) ──
    private int syncedKey = -1;
    /** Servidor y cliente: 0 vacío, 1 subiendo, 2 lleno, 3 bajando. */
    private int cycleCode;
    private long cycleStart;
    private int cycleLen = 1;
    private String cycleFluid = "";

    /** Fracción de altura llena (0..1) en este instante; el cliente la interpola con la hora del mundo. */
    public float fluidFraction(float partialTick) {
        if (level == null) return 0f;
        float t = (level.getGameTime() - cycleStart + partialTick) / Math.max(1, cycleLen);
        return switch (cycleCode) {
            case 1 -> Math.min(1f, Math.max(0f, t));
            case 2 -> 1f;
            case 3 -> Math.min(1f, Math.max(0f, 1f - t));
            default -> 0f;
        };
    }

    public String cycleFluidId() { return cycleFluid; }

    // ── Tira de luz de la puerta (maqueta 04 del cupo, 2026-12-09): viaja en el paquete de bloque ──
    public static final int DOOR_OFF = 0, DOOR_FREE = 1, DOOR_STANDING = 2, DOOR_WORKING = 3;
    /** Servidor: lo último mandado; cliente: lo recibido. */
    private int doorLight = DOOR_OFF;

    /** Cliente: color que toca en la tira (DOOR_*). */
    public int doorLight() { return doorLight; }

    /** Apagada (cerrada y vacía), libre y abierta, alguien de pie o fijado con la puerta abierta, trabajando (cerrada con gente). */
    private int computeDoorLight() {
        if (isOpen()) return !patients.isEmpty() || !standing().isEmpty() ? DOOR_STANDING : DOOR_FREE;
        return patients.isEmpty() ? DOOR_OFF : DOOR_WORKING;
    }

    /** Servidor, cada 5 ticks: si la tira cambió de color, reenvía el bloque. */
    private void tickDoorLight(Level level) {
        if (level.getGameTime() % 5 != 0) return;
        int now = computeDoorLight();
        if (now == doorLight) return;
        doorLight = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Si cambió el tramo del ciclo (vaciar, subir, lleno, bajar), avisa al cliente con su hora de inicio y su duración. */
    private void syncCycle() {
        if (level == null || level.isClientSide) return;
        int code = switch (phase) {
            case FILL -> fillPaid ? 1 : 0;
            case HEAL -> 2;
            case DRAIN -> 3;
            default -> 0;
        };
        if (code == syncedKey) return;
        syncedKey = code;
        cycleCode = code;
        cycleStart = level.getGameTime();
        cycleLen = code == 1 ? FILL_TICKS : code == 3 ? Math.max(1, drainLeft) : 1;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    public @NotNull CompoundTag getUpdateTag(HolderLookup.@NotNull Provider reg) {
        CompoundTag t = new CompoundTag();
        t.putInt("CycleCode", cycleCode);
        t.putLong("CycleStart", cycleStart);
        t.putInt("CycleLen", cycleLen);
        t.putString("CycleFluid", cycleFluid);
        t.putInt("DoorLight", level != null && !level.isClientSide ? computeDoorLight() : doorLight);
        return t;
    }

    @Override
    public void handleUpdateTag(@NotNull CompoundTag t, HolderLookup.@NotNull Provider reg) {
        cycleCode = t.getInt("CycleCode");
        cycleStart = t.getLong("CycleStart");
        cycleLen = Math.max(1, t.getInt("CycleLen"));
        cycleFluid = t.getString("CycleFluid");
        doorLight = t.getInt("DoorLight");
    }

    @Override
    public net.minecraft.network.protocol.@Nullable Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * El paquete de bloque NO pasa por handleUpdateTag: el onDataPacket por defecto de NeoForge llama a loadWithComponents
     * → loadAdditional, que no lee los Cycle*. Por eso el fluido del cristal nunca se veía subir ni bajar (solo al cargar el
     * chunk, cuando sí se usa handleUpdateTag). Tampoco conviene mandarlo a loadAdditional: con la etiqueta parcial, el
     * resto de la carga dejaría vacíos el tanque y el búfer del cliente.
     */
    @Override
    public void onDataPacket(net.minecraft.network.@NotNull Connection net,
                             net.minecraft.network.protocol.game.@NotNull ClientboundBlockEntityDataPacket pkt,
                             HolderLookup.@NotNull Provider reg) {
        handleUpdateTag(pkt.getTag(), reg);
    }

    /** mB de la llenada: 10 por pieza, mínimo 2 piezas (una suelta, en los gametests, paga como la 1x1x2). */
    public int fillCost() {
        return FILL_MB_PER_PIECE * Math.max(2, chamberGroup != null && chamberGroup.valid() ? chamberGroup.size() : 1);
    }

    private final java.util.List<Patient> patients = new java.util.ArrayList<>();
    /** Quien salió o fue rechazado no se vuelve a atrapar hasta que salga de la cámara (o se cierre a mano). */
    private final java.util.Set<UUID> ignored = new java.util.HashSet<>();
    /** Ticks de curación que le quedan al cristal que está «ardiendo». */
    private int crystalTicks;
    /** Ritmo actual en décimas de % por segundo (para la pantalla); 0 sin curar a nadie. */
    private int rateTenths;

    private boolean anyHealing() {
        for (Patient p : patients) if (p.healing) return true;
        return false;
    }

    @Nullable
    private Patient patientOf(UUID id) {
        for (Patient p : patients) if (p.id.equals(id)) return p;
        return null;
    }

    /** Columna libre más al fondo, o null si están todas ocupadas. Suelta (gametests sin formar), la propia pieza. */
    @Nullable
    private BlockPos freeColumn() {
        java.util.List<BlockPos> cols = chamberGroup != null ? chamberGroup.columnsRearFirst() : java.util.List.of(worldPosition);
        for (BlockPos c : cols) if (!taken(c)) return c;
        return null;
    }

    private boolean taken(BlockPos c) {
        for (Patient p : patients) if (p.columns.contains(c)) return true;
        return false;
    }

    /** Columnas para este paciente (pieza 4): el cuadrado libre más al fondo de su tamaño, o null. Suelta, la pieza. */
    @Nullable
    private java.util.List<BlockPos> squareFor(LivingEntity sp) {
        if (chamberGroup == null) return taken(worldPosition) ? null : java.util.List.of(worldPosition);
        return chamberGroup.freeSquare(com.hmc.zenkai.feature.chamber.ChamberGroup.footprint(sp), this::taken);
    }
    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case RecoveryTankMenu.D_FLAGS -> (anyHealing() ? RecoveryTankMenu.F_HEALING : 0)
                        | (phase == Phase.FILL ? RecoveryTankMenu.F_FILLING : 0)
                        | (phase == Phase.DRAIN ? RecoveryTankMenu.F_DRAINING : 0)
                        | (!patients.isEmpty() ? RecoveryTankMenu.F_OCCUPIED : 0)
                        | (crystalTicks > 0 ? RecoveryTankMenu.F_CRYSTAL : 0);
                case RecoveryTankMenu.D_RATE -> rateTenths;
                case RecoveryTankMenu.D_CRYSTAL_SECONDS -> (crystalTicks + 19) / 20;
                case RecoveryTankMenu.D_FLUID -> fluidKind();
                case RecoveryTankMenu.D_BODY_PCT -> occupantPercent(0, true);
                case RecoveryTankMenu.D_STAMINA_PCT -> occupantPercent(0, false);
                case RecoveryTankMenu.D_OCCUPANT_LO -> occupantEntityId(0) & 0xFFFF;
                case RecoveryTankMenu.D_OCCUPANT_HI -> (occupantEntityId(0) >>> 16) & 0xFFFF;
                case RecoveryTankMenu.D_COUNT -> patients.size();
                case RecoveryTankMenu.D_CUPO -> cupoUsed();
                case RecoveryTankMenu.D_CUPO_MAX -> chamberGroup != null ? chamberGroup.columnsRearFirst().size() : 1;
                case RecoveryTankMenu.D_PLAN_DOOR -> isOpen() ? 1 : 0;
                default -> i >= RecoveryTankMenu.D_PLAN ? cupoSnapshot()[i - RecoveryTankMenu.D_PLAN]
                        : i >= RecoveryTankMenu.D_EXTRA && i < RecoveryTankMenu.D_CUPO ? extraPatientData(i - RecoveryTankMenu.D_EXTRA) : sharedData(i);
            };
        }
        @Override public void set(int i, int v) { }
        @Override public int getCount() { return RecoveryTankMenu.DATA_SLOTS; }
    };

    public RecoveryTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RECOVERY_TANK.get(), pos, state, LIMITS, SLOTS, RecoveryTankBlockEntity::validFor,
                RecoveryTankBlockEntity::validFor, RecoveryTankBlockEntity::slotLimit, RecoveryTankBlockEntity::acceptsFluid);
    }

    public ContainerData containerData() { return data; }
    /** ¿Vacío? (ningún paciente dentro) */
    public boolean isFree() { return patients.isEmpty(); }
    public boolean isHealing() { return anyHealing(); }
    public int patientCount() { return patients.size(); }
    /** Foto del plano del cupo para la pantalla (ver CupoView). */
    private int[] cupoSnapshot() {
        java.util.List<com.hmc.zenkai.feature.chamber.CupoView.Occupant> occ = new java.util.ArrayList<>();
        for (Patient p : patients) {
            LivingEntity e = entityOf(p.id);
            occ.add(new com.hmc.zenkai.feature.chamber.CupoView.Occupant(p.columns, p.waiting, e == null ? -1 : e.getId()));
        }
        return com.hmc.zenkai.feature.chamber.CupoView.snapshot(chamberGroup, worldPosition, standingCount(), occ);
    }

    /** Columnas ocupadas por los pacientes (una forma grande ocupa varias). */
    public int cupoUsed() { int n = 0; for (Patient p : patients) n += p.columns.size(); return n; }
    public boolean isPatient(Player p) { return patientOf(p.getUUID()) != null; }
    /** Lo mismo para cualquier ser vivo (un mob también es paciente). */
    public boolean isPatient2(LivingEntity e) { return patientOf(e.getUUID()) != null; }
    public int crystalTicks() { return crystalTicks; }

    /** 0 vacío, 1 agua, 2 agua curativa (la base solo sabe leer fluidos de Ki en sharedData). */
    public int fluidKind() {
        Fluid f = tank.getFluid().getFluid();
        if (tank.isEmpty()) return 0;
        return f == ModFluids.HEALING_WATER.get() ? 2 : 1;
    }

    @Nullable
    private LivingEntity entityOf(UUID id) {
        if (!(level instanceof ServerLevel sl)) return null;
        if (sl.getEntity(id) instanceof LivingEntity e) return e;   // en este nivel (también el de los gametests)
        return sl.getServer().getPlayerList().getPlayer(id);
    }

    @Nullable
    private ServerPlayer playerOf(UUID id) {
        return entityOf(id) instanceof ServerPlayer sp ? sp : null;
    }

    /** El paciente número {@code index} (en orden de entrada) para la pantalla, o null. */
    @Nullable
    private LivingEntity occupantPlayer(int index) {
        return index >= patients.size() ? null : entityOf(patients.get(index).id);
    }

    private int occupantEntityId(int index) {
        LivingEntity sp = occupantPlayer(index);
        return sp == null ? -1 : sp.getId();
    }

    private int occupantPercent(int index, boolean body) {
        LivingEntity le = occupantPlayer(index);
        if (le == null) return -1;
        if (!(le instanceof ServerPlayer sp)) {   // un mob: solo tiene vida (la barra de stamina sale llena)
            return body ? Math.round(100f * le.getHealth() / Math.max(1f, le.getMaxHealth())) : 100;
        }
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return Math.round(100f * sp.getHealth() / Math.max(1f, sp.getMaxHealth()));
        int max = body ? att.getBodyMax() : att.getStaminaMax();
        int cur = body ? att.getBody() : att.getStamina();
        return max <= 0 ? 100 : (int) Math.min(100, Math.round(100.0 * cur / max));
    }

    /**
     * Pacientes 2.º y 3.º para la pantalla (la lista enseña hasta {@link RecoveryTankMenu#SHOWN}): cuatro valores cada uno,
     * id de entidad en dos mitades, body y stamina. {@code k} = posición dentro del bloque de datos extra.
     */
    private int extraPatientData(int k) {
        int index = 1 + k / 4;
        return switch (k % 4) {
            case 0 -> occupantEntityId(index) & 0xFFFF;
            case 1 -> (occupantEntityId(index) >>> 16) & 0xFFFF;
            case 2 -> occupantPercent(index, true);
            default -> occupantPercent(index, false);
        };
    }

    // ── Puerta ───────────────────────────────────────────────────────────────

    public boolean isOpen() {
        BlockState st = getBlockState();
        return st.hasProperty(ChamberBlock.OPEN) && st.getValue(ChamberBlock.OPEN);
    }

    /** Para los gametests y el botón sin jugador: lo mismo que el clic de alguien de fuera. */
    public void toggleDoor() { toggleDoor(null); }

    /**
     * Clic derecho (reglas comunes en {@link com.hmc.zenkai.feature.chamber.ChamberDoor}): con la puerta ABIERTA, cierra y
     * empieza el ciclo con quien esté de pie dentro (nunca suelta a nadie). Con la puerta CERRADA, abre: un paciente que
     * se va él solo deja seguir a los demás; el clic de alguien de fuera corta el ciclo (se vacía rápido y se abre).
     */
    public void toggleDoor(@Nullable ServerPlayer by) {
        if (isOpen()) { closeAndStart(by); return; }
        Patient mine = by == null ? null : patientOf(by.getUUID());
        if (mine != null && patients.size() > 1) { discharge(mine); return; }   // se va él solo, por la puerta
        if (!patients.isEmpty()) { abort(); return; }
        ignored.clear();   // abrir a mano «olvida» a los rechazados
        setOpen(true);
    }

    private void setOpen(boolean open) {
        if (level != null) com.hmc.zenkai.feature.chamber.ChamberDoor.setOpen(level, worldPosition, chamberGroup, open);
    }

    /** Corta el ciclo: el tanque se vacía deprisa y después se abre la puerta y salen. Sin pacientes, abre sin más. */
    public void abort() {
        if (patients.isEmpty() || phase == Phase.DRAIN) { if (patients.isEmpty()) release(); return; }
        phase = Phase.DRAIN;
        drainLeft = FAST_DRAIN_TICKS;
        level.playSound(null, worldPosition, com.hmc.zenkai.registry.ModSounds.RECOVERY_TANK_DRAIN.get(), SoundSource.BLOCKS, 0.8f, 1.15f);
        setChanged();
    }

    public void openMenuFor(ServerPlayer sp) {
        if (!com.hmc.zenkai.feature.machinelock.MachineLocks.tryOpen(sp, this)) return;
        sp.openMenu(this, buf -> buf.writeBlockPos(worldPosition));
    }

    // ── Paciente ─────────────────────────────────────────────────────────────

    /** Jugadores y mobs DE PIE dentro (el centro bien dentro, no en el umbral), aún libres, sin sesión. Los rechazados no cuentan. */
    private java.util.List<LivingEntity> standing() {
        if (level == null) return java.util.List.of();
        AABB b = chamberBox();
        AABB inner = new AABB(b.minX + 0.25, b.minY - 0.1, b.minZ + 0.25, b.maxX - 0.25, b.minY + 1.0, b.maxZ - 0.25);
        return level.getEntitiesOfClass(LivingEntity.class, inner,
                p -> (p instanceof ServerPlayer || p instanceof Mob) && p.isAlive() && !p.isSpectator()
                        && !ignored.contains(p.getUUID()) && patientOf(p.getUUID()) == null
                        && inner.contains(p.getX(), p.getY(), p.getZ()));
    }

    /** Los de pie que podrían empezar (sin aviso: lo da {@link #closeAndStart}). */
    private java.util.List<LivingEntity> validStanding() {
        java.util.List<LivingEntity> out = new java.util.ArrayList<>();
        for (LivingEntity sp : standing()) if (denyReason(sp) == null) out.add(sp);
        return out;
    }

    /** Cuántos hay de pie dentro y válidos (para el cupo de la pantalla y el monitor). */
    public int standingCount() { return validStanding().size(); }

    private boolean anyWaiting() {
        for (Patient p : patients) if (p.waiting) return true;
        return false;
    }

    private boolean anyActive() {
        for (Patient p : patients) if (!p.waiting) return true;
        return false;
    }

    /** Ticks que un mob fijado espera a que alguien cierre la puerta antes de soltarlo (2 min). */
    public static final int WAIT_TIMEOUT_TICKS = 2400;

    /** Puerta abierta: el mob que entra andando queda fijado en la columna libre más al fondo y espera. Los jugadores no. */
    private void holdArrivals() {
        for (LivingEntity e : validStanding()) {
            if (freeColumn() == null) return;
            if (e instanceof Mob) admit(e, true);
        }
    }

    /**
     * Cierra la puerta y sienta a los de pie válidos: empieza el ciclo. A cada rechazado se le avisa (y no se le vuelve a
     * contar hasta que salga). Sin nadie válido la puerta se cierra igual, vacía.
     */
    public boolean closeAndStart(@Nullable ServerPlayer by) {
        if (level == null) return false;
        java.util.List<LivingEntity> valid = new java.util.ArrayList<>();
        for (LivingEntity sp : standing()) {
            String reason = denyReason(sp);
            if (reason == null) { valid.add(sp); continue; }
            ignored.add(sp.getUUID());
            if (sp instanceof ServerPlayer p && !reason.isEmpty()) NoticePacket.send(p, Component.translatable(reason));
        }
        // Sin nadie dentro la puerta también se cierra (pedido del usuario 2026-12-09): cerrada y vacía, el ciclo sigue en
        // IDLE (tickCycle solo arranca con pacientes) y el siguiente clic la abre.
        setOpen(false);
        for (LivingEntity sp : valid) admit(sp);
        for (Patient p : patients) { p.waiting = false; p.waitTicks = 0; }   // los mobs fijados arrancan con la puerta cerrada
        autoCloseTicks = 0;
        return true;
    }

    /** Cierre automático: con todas las columnas ocupadas por gente de pie o fijada, tras un segundo de gracia. */
    private void autoClose() {
        if (level == null || phase == Phase.DRAIN) { autoCloseTicks = 0; return; }
        java.util.List<LivingEntity> valid = validStanding();
        boolean waiting = anyWaiting();
        if ((valid.isEmpty() && !waiting) || !com.hmc.zenkai.feature.chamber.ChamberDoor.wouldFill(chamberGroup, worldPosition, valid, this::taken, waiting)) {
            autoCloseTicks = 0;
            return;
        }
        if (++autoCloseTicks >= com.hmc.zenkai.feature.chamber.ChamberDoor.FILL_GRACE_TICKS) closeAndStart(null);
    }

    /** El rechazado o liberado que ya salió de la cámara vuelve a contar. */
    private void forgetIgnoredOutside() {
        if (ignored.isEmpty() || !(level instanceof ServerLevel sl)) return;
        AABB box = chamberBox().inflate(0.0, 0.1, 0.0);
        ignored.removeIf(id -> !(sl.getEntity(id) instanceof Player p && box.contains(p.getX(), p.getY(), p.getZ())));
    }
    /** @return la clave del rechazo ("" = rechazo en silencio), o null si puede entrar. Pública para los gametests. */
    @Nullable
    public String denyReason(LivingEntity e) {
        if (e instanceof ServerPlayer sp) {
            if (PlayerStatsAttachment.get(sp).flags().isDowned()) return "messages.zenkai.recovery_tank.downed";
            if (RecoveryTankSessions.isInside(sp) || com.hmc.zenkai.feature.kichamber.KiChamberSessions.isInside(sp)) return "";
            if (PoolHealing.isFull(sp)) return "messages.zenkai.recovery_tank.full_health";
            if (chamberGroup != null && !chamberGroup.fits(sp)) return "messages.zenkai.recovery_tank.too_big";
            if (squareFor(sp) == null) return "messages.zenkai.recovery_tank.no_room";
            return null;
        }
        // Un mob (0.7.2): se cura su vida. Sin vida que curar, que no quepa o que esté en la cámara de ki: fuera en silencio.
        if (!(e instanceof Mob) || e.getHealth() >= e.getMaxHealth()) return "";
        if (chamberGroup != null && !chamberGroup.fits(e)) return "";
        return squareFor(e) == null ? "" : null;
    }

    /** Mete a quien sea en la columna libre más al fondo, listo para el ciclo. Pública para los gametests. */
    public boolean admit(LivingEntity sp) { return admit(sp, false); }

    /**
     * Mete al ocupante en la columna libre más al fondo (asiento y sesión). Con {@code waiting} (mob que entra andando o con
     * correa) queda fijado pero el ciclo no cuenta con él hasta que se cierre la puerta. Sin espera, la puerta se cierra sola
     * cuando ya no queda columna libre (en la 1x1x2, con el primero, como siempre).
     */
    private boolean admit(LivingEntity sp, boolean waiting) {
        if (level == null || patientOf(sp.getUUID()) != null) return false;
        if (freeColumn() == null) return false;
        String reason = denyReason(sp);
        if (reason != null) {
            ignored.add(sp.getUUID());
            if (sp instanceof ServerPlayer p && !reason.isEmpty()) NoticePacket.send(p, Component.translatable(reason));
            return false;
        }
        Patient p = new Patient(sp.getUUID(), squareFor(sp));
        p.waiting = waiting;
        patients.add(p);
        ignored.remove(sp.getUUID());
        if (!waiting && freeColumn() == null) setOpen(false);
        if (sp instanceof Player pl) RecoveryTankSessions.enter(pl, this);
        MachineOccupant.sit(sp, (ServerLevel) level, p.seat(), facing());
        setChanged();
        return true;
    }

    /**
     * Correa: quien lleva mobs atados (el más cercano) los mete sin que tengan que caber por la puerta. @return true si
     * trató la correa (el bloque entonces no abre ni cierra la puerta).
     */
    public boolean captureLeashed(ServerPlayer sp) {
        if (level == null || freeColumn() == null) return false;
        Mob best = null;
        double bestD = Double.MAX_VALUE;
        for (Mob m : KiContainmentChamberBlockEntity.leashedBy(sp)) {
            double d = m.distanceToSqr(MachineOccupant.seat(worldPosition));
            if (d < bestD) { bestD = d; best = m; }
        }
        if (best == null) return false;
        if (best.getHealth() >= best.getMaxHealth() || patientOf(best.getUUID()) != null) {
            NoticePacket.send(sp, Component.translatable("messages.zenkai.recovery_tank.mob_unfit"));
            return true;
        }
        if (squareFor(best) == null) {
            NoticePacket.send(sp, Component.translatable("messages.zenkai.recovery_tank.no_room"));
            return true;
        }
        best.dropLeash(true, !sp.getAbilities().instabuild);
        ignored.remove(best.getUUID());
        admit(best, true);
        return true;
    }

    /** Suelta a TODOS los pacientes, vacía la cavidad de golpe y abre la puerta (fin del ciclo, o corte inmediato). */
    public void release() {
        java.util.List<LivingEntity> out = new java.util.ArrayList<>();
        for (Patient p : patients) { LivingEntity e = entityOf(p.id); if (e != null) out.add(e); }
        endSession();
        resetCycle();
        for (LivingEntity e : out) exitThroughDoor(e);
        setOpen(true);
    }

    /** Pone fuera por la puerta (mini teletransporte, ChamberDoor#exitThroughDoor) a quien siga dentro de la cámara. */
    private void exitThroughDoor(@Nullable LivingEntity e) {
        if (e == null || !e.isAlive() || !(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
        AABB b = chamberBox();
        if (e.getX() < b.minX || e.getX() > b.maxX || e.getZ() < b.minZ || e.getZ() > b.maxZ
                || e.getY() < b.minY - 0.1 || e.getY() >= b.maxY) return;   // ya salió por su cuenta
        com.hmc.zenkai.feature.chamber.ChamberDoor.exitThroughDoor(sl, b, facing(), e);
    }

    private void resetCycle() {
        phase = Phase.IDLE;
        phaseTicks = 0;
        drainLeft = 0;
        fillPaid = false;
        autoCloseTicks = 0;
    }

    /** Cierra cada sesión sin tocar la puerta. Se puede llamar más de una vez. */
    public void endSession() {
        for (Patient p : java.util.List.copyOf(patients)) endSession(p);
    }

    /** Cierra la sesión de ese jugador, si está dentro (desconexión: RecoveryTankSessions). */
    public void endSession(UUID id) {
        Patient p = patientOf(id);
        if (p != null) endSession(p);
    }

    private void endSession(Patient p) {
        if (!patients.remove(p)) return;
        LivingEntity sp = entityOf(p.id);
        if (sp != null) MachineOccupant.free(sp);
        RecoveryTankSessions.leave(p.id);
        ignored.add(p.id);
        if (patients.isEmpty()) rateTenths = 0;
        setChanged();
    }

    /** Suelta a UN paciente y abre la puerta para que salga (los demás siguen dentro). */
    /** ¿Sigue cabiendo en su cuadrado y en el tanque? */
    private boolean stillFits(Patient p, LivingEntity sp) {
        if (chamberGroup == null) return true;
        int side = (int) Math.round(Math.sqrt(p.columns.size()));
        return com.hmc.zenkai.feature.chamber.ChamberGroup.footprint(sp) <= side && sp.getBbHeight() <= chamberGroup.height() + 0.01;
    }

    /** Un tick de «fijar al mob que entra» (puerta abierta), para los gametests. */
    public void testHoldArrivals() { holdArrivals(); }

    /** ¿Está fijado sin curarse todavía, esperando a que se cierre la puerta? */
    public boolean testIsWaiting(LivingEntity e) { Patient p = patientOf(e.getUUID()); return p != null && p.waiting; }

    /** Un tick de curación de los pacientes, para los gametests. */
    public void testTickPatients() { if (level != null) tickTank(level); }

    /**
     * Suelta a UN paciente y lo pone fuera por la puerta SIN abrirla: la puerta solo se abre cuando acaban todos (pedido
     * del usuario 2026-12-09). Si era el último, el ciclo se vacía deprisa y abre (tickCycle); con la puerta ya abierta
     * (esperaba a que se cerrara) sale igual por delante.
     */
    private void discharge(Patient p) {
        LivingEntity e = entityOf(p.id);
        endSession(p);
        exitThroughDoor(e);
        if (patients.isEmpty() && phase == Phase.IDLE) setOpen(true);
    }
    // ── Tick ─────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state, RecoveryTankBlockEntity be) {
        // Multibloque: la pieza suelta intenta formarse; solo el guía de una cámara formada trabaja.
        if (!com.hmc.zenkai.feature.chamber.ChamberFormation.tick(be) || !be.isChamberLeader()) return;
        be.tickShared(level, pos);
        be.tickTank(level);
        be.tickDoorLight(level);
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
    }

    private void tickTank(Level level) {
        boolean crystalBurning = false;
        for (Patient p : java.util.List.copyOf(patients)) {
            p.healing = false;
            LivingEntity sp = entityOf(p.id);
            // Se fue (otra dimensión, muerte, teletransporte) o lo derribaron dentro: sale. El tanque no toca el derribo.
            if (sp == null || !sp.isAlive() || sp.level() != level || sp.distanceToSqr(p.seat()) > 4.0
                    || sp instanceof ServerPlayer d && PlayerStatsAttachment.get(d).flags().isDowned()) {
                discharge(p);
                continue;
            }
            if (!stillFits(p, sp)) {
                // Creció dentro (una forma más grande): sale y la puerta se abre (decisión del usuario, 2026-12-09).
                if (sp instanceof ServerPlayer pl) NoticePacket.send(pl, Component.translatable("messages.zenkai.recovery_tank.outgrew"));
                discharge(p);
                continue;
            }
            MachineOccupant.keepSeated(sp, p.seat(), facing());
            if (p.waiting) {   // fijado a la espera de que se cierre la puerta: nadie lo cura todavía
                if (++p.waitTicks > WAIT_TIMEOUT_TICKS) discharge(p);
                continue;
            }
            if (phase != Phase.HEAL) continue;   // llenando o vaciando: ni se cura ni se cobra
            boolean full = sp instanceof ServerPlayer pl ? PoolHealing.isFull(pl) : sp.getHealth() >= sp.getMaxHealth();
            if (full) {
                // Curado: se queda dentro hasta que acaben los demás y se vacíe la cavidad (tickCycle).
                if (!p.healed) {
                    p.healed = true;
                    if (sp instanceof ServerPlayer pl) NoticePacket.send(pl, Component.translatable("messages.zenkai.recovery_tank.healed"));
                }
                continue;
            }
            int fluid = fluidKind();
            int fe = ServerConfig.recoveryTankFePerTick();
            if (fluid == 0 || energy.get() < fe) continue;   // el estado (sin fluido / sin FE) lo pone el final
            energy.spend(fe);   // cada paciente paga su FE
            p.healTicks++;
            // Agua: una vez por segundo y paciente (con 5 mB/s queda en mB enteros).
            if (p.healTicks % 20 == 0) {
                tank.drain(ServerConfig.recoveryTankMbPerSecond(), IFluidHandler.FluidAction.EXECUTE);
            }
            if (crystalTicks <= 0) {
                ItemStack crystal = items.getStackInSlot(SLOT_CRYSTAL);
                if (!crystal.isEmpty()) {
                    crystal.shrink(1);
                    crystalTicks = ServerConfig.recoveryTankCrystalSeconds() * 20;
                    setChanged();
                }
            }
            double perSecond = ratePercent(fluid, crystalTicks > 0);
            if (crystalTicks > 0) crystalBurning = true;
            rateTenths = (int) Math.round(perSecond * 10);
            p.healing = true;
            if (p.healTicks % HEAL_INTERVAL == 0) {
                float hp = (float) (sp.getMaxHealth() * perSecond / 100.0 * (HEAL_INTERVAL / 20.0));
                if (sp instanceof ServerPlayer pl) PoolHealing.heal(pl, perSecond / 100.0 * (HEAL_INTERVAL / 20.0), false, hp);
                else sp.heal(hp);
            }
            setChanged();
        }
        // El cristal arde una vez por tick para todos los pacientes, no uno por cabeza.
        if (crystalBurning) crystalTicks--;

        tickCycle(level);

        if (anyHealing() || phase == Phase.FILL && fillPaid || phase == Phase.DRAIN) status = MachineStatus.WORKING;
        else {
            rateTenths = 0;
            if (patients.isEmpty() || !anyActive()) status = MachineStatus.IDLE;
            else if (fluidKind() == 0 || phase == Phase.FILL) status = MachineStatus.NO_FLUID;
            else if (phase == Phase.HEAL && allHealed()) status = MachineStatus.WORKING;
            else status = MachineStatus.NO_ENERGY;
        }
        if (isOpen()) {
            holdArrivals();
            autoClose();
            forgetIgnoredOutside();
        } else {
            autoCloseTicks = 0;
        }
    }

    private boolean allHealed() {
        if (!anyActive()) return false;
        for (Patient p : patients) if (!p.waiting && !p.healed) return false;
        return true;
    }

    /**
     * El ciclo de la máquina (ver {@link Phase}). Los sonidos son los de vanilla como marcador: se cambian por las
     * grabaciones propias (cargando el tanque, el zumbido de la cura, el vaciado) cuando estén.
     */
    private void tickCycle(Level level) {
        if (!anyActive()) {
            if (phase == Phase.IDLE) { syncCycle(); return; }
            if (phase == Phase.FILL || phase == Phase.HEAL) {      // el último se fue: se vacía deprisa y se cierra el ciclo
                phase = Phase.DRAIN;
                drainLeft = FAST_DRAIN_TICKS;
            }
        } else if (phase == Phase.IDLE) {
            phase = Phase.FILL;
            phaseTicks = 0;
            fillPaid = false;
        }
        switch (phase) {
            case FILL -> {
                if (!fillPaid) {
                    int mb = fillCost();
                    if (fluidKind() == 0 || tank.getFluidAmount() < mb) return;   // espera el fluido: NO_FLUID en pantalla
                    cycleFluid = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(tank.getFluid().getFluid()).toString();
                    tank.drain(mb, IFluidHandler.FluidAction.EXECUTE);
                    fillPaid = true;
                    level.playSound(null, worldPosition, com.hmc.zenkai.registry.ModSounds.RECOVERY_TANK_FILL.get(), SoundSource.BLOCKS, 0.8f, 1.0f);
                    setChanged();
                } else if (++phaseTicks >= FILL_TICKS) {
                    phase = Phase.HEAL;
                    level.playSound(null, worldPosition, com.hmc.zenkai.registry.ModSounds.RECOVERY_TANK_HEAL_START.get(), SoundSource.BLOCKS, 0.6f, 1.0f);
                }
            }
            case HEAL -> {
                if (allHealed()) {
                    telemetry.completed(level.getGameTime());
                    phase = Phase.DRAIN;
                    drainLeft = DRAIN_TICKS;
                    level.playSound(null, worldPosition, com.hmc.zenkai.registry.ModSounds.RECOVERY_TANK_DRAIN.get(), SoundSource.BLOCKS, 0.8f, 1.0f);
                } else if (anyHealing() && level.getGameTime() % 40 == 0) {
                    level.playSound(null, worldPosition, com.hmc.zenkai.registry.ModSounds.RECOVERY_TANK_HEAL_PULSE.get(), SoundSource.BLOCKS, 0.5f, 1.0f);
                }
            }
            case DRAIN -> {
                if (--drainLeft <= 0) {
                    level.playSound(null, worldPosition, com.hmc.zenkai.registry.ModSounds.RECOVERY_TANK_HEAL_STOP.get(), SoundSource.BLOCKS, 0.6f, 1.0f);
                    release();   // fin: salen todos y se abre la puerta
                }
            }
            default -> { }
        }
        syncCycle();
    }
    /** % del máximo por segundo según el fluido (1 agua, 2 curativa) y el cristal. Estática para gametests y pantalla. */
    public static double ratePercent(int fluidKind, boolean crystal) {
        double base = fluidKind == 2 ? ServerConfig.recoveryTankHealHealingWater() : ServerConfig.recoveryTankHealWater();
        return crystal ? base * ServerConfig.recoveryTankCrystalMult() : base;
    }

    /** Progreso de la telemetría: el del paciente más atrás (con varios, lo que falta hasta que acabe el último). */
    @Override
    public float telemetryProgress() {
        float worst = -1f;
        for (int i = 0; i < patients.size(); i++) {
            if (occupantPlayer(i) == null) continue;
            float f = Math.min(occupantPercent(i, true), occupantPercent(i, false)) / 100f;
            worst = worst < 0 ? f : Math.min(worst, f);
        }
        return worst;
    }

    /** El chunk se descarga con alguien sujeto: se le suelta, o se quedaría inmóvil para siempre. */
    @Override
    public void onChunkUnloaded() {
        endSession();
        com.hmc.zenkai.feature.chamber.ChamberFormation.pieceUnloaded(this);
        super.onChunkUnloaded();
    }

    // ── Persistencia y menú ──────────────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        chamberManual = tag.getBoolean("ChamberManual");
        crystalTicks = tag.getInt("CrystalTicks");
        // La sesión no sobrevive a un reinicio (como la cámara): al cargar nunca hay paciente.
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        if (chamberManual) tag.putBoolean("ChamberManual", true);
        tag.putInt("CrystalTicks", crystalTicks);
        // Regla de las partes (ChamberPiece): formada, cada pieza (el guía también) guarda SU parte del total del guía.
        com.hmc.zenkai.feature.chamber.ChamberGroup g = chamberGroup;
        if (g != null && g.valid() && g.leader() instanceof RecoveryTankBlockEntity l) {
            int n = g.size(), i = Math.max(0, g.indexOf(this));
            int mb = com.hmc.zenkai.feature.chamber.ChamberGroup.share(l.tank.getFluidAmount(), n, i);
            net.neoforged.neoforge.fluids.capability.templates.FluidTank part =
                    new net.neoforged.neoforge.fluids.capability.templates.FluidTank(Integer.MAX_VALUE);
            if (mb > 0) part.setFluid(l.tank.getFluid().copyWithAmount(mb));
            tag.put("Tank", part.writeToNBT(reg, new CompoundTag()));
            tag.putInt("Energy", com.hmc.zenkai.feature.chamber.ChamberGroup.share(l.energy.get(), n, i));
        }
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("screen.zenkai.recovery_tank.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new RecoveryTankMenu(id, inv, this);
    }
}
