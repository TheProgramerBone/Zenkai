package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.RecoveryTankMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.TwoTallMachineBlock;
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
 * Reglas decididas: entra UN solo jugador y de pie; un derribado no entra y si lo derriban dentro sale (el tanque NO toca
 * el sistema de derribo); los mobs no entran. Se gasta FE, agua y cristal SOLO curando (con el paciente lleno no se paga).
 * Desconectarse, descargar el chunk o romper el bloque cierran la sesión (RecoveryTankSessions), como en la cámara.
 */
public class RecoveryTankBlockEntity extends KiMachineBlockEntity {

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

    @Nullable private UUID occupant;
    /** Quien salió o fue rechazado no se vuelve a atrapar hasta que salga de la columna (o se cierre a mano). */
    @Nullable private UUID ignored;
    /** Ticks de curación que le quedan al cristal que está «ardiendo». */
    private int crystalTicks;
    private boolean healing;
    /** Ticks curando en la sesión actual: marca cuándo se cobra el agua y cuándo se cura. Contador propio y no la hora
     *  del mundo, para que se pague y se cure por tiempo curando de verdad (y los gametests, que tickean seguido, cuadren). */
    private int healTicks;
    /** Ritmo actual en décimas de % por segundo (para la pantalla); 0 sin curar. */
    private int rateTenths;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case RecoveryTankMenu.D_FLAGS -> (healing ? RecoveryTankMenu.F_HEALING : 0)
                        | (occupant != null ? RecoveryTankMenu.F_OCCUPIED : 0)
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
    public boolean isFree() { return occupant == null; }
    public boolean isHealing() { return healing; }
    public int crystalTicks() { return crystalTicks; }

    /** 0 vacío, 1 agua, 2 agua curativa (la base solo sabe leer fluidos de Ki en sharedData). */
    public int fluidKind() {
        Fluid f = tank.getFluid().getFluid();
        if (tank.isEmpty()) return 0;
        return f == ModFluids.HEALING_WATER.get() ? 2 : 1;
    }

    @Nullable
    private ServerPlayer occupantPlayer() {
        if (occupant == null || !(level instanceof ServerLevel sl)) return null;
        if (sl.getEntity(occupant) instanceof ServerPlayer sp) return sp;   // en este nivel (también el de los gametests)
        return sl.getServer().getPlayerList().getPlayer(occupant);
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
        return st.hasProperty(TwoTallMachineBlock.OPEN) && st.getValue(TwoTallMachineBlock.OPEN);
    }

    /** Clic derecho: con alguien dentro lo saca; si no, abre o cierra. */
    public void toggleDoor() {
        if (occupant != null) { release(); return; }
        boolean open = !isOpen();
        if (!open) ignored = null;   // cerrar a mano «olvida» al rechazado
        setOpen(open);
    }

    private void setOpen(boolean open) {
        if (level == null) return;
        BlockState st = getBlockState();
        if (!st.hasProperty(TwoTallMachineBlock.OPEN) || st.getValue(TwoTallMachineBlock.OPEN) == open) return;
        level.setBlock(worldPosition, st.setValue(TwoTallMachineBlock.OPEN, open), 3);
        BlockPos up = worldPosition.above();
        BlockState top = level.getBlockState(up);
        if (top.is(st.getBlock())) level.setBlock(up, top.setValue(TwoTallMachineBlock.OPEN, open), 3);
        level.playSound(null, worldPosition, open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.BLOCKS, 0.8f, 1.3f);
    }

    public void openMenuFor(ServerPlayer sp) {
        if (!com.hmc.zenkai.feature.machinelock.MachineLocks.tryOpen(sp, this)) return;
        sp.openMenu(this, buf -> buf.writeBlockPos(worldPosition));
    }

    // ── Paciente ─────────────────────────────────────────────────────────────

    /** Con la puerta abierta: ¿ha entrado un jugador hasta el centro? */
    private void detect() {
        if (level == null) return;
        double x = worldPosition.getX(), y = worldPosition.getY(), z = worldPosition.getZ();
        AABB inner = new AABB(x + 0.25, y - 0.1, z + 0.25, x + 0.75, y + 1.0, z + 0.75);
        for (ServerPlayer sp : level.getEntitiesOfClass(ServerPlayer.class, inner,
                p -> p.isAlive() && !p.isSpectator() && !p.getUUID().equals(ignored))) {
            if (!inner.contains(sp.getX(), sp.getY(), sp.getZ())) continue;
            admit(sp);
            return;
        }
        // El rechazado que ya salió de la columna vuelve a contar.
        if (ignored != null && level instanceof ServerLevel sl
                && !(sl.getEntity(ignored) instanceof Player p && TwoTallMachineBlock.isInsideColumn(p, worldPosition))) {
            ignored = null;
        }
    }

