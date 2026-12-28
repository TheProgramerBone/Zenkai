package com.hmc.zenkai.feature.pose;

import org.jetbrains.annotations.Nullable;

import com.hmc.zenkai.feature.Race;

/**
 * Posturas que se eligen en la rueda de la X. Puro adorno: no dependen del estilo ni dan nada. El ORDEN es el de la rueda y
 * el que viaja por la red (PosePacket); una nueva va al final.
 */
public enum CombatPose {
    GREETING("greeting", "pose_greeting", null),
    TWO_FINGERS("two_fingers", "pose_two_fingers", "goku"),
    DUEL("duel", "pose_duel", "goku"),
    FINAL_FLASH("final_flash", "pose_final_flash", "vegeta"),
    KAMEHAMEHA("kamehameha", "pose_kamehameha", "roshi"),
    CLAW("claw", "pose_claw", "vegeta"),
    MAKANKOSAPPO("makankosappo", "pose_makankosappo", "piccolo"),
    CROSSED_ARMS("crossed_arms", "pose_crossed_arms", "piccolo"),
    SPIRIT_BOMB("spirit_bomb", "pose_spirit_bomb", "kaio"),
    PERFECT("perfect", "pose_perfect", "cell"),
    MAJIN("majin", "pose_majin", "babidi"),
    CRANE("crane", "pose_crane", "korin"),
    ATTENDANT("attendant", "pose_attendant", "whis"),
    HAKAI("hakai", "pose_hakai", "bills"),
    GINYU("ginyu", "pose_ginyu", null),
    CRATER("crater", "pose_crater", null),
    FRIEZA("frieza", "pose_frieza", "freezer");

    private final String id;
    private final String clip;
    private final @Nullable String master;

    CombatPose(String id, String clip, @Nullable String master) {
        this.id = id;
        this.clip = clip;
        this.master = master;
    }

    public String id() { return id; }

    /**
     * Id del maestro que la enseña, o null: el saludo se trae de casa, la de Ginyu se gana venciéndolo y la del cráter,
     * cayendo ante un Saibaman que se hace estallar (ver {@link PoseLessons}).
     */
    public @Nullable String master() { return master; }

    public static @Nullable CombatPose byId(String id) {
        for (CombatPose pose : values()) if (pose.id.equals(id)) return pose;
        return null;
    }

    /** Nombre del clip en bucle, sin namespace ni prefijo "zenkai.". */
    public String clip() { return clip; }

    /** La de Freezer es solo de los arcosianos; el resto, de cualquiera. */
    public boolean allows(Race race) { return this != FRIEZA || race == Race.ARCOSIAN; }

    public String langKey() { return "pose.zenkai." + id; }

    public static CombatPose byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : null;
    }
}
