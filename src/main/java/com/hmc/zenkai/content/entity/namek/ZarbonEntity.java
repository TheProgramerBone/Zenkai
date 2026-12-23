package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

/**
 * Zarbon. La forma monstruo NO es otra entidad: es la fase de transformación de su ficha ({@code transformations}). Al
 * completarla cambian el modelo y la textura, y crece un poco. La fase ({@link EntityStats#getStage()}) solo existe en el
 * servidor y se guarda con sus stats, así que aquí se refleja en un dato sincronizado.
 */
public class ZarbonEntity extends FriezaForceEntity {
    private static final EntityDataAccessor<Boolean> DATA_MONSTER =
            SynchedEntityData.defineId(ZarbonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final ResourceLocation MONSTER_SCALE_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zarbon_monster");

    public ZarbonEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_MONSTER, false);
    }

    @Override
    public int transformAuraRgb() { return 0x4FE0C0; }

    /** ¿Está en su forma monstruo? Válido en los dos lados. */
    public boolean isMonster() { return entityData.get(DATA_MONSTER); }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) syncForm();
    }

    private void syncForm() {
        EntityStats stats = ZenkaiStats.entityStats(this);
        boolean monster = stats != null && stats.getStage() > 0;
        entityData.set(DATA_MONSTER, monster);
        var scale = getAttribute(Attributes.SCALE);
        if (scale == null || scale.hasModifier(MONSTER_SCALE_ID) == monster) return;
        if (monster) scale.addTransientModifier(new AttributeModifier(MONSTER_SCALE_ID, 0.1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        else scale.removeModifier(MONSTER_SCALE_ID);
    }
}
