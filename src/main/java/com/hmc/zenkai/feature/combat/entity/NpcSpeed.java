package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.Style;
import com.hmc.zenkai.feature.combat.PowerLevel;
import com.hmc.zenkai.feature.player.PlayerRaceStats;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Velocidad por estadísticas de los NPC (P2.10, 2026-11-27): la MISMA regla que la del jugador, para que un NPC y un jugador con el
 * mismo poder vayan igual de rápido. Antes solo la tenía el jugador y un jefe de millones de PL corría como un Saibaman.
 * <ul>
 *   <li>Factor = {@code PowerLevel.speedFactor(PL del NPC / PL de un HUMANO recién creado, scaling)}, con los mismos
 *       {@code scaling.fly} y {@code scaling.movement} y los mismos topes de config que el jugador. Vale 1,0 al nivel de un recién
 *       creado: el NPC de poder bajo no cambia.</li>
 *   <li>VUELO: multiplica la velocidad del cerebro de vuelo de combate ({@code AirCombatBrain}), que ya tiene su {@code speed} por
 *       ficha. Si un NPC concreto sale demasiado rápido, se corrige con {@code moveset.air_combat.speed} (válvula por NPC).</li>
 *   <li>TIERRA: un modificador de MOVEMENT_SPEED SOLO mientras tiene un objetivo, igual que el jugador solo gana velocidad al
 *       esprintar: andar sin pelear sigue a la velocidad de la ficha.</li>
 * </ul>
 * Sin ficha de stats (PL 0) o sin inicializar: factor 1,0.
 */
public final class NpcSpeed {
    private NpcSpeed() {}

    private static final ResourceLocation MOD_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "npc_speed_stats");

    /** Cuántas veces supera el poder del NPC al de un humano recién creado (≥ 1,0). */
    public static double ratio(LivingEntity le) {
        EntityStats st = le.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
        if (st == null || !st.isInitialized()) return 1.0;
        return PowerLevel.speedRatio(PowerLevel.compute(st), PlayerRaceStats.freshPowerLevel(Race.HUMAN, Style.MARTIAL_ARTIST));
    }

    /** Factor de vuelo (≥ 1,0), con el tope de vuelo de config. */
    public static double flyFactor(LivingEntity le) {
        return Math.min(ServerConfig.flyMultiplierCap(), PowerLevel.speedFactor(ratio(le), ServerConfig.flyScaling()));
    }

    /** Factor de carrera (≥ 1,0), con el tope de carrera de config. */
    public static double runFactor(LivingEntity le) {
        return Math.min(ServerConfig.speedMultiplierCap(), PowerLevel.speedFactor(ratio(le), ServerConfig.movementScaling()));
    }

    /**
     * Aplica o retira el modificador de carrera según tenga objetivo. Se llama desde la IA del servidor; solo toca el atributo si el
     * valor cambió (cada cambio marca el atributo como sucio y lo sincroniza).
     */
    public static void tickGround(Mob mob) {
        AttributeInstance attr = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        double want = (mob.getTarget() != null && mob.getTarget().isAlive()) ? runFactor(mob) - 1.0 : 0.0;
        AttributeModifier cur = attr.getModifier(MOD_ID);
        double have = cur == null ? 0.0 : cur.amount();
        if (Math.abs(want - have) < 1.0e-3) return;
        if (cur != null) attr.removeModifier(MOD_ID);
        if (want > 1.0e-3) attr.addTransientModifier(new AttributeModifier(MOD_ID, want, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }
}
