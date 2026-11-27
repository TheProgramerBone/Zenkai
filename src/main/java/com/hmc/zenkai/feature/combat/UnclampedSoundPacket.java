package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C: un sonido posicional cuyo TONO puede pasar de 2,0 (P2.5 del plan de auditorías, 2026-11-26). Un playSound de
 * servidor lo recorta el cliente a 0,5–2,0 (SoundEngine.calculatePitch); este se reproduce en el cliente como instancia
 * propia marcada con UnclampedPitch, que el mixin SoundPitchMixin deja pasar. Lo usa el pitido de cada nivel de carga del
 * Heavy Blow, que sube de tono con el nivel. Se manda al jugador y a quien lo rastrea.
 */
public record UnclampedSoundPacket(ResourceLocation sound, double x, double y, double z, float volume, float pitch)
        implements CustomPacketPayload {

    public static final Type<UnclampedSoundPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "unclamped_sound"));

    public static final StreamCodec<FriendlyByteBuf, UnclampedSoundPacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceLocation(p.sound());
                buf.writeDouble(p.x());
                buf.writeDouble(p.y());
                buf.writeDouble(p.z());
                buf.writeFloat(p.volume());
                buf.writeFloat(p.pitch());
            },
            buf -> new UnclampedSoundPacket(buf.readResourceLocation(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readFloat(), buf.readFloat()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** Suena en la posición del jugador para él y para quien lo rastrea. */
    public static void playAt(ServerPlayer sp, SoundEvent sound, float volume, float pitch) {
        ResourceLocation id = BuiltInRegistries.SOUND_EVENT.getKey(sound);
        if (id == null) return;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp,
                new UnclampedSoundPacket(id, sp.getX(), sp.getY(), sp.getZ(), volume, pitch));
    }

    public static void handle(UnclampedSoundPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.sound.UnclampedSounds.play(pkt));
    }
}
