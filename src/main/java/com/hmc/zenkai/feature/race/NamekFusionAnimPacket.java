package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C: empieza o termina el gesto de la Fusión namekiana en un jugador ({@code gesture} es una de las constantes). */
public record NamekFusionAnimPacket(int entityId, int gesture) implements CustomPacketPayload {
    public static final int STOP = 0, GIVE = 1, RECEIVE = 2, FORCED = 3;

    public static final Type<NamekFusionAnimPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_fusion_anim"));

    public static final StreamCodec<FriendlyByteBuf, NamekFusionAnimPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, NamekFusionAnimPacket::entityId,
            ByteBufCodecs.VAR_INT, NamekFusionAnimPacket::gesture,
            NamekFusionAnimPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(NamekFusionAnimPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var level = Minecraft.getInstance().level;
            if (level != null && level.getEntity(pkt.entityId()) instanceof AbstractClientPlayer p) {
                ZenkaiPalAnimations.playFusion(p, pkt.gesture());
            }
        });
    }
}
