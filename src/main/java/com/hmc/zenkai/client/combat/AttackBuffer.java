package com.hmc.zenkai.client.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.CombatModeClientState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;

/**
 * Búfer de entrada del golpe básico (P1.1 del plan de auditorías, 2026-11-26). Un clic que llega con la barra de golpe
 * de vanilla YA por encima de la mitad pero a {@link #BUFFER_TICKS} o menos de llenarse no sale en ese momento (saldría
 * flojo y reiniciaría la carga): se guarda y se lanza en el primer tick con la barra llena, como un golpe completo.
 * Así un ritmo algo adelantado ya no pierde golpes ni daño.
 *
 * EL SPAM SIGUE SIN CONTAR, y es a propósito: un clic por debajo de la mitad no se guarda y pasa como siempre (reinicia la
 * carga y no alimenta el combo, ver CombatZenkaiHooks: escala &lt; 0,5). Quien clica sin parar nunca llega a la mitad, así
 * que nunca entra en el búfer. Un segundo clic con otro ya guardado se descarta (no reinicia nada ni duplica el golpe).
 *
 * Solo en modo combate: fuera de él el ataque es el de vanilla sin tocar. El golpe guardado se relanza con
 * {@link KeyMapping#click}: pasa por el flujo normal de vanilla (startAttack, AttackEntityEvent, la animación de
 * BasicStrikeAnim y su paquete), sin reimplementar nada. Se usa ClientTickEvent.Pre porque handleKeybinds corre en el
 * MISMO tick, antes de que el jugador avance su contador: el clic se consume en ese tick con la barra ya llena.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class AttackBuffer {
    private AttackBuffer() {}

    /** Antelación máxima de un clic guardado, en ticks (100-150 ms). */
    public static final int BUFFER_TICKS = 3;
    /** Por debajo de esta carga el clic es un golpe flojo (no cuenta para el combo) y no se guarda. */
    private static final float MIN_SCALE = 0.5f;

    /** gameTime hasta el que vale el clic guardado (-1 = ninguno). */
    private static long pendingUntil = -1;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackClick(InputEvent.InteractionKeyMappingTriggered e) {
        if (!e.isAttack() || !CombatModeClientState.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        if (StunClientState.localStunned() || GrabClientState.isHeld()) return;
        // Sobre un bloque el clic es para picarlo: guardarlo cancelaría el primer golpe al bloque (y picar dispara el
        // evento cada tick). Solo se guardan golpes al aire o a una entidad.
        if (BasicStrikeAnim.aimingAtBlock(mc)) return;

        float scale = mc.player.getAttackStrengthScale(0.0f);
        if (scale >= 1.0f) return;                       // barra llena: golpe normal
        if (pendingUntil >= 0) {                          // ya hay uno guardado: este clic sobra
            e.setCanceled(true);
            e.setSwingHand(false);
            return;
        }
        if (scale < MIN_SCALE) return;                   // flojo/spam: vanilla, como siempre
        int ticksToFull = (int) Math.ceil((1.0f - scale) * mc.player.getCurrentItemAttackStrengthDelay() - 1.0e-4f);
        if (ticksToFull > BUFFER_TICKS) return;          // demasiado pronto: golpe parcial, como siempre

        e.setCanceled(true);
        e.setSwingHand(false);
        pendingUntil = mc.level.getGameTime() + BUFFER_TICKS + 1;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Pre e) {
        if (pendingUntil < 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || !CombatModeClientState.isActive()
                || StunClientState.localStunned() || mc.level.getGameTime() > pendingUntil) {
            pendingUntil = -1;
            return;
        }
        if (mc.player.getAttackStrengthScale(0.0f) < 1.0f) return;
        pendingUntil = -1;
        KeyMapping.click(mc.options.keyAttack.getKey());
    }
}
