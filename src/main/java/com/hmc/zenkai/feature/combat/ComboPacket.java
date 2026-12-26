package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.ComboClientState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C: golpes seguidos que lleva el jugador (0 = cadena rota). Lo manda {@link ComboTracker} con cada golpe. */
public record ComboPacket(int hits) implements CustomPacketPayload {

    public static final Type<ComboPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "combo"));

    public static final StreamCodec<FriendlyByteBuf, ComboPacket> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ComboPacket::hits, ComboPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ComboPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ComboClientState.accept(pkt.hits()));
    }
}
