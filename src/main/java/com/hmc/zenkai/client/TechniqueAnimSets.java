package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.TechniqueAnimOverride;
import com.hmc.zenkai.feature.technique.TechniqueAnimSet;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Rutas de PAL de los sets de animación. Un set N son TRES clips emparejados:
 *   zenkai.ki_attack_N_charge       carga, hold en el último frame
 *   zenkai.ki_attack_N_overcharge   por encima del 100%, hold
 *   zenkai.ki_attack_N_release      disparo, one-shot
 * SOLO CLIENTE: PAL no existe en el servidor.
 * QUÉ SETS EXISTEN ya no se decide aquí: vive en TechniqueAnimSet (común), porque el servidor
 * necesita el origen de cada set para el spawn del proyectil. Esta clase solo construye rutas.
 */
public final class TechniqueAnimSets {
    private TechniqueAnimSets() {}

    private static List<Integer> cache;

    public static List<Integer> available() {
        if (cache == null) {
            List<Integer> out = new ArrayList<>();
            for (int n = 1; n <= TechniqueAnimSet.count(); n++) out.add(n);
            cache = List.copyOf(out);
        }
        return cache;
    }

    public static int clamp(int set) {
        return TechniqueAnimSet.isMirrored(set) ? set : TechniqueAnimSet.clamp(set);
    }

    /** {@code 4} o, con la mano contraria, {@code 4_lefty} (clips de tools/gen_ki_lefty_clips.py). */
    private static String clip(int set, String phase) {
        return "zenkai.ki_attack_" + TechniqueAnimSet.clamp(TechniqueAnimSet.base(set))
                + (TechniqueAnimSet.isMirrored(set) ? "_lefty_" : "_") + phase;
    }

    // El prefijo "zenkai." va DENTRO del path: así se llaman las animaciones en
    // player_animation.animation.json, igual que zenkai.block o zenkai.phys_barrage.
    private static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    public static ResourceLocation charge(int set)     { return rl(clip(set, "charge")); }
    public static ResourceLocation overcharge(int set) { return rl(clip(set, "overcharge")); }
    public static ResourceLocation release(int set)    { return rl(clip(set, "release")); }
    /**
     * Clips de los tipos que imponen animación. La barrera solo tiene UNO (no se carga ni se
     * dispara: se pone), así que las tres funciones le devuelven el mismo; el resto tiene su
     * trío charge/overcharge/release como cualquier set normal.
     * El prefijo del archivo se deriva de la anulación en vez de encadenar ternarios: con dos
     * casos colaba, con tres el ternario ya escondía cuál era el "else" de verdad.
     */
    private static String overridePrefix(TechniqueAnimOverride o) {
        return switch (o) {
            case EXPLOSION   -> "zenkai.ki_explosion";
            case SPIRIT_BOMB -> "zenkai.ki_spirit_bomb";
            case BARRIER     -> null;   // clip único, no hay trío
        };
    }

    public static ResourceLocation overrideCharge(TechniqueAnimOverride o) {
        String prefix = overridePrefix(o);
        return prefix == null ? BARRIER : rl(prefix + "_charge");
    }
    public static ResourceLocation overrideOvercharge(TechniqueAnimOverride o) {
        String prefix = overridePrefix(o);
        return prefix == null ? BARRIER : rl(prefix + "_overcharge");
    }
    public static ResourceLocation overrideRelease(TechniqueAnimOverride o) {
        String prefix = overridePrefix(o);
        return prefix == null ? BARRIER : rl(prefix + "_release");
    }

    /** Bucle del chorro (tools/gen_ki_stream_animations.py). {@code hands} = KiStreamServer.BOTH/RIGHT/LEFT. */
    public static ResourceLocation stream(int hands) {
        return rl("zenkai.ki_stream" + (hands == 1 ? "_right" : hands == 2 ? "_left" : ""));
    }

    /** BARRIER ignora la carga y tiene una animación única, sin par charge/release. */
    public static final ResourceLocation BARRIER = rl("zenkai.ki_barrier");

    /** Subir ki (tecla C). Nada que ver con cargar una técnica. */
    public static final ResourceLocation KI_CHARGE_START = rl("zenkai.ki_charge_start");
    public static final ResourceLocation KI_CHARGE_LOOP  = rl("zenkai.ki_charge");
    /** Sobrecarga (Shift + cargar al 100 % o más), de tools/gen_ki_overdrive_animations.py. */
    public static final ResourceLocation KI_OVERDRIVE_START = rl("zenkai.ki_overdrive_start");
    public static final ResourceLocation KI_OVERDRIVE_LOOP  = rl("zenkai.ki_overdrive");
}