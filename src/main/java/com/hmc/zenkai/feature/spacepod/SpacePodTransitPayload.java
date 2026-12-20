package com.hmc.zenkai.feature.spacepod;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** S2C, sin datos: al piloto, poco antes del salto, para que arranque la transición de estrellas. */
public record SpacePodTransitPayload() implements CustomPacketPayload {
    public static final Type<SpacePodTransitPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "space_pod_transit"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SpacePodTransitPayload> STREAM_CODEC =
            StreamCodec.unit(new SpacePodTransitPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
