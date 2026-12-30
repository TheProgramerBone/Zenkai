package com.hmc.zenkai.content.entity;

import com.hmc.zenkai.feature.dialogue.DialogueService;
import com.hmc.zenkai.feature.dialogue.DialogueSpeaker;
import com.hmc.zenkai.feature.dialogue.OpenDialoguePayload;
import com.hmc.zenkai.feature.master.MasterManager;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.network.OpenMasterPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import com.hmc.zenkai.feature.master.scene.MasterScene;
import com.hmc.zenkai.feature.master.scene.MasterScenes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Base de los maestros. Extiende ZenkaiDefaultNPC (inmortal, quieto, animación idle) y añade
 * lo único que los distingue: al hacer clic derecho comprueban si te aceptan y, si sí, te
 * abren su tienda.
 *
 * CADA MAESTRO ES SU PROPIO EntityType. Es a propósito y no es un capricho de diseño:
 * NpcMarkerBlockEntity spawnea por ResourceLocation de EntityType y no tiene ranura para
 * pasar un id. Con una sola entidad parametrizada, cada maestro colocado con el
 * marcador saldrían siendo el mismo. Así una subclase son ocho líneas y el marcador funciona
 * sin tocarlo.
 *
 * Los datos (PL requerido, alineamiento) NO viven aquí: viven en el datapack y los resuelve
 * MasterManager por {@link #masterId()}.
 */
public abstract class ZenkaiMasterEntity extends ZenkaiDefaultNPC implements DialogueSpeaker {

    // Escena en marcha (feature/master/scene): el cliente solo necesita el clip y lo que lleva en las manos.
    private static final EntityDataAccessor<String> DATA_SCENE =
            SynchedEntityData.defineId(ZenkaiMasterEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_TRIAL_PLAYER =
            SynchedEntityData.defineId(ZenkaiMasterEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TRIAL_GRABS =
            SynchedEntityData.defineId(ZenkaiMasterEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> DATA_SCENE_ITEM =
            SynchedEntityData.defineId(ZenkaiMasterEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> DATA_SCENE_PROP =
            SynchedEntityData.defineId(ZenkaiMasterEntity.class, EntityDataSerializers.ITEM_STACK);
    /** Lo que hace por su cuenta (MasterLife): gesto en reposo, andar, llegar o irse. Nunca a la vez que una escena. */
    private static final EntityDataAccessor<String> DATA_LIFE =
            SynchedEntityData.defineId(ZenkaiMasterEntity.class, EntityDataSerializers.STRING);
    private final com.hmc.zenkai.feature.master.MasterLife life = new com.hmc.zenkai.feature.master.MasterLife(this);
    private @Nullable MasterScenes.Running scene;
    /** Cliente: último clip que arrancó, para reiniciarlo si se repite. */
    private String shownScene = "";
    /** Cliente: tick en que empezó la escena que se ve. */
    private int sceneSince;

    /** Rango en el que mira al jugador. Independiente del rango de interacción. */
    protected static final float LOOK_RANGE = 8.0f;

    protected ZenkaiMasterEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
    }

    /** Id del maestro. Debe coincidir con el campo "master" de sus SkillDef y con el nombre
     *  del archivo en data/&lt;ns&gt;/zenkai_masters/. */
    public abstract String masterId();

    /** PL que marca, a partir del de su ficha. Piccolo marca menos con la capa puesta. */
    public long shownPl(long base) { return base; }

    /** ¿Atiende también a quien no ha elegido raza? Solo para quien tenga servicios útiles sin ella. */
    public boolean servesRaceless() { return false; }

    /** Saludo de las visitas siguientes. */
    protected Component greeting(ServerPlayer sp) {
        return Component.translatable("dialogue.zenkai.master." + masterId() + ".greeting." + this.random.nextInt(2));
    }

    /** Texto de la opción que abre su pantalla. */
    protected String openKey() { return "dialogue.zenkai.choice.learn"; }

    /** Hacia dónde mira en reposo: donde diga el marcador que lo puso, o al norte si salió de un huevo o de antes de guardarlo. */
    private float restYaw = 180.0f;

    /** Tick de juego en que se marcha; 0 = se queda. Solo quien vino invitado ({@link com.hmc.zenkai.feature.master.DivineVisit}). */
    private long visitUntil;
    /** Está peleando en otro cuerpo (sparring): ni se ve ni atiende. No se guarda: tras recargar el mundo está en su sitio. */
    private boolean away;

    public void setVisitUntil(long tick) { visitUntil = tick; }
    public long visitUntil() { return visitUntil; }

    public void setAway(boolean away) {
        this.away = away;
        life.interrupt();
        setInvisible(away);
        if (!away) settle();
    }

    /**
     * Baja al suelo si se quedó sin él (la pelea puede volar el terreno): los NPC anulan su velocidad cada tick, así que nunca
     * caen solos. Si no hay nada debajo, se queda donde estaba.
     */
    public void settle() {
        if (level().isClientSide()) return;
        double y = getY();
        move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0, -32, 0));
        if (!verticalCollisionBelow) setPos(getX(), y, getZ());
    }

    /** Invisible no estorba: los golpes del sparring lo atraviesan. */
    @Override
    public boolean isPickable() { return !isInvisible() && super.isPickable(); }

    protected float restYaw() { return restYaw; }

    public void setRestYaw(float yaw) { restYaw = yaw; }

    @Override
    public void addAdditionalSaveData(@NotNull net.minecraft.nbt.CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("RestYaw", restYaw);
        if (visitUntil > 0) tag.putLong("VisitUntil", visitUntil);
        life.save(tag);
    }

    @Override
    public void readAdditionalSaveData(@NotNull net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("RestYaw")) restYaw = tag.getFloat("RestYaw");
        visitUntil = tag.getLong("VisitUntil");
        life.load(tag);
    }

    // ── Escenas ──────────────────────────────────────────────────────────────

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SCENE, "");
        builder.define(DATA_LIFE, "");
        builder.define(DATA_TRIAL_PLAYER, 0);
        builder.define(DATA_TRIAL_GRABS, 0);
        builder.define(DATA_SCENE_ITEM, ItemStack.EMPTY);
        builder.define(DATA_SCENE_PROP, ItemStack.EMPTY);
    }

    /** Clip de la escena en marcha, o vacío. Vale en los dos lados. */
    public String sceneClip()    { return this.entityData.get(DATA_SCENE); }
    /** Lo que se ve: la escena, o lo que haga por su cuenta. Es lo que miran el modelo, la cara y los objetos de las manos. */
    public String shownClip() {
        String clip = sceneClip();
        return clip.isEmpty() ? lifeClip() : clip;
    }
    /** Clip de lo que hace por su cuenta, o vacío. Vale en los dos lados. */
    public String lifeClip() { return this.entityData.get(DATA_LIFE); }
    public void setLifeClip(String clip) { this.entityData.set(DATA_LIFE, clip); }
    public com.hmc.zenkai.feature.master.MasterLife life() { return life; }
    /** Bajando o subiendo por la columna de luz: no atiende a nadie. Vale en los dos lados. */
    public boolean isTravelling() { return com.hmc.zenkai.feature.master.MasterLife.travels(lifeClip()); }
    /** Cliente: ticks que lleva la escena que se ve. */
    public int sceneAge() { return this.tickCount - sceneSince; }

    @Override
    public void onSyncedDataUpdated(@NotNull EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SCENE.equals(key) || DATA_LIFE.equals(key)) sceneSince = this.tickCount;
    }

    /** Lo que sostiene en la escena. */
    public ItemStack sceneItem() { return this.entityData.get(DATA_SCENE_ITEM); }
    /** El segundo objeto de la escena (la pluma, la vasija). */
    public ItemStack sceneProp() { return this.entityData.get(DATA_SCENE_PROP); }

    public void setSceneItem(ItemStack stack) { this.entityData.set(DATA_SCENE_ITEM, stack); }
    public void setSceneProp(ItemStack stack) { this.entityData.set(DATA_SCENE_PROP, stack); }

    public @Nullable MasterScenes.Running scene() { return scene; }

    public void startScene(MasterScenes.Running run, ItemStack shown) {
        endScene();
        life.interrupt();
        scene = run;
        setSceneItem(shown);
        this.entityData.set(DATA_SCENE, run.scene.clip());
    }

    /** Id del jugador que hace una prueba con este maestro (0 = ninguna) y sus zarpazos: es lo que anima su personaje. */
    public int trialPlayer() { return this.entityData.get(DATA_TRIAL_PLAYER); }
    public int trialGrabs() { return this.entityData.get(DATA_TRIAL_GRABS); }
    public void setTrialPlayer(int id) { this.entityData.set(DATA_TRIAL_PLAYER, id); }
    public void countTrialGrab() { this.entityData.set(DATA_TRIAL_GRABS, trialGrabs() + 1); }

    /** Cambia de clip sin cortar la escena (las pruebas van pasando de uno a otro). */
    public void setSceneClip(MasterScene clip) { this.entityData.set(DATA_SCENE, clip.clip()); }

    /** Corta la escena. Si aún no había cumplido, devuelve lo suyo al jugador. */
    public void endScene() {
        MasterScenes.Running run = scene;
        scene = null;
        if (run != null) {
            MasterScenes.leave(run);
            com.hmc.zenkai.feature.master.scene.MasterSceneFx.clear(this, run);
        }
        this.entityData.set(DATA_SCENE, "");
        setTrialPlayer(0);
        setSceneItem(ItemStack.EMPTY);
        setSceneProp(ItemStack.EMPTY);
    }

    /** ¿Está en plena escena? Vale en los dos lados. */
    public boolean isActing() { return !sceneClip().isEmpty() || isTravelling(); }

    // Mientras actúa nadie lo toca: ni golpes (clic izquierdo, que así ni llega a ser un ataque), ni riendas, ni subirlo a nada.
    // El clic derecho lo corta refuseWhileActing.
    @Override
    public boolean skipAttackInteraction(@NotNull net.minecraft.world.entity.Entity attacker) {
        return isActing() || super.skipAttackInteraction(attacker);
    }

    @Override
    public boolean isAttackable() { return !isActing() && super.isAttackable(); }

    // Fuera de escena tampoco se les lleva: ni riendas, ni barcas, ni vagonetas.
    @Override
    public boolean canBeLeashed() { return false; }

    @Override
    public boolean startRiding(@NotNull net.minecraft.world.entity.Entity vehicle, boolean force) { return false; }

    /** Un {@code /tp} (o cualquier teletransporte a propósito) cambia su punto: no se le devuelve al de antes. */
    @Override
    public void teleportTo(double x, double y, double z) {
        super.teleportTo(x, y, z);
        life.relocate();
    }

    @Override
    public boolean teleportTo(net.minecraft.server.level.@NotNull ServerLevel level, double x, double y, double z,
                              java.util.@NotNull Set<net.minecraft.world.entity.RelativeMovement> relative, float yaw, float pitch) {
        boolean moved = super.teleportTo(level, x, y, z, relative, yaw, pitch);
        if (moved && level == level()) life.relocate();
        return moved;
    }

    /** ¿Está a mitad de una escena? Entonces se lo dice al jugador y no atiende a nadie. */
    public boolean refuseWhileActing(ServerPlayer sp) {
        if (scene == null && !away && !isTravelling()) return false;
        com.hmc.zenkai.feature.master.MasterChat.send(sp, masterId(), MasterScenes.busy(this));
        return true;
    }

    @Override
    public void remove(@NotNull RemovalReason reason) {
        if (!this.level().isClientSide && scene != null) endScene();
        super.remove(reason);
    }

    /** Tras los goals y antes del control de la mirada: en escena mira a quien atiende, haya quien haya más cerca. */
    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (scene != null) this.getLookControl().setLookAt(scene.player, 30.0f, 30.0f);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        super.registerControllers(controllers);
        // Después del reposo: en los huesos que comparten manda el último. Sin fundido porque los clips salen del reposo y vuelven a él.
        controllers.add(new AnimationController<>(this, "Scene", 0, state -> {
            String clip = shownClip();
            if (clip.isEmpty()) {
                shownScene = "";
                return PlayState.STOP;
            }
            if (!clip.equals(shownScene)) {
                shownScene = clip;
                state.getController().forceAnimationReset();
            }
            MasterScene def = MasterScene.byClip(clip);
            String name = "scene." + clip;
            if (com.hmc.zenkai.feature.master.MasterLife.walks(clip)) return state.setAndContinue(RawAnimation.begin().thenLoop(name));
            return state.setAndContinue(def != null && def.ticks == 0 ? RawAnimation.begin().thenPlay(name + "_start").thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }));
    }

    /** La columna de luz llega muy por encima de su cabeza: sin esto desaparecería al mirar hacia arriba. */
    @Override
    public @NotNull net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        var box = super.getBoundingBoxForCulling();
        return isTravelling() ? box.inflate(1, 0, 1).expandTowards(0, 24, 0) : box;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, LOOK_RANGE));
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;   // una sola réplica por clic
        if (!this.level().isClientSide && player instanceof ServerPlayer sp) {
            // En la prueba de Korin el clic de quien la hace es intentar agarrar el frasco.
            if (scene != null && scene.trial != null && scene.player == sp) {
                scene.trial.grab(this);
                return InteractionResult.sidedSuccess(false);
            }
            if (refuseWhileActing(sp)) return InteractionResult.sidedSuccess(false);
            life.interrupt();   // deja lo que hiciera y atiende
            boolean firstMeeting = MasterManager.meet(sp, masterId());
            MasterManager.Result r = MasterManager.check(sp, masterId(), this);
            if (r == MasterManager.Result.TOO_FAR) return InteractionResult.sidedSuccess(this.level().isClientSide);

            // Agachado = el favor del maestro (Korin y sus semillas); de pie = hablar con él. Separados porque son dos
            // cosas distintas y mezclarlas en un clic hace que el jugador nunca sepa cuál va a pasar.
            if (r.ok() && !firstMeeting && player.isShiftKeyDown() && offerFavor(sp)) {
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }

            // El maestro SIEMPRE habla primero: la tienda solo se abre si el jugador elige «Quiero aprender»
            // (onDialogueChoice). Cerrar la charla sin elegir no abre nada.
            List<Component> pages = new ArrayList<>();
            if (firstMeeting) {
                pages.add(Component.translatable("dialogue.zenkai.master." + masterId() + ".first_meeting"));
            }
            if (r.ok()) {
                if (!firstMeeting) {
                    pages.add(greeting(sp));
                }
            } else {
                Component no = MasterManager.rejection(sp, masterId(), r);
                if (no != null) pages.add(no);
            }
            if (pages.isEmpty()) return InteractionResult.sidedSuccess(this.level().isClientSide);
            List<OpenDialoguePayload.Choice> choices = new ArrayList<>();
            if (r.ok()) {
                choices.add(new OpenDialoguePayload.Choice("learn",
                        Component.translatable(openKey())));
            }
            choices.add(DialogueService.leave());
            DialogueService.open(sp, this, pages, choices);
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    private void openShop(ServerPlayer sp) {
        PacketDistributor.sendToPlayer(sp, new OpenMasterPayload(masterId(), this.getId(), serviceEntries(sp)));
    }

    /** «Quiero aprender»: el cliente lo pide desde el diálogo; se revalida la admisión como en cualquier compra. */
    @Override
    public void onDialogueChoice(ServerPlayer sp, String choiceId) {
        if (!"learn".equals(choiceId)) return;
        if (!MasterManager.check(sp, masterId(), this).ok()) return;
        openShop(sp);
    }

    /** Lo que este maestro da además de enseñar. Por defecto nada: devolver false hace que
     *  el shift-clic caiga en la tienda, así que un maestro sin favor no se queda mudo. */
    protected boolean offerFavor(ServerPlayer sp) { return false; }

    /** Lo que este maestro ofrece desde la pestaña "Servicios" de su pantalla. Por defecto
     *  ninguno, y entonces la pestaña no sale. */
    protected List<MasterService> services() { return List.of(); }

    /** Resuelve services() a lo que de verdad viaja por red — la etiqueta ya calculada para
     *  ESTE jugador (ver MasterService.label). También la usa MasterServicePacket tras un
     *  claim exitoso, para refrescar la pantalla sin reabrirla. */
    /** Los propios del maestro más los que registran los addons (api/master/MasterServiceRegistry), en ese orden. */
    private List<MasterService> allServices() {
        List<MasterService> extra = com.hmc.zenkai.api.master.MasterServiceRegistry.forMaster(masterId());
        List<MasterService> all = new java.util.ArrayList<>(services());
        all.addAll(com.hmc.zenkai.feature.pose.PoseLessons.services(masterId()));
        all.addAll(extra);
        return all;
    }

    public List<OpenMasterPayload.ServiceEntry> serviceEntries(ServerPlayer sp) {
        return allServices().stream()
                .filter(s -> com.hmc.zenkai.feature.master.MasterServiceRules.enabled(sp, masterId(), s.id()))
                .map(s -> new OpenMasterPayload.ServiceEntry(s.id(), s.label(sp),
                        s.available(sp), s.tooltip(sp), s.description(sp),
                        com.hmc.zenkai.feature.master.MasterServiceRules.view(masterId(), s)))
                .toList();
    }

    /** El servicio con ese id, o null si este maestro no lo tiene. Usado por MasterServicePacket
     *  para resolver un clic del cliente sin que el paquete tenga que llevar más que el id. */
    public MasterService service(String id) {
        for (MasterService s : allServices()) {
            if (s.id().equals(id)) return s;
        }
        return null;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100.0f)
                .add(Attributes.MOVEMENT_SPEED, 0.0f);
    }

    /** Sin jugador cerca vuelve a su orientación de reposo. Mismo truco que Yemma: sin esto
     *  se quedan mirando hacia donde estuvo el último jugador, para siempre. */
    @Override
    public void aiStep() {
        super.aiStep();
        if (this.level().isClientSide) return;
        if (scene != null) {
            if (MasterScenes.tick(this, scene)) endScene();
            return;
        }

        if (visitUntil > 0 && !away && !isTravelling() && level().getGameTime() >= visitUntil) {
            com.hmc.zenkai.feature.master.DivineVisit.leave(this);
        }
        if (!away) life.tick();
        if (isRemoved() || life.wandering()) return;

        if (this.level().getNearestPlayer(this, LOOK_RANGE) == null) {
            // Girando y no de golpe: puede venir de un paseo.
            float yaw = net.minecraft.util.Mth.approachDegrees(getYRot(), restYaw(), 10f);
            this.setYRot(yaw);
            this.setYBodyRot(yaw);
            this.setYHeadRot(yaw);
            this.getNavigation().stop();
        }
    }
}