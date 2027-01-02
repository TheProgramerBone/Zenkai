package com.hmc.zenkai.content.entity.otherworld;

import com.hmc.zenkai.feature.radar.DragonBallTracker;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.feature.dialogue.DialogueService;
import com.hmc.zenkai.feature.dialogue.DialogueSpeaker;
import com.hmc.zenkai.feature.dialogue.OpenDialoguePayload;
import com.hmc.zenkai.feature.player.EarthVisit;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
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
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Uranai Baba, junto a Yemma en el palacio del Otherworld. Con la muerte permanente encendida y el jugador muerto, le ofrece
 * una visita temporal a la Tierra ({@link EarthVisit}) a cambio de almas (las que sueltan los ogros del HFIL); sin ellas
 * da una pista de dónde conseguirlas. El resto del tiempo hace de adivina: despacha con una frase.
 * Dormita mientras nadie le habla, se inclina en la charla, pasa las manos sobre la bola mientras busca, se ríe de quien no puede viajar y
 * concede la visita con una vuelta (clips de tools/gen_uranai_baba.py).
 * El estado entero (muerto, espera, hardcore) se lee del servidor en cada clic y se vuelve a comprobar al elegir.
 */
public class UranaiBabaEntity extends ZenkaiDefaultNPC implements DialogueSpeaker {

    private static final float LOOK_RANGE = 5.0f;
    /** Distancia máxima a la que vale una opción elegida (el id lo manda el cliente). */
    private static final double TALK_RANGE = 8.0;
    /** Almas que cobra por mirar en su bola de cristal. */
    private static final int CRYSTAL_BALL_SOULS = 1, CRYSTAL_BALL_RANGE = 4096;

    private static final String CONTROLLER = "Idle";
    private static final RawAnimation REST = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation LISTEN = RawAnimation.begin().thenLoop("misc.listen");
    private static final RawAnimation SCRY = RawAnimation.begin().thenLoop("misc.scry");
    private static final RawAnimation SPIN = RawAnimation.begin().thenLoop("ball.spin");
    /** Ticks de mezcla entre clips: GeckoLib los gasta ANTES de empezar un gesto. */
    private static final int BLEND = 6;
    /** La vuelta termina en el segundo 1,5 del clip: ahí empieza el viaje. */
    private static final int GRANT_HIT = BLEND + 30;
    private static final int CACKLE_TICKS = BLEND + 40;
    /** Lo mínimo que mira en la bola: la búsqueda suele acabar antes de que se vea el gesto. */
    private static final int SCRY_MIN = 50;

    private static final byte RESTING = 0, LISTENING = 1, SCRYING = 2;
    private static final EntityDataAccessor<Byte> DATA_POSTURE =
            SynchedEntityData.defineId(UranaiBabaEntity.class, EntityDataSerializers.BYTE);

    /** Jugadores con su charla abierta. */
    private final Set<UUID> listeners = new HashSet<>();
    /** Visitas concedidas que esperan a la vuelta: jugador → tick en que salen. */
    private final Map<UUID, Long> grants = new HashMap<>();
    /** Consultas a la bola en curso. */
    private final Map<UUID, Scry> scries = new HashMap<>();
    private int cackleLeft;

    /** Una consulta: cuándo empezó y, al acabar la búsqueda, lo que vio (null = ninguna esfera). */
    private static final class Scry {
        final long since;
        boolean done;
        @Nullable DragonBallTracker.Ball ball;
        Scry(long since) { this.since = since; }
    }

