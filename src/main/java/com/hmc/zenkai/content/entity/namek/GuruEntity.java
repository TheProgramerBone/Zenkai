package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.dialogue.DialogueService;
import com.hmc.zenkai.feature.dialogue.DialogueSpeaker;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Gurú, el Gran Patriarca de Namek: un gigante sentado que ya no se levanta. El trono es parte de su modelo
 * (tools/gen_guru.py), así que el cuerpo NUNCA gira: conserva el yaw con el que se colocó y solo la cabeza sigue al jugador.
 * Por ahora solo conversa; su despertar propio se diseña aparte.
 */
public class GuruEntity extends ZenkaiDefaultNPC implements DialogueSpeaker {

    /** Tamaño en el mundo: el modelo mide lo que un jugador sentado y el renderer lo multiplica por esto. */
    public static final float MODEL_SCALE = 2.0f;

    private static final float LOOK_RANGE = 12.0f;
    /** Giro máximo del cuello respecto al trono, en grados. */
    private static final int NECK_LIMIT = 50;

    public GuruEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100.0f)
                .add(Attributes.MOVEMENT_SPEED, 0.0f);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, LOOK_RANGE));
    }

    /** El de vanilla arrastra el cuerpo detrás de la cabeza y haría girar el trono entero. Corre en los dos lados. */
    @Override
    protected @NotNull BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                GuruEntity guru = GuruEntity.this;
                guru.yBodyRot = guru.getYRot();
                guru.yHeadRot = Mth.rotateIfNecessary(guru.yHeadRot, guru.yBodyRot, NECK_LIMIT);
            }
        };
    }

    /** Con huevo, el trono queda recto con los bloques y mirando a quien lo coloca. El marcador y los comandos traen su yaw. */
    @Override
    public @Nullable SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance difficulty,
                                                  @NotNull MobSpawnType reason, @Nullable SpawnGroupData data) {
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
        if (reason == MobSpawnType.SPAWN_EGG) {
            Player player = level.getNearestPlayer(this, 16.0);
            float yaw = player == null ? this.getYRot() : player.getYRot() + 180.0f;
            yaw = Direction.fromYRot(yaw).toYRot();
            this.setYRot(yaw);
            this.yRotO = yaw;
            this.setYBodyRot(yaw);
            this.setYHeadRot(yaw);
        }
        return result;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    public boolean isPushable() { return false; }

    /** El trono es de piedra: no se atraviesa andando. */
    @Override
    public boolean canBeCollidedWith() { return this.isAlive(); }

    @Override
    protected @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;   // una sola réplica por clic
        if (!this.level().isClientSide && player instanceof ServerPlayer sp) {
            // A los de su raza les habla como a hijos.
            boolean child = PlayerStatsAttachment.get(sp).getRace() == Race.NAMEKIAN;
            String key = child ? "dialogue.zenkai.guru.child." + (1 + this.random.nextInt(2))
                    : "dialogue.zenkai.guru.greeting." + (1 + this.random.nextInt(3));
            DialogueService.open(sp, this, List.of(Component.translatable(key, sp.getDisplayName())),
                    List.of(DialogueService.leave()));
            this.playSound(ModSounds.NAMEKIAN_AMBIENT.get(), 1.0f, 0.6f);
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    /** Solo ofrece la despedida, que resuelve el servicio: aquí no hay nada que atender. */
    @Override
    public void onDialogueChoice(ServerPlayer sp, String choiceId) { }
}
