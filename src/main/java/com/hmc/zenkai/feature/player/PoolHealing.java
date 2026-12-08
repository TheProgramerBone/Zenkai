package com.hmc.zenkai.feature.player;

import net.minecraft.world.entity.player.Player;

/**
 * Curación por FRACCIÓN del máximo de las reservas (0.7.2: sacada de HealingWaterBlock.healPools para que la compartan el
 * agua curativa de Namek y el tanque de recuperación, en vez de copiarla).
 *
 * Escribe directo en {@link PlayerStatsAttachment} y deja el espejo body → corazones a PlayerLifeCycle.sync(): tocar la
 * vida vanilla aquí sería un segundo escritor de la misma vida (misma razón que ImmortalityEffect). Sin raza elegida el
 * jugador está fuera del pipeline de Zenkai: no hay body/stamina/ki que curar, manda la vida vanilla.
 */
public final class PoolHealing {
    private PoolHealing() {}

    /**
     * Cura {@code fraction} del máximo de body y stamina (y de ki si {@code ki}) de una vez; como poco 1 punto por reserva
     * que tenga máximo. Sin raza: {@code vanillaHp} corazones de vida vanilla.
     */
    public static void heal(Player player, double fraction, boolean ki, float vanillaHp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(player);
        if (!att.isRaceChosen()) {
            player.heal(vanillaHp);
            return;
        }
        int bodyMax = att.getBodyMax();
        if (bodyMax > 0) att.addBody(amount(bodyMax, fraction));
        int staminaMax = att.getStaminaMax();
        if (staminaMax > 0) att.addStamina(amount(staminaMax, fraction));
        if (ki) {
            int energyMax = att.getEnergyMax();
            if (energyMax > 0) att.addEnergy(amount(energyMax, fraction));
        }
        PlayerLifeCycle.syncIfServer(player);
    }

    /** ¿Body y stamina llenos? Sin raza, la vida vanilla llena. */
    public static boolean isFull(Player player) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(player);
        if (!att.isRaceChosen()) return player.getHealth() >= player.getMaxHealth();
        return att.getBody() >= att.getBodyMax() && att.getStamina() >= att.getStaminaMax();
    }

    private static int amount(int max, double fraction) {
        return (int) Math.max(1, Math.round(max * fraction));
    }
}
