package com.hmc.zenkai.client.sound;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.KiChargeClientState;
import com.hmc.zenkai.client.combat.GrabClientState;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.TechniqueAssets;
import com.hmc.zenkai.feature.technique.clash.ClashDetection;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/**
 * Sonidos SOSTENIDOS del ki y del agarre: carga (arranque + bucle + aviso de lleno), chorro del haz, choque y forcejeo. Van en el
 * cliente porque tienen que seguir a una entidad y callarse a tiempo; un playSound del servidor se queda donde nació y no se puede
 * cortar (el arranque del Kamehameha dura 5 s y seguiría sonando tras el disparo). Lo que decide si suenan es estado ya sincronizado.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class KiSounds {
    private KiSounds() {}

    /** Ticks de carga antes de que entre el bucle bajo el arranque. */
    private static final int LOOP_AFTER = 14;
    /** Por debajo de esta carga no se avisa de «lleno»: en un Blast sonaría en cada disparo. */
    private static final int FULL_MIN_TICKS = 20;

    private static final List<KiProjectileEntity> SHOTS = new ArrayList<>();
    private static final List<Follow> LIVE = new ArrayList<>();
    /** Carga de la que ya se dio el aviso de lleno, por entidad. */
    private static final Map<Integer, KiChargeClientState.Charge> FULL = new HashMap<>();

    /** Desde KiChargeClientState.accept: alguien (jugador o NPC) empieza a cargar. */
    public static void chargeStarted(int entityId, String sound, KiChargeClientState.Charge charge) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : mc.level.getEntity(entityId);
        if (e == null) return;
        BooleanSupplier on = () -> KiChargeClientState.of(entityId) == charge;
        SoundEvent start = sound.isEmpty() ? null : TechniqueAssets.soundOf(ResourceLocation.tryParse(sound));
        if (start != null) play(new Follow(start, e, false, on, () -> 1.0, () -> 1.0));
        if (KiCombatServer.chargeTicksFor(charge.type(), charge.size()) < FULL_MIN_TICKS) return;
        play(new Follow(ModSounds.KI_HOLD_LOOP.get(), e, true, on,
                () -> now() - charge.startTick() < LOOP_AFTER ? 0.0 : 0.45,
                () -> 0.9 + 0.25 * KiChargeClientState.progress(charge, now())));
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        // El tipo de técnica llega en el paquete siguiente al de aparición: se mira en el tick.
        if (e.getLevel().isClientSide() && e.getEntity() instanceof KiProjectileEntity k) SHOTS.add(k);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            SHOTS.clear();
            LIVE.clear();
            FULL.clear();
            return;
        }
        if (mc.isPaused()) return;
        LIVE.removeIf(Follow::isStopped);

        SHOTS.removeIf(k -> k.isRemoved() || k.level() != mc.level);
        for (KiProjectileEntity k : SHOTS) {
            if (k.isFrozen()) continue;
            if (k.isClashHeld()) {
                if (hushed(mc, k)) continue;
                // Un choque tiene un haz por participante: un solo bucle.
                if (!near(ModSounds.CLASH_LOOP.get(), k.position(), 8.0)) {
                    // Más agudo cuanto más cerca de romperse está el equilibrio.
                    var orbs = mc.level.getEntitiesOfClass(com.hmc.zenkai.content.entity.technique.ClashOrbEntity.class,
                            k.getBoundingBox().inflate(8.0));
                    var orb = orbs.isEmpty() ? null : orbs.get(0);
                    play(new Follow(ModSounds.CLASH_LOOP.get(), k, true, () -> k.isClashHeld() && (orb == null || orb.resolvedAt() < 0), () -> 1.0,
                            () -> orb == null ? 1.0 : 0.95 + 0.35 * Math.abs(orb.ground())));
                }
            } else if (k.tickCount > 1 && ClashDetection.isBeam(k.techniqueType()) && !follows(ModSounds.KI_BEAM_LOOP.get(), k)) {
                play(new Follow(ModSounds.KI_BEAM_LOOP.get(), k, true, () -> !k.isClashHeld(), () -> 0.7,
                        () -> 1.1 - 0.05 * k.size()));
            }
        }

        FULL.keySet().removeIf(id -> KiChargeClientState.of(id) != FULL.get(id));
        for (int id : KiChargeClientState.activeIds()) {
            KiChargeClientState.Charge c = KiChargeClientState.of(id);
            Entity who = mc.level.getEntity(id);
            if (c == null || who == null || FULL.containsKey(id) || KiChargeClientState.progress(c, now()) < 1f) continue;
            FULL.put(id, c);
            if (KiCombatServer.chargeTicksFor(c.type(), c.size()) >= FULL_MIN_TICKS) {
                play(new Follow(ModSounds.KI_HOLD_FULL.get(), who, false, () -> true, () -> 0.7, () -> 1.0));
            }
        }

        SoundEvent grab = ModSounds.GRAB_LOOP.get();
        for (AbstractClientPlayer p : mc.level.players()) {
            if (ZenkaiPalAnimations.isGrabbing(p) && !follows(grab, p)) {
                play(new Follow(grab, p, true, () -> ZenkaiPalAnimations.isGrabbing(p), () -> 0.6, () -> 1.0));
            }
        }
        // Sujeto por un mob (el cangrejo): nadie más lleva el bucle.
        if (GrabClientState.isHeld() && !near(grab, mc.player.position(), 5.0)) {
            play(new Follow(grab, mc.player, true, GrabClientState::isHeld, () -> 0.6, () -> 1.0));
        }
    }

    private static long now() {
        var level = Minecraft.getInstance().level;
        return level == null ? 0L : level.getGameTime();
    }

    /** Un choque ya resuelto se calla: el estallido suena sobre ese silencio. */
    private static boolean hushed(Minecraft mc, KiProjectileEntity k) {
        for (var o : mc.level.getEntitiesOfClass(com.hmc.zenkai.content.entity.technique.ClashOrbEntity.class, k.getBoundingBox().inflate(8.0))) {
            if (o.resolvedAt() >= 0) return true;
        }
        return false;
    }

    private static boolean follows(SoundEvent s, Entity e) {
        for (Follow f : LIVE) if (f.event == s && f.entity == e) return true;
        return false;
    }

    private static boolean near(SoundEvent s, Vec3 at, double reach) {
        for (Follow f : LIVE) if (f.event == s && f.on.getAsBoolean() && f.entity.position().closerThan(at, reach)) return true;
        return false;
    }

    private static void play(Follow f) {
        if (f.looping()) LIVE.add(f);
        Minecraft.getInstance().getSoundManager().play(f);
    }

    /** Sonido pegado a una entidad: la sigue, entra y sale con rampa, y se calla cuando su condición deja de cumplirse. */
    private static final class Follow extends AbstractTickableSoundInstance {
        private static final float FADE_OUT = 0.2f, FADE_OUT_CLASH = 0.5f;

        private final SoundEvent event;
        private final Entity entity;
        private final BooleanSupplier on;
        private final DoubleSupplier targetVolume, targetPitch;

        Follow(SoundEvent event, Entity entity, boolean loop, BooleanSupplier on, DoubleSupplier volume, DoubleSupplier pitch) {
            super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.event = event;
            this.entity = entity;
            this.on = on;
            this.targetVolume = volume;
            this.targetPitch = pitch;
            this.looping = loop;
            this.delay = 0;
            this.volume = loop ? 0f : (float) volume.getAsDouble();
            this.pitch = (float) pitch.getAsDouble();
            follow();
        }

        boolean looping() { return looping; }

        private void follow() {
            this.x = entity.getX();
            this.y = entity.getY() + entity.getBbHeight() * 0.5;
            this.z = entity.getZ();
        }

        /** Los bucles entran desde 0 y el motor descarta lo que nace mudo. */
        @Override
        public boolean canStartSilent() { return true; }

        @Override
        public void tick() {
            if (entity.level() != Minecraft.getInstance().level) { stop(); return; }
            if (entity.isRemoved() || !on.getAsBoolean()) {
                volume -= event == ModSounds.CLASH_LOOP.get() ? FADE_OUT_CLASH : FADE_OUT;
                if (volume <= 0.01f) stop();
                return;
            }
            follow();
            volume = Mth.lerp(0.35f, volume, (float) targetVolume.getAsDouble());
            pitch = Mth.lerp(0.2f, pitch, (float) targetPitch.getAsDouble());
        }
    }
}
