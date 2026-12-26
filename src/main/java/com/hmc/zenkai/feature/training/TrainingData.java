package com.hmc.zenkai.feature.training;

import net.minecraft.nbt.CompoundTag;

/**
 * Estado de entrenamiento del jugador (attachment TRAINING).
 *  - fatigue/carry/lastDecayTime: UNA copia por {@link TrainingCategory} (2026-09-09, pedido
 *    explícito del usuario — antes era un solo contador compartido por cada tipo, ver el javadoc de
 *    TrainingCategory para el porqué y el reparto de fuentes). fatigue = TP ganado entrenando
 *    esta "sesión" de ESA categoría, NORMALIZADO por el PL propio (así los umbrales funcionan
 *    igual a PL 50 que a PL 1M); sube al ganar, baja con el tiempo (lazy decay: se aplica al
 *    ganar, sin tick handler) — ver TrainingHooks.grant(). carry es el resto fraccional de TP
 *    de esa categoría (a PL bajo un golpe da &lt;1 TP; sin carry se perdería).
 *  - lastSwingTime: gameTime del último golpe al aire contado (rate-limit servidor) — no es
 *    "por categoría" porque solo existe una fuente de golpes al aire (siempre COMBAT).
 *  - bestMeditationTp / bestTargetPracticeTp / bestWavesTp / bestShadowTp: récord personal (mayor TP
 *    concedido en una sola sesión) de cada minijuego de Training — ver TrainingInfoPacket
 *    (mostrado en INTRO junto al TP potencial) y TrainingSessionRewardPacket/
 *    ShadowSessionResultPacket (mostrado en RESULTS junto al TP recién ganado).
 *  - shadowSessionTp: TP que ha dado la Sombra suelta en la pelea en curso, sumado golpe a golpe. Antes era una resta contra
 *    el TP que se tenía al empezar, y gastar TP a mitad o ganarlo de otra fuente falseaba el resultado.
 * Persiste en NBT y se copia al morir (evita el exploit de resetear la fatiga muriendo).
 */
public final class TrainingData {

    private static final int N = TrainingCategory.values().length;

    private final double[] fatigue = new double[N];
    private final double[] carry = new double[N];
    private final long[] lastDecayTime = new long[N];
    private long lastSwingTime = 0L;

    /** Jefes: última victoria pagada por tipo (gameTime) y tipos cuyo premio de primera vez ya se cobró. */
    private final java.util.Map<String, Long> bossLastWin = new java.util.HashMap<>();
    private final java.util.Set<String> bossFirstWins = new java.util.HashSet<>();

    /** Hitos de Mente de los minijuegos y las oleadas que ya se cobraron ({@link MinigameRewards#once}). */
    private final java.util.Set<String> milestones = new java.util.HashSet<>();

    private int bestMeditationTp = 0;
    private int bestTargetPracticeTp = 0;
    private int bestWavesTp = 0;
    private int bestShadowTp = 0;
    private int shadowSessionTp = 0;

    public double getFatigue(TrainingCategory cat)         { return fatigue[cat.ordinal()]; }
    public void setFatigue(TrainingCategory cat, double f) { fatigue[cat.ordinal()] = Math.max(0.0, f); }

    public double getCarry(TrainingCategory cat)           { return carry[cat.ordinal()]; }
    public void setCarry(TrainingCategory cat, double c)   { carry[cat.ordinal()] = c; }

    public long getLastDecayTime(TrainingCategory cat)       { return lastDecayTime[cat.ordinal()]; }
    public void setLastDecayTime(TrainingCategory cat, long t) { lastDecayTime[cat.ordinal()] = t; }

    public long getLastSwingTime()          { return lastSwingTime; }
    public void setLastSwingTime(long t)    { lastSwingTime = t; }

    public int getBestMeditationTp()        { return bestMeditationTp; }
    public void setBestMeditationTp(int v)  { bestMeditationTp = Math.max(0, v); }

    public int getBestTargetPracticeTp()       { return bestTargetPracticeTp; }
    public int getBestWavesTp()       { return bestWavesTp; }
    public void setBestTargetPracticeTp(int v) { bestTargetPracticeTp = Math.max(0, v); }
    public void setBestWavesTp(int v) { bestWavesTp = Math.max(0, v); }

    public int getBestShadowTp()      { return bestShadowTp; }
    public void setBestShadowTp(int v){ bestShadowTp = Math.max(0, v); }

    public int getShadowSessionTp()       { return shadowSessionTp; }
    public void setShadowSessionTp(int v) { shadowSessionTp = v; }

