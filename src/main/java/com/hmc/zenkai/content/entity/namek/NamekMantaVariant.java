package com.hmc.zenkai.content.entity.namek;

import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/** Las tres pieles de la manta, las mismas del pez gigante. El nombre es el de la textura y el de la propiedad del huevo. */
public enum NamekMantaVariant implements StringRepresentable {
    LAGOON, CORAL, ABYSS;

    @Override
    public @NotNull String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static NamekMantaVariant byId(int id) {
        return values()[Math.floorMod(id, values().length)];
    }

    public static NamekMantaVariant byName(String name) {
        for (NamekMantaVariant v : values()) if (v.getSerializedName().equals(name)) return v;
        return LAGOON;
    }

    public static NamekMantaVariant random(RandomSource random) {
        return byId(random.nextInt(values().length));
    }
}
