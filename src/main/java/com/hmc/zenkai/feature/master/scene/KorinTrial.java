package com.hmc.zenkai.feature.master.scene;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * La prueba del Agua Ultra Divina, en dos fases y decidida en el servidor. Primero hay que quitarle el frasco a Korin: clic
 * derecho sobre él cuando de verdad lo ofrece (a veces solo amaga). Después se aguanta el veneno: el cliente lleva los pulsos
 * ({@link KorinPulses} da los mismos tiempos a los dos lados) y el servidor solo acepta cada uno en orden y a su hora.
 * El servicio (y su única vez) se gasta solo al superar las dos; fallar no gasta nada.
 */
public final class KorinTrial {

    /** Atrapadas que hacen falta, y fallos que aguanta Korin antes de guardarse el frasco. */
    public static final int CATCHES = 3, MISSES = 3;
    /** Ticks que el frasco queda a tu alcance en cada atrapada: cada vez menos. */
    private static final int[] WINDOW = {16, 13, 10};
    /** Margen para un clic que sale a tiempo y llega un poco tarde. */
    private static final int LATE = 4;
    private static final int TAKE_TICKS = 30, FEINT_TICKS = 14, YIELD_TICKS = 30;

    private enum Phase { TAKE, WAIT, OFFER, FEINT, POISON, YIELD }

    private final ServerPlayer player;
    private final MasterService service;
    private Phase phase = Phase.TAKE;
    private int left = TAKE_TICKS, catches, misses, cooldown, late;

    private KorinPulses pulses;
    private int elapsed, next, score, fails;

    private KorinTrial(ServerPlayer player, MasterService service) {
        this.player = player;
        this.service = service;
    }

    /** Pulsos del veneno ya juzgados. */
    public int pulsesDone() { return next; }

    static void start(ZenkaiMasterEntity master, ServerPlayer sp, MasterService service) {
        sp.connection.send(new ClientboundContainerClosePacket(0));
        var run = new MasterScenes.Running(MasterScene.KORIN_TAKE, sp, p -> {}, p -> {});
        run.trial = new KorinTrial(sp, service);
        master.startScene(run, new ItemStack(Items.DECORATED_POT));
        master.setTrialPlayer(sp.getId());
        MasterReply.say(sp, "korin", Component.translatable("messages.zenkai.korin.trial.start").withStyle(ChatFormatting.YELLOW));
    }

    /** Un tick; true cuando la escena termina. */
    boolean tick(ZenkaiMasterEntity master) {
        if (cooldown > 0) cooldown--;
        if (late > 0) late--;
        if (phase == Phase.POISON) return poisonTick(master);
        if (--left > 0) return false;
        switch (phase) {
            case TAKE, FEINT -> {
                // Tras un amago el brazo ya está recogido: quedarse en su clip evita que el frasco dé un salto.
                if (phase == Phase.TAKE) master.setSceneClip(MasterScene.KORIN_IDLE);
                waitNext(master);
            }
            case WAIT -> {
                if (master.getRandom().nextFloat() < 0.4f) feint(master);
                else offer(master);
            }
            case OFFER -> {
                late = LATE;
                miss(master);
            }
            case YIELD -> { return true; }
            default -> {}
        }
        return false;
    }

    private void waitNext(ZenkaiMasterEntity master) {
        RandomSource random = master.getRandom();
        phase = Phase.WAIT;
        left = 16 + random.nextInt(22);
    }

    private void offer(ZenkaiMasterEntity master) {
        phase = Phase.OFFER;
        left = WINDOW[Math.min(catches, WINDOW.length - 1)];
        master.setSceneClip(MasterScene.KORIN_OFFER);
    }

    private void feint(ZenkaiMasterEntity master) {
        phase = Phase.FEINT;
        left = FEINT_TICKS;
        // Dos amagos seguidos: el segundo tiene que arrancar de nuevo el mismo clip.
        master.setSceneClip(MasterScene.byClip(master.sceneClip()) == MasterScene.KORIN_FEINT
                ? MasterScene.KORIN_FEINT_AGAIN : MasterScene.KORIN_FEINT);
        sound(master, SoundEvents.CAT_PURREOW, 0.5f, 1.4f);
    }

    /** El jugador intenta agarrar el frasco. */
    public void grab(ZenkaiMasterEntity master) {
        if (cooldown > 0 || phase == Phase.TAKE || phase == Phase.POISON || phase == Phase.YIELD) return;
        cooldown = 10;
        master.countTrialGrab();
        boolean inTime = phase == Phase.OFFER;
        if (!inTime && late > 0) {
            // El frasco acababa de retirarse y ya se había contado como fallo: se devuelve.
            misses--;
            inTime = true;
        }
        late = 0;
        if (!inTime) {
            miss(master);
            return;
        }
        catches++;
        sound(master, SoundEvents.ITEM_PICKUP, 1.0f, 0.8f + 0.2f * catches);
        if (catches >= CATCHES) {
            startPoison(master);
            return;
        }
        count("messages.zenkai.korin.trial.catch", catches, CATCHES, ChatFormatting.GREEN);
        master.setSceneClip(MasterScene.KORIN_AWAY);
        waitNext(master);
    }

