package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import com.hmc.zenkai.feature.vehicle.GhostRideGuard;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Montado fantasma: cuándo se resincroniza a un cliente que sigue mandando entrada de montura sin ir montado. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GhostRideGameTests {
    private GhostRideGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ghostRiderIsResyncedOnlyWhenItLasts(GameTestHelper helper) {
        ServerPlayer rider = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        SpacePodEntity pod = new SpacePodEntity(ModEntities.SPACE_POD.get(), helper.getLevel());
        Vec3 at = helper.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(1, 100, 1)));
        pod.moveTo(at.x, at.y, at.z, 0f, 0f);
        helper.getLevel().addFreshEntity(pod);

        rider.startRiding(pod, true);
        helper.assertTrue(!GhostRideGuard.onRiderInput(rider, 0), "Montado de verdad no se toca");
        rider.stopRiding();

        for (int t = 0; t < GhostRideGuard.GRACE_TICKS; t++) {
            helper.assertTrue(!GhostRideGuard.onRiderInput(rider, 100 + t), "La latencia normal no resincroniza");
        }
        helper.assertTrue(GhostRideGuard.onRiderInput(rider, 100 + GhostRideGuard.GRACE_TICKS),
                "Si la contradicción dura, se resincroniza");
        helper.assertTrue(!GhostRideGuard.onRiderInput(rider, 1000), "Paquetes sueltos no suman");

        rider.startRiding(pod, true);
        helper.assertTrue(!GhostRideGuard.onRiderInput(rider, 2000), "Al volver a subir se olvida la bajada");
        rider.stopRiding();
        pod.discard();
        helper.succeed();
    }
}
