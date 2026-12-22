package com.hmc.zenkai.feature.combat.entity;

import com.google.gson.JsonObject;

/**
 * Rasgos de combate de un NPC (2026-11-27, auditoría de los cerebros de combate), leídos de {@code moveset} en su ficha de
 * {@code zenkai_entities}. Cada clave es opcional; sin ninguna, {@link #NONE} (el NPC no tiene rasgos). Los ejecuta
 * content/entity/ai/NpcTraits.
 * <pre>
 * "ki_infuse": 0.3,                                         // infunde ki en los puños a ratos: +30 % al daño de su melee
 * "can_parry": true,                                        // para golpes cuerpo a cuerpo (ParryServer.tryMobParry) sin Kiai
 * "regenerate": { "at_health_pct": 25, "heal_pct": 35, "duration_ticks": 50 },   // una vez por pelea, interrumpible
 * "self_destruct": { "at_health_pct": 25, "damage_mult": 2.5, "size": 3 }          // se lanza contra ti y explota
 * "clash_skill": 0.35                                       // puntería en el choque de haces: 0,2 Saibaman, 0,35 normal, 0,7 jefe
 * </pre>
 * @param kiInfuse          bono al daño del melee mientras infunde (0 = no infunde)
 * @param canParry          puede parar golpes aunque su ficha no traiga Kiai
 * @param regenAtPct        % de vida por debajo del que regenera (0 = no regenera)
 * @param regenHealPct      % de la vida máxima que recupera si nadie le interrumpe
 * @param regenTicks        ticks que dura la regeneración (quieto, interrumpible)
 * @param destructAtPct     % de vida por debajo del que se autodetona (0 = nunca)
 * @param destructDamageMult multiplicador del daño de la explosión sobre el de la técnica EXPLOSION
 * @param destructSize      tamaño (1..5) de la explosión
 * @param clashSkill        puntería en el choque de haces, 0..1 (ClashRules.mobPressTick)
 */
public record NpcTraitDef(double kiInfuse, boolean canParry, int regenAtPct, int regenHealPct, int regenTicks,
                          int destructAtPct, double destructDamageMult, int destructSize, double clashSkill) {

    /** Sin {@code clash_skill}: la puntería normal. */
    public NpcTraitDef(double kiInfuse, boolean canParry, int regenAtPct, int regenHealPct, int regenTicks,
                       int destructAtPct, double destructDamageMult, int destructSize) {
        this(kiInfuse, canParry, regenAtPct, regenHealPct, regenTicks, destructAtPct, destructDamageMult, destructSize,
                com.hmc.zenkai.feature.technique.clash.ClashRules.DEFAULT_MOB_SKILL);
    }

    public static final NpcTraitDef NONE = new NpcTraitDef(0.0, false, 0, 0, 0, 0, 0.0, 0);

    public boolean regenerates() { return regenAtPct > 0 && regenHealPct > 0 && regenTicks > 0; }

    public boolean selfDestructs() { return destructAtPct > 0; }

    /** Copia con otro bono de ki infuse y otro parry (la Sombra los toma de su dueño). */
    public NpcTraitDef withInfuseAndParry(double infuse, boolean parry) {
        return new NpcTraitDef(infuse, parry, regenAtPct, regenHealPct, regenTicks, destructAtPct, destructDamageMult,
                destructSize, clashSkill);
    }

    /** Lee los rasgos del objeto {@code moveset}; null si no declara ninguno. Valores recortados a rango. */
    public static NpcTraitDef parse(JsonObject ms) {
        boolean any = false;
        double infuse = 0.0;
        boolean parry = false;
        int rAt = 0, rHeal = 0, rTicks = 0, dAt = 0, dSize = 0;
        double dMult = 0.0, clash = com.hmc.zenkai.feature.technique.clash.ClashRules.DEFAULT_MOB_SKILL;
        if (ms.has("clash_skill")) {
            clash = clamp(ms.get("clash_skill").getAsDouble(), 0.0, 1.0);
            any = true;
        }
        if (ms.has("ki_infuse")) {
            infuse = clamp(ms.get("ki_infuse").getAsDouble(), 0.0, 2.0);
            any = true;
        }
        if (ms.has("can_parry")) {
            parry = ms.get("can_parry").getAsBoolean();
            any = true;
        }
        if (ms.has("regenerate") && ms.get("regenerate").isJsonObject()) {
            JsonObject r = ms.getAsJsonObject("regenerate");
            rAt = (int) clamp(r.has("at_health_pct") ? r.get("at_health_pct").getAsInt() : 25, 1, 90);
            rHeal = (int) clamp(r.has("heal_pct") ? r.get("heal_pct").getAsInt() : 35, 1, 100);
            rTicks = (int) clamp(r.has("duration_ticks") ? r.get("duration_ticks").getAsInt() : 50, 10, 200);
            any = true;
        }
        if (ms.has("self_destruct") && ms.get("self_destruct").isJsonObject()) {
            JsonObject d = ms.getAsJsonObject("self_destruct");
            dAt = (int) clamp(d.has("at_health_pct") ? d.get("at_health_pct").getAsInt() : 25, 1, 90);
            dMult = clamp(d.has("damage_mult") ? d.get("damage_mult").getAsDouble() : 2.5, 0.1, 10.0);
            dSize = (int) clamp(d.has("size") ? d.get("size").getAsInt() : 3, 1, 5);
            any = true;
        }
        return any ? new NpcTraitDef(infuse, parry, rAt, rHeal, rTicks, dAt, dMult, dSize, clash) : null;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
