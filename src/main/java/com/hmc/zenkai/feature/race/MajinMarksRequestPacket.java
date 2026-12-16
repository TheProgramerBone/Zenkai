package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** C2S: el Majin tiene seleccionada la técnica y pide las marcas de las presas que ve ({@link MajinMarks}). */
public record MajinMarksRequestPacket(int tech) implements CustomPacketPayload {

    public static final Type<MajinMarksRequestPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "majin_marks_request"));

    public static final StreamCodec<FriendlyByteBuf, MajinMarksRequestPacket> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, MajinMarksRequestPacket::tech, MajinMarksRequestPacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MajinMarksRequestPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            var marks = MajinMarks.scan(sp, PhysicalTechnique.byOrdinal(pkt.tech()));
            // La lista vacía también se manda: sin ella, la última gota se quedaba hasta caducar en el cliente.
            if (marks != null) PacketDistributor.sendToPlayer(sp, MajinMarksPacket.of(marks));
        });
    }
}
