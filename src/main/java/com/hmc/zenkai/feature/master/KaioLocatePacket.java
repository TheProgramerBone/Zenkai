package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.network.MasterServicesUpdatePayload;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** C2S: la estructura elegida en el selector de Kaio-sama. Pasa por el mismo embudo que MasterServicePacket. */
public record KaioLocatePacket(int entityId, ResourceLocation dimension, ResourceLocation structure) implements CustomPacketPayload {

    public static final Type<KaioLocatePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "kaio_locate"));

    public static final StreamCodec<FriendlyByteBuf, KaioLocatePacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, KaioLocatePacket::entityId,
            ResourceLocation.STREAM_CODEC, KaioLocatePacket::dimension,
            ResourceLocation.STREAM_CODEC, KaioLocatePacket::structure,
            KaioLocatePacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(KaioLocatePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.level().getEntity(pkt.entityId()) instanceof ZenkaiMasterEntity master)
                    || !KaioStructures.MASTER.equals(master.masterId())
                    || !MasterManager.check(sp, KaioStructures.MASTER, master).ok()
                    || !MasterServiceRules.enabled(sp, KaioStructures.MASTER, KaioStructures.SERVICE)) return;
            var reply = MasterReply.capture(() -> KaioStructures.request(sp, pkt.entityId(), pkt.dimension(), pkt.structure()));
            PacketDistributor.sendToPlayer(sp, new MasterServicesUpdatePayload(master.serviceEntries(sp), reply));
        });
    }
}
