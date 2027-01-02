package com.hmc.zenkai.network;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.ClientPayloadHandlers;
import com.hmc.zenkai.client.gui.menu.StackWishMenu;
import com.hmc.zenkai.content.block.PieceConnectorBlock;
import com.hmc.zenkai.content.blockentity.NpcMarkerBlockEntity;
import com.hmc.zenkai.content.blockentity.PieceConnectorBlockEntity;
import com.hmc.zenkai.feature.aura.AuraSignatureSyncPacket;
import com.hmc.zenkai.feature.aura.TurboPacket;
import com.hmc.zenkai.feature.aura.TurboSyncPacket;
import com.hmc.zenkai.feature.combat.BlockingPacket;
import com.hmc.zenkai.feature.combat.BlockingSyncPacket;
import com.hmc.zenkai.feature.combat.CombatModePacket;
import com.hmc.zenkai.feature.combat.DashPacket;
import com.hmc.zenkai.feature.combat.CombatModeSyncPacket;
import com.hmc.zenkai.feature.kiweapon.KiWeaponSyncPacket;
import com.hmc.zenkai.feature.forms.FormSyncPacket;
import com.hmc.zenkai.feature.ki.*;
import com.hmc.zenkai.feature.player.SyncPlayerFormPacket;
import com.hmc.zenkai.feature.player.SyncPlayerStatsPacket;
import com.hmc.zenkai.feature.player.SyncPlayerVisualPacket;
import com.hmc.zenkai.feature.race.UpdatePlayerVisualPacket;
import com.hmc.zenkai.feature.sense.*;
import com.hmc.zenkai.feature.skills.ForgetSkillPacket;
import com.hmc.zenkai.feature.skills.SkillBuyPacket;
import com.hmc.zenkai.feature.skills.SkillSyncPacket;
import com.hmc.zenkai.feature.skills.SkillTogglePacket;
import com.hmc.zenkai.feature.stats.*;
import com.hmc.zenkai.feature.technique.*;
import com.hmc.zenkai.feature.training.MeditationSessionPacket;
import com.hmc.zenkai.feature.training.ShadowPotentialRequestPacket;
import com.hmc.zenkai.feature.training.StartShadowTrainingPacket;
import com.hmc.zenkai.feature.training.StartTargetPracticePacket;
import com.hmc.zenkai.feature.training.TrainingFatiguePacket;
import com.hmc.zenkai.feature.training.TrainingFatigueRequestPacket;
import com.hmc.zenkai.feature.training.TrainingInfoPacket;
import com.hmc.zenkai.feature.training.TrainingInfoRequestPacket;
import com.hmc.zenkai.feature.training.TrainingSwingPacket;
import com.hmc.zenkai.feature.weights.SetWeightPacket;
import com.hmc.zenkai.feature.wheel.WheelSelectPacket;
import com.hmc.zenkai.feature.wishes.*;
import com.hmc.zenkai.network.vehicle.VehicleControlPayload;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public class ModNetworking {
    @SubscribeEvent
    public static void register(final RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(Zenkai.MOD_ID).versioned("1");

        registrar.playToServer(
                StackWishPayload.TYPE,
                StackWishPayload.STREAM_CODEC,
                StackWishPayload.StackWishPayloadHandler::handle
        );

        registrar.playToClient(
                OpenWishScreenPayload.TYPE,
                OpenWishScreenPayload.STREAM_CODEC,
                // Delegado a ClientPayloadHandlers, NO inline: un new ShenlongWishScreen() (subclase
                // de Screen) metido a mano en este lambda vive dentro de ModNetworking, y cargar esta
                // clase para tomar la función register() (Zenkai.<init>) verificaba también ese cuerpo
                // — RuntimeDistCleaner abortaba con BootstrapMethodError en cualquier dedicated
                // server, sin que ningún cliente lo notara nunca. El resto de playToClient de este
                // archivo ya delega en ClientPayloadHandlers por esta misma razón (ver su javadoc).
                (payload, context) -> context.enqueueWork(ClientPayloadHandlers::openWishScreen)
        );

        registrar.playToServer(
                OpenStackWishPayload.TYPE,
                OpenStackWishPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    ServerPlayer sp = (ServerPlayer) context.player();
                    // Sin sesión de deseo (Shenlong cerca y con deseos) no se abre el menú: ver WishSessions.
                    if (!com.hmc.zenkai.feature.wishes.WishSessions.validate(sp)) return;
                    sp.openMenu(new SimpleMenuProvider(
                            (id, inv, ply) -> new StackWishMenu(id, inv),
                            Component.translatable("screen.zenkai.option.stack")
                    ));
                })
        );

        registrar.playToServer(
                com.hmc.zenkai.feature.wishes.WishScreenClosedPayload.TYPE,
                com.hmc.zenkai.feature.wishes.WishScreenClosedPayload.STREAM_CODEC,
                com.hmc.zenkai.feature.wishes.WishScreenClosedPayload::handle
        );

        registrar.playToServer(
                SetGhostSlotPayload.TYPE,
                SetGhostSlotPayload.STREAM_CODEC,
                SetGhostSlotPayload.SetGhostSlotPayloadHandler::handle
        );

        registrar.playToServer(
                com.hmc.zenkai.feature.wishes.WishPotentialPayload.TYPE,
                com.hmc.zenkai.feature.wishes.WishPotentialPayload.STREAM_CODEC,
                com.hmc.zenkai.feature.wishes.WishPotentialPayload.Handler::handle
        );

        registrar.playToServer(
                com.hmc.zenkai.feature.wishes.WishLegendaryPayload.TYPE,
                com.hmc.zenkai.feature.wishes.WishLegendaryPayload.STREAM_CODEC,
                com.hmc.zenkai.feature.wishes.WishLegendaryPayload.Handler::handle
        );

        registrar.playToServer(
                WishImmortalPayload.TYPE,
                WishImmortalPayload.STREAM_CODEC,
                WishImmortalPayload.WishImmortalPayloadHandler::handle
        );

        registrar.playToServer(
                WishRevivePlayerPayload.TYPE,
                WishRevivePlayerPayload.STREAM_CODEC,
                WishRevivePlayerPayload.WishRevivePlayerPayloadHandler::handle
        );

        registrar.playToClient(
                SyncPlayerStatsPacket.TYPE,
                SyncPlayerStatsPacket.STREAM_CODEC,
                SyncPlayerStatsPacket::handle
        );

        // Estado del clima propio de Namek (1c): lluvia y trueno van por vanilla, esto distingue la gran tormenta.
        registrar.playToClient(
                com.hmc.zenkai.feature.namekweather.NamekWeatherPacket.TYPE,
                com.hmc.zenkai.feature.namekweather.NamekWeatherPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.namekweather.NamekWeatherPacket::handle
        );

        // Lanzamiento del despegue explosivo: lo sostiene el motor de vuelo del cliente.
        registrar.playToClient(
                com.hmc.zenkai.feature.flight.FlightLaunchPacket.TYPE,
                com.hmc.zenkai.feature.flight.FlightLaunchPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.flight.FlightLaunchPacket::handle
        );

        // Arranque, fin y bucle sonoro de las máquinas (0.7.2): solo en cada transición de encendido.
        // Medicina de genes aplicada a un animal: gesto en primera persona de quien la pone.
        registrar.playToClient(
                com.hmc.zenkai.feature.kichamber.GenesInjectionPacket.TYPE,
                com.hmc.zenkai.feature.kichamber.GenesInjectionPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.kichamber.GenesInjectionPacket::handle
        );

        registrar.playToClient(
                com.hmc.zenkai.feature.machinesound.MachineSoundPacket.TYPE,
                com.hmc.zenkai.feature.machinesound.MachineSoundPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.machinesound.MachineSoundPacket::handle
        );

        // Aviso de error arriba al centro, visible con pantallas abiertas (ZenkaiNotice, P6.1).
        registrar.playToClient(
                com.hmc.zenkai.feature.notice.NoticePacket.TYPE,
                com.hmc.zenkai.feature.notice.NoticePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.notice.NoticePacket::handle
        );

        registrar.playToClient(
                com.hmc.zenkai.feature.training.TrainingHudPacket.TYPE,
                com.hmc.zenkai.feature.training.TrainingHudPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.training.TrainingHudPacket::handle
        );

        registrar.playToClient(
                com.hmc.zenkai.feature.notice.TpGainPacket.TYPE,
                com.hmc.zenkai.feature.notice.TpGainPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.notice.TpGainPacket::handle
        );

        // Sonido con tono por encima de 2,0 (pitido de la carga del Heavy Blow, P2.5).
        registrar.playToClient(
                com.hmc.zenkai.feature.combat.UnclampedSoundPacket.TYPE,
                com.hmc.zenkai.feature.combat.UnclampedSoundPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.UnclampedSoundPacket::handle
        );

        registrar.playToClient(
                SyncPlayerFormPacket.TYPE,
                SyncPlayerFormPacket.STREAM_CODEC,
                SyncPlayerFormPacket::handle
        );

        registrar.playToClient(
                SyncPlayerVisualPacket.TYPE,
                SyncPlayerVisualPacket.STREAM_CODEC,
                SyncPlayerVisualPacket::handle
        );

        registrar.playToServer(
                SpendTpPacket.TYPE,
                SpendTpPacket.STREAM_CODEC,
                SpendTpPacket::handle);

        registrar.playToServer(RefundTpPacket.TYPE,
                RefundTpPacket.STREAM_CODEC,
                RefundTpPacket::handle);

        registrar.playToServer(SetPowerPercentPacket.TYPE,
                SetPowerPercentPacket.STREAM_CODEC,
                SetPowerPercentPacket::handle);

        registrar.playToServer(
                KiChargePacket.TYPE,
                KiChargePacket.STREAM_CODEC,
                KiChargePacket::handle);
        registrar.playToServer(
                OverdriveChargePacket.TYPE,
                OverdriveChargePacket.STREAM_CODEC,
                OverdriveChargePacket::handle);
        registrar.playToServer(
                PowerPercentPacket.TYPE,
                PowerPercentPacket.STREAM_CODEC,
                PowerPercentPacket::handle);

        registrar.playToServer(
                FlyThrustPacket.TYPE,
                FlyThrustPacket.STREAM_CODEC,
                FlyThrustPacket::handle);

        registrar.playToServer(
                ChooseRacePacket.TYPE,
                ChooseRacePacket.STREAM_CODEC,
                ChooseRacePacket::handle
        );

        registrar.playToServer(
                ChooseStylePacket.TYPE,
                ChooseStylePacket.STREAM_CODEC,
                ChooseStylePacket::handle
        );

        registrar.playToServer(
                VehicleControlPayload.TYPE,
                VehicleControlPayload.STREAM_CODEC,
                VehicleControlPayload::handle
        );

        registrar.playToServer(
                TransformHoldPacket.TYPE,
                TransformHoldPacket.STREAM_CODEC,
                TransformHoldPacket::handle
        );

        registrar.playToServer(
                UpdatePlayerVisualPacket.TYPE,
                UpdatePlayerVisualPacket.STREAM_CODEC,
                UpdatePlayerVisualPacket::handle
        );

        registrar.playToServer(
                ConfirmVillagerWishPayload.TYPE,
                ConfirmVillagerWishPayload.STREAM_CODEC,
                ConfirmVillagerWishPayload.ConfirmVillagerWishPayloadHandler::handle
        );

        registrar.playToServer(
                WishTrainingPointsPayload.TYPE,
                WishTrainingPointsPayload.STREAM_CODEC,
                WishTrainingPointsPayload.WishTrainingPointsPayloadHandler::handle
        );

        registrar.playToClient(
                SyncWishTogglesPayload.TYPE,
                SyncWishTogglesPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        ClientWishToggles.apply(payload))
        );

        registrar.playToClient(
                com.hmc.zenkai.feature.wishes.CustomWishListPayload.TYPE,
                com.hmc.zenkai.feature.wishes.CustomWishListPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.hmc.zenkai.feature.wishes.ClientCustomWishes.apply(payload))
        );

        registrar.playToServer(
                com.hmc.zenkai.feature.wishes.CustomWishPayload.TYPE,
                com.hmc.zenkai.feature.wishes.CustomWishPayload.STREAM_CODEC,
                com.hmc.zenkai.feature.wishes.CustomWishPayload::handle
        );

        registrar.playToServer(
                WishRevivePetPayload.TYPE,
                WishRevivePetPayload.STREAM_CODEC,
                WishRevivePetPayload.Handler::handle
        );

        registrar.playToServer(
                SenseKiScanPacket.TYPE,
                SenseKiScanPacket.STREAM_CODEC,
                SenseKiScanPacket::handle);
        registrar.playToClient(
                SenseKiDataPacket.TYPE,
                SenseKiDataPacket.STREAM_CODEC,
                SenseKiDataPacket::handle);

        registrar.playToServer(
                ScouterScanPacket.TYPE,
                ScouterScanPacket.STREAM_CODEC,
                ScouterScanPacket::handle);
        registrar.playToClient(
                ScouterDataPacket.TYPE,
                ScouterDataPacket.STREAM_CODEC,
                ScouterDataPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.gravity.GravityFieldSyncPacket.TYPE,
                com.hmc.zenkai.feature.gravity.GravityFieldSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.gravity.GravityFieldSyncPacket::handle);

        registrar.playToServer(
                ScouterAreaScanPacket.TYPE,
                ScouterAreaScanPacket.STREAM_CODEC,
                ScouterAreaScanPacket::handle);

        // Radar del Dragón: pulso con las esferas a la vista.
        registrar.playToClient(
                com.hmc.zenkai.feature.radar.RadarPulsePacket.TYPE,
                com.hmc.zenkai.feature.radar.RadarPulsePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.radar.RadarPulsePacket::handle);

        registrar.playToClient(
                ScouterAreaDataPacket.TYPE,
                ScouterAreaDataPacket.STREAM_CODEC,
                ScouterAreaDataPacket::handle);

        // Generador de barrera (0.7.2): lista de mobs que no se expulsan.
        registrar.playToServer(
                com.hmc.zenkai.feature.barrier.BarrierAllowPacket.TYPE,
                com.hmc.zenkai.feature.barrier.BarrierAllowPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.barrier.BarrierAllowPacket::handle);

        // Balizas de Transmisión Instantánea (0.7.2).
        registrar.playToServer(
                com.hmc.zenkai.feature.beacon.BeaconRenamePacket.TYPE,
                com.hmc.zenkai.feature.beacon.BeaconRenamePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.beacon.BeaconRenamePacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.beacon.BeaconListPacket.TYPE,
                com.hmc.zenkai.feature.beacon.BeaconListPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.beacon.BeaconListPacket::handle);
        registrar.playToServer(
                com.hmc.zenkai.feature.beacon.BeaconTeleportPacket.TYPE,
                com.hmc.zenkai.feature.beacon.BeaconTeleportPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.beacon.BeaconTeleportPacket::handle);

        // Radar de aliados del scouter (0.7.2).
        registrar.playToClient(
                com.hmc.zenkai.feature.sense.ScouterAllyDataPacket.TYPE,
                com.hmc.zenkai.feature.sense.ScouterAllyDataPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.sense.ScouterAllyDataPacket::handle);

        registrar.playToServer(
                TrainingSwingPacket.TYPE,
                TrainingSwingPacket.STREAM_CODEC,
                TrainingSwingPacket::handle);

        registrar.playToServer(
                StartShadowTrainingPacket.TYPE,
                StartShadowTrainingPacket.STREAM_CODEC,
                StartShadowTrainingPacket::handle);

        registrar.playToServer(
                ShadowPotentialRequestPacket.TYPE,
                ShadowPotentialRequestPacket.STREAM_CODEC,
                ShadowPotentialRequestPacket::handle);

        registrar.playToServer(
                MeditationSessionPacket.TYPE,
                MeditationSessionPacket.STREAM_CODEC,
                MeditationSessionPacket::handle);

        registrar.playToServer(
                StartTargetPracticePacket.TYPE,
                StartTargetPracticePacket.STREAM_CODEC,
                StartTargetPracticePacket::handle);

        // Delegado a ClientPayloadHandlers, no inline (ver el javadoc de ese archivo): toca
        // Minecraft.getInstance().screen, una clase de cliente.
        registrar.playToServer(
                TrainingInfoRequestPacket.TYPE,
                TrainingInfoRequestPacket.STREAM_CODEC,
                TrainingInfoRequestPacket::handle);

        registrar.playToClient(
                TrainingInfoPacket.TYPE,
                TrainingInfoPacket.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> ClientPayloadHandlers.onTrainingInfo(
                                payload.minigame(), payload.record(), payload.potentialTp(), payload.mindClaimed())));

        registrar.playToServer(
                TrainingFatigueRequestPacket.TYPE,
                TrainingFatigueRequestPacket.STREAM_CODEC,
                TrainingFatigueRequestPacket::handle);

        registrar.playToClient(
                TrainingFatiguePacket.TYPE,
                TrainingFatiguePacket.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> ClientPayloadHandlers.onTrainingFatigue(payload.combatEfficiency(),
                                payload.meditationEfficiency(), payload.targetPracticeEfficiency(),
                                payload.gravityEfficiency(), payload.shadowRecord(), payload.meditationRecord(),
                                payload.targetPracticeRecord())));

        registrar.playToServer(
                FlyAnimPacket.TYPE,
                FlyAnimPacket.STREAM_CODEC,
                FlyAnimPacket::handle);
        registrar.playToClient(
                FlyAnimSyncPacket.TYPE,
                FlyAnimSyncPacket.STREAM_CODEC,
                FlyAnimSyncPacket::handle);

        registrar.playToServer(
                SkillBuyPacket.TYPE,
                SkillBuyPacket.STREAM_CODEC,
                SkillBuyPacket::handle);

        // Compra de un nodo del skill tree de transformaciones (SkillTreeScreen).
        registrar.playToServer(
                com.hmc.zenkai.feature.skilltree.SkillTreeBuyPacket.TYPE,
                com.hmc.zenkai.feature.skilltree.SkillTreeBuyPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.skilltree.SkillTreeBuyPacket::handle);
        // Datos del árbol (requisitos, pistas, secretos, vías, curvas de pasivas): S2C en login y /reload.
        registrar.playToClient(
                com.hmc.zenkai.feature.skilltree.SkillTreeDataSyncPacket.TYPE,
                com.hmc.zenkai.feature.skilltree.SkillTreeDataSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.skilltree.SkillTreeDataSyncPacket::handle);

        registrar.playToServer(
                TechniquePacket.TYPE,
                TechniquePacket.STREAM_CODEC,
                TechniquePacket::handle);

        registrar.playToServer(
                KiFirePacket.TYPE,
                KiFirePacket.STREAM_CODEC,
                KiFirePacket::handle);

        registrar.playToServer(
                CombatModePacket.TYPE,
                CombatModePacket.STREAM_CODEC,
                CombatModePacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.pose.PosePacket.TYPE,
                com.hmc.zenkai.feature.pose.PosePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.pose.PosePacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.pose.PoseSyncPacket.TYPE,
                com.hmc.zenkai.feature.pose.PoseSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.pose.PoseSyncPacket::handle);

        registrar.playToServer(
                DashPacket.TYPE,
                DashPacket.STREAM_CODEC,
                DashPacket::handle);

        registrar.playToClient(
                CombatModeSyncPacket.TYPE,
                CombatModeSyncPacket.STREAM_CODEC,
                CombatModeSyncPacket::handle);

        registrar.playToClient(
                KiWeaponSyncPacket.TYPE,
                KiWeaponSyncPacket.STREAM_CODEC,
                KiWeaponSyncPacket::handle);

        registrar.playToServer(
                BlockingPacket.TYPE,
                BlockingPacket.STREAM_CODEC,
                BlockingPacket::handle);

        registrar.playToClient(
                BlockingSyncPacket.TYPE,
                BlockingSyncPacket.STREAM_CODEC,
                BlockingSyncPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.combat.BasicStrikePacket.TYPE,
                com.hmc.zenkai.feature.combat.BasicStrikePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.BasicStrikePacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.combat.BasicStrikeAnimPacket.TYPE,
                com.hmc.zenkai.feature.combat.BasicStrikeAnimPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.BasicStrikeAnimPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.combat.GrabStatePacket.TYPE,
                com.hmc.zenkai.feature.combat.GrabStatePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.GrabStatePacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.combat.GrabEscapePressPacket.TYPE,
                com.hmc.zenkai.feature.combat.GrabEscapePressPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.GrabEscapePressPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.combat.GrabSqueezePacket.TYPE,
                com.hmc.zenkai.feature.combat.GrabSqueezePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.GrabSqueezePacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.combat.GrabPulsePacket.TYPE,
                com.hmc.zenkai.feature.combat.GrabPulsePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.GrabPulsePacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.technique.SolarFlarePacket.TYPE,
                com.hmc.zenkai.feature.technique.SolarFlarePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.SolarFlarePacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.combat.StunSyncPacket.TYPE,
                com.hmc.zenkai.feature.combat.StunSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.StunSyncPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.combat.GuardSyncPacket.TYPE,
                com.hmc.zenkai.feature.combat.GuardSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.GuardSyncPacket::handle);

        registrar.playToClient(
                SkillSyncPacket.TYPE,
                SkillSyncPacket.STREAM_CODEC,
                SkillSyncPacket::handle);

        registrar.playToServer(
                PhysicalTechniquePacket.TYPE,
                PhysicalTechniquePacket.STREAM_CODEC,
                PhysicalTechniquePacket::handle);

        registrar.playToServer(
                PhysicalFirePacket.TYPE,
                PhysicalFirePacket.STREAM_CODEC,
                PhysicalFirePacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.technique.PhysicalChargePacket.TYPE,
                com.hmc.zenkai.feature.technique.PhysicalChargePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.PhysicalChargePacket::handle);

        registrar.playToServer(
                TurboPacket.TYPE,
                TurboPacket.STREAM_CODEC,
                TurboPacket::handle);

        registrar.playToClient(
                TurboSyncPacket.TYPE,
                TurboSyncPacket.STREAM_CODEC,
                TurboSyncPacket::handle);

        registrar.playToClient(
                TechniqueSyncPacket.TYPE,
                TechniqueSyncPacket.STREAM_CODEC,
                TechniqueSyncPacket::handle);

        registrar.playToServer(
                LockOnPacket.TYPE,
                LockOnPacket.STREAM_CODEC,
                LockOnPacket::handle);
        registrar.playToServer(
                com.hmc.zenkai.feature.party.PartyHudSelectionPacket.TYPE,
                com.hmc.zenkai.feature.party.PartyHudSelectionPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.party.PartyHudSelectionPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.party.PartyVitalsPacket.TYPE,
                com.hmc.zenkai.feature.party.PartyVitalsPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.party.PartyVitalsPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.sense.DamageNumberPacket.TYPE,
                com.hmc.zenkai.feature.sense.DamageNumberPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.sense.DamageNumberPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.sense.LockOnAlertPacket.TYPE,
                com.hmc.zenkai.feature.sense.LockOnAlertPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.sense.LockOnAlertPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.sense.LockTargetInfoPacket.TYPE,
                com.hmc.zenkai.feature.sense.LockTargetInfoPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.sense.LockTargetInfoPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.combat.ComboPacket.TYPE,
                com.hmc.zenkai.feature.combat.ComboPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.ComboPacket::handle);

        registrar.playToClient(
                FormSyncPacket.TYPE,
                FormSyncPacket.STREAM_CODEC,
                FormSyncPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.race.face.FaceCatalogSyncPacket.TYPE,
                com.hmc.zenkai.feature.race.face.FaceCatalogSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.face.FaceCatalogSyncPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.race.body.BodyCatalogSyncPacket.TYPE,
                com.hmc.zenkai.feature.race.body.BodyCatalogSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.body.BodyCatalogSyncPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.race.hair.HairCatalogSyncPacket.TYPE,
                com.hmc.zenkai.feature.race.hair.HairCatalogSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.hair.HairCatalogSyncPacket::handle);

        // Biblioteca de peinados importados (pestaña Pelo): añadir/quitar y la lista de vuelta.
        registrar.playToServer(
                com.hmc.zenkai.feature.race.hair.CustomHairLibraryPacket.TYPE,
                com.hmc.zenkai.feature.race.hair.CustomHairLibraryPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.hair.CustomHairLibraryPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.race.hair.CustomHairLibrarySyncPacket.TYPE,
                com.hmc.zenkai.feature.race.hair.CustomHairLibrarySyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.hair.CustomHairLibrarySyncPacket::handle);

        registrar.playToClient(
                AuraSignatureSyncPacket.TYPE,
                AuraSignatureSyncPacket.STREAM_CODEC,
                AuraSignatureSyncPacket::handle);

        registrar.playToServer(
                WheelSelectPacket.TYPE,
                WheelSelectPacket.STREAM_CODEC,
                WheelSelectPacket::handle);

        registrar.playToServer(
                KiChargeStartPacket.TYPE,
                KiChargeStartPacket.STREAM_CODEC,
                KiChargeStartPacket::handle);

        registrar.playToClient(
                KiChargeStatePacket.TYPE,
                KiChargeStatePacket.STREAM_CODEC,
                KiChargeStatePacket::handle);

        registrar.playToClient(
                RaceStatSyncPacket.TYPE,
                RaceStatSyncPacket.STREAM_CODEC,
                RaceStatSyncPacket::handle);

        registrar.playToServer(
                SkillTogglePacket.TYPE,
                SkillTogglePacket.STREAM_CODEC,
                SkillTogglePacket::handle);

        registrar.playToServer(
                SetWeightPacket.TYPE,
                SetWeightPacket.STREAM_CODEC,
                SetWeightPacket::handle);

        // Ajustes de la pantalla del Motor de Ki. El packet solo nombra KiMotorControl (sin clases de
        // Create), así se registra igual con o sin Create; sin Create nunca llega uno válido.
        registrar.playToServer(
                com.hmc.zenkai.compat.create.KiMotorActionPacket.TYPE,
                com.hmc.zenkai.compat.create.KiMotorActionPacket.STREAM_CODEC,
                com.hmc.zenkai.compat.create.KiMotorActionPacket::handle);

        // Pantalla de caras en cruz (llave, motor, tanques): un clic = siguiente/anterior modo de una cara.
        registrar.playToServer(
                com.hmc.zenkai.feature.sideconfig.SideConfigPacket.TYPE,
                com.hmc.zenkai.feature.sideconfig.SideConfigPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.sideconfig.SideConfigPacket::handle);

        // Puertos por grupo de las máquinas: la configuración al cliente (PortMachine).
        registrar.playToClient(
                com.hmc.zenkai.feature.sideconfig.PortConfigPacket.TYPE,
                com.hmc.zenkai.feature.sideconfig.PortConfigPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.sideconfig.PortConfigPacket::handle);

        // Dueño y candado de máquina (P6.2): estado para el botón de la pantalla y el clic del dueño en él.
        registrar.playToClient(
                com.hmc.zenkai.feature.machinelock.MachineLockStatePacket.TYPE,
                com.hmc.zenkai.feature.machinelock.MachineLockStatePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.machinelock.MachineLockStatePacket::handle);
        registrar.playToServer(
                com.hmc.zenkai.feature.machinelock.MachineLockCyclePacket.TYPE,
                com.hmc.zenkai.feature.machinelock.MachineLockCyclePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.machinelock.MachineLockCyclePacket::handle);

        // Gráfica histórica de la pantalla de máquina abierta (P6.4): al abrir y cada segundo, solo a quien la mira.
        registrar.playToClient(
                com.hmc.zenkai.feature.telemetry.MachineHistoryPacket.TYPE,
                com.hmc.zenkai.feature.telemetry.MachineHistoryPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.telemetry.MachineHistoryPacket::handle);

        // Telemetría del scouter (P6.3): lectura de la máquina que se mira (petición y respuesta) y avisos al dueño.
        registrar.playToServer(
                com.hmc.zenkai.feature.telemetry.MachineReadoutRequestPacket.TYPE,
                com.hmc.zenkai.feature.telemetry.MachineReadoutRequestPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.telemetry.MachineReadoutRequestPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.telemetry.MachineReadoutPacket.TYPE,
                com.hmc.zenkai.feature.telemetry.MachineReadoutPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.telemetry.MachineReadoutPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.telemetry.MachineAlertPacket.TYPE,
                com.hmc.zenkai.feature.telemetry.MachineAlertPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.telemetry.MachineAlertPacket::handle);

        registrar.playToClient(OpenNpcMarkerPayload.TYPE, OpenNpcMarkerPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openNpcMarker(payload)));

        registrar.playToServer(SaveNpcMarkerPayload.TYPE, SaveNpcMarkerPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (!(ctx.player() instanceof ServerPlayer sp)) return;
                    if (!sp.canUseGameMasterBlocks()) return;                 // creativo + permiso 2
                    if (!sp.level().isLoaded(payload.pos())) return;
                    if (sp.distanceToSqr(payload.pos().getCenter()) > 64 * 64) return;
                    if (!(sp.level().getBlockEntity(payload.pos()) instanceof NpcMarkerBlockEntity be)) return;

                    if (NpcMarkerBlockEntity.parseTypes(payload.npcType()).isEmpty()) {
                        sp.sendSystemMessage(Component.translatable(
                                "messages.zenkai.npc_marker.bad_type", payload.npcType()));
                        return;
                    }
                    be.applyFrom(payload.npcType(), payload.yaw(), payload.offX(), payload.offY(), payload.offZ(),
                            payload.respawnSeconds(), payload.count(), payload.radius(), payload.activation());
                    if (payload.respawn()) be.forceRespawn();
                }));

        registrar.playToClient(OpenRefillChestPayload.TYPE, OpenRefillChestPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openRefillChest(payload)));

        registrar.playToServer(SaveRefillChestPayload.TYPE, SaveRefillChestPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (!(ctx.player() instanceof ServerPlayer sp)) return;
                    if (!sp.canUseGameMasterBlocks()) return;                 // creativo + permiso 2
                    if (!sp.level().isLoaded(payload.pos())) return;
                    if (sp.distanceToSqr(payload.pos().getCenter()) > 64 * 64) return;
                    if (!(sp.level().getBlockEntity(payload.pos()) instanceof com.hmc.zenkai.content.blockentity.RefillChestBlockEntity be)) return;

                    ResourceLocation id = ResourceLocation.tryParse(payload.table());
                    var key = id == null ? null : net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, id);
                    // Una tabla que no existe dejaría el cofre vacío para siempre sin decir por qué.
                    if (key == null || sp.server.reloadableRegistries().getLootTable(key) == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
                        com.hmc.zenkai.feature.notice.NoticePacket.send(sp, Component.translatable("messages.zenkai.refill_chest.bad_table", payload.table()));
                        return;
                    }
                    be.configure(key, payload.ticks(), payload.perPlayer(), payload.now());
                }));

        registrar.playToClient(OpenPieceConnectorPayload.TYPE, OpenPieceConnectorPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openPieceConnector(payload)));

        registrar.playToServer(SavePieceConnectorPayload.TYPE, SavePieceConnectorPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (!(ctx.player() instanceof ServerPlayer sp)) return;
                    if (!sp.canUseGameMasterBlocks()) return;                 // creativo + permiso 2
                    if (!sp.level().isLoaded(payload.pos())) return;
                    if (sp.distanceToSqr(payload.pos().getCenter()) > 64 * 64) return;
                    if (!(sp.level().getBlockEntity(payload.pos()) instanceof PieceConnectorBlockEntity be)) return;
                    BlockState state = sp.level().getBlockState(payload.pos());
                    if (!(state.getBlock() instanceof PieceConnectorBlock)) return;

                    ResourceLocation socket = ResourceLocation.tryParse(payload.socket());
                    if (socket == null) {
                        sp.sendSystemMessage(Component.translatable(
                                "messages.zenkai.piece_connector.bad_socket", payload.socket()));
                        return;
                    }
                    be.setSocket(socket);

                    Direction facing = Direction.byName(payload.facing());
                    if (facing != null && state.getValue(PieceConnectorBlock.FACING) != facing) {
                        sp.level().setBlock(payload.pos(), state.setValue(PieceConnectorBlock.FACING, facing), 3);
                    }
                }));

        registrar.playToServer(
                ForgetSkillPacket.TYPE,
                ForgetSkillPacket.STREAM_CODEC,
                ForgetSkillPacket::handle);

        registrar.playToClient(
                ScouterUpgradeSyncPacket.TYPE,
                ScouterUpgradeSyncPacket.STREAM_CODEC,
                ScouterUpgradeSyncPacket::handle);

        registrar.playToClient(OpenMasterPayload.TYPE, OpenMasterPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openMaster(payload)));

        // La prueba del agua de Korin: abrir la pantalla del veneno (S2C) y cada pulso (C2S).
        registrar.playToClient(com.hmc.zenkai.feature.master.scene.KorinPoisonPayload.TYPE,
                com.hmc.zenkai.feature.master.scene.KorinPoisonPayload.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> com.hmc.zenkai.client.ClientPayloadHandlers.openKorinPoison(p)));
        registrar.playToServer(com.hmc.zenkai.feature.master.scene.KorinPulsePacket.TYPE,
                com.hmc.zenkai.feature.master.scene.KorinPulsePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.master.scene.KorinPulsePacket::handle);
        registrar.playToServer(MasterServicePacket.TYPE, MasterServicePacket.STREAM_CODEC,
                MasterServicePacket::handle);

        // Selector de estructuras de Kaio-sama: abrir (S2C) y pedir una (C2S).
        registrar.playToClient(com.hmc.zenkai.feature.master.KaioStructuresPayload.TYPE,
                com.hmc.zenkai.feature.master.KaioStructuresPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openKaioStructures(payload)));
        registrar.playToServer(com.hmc.zenkai.feature.master.KaioLocatePacket.TYPE,
                com.hmc.zenkai.feature.master.KaioLocatePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.master.KaioLocatePacket::handle);
        // Repasar lo ya pedido: la lista (S2C) y pedir otra vez una nota (C2S).
        registrar.playToClient(com.hmc.zenkai.feature.master.KaioRecallPayload.TYPE,
                com.hmc.zenkai.feature.master.KaioRecallPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openKaioRecall(payload)));
        registrar.playToServer(com.hmc.zenkai.feature.master.KaioRecallPacket.TYPE,
                com.hmc.zenkai.feature.master.KaioRecallPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.master.KaioRecallPacket::handle);

        registrar.playToClient(OpenRaceSelectionPayload.TYPE, OpenRaceSelectionPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(ClientPayloadHandlers::openRaceSelection));

        // Diálogo con un NPC (Yemma, maestros): abrir (S2C) y elegir opción (C2S).
        registrar.playToClient(com.hmc.zenkai.feature.dialogue.OpenDialoguePayload.TYPE,
                com.hmc.zenkai.feature.dialogue.OpenDialoguePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openDialogue(payload)));
        registrar.playToClient(com.hmc.zenkai.feature.dialogue.OpenYemmaScreenPayload.TYPE,
                com.hmc.zenkai.feature.dialogue.OpenYemmaScreenPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openYemma(payload)));
        registrar.playToServer(com.hmc.zenkai.feature.dialogue.DialogueChoicePayload.TYPE,
                com.hmc.zenkai.feature.dialogue.DialogueChoicePayload.STREAM_CODEC,
                com.hmc.zenkai.feature.dialogue.DialogueChoicePayload::handle);

        registrar.playToServer(MasterChoicePacket.TYPE, MasterChoicePacket.STREAM_CODEC, MasterChoicePacket::handle);
        registrar.playToClient(MasterChoicePayload.TYPE, MasterChoicePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openMasterChoice(payload)));

        registrar.playToClient(MasterServicesUpdatePayload.TYPE, MasterServicesUpdatePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.updateMasterServices(payload)));

        registrar.playToServer(ScouterTintPacket.TYPE, ScouterTintPacket.STREAM_CODEC,
                ScouterTintPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.action.ActionStateSyncPacket.TYPE,
                com.hmc.zenkai.feature.action.ActionStateSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.action.ActionStateSyncPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.action.ActionRejectPacket.TYPE,
                com.hmc.zenkai.feature.action.ActionRejectPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.action.ActionRejectPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.generator.GeneratorFuelSyncPacket.TYPE,
                com.hmc.zenkai.feature.generator.GeneratorFuelSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.generator.GeneratorFuelSyncPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.party.PartySyncPacket.TYPE,
                com.hmc.zenkai.feature.party.PartySyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.party.PartySyncPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.teleport.InstantTransmissionHoldPacket.TYPE,
                com.hmc.zenkai.feature.teleport.InstantTransmissionHoldPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.InstantTransmissionHoldPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.teleport.InstantTransmissionConfirmPacket.TYPE,
                com.hmc.zenkai.feature.teleport.InstantTransmissionConfirmPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.InstantTransmissionConfirmPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.teleport.InstantTransmissionSyncPacket.TYPE,
                com.hmc.zenkai.feature.teleport.InstantTransmissionSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.InstantTransmissionSyncPacket::handle);

        // Primitivas pixeladas de zenkai_vfx_effects/ (P4.1): lleva las especificaciones, sin sincronizar el registro.
        registrar.playToClient(
                com.hmc.zenkai.feature.technique.vfx.PixelPrimsPacket.TYPE,
                com.hmc.zenkai.feature.technique.vfx.PixelPrimsPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.vfx.PixelPrimsPacket::handle);

        // Estado de la carga de HEAVY_BLOW (pose y efectos de carga para quien carga y quien lo ve).
        registrar.playToClient(
                com.hmc.zenkai.feature.race.MajinMarksPacket.TYPE,
                com.hmc.zenkai.feature.race.MajinMarksPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.MajinMarksPacket::handle);
        registrar.playToServer(
                com.hmc.zenkai.feature.race.MajinMarksRequestPacket.TYPE,
                com.hmc.zenkai.feature.race.MajinMarksRequestPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.MajinMarksRequestPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.technique.MajinCastPacket.TYPE,
                com.hmc.zenkai.feature.technique.MajinCastPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.MajinCastPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.technique.HeavyChargeStatePacket.TYPE,
                com.hmc.zenkai.feature.technique.HeavyChargeStatePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.HeavyChargeStatePacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.combat.DashAnimPacket.TYPE,
                com.hmc.zenkai.feature.combat.DashAnimPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.DashAnimPacket::handle);

        // Rage Forms: la pestaña de Crónica pide su historia (C2S) y el servidor responde con la del propio jugador (S2C).
        registrar.playToServer(
                com.hmc.zenkai.feature.rage.RageChronicleRequestPacket.TYPE,
                com.hmc.zenkai.feature.rage.RageChronicleRequestPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.rage.RageChronicleRequestPacket::handle);

        // Rage Forms: el jugador cortó la presentación de su primera transformación (abrió una pantalla) -> crónica «interrumpida».
        registrar.playToServer(
                com.hmc.zenkai.feature.longtransform.LongTransformInterruptedPacket.TYPE,
                com.hmc.zenkai.feature.longtransform.LongTransformInterruptedPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.longtransform.LongTransformInterruptedPacket::handle);

        // Rage Forms: primera transformación de una forma -> el aura de ese jugador reproduce la secuencia larga (solo presentación).
        registrar.playToClient(
                com.hmc.zenkai.feature.longtransform.LongTransformPacket.TYPE,
                com.hmc.zenkai.feature.longtransform.LongTransformPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.longtransform.LongTransformPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.longtransform.LongTransformCancelPacket.TYPE,
                com.hmc.zenkai.feature.longtransform.LongTransformCancelPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.longtransform.LongTransformCancelPacket::handle);

        // Rage Forms: la opción «siempre la secuencia larga» del jugador (C2S): el servidor avisa a quienes lo ven en cada transformación suya.
        registrar.playToServer(
                com.hmc.zenkai.feature.longtransform.AlwaysLongPrefPacket.TYPE,
                com.hmc.zenkai.feature.longtransform.AlwaysLongPrefPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.longtransform.AlwaysLongPrefPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.rage.RageChronicleSyncPacket.TYPE,
                com.hmc.zenkai.feature.rage.RageChronicleSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.rage.RageChronicleSyncPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.combat.ParryPacket.TYPE,
                com.hmc.zenkai.feature.combat.ParryPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.ParryPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.combat.ParryPrefPacket.TYPE,
                com.hmc.zenkai.feature.combat.ParryPrefPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.ParryPrefPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.combat.ParryCooldownPacket.TYPE,
                com.hmc.zenkai.feature.combat.ParryCooldownPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.ParryCooldownPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.race.NamekFusionAnimPacket.TYPE,
                com.hmc.zenkai.feature.race.NamekFusionAnimPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.NamekFusionAnimPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.combat.ParryAnimPacket.TYPE,
                com.hmc.zenkai.feature.combat.ParryAnimPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.ParryAnimPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.technique.clash.ClashStartPacket.TYPE,
                com.hmc.zenkai.feature.technique.clash.ClashStartPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.clash.ClashStartPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.technique.clash.ClashRoundPacket.TYPE,
                com.hmc.zenkai.feature.technique.clash.ClashRoundPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.clash.ClashRoundPacket::handle);
        registrar.playToClient(
                com.hmc.zenkai.feature.technique.clash.ClashSurgePacket.TYPE,
                com.hmc.zenkai.feature.technique.clash.ClashSurgePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.clash.ClashSurgePacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.technique.clash.ClashComebackPacket.TYPE,
                com.hmc.zenkai.feature.technique.clash.ClashComebackPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.clash.ClashComebackPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.technique.clash.ClashResultPacket.TYPE,
                com.hmc.zenkai.feature.technique.clash.ClashResultPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.clash.ClashResultPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.technique.clash.ClashRosterPacket.TYPE,
                com.hmc.zenkai.feature.technique.clash.ClashRosterPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.clash.ClashRosterPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.technique.clash.ClashJoinPacket.TYPE,
                com.hmc.zenkai.feature.technique.clash.ClashJoinPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.clash.ClashJoinPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.technique.clash.ClashPressPacket.TYPE,
                com.hmc.zenkai.feature.technique.clash.ClashPressPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.clash.ClashPressPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.technique.SwordFxPacket.TYPE,
                com.hmc.zenkai.feature.technique.SwordFxPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.SwordFxPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.technique.KiExplosionFxPacket.TYPE,
                com.hmc.zenkai.feature.technique.KiExplosionFxPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.KiExplosionFxPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.technique.KiImpactPacket.TYPE,
                com.hmc.zenkai.feature.technique.KiImpactPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.technique.KiImpactPacket::handle);

        // Rayo de caramelo: la presa se tiñe y se encoge mientras se vuelve dulce.
        registrar.playToClient(
                com.hmc.zenkai.feature.race.CandyTurnPacket.TYPE,
                com.hmc.zenkai.feature.race.CandyTurnPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.race.CandyTurnPacket::handle);

        // P4.6/P4.7 (2026-11-27): onda de choque, fotograma de impacto y rayos del Black Flash.
        registrar.playToClient(
                com.hmc.zenkai.feature.combat.ImpactFxPacket.TYPE,
                com.hmc.zenkai.feature.combat.ImpactFxPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.combat.ImpactFxPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.skills.UiDodgeAnimPacket.TYPE,
                com.hmc.zenkai.feature.skills.UiDodgeAnimPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.skills.UiDodgeAnimPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.teleport.InstantTransmissionAnimPacket.TYPE,
                com.hmc.zenkai.feature.teleport.InstantTransmissionAnimPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.InstantTransmissionAnimPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.teleport.InstantTransmissionReleaseAnimPacket.TYPE,
                com.hmc.zenkai.feature.teleport.InstantTransmissionReleaseAnimPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.InstantTransmissionReleaseAnimPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.teleport.OpenInstantTransmissionMenuPayload.TYPE,
                com.hmc.zenkai.feature.teleport.OpenInstantTransmissionMenuPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(ClientPayloadHandlers::openInstantTransmissionMenu));

        registrar.playToServer(
                com.hmc.zenkai.feature.teleport.TeleportRequestPacket.TYPE,
                com.hmc.zenkai.feature.teleport.TeleportRequestPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.TeleportRequestPacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.teleport.GenericDimensionTeleportPacket.TYPE,
                com.hmc.zenkai.feature.teleport.GenericDimensionTeleportPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.GenericDimensionTeleportPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.teleport.InstantTransmissionBlocklistSyncPacket.TYPE,
                com.hmc.zenkai.feature.teleport.InstantTransmissionBlocklistSyncPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.InstantTransmissionBlocklistSyncPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.teleport.InstantTransmissionMenuStatePacket.TYPE,
                com.hmc.zenkai.feature.teleport.InstantTransmissionMenuStatePacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.InstantTransmissionMenuStatePacket::handle);

        registrar.playToServer(
                com.hmc.zenkai.feature.teleport.PartyTeleportRequestPacket.TYPE,
                com.hmc.zenkai.feature.teleport.PartyTeleportRequestPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.teleport.PartyTeleportRequestPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.spacepod.OpenGalacticMenuPayload.TYPE,
                com.hmc.zenkai.feature.spacepod.OpenGalacticMenuPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(ClientPayloadHandlers::openGalacticMenu));

        registrar.playToClient(
                com.hmc.zenkai.feature.capsuleship.OpenCapsuleShipPayload.TYPE,
                com.hmc.zenkai.feature.capsuleship.OpenCapsuleShipPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openCapsuleShip(payload.shipId())));
        registrar.playToServer(
                com.hmc.zenkai.feature.capsuleship.CapsuleShipActionPacket.TYPE,
                com.hmc.zenkai.feature.capsuleship.CapsuleShipActionPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.capsuleship.CapsuleShipActionPacket::handle);

        registrar.playToClient(
                com.hmc.zenkai.feature.spacepod.SpacePodTransitPayload.TYPE,
                com.hmc.zenkai.feature.spacepod.SpacePodTransitPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(ClientPayloadHandlers::startSpacePodTransit));

        registrar.playToServer(
                com.hmc.zenkai.feature.spacepod.SpacePodLaunchPacket.TYPE,
                com.hmc.zenkai.feature.spacepod.SpacePodLaunchPacket.STREAM_CODEC,
                com.hmc.zenkai.feature.spacepod.SpacePodLaunchPacket::handle);

        // Cápsulas Hoi-Poi (Fase 6): pantalla con el resumen del servidor y botón Guardar.
        registrar.playToClient(
                com.hmc.zenkai.feature.capsule.OpenCapsuleScreenPayload.TYPE,
                com.hmc.zenkai.feature.capsule.OpenCapsuleScreenPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPayloadHandlers.openCapsuleScreen(payload)));
        // P6.6: escaneo por capas al abrir una cápsula (a cada jugador que sigue el chunk; solo presentación).
        registrar.playToClient(
                com.hmc.zenkai.feature.capsule.CapsuleRevealPayload.TYPE,
                com.hmc.zenkai.feature.capsule.CapsuleRevealPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> com.hmc.zenkai.client.capsule.CapsuleRevealClient.start(payload)));
        registrar.playToServer(
                com.hmc.zenkai.feature.capsule.CapsuleArmPayload.TYPE,
                com.hmc.zenkai.feature.capsule.CapsuleArmPayload.STREAM_CODEC,
                com.hmc.zenkai.feature.capsule.CapsuleArmPayload::handle);
        // Nombre de la cápsula (campo de la cabecera de su pantalla) y Shift + rueda del control remoto.
        registrar.playToServer(
                com.hmc.zenkai.feature.capsule.CapsuleRenamePayload.TYPE,
                com.hmc.zenkai.feature.capsule.CapsuleRenamePayload.STREAM_CODEC,
                com.hmc.zenkai.feature.capsule.CapsuleRenamePayload::handle);
        registrar.playToServer(
                com.hmc.zenkai.feature.capsule.CapsuleRemoteCyclePayload.TYPE,
                com.hmc.zenkai.feature.capsule.CapsuleRemoteCyclePayload.STREAM_CODEC,
                com.hmc.zenkai.feature.capsule.CapsuleRemoteCyclePayload::handle);
    }
}