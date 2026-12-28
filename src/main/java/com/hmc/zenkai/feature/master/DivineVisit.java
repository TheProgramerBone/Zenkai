package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.entity.master.BillsEntity;
import com.hmc.zenkai.content.entity.master.WhisEntity;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Visita de Whis y Bills: vienen por la comida (la Tarta de Fresas con Helado, receta de Tori-Bot), se quedan un rato y se van solos. Mientras no exista
 * su planeta es la forma de encontrarlos jugando. La hora de irse va en cada uno, así que aguanta un reinicio.
 */
public final class DivineVisit {
    private DivineVisit() {}

    /** Diez minutos: da para la prueba y un sparring con cada uno. */
    public static final int DURATION_TICKS = 10 * 60 * 20;
    /** Receta del postre: Tori-Bot la enseña. Se cocina con ingredientes de vanilla. */
    public static final net.minecraft.resources.ResourceLocation RECIPE =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "divine_delicacy");
    /** Con ellos ya a esta distancia no hace falta invitarlos otra vez. */
    private static final double NEAR = 64.0;

    /** Los trae junto al jugador. Devuelve por qué no se pudo, o null si han venido. */
    public static @Nullable Component invite(ServerPlayer sp) {
        ServerLevel level = sp.serverLevel();
        if (!level.getEntitiesOfClass(ZenkaiMasterEntity.class, sp.getBoundingBox().inflate(NEAR),
                m -> m instanceof BillsEntity || m instanceof WhisEntity).isEmpty()) {
            return Component.translatable("messages.zenkai.delicacy.already_here");
        }
        Vec3 look = Vec3.directionFromRotation(0f, sp.getYRot()), side = new Vec3(-look.z, 0, look.x);
        Vec3 front = sp.position().add(look.scale(3.5));
        BlockPos forBills = standing(level, front.add(side.scale(1.3))), forWhis = standing(level, front.add(side.scale(-1.3)));
        if (forBills == null || forWhis == null) return Component.translatable("messages.zenkai.delicacy.no_room");
        arrive(level, ModEntities.BILLS.get().create(level), forBills, sp);
        arrive(level, ModEntities.WHIS.get().create(level), forWhis, sp);
        level.playSound(null, sp.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 1f, 1.6f);
        MasterChat.send(sp, "whis", Component.translatable("messages.zenkai.whis.arrives"));
        return null;
    }

    private static void arrive(ServerLevel level, @Nullable ZenkaiMasterEntity master, BlockPos at, ServerPlayer host) {
        if (master == null) return;
        Vec3 pos = Vec3.atBottomCenterOf(at);
        float yaw = (float) Math.toDegrees(Math.atan2(host.getZ() - pos.z, host.getX() - pos.x)) - 90f;
        master.moveTo(pos.x, pos.y, pos.z, yaw, 0f);
        master.setYBodyRot(yaw);
        master.setYHeadRot(yaw);
        master.setRestYaw(yaw);
        master.setVisitUntil(level.getGameTime() + DURATION_TICKS);
        level.addFreshEntity(master);
        beam(level, pos);
    }

    /** Suelo firme con sitio para ellos, a la altura del jugador o cerca. */
    private static @Nullable BlockPos standing(ServerLevel level, Vec3 at) {
        BlockPos base = BlockPos.containing(at);
        for (int d = 0; d <= 4; d++) {
            for (int dy : d == 0 ? new int[]{0} : new int[]{d, -d}) {
                BlockPos p = base.above(dy);
                if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)
                        && level.noCollision(ModEntities.WHIS.get().getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(p)))
                        && level.getFluidState(p).isEmpty()) return p;
            }
        }
        return null;
    }

    /** Se le acabó la visita. */
    public static void leave(ZenkaiMasterEntity master) {
        if (!(master.level() instanceof ServerLevel level)) return;
        beam(level, master.position());
        level.playSound(null, master.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.NEUTRAL, 1f, 1.6f);
        for (ServerPlayer sp : level.players()) {
            if (sp.distanceToSqr(master) < 32 * 32) {
                MasterChat.send(sp, master.masterId(), Component.translatable("messages.zenkai." + master.masterId() + ".leaves"));
            }
        }
        master.discard();
    }

    /** Columna de luz, como viajan ellos. */
    private static void beam(ServerLevel level, Vec3 at) {
        for (int i = 0; i < 24; i++) level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + i * 0.5, at.z, 3, 0.25, 0.2, 0.25, 0.01);
    }
}
