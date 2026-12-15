package com.hmc.zenkai.gametest;

import com.hmc.zenkai.feature.sense.SenseKiScanPacket;
import com.hmc.zenkai.feature.sense.SenseKiDataPacket;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Sentir el ki: lo que se puede comprobar sin cliente. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SenseKiGameTests {
    private SenseKiGameTests() {}

    /**
     * Un solo criterio de jefe: {@code zenkai:bosses} contiene los de la convención {@code c:bosses}, así que un jefe de otro
     * mod lo es también para el sentido, el nivel de poder y el agarre.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void conventionBossesAreZenkaiBosses(GameTestHelper helper) {
        int checked = 0;
        for (var holder : BuiltInRegistries.ENTITY_TYPE.getTagOrEmpty(Tags.EntityTypes.BOSSES)) {
            EntityType<?> type = holder.value();
            helper.assertTrue(type.is(ModTags.EntityTypes.BOSSES), "jefe de c:bosses fuera de zenkai:bosses: " + type);
            checked++;
        }
        helper.assertTrue(checked > 0, "c:bosses llegó vacío");
        helper.assertTrue(EntityType.WARDEN.is(ModTags.EntityTypes.BOSSES), "el warden sigue siendo jefe");
        helper.succeed();
    }

    /** El sentido cuenta el aturdimiento de cualquier criatura, pero no el inmóvil oculto de una escena. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void stunIsSensedButNotTheHiddenHold(GameTestHelper helper) {
        var husk = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.HUSK, new net.minecraft.core.BlockPos(1, 2, 1));
        helper.assertTrue((SenseKiScanPacket.actionFlags(husk) & SenseKiDataPacket.FLAG_STUNNED) == 0, "de entrada no está aturdido");
        StunState.apply(husk, 40);
        helper.assertTrue((SenseKiScanPacket.actionFlags(husk) & SenseKiDataPacket.FLAG_STUNNED) != 0, "aturdido");
        StunState.release(husk, false);
        StunState.hold(husk, 40, false);
        helper.assertTrue((SenseKiScanPacket.actionFlags(husk) & SenseKiDataPacket.FLAG_STUNNED) == 0, "el inmóvil oculto no cuenta");
        helper.succeed();
    }

    /** Los siete escalones de fuerza: cada corte cae donde dice, y sin PL conocido se lee como parejo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void strengthHasSevenSteps(GameTestHelper helper) {
        long mine = 1000L;
        long[] theirs = {100, 500, 1000, 3000, 6000, 20000, 60000};
        for (int step = 0; step < theirs.length; step++) {
            int got = SenseKiScanPacket.strengthOf(theirs[step], mine);
            helper.assertTrue(got == step, "PL " + theirs[step] + " frente a " + mine + ": esperaba " + step + ", salió " + got);
        }
        helper.assertTrue(SenseKiScanPacket.strengthOf(0, mine) == SenseKiDataPacket.STRENGTH_COMPARABLE, "sin PL, parejo");
        helper.succeed();
    }
}
