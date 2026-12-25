package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.network.MasterServicesUpdatePayload;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** C2S: pide otra vez la nota de una ubicación ya apuntada. El nombre que traiga la nota se ignora. */
public record KaioRecallPacket(int entityId, KaioNote note) implements CustomPacketPayload {

    public static final Type<KaioRecallPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "kaio_recall"));

    public static final StreamCodec<FriendlyByteBuf, KaioRecallPacket> STREAM_CODEC = StreamCodec.composite(
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT, KaioRecallPacket::entityId,
            KaioNote.STREAM_CODEC, KaioRecallPacket::note,
            KaioRecallPacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(KaioRecallPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.level().getEntity(pkt.entityId()) instanceof ZenkaiMasterEntity master)
                    || !KaioStructures.MASTER.equals(master.masterId())
                    || !MasterManager.check(sp, KaioStructures.MASTER, master).ok()
                    || !MasterServiceRules.enabled(sp, KaioStructures.MASTER, KaioStructures.RECALL)) return;
            KaioNote n = pkt.note();
            var reply = MasterReply.capture(() -> KaioStructures.recall(sp, n.dimension(), n.structure(), n.x(), n.z()));
            PacketDistributor.sendToPlayer(sp, new MasterServicesUpdatePayload(master.serviceEntries(sp), reply));
        });
    }
}
