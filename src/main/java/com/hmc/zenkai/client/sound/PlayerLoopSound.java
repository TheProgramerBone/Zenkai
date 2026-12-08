package com.hmc.zenkai.client.sound;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.function.Predicate;

/**
 * Bucle anclado a un jugador: suena desde donde está y lo SIGUE mientras se mueve, y se
 * apaga solo cuando la condición deja de cumplirse.
 * POR QUÉ SIGUE AL JUGADOR Y NO ES UN playSound EN EL SERVIDOR: un playSound se emite en una
 * coordenada y se queda ahí. Alguien cargando ki mientras vuela dejaría el zumbido flotando
 * en el punto donde empezó. Actualizar x/y/z en tick() es lo que hace que el sonido viaje
 * con él, y eso solo se puede hacer desde el cliente.
 * SIGUE SIENDO POSICIONAL, que era el requisito: la categoría y las coordenadas hacen que se
 * atenúe con la distancia y que lo oigan los demás jugadores, no solo el dueño. Lo único que
 * es de cliente es QUIÉN lleva la cuenta; el estado que decide si suena (isChargingKi, turbo)
 * es del servidor y llega ya sincronizado.
 *
 * SONIDO QUE EVOLUCIONA (P2.5 del plan de auditorías, 2026-11-26): volumen y tono OBJETIVO ({@link #setTarget}) hacia los
 * que se acerca cada tick, en vez de valores fijos; al apagarse la condición se FUNDE a cero y entonces para (antes se
 * cortaba en seco). Puede pasar del tono 2,0 ({@link UnclampedPitch}). Si el jugador muere o desaparece, corte inmediato:
 * no puede quedarse sonando.
 */
public class PlayerLoopSound extends AbstractTickableSoundInstance implements UnclampedPitch {

    /** Acercamiento por tick al volumen/tono objetivo y fundido de salida. */
    private static final float APPROACH = 0.2f;
    private static final float FADE_OUT_PER_TICK = 0.08f;

    private final AbstractClientPlayer player;
    private final Predicate<AbstractClientPlayer> stillActive;
    private float targetVolume;
    private float targetPitch = 1.0f;
    private boolean retired;

    public PlayerLoopSound(SoundEvent event, AbstractClientPlayer player,
                           Predicate<AbstractClientPlayer> stillActive, float volume) {
        super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.player = player;
        this.stillActive = stillActive;

        this.looping = true;
        this.delay = 0;
        this.volume = volume;
        this.targetVolume = volume;
        this.pitch = 1.0f;

        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
    }

    public AbstractClientPlayer player() { return player; }

    /** Lo sustituye otro bucle (cambió el grupo de sonido del aura): se funde y para, aunque la condición siga. */
    public void retire() { this.retired = true; }

    /** Arranca casi en silencio y sube hasta {@code volume}: para entrar fundido sobre el bucle que se retira. */
    public PlayerLoopSound fadeIn() {
        this.volume = 0.02f;
        return this;
    }

    @Override
    public boolean canStartSilent() { return true; }

    /** Volumen y tono hacia los que irá el bucle en los próximos ticks. */
    public void setTarget(float volume, float pitch) {
        this.targetVolume = Math.max(0f, volume);
        this.targetPitch = pitch;
    }

    @Override
    public void tick() {
        if (player.isRemoved() || !player.isAlive()) {
            stop();
            return;
        }
        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
        if (retired || !stillActive.test(player)) {
            this.volume -= FADE_OUT_PER_TICK;
            if (this.volume <= 0.01f) stop();
            return;
        }
        this.volume += (targetVolume - volume) * APPROACH;
        this.pitch += (targetPitch - pitch) * APPROACH;
    }
}
