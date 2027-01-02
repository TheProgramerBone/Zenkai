package com.hmc.zenkai.feature.dialogue;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Servidor → cliente: abre la pantalla de servicios de Yemma. Lo demás (saldo, méritos, tiempos) ya llega con el sync de
 * stats; {@code canRenounce} viaja aquí porque sale de una gamerule, que el cliente no conoce. Lo que se pulsa vuelve por
 * {@link DialogueChoicePayload}.
 */
public record OpenYemmaScreenPayload(int entityId, boolean canRenounce) implements CustomPacketPayload {

    public static final Type<OpenYemmaScreenPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "yemma_screen_open"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenYemmaScreenPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenYemmaScreenPayload::entityId,
            ByteBufCodecs.BOOL, OpenYemmaScreenPayload::canRenounce,
            OpenYemmaScreenPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }
}
