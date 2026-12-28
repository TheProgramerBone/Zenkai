package com.hmc.zenkai.client.rage;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.resources.ResourceLocation;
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
            case "CRITICAL_SURVIVAL", "SOLO_SURVIVAL", "SELF_DOWNED" -> "defiance";
            default -> "kneel";
        };
    }

    /** Nota del acontecimiento (pérdida, mascota o rescate), o null. */
    public static @Nullable SoundEvent note(@Nullable String trigger) {
        return switch (trigger == null ? "" : trigger) {
            case "ALLY_RESCUED" -> ModSounds.RAGE_NOTE_RESCUE.get();
            case "PET_DEATH" -> ModSounds.RAGE_NOTE_PET.get();
            case "ALLY_DEATH", "ALLY_DIES_WHILE_DOWNED", "CRITICAL_SURVIVAL", "ALLY_DOWNED", "BODY_GESTURE", "SELF_DOWNED", "SOLO_SURVIVAL" -> ModSounds.RAGE_NOTE_LOSS.get();
            default -> null;
        };
    }

    /**
     * Escena PROPIA de la forma que se despierta (secuencias aprobadas por el usuario, 2026-12-27): manda sobre la pose por suceso,
     * que queda para las formas sin escena (addons). Null si no es de Rage o la forma no tiene.
     */
    public static @Nullable String scene(@Nullable ResourceLocation form, @Nullable String trigger) {
        if (!isRage(trigger) || form == null || !Zenkai.MOD_ID.equals(form.getNamespace())) return null;
        return switch (form.getPath()) {
            case "ssj1" -> "scene_ssj1";
            case "ssj2" -> "scene_ssj2";
            case "beast" -> "scene_beast";
            case "ssj_blue_evolution" -> "scene_blue_evolution";
            case "ssj_rose_evolution" -> "scene_rose_evolution";
            case "ikari" -> "scene_ikari";
            case "ssj_green" -> "scene_legendary";
            case "ssj_green_max" -> "scene_legendary_full";
            default -> null;
        };
    }

    /** Lo que DICE el personaje a mitad de la escena, o null. */
    public static @Nullable String line(@Nullable String scene) {
        return "scene_blue_evolution".equals(scene) ? "zenkai.rage.line.blue_evolution" : null;
    }

    /**
     * Cómo pasa el pelo (con ojos, cejas y cola) de la forma actual a la nueva en cada escena: {@code p} es el avance hasta el
     * estallido (0..1) y el resultado, cuánto de la forma nueva se ve.
     */
    public static float hair(String scene, float p) {
        return switch (scene) {
            // Krillin: parpadea negro y dorado, cada vez más rápido y más tiempo dorado, hasta quedarse.
            case "scene_ssj1" -> p < 0.45f ? 0f : p > 0.95f ? 1f
                    : Math.sin(Math.pow((p - 0.45f) / 0.5f, 2) * 40) > 0.6 - (p - 0.45f) * 2.2 ? 0.9f : 0.05f;
            // Gohan: aguanta y luego sube con el temblor.
            case "scene_ssj2" -> clamp(smooth((p - 0.3f) / 0.6f) + (p > 0.3f && p < 0.9f ? 0.12f * (float) Math.sin(p * 40) : 0f));
            // El pelo se alza despacio y vira a plata de golpe al final.
            case "scene_beast" -> p < 0.75f ? 0.45f * smooth((p - 0.2f) / 0.55f) : 0.45f + 0.55f * smooth((p - 0.75f) / 0.2f);
            // Se oscurece tras anunciarlo, chispeando.
            case "scene_blue_evolution" -> clamp(smooth((p - 0.55f) / 0.45f) + (p > 0.7f && p < 0.95f ? 0.1f * (float) Math.sin(p * 90) : 0f));
            case "scene_rose_evolution" -> smooth((p - 0.45f) / 0.55f);
            case "scene_ikari" -> smooth((p - 0.55f) / 0.45f);
            // Inmóvil, y el pelo cambia tras el grito: casi todo de golpe al final.
            case "scene_legendary" -> smooth((p - 0.7f) / 0.28f);
            // Tres tirones, como los músculos.
            case "scene_legendary_full" -> (smooth((p - 0.30f) / 0.08f) + smooth((p - 0.62f) / 0.08f) + smooth((p - 0.90f) / 0.1f)) / 3f;
            default -> p;
        };
    }

    private static float clamp(float x) { return Math.max(0f, Math.min(1f, x)); }

    private static float smooth(float x) { x = clamp(x); return x * x * (3f - 2f * x); }

    /** Clave del subtítulo de un despertar. */
    public static final String SUBTITLE_KEY = "zenkai.long_transform.subtitle.rage";
}
