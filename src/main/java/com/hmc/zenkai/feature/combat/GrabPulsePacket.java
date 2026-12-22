package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.combat.GrabBodyFx;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C a quien ve al agarrado: sus tirones y el vuelo cuando lo lanzan. Solo presentación (GrabBodyFx). */
public record GrabPulsePacket(int victimId, int grabberId, int kind) implements CustomPacketPayload {

    /** Falló el tirón, acertó, sale lanzado, terminó el vuelo. */
    public static final int FAIL = 0, HIT = 1, THROWN = 2, LANDED = 3;

    public static final Type<GrabPulsePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "grab_pulse"));

    public static final StreamCodec<FriendlyByteBuf, GrabPulsePacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GrabPulsePacket::victimId,
            ByteBufCodecs.VAR_INT, GrabPulsePacket::grabberId,
            ByteBufCodecs.VAR_INT, GrabPulsePacket::kind, GrabPulsePacket::new);

    public static void send(LivingEntity victim, int grabberId, int kind) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(victim, new GrabPulsePacket(victim.getId(), grabberId, kind));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(GrabPulsePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> GrabBodyFx.accept(pkt));
    }
}
