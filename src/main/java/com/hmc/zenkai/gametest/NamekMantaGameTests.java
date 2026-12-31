package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.namek.NamekMantaEggBlock;
import com.hmc.zenkai.content.entity.namek.NamekMantaEntity;
import com.hmc.zenkai.content.entity.namek.NamekMantaVariant;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** La manta de Namek: vínculo, huevo, guardado y descanso en el lomo. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekMantaGameTests {
    private NamekMantaGameTests() {}

    private static NamekMantaEntity still(GameTestHelper helper, BlockPos pos) {
        NamekMantaEntity manta = helper.spawn(ModEntities.NAMEK_MANTA.get(), pos);
        manta.setNoAi(true);
        return manta;
    }

    /** La experiencia de la manta aparece junto a quien la mata, no donde cae; guerrero y Nail pagan la suya. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mantaExperienceReachesTheKiller(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var level = helper.getLevel();
        NamekMantaEntity manta = still(helper, new BlockPos(2, 2, 2));
        var at = helper.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(2, 140, 2)));
        manta.moveTo(at.x, at.y, at.z, 0f, 0f);
        sp.moveTo(at.x + 20, at.y, at.z, 0f, 0f);
        manta.hurt(level.damageSources().playerAttack(sp), 100000f);
        var near = level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, sp.getBoundingBox().inflate(3));
        helper.assertTrue(near.stream().mapToInt(net.minecraft.world.entity.ExperienceOrb::getValue).sum() == 5,
                "Los 5 de experiencia no llegaron a quien mató la manta: " + near);
        near.forEach(net.minecraft.world.entity.Entity::discard);
        manta.discard();
        var warrior = ModEntities.NAMEKIAN_WARRIOR.get().create(level);
        var nail = ModEntities.NAIL.get().create(level);
        helper.assertTrue(warrior.getExperienceReward(level, sp) == 5 && nail.getExperienceReward(level, sp) == 10,
                "El guerrero da 5 y Nail 10");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mantaBondsAfterTheLastVisit(GameTestHelper helper) {
        NamekMantaEntity manta = still(helper, new BlockPos(2, 2, 2));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        for (int i = 1; i < NamekMantaEntity.BOND_NEEDED; i++) manta.bondVisit(sp);
        helper.assertTrue(manta.getOwnerUUID() == null, "Se domó antes de tiempo");
        manta.bondVisit(sp);
        helper.assertTrue(manta.isOwnedBy(sp) && manta.restTicks() > 0, "La última visita no la domó");
        manta.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mantaEggKeepsTheSkinAndHatchesABaby(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.below(), Blocks.STONE);
        var state = ModBlocks.NAMEK_MANTA_EGG.get().defaultBlockState().setValue(NamekMantaEggBlock.VARIANT, NamekMantaVariant.ABYSS);
        helper.setBlock(pos, state);
        ModBlocks.NAMEK_MANTA_EGG.get().hatch(state, helper.getLevel(), helper.absolutePos(pos));
        var babies = helper.getEntities(ModEntities.NAMEK_MANTA.get());
        helper.assertTrue(babies.size() == 1, "No salió una cría: " + babies.size());
        NamekMantaEntity baby = babies.getFirst();
        helper.assertTrue(baby.isBaby() && baby.getVariant() == NamekMantaVariant.ABYSS, "La cría no heredó la piel");
        baby.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mantaKeepsOwnerAndSaddlebags(GameTestHelper helper) {
        NamekMantaEntity manta = still(helper, new BlockPos(2, 2, 2));
        manta.setOwner(java.util.UUID.randomUUID());
        CompoundTag tag = new CompoundTag();
        manta.addAdditionalSaveData(tag);
        tag.putBoolean("Bags", true);
        manta.readAdditionalSaveData(tag);
        manta.bags().setItem(5, new ItemStack(ModItems.NAMEK_MANTA_SCALE.get(), 3));
        CompoundTag saved = new CompoundTag();
        manta.addAdditionalSaveData(saved);
        NamekMantaEntity copy = still(helper, new BlockPos(5, 2, 5));
        copy.readAdditionalSaveData(saved);
        helper.assertTrue(copy.hasBags() && copy.bags().getItem(5).getCount() == 3, "Las alforjas no se guardan");
        helper.assertTrue(manta.getOwnerUUID().equals(copy.getOwnerUUID()), "El dueño no se guarda");
        manta.discard();
        copy.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mantaRestHealsOnItsBack(GameTestHelper helper) {
        NamekMantaEntity manta = still(helper, new BlockPos(2, 2, 2));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.addBody(-att.getBodyMax() / 2);
        att.addEnergy(-att.getEnergyMax());
        int body = att.getBody(), ki = att.getEnergy();
        manta.restore(sp);
        helper.assertTrue(att.getBody() > body && att.getEnergy() > ki, "No recupera en el lomo");
        manta.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void brushingGivesScalesOnceInAWhile(GameTestHelper helper) {
        NamekMantaEntity manta = still(helper, new BlockPos(2, 2, 2));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.BRUSH));
        manta.brush(sp, net.minecraft.world.InteractionHand.MAIN_HAND);
        manta.brush(sp, net.minecraft.world.InteractionHand.MAIN_HAND);
        var drops = helper.getEntities(net.minecraft.world.entity.EntityType.ITEM);
        int scales = drops.stream().filter(e -> e.getItem().is(ModItems.NAMEK_MANTA_SCALE.get())).mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertTrue(scales >= 1 && scales <= 2, "El cepillado no da de 1 a 2 escamas una sola vez: " + scales);
        drops.forEach(net.minecraft.world.entity.Entity::discard);
        manta.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mantaCarriesOneMobAndThePilot(GameTestHelper helper) {
        NamekMantaEntity manta = still(helper, new BlockPos(2, 2, 2));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        manta.setOwner(sp.getUUID());
        var cow = helper.spawn(net.minecraft.world.entity.EntityType.COW, new BlockPos(1, 2, 1));
        var pig = helper.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(3, 2, 3));
        manta.boardMob(cow);
        manta.boardMob(pig);
        helper.assertTrue(cow.getVehicle() == manta && pig.getVehicle() == null, "No sube exactamente un mob");
        helper.assertTrue(sp.startRiding(manta, true) && manta.getControllingPassenger() == sp, "El dueño no puede pilotar");
        sp.stopRiding();
        cow.discard();
        pig.discard();
        manta.discard();
        helper.succeed();
    }
}
