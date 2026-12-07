package com.hmc.zenkai.feature.kichamber;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * S2C: la medicina de genes entró en un animal (gesto en primera persona, ver GenesInjectionFx). Lo decide el servidor:
 * el cliente no conoce los efectos de otras entidades y no sabe si el animal ya estaba vacunado o no lo necesitaba.
 */
public record GenesInjectionPacket(boolean vaccine, boolean offHand) implements CustomPacketPayload {

    public static final Type<GenesInjectionPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "genes_injection"));

    public static final StreamCodec<FriendlyByteBuf, GenesInjectionPacket> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL, GenesInjectionPacket::vaccine,
                    ByteBufCodecs.BOOL, GenesInjectionPacket::offHand,
                    GenesInjectionPacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(GenesInjectionPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.fx.GenesInjectionFx.jab(pkt.vaccine(), pkt.offHand()));
    }
}
