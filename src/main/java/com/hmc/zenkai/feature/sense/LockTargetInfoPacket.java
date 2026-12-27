package com.hmc.zenkai.feature.sense;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.LockTargetInfoClientState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C: «la defensa del objetivo que tienes fijado» (2026-12-01). El cliente no conoce los stats de los demás, y sin la DEF no puede
 * decir cuánto daño HARÍA una técnica a ese objetivo (HUD de carga, ver {@code TechniqueHotbarOverlay}). El servidor lo manda al fijar
 * y cuando cambia (forma, bloqueo): {@link LockTargetInfoSync}. Es una ESTIMACIÓN a propósito (decisión del usuario: opción A,
 * sin consulta al servidor por tick); el golpe real lo sigue resolviendo el servidor.
 */
public record LockTargetInfoPacket(int targetId, float defense, boolean blocking, float formDivisor, boolean playerRules,
                                  com.hmc.zenkai.feature.combat.KiResistance resistance) implements CustomPacketPayload {

    public static final Type<LockTargetInfoPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "lock_target_info"));

    public static final StreamCodec<FriendlyByteBuf, LockTargetInfoPacket> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, LockTargetInfoPacket::targetId,
                    ByteBufCodecs.FLOAT, LockTargetInfoPacket::defense,
                    ByteBufCodecs.BOOL, LockTargetInfoPacket::blocking,
                    ByteBufCodecs.FLOAT, LockTargetInfoPacket::formDivisor,
                    ByteBufCodecs.BOOL, LockTargetInfoPacket::playerRules,
                    com.hmc.zenkai.feature.combat.KiResistance.STREAM_CODEC, LockTargetInfoPacket::resistance,
                    LockTargetInfoPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(LockTargetInfoPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> LockTargetInfoClientState.accept(pkt));
    }
}
