package com.hmc.zenkai.feature.namekfish;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekFishEntity;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Pescando con la caña de vainilla en el mar o el pantano de Namek, de vez en cuando lo que pica es un pez gigante: en vez
 * del botín sale el animal entero volando hacia la orilla, vivo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class NamekFishing {
    private NamekFishing() {}

    /** Una de cada tantas capturas. */
    public static final int ONE_IN = 12;

    public static boolean eligible(ResourceKey<Level> dimension, @Nullable ResourceKey<Biome> biome) {
        return dimension == ModDimensions.NAMEK_LEVEL && (biome == ModBiomes.NAMEK_OCEAN || biome == ModBiomes.NAMEK_SWAMP);
    }

    @SubscribeEvent
    public static void onFished(ItemFishedEvent event) {
        var hook = event.getHookEntity();
        if (!(hook.level() instanceof ServerLevel level)) return;
        var biome = level.getBiome(hook.blockPosition());
        if (!eligible(level.dimension(), biome.unwrapKey().orElse(null))) return;
        if (level.random.nextInt(ONE_IN) != 0) return;
        Player player = event.getEntity();
        if (launch(level, player, hook.position(), biome.is(ModBiomes.NAMEK_SWAMP)) == null) return;
        // Cancelar es lo que evita que además caiga el botín de vainilla; el desgaste de la caña se conserva.
        event.damageRodBy(1);
        event.setCanceled(true);
    }

    /** Saca un pez adulto en {@code from} con impulso hacia {@code player}. Null si el mundo no lo aceptó. */
    public static @Nullable NamekFishEntity launch(ServerLevel level, Player player, Vec3 from, boolean swamp) {
        NamekFishEntity fish = ModEntities.NAMEK_FISH.get().create(level);
        if (fish == null) return null;
        double dx = player.getX() - from.x, dy = player.getY() - from.y, dz = player.getZ() - from.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        fish.moveTo(from.x, from.y + 0.6, from.z, yaw, 0F);
        fish.setYBodyRot(yaw);
        fish.setYHeadRot(yaw);
        fish.setUpFor(swamp);
        double flat = Math.sqrt(dx * dx + dz * dz);
        fish.setDeltaMovement(dx * 0.09, 0.55 + Math.max(0, dy) * 0.08 + Math.sqrt(flat) * 0.06, dz * 0.09);
        if (!level.addFreshEntity(fish)) return null;
        level.playSound(null, BlockPos.containing(from), SoundEvents.DOLPHIN_JUMP, fish.getSoundSource(), 1.0F, 0.8F);
        level.addFreshEntity(new ExperienceOrb(level, player.getX(), player.getY() + 0.5, player.getZ() + 0.5, level.random.nextInt(6) + 1));
        player.awardStat(Stats.FISH_CAUGHT);
        return fish;
    }
}
