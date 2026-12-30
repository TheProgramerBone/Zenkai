package com.hmc.zenkai.content.entity.otherworld;

import com.hmc.zenkai.feature.radar.DragonBallTracker;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.feature.dialogue.DialogueService;
import com.hmc.zenkai.feature.dialogue.DialogueSpeaker;
import com.hmc.zenkai.feature.dialogue.OpenDialoguePayload;
import com.hmc.zenkai.feature.player.EarthVisit;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Uranai Baba, junto a Yemma en el palacio del Otherworld. Con la muerte permanente encendida y el jugador muerto, le ofrece
 * una visita temporal a la Tierra ({@link EarthVisit}) a cambio de almas (las que sueltan los ogros del HFIL); sin ellas
 * da una pista de dónde conseguirlas. El resto del tiempo hace de adivina: despacha con una frase.
 * El estado entero (muerto, espera, hardcore) se lee del servidor en cada clic y se vuelve a comprobar al elegir.
 */
public class UranaiBabaEntity extends ZenkaiDefaultNPC implements DialogueSpeaker {

    private static final float LOOK_RANGE = 5.0f;
    /** Distancia máxima a la que vale una opción elegida (el id lo manda el cliente). */
    private static final double TALK_RANGE = 8.0;
    /** Almas que cobra por mirar en su bola de cristal. */
    private static final int CRYSTAL_BALL_SOULS = 1, CRYSTAL_BALL_RANGE = 4096;

