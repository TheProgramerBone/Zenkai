package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.UpgradeBenchMenu;
import com.hmc.zenkai.content.block.UpgradeBenchBlock;
import com.hmc.zenkai.content.item.ScouterItem;
import com.hmc.zenkai.feature.sense.*;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * Block entity del banco de mejoras (scouter_bench hasta la 0.8.0). Un slot (el scouter o el Radar del Dragón) y un trabajo en curso.
 * Un aparato nuevo que se mejore aquí: {@link #accepts}, su JOB, {@link #fits}, {@link #currentCost} y {@link #applyJob}.
 * REGLA ÚNICA DEL TRABAJO: avanza solo si el jugador que lo inició sigue conectado Y sigue
 * teniendo los materiales. Si falla cualquiera de las dos, se PAUSA sin perder progreso.
 * Es la única forma de que convivan las tres reglas de diseño: el trabajo sobrevive a cerrar
 * la GUI, los materiales se cobran AL TERMINAR (no reservados: cancelar no debe costar nada)
 * y no existe el trabajo zombi que llega al 100% sin nadie a quien cobrarle.
 * DOS NIVELES DE "ALGO CAMBIÓ", y no son intercambiables:
 *  - markDirty(): solo marca el chunk para guardarse. Es lo que usa el progreso, que corre
 *    cada tick.
 *  - sync(): además manda el block entity ENTERO al que tenga el chunk cargado. Solo
 *    para lo que el cliente necesita ver sin la GUI abierta: qué scouter hay en la mesa.
 * Sincronizar el progreso por aquí sería un paquete con un ItemStack dentro 20 veces por
 * segundo durante el trabajo; para eso está ContainerData, que solo llega a quien tiene
 * la pantalla abierta.
 */
public class UpgradeBenchBlockEntity extends BaseContainerBlockEntity implements GeoBlockEntity, LockableMachine,
        com.hmc.zenkai.feature.sideconfig.PortMachine {

    /** Dueño y candado (P6.2): ver MachineLock. */
    protected final MachineLock machineLock = new MachineLock(this::setChanged);

    @Override
    public MachineLock machineLock() { return machineLock; }

    /** Rastreador de avisos de telemetría (P6.3): ver MachineTelemetry. */
    private final com.hmc.zenkai.feature.telemetry.MachineTelemetry telemetry = new com.hmc.zenkai.feature.telemetry.MachineTelemetry();

    @Override
    public com.hmc.zenkai.feature.telemetry.MachineTelemetry telemetry() { return telemetry; }

    @Override
    public MachineStatus telemetryStatus() {
        if (job == JOB_NONE) return MachineStatus.IDLE;
        return switch (pause) {
            case NONE -> MachineStatus.WORKING;
            case ENERGY -> MachineStatus.NO_ENERGY;
            default -> MachineStatus.PAUSED;   // sin materiales o el que lo empezó se fue: lo arregla él, no la máquina
        };
    }

    @Override
    public float telemetryProgress() { return job == JOB_NONE ? -1f : progress / (float) WORK_TICKS; }

    @Override
    public void telemetryExtras(java.util.List<net.minecraft.network.chat.Component> out) {
        if (job == JOB_NONE) return;
        String key = job == JOB_REPAIR ? "screen.zenkai.upgrade_bench.repair"
                : job == JOB_RADAR ? "item.zenkai.dragon_ball_radar"
                : job >= 0 && job < ScouterUpgrade.values().length ? ScouterUpgrade.values()[job].nameKey() : null;
        if (key != null) out.add(net.minecraft.network.chat.Component.translatable("telemetry.zenkai.extra.job",
                net.minecraft.network.chat.Component.translatable(key)));
        if (pause == PauseReason.OWNER || pause == PauseReason.MATERIALS) {
            out.add(net.minecraft.network.chat.Component.translatable(pause.langKey()));
        }
    }


    /** Fijo para cada una de las mejoras y para la reparación. */
    public static final int WORK_TICKS = 100; // 5 s

    /** Valores de `job` que no son una mejora. */
    public static final int JOB_NONE   = -1;
    public static final int JOB_REPAIR = 99;
    /** Subir un nivel el Radar del Dragón. */
    public static final int JOB_RADAR  = 98;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WORKING = RawAnimation.begin().thenLoop("working");
    private static final RawAnimation FINISH = RawAnimation.begin().thenPlay("finish").thenLoop("idle");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    /**
     * Hueco 0 = el scouter; 1..3 = tintes rojo, verde y azul para el tinte RGB (2026-11-29). Las partidas viejas guardaban
     * solo el hueco 0 y cargan igual (ContainerHelper lee por índice).
     */
    public static final int SLOT_SCOUTER = 0, SLOT_DYE_RED = 1, SLOT_DYE_GREEN = 2, SLOT_DYE_BLUE = 3, SLOT_BATTERY = 4, SLOTS = 5;

    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);

    /**
     * Puente al lado cliente. El BE es código común y no puede referenciar SoundInstance ni
     * Minecraft: en un servidor dedicado esas clases no existen. El cliente rellena este
     * hook en su setup y el servidor lo deja vacío.
     */
    public static java.util.function.Consumer<UpgradeBenchBlockEntity> clientTickHook = be -> {};

    /** Ticker de cliente. Solo lleva el sonido; la lógica del trabajo es del servidor. */
    public static void clientTick(Level level, BlockPos pos, BlockState state,
                                  UpgradeBenchBlockEntity be) {
        clientTickHook.accept(be);
        // Chispas de la soldadura, pocas y pequeñas, donde se juntan las puntas de los brazos.
        if (state.getValue(UpgradeBenchBlock.WORKING) && !be.isPaused() && level.random.nextInt(5) == 0) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5,
                    (level.random.nextDouble() - 0.5) * 0.6, level.random.nextDouble() * 0.4, (level.random.nextDouble() - 0.5) * 0.6);
        }
    }

    private int job = JOB_NONE;
    private int progress = 0;
    private PauseReason pause = PauseReason.NONE;

    private final BenchEnergy energy = new BenchEnergy();
    /** FE ya cobrada del trabajo en curso. Con el progreso decide cuánto toca este tick. */
    private int energySpent = 0;

    /** Para distinguir "metieron scouter" de "lo sacaron" cuando cambia el slot. */
    private boolean hadScouter = false;

    @Nullable private UUID owner = null;

    /** Quién tiene el menú abierto AHORA MISMO — null si nadie. Deliberadamente DISTINTO de
     *  `owner` (a quién se le cobra el trabajo en curso, ver startJob/serverTick): la reserva
     *  de uso es solo mientras hay un menú de verdad abierto, no mientras dura un trabajo en
     *  segundo plano con la GUI ya cerrada — el trabajo SIGUE corriendo sin que nadie mire (ver
     *  el javadoc de clase). Antes canBeUsedBy miraba job/owner: la mesa se quedaba "ocupada"
     *  para cualquier otro jugador ese tiempo entero, y si el trabajo quedaba en PAUSA (sin dueño
     *  conectado, sin materiales, sin energía) podía tardar en despejarse indefinidamente,
     *  aunque no hubiera ningún menú abierto de verdad delante de la mesa. */
    @Nullable private UUID viewer = null;

    /** Lo que ve la GUI. Índices: 0 progreso, 1 duración, 2 trabajo, 3 motivo de pausa,
     *  4 energía, 5 capacidad (mitades bajas), 6 y 7 sus mitades altas: el paquete manda
     *  shorts, ver UpgradeBenchMenu.wide(). */
    private final ContainerData data = new ContainerData() {
        @Override public int get(int i) {
            return switch (i) {
                case 0 -> progress;
                case 1 -> WORK_TICKS;
                case 2 -> job;
                case 3 -> pause.ordinal();
                case 4 -> energy.get() & 0xFFFF;
                case 5 -> energy.capacity() & 0xFFFF;
                case 6 -> energy.get() >>> 16;
                case 7 -> energy.capacity() >>> 16;
                default -> 0;
            };
        }
        @Override public void set(int i, int v) { /* solo lectura desde el cliente */ }
        @Override public int getCount() { return UpgradeBenchMenu.DATA_SLOTS; }
    };

    // ── Puertos (PortMachine) ────────────────────────────────────────────────
    private final com.hmc.zenkai.feature.sideconfig.PortConfig portConfig = new com.hmc.zenkai.feature.sideconfig.PortConfig(com.hmc.zenkai.feature.sideconfig.PortSpec.POWERED_OPEN_TOP);

    @Override
    public com.hmc.zenkai.feature.sideconfig.PortConfig ownPorts() { return portConfig; }

    @Override
    public boolean portFaces3d() { return true; }

    @Override
    public float portFaceHeight() { return 1.4f; }

    @Override
    public net.neoforged.neoforge.energy.IEnergyStorage fullEnergy() { return energy; }

    public UpgradeBenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.UPGRADE_BENCH.get(), pos, state);
    }

    // ── Contenedor ───────────────────────────────────────────────────────────

    @Override protected @NotNull NonNullList<ItemStack> getItems() { return items; }

    @Override public int getContainerSize() { return SLOTS; }

    /**
     * Lo llama vanilla al colocar el banco desde un ítem que traía contenido (componente
     * container). Dejarlo vacío se traga el scouter que hubiera dentro.
     */
    @Override
    protected void setItems(@NotNull NonNullList<ItemStack> incoming) {
        for (int i = 0; i < items.size(); i++) {
            items.set(i, i < incoming.size() ? incoming.get(i) : ItemStack.EMPTY);
        }
    }

    @Override
    public boolean canPlaceItem(int slot, @NotNull ItemStack stack) {
        if (slot == SLOT_BATTERY) return KiMachineBlockEntity.isDrainableBattery(stack);
        return slot == SLOT_SCOUTER ? accepts(stack) : dyeFits(slot, stack);
    }

    /** Aparatos que se mejoran en este banco. */
    public static boolean accepts(ItemStack stack) {
        return stack.getItem() instanceof ScouterItem || isRadar(stack);
    }

    public static boolean isRadar(ItemStack stack) {
        return stack.getItem() instanceof com.hmc.zenkai.content.item.DragonRadarItem;
    }

    /** ¿Este trabajo es de este aparato? Cambiar uno por otro a mitad no puede dejar una mejora del scouter en un radar. */
    private static boolean fits(int job, ItemStack stack) { return (job == JOB_RADAR) == isRadar(stack); }

    /** ¿Este ítem es el tinte de ese hueco? Por tag común (c:dyes/red…), así vale el tinte de cualquier mod. */
    public static boolean dyeFits(int slot, ItemStack stack) {
        return switch (slot) {
            case SLOT_DYE_RED -> stack.is(net.neoforged.neoforge.common.Tags.Items.DYES_RED);
            case SLOT_DYE_GREEN -> stack.is(net.neoforged.neoforge.common.Tags.Items.DYES_GREEN);
            case SLOT_DYE_BLUE -> stack.is(net.neoforged.neoforge.common.Tags.Items.DYES_BLUE);
            default -> false;
        };
    }

    /** El scouter que hay dentro, o EMPTY. */
    public ItemStack scouter() { return items.getFirst(); }

    // ── Reserva de uso ───────────────────────────────────────────────────────

    /** Un solo jugador a la vez, y SOLO mientras de verdad tenga el menú abierto — ver el
     *  javadoc de `viewer`. Un trabajo en curso con la GUI cerrada ya no cuenta como "ocupado". */
    public boolean canBeUsedBy(Player player) {
        return viewer == null || viewer.equals(player.getUUID());
    }

    public void claim(Player player) {
        if (job == JOB_NONE || owner == null) owner = player.getUUID();
    }

    /** Llamar justo antes de abrir el menú (UpgradeBenchBlock.useWithoutItem). */
    public void openedBy(Player player) { viewer = player.getUUID(); }

    /** Llamar al cerrar el menú (UpgradeBenchMenu.removed). Libera la reserva SOLO si quien
     *  cierra es quien la tenía — un removed() tardío de un viewer viejo (dos aperturas casi a
     *  la vez, ninguna debería pasar la validación de arriba, pero por si acaso) no debe robarle
     *  la reserva al que la tiene de verdad ahora. El trabajo en curso, si lo hay, no se ve
     *  afectado: serverTick no depende de `viewer` en ningún momento. */
    public void closedBy(Player player) {
        if (player.getUUID().equals(viewer)) viewer = null;
    }

    /** Cierra también la vía estándar de apertura, no solo la del bloque. */
    @Override
    public boolean canOpen(@NotNull Player player) {
        return canBeUsedBy(player) && super.canOpen(player);
    }

    // ── Trabajo ──────────────────────────────────────────────────────────────

    public int job()          { return job; }
    public int progress()     { return progress; }
    public PauseReason pauseReason() { return pause; }
    public boolean isPaused()        { return pause.isPaused(); }

    /** Para el capability. El banco solo recibe: nadie puede vaciarlo desde fuera. */
    public BenchEnergy energyHandler() { return energy; }

    /** Vacía la batería del hueco en el búfer (cualquier ítem de cualquier mod con FE sacable), al ritmo de entrada del banco. */
    private void drainBattery() {
        ItemStack stack = items.get(SLOT_BATTERY);
        if (stack.isEmpty() || energy.isFull()) return;
        var cell = stack.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.ITEM);
        if (cell == null || !cell.canExtract()) return;
        int got = cell.extractEnergy(Math.min(energy.space(), energy.rate()), false);
        if (got > 0) { energy.generate(got); setChanged(); }
    }

    /**
     * Gasto puntual de FE, fuera del ciclo de trabajo. Lo usa el tinte, que es instantáneo:
     * pasar por un trabajo de 100 ticks para algo cosmético bloquearía el banco cinco
     * segundos por cambiar de color.
     * Devuelve false si no hay suficiente, y entonces no se cobra nada más.
     */
    public boolean spendEnergyNow(int amount) {
        if (!energy.spend(amount)) return false;
        markDirty();
        return true;
    }

    /**
     * Arranca un trabajo. Devuelve false si no se puede (ya hay uno, no hay scouter, la mejora
     * está al máximo o el scouter está roto y esto no es una reparación).
     * NO cobra nada: el cobro es al terminar.
     */
    public boolean startJob(ServerPlayer sp, int newJob) {
        if (job != JOB_NONE) return false;
        ItemStack s = scouter();
        if (s.isEmpty()) return false;

        if (!fits(newJob, s) || newJob == JOB_RADAR && com.hmc.zenkai.feature.radar.RadarTier.level(s) >= com.hmc.zenkai.feature.radar.RadarTier.MAX) {
            playAt(ModSounds.UPGRADE_BENCH_FAIL.get(), 0.7f);
            return false;
        }
        if (newJob == JOB_RADAR) {
            // Nada más que comprobar: un radar no se rompe.
        } else if (newJob == JOB_REPAIR) {
            if (!ScouterStacks.isBroken(s)){
                playAt(ModSounds.UPGRADE_BENCH_FAIL.get(), 0.7f);
                return false;}
        } else {
            // Un scouter reventado no se mejora: primero se arregla. Mejorar un aparato roto
            // dejaría al jugador pagando por algo que no puede ni encender.
            if (ScouterStacks.isBroken(s)) {
                playAt(ModSounds.UPGRADE_BENCH_FAIL.get(), 0.7f);
                return false;
            }
            ScouterUpgrade u = upgradeOf(newJob);
            if (u == null || ScouterStacks.upgrades(s).nextLevel(u) < 0) {
                playAt(ModSounds.UPGRADE_BENCH_FAIL.get(), 0.7f);
                return false;
            }
        }

        job = newJob;
        progress = 0;
        energySpent = 0;
        // Arranca aunque el búfer esté vacío: el primer tick lo dejará en PAUSE_ENERGY con
        // progreso 0 y seguirá esperando corriente. Una máquina sin alimentar se para, no
        // rechaza el trabajo — y los materiales tampoco se reservan al empezar.
        pause = PauseReason.NONE;
        owner = sp.getUUID();
        setWorkingState(true);
        sync();
        playAt(ModSounds.UPGRADE_BENCH_START.get(), 0.7f);
        return true;
    }

    /** Cancela sin cobrar ni devolver nada: nunca se retiró material, y la FE gastada hasta
     *  aquí se pierde, que es lo que pasa con la corriente de una máquina que se apaga. */
    public void cancelJob() {
        if (job == JOB_NONE) return;
        job = JOB_NONE;
        progress = 0;
        energySpent = 0;
        pause = PauseReason.NONE;
        setWorkingState(false);
        playAt(ModSounds.UPGRADE_BENCH_CANCEL.get(), 0.6f);
        sync();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  UpgradeBenchBlockEntity be) {
        // Telemetría (P6.3) ANTES del retorno de «sin trabajo»: la lectura de estado también cuenta con el banco parado.
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
        com.hmc.zenkai.feature.sideconfig.Ports.serverTick(be);
        be.drainBattery();   // antes del retorno de «sin trabajo»: la batería también carga el búfer con el banco parado
        if (be.job == JOB_NONE) return;

        // Sacar el aparato, o cambiarlo por otro distinto, cancela el trabajo entero, sin coste.
        if (be.scouter().isEmpty() || !fits(be.job, be.scouter())) {
            be.cancelJob();
            return;
        }

        ServerPlayer sp = be.ownerPlayer(level);
        ScouterUpgradeCost cost = be.currentCost();

        // Orden de comprobación = orden de gravedad. Sin dueño no se puede ni mirar el
        // inventario, así que va primero; la energía la última porque es la que se arregla
        // sola en cuanto llega corriente.
        PauseReason reason = PauseReason.NONE;
        int due = 0;
        // En creativo no cuesta nada (pedido del usuario, 2026-11-29): ni materiales ni FE; el trabajo dura lo mismo.
        boolean free = sp != null && sp.isCreative();
        if (sp == null) {
            reason = PauseReason.OWNER;
        } else if (free) {
            due = 0;
        } else if (!cost.canAfford(sp.getInventory())) {
            reason = PauseReason.MATERIALS;
        } else {
            // Cuánta FE DEBERÍA llevar gastada al terminar este tick. Restando lo ya gastado
            // sale lo que toca ahora, y al llegar a WORK_TICKS el objetivo es exactamente el
            // total del JSON: se cobra 20.001 y no 20.000 ni 20.002, sin acumulador aparte.
            long total = cost.energy();
            int target = (int) (total * (be.progress + 1) / WORK_TICKS);
            due = target - be.energySpent;
            if (!be.energy.spend(due)) reason = PauseReason.ENERGY;
        }

        if (be.pause != reason) {
            be.pause = reason;
            // sync() y no markDirty(): el cliente necesita enterarse de la pausa para callar
            // el bucle de sonido. Pasa pocas veces —cuando falta corriente o material—, así
            // que el paquete de bloque no es un coste real.
            be.sync();
        }
        if (reason.isPaused()) return;

        be.energySpent += due;
        be.progress++;
        if (be.progress < WORK_TICKS) {
            be.markDirty();   // guardar sí, difundir no: el progreso va por ContainerData
            return;
        }

        // Terminado: cobrar materiales y aplicar, en ese orden.
        assert sp != null;
        if (!free) cost.consume(sp.getInventory());
        be.telemetry.completed(level.getGameTime());
        be.applyJob();
        be.job = JOB_NONE;
        be.progress = 0;
        be.energySpent = 0;
        be.setWorkingState(false);
        be.playAt(ModSounds.UPGRADE_BENCH_FINISH.get(), 0.8f);
        be.sync();
    }

    private void applyJob() {
        ItemStack s = scouter();
        if (s.isEmpty()) return;

        if (job == JOB_REPAIR) {
            ScouterStacks.repair(s);
            return;
        }
        if (job == JOB_RADAR) {
            com.hmc.zenkai.feature.radar.RadarTier.setLevel(s, com.hmc.zenkai.feature.radar.RadarTier.level(s) + 1);
            return;
        }
        ScouterUpgrade u = upgradeOf(job);
        if (u == null) return;
        ScouterUpgrades up = ScouterStacks.upgrades(s);
        int next = up.nextLevel(u);
        if (next > 0) ScouterStacks.setUpgrades(s, up.with(u, next));
    }

    /** Coste del trabajo en curso. */
    public ScouterUpgradeCost currentCost() {
        if (job == JOB_REPAIR) return ScouterRepair.benchCost();
        if (job == JOB_RADAR) return com.hmc.zenkai.feature.radar.RadarUpgradeCost.forLevel(com.hmc.zenkai.feature.radar.RadarTier.level(scouter()) + 1);
        ScouterUpgrade u = upgradeOf(job);
        if (u == null) return ScouterUpgradeCost.FREE;
        int next = ScouterStacks.upgrades(scouter()).nextLevel(u);
        return next < 0 ? ScouterUpgradeCost.FREE : ScouterUpgradeCost.forLevel(u, next);
    }

    @Nullable
    private static ScouterUpgrade upgradeOf(int ordinal) {
        ScouterUpgrade[] v = ScouterUpgrade.values();
        return (ordinal >= 0 && ordinal < v.length) ? v[ordinal] : null;
    }

    @Nullable
    private ServerPlayer ownerPlayer(Level level) {
        if (owner == null || level.getServer() == null) return null;
        return level.getServer().getPlayerList().getPlayer(owner);
    }

    private void setWorkingState(boolean working) {
        if (level == null) return;
        BlockState st = getBlockState();
        if (st.hasProperty(UpgradeBenchBlock.WORKING)
                && st.getValue(UpgradeBenchBlock.WORKING) != working) {
            level.setBlock(worldPosition, st.setValue(UpgradeBenchBlock.WORKING, working), 3);
        }
    }

    // ── Menú ─────────────────────────────────────────────────────────────────

    @Override
    protected @NotNull Component getDefaultName() {
        return Component.translatable("block.zenkai.upgrade_bench");
    }

    @Override
    protected @NotNull AbstractContainerMenu createMenu(int id, @NotNull Inventory inv) {
        return new UpgradeBenchMenu(id, inv, this, data);
    }

    // ── Persistencia y sincronización ────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        machineLock.load(tag);
        for (int i = 0; i < items.size(); i++) items.set(i, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, reg);
        job = tag.contains("Job") ? tag.getInt("Job") : JOB_NONE;
        progress = tag.getInt("Progress");
        pause = PauseReason.byId(tag.getInt("Pause"));
        energySpent = tag.getInt("EnergySpent");
        energy.load(tag);
        portConfig.load(tag);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        // Arranca con el estado REAL del slot. Sin esto, cargar una partida con el scouter
        // dentro haría sonar "insert" en el primer setChanged, porque hadScouter estaría en
        // false y el banco creería que acaban de meterlo.
        hadScouter = !scouter().isEmpty();
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        machineLock.save(tag);
        ContainerHelper.saveAllItems(tag, items, reg);
        tag.putInt("Job", job);
        tag.putInt("Progress", progress);
        tag.putInt("Pause", pause.ordinal());
        tag.putInt("EnergySpent", energySpent);
        energy.save(tag);
        portConfig.save(tag);
        if (owner != null) tag.putUUID("Owner", owner);
    }

    /** El cliente necesita el ItemStack del slot para RENDERIZAR el scouter sobre el bloque
     *  aunque no haya nadie con la GUI abierta. */
    @Override
    public @NotNull CompoundTag getUpdateTag(HolderLookup.@NotNull Provider reg) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, reg);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Solo marca para guardar. Sin difusión: lo llama el progreso, que corre cada tick. */
    private void markDirty() {
        if (level != null) level.blockEntityChanged(worldPosition);
    }

    /** Un solo sitio para reproducir sonidos del banco. Categoría BLOCKS y posición del
     *  bloque: el banco es la fuente, no el jugador. */
    private void playAt(SoundEvent sound, float volume) {
        if (level == null || level.isClientSide) return;
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, 1.0f);
    }

    /** Suena al meter o sacar el aparato. Se compara contra el estado anterior porque
     *  setChanged no dice QUÉ cambió, solo que algo cambió. */
    private void checkScouterSound() {
        if (level == null || level.isClientSide) return;
        boolean now = !scouter().isEmpty();
        if (now != hadScouter) {
            hadScouter = now;
            playAt(now ? ModSounds.UPGRADE_BENCH_INSERT.get()
                    : ModSounds.UPGRADE_BENCH_REMOVE.get(), 0.6f);
        }
    }

    /**
     * Guarda Y difunde. Hoy es un alias de setChanged(), que ya hace las dos cosas — se
     * mantiene como manera aparte porque nombra la INTENCIÓN en los sitios donde el cliente
     * tiene que enterarse sí o sí: el scouter de la mesa, el fin del trabajo y el motivo de
     * pausa (que apaga el bucle de sonido).
     * Antes difundía por su cuenta ADEMÁS de lo que hace setChanged, y salían dos paquetes
     * de bloque por cada cambio.
     */
    private void sync() {
        setChanged();
    }

    /**
     * Vanilla lo llama cuando cambia el contenido del slot (meter o sacar el scouter), y eso
     * SÍ hay que difundirlo o el modelo de la mesa se queda con el aparato anterior.
     */
    @Override
    public void setChanged() {
        super.setChanged();
        if (level != null && !level.isClientSide) {
            checkScouterSound();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    // ── GeckoLib ─────────────────────────────────────────────────────────────

    /**
     * Reposo, trabajo y remate. El remate (los brazos se levantan y el aro sube) no necesita aviso del servidor: es lo que toca
     * cuando el controlador venía de «working» y el bloque ya no trabaja, así que también sale al cancelar.
     */
    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 5, state -> {
            boolean working = getBlockState().hasProperty(UpgradeBenchBlock.WORKING)
                    && getBlockState().getValue(UpgradeBenchBlock.WORKING);
            if (working) return state.setAndContinue(WORKING);
            RawAnimation now = state.getController().getCurrentRawAnimation();
            return state.setAndContinue(now == WORKING || now == FINISH ? FINISH : IDLE);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override
    public double getTick(Object object) {
        return this.level != null ? this.level.getGameTime() : 0;
    }
}