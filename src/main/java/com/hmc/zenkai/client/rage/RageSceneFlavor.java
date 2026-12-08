package com.hmc.zenkai.client.rage;

import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Lo que un despertar de Rage añade a la transformación larga ({@code client/longtransform/LongTransformScene}), que por sí
 * sola es genérica: la pose que impone o sugiere el acontecimiento, la nota que suena sobre el estallido y el subtítulo.
 * <p>
 * El {@code trigger} es el nombre de {@code RageTrigger} que viaja en {@code LongTransformPacket}; vacío o nulo significa que
 * la forma no llegó por Rage y ninguna de estas funciones aporta nada.
 */
public final class RageSceneFlavor {
    private RageSceneFlavor() {}

    public static boolean isRage(@Nullable String trigger) {
        return trigger != null && !trigger.isEmpty();
    }

    /** Pose que manda sobre la de la forma (rescate de un aliado: decidido por el usuario el 2026-11-13), o null. */
    public static @Nullable String forcedPose(@Nullable String trigger) {
        return "ALLY_RESCUED".equals(trigger) ? "resolve" : null;
    }

    /** Pose de duelo para una forma que no declara la suya, o null si la vía no es Rage. */
    public static @Nullable String fallbackPose(@Nullable String trigger) {
        return isRage(trigger) ? "kneel" : null;
    }

    /** Nota del acontecimiento (pérdida, mascota o rescate), o null. */
    public static @Nullable SoundEvent note(@Nullable String trigger) {
        return switch (trigger == null ? "" : trigger) {
            case "ALLY_RESCUED" -> ModSounds.RAGE_NOTE_RESCUE.get();
            case "PET_DEATH" -> ModSounds.RAGE_NOTE_PET.get();
            case "ALLY_DEATH", "ALLY_DIES_WHILE_DOWNED", "CRITICAL_SURVIVAL", "ALLY_DOWNED", "BODY_GESTURE" -> ModSounds.RAGE_NOTE_LOSS.get();
            default -> null;
        };
    }

    /** Clave del subtítulo de un despertar. */
    public static final String SUBTITLE_KEY = "zenkai.long_transform.subtitle.rage";
}