    /** Cuándo cobró por última vez este tipo de jefe, o -1. */
    public long getBossLastWin(String type)            { return bossLastWin.getOrDefault(type, -1L); }
    public void setBossLastWin(String type, long time) { bossLastWin.put(type, time); }
    public boolean hasBossFirstWin(String type)        { return bossFirstWins.contains(type); }
    public void addBossFirstWin(String type)           { bossFirstWins.add(type); }

    /** TP de los golpes de la pelea en curso: se enseña junto con el de la muerte. No se guarda. */
    private int fightTp;
    private long fightTime = Long.MIN_VALUE / 2;
    private static final int FIGHT_GAP_TICKS = 300;

    public void addFightTp(int tp, long now) {
        if (now - fightTime > FIGHT_GAP_TICKS) fightTp = 0;
        fightTp += tp;
        fightTime = now;
    }

    public int takeFightTp(long now) {
        int tp = now - fightTime > FIGHT_GAP_TICKS ? 0 : fightTp;
        fightTp = 0;
        return tp;
    }

    /** true solo la primera vez. */
    public boolean addMilestone(String key)            { return milestones.add(key); }
    public boolean hasMilestone(String key)            { return milestones.contains(key); }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        for (TrainingCategory cat : TrainingCategory.values()) {
            String suffix = cat.name();
            tag.putDouble("fatigue_" + suffix, fatigue[cat.ordinal()]);
            tag.putDouble("carry_" + suffix, carry[cat.ordinal()]);
            tag.putLong("lastDecay_" + suffix, lastDecayTime[cat.ordinal()]);
        }
        tag.putLong("lastSwing", lastSwingTime);
        tag.putInt("bestMeditationTp", bestMeditationTp);
        tag.putInt("bestTargetPracticeTp", bestTargetPracticeTp);
        tag.putInt("bestWavesTp", bestWavesTp);
        tag.putInt("bestShadowTp", bestShadowTp);
        tag.putInt("shadowSessionTp", shadowSessionTp);
        CompoundTag done = new CompoundTag();
        milestones.forEach(key -> done.putBoolean(key, true));
        tag.put("milestones", done);
        CompoundTag wins = new CompoundTag();
        bossLastWin.forEach(wins::putLong);
        tag.put("bossLastWin", wins);
        CompoundTag firsts = new CompoundTag();
        bossFirstWins.forEach(type -> firsts.putBoolean(type, true));
        tag.put("bossFirstWins", firsts);
        return tag;
    }

    public void load(CompoundTag tag) {
        // Compatibilidad con guardados viejos (un solo contador "fatigue"/"carry"/"lastDecay",
        // antes de que existieran las categorías): si no hay ninguna clave con sufijo todavía,
        // el valor viejo se vuelca a COMBAT — es la categoría que más TP movía en la práctica y
        // la que menos raro se siente arrancando con algo de fatiga heredada, en vez de perder
        // el dato sin más o repartirlo a ciegas entre las tres.
        boolean hasCategorized = tag.contains("fatigue_" + TrainingCategory.COMBAT.name());
        for (TrainingCategory cat : TrainingCategory.values()) {
            String suffix = cat.name();
            if (hasCategorized) {
                fatigue[cat.ordinal()] = tag.getDouble("fatigue_" + suffix);
                carry[cat.ordinal()] = tag.getDouble("carry_" + suffix);
                lastDecayTime[cat.ordinal()] = tag.getLong("lastDecay_" + suffix);
            } else if (cat == TrainingCategory.COMBAT) {
                fatigue[cat.ordinal()] = tag.getDouble("fatigue");
                carry[cat.ordinal()] = tag.getDouble("carry");
                lastDecayTime[cat.ordinal()] = tag.getLong("lastDecay");
            }
        }
        lastSwingTime = tag.getLong("lastSwing");
        bestMeditationTp = tag.getInt("bestMeditationTp");
        bestTargetPracticeTp = tag.getInt("bestTargetPracticeTp");
        bestWavesTp = tag.getInt("bestWavesTp");
        bestShadowTp = tag.getInt("bestShadowTp");
        shadowSessionTp = tag.getInt("shadowSessionTp");
        milestones.clear();
        milestones.addAll(tag.getCompound("milestones").getAllKeys());
        bossLastWin.clear();
        CompoundTag wins = tag.getCompound("bossLastWin");
        for (String type : wins.getAllKeys()) bossLastWin.put(type, wins.getLong(type));
        bossFirstWins.clear();
        bossFirstWins.addAll(tag.getCompound("bossFirstWins").getAllKeys());
    }
}
