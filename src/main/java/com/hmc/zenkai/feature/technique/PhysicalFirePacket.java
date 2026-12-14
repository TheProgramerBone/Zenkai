package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** C2S: ejecutar la física de la posición seleccionada. El servidor revalida. */
public record PhysicalFirePacket(int tech) implements CustomPacketPayload {

    public static final Type<PhysicalFirePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "physical_fire"));

    public static final StreamCodec<FriendlyByteBuf, PhysicalFirePacket> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, PhysicalFirePacket::tech,
                    PhysicalFirePacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PhysicalFirePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            PhysicalTechnique t = PhysicalTechnique.byOrdinal(pkt.tech());
            com.hmc.zenkai.feature.action.ActionResolver.firePhysical(sp, t);
            // Un HEAVY_BLOW rechazado (recarga, estamina...) no consume la carga: se cierra aquí para que los demás no vean
            // la pose de carga colgada (el golpe aceptado ya la consumió en execute).
            if ((t == PhysicalTechnique.HEAVY_BLOW || t.chargesRange()) && PhysicalCombatServer.isCharging(sp)) {
                PhysicalCombatServer.cancelCharge(sp);
            }
        });
    }
}