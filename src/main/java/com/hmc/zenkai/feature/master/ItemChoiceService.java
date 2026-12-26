package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.compat.CuriosCompat;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntSupplier;

/**
 * Servicio que actúa sobre UN objeto que elige el jugador en su pantalla (comida para Bills, qué reparar, purificar...).
 * Vale cualquiera que lleve encima, no solo el de la mano. {@code days} = plazo en días de juego (0 = sin plazo), y solo se
 * gasta cuando el objeto se llega a usar.
 *
 * @param view      pantalla que abre el cliente ({@link #VIEW_ITEMS} o {@link #VIEW_FOOD})
 * @param extra     otra condición además del plazo y de tener algo que valga, o null
 * @param nothing   clave con la que se explica que no lleva nada que valga
 * @param apply     recibe el stack vivo, ya validado
 */
public record ItemChoiceService(String master, String id, String view, IntSupplier days,
                                Function<ServerPlayer, @Nullable Component> extra, BiPredicate<ServerPlayer, ItemStack> accepts,
                                String nothing, BiConsumer<ServerPlayer, ItemStack> apply) implements MasterService {

    public static final String VIEW_ITEMS = "items";
    public static final String VIEW_FOOD = "food";

    /** Un objeto que vale: hueco del inventario, o -1 y el id del hueco de Curios. */
    public record Choice(int slot, String curio, ItemStack stack) {}

    private String key() { return "master.zenkai." + master + ".service." + id; }

    @Override public Component label(ServerPlayer sp) { return Component.translatable(key()); }

    @Override
    public Component description(ServerPlayer sp) {
        return Component.translatable(key() + ".desc", MasterServiceRules.descriptionArgs(master, id));
    }

    /** El plazo y la condición propia, sin mirar lo que lleva encima. */
    private @Nullable Component blocked(ServerPlayer sp) {
        int wait = days.getAsInt();
        if (wait > 0) {
            Component left = SimpleMasterService.waiting(sp, SimpleMasterService.favor(master, id), wait,
                    "master.zenkai.service.wait");
            if (left != null) return left;
        }
        return extra.apply(sp);
    }

    private @Nullable Component lock(ServerPlayer sp) {
        Component why = blocked(sp);
        if (why != null) return why;
        return choices(sp).isEmpty() ? Component.translatable(nothing) : null;
    }

    @Override public boolean available(ServerPlayer sp) { return lock(sp) == null; }

    @Override
    public Component tooltip(ServerPlayer sp) {
        Component why = lock(sp);
        return why == null ? Component.empty() : why;
    }

    /** El inventario entero (armadura y mano secundaria incluidas) y lo puesto en Curios. */
    public List<Choice> choices(ServerPlayer sp) {
        List<Choice> out = new ArrayList<>();
        Inventory inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && accepts.test(sp, s)) out.add(new Choice(i, "", s));
        }
        for (String slot : CuriosCompat.allSlots(sp).stream().map(CuriosCompat.Equipped::id).distinct().toList()) {
            ItemStack s = CuriosCompat.findEquipped(sp, slot);   // el stack vivo; allSlots da copias
            if (!s.isEmpty() && accepts.test(sp, s)) out.add(new Choice(-1, slot, s));
        }
        return out;
    }

    /** Sin elegir: el de la mano si vale y, si no, el primero que valga. */
    @Override
    public boolean claim(ServerPlayer sp) {
        List<Choice> all = choices(sp);
        if (all.isEmpty()) return false;
        Choice pick = all.stream().filter(c -> c.stack() == sp.getMainHandItem()).findFirst().orElse(all.get(0));
        return use(sp, pick.slot(), pick.curio());
    }

    /** Lo que eligió el jugador. Llega de un cliente: se revalida el plazo y que ese hueco siga valiendo. */
    public boolean use(ServerPlayer sp, int slot, String curio) {
        return useHeld(sp, peek(sp, slot, curio));
    }

    /** El stack vivo de ese hueco, o EMPTY si no vale o hoy no toca. */
    public ItemStack peek(ServerPlayer sp, int slot, String curio) {
        if (lock(sp) != null) return ItemStack.EMPTY;
        return choices(sp).stream().filter(c -> c.slot() == slot && c.curio().equals(curio)).findFirst()
                .map(Choice::stack).orElse(ItemStack.EMPTY);
    }

    /** Saca del jugador lo elegido: una unidad si es comida, el montón entero si no. */
    public ItemStack take(ServerPlayer sp, int slot, String curio) {
        ItemStack live = peek(sp, slot, curio);
        return live.split(VIEW_FOOD.equals(view) ? 1 : live.getCount());
    }

    /** Cumple el servicio sobre {@code stack}, que puede ya no estar en el inventario. Revalida y solo entonces gasta el plazo. */
    public boolean useHeld(ServerPlayer sp, ItemStack stack) {
        if (stack.isEmpty() || blocked(sp) != null || !accepts.test(sp, stack)) return false;
        if (days.getAsInt() > 0) MasterFavors.mark(sp, SimpleMasterService.favor(master, id));
        apply.accept(sp, stack);
        return true;
    }
}
