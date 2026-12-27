package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.training.TrainingHooks;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.Map;
import java.util.UUID;

/**
 * TP de los jefes: una bolsa por fuerza, repartida según el daño de cada jugador. Sustituye al TP por daño y al de la muerte
 * (que solo cobraba el último golpe). Va en LOWEST: un jefe con segunda fase cancela su muerte, y no debe pagar dos veces.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class BossRewards {
    private BossRewards() {}

    /** Bolsa = fuerza del jefe, escalada sin contar formas, × el plus por la forma de cada uno, × esto. */
    public static final double POT_PER_STRENGTH = 1.5;

    /** Bolsa del jefe para {@code who}. Una ficha con {@code rewards.tp} en número manda sobre la automática. */
    public static double pot(LivingEntity boss, EntityStats st, UUID who) {
        EntityStatDef def = EntityStatsManager.get(BuiltInRegistries.ENTITY_TYPE.getKey(boss.getType()));
        if (def != null && def.rewardTp() != null) {
            try { return Math.max(0, Integer.parseInt(def.rewardTp().trim())); }
            catch (NumberFormatException ignored) { }   // "auto" o "animal"
        }
        return st.fight().rewardStrength(st) * st.fight().formBonus(who) * POT_PER_STRENGTH;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent e) {
        LivingEntity boss = e.getEntity();
        if (boss.level().isClientSide() || boss.getServer() == null || !BossFight.isBoss(boss)) return;
        EntityStats st = ZenkaiStats.entityStats(boss);
        Map<UUID, Double> shares = st.fight().shares();
        // Las bolsas salen del daño anotado: se calculan antes de borrarlo.
        Map<UUID, Double> pots = new java.util.HashMap<>();
        for (UUID id : shares.keySet()) pots.put(id, pot(boss, st, id));
        st.fight().clearDamage();
        if (shares.isEmpty()) {
            // Sin daño anotado (capa de combate apagada por gamerule): cobra quien lo mató, como un mob común.
            Player killer = EntityDeathRewardHandler.resolveKiller(e.getSource());
            if (killer == null) return;
            shares = Map.of(killer.getUUID(), 1.0);
        }

        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(boss.getType());
        for (var share : shares.entrySet()) {
            // Primero su mundo y luego el servidor entero: quien ya cruzó a otra dimensión también cobra.
            ServerPlayer sp = boss.level().getPlayerByUUID(share.getKey()) instanceof ServerPlayer here
                    ? here : boss.getServer().getPlayerList().getPlayer(share.getKey());
            if (sp == null) continue;
            TrainingHooks.BossGrant got = TrainingHooks.grantFromBoss(sp, type,
                    pots.containsKey(share.getKey()) ? pots.get(share.getKey()) : pot(boss, st, share.getKey()), share.getValue());
            if (got.first() + got.mind() > 0) {
                sp.sendSystemMessage(Component.translatable("messages.zenkai.boss_first", boss.getType().getDescription(),
                        ZenkaiNumbers.screen((long) got.first()), ZenkaiNumbers.screen((long) got.mind())).withStyle(ChatFormatting.GOLD));
            }
            if (got.normal() > 0) {
                com.hmc.zenkai.feature.notice.TpGainPacket.session(sp, Component.translatable("messages.zenkai.tp_source.boss",
                        ZenkaiNumbers.percent(share.getValue())), got.normal(), 0, false);
            }
        }
    }
}
