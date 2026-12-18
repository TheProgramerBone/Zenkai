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
 * Shift + cargar ki al 100 % es el gesto de SOBRECARGA, no el de agacharse: mientras dura, el Shift no llega a la entrada
 * de movimiento, así que el jugador no se agacha (ni la cámara baja, ni se pone el modelo en cuclillas, ni camina lento).
 * La sobrecarga sigue leyendo la tecla física (Screen.hasShiftDown en KeyBindings), que esto no toca.
 * <p>
 * Una vez armado sigue hasta SOLTAR Shift: si se soltara antes la tecla de ki, el jugador se agacharía de golpe.
 * Volando, montado o en el agua no se toca nada, porque ahí Shift es bajar.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class OverdriveSneakGuard {
    private OverdriveSneakGuard() {}

    private static boolean latched = false;

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p)) return;
        Minecraft mc = Minecraft.getInstance();

        if (!Screen.hasShiftDown() || p.getAbilities().flying || p.isPassenger() || p.isInWater()) {
            latched = false;
            return;
        }
        if (!latched && mc.screen == null && KeyBindings.CHARGE_KI != null && KeyBindings.CHARGE_KI.isDown()) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
            latched = att.isRaceChosen() && att.getPowerPercent() >= 100;
        }
        if (latched) {
            Input in = e.getInput();
            in.shiftKeyDown = false;
        }
    }
}
