package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.KintounEntity;
import com.hmc.zenkai.content.entity.misc.ShadowKintounEntity;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** La nube Kinton no carga a un malvado y, si insiste, se vuelve la Shadow; y al revés con un bondadoso. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KintounGameTests {
    private KintounGameTests() {}

    /**
     * Suelo bajo la nube. La plantilla «empty» no tiene nada, y una nube sin piloto «baja sola hasta posarse»
     * (AbstractKintounEntity.tickUnpiloted): la recién convertida caía fuera de la zona de la prueba durante los
     * ticks de espera y assertEntityPresent no la encontraba, aunque en el juego la conversión funciona.
     */
    private static void floor(GameTestHelper h) {
        for (int x = 1; x <= 3; x++)
            for (int z = 1; z <= 3; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void evilRiderDarkensTheCloud(GameTestHelper h) {
        floor(h);
        KintounEntity cloud = h.spawn(ModEntities.KINTOUN.get(), new BlockPos(2, 1, 2));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        PlayerStatsAttachment.get(sp).setAlignment(-100);
        GameTestSequence seq = h.startSequence();
        for (int i = 0; i < KintounEntity.CONVERT_ATTEMPTS; i++) {
            seq = seq.thenExecute(() -> {
                cloud.mobInteract(sp, InteractionHand.MAIN_HAND);
                h.assertTrue(!sp.isPassenger(), "Un malvado no se sube");
            }).thenIdle(12);
        }
        seq.thenExecute(() -> {
            h.assertTrue(cloud.isRemoved(), "La Kinton desaparece");
            h.assertEntityPresent(ModEntities.SHADOW_KINTOUN.get());
        }).thenSucceed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void goodRiderPurifiesTheShadowCloud(GameTestHelper h) {
        floor(h);
        ShadowKintounEntity cloud = h.spawn(ModEntities.SHADOW_KINTOUN.get(), new BlockPos(2, 1, 2));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        PlayerStatsAttachment.get(sp).setAlignment(100);
        GameTestSequence seq = h.startSequence();
        for (int i = 0; i < ShadowKintounEntity.CONVERT_ATTEMPTS; i++) {
            seq = seq.thenExecute(() -> {
                cloud.mobInteract(sp, InteractionHand.MAIN_HAND);
                h.assertTrue(!sp.isPassenger(), "Un bondadoso no se sube a la oscura");
            }).thenIdle(12);
        }
        seq.thenExecute(() -> {
            h.assertTrue(cloud.isRemoved(), "La oscura desaparece");
            h.assertEntityPresent(ModEntities.KINTOUN.get());
        }).thenSucceed();
    }
}
