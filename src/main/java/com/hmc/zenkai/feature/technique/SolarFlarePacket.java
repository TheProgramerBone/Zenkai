package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C a quienes ven al lanzador: el estallido en su cara y a quién cegó. Al cegado se le vela la pantalla y pierde el fijado
 *  (el servidor ya lo soltó); a los demás se les ven estrellas sobre la cabeza. */
public record SolarFlarePacket(int casterId, java.util.List<Integer> blinded) implements CustomPacketPayload {
    public static final Type<SolarFlarePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "solar_flare"));
    public static final StreamCodec<FriendlyByteBuf, SolarFlarePacket> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, SolarFlarePacket::casterId,
                    ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), SolarFlarePacket::blinded, SolarFlarePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(SolarFlarePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.fx.SolarFlareVeil.accept(pkt.casterId(), pkt.blinded()));
    }
}
