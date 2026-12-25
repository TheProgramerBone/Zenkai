package com.hmc.zenkai.network;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.master.ItemChoiceService;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** S2C: los objetos que valen para un servicio y, en la carta de Bills, las comidas que ese jugador ya le dio. */
public record MasterChoicePayload(int entityId, String serviceId, List<ItemChoiceService.Choice> choices, List<String> tasted)
        implements CustomPacketPayload {

    public static final Type<MasterChoicePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "master_choice_list"));

    private static final StreamCodec<RegistryFriendlyByteBuf, ItemChoiceService.Choice> CHOICE = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ItemChoiceService.Choice::slot,
            ByteBufCodecs.STRING_UTF8, ItemChoiceService.Choice::curio,
            ItemStack.STREAM_CODEC, ItemChoiceService.Choice::stack,
            ItemChoiceService.Choice::new);

    public static final StreamCodec<RegistryFriendlyByteBuf, MasterChoicePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MasterChoicePayload::entityId,
            ByteBufCodecs.STRING_UTF8, MasterChoicePayload::serviceId,
            ByteBufCodecs.collection(ArrayList::new, CHOICE), MasterChoicePayload::choices,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), MasterChoicePayload::tasted,
            MasterChoicePayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }
}
