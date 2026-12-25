package com.hmc.zenkai.content.effect;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * La cosecha arrojada sobre un huerto hace crecer la zona aunque no salpique a nadie: la arrojadiza da de golpe unos
 * segundos de efecto y la persistente lo mantiene mientras dura su nube. No se guarda: al cerrar el mundo se pierde.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class HarvestPotionEvents {
    private HarvestPotionEvents() {}

    /** Segundos de efecto que aplica de golpe la arrojadiza, y que dura la zona de la persistente (como su nube). */
    private static final int SPLASH_SECONDS = 10, LINGERING_SECONDS = 30;

    private static final List<Patch> PATCHES = new ArrayList<>();

    private static final class Patch {
        final ServerLevel level;
        final BlockPos center;
        final int amplifier;
        int ticks = LINGERING_SECONDS * 20;

        Patch(ServerLevel level, BlockPos center, int amplifier) {
            this.level = level;
            this.center = center;
            this.amplifier = amplifier;
        }
    }

    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent e) {
        if (!(e.getProjectile() instanceof ThrownPotion potion) || !(potion.level() instanceof ServerLevel level)) return;
        var stack = potion.getItem();
        for (var effect : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            if (!effect.is(ModEffects.HARVEST)) continue;
            BlockPos center = BlockPos.containing(e.getRayTraceResult().getLocation());
            int amplifier = effect.getAmplifier();
            if (stack.is(Items.LINGERING_POTION)) PATCHES.add(new Patch(level, center, amplifier));
            else HarvestEffect.grow(level, center, amplifier, HarvestEffect.hitsPerSecond(amplifier) * SPLASH_SECONDS);
            return;
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        PATCHES.removeIf(patch -> {
            if (patch.ticks % 20 == 0 && patch.level.isLoaded(patch.center)) {
                HarvestEffect.grow(patch.level, patch.center, patch.amplifier, HarvestEffect.hitsPerSecond(patch.amplifier));
            }
            return --patch.ticks <= 0;
        });
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent e) {
        PATCHES.clear();
    }
}
