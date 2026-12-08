package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.feature.technique.PhysicalTechnique;

/**
 * Una técnica física que una entidad puede usar, tal cual viene del datapack. Espejo de
 * {@link EntityKiAttack} pero sin proyectil: el efecto (daño + empuje/aturdimiento) se aplica
 * directamente sobre el objetivo — ver {@link com.hmc.zenkai.content.entity.ai.PhysicalAttackGoal}.
 *
 * El daño NO está aquí: sale de PhysicalCombatServer.computeDamage con la fuerza (STR) de la
 * entidad (sus stats del JSON), por damageMult. Un mob más fuerte pega más sin tocar el ataque.
 *
 * cooldown/range van POR entrada: dos técnicas distintas tienen su propio ritmo y alcance.
 *
 * {@code launch} (solo {@code heavy_blow}): el golpeado sale como un meteorito y puede romper bloques
 * ({@link com.hmc.zenkai.feature.combat.HumanMeteor}).
 *
 * {@code tier} y {@code role}: igual que en {@link EntityKiAttack} (P3.3, 2026-11-29). Crudos -1 / NaN = sale del tier.
 */
public record EntityPhysicalAttack(PhysicalTechnique type, int cooldownTicks, double range,
                                    double damageMult, @org.jetbrains.annotations.Nullable NpcTier tier,
                                    @org.jetbrains.annotations.Nullable SkillRole role, boolean launch) {

    public EntityPhysicalAttack(PhysicalTechnique type, int cooldownTicks, double range, double damageMult) {
        this(type, cooldownTicks, range, damageMult, null, null);
    }

    public EntityPhysicalAttack(PhysicalTechnique type, int cooldownTicks, double range, double damageMult,
                                @org.jetbrains.annotations.Nullable NpcTier tier,
                                @org.jetbrains.annotations.Nullable SkillRole role) {
        this(type, cooldownTicks, range, damageMult, tier, role, false);
    }

    @Override
    public int cooldownTicks() {
        if (cooldownTicks >= 0) return cooldownTicks;
        return (tier != null ? tier : NpcTier.MEDIUM).physicalCooldown(type);
    }

    @Override
    public double damageMult() {
        if (!Double.isNaN(damageMult)) return damageMult;
        return (tier != null ? tier : NpcTier.MEDIUM).damageMult;
    }

    public SkillRole resolvedRole() { return role != null ? role : SkillRole.of(type); }

    /** Vacío si el tipo no existe (JSON con un nombre mal escrito): la entrada se descarta. */
    public boolean valid() { return type != null; }
}
