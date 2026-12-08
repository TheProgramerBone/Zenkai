package com.hmc.zenkai.feature.machine;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;

/**
 * Qué cuenta como «hostil» para las defensas de la base (torreta de ki y generador de barrera, 0.7.2): lo que implementa
 * {@link Enemy} o está en la categoría MONSTER. Las dos cosas porque no todos los mods (ni todos los mobs de Zenkai: el
 * Saibaman no es Enemy) marcan lo mismo. Nunca un jugador, aunque algún mod lo meta en MONSTER.
 */
public final class HostileTargets {
    private HostileTargets() {}

    public static boolean isHostile(Entity e) {
        if (!(e instanceof LivingEntity le) || !le.isAlive()) return false;
        if (e instanceof net.minecraft.world.entity.player.Player) return false;
        return e instanceof Enemy || e.getType().getCategory() == MobCategory.MONSTER;
    }
}
