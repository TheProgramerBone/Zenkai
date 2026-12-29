package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.EnumSet;

/**
 * Charla entre dos namekianos en su rato libre: se acercan, se miran y se turnan con globos que llevan el dibujo de algo de su
 * oficio (tag de ítems {@code zenkai:namekian_talk/<oficio>}, ampliable por datapack). Entre dos oficios distintos acaba en un
 * INTERCAMBIO: cada uno le da algo suyo al otro y repone una de sus ofertas gastadas.
 *
 * <p>Una sola charla la comparten los dos; el reloj lo lleva {@code a}. Cualquier salida de la meta de uno (susto, comercio,
 * muerte) la termina para ambos, así que ninguno se queda con el globo puesto.
 */
public final class NamekianTalk {
    /** Un turno de palabra y la pausa sin globo con la que acaba; lo que dura la entrega. */
    static final int TURN = 44, GAP = 8, HAND = 36;
    private static final int APPROACH = 160;
    private static final double REACH_SQR = 2.3 * 2.3;
    /** Un intercambio por ciclo de rutina: con más, la aldea repondría sin parar el comercio que se agota a propósito. */
    static final int SWAP_COOLDOWN = 6000;

    private final NamekianEntity a, b;
    private final boolean swap;
    private final int lines;
    private boolean started, ended;
    private int approach, clock;

    private NamekianTalk(NamekianEntity a, NamekianEntity b, boolean swap) {
        this.a = a;
        this.b = b;
        this.swap = swap;
        this.lines = 2 + a.getRandom().nextInt(2);
    }

    /** Empieza una charla entre los dos; con oficios distintos y sin haberlo hecho hace poco, con intercambio. */
    public static NamekianTalk begin(NamekianEntity a, NamekianEntity b) {
        long now = a.level().getGameTime();
        boolean swap = a.getJob() != b.getJob() && a.getJob() != NamekianJob.NONE && b.getJob() != NamekianJob.NONE
                && now >= a.nextSwap && now >= b.nextSwap;
        if (a.talk != null) a.talk.end();
        if (b.talk != null) b.talk.end();
        NamekianTalk talk = new NamekianTalk(a, b, swap);
        a.talk = talk;
        b.talk = talk;
        return talk;
    }

    public boolean isSwap() { return swap; }

    private NamekianEntity other(NamekianEntity me) { return me == a ? b : a; }

    private void tick() {
        if (ended) return;   // el selector da un tick de más antes de preguntar si la meta sigue
        if (!started) {
            if (a.distanceToSqr(b) <= REACH_SQR) started = true;
            else if (++approach > APPROACH) end();
            return;
        }
        int t = clock++;
        if (t < lines * TURN) {
            NamekianEntity speaker = t / TURN % 2 == 0 ? a : b;
            if (t % TURN == 0) say(speaker);
            else if (t % TURN == TURN - GAP) speaker.setBubble(ItemStack.EMPTY, false);
        } else if (!swap) {
            end();
        } else if (t == lines * TURN) {
            a.setBubble(topic(a), true);
            b.setBubble(topic(b), true);
        } else if (t >= lines * TURN + HAND) {
            for (NamekianEntity e : new NamekianEntity[]{a, b}) {
                restockOne(e);
                e.nextSwap = e.level().getGameTime() + SWAP_COOLDOWN;
                e.playSound(ModSounds.NAMEKIAN_YES.get(), 0.7F, e.getVoicePitch());
                e.jobSparklesSmall();
            }
            end();
        }
    }

    private static void say(NamekianEntity speaker) {
        speaker.setBubble(topic(speaker), false);
        speaker.playSound(ModSounds.NAMEKIAN_AMBIENT.get(), 0.5F, speaker.getVoicePitch());
    }

    private static ItemStack topic(NamekianEntity e) {
        TagKey<Item> tag = TagKey.create(Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namekian_talk/" + e.getJob().id()));
        return BuiltInRegistries.ITEM.getTag(tag).flatMap(set -> set.getRandomElement(e.getRandom()))
                .map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    /** Repone la oferta más necesitada: primero una agotada, luego la más usada. @return si había alguna gastada */
    static boolean restockOne(NamekianEntity e) {
        MerchantOffer worst = e.getOffers().stream().filter(o -> o.getUses() > 0)
                .max(Comparator.comparing(MerchantOffer::isOutOfStock).thenComparingInt(MerchantOffer::getUses)).orElse(null);
        if (worst == null) return false;
        worst.resetUses();
        return true;
    }

    private void end() {
        if (ended) return;
        ended = true;
        for (NamekianEntity e : new NamekianEntity[]{a, b}) {
            if (e.talk != this) continue;
            e.talk = null;
            e.setBubble(ItemStack.EMPTY, false);
            e.nextTalk = e.level().getGameTime() + 600 + e.getRandom().nextInt(600);
        }
    }

    /** Busca con quién charlar en el rato libre, o acude cuando otro lo ha elegido. */
    static final class TalkGoal extends Goal {
        private static final double RADIUS = 8.0;
        private final NamekianEntity mob;
        private @Nullable NamekianTalk mine;
        private long nextLook;

        TalkGoal(NamekianEntity mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (mob.talk != null) return !mob.isTrading();
            long now = mob.level().getGameTime();
            if (now < nextLook || !mob.canChat()) return false;
            nextLook = now + 40 + mob.getRandom().nextInt(40);
            NamekianEntity partner = mob.level().getEntitiesOfClass(NamekianEntity.class, mob.getBoundingBox().inflate(RADIUS, 3.0, RADIUS),
                            o -> o != mob && o.canChat() && mob.hasLineOfSight(o))
                    .stream().min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            if (partner == null) return false;
            begin(mob, partner);
            return true;
        }

        @Override
        public void start() { mine = mob.talk; }

        @Override
        public boolean canContinueToUse() {
            return mine != null && mob.talk == mine && !mob.isTrading() && mine.other(mob).isAlive() && !mine.other(mob).isTrading();
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            NamekianTalk talk = mine;
            if (talk == null) return;
            NamekianEntity other = talk.other(mob);
            mob.getLookControl().setLookAt(other, 30F, 30F);
            if (talk.started || mob.distanceToSqr(other) <= REACH_SQR) mob.getNavigation().stop();
            else if (talk.approach % 10 == 0) mob.getNavigation().moveTo(other, 0.6D);
            if (mob == talk.a) talk.tick();
        }

        @Override
        public void stop() {
            if (mine != null) mine.end();
            mine = null;
            mob.getNavigation().stop();
        }
    }
}
