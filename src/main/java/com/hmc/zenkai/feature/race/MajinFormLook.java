package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Aspecto del cuerpo del Majin según su forma (2026-12-14): Masa Voraz con venas, Saciado más claro y liso,
 * Primitivo más oscuro, agrietado y con el apéndice más largo, Primigenio claro y con un núcleo que brilla.
 *
 * <p>El aclarado u oscurecido es un cambio del TONO DE PIEL ({@link #skin}), así que vale para cualquier color que
 * haya elegido el jugador y lo heredan las capas que siguen a la piel. Los trazos son máscaras opacas que genera
 * {@code tools/gen_majin_body.py} en {@code textures/models/races/majin/forms/}: van con el mismo RenderType
 * adelantado que las capas, porque una pasada translúcida quedaba detrás de ellas.
 */
public final class MajinFormLook {
    private MajinFormLook() {}

    /** Una pasada extra sobre el cuerpo. {@code glow}: a plena luz. */
    public record Pass(ResourceLocation texture, int argb, boolean glow) {}

    /** {color hacia el que va la piel, cuánto (0-1), tamaño del apéndice}. */
    private record Look(int toward, float amount, float appendage) {}

    private static final Look NONE = new Look(0, 0f, 1f);
    private static final Look SUPER = new Look(0, 0f, 1f);
        private static final Look CHAOS = new Look(0x3C001E, 0.28f, 1.25f);
    private static final Look GOD = new Look(0xFFECF8, 0.18f, 1f);
    /** Cuánto se aclara el tono para el núcleo que brilla del Primigenio. */
    private static final float GLOW_WHITEN = 0.65f;

    /** El aspecto lo da el grado de Saciedad: I venas, II más oscuro y agrietado, III claro con el núcleo brillando (o la forma divina). */
    private static Look look(Player p) {
        String form = formPath(p);
        if (form == null) return NONE;
        if (isDivine(form)) return GOD;
        return switch (grade(p)) {
            case 1 -> SUPER;
            case 2 -> CHAOS;
            case 3 -> GOD;
            default -> NONE;
        };
    }

    private static boolean isDivine(String form) { return form.equals("majin_god") || form.equals("majin_god_evolution"); }

    private static int grade(Player p) {
        return p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getSatietyGrade();
    }

    /** Ruta de la forma puesta si es un Majin con una forma del mod; si no, null. */
    private static String formPath(Player p) {
        if (PlayerStatsAttachment.get(p).getRace() != Race.MAJIN) return null;
        ResourceLocation id = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
        return id != null && Zenkai.MOD_ID.equals(id.getNamespace()) ? id.getPath() : "";
    }

    /** El tono de piel elegido, con lo que la forma lo aclara u oscurece. */
    public static int skin(Player p, int rgb) {
        Look l = look(p);
        return l.amount() <= 0f ? rgb : mix(rgb, l.toward(), l.amount());
    }

    /** Escala de la antena, cola, cuernos o mechones con la forma puesta. */
    public static float appendageScale(Player p) {
        return look(p).appendage();
    }

    /**
     * Pasadas de trazos y brillo para una pieza del cuerpo del Majin.
     *
     * @param base textura de la pieza (…/races/majin/majin_player[_female]_layer_0.png)
     * @param skin tono de piel ya pasado por {@link #skin}
     */
    public static List<Pass> passes(Player p, ResourceLocation base, int skin) {
        String form = formPath(p);
        String path = base.getPath();
        if (form == null || !path.contains("/races/majin/")) return List.of();
        String body = path.contains("female") ? "majin_player_female" : "majin_player";
        List<Pass> out = new ArrayList<>(1);
        int grade = grade(p);
        if (!isDivine(form) && (grade == 1 || grade == 2)) {
            out.add(new Pass(texture(body + (grade == 1 ? "_majin_super" : "_majin_pure_chaos")), 0xFF000000 | skin, false));
        } else if (isDivine(form) || grade == 3) {
            // El núcleo brillante es UNA textura (majin_god_glow) para el grado III y para la forma divina: antes se
            // componía el nombre con la forma puesta, y en grado III sin forma (o con otra) pedía un archivo que no existe.
            out.add(new Pass(texture(body + "_majin_god_glow"), 0xFF000000 | mix(skin, 0xFFFFFF, GLOW_WHITEN), true));
        }
        return out;
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/models/races/majin/forms/" + name + ".png");
    }

    private static int mix(int a, int b, float k) {
        int r = Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return r << 16 | g << 8 | bl;
    }
}
