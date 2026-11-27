package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.action.ActionStateServer;
import com.hmc.zenkai.feature.action.ActionType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ralentización mientras se golpea en modo combate (P1.3 del plan de auditorías, 2026-11-26): el golpe planta los pies.
 * Antes se podía correr a velocidad completa repartiendo puñetazos, y perseguir golpeando no costaba nada. La de
 * BLOQUEAR ya existía aparte (KiCombatServer.applyBlocking, −60 %) y no se toca.
 *
 * «Golpeando» = un golpe básico en los últimos {@link #STRIKE_TICKS} (clic con carga, acierte o no: BasicStrikePacket, y
 * cualquier AttackEntityEvent en combate, que cubre los golpes con arma) o una técnica física en curso (ActionState
 * PHYSICAL, en su armado y en su recuperación). Las técnicas que imponen velocidad (embestida, estocada, picado,
 * evasiva) fijan su movimiento a mano y el modificador no les afecta.
 *
 * SE DECIDE CADA TICK a partir del estado, no se pone y se quita por eventos: así no puede quedarse puesto al morir,
 * desconectar o salir del modo combate a mitad de golpe (fallo que pedía vigilar el plan). Además es transitorio (no se
 * guarda con el jugador). Constantes y no opciones de config: números de pulido.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class AttackSlowdown {
    private AttackSlowdown() {}

    /** Fracción de velocidad que se pierde mientras se golpea. */
    public static final double SLOW = 0.35;
    /** Ticks que dura la ralentización tras un golpe básico (~ lo que dura el clip del puño, 0,3 s). */
    public static final int STRIKE_TICKS = 6;

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "attack_slow");
    private static final AttributeModifier MOD =
            new AttributeModifier(ID, -SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    /** Jugador -> gameTime del último golpe básico. */
    private static final Map<UUID, Long> LAST_STRIKE = new ConcurrentHashMap<>();

    /** Un golpe básico (lo llama BasicStrikePacket, que llega con cada clic con carga aunque no acierte). */
    public static void noteStrike(ServerPlayer sp) {
        LAST_STRIKE.put(sp.getUUID(), sp.level().getGameTime());
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp && CombatModeServerState.isActive(sp.getUUID())) noteStrike(sp);
    }

    /** ¿Debe ir ralentizado ahora? Pública para el gametest. */
    public static boolean shouldSlow(ServerPlayer sp) {
        if (!CombatModeServerState.isActive(sp.getUUID()) || !sp.isAlive()) return false;
        if (ActionStateServer.get(sp).type() == ActionType.PHYSICAL) return true;
        Long at = LAST_STRIKE.get(sp.getUUID());
        return at != null && sp.level().getGameTime() - at < STRIKE_TICKS;
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (e.getEntity() instanceof ServerPlayer sp) update(sp);
    }

    /** Pone o quita el modificador según {@link #shouldSlow}. Idempotente. */
    public static void update(ServerPlayer sp) {
        AttributeInstance speed = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        boolean want = shouldSlow(sp);
        boolean has = speed.getModifier(ID) != null;
        if (want && !has) speed.addTransientModifier(MOD);
        else if (!want && has) speed.removeModifier(ID);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        LAST_STRIKE.remove(e.getEntity().getUUID());
    }
}
