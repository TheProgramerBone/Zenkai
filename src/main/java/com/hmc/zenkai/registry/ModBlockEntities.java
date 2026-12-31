package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.AllDragonBalls.AllDragonBallsEntity;
import com.hmc.zenkai.content.blockentity.EnergyGeneratorBlockEntity;
import com.hmc.zenkai.content.blockentity.NpcMarkerBlockEntity;
import com.hmc.zenkai.content.blockentity.PieceConnectorBlockEntity;
import com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;
import java.util.function.Supplier;

public class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Zenkai.MOD_ID);

    public static final Supplier<BlockEntityType<AllDragonBallsEntity>> ALL_DRAGON_BALLS_ENTITY = BLOCK_ENTITIES.register(
            "all_dragon_balls",
            () -> new BlockEntityType<>(
                    AllDragonBallsEntity::new,
                    Set.of(ModBlocks.ALL_DRAGON_BALLS.get(), ModBlocks.NAMEK_ALL_DRAGON_BALLS.get()),
                    null));

    public static final Supplier<BlockEntityType<NpcMarkerBlockEntity>> NPC_MARKER =
            BLOCK_ENTITIES.register("npc_marker", () -> BlockEntityType.Builder
                    .of(NpcMarkerBlockEntity::new, ModBlocks.NPC_MARKER.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.SaibamanNestBlockEntity>> SAIBAMAN_NEST =
            BLOCK_ENTITIES.register("saibaman_nest", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.SaibamanNestBlockEntity::new, ModBlocks.SAIBAMAN_NEST.get())
                    .build(null));

    public static final Supplier<BlockEntityType<PieceConnectorBlockEntity>> PIECE_CONNECTOR =
            BLOCK_ENTITIES.register("piece_connector", () -> BlockEntityType.Builder
                    .of(PieceConnectorBlockEntity::new, ModBlocks.PIECE_CONNECTOR.get())
                    .build(null));

    public static final Supplier<BlockEntityType<UpgradeBenchBlockEntity>> UPGRADE_BENCH =
            BLOCK_ENTITIES.register("upgrade_bench", () -> BlockEntityType.Builder
                    .of(UpgradeBenchBlockEntity::new, ModBlocks.UPGRADE_BENCH.get())
                    .build(null));

    public static final Supplier<BlockEntityType<EnergyGeneratorBlockEntity>> ENERGY_GENERATOR =
            BLOCK_ENTITIES.register("energy_generator", () -> BlockEntityType.Builder
                    .of(EnergyGeneratorBlockEntity::new, ModBlocks.ENERGY_GENERATOR.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.ArmorFabricatorBlockEntity>> ARMOR_FABRICATOR =
            BLOCK_ENTITIES.register("armor_fabricator", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.ArmorFabricatorBlockEntity::new, ModBlocks.ARMOR_FABRICATOR.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.CrusherBlockEntity>> CRUSHER =
            BLOCK_ENTITIES.register("crusher", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.CrusherBlockEntity::new, ModBlocks.CRUSHER.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity>> IMBUING_STATION =
            BLOCK_ENTITIES.register("imbuing_station", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity::new, ModBlocks.IMBUING_STATION.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.KiInfuserBlockEntity>> KI_INFUSER =
            BLOCK_ENTITIES.register("ki_infuser", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.KiInfuserBlockEntity::new, ModBlocks.KI_INFUSER.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.KiCondenserBlockEntity>> KI_CONDENSER =
            BLOCK_ENTITIES.register("ki_condenser", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.KiCondenserBlockEntity::new, ModBlocks.KI_CONDENSER.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity>> KI_REFINER =
            BLOCK_ENTITIES.register("ki_refiner", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity::new, ModBlocks.KI_REFINER.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity>> BARRIER_GENERATOR =
            BLOCK_ENTITIES.register("barrier_generator", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity::new, ModBlocks.BARRIER_GENERATOR.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.KiTurretBlockEntity>> KI_TURRET =
            BLOCK_ENTITIES.register("ki_turret", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity::new, ModBlocks.KI_TURRET.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity>> TRANSMISSION_BEACON =
            BLOCK_ENTITIES.register("transmission_beacon", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity::new, ModBlocks.TRANSMISSION_BEACON.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity>> RECOVERY_TANK =
            BLOCK_ENTITIES.register("recovery_tank", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity::new, ModBlocks.RECOVERY_TANK.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity>> KI_CONTAINMENT_CHAMBER =
            BLOCK_ENTITIES.register("ki_containment_chamber", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity::new,
                            ModBlocks.KI_CONTAINMENT_CHAMBER.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.RefillChestBlockEntity>> REFILL_CHEST =
            BLOCK_ENTITIES.register("refill_chest", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.RefillChestBlockEntity::new, ModBlocks.REFILL_CHEST.get())
                    .build(null));

    /** Motor de Ki (compat Create). El factory solo se invoca al colocar el bloque real, que solo existe con Create. */
    public static final Supplier<BlockEntityType<net.minecraft.world.level.block.entity.BlockEntity>> KI_MOTOR =
            BLOCK_ENTITIES.register("ki_motor", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.compat.create.KiMotorFactory::blockEntity, ModBlocks.KI_MOTOR.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.EnergyTransportBlockEntity>> ENERGY_TRANSPORT =
            BLOCK_ENTITIES.register("energy_transport", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.EnergyTransportBlockEntity::new,
                            ModBlocks.ENERGY_CABLE.get(), ModBlocks.ENERGY_TANK.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.CreativeEnergyTankBlockEntity>> CREATIVE_ENERGY_TANK =
            BLOCK_ENTITIES.register("creative_energy_tank", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.CreativeEnergyTankBlockEntity::new,
                            ModBlocks.CREATIVE_ENERGY_TANK.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.FluidTransportBlockEntity>> FLUID_TRANSPORT =
            BLOCK_ENTITIES.register("fluid_transport", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.FluidTransportBlockEntity::new,
                            ModBlocks.FLUID_PIPE.get(), ModBlocks.FLUID_TANK.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.ItemTransportBlockEntity>> ITEM_TRANSPORT =
            BLOCK_ENTITIES.register("item_transport", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.ItemTransportBlockEntity::new, ModBlocks.ITEM_PIPE.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity>> GRAVITY_CHAMBER =
            BLOCK_ENTITIES.register("gravity_chamber", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity::new,
                            ModBlocks.GRAVITY_CHAMBER.get())
                    .build(null));

    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.GravityChamberPortBlockEntity>> GRAVITY_CHAMBER_PORT =
            BLOCK_ENTITIES.register("gravity_chamber_port", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.GravityChamberPortBlockEntity::new,
                            ModBlocks.GRAVITY_CHAMBER_PORT.get())
                    .build(null));

    /** Cápsula Hoi-Poi colocada (Fase 6): guarda el stack y el modo (contorno / armada / llena). */
    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.CapsuleBlockEntity>> CAPSULE =
            BLOCK_ENTITIES.register("capsule", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.CapsuleBlockEntity::new, ModBlocks.CAPSULE.get())
                    .build(null));

    /** Cápsula de la nave comunitaria: solo sostiene su holograma en el cliente. */
    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.ShipCapsuleBlockEntity>> SHIP_CAPSULE =
            BLOCK_ENTITIES.register("ship_capsule", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.ShipCapsuleBlockEntity::new, ModBlocks.SHIP_CAPSULE.get())
                    .build(null));

    /** Lámina imitadora: guarda el bloque copiado. */
    public static final Supplier<BlockEntityType<com.hmc.zenkai.content.blockentity.CopycatSheetBlockEntity>> COPYCAT_SHEET =
            BLOCK_ENTITIES.register("copycat_sheet", () -> BlockEntityType.Builder
                    .of(com.hmc.zenkai.content.blockentity.CopycatSheetBlockEntity::new, ModBlocks.COPYCAT_SHEET.get())
                    .build(null));

    public static void register(IEventBus eventBus) {
        BLOCK_ENTITIES.register(eventBus);
    }
}
