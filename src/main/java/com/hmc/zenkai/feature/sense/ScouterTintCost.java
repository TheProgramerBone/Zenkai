package com.hmc.zenkai.feature.sense;

import com.hmc.zenkai.content.blockentity.ScouterBenchBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * Cuánto cuesta teñir el scouter en el banco.
 *
 * RGB CON TRES TINTES (2026-11-29, pedido del usuario): el banco tiene tres huecos —tinte rojo, verde y azul— y cada canal
 * del color elegido pide SU tinte en proporción. Un rojo puro solo gasta rojos, un blanco gasta de los tres, un negro
 * ninguno (solo la FE). Antes el color se traducía al tinte vanilla más cercano y la cantidad salía de la saturación: un
 * turquesa costaba lo mismo que un cian y nadie sabía qué tinte pedía hasta mirar el precio.
 *
 * EL ALGORITMO ESTÁ EN JAVA, LA ECONOMÍA EN DATAPACK ({@code zenkai_scouter_tint.json}, mismos cuatro números):
 *   - {@code max_materials}: tintes de un canal a 255 (por defecto 4);
 *   - {@code material_scale}: multiplica ese máximo;
 *   - {@code min_materials}: mínimo de tintes en total (se suma al canal más alto; por defecto 0);
 *   - {@code energy}: FE por teñido.
 * Un canal encendido, por poco que sea, pide al menos un tinte: si no, un color casi negro con un toque de azul sería gratis
 * en azul y el jugador no entendería por qué sí le cobra el rojo de otro.
 */
public record ScouterTintCost(int energy, int minMaterials, int maxMaterials, float scale) {

    public static final ScouterTintCost DEFAULT = new ScouterTintCost(1_000, 0, 4, 1.0f);

    /** Saneado al cargar, no al consultar: lo que se guarda, lo que viaja y lo que pinta el
     *  tooltip son el mismo objeto, así que cliente y servidor no pueden discrepar. */
    public static ScouterTintCost clamped(int energy, int min, int max, float scale) {
        return new ScouterTintCost(Math.max(0, energy), Math.max(0, min), Math.max(1, max),
                Math.max(0.01f, Math.min(8f, scale)));
    }

    // ── Registro ─────────────────────────────────────────────────────────────

    private static volatile ScouterTintCost CURRENT = DEFAULT;

    public static ScouterTintCost get() { return CURRENT; }

    public static void replace(ScouterTintCost v) { CURRENT = v == null ? DEFAULT : v; }

    // ── Cálculo ──────────────────────────────────────────────────────────────

    /** Lo que hay que pagar por un color: tintes rojo, verde y azul (en los huecos del banco) y FE. */
    public record Quote(int red, int green, int blue, int energy) {

        /** Tintes que pide el canal {@code c} (0 rojo, 1 verde, 2 azul). */
        public int need(int c) { return c == 0 ? red : c == 1 ? green : blue; }

        /** Hueco del banco de cada canal. */
        public static int slotOf(int c) { return ScouterBenchBlockEntity.SLOT_DYE_RED + c; }

        public boolean hasChannel(Container bench, int c) {
            ItemStack s = bench.getItem(slotOf(c));
            return need(c) <= 0 || (ScouterBenchBlockEntity.dyeFits(slotOf(c), s) && s.getCount() >= need(c));
        }

        public boolean canAfford(Container bench) {
            return hasChannel(bench, 0) && hasChannel(bench, 1) && hasChannel(bench, 2);
        }

        /** Cobra de los huecos del banco. Llamar SOLO tras canAfford y SOLO en servidor. */
        public void consume(Container bench) {
            for (int c = 0; c < 3; c++) {
                if (need(c) > 0) bench.removeItem(slotOf(c), need(c));
            }
            bench.setChanged();
        }
    }

    /**
     * El precio de este color. Se llama en el cliente mientras se arrastra el picker y en el servidor para cobrar: misma
     * manera, mismos datos sincronizados, así que no puede enseñar un precio y cobrar otro.
     */
    public Quote quote(int rgb) {
        int[] n = { channel((rgb >> 16) & 0xFF), channel((rgb >> 8) & 0xFF), channel(rgb & 0xFF) };
        int total = n[0] + n[1] + n[2];
        if (total < minMaterials) {
            int hi = 0;
            int[] v = { (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF };
            for (int c = 1; c < 3; c++) if (v[c] > v[hi]) hi = c;
            n[hi] += minMaterials - total;
        }
        return new Quote(n[0], n[1], n[2], energy);
    }

    private int channel(int v) {
        if (v <= 0) return 0;
        return Math.max(1, Math.round(v / 255f * maxMaterials * scale));
    }

    // ── Red ──────────────────────────────────────────────────────────────────

    public static void encode(RegistryFriendlyByteBuf buf, ScouterTintCost c) {
        buf.writeVarInt(c.energy());
        buf.writeVarInt(c.minMaterials());
        buf.writeVarInt(c.maxMaterials());
        buf.writeFloat(c.scale());
    }

    public static ScouterTintCost decode(RegistryFriendlyByteBuf buf) {
        return new ScouterTintCost(buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readFloat());
    }
}
