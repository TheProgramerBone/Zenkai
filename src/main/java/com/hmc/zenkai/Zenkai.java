package com.hmc.zenkai;


import com.hmc.zenkai.feature.armor.ArmorSets;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.client.render_and_model_entities.entity.PlayerLookRenderer;
import com.hmc.zenkai.client.gui.screens.ClientConfigScreen;
import com.hmc.zenkai.compat.ponder.PonderCompat;
import com.hmc.zenkai.client.gui.screens.EnergyGeneratorScreen;
import com.hmc.zenkai.client.gui.screens.UpgradeBenchScreen;
import com.hmc.zenkai.client.render_and_model_entities.blockentity.UpgradeBenchRenderer;
import com.hmc.zenkai.client.sound.UpgradeBenchSounds;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity;
import com.hmc.zenkai.event.*;
import com.hmc.zenkai.client.ClientZenkaiPalTick;
import com.hmc.zenkai.client.fluid.HealingWaterFluidClientExtensions;
import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.client.gui.screens.wishes.StackWishScreen;
import com.hmc.zenkai.client.input.KeyBindings;
import com.hmc.zenkai.client.particle.AuraDustParticle;
import com.hmc.zenkai.client.particle.AuraRockParticle;
import com.hmc.zenkai.client.particle.KiArcParticle;
import com.hmc.zenkai.client.particle.KiImpactParticle;
import com.hmc.zenkai.client.particle.KiSparkParticle;
import com.hmc.zenkai.client.render_and_model_entities.entity.KiVfxProjectileRenderer;
import com.hmc.zenkai.client.render_and_model_entities.blockentity.AllDragonBallsRenderer;
import com.hmc.zenkai.client.render_and_model_entities.entity.*;
import com.hmc.zenkai.feature.advancement.ZenkaiTriggers;
import com.hmc.zenkai.feature.sense.ScouterStacks;
import com.hmc.zenkai.registry.*;
import com.hmc.zenkai.config.CommonConfig;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.network.ModNetworking;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.mojang.logging.LogUtils;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.TippableArrowRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(Zenkai.MOD_ID)
public class Zenkai {

    public static final String MOD_ID = "zenkai";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Zenkai(IEventBus modEventBus, ModContainer modContainer) {

        // Antes que nada: ver PonderCompat.warmUpInDev (arranque de desarrollo).
        PonderCompat.warmUpInDev();

        // Gamerules
        ModGameRules.init();

        // Registros en el mod bus
        modEventBus.addListener(this::commonSetup);
        // Escaleras/losas de lana, terracota y concreto: en la pestaña vanilla, no en la de Zenkai.
        modEventBus.addListener(com.hmc.zenkai.registry.VanillaColoredVariants::addToVanillaTab);
        modEventBus.addListener(ModNetworking::register);
        modEventBus.addListener(Zenkai::registerCapabilities);
        // NO añadir aquí un modEventBus.addListener(ClientModEvents::onKeyMappingRegister) (ni
        // ninguna otra referencia manual a ClientModEvents): esa clase ya se registra sola vía
        // @EventBusSubscriber(value = Dist.CLIENT), que SÍ es dist-aware y no la toca en un
        // dedicated server. Una referencia manual como esa es incondicional en cada dist:
        // tomarla obliga a cargar la clase entera, y cargarla verifica también onClientSetup(),
        // que registra EntityRenderers de cliente — el RuntimeDistCleaner de NeoForge aborta ahí
        // mismo con BootstrapMethodError en DEDICATED_SERVER. Esto (junto con un lambda inline
        // equivalente que había en ModNetworking, ver su historial) dejaba el mod incapaz de
        // arrancar en NINGÚN server sin cliente — nadie lo había notado porque nadie había
        // arrancado nunca uno hasta el gametest de esta sesión.

        // Contenido
        ModCreativeModeTabs.register(modEventBus);
        ModWoodTypes.init();
        ModStructures.register(modEventBus);
        com.hmc.zenkai.registry.ModArmorMaterials.register(modEventBus);
        ModItems.register(modEventBus);
        ModFluids.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        com.hmc.zenkai.registry.ModPoiTypes.register(modEventBus);
        ModSounds.register(modEventBus);
        ModEntities.register(modEventBus);
        ModEffects.register(modEventBus);
        com.hmc.zenkai.registry.ModPotions.register(modEventBus);
        ZenkaiDataAttachments.REGISTER.register(modEventBus);
        ModFeatures.register(modEventBus);
        com.hmc.zenkai.registry.ModWorldgenTypes.register(modEventBus);
        ModPlacementModifierTypes.register(modEventBus);
        com.hmc.zenkai.worldgen.ModTreePlacers.register(modEventBus);
        ModMenuTypes.MENUS.register(modEventBus);
        ModDataComponents.register(modEventBus);
        com.hmc.zenkai.registry.ModRecipes.register(modEventBus);
        com.hmc.zenkai.feature.armor.PatternLootModifier.register(modEventBus);
        ModParticles.register(modEventBus);
        ZenkaiTriggers.register(modEventBus);
        ModStructureProcessors.register(modEventBus);

        // Configs
        modContainer.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        modContainer.registerConfig(ModConfig.Type.COMMON, CommonConfig.SPEC);
        modEventBus.addListener(ServerConfig::onConfigLoad);
        modEventBus.addListener(CommonConfig::onConfigLoad);

        // Registros en el forge bus (eventos del juego)
        IEventBus forgeBus = NeoForge.EVENT_BUS;
        forgeBus.register(PlayerLifeCycle.class);
        forgeBus.register(CombatZenkaiHooks.class);
        forgeBus.register(com.hmc.zenkai.feature.race.NamekFusion.class);
        forgeBus.register(ZenkaiTickHandlers.class);
        forgeBus.register(ModCommands.class);

        // Cliente. Ninguna de las dos tiene @EventBusSubscriber(Dist.CLIENT) — a diferencia de
        // ClientModEvents, dependen de este forgeBus.register(Class) manual, así que hay que
        // gatearlo a mano: EventBus.register(Class) escanea con reflexión cada una de las
        // funciones de la clase para encontrar los @SubscribeEvent, y esa reflexión resuelve
        // también los parámetros de funciones que reciben eventos solo-cliente (ver historial de este
        // constructor) — sin el guard, un dedicated server abortaba aquí mismo.
        if (FMLEnvironment.dist == Dist.CLIENT) {
            forgeBus.register(ClientZenkaiHooks.class);
            forgeBus.register(ClientZenkaiPalTick.class);
        }
    }

