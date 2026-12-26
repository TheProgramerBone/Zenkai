package com.hmc.zenkai.network;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** Servidor → cliente: abre el editor de un cofre que se rellena, con la tabla y el plazo que cuentan ahora. */
public record OpenRefillChestPayload(BlockPos pos, String table, long ticks, boolean perPlayer) implements CustomPacketPayload {

    public static final Type<OpenRefillChestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "refill_chest_open"));

    public static final StreamCodec<FriendlyByteBuf, OpenRefillChestPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenRefillChestPayload::pos,
            ByteBufCodecs.stringUtf8(256), OpenRefillChestPayload::table,
            ByteBufCodecs.VAR_LONG, OpenRefillChestPayload::ticks,
            ByteBufCodecs.BOOL, OpenRefillChestPayload::perPlayer,
            OpenRefillChestPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }
}