    /** @return la clave del rechazo, o null si puede entrar. Pública para los gametests. */
    @Nullable
    public String denyReason(ServerPlayer sp) {
        if (PlayerStatsAttachment.get(sp).flags().isDowned()) return "messages.zenkai.recovery_tank.downed";
        if (RecoveryTankSessions.isInside(sp) || com.hmc.zenkai.feature.kichamber.KiChamberSessions.isInside(sp)) return "";
        if (PoolHealing.isFull(sp)) return "messages.zenkai.recovery_tank.full_health";
        return null;
    }

    /** Mete al jugador (puerta, asiento y sesión). Pública para los gametests. */
    public boolean admit(ServerPlayer sp) {
        if (level == null || occupant != null) return false;
        String reason = denyReason(sp);
        if (reason != null) {
            ignored = sp.getUUID();
            if (!reason.isEmpty()) NoticePacket.send(sp, Component.translatable(reason));
            return false;
        }
        occupant = sp.getUUID();
        ignored = null;
        setOpen(false);
        RecoveryTankSessions.enter(sp, this);
        MachineOccupant.sit(sp, (ServerLevel) level, worldPosition, getBlockState().getValue(TwoTallMachineBlock.FACING));
        setChanged();
        return true;
    }

    /** Suelta al paciente y abre la puerta. */
    public void release() {
        endSession();
        setOpen(true);
    }

    /** Cierra la sesión sin tocar la puerta. Se puede llamar más de una vez. */
    public void endSession() {
        if (occupant == null) return;
        ServerPlayer sp = occupantPlayer();
        if (sp != null) MachineOccupant.free(sp);
        RecoveryTankSessions.leave(occupant);
        ignored = occupant;
        occupant = null;
        healing = false;
        rateTenths = 0;
        healTicks = 0;
        setChanged();
    }

    // ── Tick ─────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state, RecoveryTankBlockEntity be) {
        be.tickShared(level, pos);
        be.tickTank(level);
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
    }

    private void tickTank(Level level) {
        healing = false;
        if (occupant == null) {
            rateTenths = 0;
            status = MachineStatus.IDLE;
            if (isOpen()) detect();
            return;
        }
        ServerPlayer sp = occupantPlayer();
        // Se fue (otra dimensión, muerte, teletransporte) o lo derribaron dentro: sale. El tanque no toca el derribo.
        if (sp == null || !sp.isAlive() || sp.level() != level || sp.distanceToSqr(MachineOccupant.seat(worldPosition)) > 4.0
                || PlayerStatsAttachment.get(sp).flags().isDowned()) {
            release();
            status = MachineStatus.IDLE;
            return;
        }
        MachineOccupant.keepSeated(sp, worldPosition);
        if (PoolHealing.isFull(sp)) {
            telemetry.completed(level.getGameTime());
            NoticePacket.send(sp, Component.translatable("messages.zenkai.recovery_tank.healed"));
            release();
            status = MachineStatus.IDLE;
            return;
        }
        int fluid = fluidKind();
        int fe = ServerConfig.recoveryTankFePerTick();
        if (fluid == 0) { status = MachineStatus.NO_FLUID; rateTenths = 0; return; }
        if (energy.get() < fe) { status = MachineStatus.NO_ENERGY; rateTenths = 0; return; }
        energy.spend(fe);
        healTicks++;
        // Agua: una vez por segundo (con 5 mB/s queda en mB enteros).
        if (healTicks % 20 == 0) {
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
        if (crystalTicks > 0) crystalTicks--;
        rateTenths = (int) Math.round(perSecond * 10);
        healing = true;
        status = MachineStatus.WORKING;
        if (healTicks % HEAL_INTERVAL == 0) {
            PoolHealing.heal(sp, perSecond / 100.0 * (HEAL_INTERVAL / 20.0), false,
                    (float) (sp.getMaxHealth() * perSecond / 100.0 * (HEAL_INTERVAL / 20.0)));
        }
        setChanged();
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
        super.onChunkUnloaded();
    }

    // ── Persistencia y menú ──────────────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        crystalTicks = tag.getInt("CrystalTicks");
        // La sesión no sobrevive a un reinicio (como la cámara): al cargar nunca hay paciente.
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("CrystalTicks", crystalTicks);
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
