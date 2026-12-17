package com.hmc.zenkai.content.entity.namek;

import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNull;

/** Piel del pez gigante de Namek. El nombre es el de sus texturas ({@code tools/gen_namek_fish.py}) y el que se guarda. */
public enum NamekFishVariant implements StringRepresentable {
    LAGOON("lagoon"),
    CORAL("coral"),
    ABYSS("abyss");

    private final String name;

    NamekFishVariant(String name) {
        this.name = name;
    }

    @Override
    public @NotNull String getSerializedName() {
        return name;
    }

    public static NamekFishVariant byName(String name) {
        for (NamekFishVariant v : values()) if (v.name.equals(name)) return v;
        return LAGOON;
    }

    public static NamekFishVariant byId(int id) {
        return values()[Math.floorMod(id, values().length)];
    }

    /** Laguna sale en los dos sitios; coral solo en el pantano y abismo solo en el mar. */
    public static NamekFishVariant random(RandomSource random, boolean swamp) {
        if (random.nextBoolean()) return LAGOON;
        return swamp ? CORAL : ABYSS;
    }
}
