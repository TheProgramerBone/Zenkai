package com.hmc.zenkai.feature.capsule;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * S2C (P6.6): arranca el escaneo por capas de una cápsula que se acaba de abrir. Lleva la zona de PEGADO (esquina mínima y
 * lado), las capas con bloques y el calendario de {@link CapsuleReveal.Plan}; nada de bloques: el cliente retiene y revela
 * los que le manda el pegado normal, así lo que aparece es siempre lo real.
 */
public record CapsuleRevealPayload(BlockPos min, int side, int yFrom, int yTo, int delay, int duration, int tier)
        implements CustomPacketPayload {

    public static final Type<CapsuleRevealPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("zenkai", "capsule_reveal"));

    public static final StreamCodec<ByteBuf, CapsuleRevealPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                FriendlyByteBuf f = new FriendlyByteBuf(buf);
                f.writeBlockPos(p.min);
                f.writeVarInt(p.side);
                f.writeVarInt(p.yFrom);
                f.writeVarInt(p.yTo);
                f.writeVarInt(p.delay);
                f.writeVarInt(p.duration);
                f.writeVarInt(p.tier);
            },
            buf -> {
                FriendlyByteBuf f = new FriendlyByteBuf(buf);
                return new CapsuleRevealPayload(f.readBlockPos(), f.readVarInt(), f.readVarInt(), f.readVarInt(),
                        f.readVarInt(), f.readVarInt(), f.readVarInt());
            });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public CapsuleReveal.Plan plan() { return new CapsuleReveal.Plan(yFrom, yTo, delay, duration); }
}
