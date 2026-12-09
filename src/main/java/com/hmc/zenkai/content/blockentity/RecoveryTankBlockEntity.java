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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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

        Patient(UUID id, java.util.List<BlockPos> columns) { this.id = id; this.columns = java.util.List.copyOf(columns); }

        net.minecraft.world.phys.Vec3 seat() { return com.hmc.zenkai.feature.chamber.ChamberGroup.seatOf(columns); }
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
    private java.util.List<BlockPos> squareFor(ServerPlayer sp) {
        if (chamberGroup == null) return taken(worldPosition) ? null : java.util.List.of(worldPosition);
        return chamberGroup.freeSquare(com.hmc.zenkai.feature.chamber.ChamberGroup.footprint(sp), this::taken);
    }
    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case RecoveryTankMenu.D_FLAGS -> (anyHealing() ? RecoveryTankMenu.F_HEALING : 0)
                        | (!patients.isEmpty() ? RecoveryTankMenu.F_OCCUPIED : 0)
                        | (crystalTicks > 0 ? RecoveryTankMenu.F_CRYSTAL : 0);
                case RecoveryTankMenu.D_RATE -> rateTenths;
                case RecoveryTankMenu.D_CRYSTAL_SECONDS -> (crystalTicks + 19) / 20;
                case RecoveryTankMenu.D_FLUID -> fluidKind();
                case RecoveryTankMenu.D_BODY_PCT -> occupantPercent(true);
                case RecoveryTankMenu.D_STAMINA_PCT -> occupantPercent(false);
                case RecoveryTankMenu.D_OCCUPANT_LO -> occupantEntityId() & 0xFFFF;
                case RecoveryTankMenu.D_OCCUPANT_HI -> (occupantEntityId() >>> 16) & 0xFFFF;
                default -> sharedData(i);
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
    public boolean isPatient(Player p) { return patientOf(p.getUUID()) != null; }
    public int crystalTicks() { return crystalTicks; }

    /** 0 vacío, 1 agua, 2 agua curativa (la base solo sabe leer fluidos de Ki en sharedData). */
    public int fluidKind() {
        Fluid f = tank.getFluid().getFluid();
        if (tank.isEmpty()) return 0;
        return f == ModFluids.HEALING_WATER.get() ? 2 : 1;
    }

    @Nullable
    private ServerPlayer playerOf(UUID id) {
        if (!(level instanceof ServerLevel sl)) return null;
        if (sl.getEntity(id) instanceof ServerPlayer sp) return sp;   // en este nivel (también el de los gametests)
        return sl.getServer().getPlayerList().getPlayer(id);
    }

    /** El paciente que enseña la pantalla: el primero que entró. */
    @Nullable
    private ServerPlayer occupantPlayer() {
        return patients.isEmpty() ? null : playerOf(patients.get(0).id);
    }

    private int occupantEntityId() {
        ServerPlayer sp = occupantPlayer();
        return sp == null ? -1 : sp.getId();
    }

    private int occupantPercent(boolean body) {
        ServerPlayer sp = occupantPlayer();
        if (sp == null) return -1;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return Math.round(100f * sp.getHealth() / Math.max(1f, sp.getMaxHealth()));
        int max = body ? att.getBodyMax() : att.getStaminaMax();
        int cur = body ? att.getBody() : att.getStamina();
        return max <= 0 ? 100 : (int) Math.min(100, Math.round(100.0 * cur / max));
    }

    // ── Puerta ───────────────────────────────────────────────────────────────

    public boolean isOpen() {
        BlockState st = getBlockState();
        return st.hasProperty(ChamberBlock.OPEN) && st.getValue(ChamberBlock.OPEN);
    }

    /** Clic derecho: con alguien dentro los saca a todos; si no, abre o cierra. */
    public void toggleDoor() {
        if (!patients.isEmpty()) { release(); return; }
        boolean open = !isOpen();
        if (!open) ignored.clear();   // cerrar a mano «olvida» a los rechazados
        setOpen(open);
    }

    private void setOpen(boolean open) {
        if (level == null) return;
        BlockState st = getBlockState();
        if (!st.hasProperty(ChamberBlock.OPEN) || st.getValue(ChamberBlock.OPEN) == open) return;
        // El frente entero es la puerta: OPEN en cada pieza de la cámara.
        if (chamberGroup == null) level.setBlock(worldPosition, st.setValue(ChamberBlock.OPEN, open), 3);
        else for (com.hmc.zenkai.feature.chamber.ChamberPiece m : chamberGroup.members()) {
            BlockPos q = m.self().getBlockPos();
            BlockState ms = level.getBlockState(q);
            if (ms.is(st.getBlock())) level.setBlock(q, ms.setValue(ChamberBlock.OPEN, open), 3);
        }
        level.playSound(null, worldPosition, open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.BLOCKS, 0.8f, 1.3f);
    }

    public void openMenuFor(ServerPlayer sp) {
        if (!com.hmc.zenkai.feature.machinelock.MachineLocks.tryOpen(sp, this)) return;
        sp.openMenu(this, buf -> buf.writeBlockPos(worldPosition));
    }

    // ── Paciente ─────────────────────────────────────────────────────────────

    /** Con la puerta abierta y una columna libre: ¿ha entrado un jugador hasta dentro (no en el umbral)? Uno por tick. */
    private void detect() {
        if (level == null) return;
        AABB b = chamberBox();
        if (freeColumn() != null) {
            AABB inner = new AABB(b.minX + 0.25, b.minY - 0.1, b.minZ + 0.25, b.maxX - 0.25, b.minY + 1.0, b.maxZ - 0.25);
            for (ServerPlayer sp : level.getEntitiesOfClass(ServerPlayer.class, inner,
                    p -> p.isAlive() && !p.isSpectator() && !ignored.contains(p.getUUID()) && patientOf(p.getUUID()) == null)) {
                if (!inner.contains(sp.getX(), sp.getY(), sp.getZ())) continue;
                admit(sp);
                break;
            }
        }
        // El rechazado o liberado que ya salió de la cámara vuelve a contar.
        if (!ignored.isEmpty() && level instanceof ServerLevel sl) {
            AABB box = b.inflate(0.0, 0.1, 0.0);
            ignored.removeIf(id -> !(sl.getEntity(id) instanceof Player p && box.contains(p.getX(), p.getY(), p.getZ())));
        }
    }
    /** @return la clave del rechazo, o null si puede entrar. Pública para los gametests. */
    @Nullable
    public String denyReason(ServerPlayer sp) {
        if (PlayerStatsAttachment.get(sp).flags().isDowned()) return "messages.zenkai.recovery_tank.downed";
        if (RecoveryTankSessions.isInside(sp) || com.hmc.zenkai.feature.kichamber.KiChamberSessions.isInside(sp)) return "";
        if (PoolHealing.isFull(sp)) return "messages.zenkai.recovery_tank.full_health";
        // Tamaño (pieza 4): una forma grande ocupa el cuadrado de columnas que pisa, si cabe y queda un hueco así.
        if (chamberGroup != null && !chamberGroup.fits(sp)) return "messages.zenkai.recovery_tank.too_big";
        if (squareFor(sp) == null) return "messages.zenkai.recovery_tank.no_room";
        return null;
    }

    /**
     * Mete al jugador en la columna libre más al fondo (asiento y sesión). La puerta se cierra sola cuando ya no queda
     * columna libre (en la 1x1x2, con el primero, como siempre). Pública para los gametests.
     */
    public boolean admit(ServerPlayer sp) {
        if (level == null || patientOf(sp.getUUID()) != null) return false;
        if (freeColumn() == null) return false;
        String reason = denyReason(sp);
        if (reason != null) {
            ignored.add(sp.getUUID());
            if (!reason.isEmpty()) NoticePacket.send(sp, Component.translatable(reason));
            return false;
        }
        Patient p = new Patient(sp.getUUID(), squareFor(sp));
        patients.add(p);
        ignored.remove(sp.getUUID());
        if (freeColumn() == null) setOpen(false);
        RecoveryTankSessions.enter(sp, this);
        MachineOccupant.sit(sp, (ServerLevel) level, p.seat(), facing());
        setChanged();
        return true;
    }

    /** Suelta a TODOS los pacientes y abre la puerta. */
    public void release() {
        endSession();
        setOpen(true);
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
        ServerPlayer sp = playerOf(p.id);
        if (sp != null) MachineOccupant.free(sp);
        RecoveryTankSessions.leave(p.id);
        ignored.add(p.id);
        if (patients.isEmpty()) rateTenths = 0;
        setChanged();
    }

    /** Suelta a UN paciente y abre la puerta para que salga (los demás siguen dentro). */
    /** ¿Sigue cabiendo en su cuadrado y en el tanque? */
    private boolean stillFits(Patient p, ServerPlayer sp) {
        if (chamberGroup == null) return true;
        int side = (int) Math.round(Math.sqrt(p.columns.size()));
        return com.hmc.zenkai.feature.chamber.ChamberGroup.footprint(sp) <= side && sp.getBbHeight() <= chamberGroup.height() + 0.01;
    }

    /** Un tick de curación de los pacientes, para los gametests. */
    public void testTickPatients() { if (level != null) tickTank(level); }

    private void discharge(Patient p) {
        endSession(p);
        setOpen(true);
    }
    // ── Tick ─────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state, RecoveryTankBlockEntity be) {
        // Multibloque: la pieza suelta intenta formarse; solo el guía de una cámara formada trabaja.
        if (!com.hmc.zenkai.feature.chamber.ChamberFormation.tick(be) || !be.isChamberLeader()) return;
        be.tickShared(level, pos);
        be.tickTank(level);
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
    }

    private void tickTank(Level level) {
        boolean crystalBurning = false;
        for (Patient p : java.util.List.copyOf(patients)) {
            p.healing = false;
            ServerPlayer sp = playerOf(p.id);
            // Se fue (otra dimensión, muerte, teletransporte) o lo derribaron dentro: sale. El tanque no toca el derribo.
            if (sp == null || !sp.isAlive() || sp.level() != level || sp.distanceToSqr(p.seat()) > 4.0
                    || PlayerStatsAttachment.get(sp).flags().isDowned()) {
                discharge(p);
                continue;
            }
            if (!stillFits(p, sp)) {
                // Creció dentro (una forma más grande): sale y la puerta se abre (decisión del usuario, 2026-12-09).
                NoticePacket.send(sp, Component.translatable("messages.zenkai.recovery_tank.outgrew"));
                discharge(p);
                continue;
            }
            MachineOccupant.keepSeated(sp, p.seat());
            if (PoolHealing.isFull(sp)) {
                telemetry.completed(level.getGameTime());
                NoticePacket.send(sp, Component.translatable("messages.zenkai.recovery_tank.healed"));
                discharge(p);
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
                PoolHealing.heal(sp, perSecond / 100.0 * (HEAL_INTERVAL / 20.0), false,
                        (float) (sp.getMaxHealth() * perSecond / 100.0 * (HEAL_INTERVAL / 20.0)));
            }
            setChanged();
        }
        // El cristal arde una vez por tick para todos los pacientes, no uno por cabeza.
        if (crystalBurning) crystalTicks--;

        if (anyHealing()) status = MachineStatus.WORKING;
        else {
            rateTenths = 0;
            if (patients.isEmpty()) status = MachineStatus.IDLE;
            else if (fluidKind() == 0) status = MachineStatus.NO_FLUID;
            else status = MachineStatus.NO_ENERGY;
        }
        if (isOpen()) detect();
    }
    /** % del máximo por segundo según el fluido (1 agua, 2 curativa) y el cristal. Estática para gametests y pantalla. */
    public static double ratePercent(int fluidKind, boolean crystal) {
        double base = fluidKind == 2 ? ServerConfig.recoveryTankHealHealingWater() : ServerConfig.recoveryTankHealWater();
        return crystal ? base * ServerConfig.recoveryTankCrystalMult() : base;
    }

    @Override
    public float telemetryProgress() {
        ServerPlayer sp = occupantPlayer();
        if (sp == null) return -1f;
        return Math.min(occupantPercent(true), occupantPercent(false)) / 100f;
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
