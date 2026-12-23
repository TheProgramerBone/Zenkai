package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

/** Nail, el guardián del Gurú: un guerrero namekiano (defiende, patrulla y tiene los mismos aliados) con su propia ficha. */
public class NailEntity extends NamekianWarriorEntity {
    public NailEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
    }

    /** Personaje con nombre: no desaparece al alejarse. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    public static AttributeSupplier.Builder createAttributes() {
        return NamekianWarriorEntity.createAttributes()
                .add(Attributes.MAX_HEALTH, 60.0D)
                .add(Attributes.ATTACK_DAMAGE, 7.0D)
                .add(Attributes.FOLLOW_RANGE, 32.0D)
                .add(Attributes.SCALE, 1.05D);
    }
}
