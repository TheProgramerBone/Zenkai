package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.entity.misc.IsaacEntity;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.content.entity.misc.ShadowKintounEntity;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity;
import com.hmc.zenkai.content.entity.misc.KintounEntity;
import com.hmc.zenkai.content.entity.otherworld.OgreEntity;
import com.hmc.zenkai.content.entity.otherworld.YemmaEntity;
import com.hmc.zenkai.content.entity.overworld.SaibamanEntity;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity;
import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = Zenkai.MOD_ID)
public class ModEvents {

    @SubscribeEvent
    public static void onEntityAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(ModEntities.NAMEKIAN_WARRIOR.get(), NamekianWarriorEntity.createAttributes().build());
        event.put(ModEntities.NAMEKIAN.get(), NamekianEntity.createAttributes().build());
        event.put(ModEntities.SHENLONG.get(), ShenLongEntity.createAttributes().build());
        event.put(ModEntities.SPACE_POD.get(), SpacePodEntity.createAttributes().build());
        event.put(ModEntities.TRAINING_DRONE.get(),
                com.hmc.zenkai.content.entity.misc.TrainingDroneEntity.createAttributes().build());
        event.put(ModEntities.TRAINING_DUMMY.get(),
                com.hmc.zenkai.content.entity.misc.TrainingDummyEntity.createAttributes().build());
        event.put(ModEntities.KINTOUN.get(), KintounEntity.createAttributes().build());
        event.put(ModEntities.SAIBAMAN.get(), SaibamanEntity.createAttributes().build());
        // La talla de cada uno va en Attributes.SCALE: los modelos miden lo mismo.
        event.put(ModEntities.ZARBON.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(1.02).build());
        event.put(ModEntities.DODORIA.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(1.05).build());
        event.put(ModEntities.CUI.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(0.98).build());
        event.put(ModEntities.FRIEZA_SOLDIER.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(1.02).build());
        event.put(ModEntities.FRIEZA_SCOUT.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(0.92).build());
        event.put(ModEntities.GULDO.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(0.78).build());
        event.put(ModEntities.RECOOME.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(1.22).build());
        event.put(ModEntities.BURTER.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(1.28).build());
        event.put(ModEntities.JEICE.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(0.97).build());
        event.put(ModEntities.GINYU.get(), com.hmc.zenkai.content.entity.namek.FriezaForceEntity.createAttributes(1.12).build());
        event.put(ModEntities.NAIL.get(), com.hmc.zenkai.content.entity.namek.NailEntity.createAttributes().build());
        event.put(ModEntities.NAMEK_NAUTILUS.get(), com.hmc.zenkai.content.entity.namek.NamekNautilusEntity.createAttributes().build());
        event.put(ModEntities.NAMEK_JELLYFISH.get(), com.hmc.zenkai.content.entity.namek.NamekJellyfishEntity.createAttributes().build());
        event.put(ModEntities.NAMEK_CRAB.get(), com.hmc.zenkai.content.entity.namek.NamekCrabEntity.createAttributes().build());
        event.put(ModEntities.NAMEK_CRAB_MOTHER.get(), com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity.createAttributes().build());
        event.put(ModEntities.NAMEK_SAUROPOD.get(), com.hmc.zenkai.content.entity.namek.NamekSauropodEntity.createAttributes().build());
        event.put(ModEntities.TREX.get(), com.hmc.zenkai.content.entity.TRexEntity.createAttributes().build());
        event.put(ModEntities.NAMEK_FROG.get(), com.hmc.zenkai.content.entity.namek.NamekFrogEntity.createAttributes().build());
        event.put(ModEntities.NAMEK_TADPOLE.get(), net.minecraft.world.entity.animal.AbstractFish.createAttributes().build());
        event.put(ModEntities.NAMEK_FISH.get(), com.hmc.zenkai.content.entity.namek.NamekFishEntity.createAttributes().build());
        event.put(ModEntities.NAMEK_MANTA.get(), com.hmc.zenkai.content.entity.namek.NamekMantaEntity.createAttributes().build());
        event.put(ModEntities.SHADOW_KINTOUN.get(),KintounEntity.createAttributes().build());
        event.put(ModEntities.ISAAC.get(), IsaacEntity.createAttributes().build());
        event.put(ModEntities.YEMMA.get(), YemmaEntity.createAttributes().build());
        event.put(ModEntities.GURU.get(), com.hmc.zenkai.content.entity.namek.GuruEntity.createAttributes().build());
        event.put(ModEntities.URANAI_BABA.get(),
                com.hmc.zenkai.content.entity.otherworld.UranaiBabaEntity.createAttributes().build());
        event.put(ModEntities.KAMI.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.KAIO.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.KORIN.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.TORIBOT.get(), com.hmc.zenkai.content.entity.master.ToriBotEntity.createAttributes().build());
        event.put(ModEntities.BILLS.get(), com.hmc.zenkai.content.entity.ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.WHIS.get(), com.hmc.zenkai.content.entity.ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.POPO.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.ROSHI.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.GOKU.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.VEGETA.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.FREEZER.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.CELL.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.BABIDI.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.PICCOLO.get(), ZenkaiMasterEntity.createAttributes().build());
        event.put(ModEntities.SHADOW_CLONE.get(), ShadowCloneEntity.createAttributes().build());
        event.put(ModEntities.BILLS_SPARRING.get(), ShadowCloneEntity.createAttributes().build());
        event.put(ModEntities.WHIS_SPARRING.get(), ShadowCloneEntity.createAttributes().build());
        event.put(ModEntities.RED_OGRE.get(), OgreEntity.createAttributes().build());
        event.put(ModEntities.BLUE_OGRE.get(), OgreEntity.createAttributes().build());
        event.put(ModEntities.ANGEL.get(), com.hmc.zenkai.content.entity.otherworld.AngelEntity.createAttributes().build());
    }

    /** La concha enterrada usa la block entity arqueológica de vainilla, que solo admite sus dos bloques. */
    @SubscribeEvent
    public static void onAddBlockEntityBlocks(net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent event) {
        event.modify(net.minecraft.world.level.block.entity.BlockEntityType.BRUSHABLE_BLOCK, ModBlocks.NAMEK_BURIED_SHELL.get());
    }

    /**
     * Reglas de spawn natural de los ogros (las primeras del mod): sobre suelo firme, nunca en el
     * aire ni dentro de un líquido. Sin esto, un tipo sin registrar spawnea sin restricción de
     * posición. Mob::checkMobSpawnRules y no la de Monster: el HFIL no es oscuro y la de Monster
     * exige dificultad no pacífica; el ogro es MONSTER solo para que el spawner lo reponga cada tick.
     */
    private static <T extends net.minecraft.world.entity.Entity> void openInFloodedCave(
            net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent event, net.minecraft.world.entity.EntityType<T> type) {
        event.register(type, (t, level, reason, pos, random) ->
                        level.getBiome(pos).is(com.hmc.zenkai.registry.ModBiomes.NAMEK_FLOODED_CAVE)
                                && level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER),
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.OR);
    }

    /** Los carteles de ajisa y ciénaga usan el bloque-entidad de cartel de vainilla. */
    @SubscribeEvent
    public static void onSignBlocks(net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent event) {
        event.modify(net.minecraft.world.level.block.entity.BlockEntityType.SIGN, ModBlocks.AJISA_SIGN.get(), ModBlocks.AJISA_WALL_SIGN.get(),
                ModBlocks.MIRE_SIGN.get(), ModBlocks.MIRE_WALL_SIGN.get());
        event.modify(net.minecraft.world.level.block.entity.BlockEntityType.HANGING_SIGN, ModBlocks.AJISA_HANGING_SIGN.get(),
                ModBlocks.AJISA_WALL_HANGING_SIGN.get(), ModBlocks.MIRE_HANGING_SIGN.get(), ModBlocks.MIRE_WALL_HANGING_SIGN.get());
    }

    @SubscribeEvent
    public static void onRegisterSpawnPlacements(net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent event) {
        for (var type : java.util.List.of(ModEntities.RED_OGRE.get(), ModEntities.BLUE_OGRE.get())) {
            event.register(type, net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    net.minecraft.world.entity.Mob::checkMobSpawnRules,
                    net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        }
        // Cuevas de Namek: aparecen en el aire (colgado o flotando); que sea bajo tierra lo mira cada regla.
        event.register(ModEntities.NAMEK_NAUTILUS.get(), net.minecraft.world.entity.SpawnPlacementTypes.NO_RESTRICTIONS,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                com.hmc.zenkai.content.entity.namek.NamekNautilusEntity::checkSpawnRules,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(ModEntities.NAMEK_JELLYFISH.get(), net.minecraft.world.entity.SpawnPlacementTypes.NO_RESTRICTIONS,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                com.hmc.zenkai.content.entity.namek.NamekJellyfishEntity::checkSpawnRules,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(ModEntities.NAMEK_SAUROPOD.get(), net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                com.hmc.zenkai.content.entity.namek.NamekSauropodEntity::checkSpawnRules,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(ModEntities.NAMEK_MANTA.get(), net.minecraft.world.entity.SpawnPlacementTypes.NO_RESTRICTIONS,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                com.hmc.zenkai.content.entity.namek.NamekMantaEntity::checkSpawnRules,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        // Namekiano suelto: solo al generar el chunk. Sin esto, el spawn periódico de criaturas iría llenando la llanura de
        // aldeanos persistentes.
        event.register(ModEntities.NAMEKIAN.get(), net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, level, reason, pos, random) -> reason == net.minecraft.world.entity.MobSpawnType.CHUNK_GENERATION
                        && net.minecraft.world.entity.Mob.checkMobSpawnRules(type, level, reason, pos, random),
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(ModEntities.TREX.get(), net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                com.hmc.zenkai.content.entity.TRexEntity::checkSpawnRules,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        event.register(ModEntities.NAMEK_FROG.get(), net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                com.hmc.zenkai.content.entity.namek.NamekFrogEntity::checkSpawnRules,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        // Las reglas de vainilla piden arcilla (ajolote), roca bajo Y 30 (calamar) o la franja del mar (pez tropical): en la
        // cueva inundada de Namek basta con que haya agua.
        for (var type : java.util.List.of(net.minecraft.world.entity.EntityType.TROPICAL_FISH,
                net.minecraft.world.entity.EntityType.GLOW_SQUID, net.minecraft.world.entity.EntityType.AXOLOTL)) {
            openInFloodedCave(event, type);
        }
        event.register(ModEntities.NAMEK_FISH.get(), net.minecraft.world.entity.SpawnPlacementTypes.IN_WATER,
                net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR,
                com.hmc.zenkai.content.entity.namek.NamekFishEntity::checkSpawnRules,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
        // Saibaman salvaje (páramo rocoso): como un monstruo corriente, de noche o a oscuras y nunca en pacífico. No usa
        // checkMonsterSpawnRules porque exige una subclase de Monster.
        event.register(ModEntities.SAIBAMAN.get(), net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, level, reason, pos, random) -> level.getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL
                        && net.minecraft.world.entity.monster.Monster.isDarkEnoughToSpawn(level, pos, random)
                        && net.minecraft.world.entity.Mob.checkMobSpawnRules(type, level, reason, pos, random),
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }


    @SubscribeEvent
    public static void onAttackEntity(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
        Player player = event.getEntity();
        Entity target = event.getTarget();
        if (player.level().isClientSide) return;

        if (target.getType() == EntityType.INTERACTION && target.getTags().contains("dragon_barrier")) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable("messages.zenkai.blocked_by_shenlong"), true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getLevel().isClientSide) return;

        Entity target = event.getTarget();

        if (target.getType() == EntityType.INTERACTION && target.getTags().contains("dragon_barrier")) {
            event.setCanceled(true);
            event.getEntity().displayClientMessage(Component.translatable("messages.zenkai.blocked_by_shenlong"), true);
        }
    }
}