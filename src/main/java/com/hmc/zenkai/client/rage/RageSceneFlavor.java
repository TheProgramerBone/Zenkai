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

    /**
     * Animación EXCLUSIVA de la furia, por suceso (decidido por el usuario el 2026-12-22): manda sobre la pose de la forma, y
     * ninguna transformación que no sea de Rage la usa. Null si la vía no es Rage. Cuatro clips: duelo ({@code kneel}: muerte de
     * aliado o mascota, gesto con el cuerpo y hechos de addon), aliado derribado ({@code reach}), rescate ({@code resolve}) y
     * sobrevivir al borde ({@code defiance}).
     */
    public static @Nullable String pose(@Nullable String trigger) {
        if (!isRage(trigger)) return null;
        return switch (trigger) {
            case "ALLY_DOWNED" -> "reach";
            case "ALLY_RESCUED" -> "resolve";
            case "CRITICAL_SURVIVAL" -> "defiance";
            default -> "kneel";
        };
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
