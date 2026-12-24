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

/** S2C: abre el selector de estructuras de Kaio-sama. Las de cada dimensión solo las conoce el servidor. */
public record KaioStructuresPayload(int entityId, List<KaioStructures.Realm> realms) implements CustomPacketPayload {

    public static final Type<KaioStructuresPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "kaio_structures"));

    private static final StreamCodec<FriendlyByteBuf, KaioStructures.Realm> REALM = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, KaioStructures.Realm::dimension,
            ByteBufCodecs.collection(ArrayList::new, ResourceLocation.STREAM_CODEC), KaioStructures.Realm::structures,
            KaioStructures.Realm::new);

    public static final StreamCodec<FriendlyByteBuf, KaioStructuresPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, KaioStructuresPayload::entityId,
            ByteBufCodecs.collection(ArrayList::new, REALM), KaioStructuresPayload::realms,
            KaioStructuresPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }
}
