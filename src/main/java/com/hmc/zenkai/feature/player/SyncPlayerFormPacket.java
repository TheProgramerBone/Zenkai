package com.hmc.zenkai.feature.player;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SyncPlayerFormPacket(int entityId, CompoundTag data) implements CustomPacketPayload {

    public static final Type<SyncPlayerFormPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "sync_player_form"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SyncPlayerFormPacket> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, SyncPlayerFormPacket::entityId,
                    ByteBufCodecs.COMPOUND_TAG, SyncPlayerFormPacket::data,
                    SyncPlayerFormPacket::new
            );

    public static SyncPlayerFormPacket from(Player target) {
        var att = target.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        return new SyncPlayerFormPacket(target.getId(), att.save());
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(SyncPlayerFormPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return;

            Entity e = mc.level.getEntity(msg.entityId());
            if (!(e instanceof Player p)) return;

            var att = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
            ResourceLocation before = att.getFormId();
            att.load(msg.data());
            // Durante una secuencia larga la forma nueva se muestra en el estallido (ver ClientFormDelay).
            com.hmc.zenkai.client.longtransform.ClientFormDelay.afterLoad(p, att, before);
        });
    }
}
