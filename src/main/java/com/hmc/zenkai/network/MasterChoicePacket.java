package com.hmc.zenkai.network;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.ItemChoiceService;
import com.hmc.zenkai.feature.master.MasterFavors;
import com.hmc.zenkai.feature.master.MasterManager;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.MasterServiceRules;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * C2S de los servicios que actúan sobre un objeto: con {@code slot} = {@link #OPEN} pide la lista de lo que vale (contesta
 * {@link MasterChoicePayload}); con otro valor, usa ese objeto. Pasa por el mismo embudo que MasterServicePacket.
 */
public record MasterChoicePacket(String masterId, int entityId, String serviceId, int slot, String curio)
        implements CustomPacketPayload {

    public static final int OPEN = -2;

    public static final Type<MasterChoicePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "master_choice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MasterChoicePacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, MasterChoicePacket::masterId,
            ByteBufCodecs.VAR_INT, MasterChoicePacket::entityId,
            ByteBufCodecs.STRING_UTF8, MasterChoicePacket::serviceId,
            ByteBufCodecs.VAR_INT, MasterChoicePacket::slot,
            ByteBufCodecs.STRING_UTF8, MasterChoicePacket::curio,
            MasterChoicePacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MasterChoicePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.level().getEntity(pkt.entityId()) instanceof ZenkaiMasterEntity master)
                    || !pkt.masterId().equals(master.masterId())
                    || !MasterManager.check(sp, pkt.masterId(), master).ok()
                    || !(master.service(pkt.serviceId()) instanceof ItemChoiceService service)
                    || !MasterServiceRules.enabled(sp, pkt.masterId(), service.id())) return;
            if (pkt.slot() == OPEN) {
                // La carta de comidas se puede mirar aunque hoy no se pueda ofrecer: usarla se revalida en use().
                if (!ItemChoiceService.VIEW_FOOD.equals(service.view()) && !service.available(sp)) return;
                PacketDistributor.sendToPlayer(sp, new MasterChoicePayload(pkt.entityId(), pkt.serviceId(),
                        service.choices(sp), ItemChoiceService.VIEW_FOOD.equals(service.view())
                        ? MasterFavors.tasted(sp) : java.util.List.of()));
                return;
            }
            if (master.refuseWhileActing(sp)) return;
            boolean[] scene = new boolean[1];
            var reply = MasterReply.capture(() -> scene[0] = com.hmc.zenkai.feature.master.scene.MasterScenes.use(
                    master, sp, service, pkt.slot(), pkt.curio()));
            if (scene[0]) return;   // la pantalla ya se cerró: contestará al terminar
            PacketDistributor.sendToPlayer(sp, new MasterServicesUpdatePayload(master.serviceEntries(sp), reply));
        });
    }
}