    private void miss(ZenkaiMasterEntity master) {
        misses++;
        sound(master, SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f, 1.5f);
        if (misses >= MISSES) {
            MasterReply.say(player, "korin", Component.translatable("messages.zenkai.korin.trial.kept").withStyle(ChatFormatting.RED));
            phase = Phase.YIELD;
            left = YIELD_TICKS;
            master.setSceneClip(MasterScene.KORIN_YIELD);
            return;
        }
        count("messages.zenkai.korin.trial.miss", misses, MISSES, ChatFormatting.RED);
        if (phase == Phase.OFFER) {
            master.setSceneClip(MasterScene.KORIN_AWAY);
            waitNext(master);
        }
    }

    private void count(String key, int n, int of, ChatFormatting color) {
        player.displayClientMessage(Component.translatable(key, ZenkaiNumbers.screen((long) n), ZenkaiNumbers.screen((long) of))
                .withStyle(color), true);
    }

    private void startPoison(ZenkaiMasterEntity master) {
        phase = Phase.POISON;
        long seed = master.getRandom().nextLong();
        pulses = new KorinPulses(seed);
        elapsed = next = score = fails = 0;
        master.setSceneItem(ItemStack.EMPTY);
        master.setSceneClip(MasterScene.KORIN_WATCH);
        sound(master, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 1.1f);
        sound(master, SoundEvents.GENERIC_DRINK, 1.0f, 0.9f);
        PacketDistributor.sendToPlayer(player, new KorinPoisonPayload(master.getId(), seed));
    }

    private boolean poisonTick(ZenkaiMasterEntity master) {
        elapsed++;
        // Un pulso que nadie contestó cuenta como fallo, con margen para la red.
        while (phase == Phase.POISON && next < KorinPulses.COUNT && elapsed > pulses.beat(next) + KorinPulses.GRACE) resolve(master, 0);
        return false;
    }

    /** Lo que dice el cliente de un pulso: 0 fallo, 1 bien, 2 perfecto; {@code index} -1 = lo dejó. */
    public void pulse(ZenkaiMasterEntity master, int index, int quality) {
        if (phase != Phase.POISON) return;
        if (index < 0) {
            fail(master);
            return;
        }
        // Solo en orden y no antes de su hora: no se pueden mandar los veinte de golpe.
        if (index < next || index >= KorinPulses.COUNT || elapsed < pulses.beat(index) - KorinPulses.GRACE) return;
        while (phase == Phase.POISON && next < index) resolve(master, 0);
        if (phase == Phase.POISON) resolve(master, Math.max(0, Math.min(2, quality)));
    }

    private void resolve(ZenkaiMasterEntity master, int quality) {
        next++;
        score += quality;
        if (quality == 0) fails++;
        var st = PlayerStatsAttachment.get(player);
        int max = st.getBodyMax();
        st.setBody((int) Math.max(Math.max(1, max / 20), max * (1.0 - 0.015 * score - 0.2 * fails)));
        PlayerLifeCycle.sync(player);
        if (fails >= KorinPulses.MAX_FAILS) fail(master);
        else if (score >= KorinPulses.GOAL) survive(master);
        else if (next >= KorinPulses.COUNT) fail(master);
    }

    private void fail(ZenkaiMasterEntity master) {
        var st = PlayerStatsAttachment.get(player);
        st.setBody(Math.max(1, st.getBodyMax() / 20));
        PlayerLifeCycle.sync(player);
        player.connection.send(new ClientboundContainerClosePacket(0));
        MasterReply.say(player, "korin", Component.translatable("messages.zenkai.korin.trial.fail").withStyle(ChatFormatting.RED));
        phase = Phase.YIELD;
        left = YIELD_TICKS;
        master.setSceneClip(MasterScene.KORIN_YIELD);
    }

    private void survive(ZenkaiMasterEntity master) {
        player.connection.send(new ClientboundContainerClosePacket(0));
        // El servicio exige el Cuerpo al máximo (es lo que se pide para empezar) y lo deja casi sin nada.
        var st = PlayerStatsAttachment.get(player);
        st.setBody(st.getBodyMax());
        MasterScenes.fulfil(master, player, service.claim(player));
        phase = Phase.YIELD;
        left = YIELD_TICKS;
        master.setSceneClip(MasterScene.KORIN_YIELD);
    }

    private static void sound(ZenkaiMasterEntity m, SoundEvent sound, float volume, float pitch) {
        m.level().playSound(null, m.getX(), m.getY(), m.getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }
}
