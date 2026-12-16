package com.hmc.zenkai.content.entity.namek;

import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNull;

/** Piel de la rana namek y de su renacuajo. El nombre es el de sus texturas ({@code tools/gen_namek_frog.py}) y el que se guarda. */
public enum NamekFrogVariant implements StringRepresentable {
    POND("pond"),
    LAGOON("lagoon"),
    FIREFLY("firefly");

    private final String name;

    NamekFrogVariant(String name) {
        this.name = name;
    }

    @Override
    public @NotNull String getSerializedName() {
        return name;
    }

    public static NamekFrogVariant byName(String name) {
        for (NamekFrogVariant v : values()) if (v.name.equals(name)) return v;
        return POND;
    }

    public static NamekFrogVariant byId(int id) {
        return values()[Math.floorMod(id, values().length)];
    }

    public static NamekFrogVariant random(RandomSource random) {
        return values()[random.nextInt(values().length)];
    }
}
