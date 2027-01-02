package com.hmc.zenkai.content.entity.otherworld;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.feature.dialogue.DialogueService;
import com.hmc.zenkai.feature.dialogue.DialogueSpeaker;
import com.hmc.zenkai.feature.dialogue.OpenDialoguePayload;
import com.hmc.zenkai.feature.dialogue.OpenYemmaScreenPayload;
import com.hmc.zenkai.feature.hfil.YemmaPenance;
import net.neoforged.neoforge.network.PacketDistributor;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.hmc.zenkai.feature.player.CharacterReset;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.feature.player.OtherworldManager;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
 * Yemma, sentado a su escritorio. La silla y lo que hay sobre la mesa son parte de su modelo (tools/gen_yemma.py) y la mesa es de
 * bloques, así que el cuerpo NUNCA gira: conserva el yaw con el que se colocó y solo la cabeza sigue al jugador.
 * Escribe y sella mientras nadie le habla; en una charla suelta la pluma, golpea la mesa si le habla un vivo y estampa el
 * sello antes de revivir o reencarnar.
 */
public class YemmaEntity extends ZenkaiDefaultNPC implements DialogueSpeaker {

    /** Tamaño en el mundo: las medidas del modelo salen de la mesa de la estructura dividida por esto. */
    public static final float MODEL_SCALE = 3.75f;

    private static final String CONTROLLER = "Idle";
    private static final RawAnimation WORK = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation LISTEN = RawAnimation.begin().thenLoop("misc.listen");
    /** Ticks de mezcla entre clips: GeckoLib los gasta ANTES de empezar un gesto, por eso se suman a su golpe. */
    private static final int BLEND = 6;
    private static final int SLAM_HIT = BLEND + 10;
    private static final int STAMP_HIT = BLEND + 12;
    /** Entre el sellazo y el veredicto, para que se vea caer el sello. */
    private static final int VERDICT_PAUSE = 8;

    private static final EntityDataAccessor<Boolean> DATA_LISTENING =
            SynchedEntityData.defineId(YemmaEntity.class, EntityDataSerializers.BOOLEAN);

    /** Jugadores con su charla abierta. */
    private final Set<UUID> listeners = new HashSet<>();
    /** Veredictos ya sellados que aún no se cumplen: jugador → tick y opción. */
    private final Map<UUID, Verdict> verdicts = new HashMap<>();
    private int slamIn, stampIn;

    private record Verdict(long at, String choice) {}

    public YemmaEntity(EntityType<? extends ZenkaiDefaultNPC> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
    }

