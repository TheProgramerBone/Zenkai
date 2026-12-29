package com.hmc.zenkai.feature.forms;

import com.hmc.zenkai.Zenkai;
import net.minecraft.resources.ResourceLocation;

/**
 * Ids de forma que el CÓDIGO JAVA necesita nombrar a pelo.
 * OJO: esto ya NO es la lista de formas del mod. Las formas viven en datapack
 * (data/<ns>/zenkai_forms/) y se consultan por FormDef / FormRegistry; añadir una forma
 * NO requiere tocar este archivo. Aquí solo hay dos casos legítimos:
 *  1. BASE: el estado neutro. No está en datapack porque es la AUSENCIA de forma.
 *  2. Formas con assets cableados en Java (pelo, skin, aura). Una textura no se puede
 *     datapackear, así que ese código necesita comparar contra un id concreto.
 * Si añades una constante aquí sin un uso de esos dos tipos, probablemente lo que quieres
 * es un campo nuevo en el JSON de la forma.
 */
public final class FormIds {

    /** Estado neutro: sin transformación. El único id que no vive en datapack. */
    public static final ResourceLocation BASE = id("base");

    // ── Formas con assets cableados en Java ─────────────────────────────────
    // (HairResolver / FormSkinResolver comparan contra estos para elegir textura)

    public static final ResourceLocation SSJ1 = id("ssj1");
    public static final ResourceLocation SSJ2 = id("ssj2");
    public static final ResourceLocation SSJ3 = id("ssj3");
    public static final ResourceLocation SSJ4 = id("ssj4");
    /** Línea del LEGENDARIO (solo Saiyan con isLegendary, que concede el deseo a Shenlong). */
    /** Ikari: la furia PREVIA al Super Saiyan del Legendario (primera forma de Broly en la película). */
    public static final ResourceLocation IKARI = id("ikari");
    public static final ResourceLocation SSJ_GREEN = id("ssj_green");
    public static final ResourceLocation SSJ_GREEN_MAX = id("ssj_green_max");
    /** Legendario de las DEMÁS razas (una forma por raza, mismo deseo y flag que el del Saiyan). Ver LegendaryForms. */
    /** Formas divinas con mecánica propia (pasan a ellas la regeneración del namekiano y la voluntad colectiva del humano). */
    public static final ResourceLocation HUMAN_GOD = id("human_god");
    /** Segundo escalón de la capa divina de cada raza (el del Saiyan son Blue/Rosé y sus Evolution). */
    public static final ResourceLocation HUMAN_GOD_EVOLUTION = id("human_god_evolution");
    public static final ResourceLocation NAMEK_GOD_EVOLUTION = id("namek_god_evolution");
    public static final ResourceLocation MAJIN_GOD = id("majin_god");
    public static final ResourceLocation MAJIN_GOD_EVOLUTION = id("majin_god_evolution");
    /** Disciplina: grado I (×3), II (×6) y III (×12). Los ids vienen de antes del rediseño; solo cambió la traducción. */
    public static final ResourceLocation HUMAN_DISCIPLINE_1 = id("human_super");
    public static final ResourceLocation HUMAN_DISCIPLINE_2 = id("human_ultra");
    public static final ResourceLocation HUMAN_INDOMITABLE = id("human_indomitable_spirit");

    /** Grado de Disciplina de esta forma (1-3), o 0 si no es una. */
    public static int disciplineGrade(ResourceLocation form) {
        if (HUMAN_DISCIPLINE_1.equals(form)) return 1;
        if (HUMAN_DISCIPLINE_2.equals(form)) return 2;
        return HUMAN_INDOMITABLE.equals(form) ? 3 : 0;
    }

    /** Los tres grados comparten el icono del I, como en el árbol. */
    public static ResourceLocation humanDisciplineIcon(ResourceLocation form) {
        return HUMAN_DISCIPLINE_2.equals(form) || HUMAN_INDOMITABLE.equals(form) ? HUMAN_DISCIPLINE_1 : form;
    }

    /** Disciplina es UNA sola cosa para el jugador: cualquiera de sus grados vale por el más alto que pueda usar. */
    public static ResourceLocation topDiscipline(net.minecraft.world.entity.player.Player p, ResourceLocation form) {
        if (form == null || !(HUMAN_DISCIPLINE_1.equals(form) || HUMAN_DISCIPLINE_2.equals(form) || HUMAN_INDOMITABLE.equals(form))) return form;
        for (ResourceLocation id : java.util.List.of(HUMAN_INDOMITABLE, HUMAN_DISCIPLINE_2)) {
            if (com.hmc.zenkai.feature.skilltree.FormAccess.usable(p, id)) return id;
        }
        return form;
    }
    public static final ResourceLocation NAMEK_GOD = id("namek_god");

    /** Cualquiera de los dos escalones divinos de esa raza: comparten mecánica propia (Voluntad, regeneración, tanque de PP, cuerpo). */
    public static boolean isHumanDivine(ResourceLocation f) { return HUMAN_GOD.equals(f) || HUMAN_GOD_EVOLUTION.equals(f); }
    public static boolean isNamekDivine(ResourceLocation f) { return NAMEK_GOD.equals(f) || NAMEK_GOD_EVOLUTION.equals(f); }
    /** Cimas mortales del Arcosiano: valen lo que las divinas de otras razas (×20,4 y ×24) y comparten el tanque ampliado de PP. */
    public static boolean isArcosianPeak(ResourceLocation f) { return GOLDEN_FORM.equals(f) || BLACK_FORM.equals(f); }
    public static boolean isMajinDivine(ResourceLocation f) { return MAJIN_GOD.equals(f) || MAJIN_GOD_EVOLUTION.equals(f); }

