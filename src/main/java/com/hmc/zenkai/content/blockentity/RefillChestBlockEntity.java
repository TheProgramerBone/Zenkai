package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.CompoundContainer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cofre que se rellena: pensado para la Habitación del Tiempo y para mapas y servidores. Se rellena solo pasado su plazo (de fábrica, un día de juego) y solo si está vacía. Solo se
 * puede sacar: ni guardar cosas en él ni vaciarlo con tolvas. El cierre dice desde fuera si queda algo
 * ({@link RefillChestBlock#FULL}). Un cofre doble se rellena y se ilumina entero.
 *
 * <p>Sirve para cualquier botín: la última {@code LootTable} que se le ponga (con {@code /setblock}, {@code /data} o en una
 * estructura) queda recordada en {@code refill_table} y es la de cada relleno. Sin ninguna, la comida ({@link #FOOD}).
 * El plazo propio va en {@code refill_ticks}. Con {@code per_player} cada jugador tiene su propio
 * botín y su propio plazo, y nadie ve ni gasta el de otro; ahí el cierre queda siempre encendido, porque depende de quién mire.
 * Las tres cosas se editan en creativo agachándose y pulsando con la mano vacía.
 */
public class RefillChestBlockEntity extends ChestBlockEntity {

    public static final ResourceKey<LootTable> FOOD = ResourceKey.create(Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "chests/htc"));
    public static final long REFILL_TICKS = 24_000L;
    /** Un año de verdad: tope solo para que una cifra absurda no desborde. */
    public static final long MAX_REFILL_TICKS = 20L * 3600 * 24 * 365;
    private static final int CHECK_EVERY = 20;
    private static final long NEVER = -1L;

    private long lastFill = NEVER;
    /** La tabla propia de este cofre, o null para la de la otra mitad o la comida. */
    @Nullable private ResourceKey<LootTable> refillTable;
    /** El plazo propio en ticks, o 0 para el de la otra mitad o el de fábrica. */
    private long refillTicks;
    /** Botín aparte para cada jugador. */
    private boolean perPlayer;
    private final Map<UUID, Loot> personal = new HashMap<>();

    /**
     * Quién tiene la tapa abierta. El de vanilla solo reconoce como suyos el propio cofre y su doble: con botín personal el menú
     * mira una vista aparte, su recuento periódico daba cero y, al cerrar, restaba otra vez y la tapa se quedaba abierta.
     */
    private final ContainerOpenersCounter openers = new ContainerOpenersCounter() {
        @Override protected void onOpen(Level level, BlockPos pos, BlockState state) { lidSound(SoundEvents.CHEST_OPEN); }
        @Override protected void onClose(Level level, BlockPos pos, BlockState state) { lidSound(SoundEvents.CHEST_CLOSE); }

        @Override
        protected void openerCountChanged(Level level, BlockPos pos, BlockState state, int before, int now) {
            level.blockEvent(pos, state.getBlock(), 1, now);   // mueve la tapa en los clientes
        }

        @Override
        protected boolean isOwnContainer(Player player) {
            return player.containerMenu instanceof TakeOnlyMenu menu && menu.shows(RefillChestBlockEntity.this);
        }
    };

    /** Lo que le queda a un jugador en esta mitad, y cuándo se le llenó. */
    private static final class Loot {
        final NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
        long lastFill = NEVER;

        boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    }

    public RefillChestBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.REFILL_CHEST.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RefillChestBlockEntity be) {
        if ((level.getGameTime() + pos.asLong()) % CHECK_EVERY != 0) return;
        if (be.perPlayer()) {   // cada uno lo suyo, y se mira al abrir
            be.showFull(true);
            return;
        }
        long now = level.getGameTime();
        RefillChestBlockEntity other = be.otherHalf();
        // Guardado en una estructura desde un mundo con más tiempo: su reloj no vale aquí.
        if (be.lastFill > now) be.lastFill = NEVER;
        // Una mitad recién puesta se llena ya; desde entonces las dos van juntas.
        long last = other == null || other.lastFill == NEVER ? be.lastFill : Math.max(be.lastFill, other.lastFill);
        boolean rested = now - last >= be.refillTicks();
        if (be.isEmpty() && be.lastFill == NEVER) {
            be.refill(now);
        } else if (rested && be.isEmpty() && (other == null || other.isEmpty())) {
            be.refill(now);
            if (other != null) other.refill(now);
        }
        be.showFull(!be.isEmpty() || other != null && !other.isEmpty());
    }

    /** La otra mitad de un cofre doble, o null. */
    private @Nullable RefillChestBlockEntity otherHalf() {
        BlockState state = getBlockState();
        if (level == null || state.getValue(RefillChestBlock.TYPE) == ChestType.SINGLE) return null;
        return level.getBlockEntity(worldPosition.relative(RefillChestBlock.getConnectedDirection(state))) instanceof RefillChestBlockEntity o
                && o.getBlockState().getValue(RefillChestBlock.TYPE) == state.getValue(RefillChestBlock.TYPE).getOpposite() ? o : null;
    }

    /** La tabla con la que se rellena de verdad. */
    public ResourceKey<LootTable> refillTable() {
        if (refillTable != null) return refillTable;
        RefillChestBlockEntity other = otherHalf();
        return other != null && other.refillTable != null ? other.refillTable : FOOD;
    }

    /** El plazo que cuenta de verdad, en ticks. */
    public long refillTicks() {
        if (refillTicks > 0) return refillTicks;
        RefillChestBlockEntity other = otherHalf();
        return other != null && other.refillTicks > 0 ? other.refillTicks : REFILL_TICKS;
    }

    public boolean perPlayer() {
        if (perPlayer) return true;
        RefillChestBlockEntity other = otherHalf();
        return other != null && other.perPlayer;
    }

    /** Lo que se guarda desde el editor, en las dos mitades. Con {@code now} se vacía y se rellena en el acto, para cada jugador. */
    public void configure(ResourceKey<LootTable> table, long ticks, boolean personalLoot, boolean now) {
        RefillChestBlockEntity other = otherHalf();
        for (RefillChestBlockEntity half : other == null ? new RefillChestBlockEntity[]{this} : new RefillChestBlockEntity[]{this, other}) {
            half.refillTable = table;
            half.refillTicks = Math.clamp(ticks, 20L, MAX_REFILL_TICKS);
            if (now || half.perPlayer != personalLoot) {   // al cambiar de modo, lo del otro modo no se queda escondido dentro
                half.personal.clear();
                half.clearContent();
                half.lastFill = NEVER;
            }
            half.perPlayer = personalLoot;
            if (now && !personalLoot && half.level != null) half.refill(half.level.getGameTime());
            half.setChanged();
        }
    }

    /** El botín de {@code player} en las mitades dadas, rellenado si le toca. Como el común: solo con las dos vacías y descansadas. */
    private static Container[] personal(Player player, RefillChestBlockEntity... halves) {
        Container[] views = new Container[halves.length];
        if (!(halves[0].level instanceof ServerLevel level)) return views;
        long now = level.getGameTime(), last = NEVER;
        boolean empty = true;
        for (int i = 0; i < halves.length; i++) {
            Loot loot = halves[i].personal.computeIfAbsent(player.getUUID(), id -> new Loot());
            if (loot.lastFill > now) loot.lastFill = NEVER;
            last = Math.max(last, loot.lastFill);
            empty &= loot.isEmpty();
            views[i] = new PersonalView(halves[i], loot);
        }
        for (int i = 0; i < halves.length; i++) {
            Loot loot = halves[i].personal.get(player.getUUID());
            if (loot.lastFill != NEVER && !(empty && now - last >= halves[i].refillTicks())) continue;
            var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(halves[i].worldPosition))
                    .withLuck(player.getLuck()).withParameter(LootContextParams.THIS_ENTITY, player).create(LootContextParamSets.CHEST);
            level.getServer().reloadableRegistries().getLootTable(halves[i].refillTable()).fill(views[i], params, level.random.nextLong());
            loot.lastFill = now;
            halves[i].setChanged();
        }
        return views;
    }

    /** La mitad de un cofre tal como la ve un jugador: escribe en su botín, y la tapa y la distancia son las del bloque. */
    private static final class PersonalView extends SimpleContainer {
        private final RefillChestBlockEntity chest;
        private final Loot loot;

        PersonalView(RefillChestBlockEntity chest, Loot loot) {
            super(loot.items.toArray(ItemStack[]::new));
            this.chest = chest;
            this.loot = loot;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            for (int i = 0; i < loot.items.size(); i++) loot.items.set(i, getItem(i));
            chest.setChanged();
        }

        @Override public boolean stillValid(@NotNull Player player) { return chest.stillValid(player); }
        @Override public void startOpen(@NotNull Player player) { chest.startOpen(player); }
        @Override public void stopOpen(@NotNull Player player) { chest.stopOpen(player); }
    }

    /** Cuántos tienen la tapa abierta. */
    public int openers() { return openers.getOpenerCount(); }

    @Override
    public void startOpen(@NotNull Player player) {
        if (!remove && level != null && !player.isSpectator()) openers.incrementOpeners(player, level, worldPosition, getBlockState());
    }

    @Override
    public void stopOpen(@NotNull Player player) {
        if (!remove && level != null && !player.isSpectator()) openers.decrementOpeners(player, level, worldPosition, getBlockState());
    }

    @Override
    public void recheckOpen() {
        if (!remove && level != null) openers.recheckOpeners(level, worldPosition, getBlockState());
    }

    /** Como el de vanilla: el cofre doble suena una vez, desde el medio. */
    private void lidSound(SoundEvent sound) {
        BlockState state = getBlockState();
        ChestType type = state.getValue(RefillChestBlock.TYPE);
        if (level == null || type == ChestType.LEFT) return;
        Vec3 at = Vec3.atCenterOf(worldPosition);
        if (type == ChestType.RIGHT) at = at.add(Vec3.atLowerCornerOf(RefillChestBlock.getConnectedDirection(state).getNormal()).scale(0.5));
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 0.5f, level.random.nextFloat() * 0.1f + 0.9f);
    }

    /** En modo personal la tabla no se vuelca en el cofre común: ese botín no lo vería nadie. */
    @Override
    public void unpackLootTable(@Nullable Player player) {
        if (!perPlayer()) super.unpackLootTable(player);
    }

    private void refill(long now) {
        if (level == null) return;
        super.setLootTable(refillTable());
        setLootTableSeed(level.random.nextLong());
        unpackLootTable(null);
        lastFill = now;
        setChanged();
    }

    /** Quien le pone una tabla (estructura, comando u otro código) elige también la de los próximos rellenos. */
    @Override
    public void setLootTable(@Nullable ResourceKey<LootTable> table) {
        super.setLootTable(table);
        if (table != null) refillTable = table;
    }

    private void showFull(boolean full) {
        if (level == null) return;
        BlockState state = getBlockState();
        if (state.getValue(RefillChestBlock.FULL) != full) level.setBlock(worldPosition, state.setValue(RefillChestBlock.FULL, full), 3);
    }

    @Override
    protected @NotNull Component getDefaultName() { return Component.translatable("block.zenkai.refill_chest"); }

    @Override
    public boolean canPlaceItem(int slot, @NotNull ItemStack stack) { return false; }

    @Override
    public boolean canTakeItem(@NotNull Container target, int slot, @NotNull ItemStack stack) { return false; }

    @Override
    protected @NotNull AbstractContainerMenu createMenu(int id, @NotNull Inventory player) {
        return new TakeOnlyMenu(id, player, perPlayer() ? personal(player.player, this)[0] : this, 3, List.of(this));
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("last_fill", lastFill);
        if (perPlayer) tag.putBoolean("per_player", true);
        if (!personal.isEmpty()) {
            ListTag list = new ListTag();
            long now = level == null ? 0 : level.getGameTime();
            personal.forEach((id, loot) -> {
                // Vacío y ya descansado es lo mismo que no haber venido nunca: no se guarda, o un cofre de servidor crecería sin fin.
                if (loot.lastFill == NEVER || loot.isEmpty() && now - loot.lastFill >= refillTicks()) return;
                CompoundTag one = new CompoundTag();
                one.putUUID("player", id);
                one.putLong("last_fill", loot.lastFill);
                ContainerHelper.saveAllItems(one, loot.items, registries);
                list.add(one);
            });
            tag.put("personal", list);
        }
        if (refillTicks > 0) tag.putLong("refill_ticks", refillTicks);
        if (refillTable != null) tag.putString("refill_table", refillTable.location().toString());
    }

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        super.loadAdditional(tag, registries);
        lastFill = tag.contains("last_fill") ? tag.getLong("last_fill") : NEVER;
        perPlayer = tag.getBoolean("per_player");
        personal.clear();
        for (Tag t : tag.getList("personal", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) t;
            if (!one.hasUUID("player")) continue;
            Loot loot = new Loot();
            loot.lastFill = one.getLong("last_fill");
            ContainerHelper.loadAllItems(one, loot.items, registries);
            personal.put(one.getUUID("player"), loot);
        }
        refillTicks = Math.clamp(tag.getLong("refill_ticks"), 0L, MAX_REFILL_TICKS);
        ResourceLocation own = ResourceLocation.tryParse(tag.getString(LOOT_TABLE_TAG).isEmpty() ? tag.getString("refill_table") : tag.getString(LOOT_TABLE_TAG));
        refillTable = own == null || own.getPath().isEmpty() ? null : ResourceKey.create(Registries.LOOT_TABLE, own);
    }

    static MenuProvider doubleMenu(ChestBlockEntity a, ChestBlockEntity b) {
        return new SimpleMenuProvider((id, inv, player) -> {
            if (!a.canOpen(player) || !b.canOpen(player)) return null;
            Container both = a instanceof RefillChestBlockEntity one && b instanceof RefillChestBlockEntity two && one.perPlayer()
                    ? join(personal(player, one, two)) : new CompoundContainer(a, b);
            return new TakeOnlyMenu(id, inv, both, 6, List.of(a, b));
        }, a.hasCustomName() ? a.getDisplayName() : b.getDisplayName());
    }

    private static Container join(Container[] halves) { return new CompoundContainer(halves[0], halves[1]); }

    /** La ventana normal de cofre, con las ranuras de arriba de solo sacar. */
    private static final class TakeOnlyMenu extends ChestMenu {
        /** Los cofres cuyo botín enseña: el menú puede mirar una vista personal, no el bloque. */
        private final List<?> chests;

        /** ¿Enseña el botín de {@code chest}? */
        boolean shows(RefillChestBlockEntity chest) { return chests.contains(chest); }

        TakeOnlyMenu(int id, Inventory player, Container shown, int rows, List<?> chests) {
            super(rows == 6 ? MenuType.GENERIC_9x6 : MenuType.GENERIC_9x3, id, player, shown, rows);
            this.chests = chests;
        }

        @Override
        protected @NotNull Slot addSlot(@NotNull Slot slot) {
            if (slot.container instanceof Inventory) return super.addSlot(slot);
            return super.addSlot(new Slot(slot.container, slot.getContainerSlot(), slot.x, slot.y) {
                @Override
                public boolean mayPlace(@NotNull ItemStack stack) { return false; }
            });
        }

        /** Mayús+clic desde el inventario completaría un montón ya empezado sin preguntar a {@code mayPlace}. */
        @Override
        public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
            return index < getRowCount() * 9 ? super.quickMoveStack(player, index) : ItemStack.EMPTY;
        }
    }
}
