package com.hmc.zenkai.network;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Cliente → servidor: lo escrito en el editor de un cofre que se rellena. El servidor no se fía: mira permiso, distancia, bloque y
 * que la tabla exista ({@link ModNetworking}).
 *
 * @param now vaciarlo y rellenarlo en el acto, para ver el botín sin esperar el plazo
 */
public record SaveRefillChestPayload(BlockPos pos, String table, long ticks, boolean perPlayer, boolean now) implements CustomPacketPayload {

    public static final Type<SaveRefillChestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "refill_chest_save"));

    public static final StreamCodec<FriendlyByteBuf, SaveRefillChestPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SaveRefillChestPayload::pos,
            ByteBufCodecs.stringUtf8(256), SaveRefillChestPayload::table,
            ByteBufCodecs.VAR_LONG, SaveRefillChestPayload::ticks,
            ByteBufCodecs.BOOL, SaveRefillChestPayload::perPlayer,
            ByteBufCodecs.BOOL, SaveRefillChestPayload::now,
            SaveRefillChestPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }
}
