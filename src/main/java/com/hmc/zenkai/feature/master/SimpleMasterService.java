package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Servicio de maestro sin estado propio. Su texto sale de las claves {@code master.zenkai.<maestro>.service.<id>} (nombre) y
 * {@code ….desc} (qué hace). {@code lock} devuelve por qué NO se puede usar ahora, o null; es la única condición: la enseña la
 * pantalla y la vuelve a comprobar {@link #claim}, así que las dos no pueden separarse. {@code action} devuelve false si al
 * final no pudo hacer nada (ya habrá dicho por qué): entonces no se gasta el plazo.
 */
public record SimpleMasterService(String master, String id, Function<ServerPlayer, @Nullable Component> lock,
                                  Predicate<ServerPlayer> action) implements MasterService {

    public SimpleMasterService(String master, String id, Function<ServerPlayer, @Nullable Component> lock,
                               Consumer<ServerPlayer> action) {
        this(master, id, lock, sp -> { action.accept(sp); return true; });
    }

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
        return available(sp) && action.test(sp);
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

    /** Un servicio de una vez por semana de juego. */
    public static SimpleMasterService weekly(String master, String id, Function<ServerPlayer, @Nullable Component> extra,
                                             Predicate<ServerPlayer> action) {
        return every(master, id, 7, "master.zenkai.service.wait", extra, action);
    }

    /**
     * Un servicio cada {@code days} días de juego. Solo gasta el plazo si {@code action} devuelve true. {@code waitKey} recibe
     * los días que faltan.
     */
    public static SimpleMasterService every(String master, String id, int days, String waitKey,
                                            Function<ServerPlayer, @Nullable Component> extra, Predicate<ServerPlayer> action) {
        String f = favor(master, id);
        return new SimpleMasterService(master, id, sp -> {
            Component wait = waiting(sp, f, days, waitKey);
            return wait != null ? wait : extra.apply(sp);
        }, (Predicate<ServerPlayer>) sp -> {
            if (!action.test(sp)) return false;
            MasterFavors.mark(sp, f);
            return true;
        });
    }

    /** Cuánto falta para volver a usarlo, o null si ya se puede. */
    static @Nullable Component waiting(ServerPlayer sp, String favor, int days, String waitKey) {
        long left = MasterFavors.daysLeft(sp, favor, days);
        if (left <= 0) return null;
        return left == 1 ? Component.translatable("master.zenkai.service.tomorrow")
                : Component.translatable(waitKey, ZenkaiNumbers.screen(left));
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