    // ── Setup común (servidor + cliente) ─────────────────────────────────────
    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            // Las barcas del mod también salen de un dispensador, como las de vainilla.
            for (var boat : java.util.List.of(ModItems.AJISA_BOAT, ModItems.AJISA_CHEST_BOAT, ModItems.MIRE_BOAT, ModItems.MIRE_CHEST_BOAT)) {
                boolean chest = boat == ModItems.AJISA_CHEST_BOAT || boat == ModItems.MIRE_CHEST_BOAT;
                var type = boat == ModItems.AJISA_BOAT || boat == ModItems.AJISA_CHEST_BOAT ? ModBoatTypes.AJISA : ModBoatTypes.MIRE;
                net.minecraft.world.level.block.DispenserBlock.registerBehavior(boat.get(),
                        new net.minecraft.core.dispenser.BoatDispenseItemBehavior(type.getValue(), chest));
            }
            FireBlock fire = (FireBlock) Blocks.FIRE;
            fire.setFlammable(ModBlocks.AJISA_LOG.get(), 5, 5);
            fire.setFlammable(ModBlocks.AJISA_WOOD.get(), 5, 5);
            fire.setFlammable(ModBlocks.STRIPPED_AJISA_LOG.get(), 5, 5);
            fire.setFlammable(ModBlocks.STRIPPED_AJISA_WOOD.get(), 5, 5);
            fire.setFlammable(ModBlocks.AJISA_PLANKS.get(), 5, 20);
            fire.setFlammable(ModBlocks.AJISA_ROOT.get(), 5, 20);
            fire.setFlammable(ModBlocks.AJISA_ROOTWOOD.get(), 5, 5);
            fire.setFlammable(ModBlocks.AJISA_SLAB.get(), 5, 20);
            fire.setFlammable(ModBlocks.AJISA_STAIRS.get(), 5, 20);
            fire.setFlammable(ModBlocks.AJISA_FENCE.get(), 5, 20);
            fire.setFlammable(ModBlocks.AJISA_FENCE_GATE.get(), 5, 20);
            fire.setFlammable(ModBlocks.AJISA_LEAVES.get(), 30, 60);
            fire.setFlammable(ModBlocks.MIRE_LOG.get(), 5, 5);
            fire.setFlammable(ModBlocks.MIRE_WOOD.get(), 5, 5);
            fire.setFlammable(ModBlocks.STRIPPED_MIRE_LOG.get(), 5, 5);
            fire.setFlammable(ModBlocks.STRIPPED_MIRE_WOOD.get(), 5, 5);
            fire.setFlammable(ModBlocks.MIRE_PLANKS.get(), 5, 20);
            fire.setFlammable(ModBlocks.MIRE_SLAB.get(), 5, 20);
            fire.setFlammable(ModBlocks.MIRE_STAIRS.get(), 5, 20);
            fire.setFlammable(ModBlocks.MIRE_FENCE.get(), 5, 20);
            fire.setFlammable(ModBlocks.MIRE_FENCE_GATE.get(), 5, 20);
            fire.setFlammable(ModBlocks.MIRE_LEAVES.get(), 30, 60);
            // Escaleras y losas de lana: mismos valores que la lana vanilla.
            for (var v : com.hmc.zenkai.registry.VanillaColoredVariants.wool()) {
                fire.setFlammable(v.stairs().get(), 30, 60);
                fire.setFlammable(v.slab().get(), 30, 60);
            }
            // Macetas: la de vanilla aprende qué maceta llena pone con cada planta propia.
            var emptyPot = (net.minecraft.world.level.block.FlowerPotBlock) Blocks.FLOWER_POT;
            for (var pot : ModBlocks.POTTED_PLANTS) {
                var plant = ((net.minecraft.world.level.block.FlowerPotBlock) pot.get()).getPotted();
                emptyPot.addPlant(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(plant), pot);
            }
        });

        // Worldgen (Biolith desde 2026-12-10; antes TerraBlender) — BUG real encontrado y arreglado el 2026-09-04: esto vivía
        // dentro de onClientSetup (FMLClientSetupEvent, Dist.CLIENT-only), así que en un servidor
        // dedicado real ModOverworldRegion NUNCA se registraba con TerraBlender y rocky_wasteland
        // (y sus reglas de superficie) jamás habría aparecido en generación — solo "funcionaba"
        // en singleplayer porque el cliente integrado comparte JVM con el servidor integrado y los
        // dos eventos de setup corren igual antes de cargar el mundo. Registrar regiones/reglas de
        // superficie de worldgen es trabajo del SERVIDOR (es quien genera terreno de verdad, cliente
        // integrado incluido) — pertenece a FMLCommonSetupEvent, no a FMLClientSetupEvent. Detectado
        // al intentar reproducir el bug de "rocky_wasteland en océano" con runGameTestServer (un
        // entorno solo-servidor, sin Dist.CLIENT): la región nunca se registraba ahí, 0 de ~21000
        // celdas muestreadas en un barrido amplio le pertenecían a zenkai:overworld pese al weight
        // ya arreglado — el síntoma llevó directo a este bug de scope, no al mecanismo de clima que
        // se sospechaba al principio.
        event.enqueueWork(() -> {
            com.hmc.zenkai.worldgen.RockyWastelandPlacement.register();
        });
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        // Máquinas: puertos por grupo (feature/sideconfig/PortMachine). Cada cara da el handler de SU grupo; de fábrica es
        // lo de siempre (las seis caras). En las cámaras multibloque cada pieza da lo del guía y una suelta, nada.
        // Ojo: el reparto a bloques pegados del generador y la contención NO va por aquí, lo empujan ellos en su tick.
        var e = com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel.ENERGY;
        var f = com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel.FLUID;
        var it = com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel.ITEMS;
        // Banco de mejoras y barrera: solo consumen FE.
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.UPGRADE_BENCH.get(), e);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.BARRIER_GENERATOR.get(), e);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.GRAVITY_CHAMBER.get(), e);
        // Generador: entra combustible y sale FE (un cable de Mekanism puede tirar de él).
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.ENERGY_GENERATOR.get(), e, it);
        // Cámara de contención y tanque de recuperación (multibloque). Se invalidan al formarse o deshacerse la cámara.
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.KI_CONTAINMENT_CHAMBER.get(), e, f);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.RECOVERY_TANK.get(), e, f);
        // Fabricadora e imbuido: FE y fluido. Triturador e infusora: además ítems (entra por la entrada, sale por las
        // salidas). Torreta: su botín solo se saca y la lente se pone a mano.
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.ARMOR_FABRICATOR.get(), e, f);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.IMBUING_STATION.get(), e, f);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.CRUSHER.get(), e, f, it);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.KI_INFUSER.get(), e, f, it);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.KI_TURRET.get(), e, f, it);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.KI_CONDENSER.get(), e, f);
        com.hmc.zenkai.feature.sideconfig.Ports.register(event, ModBlockEntities.KI_REFINER.get(), e, f, it);

        // Puertos de la pared de la cámara de gravedad: el búfer de la consola enlazada, solo por las caras abiertas.
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.GRAVITY_CHAMBER_PORT.get(), (be, side) -> be.energyAt(side));

        // Cables, tuberías y tanques: la capability por cara solo existe si la cara está en modo NORMAL.
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.ENERGY_TRANSPORT.get(), (be, side) -> be.energyAt(side));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.CREATIVE_ENERGY_TANK.get(), (be, side) -> com.hmc.zenkai.content.blockentity.CreativeEnergyTankBlockEntity.INFINITE);
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK,
                ModBlockEntities.FLUID_TRANSPORT.get(), (be, side) -> be.fluidAt(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.ITEM_TRANSPORT.get(), (be, side) -> be.itemsAt(side));

        // Batería: capability ESTÁNDAR de energía de ítem, para que la cargue cualquier mod.
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, ctx) -> com.hmc.zenkai.content.item.EnergyBatteryItem.storage(stack),
                com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get());
        // El tanque infinito, en la ranura de batería de cualquier máquina, la alimenta sin gastarse.
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, ctx) -> com.hmc.zenkai.content.blockentity.CreativeEnergyTankBlockEntity.INFINITE,
                com.hmc.zenkai.registry.ModBlocks.CREATIVE_ENERGY_TANK.get());
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, ctx) -> com.hmc.zenkai.content.item.DragonRadarItem.storage(stack),
                com.hmc.zenkai.registry.ModItems.DRAGON_BALL_RADAR.get());

        // Motor de Ki: solo con Create presente (compat opcional, ver compat/create/KiMotorFactory).
        if (com.hmc.zenkai.compat.create.KiMotorFactory.loaded()) {
            com.hmc.zenkai.compat.create.KiMotorFactory.registerCapabilities(event);
        }

    }

    // ── Setup exclusivo de cliente ────────────────────────────────────────────
    @EventBusSubscriber(modid = MOD_ID, value = Dist.CLIENT)
    public static class ClientModEvents {
        /** Hombre de Freezer con scouter: el ítem de su ranura de casco, sobre el hueso de la cabeza. */
        private static GenericGeoRenderer<com.hmc.zenkai.content.entity.namek.FriezaForceEntity> fighterWithScouter(
                net.minecraft.client.renderer.entity.EntityRendererProvider.Context ctx, String name, float shadow) {
            var renderer = new GenericGeoRenderer<>(ctx,
                    new com.hmc.zenkai.client.render_and_model_entities.entity.FighterGeoModel<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>(name), shadow);
            renderer.addRenderLayer(new com.hmc.zenkai.client.render_and_model_entities.entity.HeadGearGeoLayer<>(renderer));
            return renderer;
        }

        /** Soldado raso: un modelo y la textura de la piel que le tocó. */
        private static GenericGeoRenderer<com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity> soldier(
                net.minecraft.client.renderer.entity.EntityRendererProvider.Context ctx, String name, float shadow) {
            var renderer = new GenericGeoRenderer<>(ctx, new com.hmc.zenkai.client.render_and_model_entities.entity.FighterGeoModel<com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity>(name) {
                @Override
                public ResourceLocation getTextureResource(com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity e) {
                    return withBlink(e, ResourceLocation.fromNamespaceAndPath(MOD_ID, "textures/entity/" + name + "_" + e.getSkin() + ".png"));
                }
            }, shadow);
            renderer.addRenderLayer(new com.hmc.zenkai.client.render_and_model_entities.entity.HeadGearGeoLayer<>(renderer));
            return renderer;
        }


        @SubscribeEvent
        public static void registerScreens(RegisterMenuScreensEvent event) {
            event.register(ModMenuTypes.STACK_WISH.get(), StackWishScreen::new);
            event.register(ModMenuTypes.UPGRADE_BENCH.get(), UpgradeBenchScreen::new);
            event.register(ModMenuTypes.ENERGY_GENERATOR.get(), EnergyGeneratorScreen::new);
            event.register(ModMenuTypes.KI_CHAMBER.get(), com.hmc.zenkai.client.gui.screens.KiChamberScreen::new);
            event.register(ModMenuTypes.PLAYER_BODY.get(), com.hmc.zenkai.client.gui.screens.PlayerBodyScreen::new);
            event.register(ModMenuTypes.TANK.get(), com.hmc.zenkai.client.gui.screens.TankScreen::new);
            event.register(ModMenuTypes.GRAVITY_CHAMBER.get(), com.hmc.zenkai.client.gui.screens.GravityChamberScreen::new);
            event.register(ModMenuTypes.KI_MOTOR.get(), com.hmc.zenkai.client.gui.screens.KiMotorScreen::new);
            event.register(ModMenuTypes.ARMOR_FABRICATOR.get(), com.hmc.zenkai.client.gui.screens.ArmorFabricatorScreen::new);
            event.register(ModMenuTypes.IMBUING_STATION.get(), com.hmc.zenkai.client.gui.screens.ImbuingStationScreen::new);
            event.register(ModMenuTypes.CRUSHER.get(), com.hmc.zenkai.client.gui.screens.CrusherScreen::new);
            event.register(ModMenuTypes.RECOVERY_TANK.get(), com.hmc.zenkai.client.gui.screens.RecoveryTankScreen::new);
            event.register(ModMenuTypes.TRANSMISSION_BEACON.get(), com.hmc.zenkai.client.gui.screens.TransmissionBeaconScreen::new);
            event.register(ModMenuTypes.KI_TURRET.get(), com.hmc.zenkai.client.gui.screens.KiTurretScreen::new);
            event.register(ModMenuTypes.BARRIER_GENERATOR.get(), com.hmc.zenkai.client.gui.screens.BarrierGeneratorScreen::new);
            event.register(ModMenuTypes.KI_INFUSER.get(), com.hmc.zenkai.client.gui.screens.KiInfuserScreen::new);
            event.register(ModMenuTypes.KI_CONDENSER.get(), com.hmc.zenkai.client.gui.screens.KiCondenserScreen::new);
            event.register(ModMenuTypes.KI_REFINER.get(), com.hmc.zenkai.client.gui.screens.KiRefinerScreen::new);
        }

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                net.minecraft.client.renderer.Sheets.addWoodType(ModWoodTypes.AJISA);
                net.minecraft.client.renderer.Sheets.addWoodType(ModWoodTypes.MIRE);
            });

            // El botón "Config" de la lista de mods es un extension point ÚNICO: solo cabe una
            // pantalla. Configured funciona ocupando ese hueco en los mods que NO lo declaran, y
            // cuando lo ocupa da acceso a los TRES specs. Al declararlo nosotros, Configured se
            // apartaba y el botón abría una pantalla que solo edita ClientConfig — una sola
            // opción — dejando Common (~130 claves) y Server (~30) sin ninguna vía gráfica.
            // Con Configured presente le cedemos el sitio. Sin él, nuestra pantalla es mejor que
            // ningún botón. En ambos casos ClientConfigScreen sigue siendo la pestaña CONFIG del
            // menú Zenkai, que es donde se usa de verdad (en partida, sin pausar).
            if (!ModList.get().isLoaded("configured")) {
                ModLoadingContext.get().getActiveContainer().registerExtensionPoint(
                        IConfigScreenFactory.class,
                        (container, parent) -> new ClientConfigScreen(parent));
            }

            // Tutoriales 3D de Ponder (compat opcional, ver compat/ponder/PonderCompat.java).
            // No hace nada si el jugador no tiene Ponder instalado.
            PonderCompat.register();

            // Eje giratorio del Motor de Ki (solo con Create: la clase nombra las suyas).
            if (com.hmc.zenkai.compat.create.KiMotorFactory.loaded()) {
                event.enqueueWork(com.hmc.zenkai.compat.create.KiMotorClient::register);
            }

            // Manual técnico de Patchouli (compat opcional, ver compat/patchouli/PatchouliCompat.java): vacía la caché de
            // cadenas al llegar recetas nuevas. No hace nada sin Patchouli.
            com.hmc.zenkai.compat.patchouli.PatchouliCompat.registerClient();

            UpgradeBenchBlockEntity.clientTickHook = UpgradeBenchSounds::tick;

            // Icono del scouter roto: propiedad 0/1 que dispara el override del modelo.
            // Un item aparte habría partido el tag de tinte, la receta y el slot de Curios.
            ItemProperties.register(ModItems.SCOUTER.get(),
                    ResourceLocation.fromNamespaceAndPath(MOD_ID, "broken"),
                    (stack, lvl, ent, seed) -> ScouterStacks.isBroken(stack) ? 1.0F : 0.0F);
            // Dron de entrenamiento: 4 estados de desgaste (0..3) por los usos que le quedan.
            ItemProperties.register(ModItems.TRAINING_DRONE.get(),
                    ResourceLocation.fromNamespaceAndPath(MOD_ID, "wear"),
                    (stack, lvl, ent, seed) -> com.hmc.zenkai.content.item.TrainingDroneItem.wearStage(stack));

            // Patrón de armadura: un icono por set (0 = en blanco o sin icono propio; i+1 = posición en ArmorSets.patternIconOrder).
            // Un set nuevo necesita su entrada en ArmorSets.ALL o PATTERN_ONLY, tools/gen_dragonball_armor.py (PATTERN_SETS) y un override en
            // models/item/armor_pattern.json; sin ellas usa el icono en blanco.
            ItemProperties.register(ModItems.ARMOR_PATTERN.get(),
                    ResourceLocation.fromNamespaceAndPath(MOD_ID, "pattern_set"),
                    (stack, lvl, ent, seed) -> {
                        ResourceLocation set = com.hmc.zenkai.feature.armor.ArmorSets.setOf(stack);
                        if (set == null) return 0.0F;
                        int i = com.hmc.zenkai.feature.armor.ArmorSets.patternIconOrder().indexOf(set);
                        return i < 0 ? 0.0F : i + 1.0F;
                    });

            // Pechera con estilos: un icono por estilo (0 = el de fábrica), en el orden de ArmorSets.chestStyles.
            for (var set : com.hmc.zenkai.feature.armor.ArmorSets.ALL) {
                var styles = com.hmc.zenkai.feature.armor.ArmorSets.chestStyles(set.id());
                if (styles.isEmpty()) continue;
                ItemProperties.register(ModItems.dbArmor(set, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE),
                        ResourceLocation.fromNamespaceAndPath(MOD_ID, "armor_style"),
                        (stack, lvl, ent, seed) -> {
                            String style = com.hmc.zenkai.feature.armor.ArmorSets.styleOf(stack);
                            return style == null ? 0.0F : styles.indexOf(style);
                        });
            }

            // Bolsa de senzu: 4 iconos según lo llena que esté (0..3).
            ItemProperties.register(ModItems.SENZU_BAG.get(),
                    ResourceLocation.fromNamespaceAndPath(MOD_ID, "fill"),
                    (stack, lvl, ent, seed) -> com.hmc.zenkai.content.item.SenzuBagItem.fillStage(stack));

            // Cápsulas Hoi-Poi: 0 vacía, 1 llena (botón encendido en el icono).
            for (var tier : com.hmc.zenkai.feature.capsule.CapsuleTier.values()) {
                ItemProperties.register(ModItems.capsule(tier),
                        ResourceLocation.fromNamespaceAndPath(MOD_ID, "full"),
                        (stack, lvl, ent, seed) -> com.hmc.zenkai.content.item.CapsuleItem.isFull(stack) ? 1.0F : 0.0F);
            }

            ItemProperties.register(ModItems.CAPSULE_CHEST.get(),
                    ResourceLocation.fromNamespaceAndPath(MOD_ID, "full"),
                    (stack, lvl, ent, seed) -> com.hmc.zenkai.feature.capsule.CapsuleChest.isFull(stack) ? 1.0F : 0.0F);

            // Block entities
            BlockEntityRenderers.register(
                    ModBlockEntities.ALL_DRAGON_BALLS_ENTITY.get(),
                    AllDragonBallsRenderer::new
            );

            BlockEntityRenderers.register(
                    ModBlockEntities.UPGRADE_BENCH.get(),
                    UpgradeBenchRenderer::new
            );

            // Nivel en el cristal de los tanques (los cables comparten tipo: el renderer los ignora).
            BlockEntityRenderers.register(ModBlockEntities.ENERGY_TRANSPORT.get(),
                    com.hmc.zenkai.client.render_and_model_entities.blockentity.TankFillRenderer::new);
            BlockEntityRenderers.register(ModBlockEntities.FLUID_TRANSPORT.get(),
                    com.hmc.zenkai.client.render_and_model_entities.blockentity.TankFillRenderer::new);

            // Fluido que sube, se queda y baja dentro del tanque de recuperación (0.7.2).
            BlockEntityRenderers.register(ModBlockEntities.RECOVERY_TANK.get(),
                    com.hmc.zenkai.client.render_and_model_entities.blockentity.RecoveryTankFluidRenderer::new);

            // Monitor del atril de la consola de gravedad: la g de verdad sobre su pantalla (P6.5).
            BlockEntityRenderers.register(ModBlockEntities.GRAVITY_CHAMBER.get(),
                    com.hmc.zenkai.client.render_and_model_entities.blockentity.GravityConsoleMonitorRenderer::new);

            // Cabezal giratorio de la torreta de ki (§3.8): el modelo de bloque es solo la base.
            BlockEntityRenderers.register(ModBlockEntities.KI_TURRET.get(),
                    com.hmc.zenkai.client.render_and_model_entities.blockentity.KiTurretRenderer::new);

            BlockEntityRenderers.register(ModBlockEntities.REFILL_CHEST.get(),
                    com.hmc.zenkai.client.render_and_model_entities.blockentity.RefillChestRenderer::new);

            BlockEntityRenderers.register(
                    ModBlockEntities.KI_CONTAINMENT_CHAMBER.get(),
                    com.hmc.zenkai.client.render_and_model_entities.blockentity.KiChamberRenderer::new
            );

            // Entidades
            EntityRenderers.register(ModEntities.SPACE_POD.get(), SpacePodRenderer::new);
            EntityRenderers.register(ModEntities.CAPSULE_SHIP.get(),
                    com.hmc.zenkai.client.capsuleship.CapsuleShipRenderer::new);
            BlockEntityRenderers.register(ModBlockEntities.SHIP_CAPSULE.get(),
                    com.hmc.zenkai.client.capsuleship.ShipCapsuleRenderer::new);
            // Cápsula Hoi-Poi lanzada (Fase 6): se ve como el propio ítem, igual que una bola de nieve.
            EntityRenderers.register(ModEntities.THROWN_CAPSULE.get(),
                    net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
            EntityRenderers.register(ModEntities.TRAINING_DUMMY.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.TrainingDummyRenderer::new);
            EntityRenderers.register(ModEntities.PRACTICE_TARGET.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.PracticeTargetRenderer::new);
            EntityRenderers.register(ModEntities.TRAINING_DRONE.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.TrainingDroneRenderer::new);

            EntityRenderers.register(ModEntities.KINTOUN.get(),
                    ctx -> new com.hmc.zenkai.client.render_and_model_entities.entity.KintounRenderer<>(ctx,
                            new com.hmc.zenkai.client.render_and_model_entities.entity.KintounGeoModel<>("kintoun")));

            EntityRenderers.register(ModEntities.SHADOW_KINTOUN.get(),
                    ctx -> new com.hmc.zenkai.client.render_and_model_entities.entity.KintounRenderer<>(ctx,
                            new com.hmc.zenkai.client.render_and_model_entities.entity.KintounGeoModel<>("kintoun_shadow")));

            EntityRenderers.register(ModEntities.NAMEKIAN.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.NamekianRenderer::new);

            EntityRenderers.register(ModEntities.NAMEKIAN_WARRIOR.get(),
                    ctx -> new GenericGeoRenderer<>(ctx,
                            new GenericGeoModel<com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity>("namekian_warrior",
                                    "namekian_warrior", "zenkai_animations", true, false) {
                                @Override
                                public ResourceLocation getTextureResource(com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity e) {
                                    return withBlink(e, super.getTextureResource(e));
                                }
                            }, 0.5f));

            EntityRenderers.register(ModEntities.SAIBAMAN.get(),
                    ctx -> new GenericGeoRenderer<>(ctx,
                            new GenericGeoModel<>("saibaman",
                                    "saibaman", "zenkai_animations", true, false), 0.5f));

            // Fuerzas de Freezer y Nail: cuerpo de jugador con los clips comunes; lo que cuelga lo mueve FighterGeoModel.
            EntityRenderers.register(ModEntities.ZARBON.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new com.hmc.zenkai.client.render_and_model_entities.entity.FighterGeoModel<com.hmc.zenkai.content.entity.namek.ZarbonEntity>("zarbon") {
                        // La forma monstruo es la misma entidad con otro modelo de los mismos huesos y clips.
                        private final com.hmc.zenkai.client.render_and_model_entities.entity.FighterGeoModel<com.hmc.zenkai.content.entity.namek.ZarbonEntity> monster = new com.hmc.zenkai.client.render_and_model_entities.entity.FighterGeoModel<>("zarbon_monster");

                        @Override
                        public ResourceLocation getModelResource(com.hmc.zenkai.content.entity.namek.ZarbonEntity e) {
                            return e.isMonster() ? monster.getModelResource(e) : super.getModelResource(e);
                        }

                        @Override
                        public ResourceLocation getTextureResource(com.hmc.zenkai.content.entity.namek.ZarbonEntity e) {
                            return e.isMonster() ? monster.getTextureResource(e) : super.getTextureResource(e);
                        }
                    }, 0.5f));
            EntityRenderers.register(ModEntities.DODORIA.get(), ctx -> fighterWithScouter(ctx, "dodoria", 0.6f));
            EntityRenderers.register(ModEntities.CUI.get(), ctx -> fighterWithScouter(ctx, "cui", 0.5f));
            EntityRenderers.register(ModEntities.FRIEZA_SOLDIER.get(), ctx -> soldier(ctx, "frieza_soldier", 0.6f));
            EntityRenderers.register(ModEntities.FRIEZA_SCOUT.get(), ctx -> soldier(ctx, "frieza_scout", 0.5f));
            EntityRenderers.register(ModEntities.GULDO.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new com.hmc.zenkai.client.render_and_model_entities.entity.FighterGeoModel<>("guldo"), 0.5f));
            EntityRenderers.register(ModEntities.RECOOME.get(), ctx -> fighterWithScouter(ctx, "recoome", 0.6f));
            EntityRenderers.register(ModEntities.BURTER.get(), ctx -> fighterWithScouter(ctx, "burter", 0.5f));
            EntityRenderers.register(ModEntities.JEICE.get(), ctx -> fighterWithScouter(ctx, "jeice", 0.5f));
            EntityRenderers.register(ModEntities.GINYU.get(), com.hmc.zenkai.client.render_and_model_entities.entity.BodySwapLooks.Renderer::new);
            EntityRenderers.register(ModEntities.NAIL.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new com.hmc.zenkai.client.render_and_model_entities.entity.FighterGeoModel<>("nail"), 0.5f));

            EntityRenderers.register(ModEntities.NAMEK_SAUROPOD.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new GenericGeoModel<com.hmc.zenkai.content.entity.namek.NamekSauropodEntity>("namek_sauropod") {
                        // La cría es otro modelo (cabeza grande, cuello corto) con los mismos huesos y clips.
                        private final ResourceLocation babyModel = ResourceLocation.fromNamespaceAndPath(MOD_ID, "geo/entity/namek_sauropod_baby.geo.json");
                        private final ResourceLocation babyTexture = ResourceLocation.fromNamespaceAndPath(MOD_ID, "textures/entity/namek_sauropod_baby.png");

                        @Override
                        public ResourceLocation getModelResource(com.hmc.zenkai.content.entity.namek.NamekSauropodEntity e) {
                            return e.isBaby() ? babyModel : super.getModelResource(e);
                        }

                        @Override
                        public ResourceLocation getTextureResource(com.hmc.zenkai.content.entity.namek.NamekSauropodEntity e) {
                            return e.isBaby() ? babyTexture : super.getTextureResource(e);
                        }
                    }, 0.9f));
            EntityRenderers.register(ModEntities.TREX.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new com.hmc.zenkai.client.render_and_model_entities.entity.TRexModel(), 2.2f));
            EntityRenderers.register(ModEntities.NAMEK_FROG.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new GenericGeoModel<com.hmc.zenkai.content.entity.namek.NamekFrogEntity>("namek_frog") {
                        @Override
                        public ResourceLocation getTextureResource(com.hmc.zenkai.content.entity.namek.NamekFrogEntity e) {
                            return ResourceLocation.fromNamespaceAndPath(MOD_ID, "textures/entity/namek_frog_" + e.getVariant().getSerializedName() + ".png");
                        }
                    }, 0.3f));
            EntityRenderers.register(ModEntities.NAMEK_TADPOLE.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new GenericGeoModel<com.hmc.zenkai.content.entity.namek.NamekTadpoleEntity>("namek_tadpole") {
                        @Override
                        public ResourceLocation getTextureResource(com.hmc.zenkai.content.entity.namek.NamekTadpoleEntity e) {
                            return ResourceLocation.fromNamespaceAndPath(MOD_ID, "textures/entity/namek_tadpole_" + e.getVariant().getSerializedName() + ".png");
                        }
                    }, 0.14f));
            EntityRenderers.register(ModEntities.NAMEK_MANTA.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.NamekMantaRenderer::new);
            EntityRenderers.register(ModEntities.NAMEK_FISH.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new GenericGeoModel<com.hmc.zenkai.content.entity.namek.NamekFishEntity>("namek_fish") {
                        @Override
                        public ResourceLocation getTextureResource(com.hmc.zenkai.content.entity.namek.NamekFishEntity e) {
                            return ResourceLocation.fromNamespaceAndPath(MOD_ID, "textures/entity/namek_fish_" + e.getVariant().getSerializedName() + ".png");
                        }
                    }, 0.7f) {
                        // El alevín es la misma malla encogida, y el cuerpo se inclina al subir, bajar y saltar.
                        @Override
                        public void scaleModelForRender(float widthScale, float heightScale, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                                        com.hmc.zenkai.content.entity.namek.NamekFishEntity fish,
                                                        software.bernie.geckolib.cache.object.BakedGeoModel model, boolean isReRender,
                                                        float partialTick, int packedLight, int packedOverlay) {
                            float age = fish.getAgeScale();
                            super.scaleModelForRender(widthScale * age, heightScale * age, poseStack, fish, model, isReRender, partialTick, packedLight, packedOverlay);
                        }

                        @Override
                        protected void applyRotations(com.hmc.zenkai.content.entity.namek.NamekFishEntity fish, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                                      float ageInTicks, float rotationYaw, float partialTick, float nativeScale) {
                            super.applyRotations(fish, poseStack, ageInTicks, rotationYaw, partialTick, nativeScale);
                            if (fish.isAlive() && (fish.isInWater() || fish.getPose() == net.minecraft.world.entity.Pose.LONG_JUMPING)) {
                                poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-fish.getViewXRot(partialTick)));
                            }
                        }
                    });
            EntityRenderers.register(ModEntities.NAMEK_NAUTILUS.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.NamekCaveRenderers::nautilus);
            EntityRenderers.register(ModEntities.NAMEK_JELLYFISH.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.NamekCaveRenderers::jellyfish);
            EntityRenderers.register(ModEntities.NAMEK_CRAB.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new GenericGeoModel<>("namek_crab"), 0.55f));

            // La madre cambia a su textura roja en la fase de furia; mismo modelo y mismos UV.
            EntityRenderers.register(ModEntities.NAMEK_CRAB_MOTHER.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new GenericGeoModel<com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity>("namek_crab_mother") {
                        private final ResourceLocation fury = ResourceLocation.fromNamespaceAndPath(MOD_ID, "textures/entity/namek_crab_mother_fury.png");

                        @Override
                        public ResourceLocation getTextureResource(com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity mother) {
                            return mother.isEnraged() ? fury : super.getTextureResource(mother);
                        }
                    }, 1.5f));

            // Ogros del HFIL: un solo modelo con rig y UV de jugador (geo/ogre), una textura por tipo.
            EntityRenderers.register(ModEntities.RED_OGRE.get(),
                    ctx -> new GenericGeoRenderer<>(ctx,
                            new GenericGeoModel<>("ogre", "red_ogre", "zenkai_animations", true, false), 0.6f));
            EntityRenderers.register(ModEntities.BLUE_OGRE.get(),
                    ctx -> new GenericGeoRenderer<>(ctx,
                            new GenericGeoModel<>("ogre", "blue_ogre", "zenkai_animations", true, false), 0.6f));
            // Ángel: rig de jugador con trompeta (geo/angel), animación propia de tocar.
            EntityRenderers.register(ModEntities.ANGEL.get(),
                    ctx -> {
                        GenericGeoRenderer<com.hmc.zenkai.content.entity.otherworld.AngelEntity> r =
                                new GenericGeoRenderer<>(ctx,
                                        new GenericGeoModel<>("angel", "angel", "angel", false, false), 0.25f);
                        // El casco del ángel (el halo del mod) con la capa de armadura de GeckoLib.
                        r.addRenderLayer(new com.hmc.zenkai.client.render_and_model_entities.entity.HeadGearGeoLayer<>(r));
                        return r;
                    });

            EntityRenderers.register(ModEntities.SHENLONG.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.ShenlongRenderer::new);

            EntityRenderers.register(ModEntities.KI_PROJECTILE.get(),
                    KiVfxProjectileRenderer::new);

            EntityRenderers.register(ModEntities.CLASH_ORB.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.ClashOrbRenderer::new);

            EntityRenderers.register(ModEntities.PLAYER_BODY.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.PlayerBodyRenderer::new);

            EntityRenderers.register(ModEntities.SWORD_WAVE.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.SwordWaveRenderer::new);

            EntityRenderers.register(ModEntities.FALSE_MOON.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.FalseMoonRenderer::new);

            EntityRenderers.register(ModEntities.CANDY_BEAM.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.CandyBeamRenderer::new);

            EntityRenderers.register(ModEntities.ABSORB_MASS.get(),
                    com.hmc.zenkai.client.render_and_model_entities.entity.AbsorbMassRenderer::new);

            EntityRenderers.register(ModEntities.KI_ARROW.get(),
                    TippableArrowRenderer::new);

            EntityRenderers.register(ModEntities.ISAAC.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new GenericGeoModel<>("isaac", true), 0.5f));

            EntityRenderers.register(ModEntities.YEMMA.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, new com.hmc.zenkai.client.render_and_model_entities.entity.YemmaModel(), 4f)
                            .withScale(com.hmc.zenkai.content.entity.otherworld.YemmaEntity.MODEL_SCALE));

            EntityRenderers.register(ModEntities.GURU.get(),
                    ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(new GenericGeoRenderer<>(ctx, GenericGeoModel.<com.hmc.zenkai.content.entity.namek.GuruEntity>blinking("guru"), 2f))
                            .withScale(com.hmc.zenkai.content.entity.namek.GuruEntity.MODEL_SCALE));

            EntityRenderers.register(ModEntities.URANAI_BABA.get(),
                    ctx -> new GenericGeoRenderer<>(ctx, GenericGeoModel.blinking("uranai_baba"), 0.5f));

            EntityRenderers.register(ModEntities.KAMI.get(),
                    ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(new GenericGeoRenderer<>(ctx, GenericGeoModel.<com.hmc.zenkai.content.entity.master.KamiEntity>blinking("kami"), 0.5f)));

            EntityRenderers.register(ModEntities.KAIO.get(),
                    ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(new GenericGeoRenderer<>(ctx, new GenericGeoModel<com.hmc.zenkai.content.entity.master.KaioEntity>("kaio", true), 0.5f)));

            EntityRenderers.register(ModEntities.KORIN.get(),
                    ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(new GenericGeoRenderer<>(ctx, GenericGeoModel.<com.hmc.zenkai.content.entity.master.KorinEntity>blinking("korin"), 0.5f)));

            EntityRenderers.register(ModEntities.TORIBOT.get(),
                    ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(new GenericGeoRenderer<>(ctx, new GenericGeoModel<com.hmc.zenkai.content.entity.master.ToriBotEntity>("toribot", true), 0.5f)));

            EntityRenderers.register(ModEntities.BILLS.get(),
                    ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(NpcFaceLayer.<com.hmc.zenkai.content.entity.master.BillsEntity>renderer(ctx, "bills",
                            new NpcFaceLayer.Face("feline", null, 0xF0C420, 0x26162E, 0x85618D, "bills"))));
            // Maestros sencillos: comparten la animación maestro (respiración, capas y cola).
            EntityRenderers.register(ModEntities.POPO.get(), ctx -> new GenericGeoRenderer<>(ctx, new GenericGeoModel<>("popo", "popo", "maestro", true, false), 0.6f));
            EntityRenderers.register(ModEntities.ROSHI.get(), ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(new GenericGeoRenderer<>(ctx,
                    new GenericGeoModel<com.hmc.zenkai.content.entity.master.RoshiEntity>("roshi", "roshi", "maestro", true, false), 0.5f)));
            // Goku, Vegeta y Freezer SON el cuerpo del jugador (raza, ropa, pelo y cara), sin modelo propio.
            EntityRenderers.register(ModEntities.GOKU.get(), ctx -> new PlayerLookRenderer<>(ctx, new PlayerLookRenderer.Look(
                    Race.HUMAN, null, "zenkai_dmz:goku", 0x0A0A0C, ArmorSets.GOKU_GI, "alert", "smile", 0x101010, -1)));
            EntityRenderers.register(ModEntities.VEGETA.get(), ctx -> new PlayerLookRenderer<>(ctx, new PlayerLookRenderer.Look(
                    Race.HUMAN, null, "zenkai_dmz:vegeta", 0x0A0A0C, ArmorSets.VEGETA_NAMEK_SAGA, "fierce", "stoic", 0x101010, -1)));
            EntityRenderers.register(ModEntities.FREEZER.get(), ctx -> new PlayerLookRenderer<>(ctx, new PlayerLookRenderer.Look(
                    Race.ARCOSIAN, null, "none", 0x0A0A0C, null, "tyrant", "tyrant", 0xD81E34, -1)));
            // La capa y el turbante no van en su aspecto: se los quita (PlayerLookRenderer.weights).
            EntityRenderers.register(ModEntities.PICCOLO.get(), ctx -> new PlayerLookRenderer<>(ctx, new PlayerLookRenderer.Look(
                    Race.NAMEKIAN, null, "none", 0x0A0A0C, ArmorSets.PICCOLO_BATTLE_GI, "fierce", "stoic", 0x101010, -1)));
            // Cell y Babidi: calcados de su hoja (tools/gen_cell.py y gen_babidi.py), con la cara pintada en la textura.
            EntityRenderers.register(ModEntities.CELL.get(), ctx -> new GenericGeoRenderer<>(ctx,
                    new GenericGeoModel<>("cell", "cell", "maestro", true, false), 0.5f));
            EntityRenderers.register(ModEntities.BABIDI.get(), ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(new GenericGeoRenderer<>(ctx,
                    new GenericGeoModel<com.hmc.zenkai.content.entity.master.BabidiEntity>("babidi", "babidi", "maestro", true, false), 0.5f)));
            EntityRenderers.register(ModEntities.WHIS.get(),
                    ctx -> com.hmc.zenkai.client.render_and_model_entities.entity.MasterSceneLayer.on(NpcFaceLayer.<com.hmc.zenkai.content.entity.master.WhisEntity>renderer(ctx, "whis",
                            new NpcFaceLayer.Face("serene", "smile", 0x8A2C6A, 0xE4E6EA, 0x7698C8))));

            com.hmc.zenkai.content.entity.ZenkaiDefaultMob.clientReaction = com.hmc.zenkai.client.combat.GrabBodyFx::reactionOf;
            // Los mismos cuerpos con esqueleto de luchador (tools/gen_sparring_dioses.py) para el sparring.
            EntityRenderers.register(ModEntities.BILLS_SPARRING.get(), ctx -> NpcFaceLayer.fighter(ctx, "bills_sparring", "bills",
                    new NpcFaceLayer.Face("feline", null, 0xF0C420, 0x26162E, 0x85618D, "bills")));
            EntityRenderers.register(ModEntities.WHIS_SPARRING.get(), ctx -> NpcFaceLayer.fighter(ctx, "whis_sparring", "whis",
                    new NpcFaceLayer.Face("serene", "smile", 0x8A2C6A, 0xE4E6EA, 0x7698C8)));
            EntityRenderers.register(ModEntities.SHADOW_CLONE.get(),
                    ctx -> new GenericGeoRenderer<>(ctx,
                            new GenericGeoModel<>("shadow_clone",
                                    "shadow_clone", "zenkai_animations", true, false), 0.5f));

            // Animaciones de jugador. La política de 1ª persona vive en ZenkaiPalAnimations,
            // NO aquí y NO en cada animación: las cinco capas comparten exactamente la misma.
            event.enqueueWork(() -> {
                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.TRANSFORM_LAYER, 1000,
                        ZenkaiPalAnimations::newFirstPersonController);

                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.FLY_LAYER, 800,
                        ZenkaiPalAnimations::newFlightController);

                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.RIDE_LAYER, 850,
                        ZenkaiPalAnimations::newPreviewController);

                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.BLOCK_LAYER, 1200,
                        ZenkaiPalAnimations::newLegReleaseController);

                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.COMBAT_LAYER, 900,
                        ZenkaiPalAnimations::newLegReleaseController);

                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.PHYS_LAYER, 950,
                        ZenkaiPalAnimations::newFirstPersonController);

                // Pose de carga del HEAVY_BLOW: bajo el golpe (950) y con las piernas libres al andar.
                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.PHYS_CHARGE_LAYER, 945,
                        ZenkaiPalAnimations::newLegReleaseController);

                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.KI_LAYER, 960,
                        ZenkaiPalAnimations::newLegReleaseController);

                // Prioridad 1250, por encima de BLOCK_LAYER (1200) — pedido explícito del
                // usuario: quiere que la pose de carga se vea SIEMPRE, incluso volando (FLY_LAYER,
                // 800). AnimationStack.get3DTransform aplica las capas en orden ascendente de
                // prioridad y cada una transforma el hueso que dejó la anterior ("Highest index =
                // it can override everything else", PAL AnimationStack.java) — con 970 ya le
                // ganaba a FLY_LAYER numéricamente, pero se sube más para que sea inequívocamente
                // la capa dominante de gameplay (justo debajo de PREVIEW, que es la única que
                // debe estar siempre por encima de lo demás).
                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.TRANSMISSION_LAYER, 1250,
                        ZenkaiPalAnimations::newFirstPersonController);

                // Prioridad 1300: pose de derribado propia, por encima de bloqueo (1200), transmisión (1250) y vuelo (800).
                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.DOWNED_LAYER, 1300,
                        ZenkaiPalAnimations::newFirstPersonController);

                // Prioridad 1600: brazos de quien lleva un cuerpo en brazos; la más alta de gameplay (pedido del usuario).
                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.CARRY_LAYER, 1600,
                        ZenkaiPalAnimations::newFirstPersonController);

                // Prioridad 1500: por encima de TRANSMISSION_LAYER (1250), ahora la más alta de
                // gameplay. El preview del editor tiene que verse pase lo que pase; no compite
                // con gameplay porque solo está viva mientras hay una pantalla de edición abierta.
                PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                        ZenkaiPalLayers.PREVIEW_LAYER, 1500,
                        ZenkaiPalAnimations::newPreviewController);
            });
        }

        @SubscribeEvent
        public static void registerParticleProviders(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(ModParticles.KI_IMPACT.get(),
                    KiImpactParticle.Provider::new);
            event.registerSpriteSet(ModParticles.KI_SPARK.get(),
                    KiSparkParticle.Provider::new);
            event.registerSpriteSet(ModParticles.STUN_STAR.get(),
                    com.hmc.zenkai.client.particle.StunStarParticle.Provider::new);
            event.registerSpriteSet(ModParticles.ENERGY_MOTE.get(),
                    com.hmc.zenkai.client.particle.EnergyMoteParticle.Provider::new);
            // El Black Flash no necesita clase propia: KiImpactParticle ya hace exactamente
            // lo que pide (quieto, 6 frames por edad, tinte de las opciones). Solo cambian
            // el sprite set, el color y la escala.
            event.registerSpriteSet(ModParticles.BLACK_FLASH_CORE.get(),
                    KiImpactParticle.Provider::new);
            event.registerSpriteSet(ModParticles.BLACK_FLASH_RIM.get(),
                    KiImpactParticle.Provider::new);
            // El "arco" (filo crepitante de Death Ball, arcos de carga de Final Flash, efecto ARC de
            // los datapacks) es un RAYO fractal como los del aura, no un sprite: no tiene sprite set.
            event.registerSpecial(ModParticles.KI_ARC.get(), new KiArcParticle.Provider());
            // Efectos de suelo al cargar ki (AuraChargeGroundFx). La roca no tiene sprite set:
            // dibuja un recorte del sprite del bloque pisado, del atlas de bloques.
            event.registerSpriteSet(ModParticles.AURA_DUST.get(),
                    AuraDustParticle.Provider::new);
            event.registerSpecial(ModParticles.AURA_ROCK.get(), new AuraRockParticle.Provider(false));
            event.registerSpecial(ModParticles.AURA_ROCK_FLOAT.get(), new AuraRockParticle.Provider(true));
        }

        @SubscribeEvent
        public static void onKeyMappingRegister(RegisterKeyMappingsEvent event) {
            KeyBindings.registerKeyMappings(event);
        }

        @SubscribeEvent
        public static void onKeyInput(InputEvent.Key event) {
            KeyBindings.handleKeyInput(event);
        }

        /** Clic derecho mientras TAB está pulsado = confirma el blink de Transmisión Instantánea
         *  (ver KeyBindings.handleMouseButton) — MouseButton.Pre, no Post, porque hace falta poder
         *  cancelar el clic para que no dispare además una interacción normal. */
        @SubscribeEvent
        public static void onMouseButton(InputEvent.MouseButton.Pre event) {
            KeyBindings.handleMouseButton(event);
        }

        /** Textura (agua vanilla) + tinte del agua curativa. Ver HealingWaterFluidClientExtensions. */
        @SubscribeEvent
        public static void registerFluidExtensions(RegisterClientExtensionsEvent event) {
            event.registerFluidType(HealingWaterFluidClientExtensions.INSTANCE, ModFluids.HEALING_WATER_TYPE.get());
            event.registerFluidType(com.hmc.zenkai.client.fluid.HfilBoilingWaterFluidClientExtensions.INSTANCE,
                    ModFluids.HFIL_BOILING_WATER_TYPE.get());
            // Fluidos de Ki: sprite propio por tipo, sin tinte (ver KiFluidClientExtensions).
            for (com.hmc.zenkai.feature.kichamber.KiEnergyType t : com.hmc.zenkai.feature.kichamber.KiEnergyType.values()) {
                event.registerFluidType(new com.hmc.zenkai.client.fluid.KiFluidClientExtensions(t.fluidName()),
                        t.fluid().type().get());
            }
        }
    }
}