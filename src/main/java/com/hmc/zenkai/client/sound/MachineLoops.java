package com.hmc.zenkai.client.sound;

import com.hmc.zenkai.feature.machinesound.MachineSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Bucles de las máquinas, uno por posición (mismo patrón que {@link ScouterBenchSounds}: el mapa evita apilar bucles).
 * Los enciende el paquete de arranque ({@link #toggle}), el {@code animateTick} del bloque ({@link #ensure}, para quien
 * llega con la máquina ya en marcha) o el propio block entity (el Motor de Ki, que no tiene blockstate de encendido).
 *
 * <p>TOPE ({@link #MAX_LOOPS}): con muchas máquinas juntas cada bucle ocupa un canal de audio y todo se mezcla en una
 * pasta. Pasado el tope no arranca otro hasta que se libere uno; {@code ensure} lo reintenta en el siguiente muestreo.
 */
public final class MachineLoops {
    private MachineLoops() {}

    private static final int MAX_LOOPS = 6;
    private static final Map<BlockPos, MachineLoopSound> ACTIVE = new HashMap<>();

    /** Mira el blockstate (lit/active) de una posición del mundo cliente. */
    private static BooleanSupplier stateOn(BlockPos pos) {
        return () -> {
            Level l = Minecraft.getInstance().level;
            return l != null && l.isLoaded(pos) && MachineSounds.isOn(l.getBlockState(pos));
        };
    }

    /** Paquete del servidor: la máquina acaba de encenderse. Toca el arranque y levanta el bucle. */
    public static void toggle(BlockPos pos, MachineSounds kind, boolean on) {
        Minecraft mc = Minecraft.getInstance();
        if (!on || mc.level == null) return;   // el apagado lo decide el bucle (ver MachineLoopSound)
        BlockPos key = pos.immutable();
        if (start(key, kind, stateOn(key)) ) {
            mc.level.playLocalSound(key, kind.start.get(), SoundSource.BLOCKS, 0.7f, 1.0f, false);
        }
    }

    /** Desde {@code animateTick}: si la máquina está encendida y no suena su bucle, lo arranca (sin sonido de arranque). */
    public static void ensure(Level level, BlockPos pos, BlockState state, MachineSounds kind) {
        if (!MachineSounds.isOn(state)) return;
        BlockPos key = pos.immutable();
        start(key, kind, stateOn(key));
    }

    /**
     * Desde un block entity sin blockstate de encendido. {@code announce} = la máquina acaba de encenderse delante de
     * nosotros (suena el arranque); si no, es una máquina que ya estaba en marcha al llegar.
     */
    public static void ensure(BlockPos pos, MachineSounds kind, BooleanSupplier on, boolean announce) {
        BlockPos key = pos.immutable();
        if (start(key, kind, on) && announce) {
            Minecraft.getInstance().level.playLocalSound(key, kind.start.get(), SoundSource.BLOCKS, 0.7f, 1.0f, false);
        }
    }

    /** @return true si se creó un bucle nuevo (no existía, o ya había terminado). */
    private static boolean start(BlockPos key, MachineSounds kind, BooleanSupplier on) {
        MachineLoopSound cur = ACTIVE.get(key);
        if (cur != null && !cur.isStopped()) return false;
        // Se descartan las paradas y las «fantasma» (el motor de sonido nunca las arrancó: no ocupan canal ni tickean).
        var sm = Minecraft.getInstance().getSoundManager();
        long now = System.currentTimeMillis();
        ACTIVE.values().removeIf(s -> s.isStopped() || (now - s.createdMs > 1500 && !sm.isActive(s)));
        if (ACTIVE.size() >= MAX_LOOPS) return false;
        MachineLoopSound loop = new MachineLoopSound(key, kind, on);
        ACTIVE.put(key, loop);
        Minecraft.getInstance().getSoundManager().play(loop);
        return true;
    }

    /** Al salir del mundo: las posiciones del mundo anterior no deben quedarse. */
    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        ACTIVE.values().forEach(s -> mc.getSoundManager().stop(s));
        ACTIVE.clear();
    }
}
