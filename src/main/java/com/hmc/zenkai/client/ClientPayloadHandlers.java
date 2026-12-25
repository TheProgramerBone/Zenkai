package com.hmc.zenkai.client;

import com.hmc.zenkai.client.gui.screens.GalacticMenuScreen;
import com.hmc.zenkai.client.gui.screens.InstantTransmissionMenuScreen;
import com.hmc.zenkai.client.gui.screens.MasterScreen;
import com.hmc.zenkai.client.gui.screens.NpcMarkerScreen;
import com.hmc.zenkai.client.gui.screens.PieceConnectorScreen;
import com.hmc.zenkai.client.gui.screens.ShadowResultScreen;
import com.hmc.zenkai.client.gui.screens.ShenlongWishScreen;
import com.hmc.zenkai.client.gui.screens.TrainingHubScreen;
import com.hmc.zenkai.client.gui.screens.TrainingMinigameScreen;
import com.hmc.zenkai.network.MasterServicesUpdatePayload;
import com.hmc.zenkai.network.OpenMasterPayload;
import com.hmc.zenkai.network.OpenNpcMarkerPayload;
import com.hmc.zenkai.network.OpenPieceConnectorPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Handlers de payloads que tocan clases de cliente. NUNCA referenciar desde código común
 *  fuera de un lambda de playToClient: cargaría clases de cliente en un servidor dedicado. */
public final class ClientPayloadHandlers {
    private ClientPayloadHandlers() {}

    public static void openNpcMarker(OpenNpcMarkerPayload p) {
        Minecraft.getInstance().setScreen(new NpcMarkerScreen(
                p.pos(), p.npcType(), p.yaw(), p.offX(), p.offY(), p.offZ(), p.respawnSeconds(), p.count(), p.radius(), p.activation()));
    }

    public static void openPieceConnector(OpenPieceConnectorPayload p) {
        Minecraft.getInstance().setScreen(new PieceConnectorScreen(p.pos(), p.socket(), p.facing()));
    }

    public static void openMaster(OpenMasterPayload p) {
        Minecraft.getInstance().setScreen(new MasterScreen(p.masterId(), p.entityId(), p.services()));
    }

    public static void openRaceSelection() {
        Minecraft.getInstance().setScreen(new com.hmc.zenkai.client.gui.screens.RaceSelectionScreen());
    }

    public static void openDialogue(com.hmc.zenkai.feature.dialogue.OpenDialoguePayload p) {
        Minecraft.getInstance().setScreen(new com.hmc.zenkai.client.gui.screens.DialogueScreen(p));
    }

    /** Tras un claim exitoso: refresca la lista de servicios de la pantalla YA abierta, sin
     *  reabrirla (ver MasterServicesUpdatePayload). No hace nada si la pantalla actual no es
     *  MasterScreen (se cerró entre medias) — el packet llega igual, solo se ignora. */
    public static void updateMasterServices(MasterServicesUpdatePayload p) {
        Screen current = Minecraft.getInstance().screen;
        if (current instanceof MasterScreen ms) ms.updateServices(p.services(), p.reply());
    }

    /** Como {@link #openKaioStructures}: solo desde su pantalla. */
    public static void openKaioRecall(com.hmc.zenkai.feature.master.KaioRecallPayload p) {
        if (Minecraft.getInstance().screen instanceof MasterScreen ms) {
            Minecraft.getInstance().setScreen(new com.hmc.zenkai.client.gui.screens.StructurePickerScreen(ms, p.entityId(), p.notes(), true));
        }
    }

    /** La lista llega por un clic en la pantalla del maestro: si ya se cerró, no se abre nada. */
    public static void openMasterChoice(com.hmc.zenkai.network.MasterChoicePayload p) {
        if (Minecraft.getInstance().screen instanceof MasterScreen ms) ms.openChoice(p);
    }

