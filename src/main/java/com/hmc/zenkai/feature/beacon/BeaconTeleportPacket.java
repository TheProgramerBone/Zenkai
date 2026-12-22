package com.hmc.zenkai.feature.beacon;

import com.hmc.zenkai.feature.teleport.InstantTransmissionBlocklist;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity;
import com.hmc.zenkai.event.tick.InstantTransmissionSystem;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment;
import com.hmc.zenkai.feature.teleport.TeleportExecution;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * C2S: saltar a una baliza desde el menú de Transmisión (0.7.2). El servidor revalida cada cosa, como
 * PartyTeleportRequestPacket: menú desbloqueado, que la baliza exista y sea del jugador o de alguien de su party AHORA,
 * que tenga lente, el salto entre dimensiones si no está en el Overworld y, sobre todo, que en esa posición siga habiendo
 * esa baliza (se carga su chunk, como ya hace findSafeSpot con cualquier destino). Si ya no está, se borra del registro y
 * se avisa. El coste de ki se multiplica por el factor de la lente.
 */
public record BeaconTeleportPacket(UUID beaconId) implements CustomPacketPayload {

    public static final Type<BeaconTeleportPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "beacon_teleport"));

    public static final StreamCodec<FriendlyByteBuf, BeaconTeleportPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> buf.writeUUID(pkt.beaconId()), buf -> new BeaconTeleportPacket(buf.readUUID()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public enum Result { OK, LOCKED, UNKNOWN, NOT_ALLOWED, NO_LENS, GONE, FAILED }

    public static void handle(BeaconTeleportPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) {
                Result r = jump(sp, pkt.beaconId());
                if (r == Result.GONE) NoticePacket.send(sp, Component.translatable("messages.zenkai.transmission_beacon.gone"));
                else if (r == Result.NO_LENS) NoticePacket.send(sp, Component.translatable("messages.zenkai.transmission_beacon.no_lens"));
            }
        });
    }

    /** El salto entero, sin red. Público para los gametests. */
    public static Result jump(ServerPlayer sp, UUID id) {
        if (!SkillEffects.instantTransmissionMenuUnlocked(sp) || InstantTransmissionBlocklist.isBlocked(Level.OVERWORLD)) return Result.LOCKED;
        TransmissionBeacons reg = TransmissionBeacons.get(sp.server);
        TransmissionBeacons.Entry e = reg.get(id);
        if (e == null) return Result.UNKNOWN;
        if (!TransmissionBeacons.visibleTo(sp.server, sp, e)) return Result.NOT_ALLOWED;
        if (sp.level().dimension() != Level.OVERWORLD && !SkillEffects.instantTransmissionCrossDimensionUnlocked(sp)) {
            return Result.LOCKED;
        }
        ServerLevel ow = sp.server.overworld();
        if (!(ow.getBlockEntity(e.pos()) instanceof TransmissionBeaconBlockEntity be) || !be.beaconId().equals(id)) {
            reg.remove(id);
            return Result.GONE;
        }
        if (be.tier() < 0) return Result.NO_LENS;
        InstantTransmissionAttachment att = InstantTransmissionAttachment.get(sp);
        if (!TeleportExecution.execute(sp, att, ow, e.pos().above(), TransmissionBeacons.costFactor(be.tier()))) {
            return Result.FAILED;
        }
        InstantTransmissionSystem.syncStateIfChanged(sp, att, true);
        return Result.OK;
    }
}