    public static final ResourceLocation SECOND_FORM = id("second_form");
    public static final ResourceLocation THIRD_FORM  = id("third_form");
    public static final ResourceLocation FINAL_FORM  = id("final_form");
    public static final ResourceLocation GOLDEN_FORM = id("golden_form");
    public static final ResourceLocation BLACK_FORM  = id("black_form");
    /** Retiradas en la 0.8.0 (Dorado Divino y Negro Divino se fundieron en Golden y Black): solo para migrar partidas. */
    public static final ResourceLocation OLD_ARCOSIAN_GOD = id("arcosian_god");
    public static final ResourceLocation OLD_ARCOSIAN_GOD_EVOLUTION = id("arcosian_god_evolution");

    /** La forma que sustituye a una retirada, o la misma. */
    public static ResourceLocation current(ResourceLocation f) {
        if (OLD_ARCOSIAN_GOD.equals(f)) return GOLDEN_FORM;
        return OLD_ARCOSIAN_GOD_EVOLUTION.equals(f) ? BLACK_FORM : f;
    }
    public static final ResourceLocation FIFTH_FORM  = id("fifth_form");
    public static final ResourceLocation GOLDEN_FIFTH_FORM = id("golden_fifth_form");
    public static final ResourceLocation BLACK_FIFTH_FORM  = id("black_fifth_form");
    /** Potential Unlock. Hay lógica Java que compara contra este id (el multiplicador
    +     *  acoplado y el castigo de TP), así que es de los que sí van cableados. */
    public static final ResourceLocation POTENTIAL_UNLOCK = id("potential_unlock");

    /** Oozaru / Super Oozaru: OozaruSystem las compara contra estos ids para forzar la
     *  transformación (luna llena) y para revertirla; TransformHoldPacket compara contra
     *  SUPER_OOZARU para el "ritual" que otorga SSJ4. Kind divine + parent null en su JSON:
     *  viven FUERA de la cadena mortal normal (ver FormDef.wheelSelectable). */
    public static final ResourceLocation OOZARU       = id("oozaru");
    public static final ResourceLocation SUPER_OOZARU = id("super_oozaru");

    /** Hermanas equivalentes de la rama divina Saiyan (mismo parent ssj_god, mismos números —
     *  ver feature.skills.DivineForms). PlayerFormAttachment compara contra estos ids para
     *  decidir si comparten maestría (ServerConfig.ssjBlueRoseShareMastery()). */
    public static final ResourceLocation SSJ_GOD = id("ssj_god");
    public static final ResourceLocation SSJ_BLUE = id("ssj_blue");
    public static final ResourceLocation SSJ_ROSE = id("ssj_rose");
    /** Evoluciones de cada hermana (padre: Blue / Rosé). Mismo reemplazo según isDivine. */
    public static final ResourceLocation SSJ_BLUE_EVOLUTION = id("ssj_blue_evolution");
    public static final ResourceLocation SSJ_ROSE_EVOLUTION = id("ssj_rose_evolution");

    /** ¿Es de la línea Rosé (la que ve un jugador divino en lugar de la Blue)? */
    public static boolean isRoseLine(ResourceLocation f) {
        return SSJ_ROSE.equals(f) || SSJ_ROSE_EVOLUTION.equals(f);
    }

    /** La hermana empatada de Blue/Rosé/Evolutions (Blue↔Rosé, Blue Evo↔Rosé Evo), o null. */
    public static ResourceLocation blueRoseTwin(ResourceLocation f) {
        if (SSJ_BLUE.equals(f)) return SSJ_ROSE;
        if (SSJ_ROSE.equals(f)) return SSJ_BLUE;
        if (SSJ_BLUE_EVOLUTION.equals(f)) return SSJ_ROSE_EVOLUTION;
        if (SSJ_ROSE_EVOLUTION.equals(f)) return SSJ_BLUE_EVOLUTION;
        return null;
    }

    /** Rutas de endgame universales (0.3.0, Destroyer/Angels/Mystic Path — ver
     *  Guía: jugador/jugador-razas-formas.md). Igual que OOZARU/
     *  SUPER_OOZARU: kind divine + parent null, fuera de la cadena mortal normal, así
     *  que {@code EndgamePaths} necesita conocer las 3 raíces a pelo para poder ofrecerlas en
     *  la rueda (no son alcanzables por FormRegistry.childrenOf desde ninguna raza). */
    public static final ResourceLocation ULTRA_EGO = id("ultra_ego");
    public static final ResourceLocation ULTRA_INSTINCT_SIGN = id("ultra_instinct_sign");
    public static final ResourceLocation ULTRA_INSTINCT = id("ultra_instinct");
    public static final ResourceLocation BEAST = id("beast");

    /** ¿Es una de las cimas universales (UI y su Señal, Ultra Ego, Beast)? */
    public static boolean isEndgame(ResourceLocation form) {
        return ULTRA_EGO.equals(form) || ULTRA_INSTINCT_SIGN.equals(form) || ULTRA_INSTINCT.equals(form) || BEAST.equals(form);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    private FormIds() {}
}