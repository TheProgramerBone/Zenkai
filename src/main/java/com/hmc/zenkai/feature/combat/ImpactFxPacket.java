package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C: un impacto grande acaba de ocurrir en ese punto (P4.6/P4.7 del plan de auditorías, 2026-11-27). Presentación pura: el
 * daño ya lo repartió el servidor. Lo arma y lo envía {@link ImpactFx#send}, que decide qué banderas recibe cada jugador:
 * <ul>
 *   <li>{@link #SHOCK}: onda de choque en pantalla, para cualquiera cerca.</li>
 *   <li>{@link #FRAME}: fotograma de impacto, SOLO para el atacante y la víctima (decisión del usuario: un tercero que mira
 *       ve la onda, pero su pantalla no parpadea por un combate ajeno).</li>
 * </ul>
 * {@code style} 1 = Black Flash: además de lo anterior, el cliente dibuja el impacto en el mundo (estrella, anillo y rayos negros con filo rojo)
 * ({@code client/fx/BlackFlashFx}) hacia {@code dir} (dirección atacante → víctima; cero si no la hay).
 */
public record ImpactFxPacket(double x, double y, double z, float radius, byte flags, byte style,
                             float dirX, float dirY, float dirZ, float smokeRadius, float density) implements CustomPacketPayload {

    public static final byte SHOCK = 1, FRAME = 2, SMOKE = 4;
    public static final byte STYLE_NORMAL = 0, STYLE_BLACK_FLASH = 1;

    public static final Type<ImpactFxPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "impact_fx"));

    public static final StreamCodec<FriendlyByteBuf, ImpactFxPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeDouble(p.x);
                buf.writeDouble(p.y);
                buf.writeDouble(p.z);
                buf.writeFloat(p.radius);
                buf.writeByte(p.flags);
                buf.writeByte(p.style);
                buf.writeFloat(p.dirX);
                buf.writeFloat(p.dirY);
                buf.writeFloat(p.dirZ);
                buf.writeFloat(p.smokeRadius);
                buf.writeFloat(p.density);
            },
            buf -> new ImpactFxPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
                    buf.readByte(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public boolean has(byte flag) { return (flags & flag) != 0; }

    public static void handle(ImpactFxPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.fx.ImpactFxClient.handle(pkt));
    }
}
