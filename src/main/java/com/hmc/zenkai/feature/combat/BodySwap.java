package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.content.entity.namek.GinyuEntity;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * El Cambio de Ginyu: durante unos segundos él pelea con tu aspecto y tu fuerza, y tú con los suyos a media potencia (en Namek
 * tampoco supo sacarle partido al cuerpo de Goku). Es SOLO un multiplicador y un dibujo: nadie toca inventario, atributos,
 * formas ni progreso, así que al acabar no hay nada que restaurar ni que se pueda perder si el servidor se cae a mitad.
 * <p>
 * El estado vive en datos sincronizados de {@link GinyuEntity}; estos mapas solo sirven para llegar a él desde el jugador.
 */
public final class BodySwap {
    private BodySwap() {}

    public static final int TICKS = 400;
    /** Lo que el jugador logra sacarle al cuerpo de Ginyu. */
    private static final double BORROWED_USE = 0.5;
    private static final double MIN_SHARE = 0.3;
    /** Cuánto puede cambiar Ginyu: ni una pelea imposible ni un muñeco. */
    private static final double MIN_THEFT = 0.6, MAX_THEFT = 1.6;

    private static final Map<Integer, GinyuEntity> SERVER = new ConcurrentHashMap<>(), CLIENT = new ConcurrentHashMap<>();

    private static Map<Integer, GinyuEntity> side(boolean client) { return client ? CLIENT : SERVER; }

    /** Con quién tiene cambiado el cuerpo, o null. */
    public static @Nullable GinyuEntity of(Player p) {
        Map<Integer, GinyuEntity> map = side(p.level().isClientSide());
        if (map.isEmpty()) return null;
        GinyuEntity g = map.get(p.getId());
        if (g == null) return null;
        if (g.isAlive() && !g.isRemoved() && g.level() == p.level() && g.swapPartner() == p.getId()) return g;
        map.remove(p.getId());
        return null;
    }

    public static void track(GinyuEntity g) {
        if (g.swapPartner() >= 0) side(g.level().isClientSide()).put(g.swapPartner(), g);
    }

    /** Multiplicador de stats del jugador mientras dura; 1 si no hay cambio. */
    public static double factor(Player p) {
        GinyuEntity g = of(p);
        return g == null ? 1.0 : g.swapShare();
    }

    public static boolean start(GinyuEntity ginyu, ServerPlayer sp) {
        EntityStats stats = ZenkaiStats.entityStats(ginyu);
        if (stats == null || ginyu.swapPartner() >= 0 || of(sp) != null || !PlayerStatsAttachment.get(sp).isRaceChosen()) return false;
        double his = Math.max(1.0, stats.getPowerLevel()), yours = Math.max(1.0, PlayerStatsAttachment.get(sp).getPowerLevel());
        // Nunca por encima de 1: el cambio no puede salirle a cuenta a quien lo recibe.
        double share = Math.max(MIN_SHARE, Math.min(1.0, his * BORROWED_USE / yours));
        stats.setBorrowed(Math.max(MIN_THEFT, Math.min(MAX_THEFT, yours / his)));
        ginyu.beginSwap(sp, (float) share, TICKS);
        track(ginyu);
        sp.displayClientMessage(Component.translatable("messages.zenkai.ginyu.swapped"), true);
        flash(ginyu);
        return true;
    }

    /** Deshace el cambio; vale llamarla aunque no lo haya. */
    public static void end(GinyuEntity ginyu) {
        int partner = ginyu.swapPartner();
        if (partner < 0) return;
        SERVER.remove(partner);
        EntityStats stats = ZenkaiStats.entityStats(ginyu);
        if (stats != null) stats.setBorrowed(1.0);
        ginyu.clearSwap();
        if (ginyu.level().getEntity(partner) instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.translatable("messages.zenkai.ginyu.restored"), true);
        }
        flash(ginyu);
    }

    private static void flash(GinyuEntity g) {
        g.level().playSound(null, g.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.4f, 0.8f);
    }
}
