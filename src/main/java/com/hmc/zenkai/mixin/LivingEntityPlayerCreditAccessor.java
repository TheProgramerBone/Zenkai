package com.hmc.zenkai.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Ventana en la que un mob «recuerda» al jugador que lo hirió (XP y botín de jugador). El setter público de vanilla
 * ({@code setLastHurtByPlayer}) pone aquí la EDAD de la entidad, no los 100 ticks de un golpe real: un mob recién
 * aparecido no soltaría nada. Lo usa la torreta de ki ({@code TurretCredit}).
 */
@Mixin(LivingEntity.class)
public interface LivingEntityPlayerCreditAccessor {
    @Accessor("lastHurtByPlayerTime")
    void zenkai$setLastHurtByPlayerTime(int ticks);
}
