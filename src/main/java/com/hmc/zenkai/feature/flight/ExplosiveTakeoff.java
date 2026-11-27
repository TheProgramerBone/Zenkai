package com.hmc.zenkai.feature.flight;

import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.registry.ModGameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * DESPEGUE EXPLOSIVO (P2.9 del plan de auditorías, 2026-11-26): despegar con el doble salto MIENTRAS SE CARGA KI (C).
 * Decisión del usuario: reutilizar el despegue normal en vez de una técnica nueva (ni icono, ni clip, ni JSON, ni textos),
 * como se hizo con la Evasiva para el escape de combo. Se descartó que fuera una mejora de la skill Fly que hiciera
 * explosivo CADA despegue: cráteres y escombros cada vez que se despega, también construyendo; cargar ki y despegar es un
 * gesto deliberado.
 *
 * Qué hace: la cúpula de la evasiva (empuje sin daño a los de alrededor) en los pies, un impulso hacia arriba mucho mayor
 * que el del despegue normal y, con la gamerule zenkai_enableKiGriefing, escombros: FallingBlockEntity SIN soltar ítem
 * (dropItem = false: si al caer no puede colocarse, desaparece; nunca duplica) de la capa de arriba del suelo, con tope por
 * uso y dureza máxima. Cada bloque pasa antes por un BreakEvent en nombre del jugador (protección de estructuras de Zenkai
 * y mods de protección), igual que la captura de las cápsulas. Sin gamerule, solo la cúpula y sus partículas.
 * Cuesta ki (sin enfriamiento desde el 2026-11-26, pedido del usuario); sin ki suficiente, el despegue es el normal.
 *
 * IMPULSO SOSTENIDO: el lanzamiento NO se hace con hurtMarked. Un impulso del servidor llega al cliente como «golpe recibido» y el
 * motor de vuelo suelta el control (FlightMotor.onServerImpulse), con lo que el vuelo de vanilla dejaba la vertical al 60 % por tick y
 * la subida moría en 3-4 ticks («pierde mucho momentum», reportado por el usuario). Ahora se manda FlightLaunchPacket y el motor del
 * cliente sostiene la subida {@link #LAUNCH_TICKS} ticks, frenando poco a poco desde {@link #IMPULSE} hasta un cuarto (≈ 16 bloques).
 */
public final class ExplosiveTakeoff {
    private ExplosiveTakeoff() {}

    /** Velocidad vertical inicial del lanzamiento (bloques/tick; el despegue normal es fly.takeoff_impulse, 0,55) y ticks que la
     *  sostiene el motor de vuelo del cliente, frenando hasta un cuarto. */
    public static final double IMPULSE = 1.6;
    public static final int LAUNCH_TICKS = 16;
    private static final double RADIUS = 3.5, KNOCK = 1.2;
    /** Coste en fracción del ki máximo. */
    private static final double KI_COST_FRACTION = 0.10;
    /** Escombros: radio alrededor de los pies, tope de bloques y dureza máxima (tierra, arena, piedra sí; obsidiana no). */
    private static final int DEBRIS_RADIUS = 2;
    public static final int DEBRIS_MAX = 8;
    private static final float DEBRIS_MAX_HARDNESS = 3.0f;

    /** Lo llama FlightSystem en el tick del despegue. Devuelve true si fue explosivo (si no, el despegue normal sigue). */
    public static boolean tryOnTakeoff(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isChargingKi()) return false;
        double cost = att.getEnergyMax() * KI_COST_FRACTION;
        if (att.getEnergy() < cost) return false;
        att.addKi(-cost);
        burst(sp);
        return true;
    }

    /** El efecto en sí (sin coste ni enfriamiento). Público para el gametest. */
    public static void burst(ServerPlayer sp) {
        ServerLevel lvl = sp.serverLevel();
        Vec3 feet = sp.position();
        PhysicalCombatServer.burst(sp, feet.add(0, 0.1, 0), RADIUS, KNOCK);
        if (ModGameRules.enableKiGriefing(lvl.getServer())) launchDebris(sp, lvl);
        // Sin hurtMarked (ver la clase): el servidor deja la velocidad para su propia física y el lanzamiento real lo sostiene el
        // cliente, que es quien mueve al jugador volando.
        Vec3 m = sp.getDeltaMovement();
        sp.setDeltaMovement(m.x * 0.3, IMPULSE, m.z * 0.3);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp, new FlightLaunchPacket((float) IMPULSE, LAUNCH_TICKS));
        sp.resetFallDistance();
        lvl.playSound(null, feet.x, feet.y, feet.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    private static void launchDebris(ServerPlayer sp, ServerLevel lvl) {
        BlockPos base = BlockPos.containing(sp.getX(), sp.getY() - 0.5, sp.getZ());
        List<BlockPos> cand = new ArrayList<>();
        for (int dx = -DEBRIS_RADIUS; dx <= DEBRIS_RADIUS; dx++) {
            for (int dz = -DEBRIS_RADIUS; dz <= DEBRIS_RADIUS; dz++) {
                if (dx * dx + dz * dz > DEBRIS_RADIUS * DEBRIS_RADIUS + 1) continue;
                cand.add(base.offset(dx, 0, dz));
            }
        }
        Collections.shuffle(cand, new Random(sp.getRandom().nextLong()));
        int launched = 0;
        for (BlockPos p : cand) {
            if (launched >= DEBRIS_MAX) break;
            var state = lvl.getBlockState(p);
            if (state.isAir() || lvl.getBlockEntity(p) != null || !state.getFluidState().isEmpty()) continue;
            float hardness = state.getDestroySpeed(lvl, p);
            if (hardness < 0f || hardness > DEBRIS_MAX_HARDNESS) continue;
            if (!lvl.getBlockState(p.above()).isAir()) continue;   // solo la capa de arriba: no se excava
            if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(lvl, p, state, sp)).isCanceled()) continue;
            FallingBlockEntity fb = FallingBlockEntity.fall(lvl, p, state);
            fb.dropItem = false;
            double ox = p.getX() + 0.5 - sp.getX(), oz = p.getZ() + 0.5 - sp.getZ();
            double len = Math.max(0.3, Math.sqrt(ox * ox + oz * oz));
            fb.setDeltaMovement(ox / len * 0.25, 0.55 + sp.getRandom().nextDouble() * 0.25, oz / len * 0.25);
            fb.hurtMarked = true;
            launched++;
        }
    }

}
