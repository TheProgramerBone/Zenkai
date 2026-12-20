package com.hmc.zenkai.client.sound;

import com.hmc.zenkai.content.entity.misc.AbstractKintounEntity;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** Silbido de la nube: la sigue y sube de volumen y tono con la velocidad; quieta, callada. */
public class KintounWindSound extends AbstractTickableSoundInstance {
    private final AbstractKintounEntity cloud;

    public KintounWindSound(AbstractKintounEntity cloud) {
        super(ModSounds.KINTOUN_WIND.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.cloud = cloud;
        this.looping = true;
        this.delay = 0;
        this.volume = 0f;
        this.x = cloud.getX();
        this.y = cloud.getY();
        this.z = cloud.getZ();
    }

    @Override
    public boolean canStartSilent() { return true; }

    @Override
    public void tick() {
        if (cloud.isRemoved()) {
            stop();
            return;
        }
        this.x = cloud.getX();
        this.y = cloud.getY();
        this.z = cloud.getZ();
        float speed = (float) Math.min(2.0, cloud.position().subtract(cloud.xo, cloud.yo, cloud.zo).length());
        float target = speed < 0.15f ? 0f : 0.15f + speed * 0.3f;
        this.volume += (target - volume) * 0.15f;
        this.pitch += (0.9f + speed * 0.15f - pitch) * 0.15f;
    }
}
