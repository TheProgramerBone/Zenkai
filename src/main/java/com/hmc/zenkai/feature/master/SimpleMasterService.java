package com.hmc.zenkai.feature.master;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Servicio de maestro sin estado propio. Su texto sale de las claves {@code master.zenkai.<maestro>.service.<id>} (nombre) y
 * {@code ….desc} (qué hace). {@code lock} devuelve por qué NO se puede usar ahora, o null; es la única condición: la enseña la
 * pantalla y la vuelve a comprobar {@link #claim}, así que las dos no pueden separarse.
 */
public record SimpleMasterService(String master, String id, Function<ServerPlayer, @Nullable Component> lock,
                                  Consumer<ServerPlayer> action) implements MasterService {

    private String key() { return "master.zenkai." + master + ".service." + id; }

    @Override public Component label(ServerPlayer sp) { return Component.translatable(key()); }
    @Override public Component description(ServerPlayer sp) { return Component.translatable(key() + ".desc"); }
    @Override public boolean available(ServerPlayer sp) { return lock.apply(sp) == null; }

    @Override
    public Component tooltip(ServerPlayer sp) {
        Component why = lock.apply(sp);
        return why == null ? Component.empty() : why;
    }

    @Override
    public boolean claim(ServerPlayer sp) {
        if (!available(sp)) return false;
        action.accept(sp);
        return true;
    }

    /** Clave con la que {@link MasterFavors} recuerda este servicio. */
    public static String favor(String master, String id) { return master + "/" + id; }

    /** Un servicio de una vez al día; {@code extra} añade otra condición (o null). */
    public static SimpleMasterService daily(String master, String id, Function<ServerPlayer, @Nullable Component> extra,
                                            Consumer<ServerPlayer> action) {
        String f = favor(master, id);
        return new SimpleMasterService(master, id,
                sp -> MasterFavors.usedToday(sp, f) ? Component.translatable("master.zenkai.service.tomorrow") : extra.apply(sp),
                sp -> { MasterFavors.mark(sp, f); action.accept(sp); });
    }

    /** Un servicio de una sola vez por jugador. */
    public static SimpleMasterService once(String master, String id, Function<ServerPlayer, @Nullable Component> extra,
                                           Consumer<ServerPlayer> action) {
        String f = favor(master, id);
        return new SimpleMasterService(master, id,
                sp -> MasterFavors.usedEver(sp, f) ? Component.translatable("master.zenkai.service.already") : extra.apply(sp),
                sp -> { MasterFavors.mark(sp, f); action.accept(sp); });
    }

    /** Al inventario, y al suelo solo si no cabe. */
    public static void give(ServerPlayer sp, ItemStack stack) {
        if (!sp.getInventory().add(stack)) sp.drop(stack, false);
    }
}
