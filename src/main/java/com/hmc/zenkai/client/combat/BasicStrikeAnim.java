package com.hmc.zenkai.client.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.CombatModeClientState;
import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.combat.BasicStrikePacket;
import com.hmc.zenkai.feature.combat.GuardHands;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Animación de los golpes básicos de mano vacía, al estilo de DragonMineZ: cada clic izquierdo en modo combate
 * lanza un clip de puño o patada que alterna con un contador (puño de la mano principal, puño de la otra, puño,
 * patada de remate) y que reinicia tras un rato sin golpear.
 *
 * SOLO presentación: no toca el daño, la estamina ni el enfriamiento (eso lo siguen decidiendo el cooldown de
 * ataque de vanilla y el servidor), y no bloquea ni cancela nada. Se omite si el jugador está haciendo otra cosa
 * (técnica, bloqueo, carga, aturdido, agarrado) para no pisar su pose. El clip se anima aquí por predicción y se
 * redifunde a los demás con BasicStrikePacket / BasicStrikeAnimPacket.
 *
 * El 4.º golpe coincide con el remate del combo (combo.finisher_every) cuando la cadena va completa; si se falla algún
 * golpe el contador del cliente y la cadena real del servidor pueden desfasarse un golpe: es solo estética.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class BasicStrikeAnim {
    private BasicStrikeAnim() {}

    private static int counter;
    private static long lastSwing = -1000;

    @SubscribeEvent
    public static void onAttackClick(InputEvent.InteractionKeyMappingTriggered e) {
        if (!e.isAttack() || !CombatModeClientState.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        // Apuntando a un bloque no hay golpe de combate: picar un bloque dispara este evento en CADA tick
        // (Minecraft.continueAttack) y el clip se relanzaba a toda velocidad mientras se rompía (visto por el usuario,
        // 2026-11-27). Romper bloques en modo combate usa el brazo de vanilla.
        if (aimingAtBlock(mc)) return;
        if (!GuardHands.handsFree(mc.player)) return;
        // Un golpe flojo (pulsar antes de que el cooldown cargue) no cuenta como golpe: ni anima ni avanza el contador.
        if (mc.player.getAttackStrengthScale(0.5f) < 0.5f) return;
        if (StunClientState.localStunned() || GrabClientState.isHeld()) return;
        var action = ActionStateClient.local();
        // Agarrando sí se pega: la mano principal está libre.
        boolean grabbing = ZenkaiPalAnimations.isGrabbing(mc.player);
        if (!grabbing && (action.type() != ActionType.NONE || action.physBusy())) return;

        long now = mc.level.getGameTime();
        if (now - lastSwing > ServerConfig.comboWindowTicks()) counter = 0;
        lastSwing = now;
        int every = ServerConfig.comboFinisherEvery();
        int variant = grabbing ? 0 : every > 0 && counter % every == every - 1 ? 3 : (counter % 3 == 1 ? 1 : 0);
        counter = every > 0 ? (counter + 1) % every : counter + 1;

        ZenkaiPalAnimations.playBasicStrike(mc.player, variant);
        if (grabbing) GrabClientState.squeeze();   // antes del golpe: el servidor lo empareja con él
        if (mc.getConnection() != null) PacketDistributor.sendToServer(new BasicStrikePacket(variant));
    }

    /** La mira está sobre un bloque (no sobre aire ni sobre una entidad). Lo comparte {@link AttackBuffer}. */
    static boolean aimingAtBlock(Minecraft mc) {
        return mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
    }
}
