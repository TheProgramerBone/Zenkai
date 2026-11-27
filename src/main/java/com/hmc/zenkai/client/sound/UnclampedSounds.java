package com.hmc.zenkai.client.sound;

import com.hmc.zenkai.feature.combat.UnclampedSoundPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundSource;

/** Cliente de UnclampedSoundPacket: un disparo posicional marcado con {@link UnclampedPitch}. */
public final class UnclampedSounds {
    private UnclampedSounds() {}

    private static final class Instance extends SimpleSoundInstance implements UnclampedPitch {
        Instance(net.minecraft.sounds.SoundEvent ev, float vol, float pitch, double x, double y, double z) {
            super(ev, SoundSource.PLAYERS, vol, pitch, SoundInstance.createUnseededRandom(), x, y, z);
        }
    }

    public static void play(UnclampedSoundPacket pkt) {
        var ev = BuiltInRegistries.SOUND_EVENT.get(pkt.sound());
        if (ev == null || Minecraft.getInstance().level == null) return;
        Minecraft.getInstance().getSoundManager().play(new Instance(ev, pkt.volume(), pkt.pitch(), pkt.x(), pkt.y(), pkt.z()));
    }
}
