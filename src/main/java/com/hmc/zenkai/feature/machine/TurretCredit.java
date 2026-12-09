package com.hmc.zenkai.feature.machine;

import com.hmc.zenkai.mixin.LivingEntityPlayerCreditAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Las muertes de la torreta cuentan como del dueño SOLO para lo que vanilla da por «lo hirió un jugador»: XP, botín de
 * jugador, logros y estadísticas (decisión del usuario, 2026-12-08). El disparo sigue SIN causante: así no entra en el
 * cálculo de daño del jugador, no da TP, karma, sangres ni furia (granjas AFK), no hace PvP por el lado del causante y el
 * mob no se vuelve contra un dueño lejano. Con el dueño desconectado, o sin dueño, no hay crédito.
 */
public final class TurretCredit {
    private TurretCredit() {}

    /** Los mismos ticks que deja un golpe de jugador en vanilla. */
    private static final int CREDIT_TICKS = 100;

    /** El dueño si está conectado (en la dimensión que sea), o null. */
    @Nullable
    public static Player online(ServerLevel level, @Nullable UUID owner) {
        if (owner == null) return null;
        Player p = level.getServer().getPlayerList().getPlayer(owner);
        // Respaldo por dimensión: los jugadores de los gametests no están en la lista del servidor.
        return p != null ? p : level.getPlayerByUUID(owner);
    }

    /** Anota al dueño como último jugador que hirió a {@code target}. Llamar ANTES del golpe. */
    public static void mark(ServerLevel level, LivingEntity target, @Nullable UUID owner) {
        Player p = online(level, owner);
        if (p == null) return;
        target.setLastHurtByPlayer(p);
        ((LivingEntityPlayerCreditAccessor) target).zenkai$setLastHurtByPlayerTime(CREDIT_TICKS);
    }
}
