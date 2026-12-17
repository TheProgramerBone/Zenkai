package com.hmc.zenkai.registry.commands;

import com.hmc.zenkai.content.entity.namek.NamekSauropodEntity;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock;
import com.hmc.zenkai.content.entity.namek.NamekFrogEntity;
import com.hmc.zenkai.content.entity.namek.NamekFishEntity;
import com.hmc.zenkai.feature.namekfish.NamekFishing;
import com.hmc.zenkai.content.entity.namek.NamekFrogVariant;
import com.hmc.zenkai.content.entity.namek.NamekTadpoleEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /zenkai debug fauna <animal>}: saca el animal delante del jugador, en cualquier dimensión, con lo necesario para
 * probarlo. {@code sauropod}: dos adultos, una cría y arbustos de baya con fruto (van a comer en unos segundos).
 * {@code trex}: un T-Rex hambriento y, al lado, un saurópodo al que cazar. {@code frog}: excava una charca con nenúfares y deja tres ranas, huevos a punto de eclosionar y un renacuajo casi crecido.
 */
public final class FaunaDebugCommands {
    private FaunaDebugCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("fauna")
                .then(Commands.literal("sauropod").executes(FaunaDebugCommands::sauropod))
                .then(Commands.literal("trex").executes(FaunaDebugCommands::trex))
                .then(Commands.literal("frog").executes(FaunaDebugCommands::frog))
                .then(Commands.literal("fish").executes(FaunaDebugCommands::fish)
                        .then(Commands.literal("catch").executes(FaunaDebugCommands::fishCatch)));
    }

    private static int sauropod(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 side = new Vec3(-look.z, 0, look.x);
        Vec3 origin = player.position();

        var bush = ModBlocks.NAMEK_BERRY_BUSH.get().defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3);
        for (int i = -2; i <= 2; i++) {
            BlockPos pos = surface(level, origin.add(look.scale(6)).add(side.scale(i * 2.0)));
            if (level.getBlockState(pos).canBeReplaced() && bush.canSurvive(level, pos)) level.setBlockAndUpdate(pos, bush);
        }

        int out = 0;
        for (int i = 0; i < 3; i++) {
            BlockPos pos = surface(level, origin.add(look.scale(11)).add(side.scale((i - 1) * 3.5)));
            NamekSauropodEntity animal = ModEntities.NAMEK_SAUROPOD.get().spawn(level, pos, MobSpawnType.COMMAND);
            if (animal == null) continue;
            animal.setBaby(i == 1);
            animal.makeHungry(100 + i * 60);
            out++;
        }
        int spawned = out;
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.fauna.sauropod", spawned), false);
        return spawned;
    }

    private static int trex(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 side = new Vec3(-look.z, 0, look.x);
        Vec3 ahead = player.position().add(look.scale(16));
        var rex = ModEntities.TREX.get().spawn(level, surface(level, ahead), MobSpawnType.COMMAND);
        var prey = ModEntities.NAMEK_SAUROPOD.get().spawn(level, surface(level, ahead.add(side.scale(12))), MobSpawnType.COMMAND);
        // Hambriento ya: con espera, la presa se aleja huyendo antes de que la busque. Contigo en supervivencia va antes a por ti.
        if (rex != null) rex.makeHungry(0);
        if (prey != null) prey.setBaby(false);
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.fauna.trex"), false);
        return rex == null ? 0 : 1;
    }

    private static int frog(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        var facing = player.getDirection();
        var right = facing.getClockWise();
        BlockPos ground = player.blockPosition().below();

        // Charca de 7x5 y un bloque de hondo, hundida en el suelo delante del jugador.
        for (int f = 5; f < 10; f++) {
            for (int r = -3; r <= 3; r++) {
                BlockPos p = ground.relative(facing, f).relative(right, r);
                if (level.getBlockState(p.below()).isAir()) level.setBlockAndUpdate(p.below(), Blocks.DIRT.defaultBlockState());
                level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
                level.setBlockAndUpdate(p.above(), Blocks.AIR.defaultBlockState());
            }
        }
        for (int r : new int[]{-2, 0, 2}) {
            level.setBlockAndUpdate(ground.relative(facing, 6 + Math.abs(r) / 2).relative(right, r).above(), Blocks.LILY_PAD.defaultBlockState());
        }

        int out = 0;
        NamekFrogVariant[] skins = NamekFrogVariant.values();
        for (int i = 0; i < skins.length; i++) {
            BlockPos pos = ground.relative(facing, 4).relative(right, (i - 1) * 2).above();
            NamekFrogEntity frog = ModEntities.NAMEK_FROG.get().spawn(level, pos, MobSpawnType.COMMAND);
            if (frog == null) continue;
            frog.setVariant(skins[i]);
            frog.setPersistenceRequired();
            out++;
        }

        BlockPos eggs = ground.relative(facing, 8).relative(right, -1).above();
        var state = ModBlocks.NAMEK_FROGSPAWN.get().defaultBlockState()
                .setValue(NamekFrogspawnBlock.PARENT_A, NamekFrogVariant.LAGOON)
                .setValue(NamekFrogspawnBlock.PARENT_B, NamekFrogVariant.FIREFLY);
        // Sin onPlace: su tick programado (3-10 minutos) taparía el de 10 segundos.
        level.setBlock(eggs, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.getBlockTicks().clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(eggs));
        level.scheduleTick(eggs, state.getBlock(), 200);

        NamekTadpoleEntity tadpole = ModEntities.NAMEK_TADPOLE.get().spawn(level, ground.relative(facing, 7).relative(right, 2), MobSpawnType.COMMAND);
        if (tadpole != null) {
            tadpole.setVariant(NamekFrogVariant.FIREFLY);
            tadpole.setGrowth(NamekTadpoleEntity.TICKS_TO_FROG - 600);
        }

        player.getInventory().add(new ItemStack(ModBlocks.NAMEK_LAMP_MUSHROOM.get(), 16));
        player.getInventory().add(new ItemStack(Items.WATER_BUCKET));
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.fauna.frog"), false);
        return out;
    }

    private static int fish(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        var facing = player.getDirection();
        var right = facing.getClockWise();
        BlockPos ground = player.blockPosition().below();

        // Estanque de 17x15 y 6 de hondo, hundido en el suelo delante del jugador, con fondo por si hay hueco debajo.
        for (int f = 4; f < 19; f++) {
            for (int r = -8; r <= 8; r++) {
                BlockPos p = ground.relative(facing, f).relative(right, r);
                for (int d = 0; d < 6; d++) level.setBlockAndUpdate(p.below(d), Blocks.WATER.defaultBlockState());
                level.setBlockAndUpdate(p.below(6), Blocks.DIRT.defaultBlockState());
                for (int h = 1; h <= 3; h++) level.setBlockAndUpdate(p.above(h), Blocks.AIR.defaultBlockState());
            }
        }

        int out = 0;
        for (int i = 0; i < 4; i++) {
            NamekFishEntity fish = ModEntities.NAMEK_FISH.get().create(level);
            if (fish == null) continue;
            boolean swamp = i >= 2;
            fish.setUpFor(swamp);
            if (i == 3) fish.setAge(-24000);
            BlockPos pos = ground.relative(facing, 9 + 2 * i).relative(right, (i % 2 == 0 ? -3 : 3)).below(3);
            fish.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player.getYRot() + 90, 0);
            fish.setPersistenceRequired();
            if (level.addFreshEntity(fish)) out++;
        }

        player.getInventory().add(new ItemStack(Items.FISHING_ROD));
        player.getInventory().add(new ItemStack(ModBlocks.NAMEK_ALGAE.get(), 16));
        player.getInventory().add(new ItemStack(Items.WATER_BUCKET));
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.fauna.fish"), false);
        return out;
    }

    /** Fuerza lo que pasa cuando pica uno, sin esperar la tirada ni estar en Namek: sale de 9 bloques por delante. */
    private static int fishCatch(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Vec3 from = player.position().add(Vec3.directionFromRotation(0, player.getYRot()).scale(9));
        if (NamekFishing.launch(player.serverLevel(), player, from, false) == null) {
            c.getSource().sendFailure(Component.translatable("command.zenkai.fauna.fish_catch_failed"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.fauna.fish_catch"), false);
        return 1;
    }

    private static BlockPos surface(ServerLevel level, Vec3 at) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
    }
}
