package com.hmc.zenkai.feature.master.scene;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** S2C: ya tienes el frasco; abre la pantalla del veneno con estos pulsos. */
public record KorinPoisonPayload(int entityId, long seed) implements CustomPacketPayload {

    public static final Type<KorinPoisonPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "korin_poison"));

    public static final StreamCodec<FriendlyByteBuf, KorinPoisonPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeVarInt(p.entityId()); buf.writeLong(p.seed()); },
            buf -> new KorinPoisonPayload(buf.readVarInt(), buf.readLong()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }
}
