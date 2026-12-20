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

/** La nube ensombrecida: no carga a los de buen corazón. */
public class ShadowKintounEntity extends AbstractKintounEntity {

    public ShadowKintounEntity(EntityType<? extends ShadowKintounEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected Item dropItem() {
        return ModItems.SHADOW_KINTOUN_ITEM.get();
    }

    @Override
    public boolean isShadow() {
        return true;
    }

    @Override
    protected AlignmentTier refusedTier() {
        return AlignmentTier.GOOD;
    }

    @Override
    protected AbstractKintounEntity convertedCloud(ServerLevel level) {
        return new KintounEntity(ModEntities.KINTOUN.get(), level);
    }

    @Override
    protected void conversionEffects(ServerLevel level) {
        level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 0.5, getZ(), 40, 0.7, 0.3, 0.7, 0.02);
        level.playSound(null, blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 1.0f, 1.6f);
    }
}
