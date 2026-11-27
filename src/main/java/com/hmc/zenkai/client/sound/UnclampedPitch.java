package com.hmc.zenkai.client.sound;

/**
 * Marca de un sonido propio que puede pasar del tono 2,0 (y bajar de 0,5) que recorta vanilla en
 * SoundEngine.calculatePitch (mixin SoundPitchMixin, P2.5 del plan de auditorías, 2026-11-26). La marca acota el cambio a
 * NUESTRAS instancias: ningún sonido de vanilla ni de otro mod cambia de tono.
 */
public interface UnclampedPitch {
    /** Límites que se aplican en su lugar (OpenAL acepta más, pero por encima de 4 ya no se reconoce el sonido). */
    float MIN = 0.25f, MAX = 4.0f;
}
