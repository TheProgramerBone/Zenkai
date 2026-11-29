package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * S2C, al propio jugador Y a quien lo rastrea: estado de la carga de HEAVY_BLOW (nivel 0..max, o -1 = terminó). El nivel lo
 * mide SOLO el servidor (PhysicalCombatServer); antes de este packet nadie más que el servidor sabía que alguien cargaba, así
 * que los demás no veían ni la pose ni ningún efecto. Lo usan la pose de carga ({@code client/combat/HeavyChargeClient}) y
 * las primitivas de carga (P4.1). Solo presentación: el daño sigue saliendo del nivel que calcule el servidor al soltar.
 */
public record HeavyChargeStatePacket(int entityId, int level, int maxLevel) implements CustomPacketPayload {

    public static final int ENDED = -1;

    public static final Type<HeavyChargeStatePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "heavy_charge_state"));

    public static final StreamCodec<FriendlyByteBuf, HeavyChargeStatePacket> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, HeavyChargeStatePacket::entityId,
                    ByteBufCodecs.VAR_INT, HeavyChargeStatePacket::level,
                    ByteBufCodecs.VAR_INT, HeavyChargeStatePacket::maxLevel,
                    HeavyChargeStatePacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void send(ServerPlayer sp, int level, int maxLevel) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new HeavyChargeStatePacket(sp.getId(), level, maxLevel));
    }

    public static void handle(HeavyChargeStatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.combat.HeavyChargeClient.onState(
                pkt.entityId(), pkt.level(), pkt.maxLevel()));
    }
}
