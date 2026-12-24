package com.hmc.zenkai.content.effect;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEffects;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Set;

/**
 * Orgullo Saiyajin (el frasco de Vegeta): más poder a cambio de no poder curarse. Es un factor más del multiplicador de
 * stats (MasteryEffects.formBonuses), así que sale en la pantalla de stats y en el PL; el Cuerpo deja de subir en PlayerResourcePools (setHealLocked, que pone ZenkaiTickHandlers) y la
 * vida vanilla aquí. Que un aliado te levante si caes sigue funcionando.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public class SaiyanPrideEffect extends MobEffect {

    public static final double STAT_MULT = 1.25;
    public static final int DURATION_TICKS = 3600;

    public SaiyanPrideEffect() {
        super(MobEffectCategory.NEUTRAL, 0x3B62D9);
    }

    /** Sin curas: si la leche lo quitara, el precio del frasco se evitaría cuando conviniera. */
    @Override
    public void fillEffectCures(@NotNull Set<EffectCure> cures, @NotNull MobEffectInstance instance) {}

    public static boolean active(LivingEntity e) { return e.hasEffect(ModEffects.SAIYAN_PRIDE); }

    /** Sin partículas ni icono arriba a la derecha: en el HUD lo avisa su insignia (ClientZenkaiHooks), con el tiempo. */
    public static MobEffectInstance instance() {
        return new MobEffectInstance(ModEffects.SAIYAN_PRIDE, DURATION_TICKS, 0, false, false, false);
    }

    public static int ticksLeft(LivingEntity e) {
        MobEffectInstance i = e.getEffect(ModEffects.SAIYAN_PRIDE);
        return i == null ? 0 : i.getDuration();
    }

    /** Quien no tiene raza no lleva multiplicador de stats: para él se aplica al golpe. */
    public static float damageFactor(Entity attacker) {
        return attacker instanceof Player p && active(p) && !PlayerStatsAttachment.get(p).isRaceChosen() ? (float) STAT_MULT : 1f;
    }

    /** Quien no tiene raza va con la vida vanilla: tampoco se cura. */
    @SubscribeEvent
    public static void onHeal(LivingHealEvent e) {
        if (e.getEntity() instanceof Player p && active(p)) e.setCanceled(true);
    }
}
