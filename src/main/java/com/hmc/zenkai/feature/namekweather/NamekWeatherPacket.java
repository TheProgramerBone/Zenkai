package com.hmc.zenkai.feature.namekweather;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * S2C: en qué estado está el clima de Namek. La lluvia y el trueno ya viajan con los avisos de vanilla; esto existe para lo
 * que vanilla no distingue, la gran tormenta (soles tapados, lluvia densa, viento).
 */
public record NamekWeatherPacket(NamekWeather.State state) implements CustomPacketPayload {

    public static final Type<NamekWeatherPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_weather"));

    public static final StreamCodec<FriendlyByteBuf, NamekWeatherPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> buf.writeVarInt(p.state().ordinal()),
            buf -> new NamekWeatherPacket(NamekWeather.State.byOrdinal(buf.readVarInt())));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(NamekWeatherPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.world.namek.NamekWeatherClient.accept(pkt.state()));
    }
}
