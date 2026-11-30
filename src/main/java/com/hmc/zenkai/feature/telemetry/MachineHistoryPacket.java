package com.hmc.zenkai.feature.telemetry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * S2C: la gráfica histórica de la máquina cuya pantalla tiene abierta el jugador (P6.4). Va por packet propio y no por el
 * ContainerData del menú porque este manda SHORTS (ver «ContainerData manda shorts» en config-y-red.md): 100 muestras de
 * 32 bits por canal serían 200 huecos más, y la cámara de contención puede pasar de 65 535 mB/s.
 *
 * {@code containerId} ata el packet a la pantalla: si el jugador ya cerró ese menú (o abrió otro) se ignora. Al leer se
 * acotan los canales y el largo: un packet malformado no puede reservar arrays enormes en el cliente.
 */
public record MachineHistoryPacket(int containerId, int[][] series) implements CustomPacketPayload {

    public static final Type<MachineHistoryPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "machine_history"));

    private static final int MAX_CHANNELS = 4;

    public static final StreamCodec<FriendlyByteBuf, MachineHistoryPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.containerId());
                buf.writeVarInt(p.series().length);
                for (int[] s : p.series()) {
                    for (int i = 0; i < MachineHistory.SAMPLES; i++) buf.writeVarInt(i < s.length ? Math.max(0, s[i]) : 0);
                }
            },
            buf -> {
                int id = buf.readVarInt();
                int n = buf.readVarInt();
                if (n < 0 || n > MAX_CHANNELS) throw new IllegalArgumentException("canales fuera de rango: " + n);
                int[][] series = new int[n][MachineHistory.SAMPLES];
                for (int c = 0; c < n; c++) {
                    for (int i = 0; i < MachineHistory.SAMPLES; i++) series[c][i] = buf.readVarInt();
                }
                return new MachineHistoryPacket(id, series);
            });

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MachineHistoryPacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var menu = ctx.player().containerMenu;
            if (menu.containerId == p.containerId() && menu instanceof MachineHistory.Viewer v) v.acceptHistory(p.series());
        });
    }
}
