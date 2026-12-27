package com.hmc.zenkai.client.gui.screens;

/**
 * Pantallas de Training que reciben su récord y su TP potencial del servidor (respuesta a TrainingInfoRequestPacket) sin
 * reabrirse. {@code potentialTp} es -1 si no hay un techo que enseñar: el implementador oculta esa línea. Lo ganado en una
 * sesión no pasa por aquí: sale en el aviso de arriba ({@code TpGainPacket}).
 */
public interface TrainingMinigameScreen {
    void onTrainingInfoReceived(int record, int potentialTp);

    /** Solo oleadas: un bit por nivel cuya Mente de primera vez ya se cobró. */
    default void onMindClaimed(int mask) {}
}
