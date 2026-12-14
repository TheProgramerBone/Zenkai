package com.hmc.zenkai.content.entity.technique;

import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

/**
 * Solo el DIBUJO del Rayo de caramelo (CandyBeamRenderer): nace en el origen, guarda hacia dónde llega y vive unas décimas.
 * No toca nada: el efecto ya lo resolvió MajinCandyBeam al lanzarlo.
 */
public class CandyBeamEntity extends Entity {

    public static final int LIFE = 8;

    private static final EntityDataAccessor<Vector3f> DATA_END =
            SynchedEntityData.defineId(CandyBeamEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> DATA_RGB =
            SynchedEntityData.defineId(CandyBeamEntity.class, EntityDataSerializers.INT);

    /** Cámara lenta de depuración ({@code /zkvfx candybeam}): cuántas veces más dura en el cliente. */
    private int slow = 1;

    public CandyBeamEntity(EntityType<? extends CandyBeamEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public static void spawn(ServerLevel level, Vec3 from, Vec3 to, int rgb) {
        CandyBeamEntity beam = new CandyBeamEntity(ModEntities.CANDY_BEAM.get(), level);
        beam.setPos(from.x, from.y, from.z);
        beam.entityData.set(DATA_END, to.subtract(from).toVector3f());
        beam.entityData.set(DATA_RGB, rgb & 0xFFFFFF);
        level.addFreshEntity(beam);
    }

    /** Solo cliente, para /zkvfx: una copia que nadie más ve, sin pasar por el servidor. */
    public static CandyBeamEntity preview(Level level, Vec3 from, Vec3 to, int rgb, int slow) {
        CandyBeamEntity beam = new CandyBeamEntity(ModEntities.CANDY_BEAM.get(), level);
        beam.setPos(from.x, from.y, from.z);
        beam.entityData.set(DATA_END, to.subtract(from).toVector3f());
        beam.entityData.set(DATA_RGB, rgb & 0xFFFFFF);
        beam.slow = Math.max(1, slow);
        beam.setId(-4_000_000 - beam.getId());
        return beam;
    }

    /** Edad en ticks de efecto (con la cámara lenta ya aplicada). */
    public float age(float partialTick) { return (tickCount + partialTick) / slow; }

    /** Extremo del rayo, relativo a la posición de la entidad. */
    public Vec3 end() { return new Vec3(this.entityData.get(DATA_END)); }

    public int rgb() { return this.entityData.get(DATA_RGB); }

    @Override
    protected void defineSynchedData(@NotNull SynchedEntityData.Builder builder) {
        builder.define(DATA_END, new Vector3f());
        builder.define(DATA_RGB, 0xFF6EBE);
    }

    @Override
    public void tick() {
        super.tick();
        if (tickCount >= LIFE * slow) discard();
    }

    @Override protected void readAdditionalSaveData(@NotNull CompoundTag tag) { }
    @Override protected void addAdditionalSaveData(@NotNull CompoundTag tag) { }
    @Override public boolean isPickable() { return false; }
}
