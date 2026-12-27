package com.hmc.zenkai.feature.combat;

import com.google.gson.JsonObject;
import com.hmc.zenkai.feature.combat.entity.BossFight;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Parte (0..1) del plus de Ki Fist y de Ki Infuse que un enemigo ignora. El golpe limpio NO se toca: un jefe se ajusta a él
 * ({@code BossReading}) y el plus de ki iba aparte, así que con Ki Fist caía casi en la mitad de golpes. El ki se cobra entero.
 * <p>
 * Sale de {@code "ki_resistance": {"ki_fist": 0.5, "ki_infuse": 0.5}} de la ficha; un jefe que no la declare lleva {@link #BOSS} y el
 * resto nada. Con el 50 %, Ki Fist al máximo pasa de ×1,77 a ×1,38 de daño ({@code tools/boss_ki_resist_sim.py}): sigue valiendo su ki.
 * Las armas de ki no cuentan: son otra habilidad, con su propio coste.
 */
public record KiResistance(float fist, float infuse) {

    public static final KiResistance NONE = new KiResistance(0f, 0f);
    public static final KiResistance BOSS = new KiResistance(0.5f, 0.5f);

    public static final StreamCodec<FriendlyByteBuf, KiResistance> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, KiResistance::fist,
            ByteBufCodecs.FLOAT, KiResistance::infuse,
            KiResistance::new);

    /** Una clave que falte vale 0: declarar solo una deja la otra sin resistencia. */
    public static KiResistance parse(JsonObject o) {
        return new KiResistance(read(o, "ki_fist"), read(o, "ki_infuse"));
    }

    private static float read(JsonObject o, String key) {
        return o.has(key) ? Mth.clamp(o.get(key).getAsFloat(), 0f, 1f) : 0f;
    }

    public static KiResistance of(Entity victim) {
        if (!(victim instanceof LivingEntity)) return NONE;
        KiResistance own = EntityStatsManager.kiResistance(BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()));
        return own != null ? own : BossFight.isBoss(victim) ? BOSS : NONE;
    }
}
