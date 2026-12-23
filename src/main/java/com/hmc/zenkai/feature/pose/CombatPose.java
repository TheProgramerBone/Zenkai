package com.hmc.zenkai.feature.pose;

import com.hmc.zenkai.feature.Race;

/**
 * Posturas que se eligen en la rueda de la X. Puro adorno: no dependen del estilo ni dan nada. El ORDEN es el de la rueda y
 * el que viaja por la red (PosePacket); una nueva va al final.
 */
public enum CombatPose {
    WARRIOR("warrior", "combat_idle_warrior", true),
    MARTIAL_ARTIST("martial_artist", "combat_idle_martial_artist", true),
    SPIRITUALIST("spiritualist", "combat_idle_spiritualist", true),
    PRIDE("pride", "pose_pride", false),
    TURTLE("turtle", "pose_turtle", false),
    CRANE("crane", "pose_crane", false),
    DEMON("demon", "pose_demon", false),
    RELAXED("relaxed", "pose_relaxed", false),
    FRIEZA("frieza", "pose_frieza", false);

    private final String id;
    private final String clip;
    private final boolean hasStart;

    CombatPose(String id, String clip, boolean hasStart) {
        this.id = id;
        this.clip = clip;
        this.hasStart = hasStart;
    }

    /** Nombre del clip en bucle, sin namespace ni prefijo "zenkai.". */
    public String clip() { return clip; }

    /** Las de estilo tienen además un clip de entrada, {@code <clip>_start}. */
    public boolean hasStart() { return hasStart; }

    /** La de Freezer es solo de los arcosianos; el resto, de cualquiera. */
    public boolean allows(Race race) { return this != FRIEZA || race == Race.ARCOSIAN; }

    public String langKey() { return "pose.zenkai." + id; }

    public static CombatPose byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : null;
    }
}
