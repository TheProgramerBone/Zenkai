package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Soldado raso de Freezer: un mismo modelo y una misma armadura con varias pieles (piel, pelo, cuernos y manchas), una al azar
 * al aparecer. El corpulento y el explorador son dos tipos con esta clase; lo que cambia es su lista de pieles y cuántos llevan
 * scouter. Cada piel es {@code textures/entity/<tipo>_<piel>.png}, que pinta {@code tools/gen_fuerzas_freezer.py} (PIELES).
 */
public class FriezaSoldierEntity extends FriezaForceEntity {
    public static final List<String> SOLDIER_SKINS = List.of("blue", "green", "red", "yellow", "ashen");
    public static final List<String> SCOUT_SKINS = List.of("purple", "green", "orange", "teal", "crimson");
    /** Rojo, el color corriente entre la tropa: el verde y el azul quedan para los oficiales. */
    private static final int LENS = 0xC8423A;

    private static final EntityDataAccessor<Integer> DATA_SKIN = SynchedEntityData.defineId(FriezaSoldierEntity.class, EntityDataSerializers.INT);

    private final List<String> skins;
    private final float scouterChance;

    /** @param scouterChance fracción de soldados que aparece con el scouter puesto */
    public FriezaSoldierEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level, List<String> skins, float scouterChance,
                               float scouterHeight) {
        super(type, level, LENS, scouterHeight);
        this.skins = skins;
        this.scouterChance = scouterChance;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SKIN, 0);
    }

    public String getSkin() {
        return skins.get(Math.floorMod(entityData.get(DATA_SKIN), skins.size()));
    }

    /** Una piel desconocida (renombrada o escrita a mano) cae en la primera. */
    public void setSkin(String skin) {
        entityData.set(DATA_SKIN, Math.max(0, skins.indexOf(skin)));
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance difficulty,
                                                  @NotNull MobSpawnType reason, @Nullable SpawnGroupData group) {
        setSkin(skins.get(random.nextInt(skins.size())));
        if (random.nextFloat() >= scouterChance) setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        return super.finalizeSpawn(level, difficulty, reason, group);
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Skin", getSkin());
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Skin")) setSkin(tag.getString("Skin"));
    }
}