    public UranaiBabaEntity(EntityType<? extends ZenkaiDefaultNPC> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_POSTURE, RESTING);
    }

    /** La bola gira en un controlador aparte: dentro de cada postura, al cambiar de clip se rebobinaba. */
    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Ball", 0, state -> state.setAndContinue(SPIN)));
        controllers.add(new AnimationController<>(this, CONTROLLER, BLEND, state -> state.setAndContinue(switch (entityData.get(DATA_POSTURE)) {
            case SCRYING -> SCRY;
            case LISTENING -> LISTEN;
            default -> REST;
        }))
                .triggerableAnim("grant", RawAnimation.begin().thenPlay("gesture.grant"))
                .triggerableAnim("cackle", RawAnimation.begin().thenPlay("gesture.cackle")));
    }

    public boolean isListening() { return entityData.get(DATA_POSTURE) != RESTING; }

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
            EarthVisit.Check check = EarthVisit.checkWithSouls(sp);
            switch (check) {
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
            listenTo(sp);
            // Se ríe de los vivos y de quien viene sin almas; con un gesto o una consulta en marcha, solo habla.
            if (check != EarthVisit.Check.NOT_DEAD && check != EarthVisit.Check.NEEDS_SOUL || !cackle()) talkSound();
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

    private void listenTo(ServerPlayer sp) {
        listeners.add(sp.getUUID());
        updatePosture();
    }

    private void updatePosture() {
        entityData.set(DATA_POSTURE, !scries.isEmpty() ? SCRYING : !listeners.isEmpty() || !grants.isEmpty() ? LISTENING : RESTING);
    }

    private boolean cackle() {
        if (cackleLeft > 0 || !grants.isEmpty() || !scries.isEmpty()) return false;
        cackleLeft = CACKLE_TICKS;
        triggerAnim(CONTROLLER, "cackle");
        this.level().playSound(null, this.getX(), this.getEyeY(), this.getZ(),
                SoundEvents.WITCH_CELEBRATE, SoundSource.NEUTRAL, 0.9f, 1.2f);
        return true;
    }

    @Override
    public void onDialogueClosed(ServerPlayer sp) { listeners.remove(sp.getUUID()); }

    @Override
    public void onDialogueChoice(ServerPlayer sp, String choiceId) {
        listeners.remove(sp.getUUID());
        if (sp.distanceTo(this) > TALK_RANGE) return;
        if ("crystal_ball".equals(choiceId)) { crystalBall(sp); return; }
        if (!"visit".equals(choiceId)) return;
        if (EarthVisit.checkWithSouls(sp) != EarthVisit.Check.OK || grants.containsKey(sp.getUUID())) return;
        // El gesto primero. Elegir dos veces no lo adelanta ni lo repite; el alma se cobra al salir de viaje.
        if (grants.isEmpty()) {
            triggerAnim(CONTROLLER, "grant");
            cackleLeft = 0;
        }
        grants.put(sp.getUUID(), this.level().getGameTime() + GRANT_HIT);
        updatePosture();
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SOUL, sp.getX(), sp.getY() + 1.0, sp.getZ(), 12, 0.3, 0.5, 0.3, 0.03);
        }
        this.level().playSound(null, this.getX(), this.getEyeY(), this.getZ(),
                SoundEvents.SOUL_ESCAPE.value(), SoundSource.NEUTRAL, 1.2f, 1.0f);
    }

    /** Acaba la vuelta: sale de viaje. Entre la elección y esto pudo cambiar el estado, y tryStart lo repite entero antes de cobrar. */
    private void sendOff(ServerPlayer sp) {
        if (sp.level() != this.level() || sp.distanceTo(this) > TALK_RANGE) return;
        if (EarthVisit.tryStart(sp) != EarthVisit.Check.OK) return;
        this.level().playSound(null, this.getX(), this.getEyeY(), this.getZ(),
                SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.NEUTRAL, 1.0f, 0.8f);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.level().isClientSide) return;
        if (cackleLeft > 0) cackleLeft--;
        long now = this.level().getGameTime();
        for (UUID id : List.copyOf(grants.keySet())) {
            if (now < grants.get(id)) continue;
            grants.remove(id);
            if (this.level().getPlayerByUUID(id) instanceof ServerPlayer sp) sendOff(sp);
        }
        for (UUID id : List.copyOf(scries.keySet())) {
            Scry s = scries.get(id);
            if (!(this.level().getPlayerByUUID(id) instanceof ServerPlayer sp)) {
                scries.remove(id);
            } else if (s.done && now - s.since >= SCRY_MIN) {
                scries.remove(id);
                crystalBallAnswer(sp, s.ball);
            }
        }
        // Quien se fue, se desconectó o no avisó del cierre deja de contar.
        listeners.removeIf(id -> {
            Player p = this.level().getPlayerByUUID(id);
            return p == null || p.distanceToSqr(this) > DialogueService.RANGE * DialogueService.RANGE;
        });
        updatePosture();
    }

    /** Busca desde el punto de reaparición del jugador, que es donde vive. Cobra solo si ve una. */
    private void crystalBall(ServerPlayer sp) {
        if (EarthVisit.check(sp) != EarthVisit.Check.NOT_DEAD || EarthVisit.soulsHeld(sp) < CRYSTAL_BALL_SOULS) return;
        var earth = sp.server.overworld();
        var home = sp.getRespawnDimension() == net.minecraft.world.level.Level.OVERWORLD && sp.getRespawnPosition() != null
                ? sp.getRespawnPosition() : earth.getSharedSpawnPos();
        // La búsqueda se reparte en ticks: la respuesta llega enseguida, pero no en este mismo.
        Scry scry = new Scry(this.level().getGameTime());
        if (DragonBallTracker.locate(sp, earth, home, CRYSTAL_BALL_RANGE, ball -> { scry.ball = ball; scry.done = true; })) {
            scries.put(sp.getUUID(), scry);
            listenTo(sp);
            DialogueService.open(sp, this, List.of(Component.translatable("dialogue.zenkai.baba.crystal_ball.looking")),
                    List.of(DialogueService.leave()));
        }
    }

    private void crystalBallAnswer(ServerPlayer sp, @Nullable DragonBallTracker.Ball ball) {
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
        listenTo(sp);
        this.level().playSound(null, this.getX(), this.getEyeY(), this.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.2f, 0.7f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100.0f)
                .add(Attributes.MOVEMENT_SPEED, 0.0f);
    }
}
