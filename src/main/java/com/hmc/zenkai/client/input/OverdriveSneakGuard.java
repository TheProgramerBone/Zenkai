package com.hmc.zenkai.client.input;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/**
 * Shift + cargar ki es SOLO el gesto de sobrecarga, con cualquier % de poder (decisión del usuario, 2026-12-29): mientras dura, el
 * Shift no llega a la entrada de movimiento, así que el jugador no se agacha (ni la cámara baja, ni camina lento) y tampoco
 * baja volando, se hunde en el agua ni se desmonta.
 * La sobrecarga sigue leyendo la tecla física (Screen.hasShiftDown en KeyBindings), que esto no toca.
 * <p>
 * SOLO mientras las dos teclas están pulsadas: al soltar la de ki, Shift vuelve a agachar en el acto. Antes quedaba retenido hasta
 * soltar Shift y parecía que agacharse ya no funcionaba (reporte del usuario).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class OverdriveSneakGuard {
    private OverdriveSneakGuard() {}

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p)) return;
        Minecraft mc = Minecraft.getInstance();
        if (!Screen.hasShiftDown()) return;
        boolean charging = mc.screen == null && KeyBindings.CHARGE_KI != null && KeyBindings.CHARGE_KI.isDown()
                && PlayerStatsAttachment.get(p).isRaceChosen();
        if (charging) {
            Input in = e.getInput();
            in.shiftKeyDown = false;
        }
    }
}
