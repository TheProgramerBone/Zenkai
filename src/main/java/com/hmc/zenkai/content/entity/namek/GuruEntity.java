package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.master.MasterFavors;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.registry.ModEffects;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import java.util.Optional;
import net.minecraft.world.effect.MobEffectInstance;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Gurú, el Gran Patriarca de Namek: un gigante sentado que ya no se levanta. El trono es parte de su modelo
 * (tools/gen_guru.py), así que el cuerpo NUNCA gira: conserva el yaw con el que se colocó y solo la cabeza sigue al jugador.
 * No enseña nada: da dos servicios, liberar el potencial (TP, una vez por semana de juego) y la bendición de la cosecha
 * (diaria, en botella). La cosecha sirve también sin raza.
 */
public class GuruEntity extends ZenkaiMasterEntity {

    /** Tamaño en el mundo: el modelo mide lo que un jugador sentado y el renderer lo multiplica por esto. */
    public static final float MODEL_SCALE = 2.0f;

    private static final float LOOK_RANGE = 12.0f;
    /** Giro máximo del cuello respecto al trono, en grados. */
    private static final int NECK_LIMIT = 50;

    /** Días de juego entre dos liberaciones de potencial. */
    private static final int UNLEASH_DAYS = 7;
    /** Fracción de lo que regala el deseo de TP de Shenlong. */
    private static final int UNLEASH_FRACTION = 4;
    /** Bendición de la cosecha que regala: nivel V durante 20 minutos. */
    private static final int BLESSING_TICKS = 24000, BLESSING_AMPLIFIER = 4;

    public GuruEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "guru"; }

    @Override
    public boolean servesRaceless() { return true; }

    /** El trono no gira: en reposo se queda como se colocó. */
    @Override
    protected float restYaw() { return this.getYRot(); }

    @Override
    protected String openKey() { return "dialogue.zenkai.choice.guru"; }

    /** A los de su raza les habla como a hijos. */
    @Override
    protected Component greeting(ServerPlayer sp) {
        boolean child = PlayerStatsAttachment.get(sp).getRace() == Race.NAMEKIAN;
        String key = child ? "dialogue.zenkai.guru.child." + (1 + this.random.nextInt(2))
                : "dialogue.zenkai.guru.greeting." + (1 + this.random.nextInt(3));
        return Component.translatable(key, sp.getDisplayName());
    }

    @Override
    protected List<MasterService> services() {
        return List.of(unleash(), SimpleMasterService.daily(masterId(), "harvest", sp -> null, sp -> {
            SimpleMasterService.give(sp, harvestPotion());
            MasterReply.say(sp, Component.translatable("messages.zenkai.guru.harvest").withStyle(ChatFormatting.GREEN));
        }));
    }

    /** La bendición embotellada, para beberla donde haga falta. Es una poción sin receta: solo sale de aquí. */
    public static ItemStack harvestPotion() {
        ItemStack bottle = new ItemStack(Items.POTION);
        bottle.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(0x6FD36F),
                List.of(new MobEffectInstance(ModEffects.HARVEST, BLESSING_TICKS, BLESSING_AMPLIFIER))));
        bottle.set(DataComponents.ITEM_NAME, Component.translatable("item.zenkai.harvest_potion"));
        return bottle;
    }

    private MasterService unleash() {
        String favor = SimpleMasterService.favor(masterId(), "unleash");
        return new SimpleMasterService(masterId(), "unleash", sp -> {
            if (!PlayerStatsAttachment.get(sp).isRaceChosen()) return Component.translatable("master.zenkai.guru.service.unleash.no_race");
            long left = MasterFavors.daysLeft(sp, favor, UNLEASH_DAYS);
            return left > 0 ? Component.translatable("master.zenkai.guru.service.unleash.wait", ZenkaiNumbers.screen(left)) : null;
        }, sp -> {
            MasterFavors.mark(sp, favor);
            var att = PlayerStatsAttachment.get(sp);
            int tp = att.tpForPoints(Math.max(1, ServerConfig.trainingPointsWishPoints() / UNLEASH_FRACTION));
            att.addTP(tp);
            PlayerLifeCycle.sync(sp);
            MasterReply.say(sp, Component.translatable("messages.zenkai.guru.unleash", ZenkaiNumbers.screen((long) tp))
                    .withStyle(ChatFormatting.GREEN));
        });
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100.0f)
                .add(Attributes.MOVEMENT_SPEED, 0.0f);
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

    /** El trono es de piedra: no se atraviesa andando. */
    @Override
    public boolean canBeCollidedWith() { return this.isAlive(); }

    @Override
    protected @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        InteractionResult result = super.mobInteract(player, hand);
        if (hand == InteractionHand.MAIN_HAND && !this.level().isClientSide) {
            this.playSound(ModSounds.NAMEKIAN_AMBIENT.get(), 1.0f, 0.6f);
        }
        return result;
    }
}
