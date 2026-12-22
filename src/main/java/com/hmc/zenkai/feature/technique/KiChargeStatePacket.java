package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.KiChargeClientState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C: "este jugador está cargando ESTA técnica". Va a los que le ven (trackers) y a él.
 * Lleva el ASPECTO, no una referencia al slot: los demás clientes no tienen las técnicas
 * ajenas, así que sin color/tamaño/tipo/set de animación no podrían dibujar nada. Es el mismo
 * criterio que el aura: lo derivado viaja resuelto.
 * plPct: escala visual por PL del tirador en % (100..150, KiCombatServer.powerVisualPct); solo la lee el render de la bola.
 * sound: sonido de arranque de la carga (vacío = ninguno). delay: ticks que tarda en empezar (guardar lo que se lleva).
 * El animSet es la representación común entre ActionState.visual, la animación de PAL y el origen de la bola; el cliente resuelve el origen con TechniqueAnimSet.
 */
public record KiChargeStatePacket(int playerId, boolean charging, int rgb, int size,
                                  int typeOrdinal, int animSet, int rgb2, int plPct,
                                  String sound, int delay)
        implements CustomPacketPayload {

    /** Sin sonido ni espera: fin de carga y bancos de pruebas. */
    public KiChargeStatePacket(int playerId, boolean charging, int rgb, int size, int typeOrdinal, int animSet, int rgb2, int plPct) {
        this(playerId, charging, rgb, size, typeOrdinal, animSet, rgb2, plPct, "", 0);
    }

    public static final Type<KiChargeStatePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "ki_charge_state"));

    public static final StreamCodec<FriendlyByteBuf, KiChargeStatePacket> STREAM_CODEC =
            StreamCodec.of(
                    (buf, pkt) -> {
                        buf.writeVarInt(pkt.playerId());
                        buf.writeBoolean(pkt.charging());
                        buf.writeInt(pkt.rgb());
                        buf.writeVarInt(pkt.size());
                        buf.writeVarInt(pkt.typeOrdinal());
                        buf.writeVarInt(pkt.animSet());
                        buf.writeInt(pkt.rgb2());
                        buf.writeVarInt(pkt.plPct());
                        buf.writeUtf(pkt.sound(), 64);
                        buf.writeVarInt(pkt.delay());
                    },
                    buf -> new KiChargeStatePacket(buf.readVarInt(), buf.readBoolean(),
                            buf.readInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                            buf.readInt(), buf.readVarInt(), buf.readUtf(64), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(KiChargeStatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> KiChargeClientState.accept(pkt));
    }
}