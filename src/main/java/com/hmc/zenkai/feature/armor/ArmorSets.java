package com.hmc.zenkai.feature.armor;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Sets de armadura de Zenkai y utilidades de patrón. El id del set es el que comparten el patrón (componente
 * {@code zenkai:armor_pattern}), las recetas {@code zenkai:armor_fabrication}, el modelo {@code geo/armor/<set>} y los ítems
 * {@code <set>_<pieza>}. Un addon añade un set nuevo con sus recetas, sus ítems y su nombre de lang ({@code armor_set.<ns>.<path>}).
 * NO confundir: patrón = diseño (qué armadura); plantilla = atributos (reiniciar, copiar, transferir, aumentar; Fase 5c).
 *
 * Arte definitivo (2026-11-25): cada set sale de una hoja de referencia de 4 vistas de
 * {@code .claude/referencias/armaduras} con la skill {@code armor-from-reference}. Los tres sets provisionales sobre
 * el modelo vanilla (saiyan_armor de 4 piezas, namek_clothes, training_gi) se BORRARON sin migración (decisión del usuario:
 * la 0.7.0 no está publicada).
 */
public final class ArmorSets {
    private ArmorSets() {}

    /**
     * Clase del set (decisión del usuario 2026-11-25, sobre el diseño de la Fabricadora y la Infusora). La clase decide el
     * material de fabricación, la protección de partida y el Ki para imbuir sin infundir; el poder lo pone la infusión (los
     * sets de Zenkai van en {@code zenkai:infusion_uncapped}, su tope sale solo de la infusión).
     */
    public enum Clase {
        /** Armadura de batalla: de lingote de katchin, a la altura del diamante, Ki Súper para imbuir. */
        BATALLA,
        /** Ropa y gi: de tela de katchin, a la altura del hierro, Ki Normal para imbuir. */
        ROPA
    }

    /**
     * Un set. {@code piezas} = las que dibuja la hoja: sin tocado no hay casco (decisión del usuario 2026-11-25) y sus
     * puntos de protección se reparten entre las otras tres ({@code ModArmorMaterials}).
     */
    public record Def(ResourceLocation id, Clase clase, List<ArmorItem.Type> piezas) {
        public boolean tieneCasco() { return piezas.contains(ArmorItem.Type.HELMET); }
    }

    private static final List<ArmorItem.Type> SIN_CASCO =
            List.of(ArmorItem.Type.CHESTPLATE, ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS);

    /** Armadura Saiyan estándar (ArmaduraSaiyanEstandar.png). */
    public static final Def SAIYAN_ARMOR = new Def(id("saiyan_armor"), Clase.BATALLA, SIN_CASCO);
    /** Gi de Piccolo, morado con fajín azul (Picokoro2.png): el básico Namek. */
    public static final Def PICCOLO_GI = new Def(id("piccolo_gi"), Clase.ROPA, SIN_CASCO);

    /** Gi clásico de Goku, naranja con camiseta azul y kanji (Goku1.png). Loot. */
    public static final Def GOKU_GI = new Def(id("goku_gi"), Clase.ROPA, SIN_CASCO);
    /** Gi de Goku de Super, sin camiseta y con el símbolo de Whis (Goku2.png). Loot. */
    public static final Def GOKU_SUPER_GI = new Def(id("goku_super_gi"), Clase.ROPA, SIN_CASCO);
    /** Ropa de Yardrat de Goku: chaleco blanco, hombreras doradas, bufanda y fajín lavanda (Goku3.png). El básico Goku, por receta. */
    public static final Def GOKU_YARDRAT_GI = new Def(id("goku_yardrat_gi"), Clase.ROPA, SIN_CASCO);
    /**
     * Final de Z (Goku4.png con paleta propia): turquesa, faja blanca, muñequeras naranjas, pantalón verde y vendas
     * naranjas. Loot. Misma geometría y dibujo que {@link #GOKU_GT_GI}; solo cambia la paleta (usuario 2026-11-25: la hoja
     * mezclaba los dos atuendos).
     */
    public static final Def GOKU_EOZ_GI = new Def(id("goku_eoz_gi"), Clase.ROPA, SIN_CASCO);
    /** Final de GT: azul, faja blanca, muñequeras rosas, pantalón amarillo y vendas blancas. Loot. */
    public static final Def GOKU_GT_GI = new Def(id("goku_gt_gi"), Clase.ROPA, SIN_CASCO);

