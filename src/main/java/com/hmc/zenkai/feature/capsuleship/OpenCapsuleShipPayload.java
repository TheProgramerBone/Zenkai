package com.hmc.zenkai.feature.capsuleship;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** S2C: al capitán, para que abra el panel de destinos y tripulación. */
public record OpenCapsuleShipPayload(int shipId) implements CustomPacketPayload {
    public static final Type<OpenCapsuleShipPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "open_capsule_ship"));

    public static final StreamCodec<FriendlyByteBuf, OpenCapsuleShipPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> buf.writeVarInt(p.shipId()), buf -> new OpenCapsuleShipPayload(buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
