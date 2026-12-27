package com.hmc.zenkai.feature.master.scene;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** C2S: cómo le fue al jugador en un pulso del veneno ({@code index} -1 = lo deja). Solo vale dentro de SU prueba. */
public record KorinPulsePacket(int entityId, int index, int quality) implements CustomPacketPayload {

    public static final Type<KorinPulsePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "korin_pulse"));

    public static final StreamCodec<FriendlyByteBuf, KorinPulsePacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeVarInt(p.entityId()); buf.writeVarInt(p.index()); buf.writeByte(p.quality()); },
            buf -> new KorinPulsePacket(buf.readVarInt(), buf.readVarInt(), buf.readByte()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(KorinPulsePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.level().getEntity(pkt.entityId()) instanceof ZenkaiMasterEntity master)) return;
            var run = master.scene();
            if (run != null && run.trial != null && run.player == sp) run.trial.pulse(master, pkt.index(), pkt.quality());
        });
    }
}
