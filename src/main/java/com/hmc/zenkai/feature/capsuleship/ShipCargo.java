package com.hmc.zenkai.feature.capsuleship;

import com.hmc.zenkai.content.entity.namek.NamekMantaEntity;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;

/**
 * Qué mobs viajan de carga en la nave comunitaria. La regla es por lo que ES el mob y no por una lista, para que los animales y
 * aldeanos de otros mods suban sin hacer nada: animal pacífico de tierra o aldeano. Los tags {@code zenkai:ship_cargo} (suma) y
 * {@code zenkai:ship_cargo_denied} (veta, y manda) son para los casos sueltos y para modpacks.
 */
public final class ShipCargo {
    private ShipCargo() {}

    /** Cupo aparte del de jugadores: la carga nunca deja a nadie en tierra. */
    public static final int CAPACITY = 8;

    /** Un «animal» de otro mod más grande que esto casi seguro es un jefe o una criatura gigante. */
    private static final float MAX_WIDTH = 2f;
    private static final float MAX_HEIGHT = 3f;
    /** A qué distancia del jugador vale un animal atado. */
    private static final double LEASH_RANGE = 10;

    public static boolean allows(Mob mob, Player by) {
        if (!mob.isAlive() || mob.isPassenger() || mob.isVehicle()) return false;
        if (mob.getType().is(ModTags.EntityTypes.SHIP_CARGO_DENIED)) return false;
        // La montura de otro no se la lleva nadie. La manta, además, solo domada: salvaje es fauna grande.
        if (mob instanceof OwnableEntity pet && pet.getOwnerUUID() != null && !pet.getOwnerUUID().equals(by.getUUID())) {
            return false;
        }
        if (mob instanceof NamekMantaEntity manta) return manta.isOwnedBy(by);
        if (mob.getType().is(ModTags.EntityTypes.SHIP_CARGO)) return true;
        if (mob instanceof Enemy || !(mob instanceof Animal || mob instanceof AbstractVillager)) return false;
        MobCategory category = mob.getType().getCategory();
        // Lo acuático moriría en tierra: viaja en cubeta.
        if (category == MobCategory.MONSTER || category == MobCategory.WATER_CREATURE || category == MobCategory.WATER_AMBIENT
                || category == MobCategory.UNDERGROUND_WATER_CREATURE || category == MobCategory.AXOLOTLS) return false;
        return mob.getBbWidth() <= MAX_WIDTH && mob.getBbHeight() <= MAX_HEIGHT;
    }

    /** El mob más cercano que este jugador lleva atado, pueda subir o no. */
    @Nullable
    public static Mob leashedBy(Player player) {
        return player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(LEASH_RANGE),
                        m -> m.getLeashHolder() == player).stream()
                .min(Comparator.<Mob, Boolean>comparing(m -> !allows(m, player)).thenComparingDouble(player::distanceToSqr))
                .orElse(null);
    }
}