    /** Rango en el que mira al jugador. Su centro está detrás de la mesa: con menos de 8 casi nunca levantaba la vista. */
    private static final float LOOK_RANGE = 16.0f;
    /** Giro máximo del cuello respecto a la silla, en grados. */
    private static final int NECK_LIMIT = 30;

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LISTENING, false);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, CONTROLLER, BLEND,
                state -> state.setAndContinue(entityData.get(DATA_LISTENING) ? LISTEN : WORK))
                .triggerableAnim("slam", RawAnimation.begin().thenPlay("gesture.slam"))
                .triggerableAnim("stamp", RawAnimation.begin().thenPlay("gesture.stamp")));
    }

    /** De los cuernos al nudo de la corbata: entero, la mano y el libro le tapaban la cara. */
    @Override
    public float portraitHeight() { return 5.2f; }

    @Override
    public float portraitFocus() { return 8.4f; }

    public boolean isListening() { return entityData.get(DATA_LISTENING); }

    /** El de vanilla arrastra el cuerpo detrás de la cabeza y haría girar la silla. Corre en los dos lados. */
    @Override
    protected @NotNull BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                YemmaEntity yemma = YemmaEntity.this;
                yemma.yBodyRot = yemma.getYRot();
                yemma.yHeadRot = Mth.rotateIfNecessary(yemma.yHeadRot, yemma.yBodyRot, NECK_LIMIT);
            }
        };
    }

    /** Mira hacia abajo lo justo: con más, la barba se dobla contra el pecho. */
    @Override
    public int getMaxHeadXRot() { return 18; }

    /** Codos, papeles y silla salen de la caja de colisión. */
    @Override
    public @NotNull AABB getBoundingBoxForCulling() { return super.getBoundingBoxForCulling().inflate(4, 2, 4); }

    /** Con huevo queda recto con los bloques y mirando a quien lo coloca. El marcador y los comandos traen su yaw. */
    @Override
    public @Nullable SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance difficulty,
                                                  @NotNull MobSpawnType reason, @Nullable SpawnGroupData data) {
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
        if (reason == MobSpawnType.SPAWN_EGG) {
            Player player = level.getNearestPlayer(this, 16.0);
            float yaw = Direction.fromYRot(player == null ? this.getYRot() : player.getYRot() + 180.0f).toYRot();
            this.setYRot(yaw);
            this.yRotO = yaw;
            this.setYBodyRot(yaw);
            this.setYHeadRot(yaw);
        }
        return result;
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
            PlayerStatsAttachment stats = PlayerStatsAttachment.get(sp);
            Component name = sp.getDisplayName();
            List<OpenDialoguePayload.Choice> choices = new ArrayList<>();
            Component page;
            boolean services = false;

            if (stats.isInOtherworld() && stats.isHardcoreDeath()) {
                page = line("hardcore", 2, name);
            } else if (ServerConfig.PERMADEATH_ENABLED.get()) {
                // Muerte permanente: Yemma NO revive por temporizador. Las salidas son el deseo de las Esferas,
                // reencarnar (en la pantalla de servicios) o la visita de Uranai Baba.
                page = stats.isInOtherworld() ? line("permadeath", 3, name) : line("alive", 3, name);
                services = stats.isInOtherworld();
            } else {
                services = YemmaPenance.active();
                if (!stats.isInOtherworld()) {
                    // Vivo: Enma lo despacha con desgana, y no siempre con la misma frase.
                    page = line("alive", 3, name);
                } else {
                    long remaining = remainingTicks(stats);
                    if (remaining > 0) {
                        page = line("wait", 3, name, ZenkaiNumbers.clock(remaining));
                        choices.add(new OpenDialoguePayload.Choice("locked", Component.translatable(
                                "dialogue.zenkai.yemma.choice.revive_in", ZenkaiNumbers.clock(remaining))));
                    } else {
                        page = line("revive", 2, name);
                        choices.add(new OpenDialoguePayload.Choice("revive",
                                Component.translatable("dialogue.zenkai.yemma.choice.revive")));
                    }
                }
            }
            if (services) {
                choices.add(new OpenDialoguePayload.Choice("services",
                        Component.translatable("dialogue.zenkai.yemma.choice.services")));
            }
            // Muerto y con las dos opciones, no hace falta un tercer botón: Escape cierra.
            if (choices.size() < 2) choices.add(DialogueService.leave());
            DialogueService.open(sp, this, List.of(page), choices);
            listenTo(sp);
            if (!stats.isInOtherworld()) slam();
            talkSound();
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    /** Una pulsación de la pantalla de servicios (YemmaPenance revalida cada una; la pantalla se actualiza con el sync). */
    private void penance(ServerPlayer sp, String choice) {
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(sp);
        if (!YemmaPenance.active() || stats.isHardcoreDeath() || !withinReach(sp)) return;
        switch (choice) {
            case "deposit" -> YemmaPenance.deposit(sp);
            case "merit" -> YemmaPenance.buyMerit(sp);
            default -> YemmaPenance.payDeath(sp);
        }
        listenTo(sp);
    }

    /** No vale la distancia de otros diálogos: su centro queda tras la mesa y desde delante se pasa de 8 bloques. */
    private boolean withinReach(ServerPlayer sp) {
        return sp.distanceToSqr(this) <= LOOK_RANGE * LOOK_RANGE;
    }

    private void listenTo(ServerPlayer sp) {
        listeners.add(sp.getUUID());
        entityData.set(DATA_LISTENING, true);
    }

    /** Puñetazo en la mesa: un vivo no pinta nada aquí. Mientras dura otro gesto no se repite. */
    private void slam() {
        if (slamIn > 0 || stampIn > 0) return;
        slamIn = SLAM_HIT;
        triggerAnim(CONTROLLER, "slam");
    }

    /** Estampa el sello y deja el veredicto para cuando caiga. Elegir dos veces no lo adelanta ni lo repite. */
    private void stampVerdict(ServerPlayer sp, String choice) {
        if (verdicts.containsKey(sp.getUUID())) return;
        verdicts.put(sp.getUUID(), new Verdict(level().getGameTime() + STAMP_HIT + VERDICT_PAUSE, choice));
        if (stampIn > 0) return;
        slamIn = 0;
        stampIn = STAMP_HIT;
        triggerAnim(CONTROLLER, "stamp");
    }

    @Override
    public void onDialogueClosed(ServerPlayer sp) { listeners.remove(sp.getUUID()); }

    /** Una de las variantes de la situación ({@code dialogue.zenkai.yemma.<situación>.<n>}). */
    private Component line(String situation, int variants, Object... args) {
        int n = 1 + this.random.nextInt(variants);
        return Component.translatable("dialogue.zenkai.yemma." + situation + "." + n, args);
    }

    /** Voz grave y pausada, a la altura de su cara. */
    private void talkSound() {
        this.level().playSound(null, this.getX(), this.getEyeY(), this.getZ(),
                SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.9f, 0.55f);
    }

    private long remainingTicks(PlayerStatsAttachment stats) {
        return YemmaPenance.remaining(stats, this.level().getGameTime());
    }

    /** Opción elegida en la pantalla. El id lo manda el cliente: se vuelve a comprobar el estado entero. */
    @Override
    public void onDialogueChoice(ServerPlayer sp, String choiceId) {
        listeners.remove(sp.getUUID());
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(sp);
        if ("renounce".equals(choiceId) || "renounce_confirm".equals(choiceId)) {
            // Solo en muerte permanente, muerto y sin cierre hardcore (ese sigue su propio camino).
            if (!stats.isInOtherworld() || stats.isHardcoreDeath() || !ServerConfig.PERMADEATH_ENABLED.get()) return;
            if (!ModGameRules.allowRaceSelection(sp.server)) return;
            if ("renounce".equals(choiceId)) {
                // Irreversible: segunda pantalla de confirmación explícita.
                DialogueService.open(sp, this, List.of(Component.translatable("dialogue.zenkai.yemma.renounce.confirm",
                                sp.getDisplayName())),
                        List.of(new OpenDialoguePayload.Choice("renounce_confirm",
                                        Component.translatable("dialogue.zenkai.yemma.choice.renounce_confirm")),
                                DialogueService.leave()));
                listenTo(sp);
                talkSound();
            } else {
                stampVerdict(sp, choiceId);
            }
            return;
        }
        if ("services".equals(choiceId) && withinReach(sp) && !stats.isHardcoreDeath()) {
            listenTo(sp);
            PacketDistributor.sendToPlayer(sp, new OpenYemmaScreenPayload(getId(), ModGameRules.allowRaceSelection(sp.server)));
        }
        if ("deposit".equals(choiceId) || "merit".equals(choiceId) || "soul_now".equals(choiceId)) penance(sp, choiceId);
        if ("revive".equals(choiceId) && canRevive(stats)) stampVerdict(sp, choiceId);
    }

    private boolean canRevive(PlayerStatsAttachment stats) {
        return stats.isInOtherworld() && !stats.isHardcoreDeath() && !ServerConfig.PERMADEATH_ENABLED.get() && remainingTicks(stats) <= 0;
    }

    /** Cumple un veredicto sellado. Entre el sello y esto pudo cambiar el estado (un deseo, un comando): se comprueba otra vez. */
    private void carryOut(ServerPlayer sp, String choice) {
        if (sp.level() != level()) return;
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(sp);
        if ("revive".equals(choice)) {
            if (canRevive(stats)) OtherworldManager.revive(sp);
        } else if (stats.isInOtherworld() && !stats.isHardcoreDeath() && ServerConfig.PERMADEATH_ENABLED.get()
                && ModGameRules.allowRaceSelection(sp.server)) {
            CharacterReset.perform(sp);
        }
    }

        public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100.0f)
                .add(Attributes.MOVEMENT_SPEED, 0.0f);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.level().isClientSide) return;

        if (slamIn > 0 && --slamIn == 0) deskSound(SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 1.0f, 0.55f);
        if (stampIn > 0 && --stampIn == 0) deskSound(SoundEvents.WOOD_PLACE, 1.4f, 0.6f);

        if (!verdicts.isEmpty()) {
            long now = this.level().getGameTime();
            for (UUID id : List.copyOf(verdicts.keySet())) {
                Verdict v = verdicts.get(id);
                if (now < v.at()) continue;
                verdicts.remove(id);
                if (this.level().getPlayerByUUID(id) instanceof ServerPlayer sp) carryOut(sp, v.choice());
            }
        }
        // Quien se fue, se desconectó o no avisó del cierre deja de contar. Con un sello en marcha sigue atento.
        listeners.removeIf(id -> {
            Player p = this.level().getPlayerByUUID(id);
            return p == null || p.distanceToSqr(this) > LOOK_RANGE * LOOK_RANGE;
        });
        entityData.set(DATA_LISTENING, !listeners.isEmpty() || !verdicts.isEmpty());
    }

    /** Un golpe sobre el tablero, delante de él. */
    private void deskSound(SoundEvent sound, float volume, float pitch) {
        Vec3 desk = position().add(Vec3.directionFromRotation(0f, getYRot()).scale(3.0)).add(0, 5, 0);
        this.level().playSound(null, desk.x, desk.y, desk.z, sound, SoundSource.NEUTRAL, volume, pitch);
    }
}