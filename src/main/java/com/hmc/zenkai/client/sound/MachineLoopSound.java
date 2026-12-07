package com.hmc.zenkai.client.sound;

import com.hmc.zenkai.feature.machinesound.MachineSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;

import java.util.function.BooleanSupplier;

/**
 * Bucle de una máquina trabajando. Sonido del BLOQUE (posición fija, categoría BLOCKS): se atenúa con la distancia y
 * lo oye cualquiera cerca.
 *
 * <p>SUAVIDAD (0.7.2, tras la queja de que «se traba»): el volumen sube y baja con rampas en vez de cortarse, y un
 * apagado solo cuenta tras {@link #GRACE} ticks seguidos en «apagada». Una máquina que parpadea entre trabajos (la
 * fabricadora al cambiar de pieza, el triturador entre objetos) ya no repite arranque y fin ni deja el bucle a
 * trompicones; también cubre el caso de que el paquete de arranque llegue unos ticks antes que el cambio de blockstate.
 * El sonido de fin lo toca el propio bucle al terminar de verdad.
 */
public class MachineLoopSound extends AbstractTickableSoundInstance {

    /** Ticks seguidos apagada antes de empezar a callarse. */
    private static final int GRACE = 40;
    private static final float FADE_IN = 0.08f, FADE_OUT = 0.10f;
    /** Volumen de crucero: más flojo que un one-shot, para que varias máquinas juntas no saturen. */
    public static final float TARGET = 0.38f;

    private final BlockPos pos;
    private final MachineSounds kind;
    private final BooleanSupplier on;
    private int offTicks = 0;
    private boolean fadingOut = false;

    public MachineLoopSound(BlockPos pos, MachineSounds kind, BooleanSupplier on) {
        super(kind.loop.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.pos = pos;
        this.kind = kind;
        this.on = on;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;   // entra con rampa, cuando de verdad está encendida
        this.pitch = 1.0f;
        this.x = pos.getX() + 0.5;
        this.y = pos.getY() + 0.5;
        this.z = pos.getZ() + 0.5;
    }

    /**
     * IMPRESCINDIBLE: el motor de sonido descarta sin avisar cualquier instancia con volumen 0 (y no la vuelve a mirar).
     * Como este bucle entra con rampa desde 0, sin esto no sonaba nunca (el Motor de Ki, la infusora, el imbuido y el
     * triturador quedaron mudos en la primera versión de las rampas).
     */
    @Override
    public boolean canStartSilent() { return true; }

    /** Instante de creación (ms): para detectar instancias que el motor de sonido nunca llegó a arrancar. */
    public final long createdMs = System.currentTimeMillis();

    @Override
    public void tick() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) { stop(); return; }
        boolean isOn = on.getAsBoolean();
        if (isOn) {
            offTicks = 0;
            fadingOut = false;
            volume = Math.min(TARGET, volume + FADE_IN);
            return;
        }
        if (++offTicks < GRACE && !fadingOut) {
            volume = Math.min(TARGET, volume + FADE_IN);   // sigue sonando durante la gracia
            return;
        }
        if (!fadingOut) fadingOut = true;
        volume = Math.max(0.0f, volume - FADE_OUT);
        if (volume <= 0.0f) {
            // Fin de verdad. Solo suena si se llegó a oír (no si se apagó antes de entrar).
            if (mc.level.isLoaded(pos)) {
                mc.level.playLocalSound(pos, kind.stop.get(), SoundSource.BLOCKS, 0.7f, 1.0f, false);
            }
            stop();
        }
    }
}
