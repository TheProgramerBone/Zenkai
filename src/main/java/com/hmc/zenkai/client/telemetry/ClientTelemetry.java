package com.hmc.zenkai.client.telemetry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.overlay.ScouterClientState;
import com.hmc.zenkai.content.block.KiContainmentChamberBlock;
import com.hmc.zenkai.feature.telemetry.MachineAlertPacket;
import com.hmc.zenkai.feature.telemetry.MachineReadoutPacket;
import com.hmc.zenkai.feature.telemetry.MachineReadoutRequestPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

/**
 * Estado CLIENTE de la telemetría del scouter (P6.3).
 * - Lectura: mientras el jugador mira un bloque de Zenkai con un scouter que funciona (y sin pantalla abierta), pide la
 *   lectura cada {@link #REQUEST_INTERVAL} ticks; la respuesta solo se acepta si sigue mirando esa posición, y caduca a los
 *   {@link #STALE_TICKS} sin respuesta (el servidor calla si el bloque queda fuera de alcance o pierde el scouter).
 * - Avisos: los últimos {@link #MAX_ALERTS}, cada uno {@link #ALERT_MS} en pantalla.
 * El dibujo de ambos vive en {@code TelemetryOverlay}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ClientTelemetry {
    private ClientTelemetry() {}

    public static final int REQUEST_INTERVAL = 4;
    public static final int STALE_TICKS = 20;
    public static final int MAX_ALERTS = 3;
    public static final long ALERT_MS = 8_000L;

    @Nullable private static BlockPos target;
    @Nullable private static MachineReadoutPacket readout;
    private static int sinceRequest, sinceReply;

    /** Un aviso recibido y cuándo llegó. */
    public record Alert(MachineAlertPacket packet, long receivedMs) {}

    private static final Deque<Alert> ALERTS = new ArrayDeque<>();

    // ── Lectura ──────────────────────────────────────────────────────────────

    /** La lectura del bloque mirado, o null si no hay (o caducó). */
    @Nullable
    public static MachineReadoutPacket current() {
        return readout != null && target != null && sinceReply <= STALE_TICKS ? readout : null;
    }

    public static void readout(MachineReadoutPacket p) {
        if (target == null || !target.equals(p.pos())) return;   // respuesta de un bloque que ya no se mira
        readout = p;
        sinceReply = 0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        tickAlerts();
        BlockPos looked = lookedMachine(mc);
        if (looked == null) {
            target = null;
            readout = null;
            return;
        }
        if (!looked.equals(target)) {
            target = looked;
            readout = null;
            sinceRequest = REQUEST_INTERVAL;   // la primera petición sale ya
            sinceReply = 0;
        }
        sinceReply++;
        if (++sinceRequest >= REQUEST_INTERVAL) {
            sinceRequest = 0;
            PacketDistributor.sendToServer(new MachineReadoutRequestPacket(looked));
        }
    }

    /** Posición del bloque de Zenkai bajo la mira, si se dan las condiciones para leerlo; null si no. */
    @Nullable
    private static BlockPos lookedMachine(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.screen != null) return null;
        if (!ScouterClientState.isScouterUsable(mc)) return null;
        HitResult hr = mc.hitResult;
        if (!(hr instanceof BlockHitResult bhr) || hr.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = bhr.getBlockPos();
        BlockState st = mc.level.getBlockState(pos);
        BlockPos at = st.getBlock() instanceof KiContainmentChamberBlock ? KiContainmentChamberBlock.lowerPos(st, pos) : pos;
        BlockEntity be = mc.level.getBlockEntity(at);
        if (be == null) return null;
        ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
        return id != null && Zenkai.MOD_ID.equals(id.getNamespace()) ? pos : null;
    }

    // ── Avisos ───────────────────────────────────────────────────────────────

    public static void alert(MachineAlertPacket p) {
        ALERTS.addFirst(new Alert(p, System.currentTimeMillis()));
        while (ALERTS.size() > MAX_ALERTS) ALERTS.removeLast();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.playSound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(), 0.5f, 1.6f);
        }
    }

    /** Avisos vivos, el más nuevo primero. */
    public static Iterable<Alert> alerts() { return ALERTS; }

    private static void tickAlerts() {
        long now = System.currentTimeMillis();
        for (Iterator<Alert> it = ALERTS.iterator(); it.hasNext(); ) {
            if (now - it.next().receivedMs() > ALERT_MS) it.remove();
        }
    }

    /** Texto del aviso en el idioma del cliente: «Triturador: salida llena» + coordenadas (y dimensión si no es la tuya). */
    public static Component alertText(MachineAlertPacket p) {
        Component what = Component.translatable(p.kind().langKey());
        Minecraft mc = Minecraft.getInstance();
        BlockPos b = p.pos();
        Component where = Component.translatable("telemetry.zenkai.alert.at", b.getX(), b.getY(), b.getZ());
        if (mc.level != null && !mc.level.dimension().location().equals(p.dimension())) {
            where = Component.translatable("telemetry.zenkai.alert.at_dim", b.getX(), b.getY(), b.getZ(),
                    p.dimension().getPath());
        }
        return Component.translatable("telemetry.zenkai.alert.line", p.machine(), what, where);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        target = null;
        readout = null;
        ALERTS.clear();
    }
}
