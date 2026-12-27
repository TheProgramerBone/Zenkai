package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.FriezaForceEntity;
import com.hmc.zenkai.content.entity.namek.GinyuEntity;
import com.hmc.zenkai.feature.combat.BodySwap;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Dibujo del Cambio de Ginyu ({@link BodySwap}): en el sitio de cada uno se pinta un doble del otro. Los dobles son entidades
 * solo de cliente que nunca entran al mundo. En primera persona cada uno sigue viendo sus propias manos,
 * también al golpear: ahí PAL dibuja al jugador entero con solo los brazos visibles, y el doble de Ginyu tapaba la pantalla.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class BodySwapLooks {
    private BodySwapLooks() {}

    private static final class PlayerDouble extends RemotePlayer {
        int stepped = -1;

        PlayerDouble(ClientLevel level, GameProfile profile) { super(level, profile); }

        void stepSwing() {
            oAttackAnim = attackAnim;
            updateSwingTime();
        }
    }

    private static final class GinyuDouble {
        final FriezaForceEntity entity;
        int stepped = -1;
        boolean swung;

        GinyuDouble(FriezaForceEntity entity) { this.entity = entity; }
    }

    private static final Map<GinyuEntity, PlayerDouble> PLAYERS = new WeakHashMap<>();
    private static final Map<AbstractClientPlayer, GinyuDouble> GINYUS = new WeakHashMap<>();

    /** Posición, giros y paso de {@code from}, para que el doble ande igual. */
    private static void follow(LivingEntity d, LivingEntity from, boolean newTick) {
        d.tickCount = from.tickCount;
        d.setPos(from.position());
        d.xo = from.xo; d.yo = from.yo; d.zo = from.zo;
        d.xOld = from.xOld; d.yOld = from.yOld; d.zOld = from.zOld;
        d.setYRot(from.getYRot()); d.yRotO = from.yRotO;
        d.setXRot(from.getXRot()); d.xRotO = from.xRotO;
        d.yBodyRot = from.yBodyRot; d.yBodyRotO = from.yBodyRotO;
        d.yHeadRot = from.yHeadRot; d.yHeadRotO = from.yHeadRotO;
        d.setOnGround(from.onGround());
        d.hurtTime = from.hurtTime;
        d.setDeltaMovement(from.getX() - from.xo, from.getY() - from.yo, from.getZ() - from.zo);
        if (newTick) d.walkAnimation.update(Math.min(1f, (float) d.getDeltaMovement().horizontalDistance() * 4f), 0.4f);
    }

    /** Ginyu con el cuerpo del jugador. @return false si no hay cambio y toca su dibujo normal */
    static boolean drawAsPlayer(GinyuEntity ginyu, float yaw, float partialTick, PoseStack ps, MultiBufferSource buffers, int light) {
        if (!(ginyu.level().getEntity(ginyu.swapPartner()) instanceof AbstractClientPlayer real)) return false;
        PlayerDouble d = PLAYERS.get(ginyu);
        if (d == null || d.level() != ginyu.level() || !d.getUUID().equals(real.getUUID())) {
            d = new PlayerDouble((ClientLevel) ginyu.level(), real.getGameProfile());
            d.setId(-4_000_000 - ginyu.getId());
            PLAYERS.put(ginyu, d);
        }
        // Las mismas fichas que el jugador, por referencia: raza, forma, pelo y cara salen iguales aunque cambien a mitad.
        d.setData(ZenkaiDataAttachments.PLAYER_STATS.get(), real.getData(ZenkaiDataAttachments.PLAYER_STATS.get()));
        d.setData(ZenkaiDataAttachments.PLAYER_VISUAL.get(), real.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get()));
        d.setData(ZenkaiDataAttachments.PLAYER_FORM.get(), real.getData(ZenkaiDataAttachments.PLAYER_FORM.get()));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (d.getItemBySlot(slot) != real.getItemBySlot(slot)) d.setItemSlot(slot, real.getItemBySlot(slot));
        }
        boolean newTick = d.stepped != ginyu.tickCount;
        follow(d, ginyu, newTick);
        if (newTick) {
            d.stepped = ginyu.tickCount;
            if (ginyu.swinging) {
                ginyu.swinging = false;
                d.swing(InteractionHand.MAIN_HAND);
            }
            d.stepSwing();
        }
        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(d).render(d, yaw, partialTick, ps, buffers, light);
        return true;
    }

    /** El jugador con el cuerpo de Ginyu. Primero de los oyentes: cancelado, ni la ropa ni la piel de raza se llegan a preparar. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPlayer(RenderPlayerEvent.Pre e) {
        if (!(e.getEntity() instanceof AbstractClientPlayer p) || p instanceof PlayerDouble || BodySwap.of(p) == null) return;
        if (com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode.isFirstPersonPass()) return;
        GinyuDouble d = ginyuFor(p);
        if (d == null) return;
        e.setCanceled(true);
        boolean newTick = d.stepped != p.tickCount;
        follow(d.entity, p, newTick);
        if (newTick) {
            d.stepped = p.tickCount;
            if (p.swinging && !d.swung) {
                d.entity.getAnimatableInstanceCache().getManagerForId(d.entity.getId())
                        .tryTriggerAnimation(FriezaForceEntity.MELEE_CONTROLLER, "punch_r");
            }
            d.swung = p.swinging;
        }
        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(d.entity).render(d.entity,
                p.getViewYRot(e.getPartialTick()), e.getPartialTick(), e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight());
    }

    private static @Nullable GinyuDouble ginyuFor(AbstractClientPlayer p) {
        GinyuDouble d = GINYUS.get(p);
        if (d != null && d.entity.level() == p.level()) return d;
        GinyuEntity created = ModEntities.GINYU.get().create(p.level());
        if (created == null) return null;
        created.setId(-5_000_000 - p.getId());
        GINYUS.put(p, d = new GinyuDouble(created));
        return d;
    }

    /** El renderer de Ginyu: el de cualquier luchador, salvo mientras lleva el cuerpo de otro. */
    public static final class Renderer extends GenericGeoRenderer<GinyuEntity> {
        public Renderer(net.minecraft.client.renderer.entity.EntityRendererProvider.Context ctx) {
            super(ctx, new FighterGeoModel<>("ginyu"), 0.5f);
            addRenderLayer(new HeadGearGeoLayer<>(this));
        }

        @Override
        public void render(@NotNull GinyuEntity g, float yaw, float partialTick, @NotNull PoseStack ps, @NotNull MultiBufferSource buffers, int light) {
            if (!drawAsPlayer(g, yaw, partialTick, ps, buffers, light)) super.render(g, yaw, partialTick, ps, buffers, light);
        }
    }
}
