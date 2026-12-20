package com.hmc.zenkai.client.sound;

import com.hmc.zenkai.client.aura.compose.AuraStyleManager;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Carácter sonoro de un aura: cuatro grupos según su FAMILIA visual (decidido por el usuario el 2026-12-07, un bucle por
 * grupo y la misma agrupación para la subida y el estallido de la transformación larga). Una familia nueva o desconocida
 * suena como la clásica. El audio sale de {@code tools/gen_aura_sfx.py} y {@code tools/gen_rage_scene_sfx.py}.
 */
public enum AuraSoundGroup {
    /** flame, candle y cualquier otra: conserva los eventos de siempre (cargar ki y turbo). */
    CLASSIC(ModSounds.KI_CHARGE, ModSounds.TURBO_LOOP, ModSounds.TRANSFORM_RISE_CLASSIC, ModSounds.TRANSFORM_BURST_CLASSIC),
    ELECTRIC(ModSounds.AURA_LOOP_ELECTRIC, ModSounds.AURA_LOOP_ELECTRIC, ModSounds.TRANSFORM_RISE_ELECTRIC, ModSounds.TRANSFORM_BURST_ELECTRIC),
    DIVINE(ModSounds.AURA_LOOP_DIVINE, ModSounds.AURA_LOOP_DIVINE, ModSounds.TRANSFORM_RISE_DIVINE, ModSounds.TRANSFORM_BURST_DIVINE),
    DARK(ModSounds.AURA_LOOP_DARK, ModSounds.AURA_LOOP_DARK, ModSounds.TRANSFORM_RISE_DARK, ModSounds.TRANSFORM_BURST_DARK);

    private final Supplier<SoundEvent> charge, turbo, rise, burst;

    AuraSoundGroup(Supplier<SoundEvent> charge, Supplier<SoundEvent> turbo, Supplier<SoundEvent> rise, Supplier<SoundEvent> burst) {
        this.charge = charge;
        this.turbo = turbo;
        this.rise = rise;
        this.burst = burst;
    }

    public SoundEvent loop(boolean turboOn) { return (turboOn ? turbo : charge).get(); }

    public SoundEvent rise() { return rise.get(); }

    public SoundEvent burst() { return burst.get(); }

    public static AuraSoundGroup ofFamily(String familyId) {
        return switch (familyId) {
            case "electric_flame" -> ELECTRIC;
            case "divine", "fire_god", "fire_blue", "divine_radiance", "royal", "flowing" -> DIVINE;
            case "dark_dense", "dark_super", "wild" -> DARK;
            default -> CLASSIC;
        };
    }

    /** Grupo del aura de una forma (null o sin estilo propio = clásico). */
    public static AuraSoundGroup of(@Nullable FormDef def) {
        return def == null ? CLASSIC : ofFamily(AuraStyleManager.get(def.auraType()).family().id());
    }
}
