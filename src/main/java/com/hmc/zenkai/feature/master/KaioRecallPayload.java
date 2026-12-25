package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** S2C: abre la lista de lo que Kaio-sama ya apuntó en el mundo, a quien fuera. */
public record KaioRecallPayload(int entityId, List<KaioNote> notes) implements CustomPacketPayload {

    public static final Type<KaioRecallPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "kaio_recall_list"));

    public static final StreamCodec<FriendlyByteBuf, KaioRecallPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, KaioRecallPayload::entityId,
            ByteBufCodecs.collection(ArrayList::new, KaioNote.STREAM_CODEC), KaioRecallPayload::notes,
            KaioRecallPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }
}
