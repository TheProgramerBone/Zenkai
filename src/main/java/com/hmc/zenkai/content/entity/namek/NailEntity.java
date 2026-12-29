package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Nail, el guardián del Gurú: un guerrero namekiano (defiende, patrulla y tiene los mismos aliados) con su propia ficha. */
public class NailEntity extends NamekianWarriorEntity {
    public NailEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
    }

    /** Personaje con nombre: no desaparece al alejarse. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    protected boolean servesVillage() { return false; }

    /** Guarda la casa del Gurú, así que también sale al paso de un malvado que se acerque. */
    @Override
    protected @Nullable BlockPos guardedPlace() { return patrolCenter(); }

    /**
     * Ronda solo donde hay suelo a la altura de su puesto: la casa está en lo alto de una aguja de 62 bloques y un punto de la
     * terraza hacia fuera lo mandaría a buscar camino hacia el vacío.
     */
    @Override
    protected boolean canPatrolTo(BlockPos pos) {
        BlockPos center = patrolCenter();
        if (center == null) return false;
        for (int dy = 1; dy >= -2; dy--) {
            BlockPos floor = new BlockPos(pos.getX(), center.getY() + dy - 1, pos.getZ());
            if (level().getBlockState(floor).blocksMotion()) return !level().getBlockState(floor.above()).blocksMotion();
        }
        return false;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return NamekianWarriorEntity.createAttributes()
                .add(Attributes.MAX_HEALTH, 60.0D)
                .add(Attributes.ATTACK_DAMAGE, 7.0D)
                .add(Attributes.FOLLOW_RANGE, 32.0D)
                .add(Attributes.SCALE, 1.05D);
    }
}