    public UranaiBabaEntity(EntityType<? extends ZenkaiDefaultNPC> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, LOOK_RANGE));
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;   // una sola réplica por clic
        if (!this.level().isClientSide && player instanceof ServerPlayer sp) {
            Component name = sp.getDisplayName();
            List<OpenDialoguePayload.Choice> choices = new ArrayList<>();
            List<Component> pages = new ArrayList<>();

            int cost = EarthVisit.soulCost();
            switch (EarthVisit.checkWithSouls(sp)) {
                case OK -> {
                    // Dos páginas: lo que ofrece y lo que cuesta. La opción solo sale tras la última.
                    pages.add(line("offer", 2, name));
                    pages.add(Component.translatable(cost > 0 ? "dialogue.zenkai.baba.terms_soul" : "dialogue.zenkai.baba.terms",
                            ServerConfig.PERMADEATH_VISIT_DAYS.get(),
                            (2),
                            cost));
                    choices.add(new OpenDialoguePayload.Choice("visit",
                            Component.translatable("dialogue.zenkai.baba.choice.visit")));
                }
                // Muerto y sin las almas que cobra: una pista de dónde conseguirlas (los ogros del HFIL).
                case NEEDS_SOUL -> {
                    pages.add(line("nosoul", 2, name, cost));
                    pages.add(Component.translatable("dialogue.zenkai.baba.nosoul.hint", cost));
                }
                case COOLDOWN -> pages.add(line("cooldown", 2, name, EarthVisit.remainingLabel(EarthVisit.cooldownLeft(sp))));
                case HARDCORE -> pages.add(line("hardcore", 2, name));
                case DISABLED -> pages.add(line("disabled", 2, name));
                // Vivo (o, de forma anómala, ya de visita): lee la fortuna y lo despacha.
                // Si además lleva almas, le dice que le servirán para otra cosa o cuando le llegue la hora.
                // Si no lleva ninguna (y la visita cuesta algo), añade la misma pista de dónde conseguirlas.
                case NOT_DEAD, ALREADY_ON_VISIT -> {
                    if (EarthVisit.soulsHeld(sp) > 0) {
                        pages.add(line("alive_souls", 2, name));
                    } else {
                        pages.add(line("alive", 3, name));
                        if (cost > 0) pages.add(Component.translatable("dialogue.zenkai.baba.nosoul.hint", cost));
                    }
                }
            }
            // Vivo y con almas: su bola de cristal encuentra una Esfera del Dragón en la Tierra.
            if (EarthVisit.check(sp) == EarthVisit.Check.NOT_DEAD && EarthVisit.soulsHeld(sp) >= CRYSTAL_BALL_SOULS) {
                choices.add(new OpenDialoguePayload.Choice("crystal_ball",
                        Component.translatable("dialogue.zenkai.baba.choice.crystal_ball", CRYSTAL_BALL_SOULS)));
            }
            choices.add(DialogueService.leave());
            DialogueService.open(sp, this, pages, choices);
            talkSound();
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    /** Una de las variantes de la situación ({@code dialogue.zenkai.baba.<situación>.<n>}). */
    private Component line(String situation, int variants, Object... args) {
        int n = 1 + this.random.nextInt(variants);
        return Component.translatable("dialogue.zenkai.baba." + situation + "." + n, args);
    }

    /** Voz aguda y cascada: el mismo sonido de aldeano que Yemma pero muy por encima de su tono. */
    private void talkSound() {
        this.level().playSound(null, this.getX(), this.getEyeY(), this.getZ(),
                SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.9f, 1.35f);
    }

    @Override
    public void onDialogueChoice(ServerPlayer sp, String choiceId) {
        if (sp.distanceTo(this) > TALK_RANGE) return;
        if ("crystal_ball".equals(choiceId)) { crystalBall(sp); return; }
        if (!"visit".equals(choiceId)) return;
        // tryStart repite la comprobación (muerto, permadeath encendida, sin hardcore, sin visita ni espera) y cobra las almas.
        if (EarthVisit.tryStart(sp) != EarthVisit.Check.OK) return;
        this.level().playSound(null, this.getX(), this.getEyeY(), this.getZ(),
                SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.NEUTRAL, 1.0f, 0.8f);
    }

    /** Busca desde el punto de reaparición del jugador, que es donde vive. Cobra solo si ve una. */
    private void crystalBall(ServerPlayer sp) {
        if (EarthVisit.check(sp) != EarthVisit.Check.NOT_DEAD || EarthVisit.soulsHeld(sp) < CRYSTAL_BALL_SOULS) return;
        var earth = sp.server.overworld();
        var home = sp.getRespawnDimension() == net.minecraft.world.level.Level.OVERWORLD && sp.getRespawnPosition() != null
                ? sp.getRespawnPosition() : earth.getSharedSpawnPos();
        // La búsqueda se reparte en ticks: la respuesta llega enseguida, pero no en este mismo.
        if (DragonBallTracker.locate(sp, earth, home, CRYSTAL_BALL_RANGE, ball -> crystalBallAnswer(sp, ball))) {
            DialogueService.open(sp, this, List.of(Component.translatable("dialogue.zenkai.baba.crystal_ball.looking")),
                    List.of(DialogueService.leave()));
        }
    }

    private void crystalBallAnswer(ServerPlayer sp, @org.jetbrains.annotations.Nullable DragonBallTracker.Ball ball) {
        // Mientras miraba pudo irse, morir, desconectarse o gastar el alma.
        if (sp.hasDisconnected() || sp.level() != this.level() || sp.distanceTo(this) > TALK_RANGE
                || EarthVisit.check(sp) != EarthVisit.Check.NOT_DEAD || EarthVisit.soulsHeld(sp) < CRYSTAL_BALL_SOULS) return;
        Component answer;
        if (ball == null) {
            answer = Component.translatable("dialogue.zenkai.baba.crystal_ball.none");
        } else {
            EarthVisit.paySouls(sp, CRYSTAL_BALL_SOULS);
            answer = Component.translatable("dialogue.zenkai.baba.crystal_ball.found",
                    String.valueOf(ball.pos().getX()), String.valueOf(ball.pos().getZ()));   // coordenadas: exactas y sin separadores
        }
        DialogueService.open(sp, this, List.of(answer), List.of(DialogueService.leave()));
        this.level().playSound(null, this.getX(), this.getEyeY(), this.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.2f, 0.7f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100.0f)
                .add(Attributes.MOVEMENT_SPEED, 0.0f);
    }
}