    /** Armadura de Vegeta de la saga Saiyan: hombreras doradas rayadas, faldones, traje azul (Vegeta1.png). Loot. */
    public static final Def VEGETA_SAIYAN_SAGA = new Def(id("vegeta_saiyan_saga"), Clase.BATALLA, SIN_CASCO);
    /** Vegeta en Namek: arnés blanco sin hombreras con placa dorada y botas de punta dorada (Vegeta2.png). Loot. */
    public static final Def VEGETA_NAMEK_SAGA = new Def(id("vegeta_namek_saga"), Clase.BATALLA, SIN_CASCO);
    /** Vegeta de la saga Majin: traje azul sin mangas, sin armadura (Vegeta3.png). Loot. */
    public static final Def VEGETA_MAJIN_SAGA = new Def(id("vegeta_majin_saga"), Clase.ROPA, SIN_CASCO);
    /** Vegeta de Super: traje negro, armadura blanca con hombros dorados y su emblema en el pecho (Vegeta4.png). Loot. */
    public static final Def VEGETA_SUPER = new Def(id("vegeta_super"), Clase.BATALLA, SIN_CASCO);

    /**
     * Túnica de Whis con el halo como casco. Sale de la ENTIDAD whis, no de una hoja (usuario 2026-12-21: «no debe haber
     * discrepancia alguna en el diseño»; {@code tools/gen_ropa_dioses.py}): por eso lleva botas, las negras de caña blanca
     * de la entidad.
     */
    public static final Def WHIS_ROBE = new Def(id("whis_robe"), Clase.ROPA,
            List.of(ArmorItem.Type.HELMET, ArmorItem.Type.CHESTPLATE, ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS));
    /** Ropa de Bills: pechera curva, brazaletes, bombachos azules y tabardo. Sale de la ENTIDAD bills, como la de Whis. */
    public static final Def BILLS_ROBE = new Def(id("bills_robe"), Clase.ROPA, SIN_CASCO);

    /**
     * Todos los sets, en el orden del creativo. Los de Vegeta van al FINAL y en el orden en que estaban en
     * {@link #PATTERN_ONLY}: así {@link #patternIconOrder()} no cambia y los números de {@code zenkai:pattern_set} de
     * {@code models/item/armor_pattern.json} siguen valiendo.
     */
    public static final List<Def> ALL = List.of(SAIYAN_ARMOR, PICCOLO_GI, GOKU_GI, GOKU_SUPER_GI, GOKU_YARDRAT_GI, GOKU_EOZ_GI, GOKU_GT_GI,
            VEGETA_SAIYAN_SAGA, VEGETA_NAMEK_SAGA, VEGETA_MAJIN_SAGA, VEGETA_SUPER, WHIS_ROBE, BILLS_ROBE);

    /**
     * Los que salen por receta (papel + tintes); el resto, de loot (decisión del usuario 2026-11-25: Saiyan, Piccolo 2 y
     * Goku 3 = {@link #GOKU_YARDRAT_GI}).
     */
    public static final List<ResourceLocation> BASIC = List.of(SAIYAN_ARMOR.id(), PICCOLO_GI.id(), GOKU_YARDRAT_GI.id());

    /**
     * Sets cuyo PATRÓN ya existe (loot, icono, nombre) pero cuya armadura todavía no: sus piezas se harán con la skill
     * {@code armor-from-reference} desde {@code referencias_armaduras/Nuevas/}. Cuando un set tenga sus piezas se convierte
     * en un {@link Def} de {@link #ALL} (añadido al FINAL) y se quita de aquí; mientras tanto el patrón no fabrica nada.
     * Vacía desde 2026-12-06 (Vegeta 1–4 ya tienen piezas).
     */
    public static final List<ResourceLocation> PATTERN_ONLY = List.of();

    /** Orden de los iconos del patrón (propiedad {@code zenkai:pattern_set}): los sets con armadura y luego los de solo patrón. */
    public static List<ResourceLocation> patternIconOrder() {
        List<ResourceLocation> out = new java.util.ArrayList<>();
        for (Def d : ALL) out.add(d.id());
        out.addAll(PATTERN_ONLY);
        return out;
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path); }

    /** Patrón de ese set, listo para el creativo, el loot o un gametest. */
    public static ItemStack pattern(ResourceLocation set) {
        ItemStack s = new ItemStack(ModItems.ARMOR_PATTERN.get());
        s.set(ModDataComponents.ARMOR_PATTERN.get(), set);
        return s;
    }

    public static ItemStack pattern(Def set) { return pattern(set.id()); }

    @Nullable
    public static ResourceLocation setOf(ItemStack pattern) {
        return pattern.isEmpty() ? null : pattern.get(ModDataComponents.ARMOR_PATTERN.get());
    }

    public static Component name(ResourceLocation set) {
        return Component.translatable("armor_set." + set.getNamespace() + "." + set.getPath());
    }
}
