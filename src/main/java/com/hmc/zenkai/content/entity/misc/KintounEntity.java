package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.feature.alignment.AlignmentTier;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** La Kinton: solo carga a quien no es malvado. */
public class KintounEntity extends AbstractKintounEntity {

    public KintounEntity(EntityType<? extends KintounEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected Item dropItem() {
        return ModItems.KINTOUN_ITEM.get();
    }

    @Override
    protected AlignmentTier refusedTier() {
        return AlignmentTier.EVIL;
    }

    @Override
    protected AbstractKintounEntity convertedCloud(ServerLevel level) {
        return new ShadowKintounEntity(ModEntities.SHADOW_KINTOUN.get(), level);
    }

    @Override
    protected void conversionEffects(ServerLevel level) {
        level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.5, getZ(), 40, 0.7, 0.3, 0.7, 0.02);
        level.playSound(null, blockPosition(), SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, SoundSource.NEUTRAL, 1.0f, 0.8f);
    }
}
