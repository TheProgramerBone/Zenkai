package com.hmc.zenkai.content.block;

import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.NotNull;

/**
 * Aspecto del cristal de lente de una máquina con ranura de lente de Namek (baliza, torreta, barrera; 0.7.2, §3.8): el
 * modelo enseña el color de la lente puesta, o el cristal ahumado sin lente. Es SOLO aspecto: el tier de verdad se lee
 * siempre de la ranura en el momento del disparo, del mantenimiento o del salto (cambiar la lente a mitad de un trabajo
 * no deja un tier viejo en caché). Lo actualiza el servidor al cambiar la ranura o en el tick, solo si cambia.
 * El orden sigue a {@code KiEnergyType} desplazado en uno (NONE = sin lente).
 */
public enum LensLook implements StringRepresentable {
    NONE("none"), BASE("base"), SUPER("super"), DIVINE("divine"), LEGENDARY("legendary");

    public static final EnumProperty<LensLook> PROPERTY = EnumProperty.create("lens", LensLook.class);

    private final String name;

    LensLook(String name) { this.name = name; }

    @Override public @NotNull String getSerializedName() { return name; }

    /** Aspecto de un tier de lente (0..3 como {@code KiEnergyType.ordinal()}, -1 = sin lente). */
    public static LensLook ofTier(int tier) {
        return tier < 0 || tier >= values().length - 1 ? NONE : values()[tier + 1];
    }

    /** Pone el aspecto del tier en el bloque de {@code pos} si lo tiene y ha cambiado (lee el estado actual del mundo). */
    public static void apply(Level level, BlockPos pos, int tier) {
        if (level.isClientSide) return;
        BlockState s = level.getBlockState(pos);
        if (!s.hasProperty(PROPERTY)) return;
        LensLook look = ofTier(tier);
        if (s.getValue(PROPERTY) != look) level.setBlock(pos, s.setValue(PROPERTY, look), 3);
    }
}
