package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/** S2C: ids de las presas a la vista y sus marcas (bits de {@link MajinMarks}). */
public record MajinMarksPacket(int[] ids, byte[] bits) implements CustomPacketPayload {

    public static final Type<MajinMarksPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "majin_marks"));

    public static final StreamCodec<FriendlyByteBuf, MajinMarksPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarIntArray(p.ids);
                buf.writeByteArray(p.bits);
            },
            buf -> new MajinMarksPacket(buf.readVarIntArray(), buf.readByteArray()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static MajinMarksPacket of(Map<Integer, Integer> marks) {
        int[] ids = new int[marks.size()];
        byte[] bits = new byte[marks.size()];
        int i = 0;
        for (var e : marks.entrySet()) {
            ids[i] = e.getKey();
            bits[i++] = e.getValue().byteValue();
        }
        return new MajinMarksPacket(ids, bits);
    }

    public static void handle(MajinMarksPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.overlay.MajinMarksOverlay.receive(pkt.ids(), pkt.bits()));
    }
}