    /** Solo desde la pantalla de Kaio-sama: si ya se cerró, no hay a dónde volver. */
    public static void openKaioStructures(com.hmc.zenkai.feature.master.KaioStructuresPayload p) {
        if (Minecraft.getInstance().screen instanceof MasterScreen ms) {
            Minecraft.getInstance().setScreen(new com.hmc.zenkai.client.gui.screens.StructurePickerScreen(ms, p.entityId(), p.realms()));
        }
    }

    public static void openWishScreen() {
        Minecraft.getInstance().setScreen(new ShenlongWishScreen());
    }

    /** El reward real de una sesión de Meditation/Ki Target Practice, tras
     *  TrainingSessionRewardPacket. Igual que updateMasterServices: empuja el dato a la
     *  pantalla YA abierta, no hace nada si el jugador ya cerró la screen entre medias. */
    public static void onTrainingReward(int tpGranted, int record) {
        Screen current = Minecraft.getInstance().screen;
        if (current instanceof TrainingMinigameScreen tms) tms.onRewardReceived(tpGranted, record);
    }

    /** Récord + TP potencial de un minijuego de Training, tras TrainingInfoRequestPacket (ver su
     *  javadoc) — igual que onTrainingReward, empuja a la pantalla YA abierta. `minigame` no se
     *  reenvía: cada pantalla ya sabe qué minijuego es ella misma, solo le hacía falta el dato. */
    public static void onTrainingInfo(int minigame, int record, int potentialTp) {
        Screen current = Minecraft.getInstance().screen;
        if (current instanceof TrainingMinigameScreen tms) tms.onTrainingInfoReceived(record, potentialTp);
    }

    /** Resumen de una pelea de "Train with your shadow" (ver ShadowSessionResultPacket) — a
     *  diferencia de onTrainingReward/onTrainingInfo, esto SÍ abre una pantalla nueva en vez de
     *  empujar a una ya abierta: Shadow no tiene GUI propia durante el combate (pasa en el mundo
     *  con el HUD normal), así que este popup es la única forma de enseñar el resultado. */
    public static void onShadowSessionResult(int earnedTp, int record) {
        Minecraft.getInstance().setScreen(new ShadowResultScreen(earnedTp, record));
    }

    /** Eficiencia de entrenamiento actual, UNA por categoría (ver TrainingFatigueRequestPacket/
     *  TrainingCategory) — solo TrainingHubScreen la pide, empujada a ella igual que
     *  onTrainingReward/onTrainingInfo. */
    public static void onTrainingFatigue(double combatEfficiency, double meditationEfficiency,
                                          double targetPracticeEfficiency, double gravityEfficiency,
                                          int shadowRecord, int meditationRecord, int targetPracticeRecord) {
        Screen current = Minecraft.getInstance().screen;
        if (current instanceof TrainingHubScreen ths) {
            ths.onFatigueReceived(combatEfficiency, meditationEfficiency, targetPracticeEfficiency, gravityEfficiency,
                    shadowRecord, meditationRecord, targetPracticeRecord);
        }
    }

    public static void openInstantTransmissionMenu() {
        // El hold de TAB terminó en menú, no en blink — resuelve la espera de animación con un
        // corte en seco (no hay "teletransportación" que bajar el brazo suavemente aquí).
        ClientZenkaiPalTick.onInstantTransmissionMenuOpened();
        Minecraft.getInstance().setScreen(new InstantTransmissionMenuScreen());
    }

    /** Click derecho estando ya montado en la SpacePod (ver SpacePodEntity.mobInteract). */
    public static void startSpacePodTransit() {
        com.hmc.zenkai.client.fx.SpacePodTransitOverlay.start();
    }

    public static void openGalacticMenu() {
        Minecraft.getInstance().setScreen(new GalacticMenuScreen());
    }

    /** Pantalla de una cápsula Hoi-Poi colocada (Fase 6), con el resumen que calculó el servidor. */
    public static void openCapsuleScreen(com.hmc.zenkai.feature.capsule.OpenCapsuleScreenPayload payload) {
        Minecraft.getInstance().setScreen(new com.hmc.zenkai.client.gui.screens.CapsuleScreen(payload));
    }
}