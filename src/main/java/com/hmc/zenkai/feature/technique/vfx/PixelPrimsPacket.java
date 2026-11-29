package com.hmc.zenkai.feature.technique.vfx;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * S2C (P4.1): dispara las primitivas pixeladas de un efecto de {@code zenkai_vfx_effects/}. Lleva las ESPECIFICACIONES y no solo el
 * id: así el cliente no necesita el datapack (servidor dedicado) ni un packet de sincronización del registro; son pocos bytes y
 * un disparo cada varios ticks como mucho. {@code anchorId} -1 = punto fijo; si no, la primitiva con ancla sigue a esa entidad.
 */
public record PixelPrimsPacket(List<PixelPrimSpec> specs, double x, double y, double z, float dx, float dy, float dz,
                               int rgb, int anchorId, int level) implements CustomPacketPayload {

    public static final Type<PixelPrimsPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "pixel_prims"));

    public static final StreamCodec<FriendlyByteBuf, PixelPrimsPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                PixelPrimSpec.STREAM_CODEC.apply(ByteBufCodecs.list(16)).encode(buf, p.specs);
                buf.writeDouble(p.x);
                buf.writeDouble(p.y);
                buf.writeDouble(p.z);
                buf.writeFloat(p.dx);
                buf.writeFloat(p.dy);
                buf.writeFloat(p.dz);
                buf.writeInt(p.rgb);
                buf.writeVarInt(p.anchorId + 1);
                buf.writeVarInt(p.level);
            },
            buf -> new PixelPrimsPacket(PixelPrimSpec.STREAM_CODEC.apply(ByteBufCodecs.list(16)).decode(buf),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readInt(), buf.readVarInt() - 1, buf.readVarInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PixelPrimsPacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.fx.PixelPrims.spawn(p.specs(), p.x(), p.y(), p.z(),
                p.dx(), p.dy(), p.dz(), p.rgb(), p.anchorId(), p.level()));
    }
}
