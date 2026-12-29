package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.armor.ArmorSets;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.face.FaceCategory;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.client.ZenkaiTransitions;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.event.ZenkaiPalLayers;
import com.mojang.authlib.GameProfile;
import com.zigythebird.playeranim.accessors.IAnimatedPlayer;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * NPC que se ve EXACTAMENTE como un jugador: mismo cuerpo de raza, misma ropa, mismo peinado (DMZ incluido) y misma cara.
 * No tiene modelo ni textura propios: guarda un jugador remoto falso, solo de cliente y fuera del mundo, le pone su
 * {@link Look} y lo dibuja con el renderer del jugador en el sitio del NPC. Cualquier mejora del cuerpo, la ropa o el pelo
 * del jugador le llega sola. (Goku, Vegeta y Freezer como maestros; copiar los cubos a un geo propio salió distinto y mal.)
 */
public class PlayerLookRenderer<T extends LivingEntity> extends EntityRenderer<T> {

    /**
     * Aspecto del personaje. {@code form} null = sin transformar; {@code armor} null = sin ropa; {@code hair} admite
     * {@link PlayerVisualAttachment#HAIR_NONE}; {@code skin} -1 = la piel natural de la raza. Rasgos por nombre del catálogo.
     */
    public record Look(Race race, @Nullable String form, String hair, int hairRgb, @Nullable ArmorSets.Def armor,
                       String eyes, String mouth, int irisRgb, int skin) {}

    /** Quien lleva un manto SOBRE la ropa del pecho; lo pinta {@link com.hmc.zenkai.client.WeightGeoLayer} como si fuera la pesa de Curios. */
    public interface Mantled { ItemStack mantle(); }

    private static final class Doll extends RemotePlayer implements Mantled {
        ItemStack mantle = ItemStack.EMPTY;
        /** Clip de escena que está haciendo y último tick en que avanzó PAL. */
        String scene = "";
        /** Gesto que lleva puesto; null = su cara de siempre. */
        @Nullable com.hmc.zenkai.client.face.MasterFaces.Gesture gesture;
        int palTick = -1, cloakTick = -1;

        Doll(ClientLevel level, GameProfile profile) { super(level, profile); }

        /** La capa persigue al NPC un 25 % por tick, como en {@code Player.moveCloak}; el muñeco no tickea y se quedaba en el origen. */
        void dragCloak(LivingEntity npc) {
            if (cloakTick == npc.tickCount) return;
            boolean far = cloakTick < 0 || npc.distanceToSqr(xCloak, yCloak, zCloak) > 100;
            int steps = far ? 1 : net.minecraft.util.Mth.clamp(npc.tickCount - cloakTick, 1, 10);
            cloakTick = npc.tickCount;
            // Las piernas: el muñeco no tickea, así que su paso sale de lo que se mueve el NPC (como updateWalkAnimation).
            float moved = (float) net.minecraft.util.Mth.length(npc.getX() - npc.xo, 0, npc.getZ() - npc.zo);
            for (int i = 0; i < steps; i++) {
                walkAnimation.update(Math.min(moved * 4f, 1f), 0.4f);
                xCloakO = far ? npc.getX() : xCloak;
                yCloakO = far ? npc.getY() : yCloak;
                zCloakO = far ? npc.getZ() : zCloak;
                xCloak = xCloakO + (npc.getX() - xCloakO) * 0.25;
                yCloak = yCloakO + (npc.getY() - yCloakO) * 0.25;
                zCloak = zCloakO + (npc.getZ() - zCloakO) * 0.25;
            }
        }

        @Override
        public ItemStack mantle() { return mantle; }
    }

    private final Look look;
    private final Map<T, Doll> dolls = new WeakHashMap<>();

    public PlayerLookRenderer(EntityRendererProvider.Context ctx, Look look) {
        super(ctx);
        this.look = look;
        this.shadowRadius = 0.5f;
    }

    private static ResourceLocation zenkai(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    private Doll dress(T npc) {
        Doll d = new Doll((ClientLevel) npc.level(), new GameProfile(UUID.nameUUIDFromBytes(("zenkai_look_" + npc.getUUID()).getBytes()), "npc"));
        d.setId(-3_000_000 - npc.getId());
        var stats = d.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        stats.setRace(look.race());
        stats.setRaceChosen(true);
        PlayerVisualAttachment v = PlayerVisualAttachment.get(d);
        v.setHairStyle(look.hair().equals(PlayerVisualAttachment.HAIR_NONE) ? null : ResourceLocation.parse(look.hair()));
        v.setHairColorRgb(look.hairRgb());
        v.setEyeColorRgb(look.irisRgb());
        face(d, null);
        v.setSkinColorRgb(look.skin() >= 0 ? look.skin() : PlayerVisualAttachment.defaultSkinColorFor(look.race()));
        v.setCustomSkinColor(look.skin() >= 0);
        if (look.form() != null) d.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(zenkai(look.form()));
        if (look.armor() != null) {
            put(d, EquipmentSlot.HEAD, ArmorItem.Type.HELMET);
            put(d, EquipmentSlot.CHEST, ArmorItem.Type.CHESTPLATE);
            put(d, EquipmentSlot.LEGS, ArmorItem.Type.LEGGINGS);
            put(d, EquipmentSlot.FEET, ArmorItem.Type.BOOTS);
        }
        return d;
    }

    private void put(Doll d, EquipmentSlot slot, ArmorItem.Type type) {
        var item = ModItems.dbArmor(look.armor(), type);
        if (item != null) d.setItemSlot(slot, new ItemStack(item));
    }

    @Override
    public void render(@NotNull T npc, float yaw, float partialTick, @NotNull PoseStack ps, @NotNull MultiBufferSource buffers, int light) {
        if (npc.isInvisible()) return;   // Goku mientras acompaña al jugador
        Doll d = dolls.get(npc);
        if (d == null || d.level() != npc.level()) dolls.put(npc, d = dress(npc));
        d.tickCount = npc.tickCount;
        d.setPos(npc.position());
        d.xo = npc.xo; d.yo = npc.yo; d.zo = npc.zo;
        d.xOld = npc.xOld; d.yOld = npc.yOld; d.zOld = npc.zOld;
        d.setYRot(npc.getYRot()); d.yRotO = npc.yRotO;
        d.setXRot(npc.getXRot()); d.xRotO = npc.xRotO;
        d.yBodyRot = npc.yBodyRot; d.yBodyRotO = npc.yBodyRotO;
        d.yHeadRot = npc.yHeadRot; d.yHeadRotO = npc.yHeadRotO;
        d.setOnGround(true);
        d.dragCloak(npc);
        if (npc instanceof com.hmc.zenkai.content.entity.master.PiccoloEntity piccolo) weights(d, piccolo.isWeighted());
        if (npc instanceof ZenkaiMasterEntity master) act(d, master);
        entityRenderDispatcher.getRenderer(d).render(d, yaw, partialTick, ps, buffers, light);
        super.render(npc, yaw, partialTick, ps, buffers, light);
    }

    /** La capa y el turbante de Piccolo, que se quita y se vuelve a poner. */
    private static void weights(Doll d, boolean on) {
        if (on != d.mantle.isEmpty()) return;
        d.mantle = on ? new ItemStack(ModItems.WEIGHTED_CAPE.get()) : ItemStack.EMPTY;
        d.setItemSlot(EquipmentSlot.HEAD, on ? new ItemStack(ModItems.WEIGHTED_TURBAN.get()) : ItemStack.EMPTY);
    }

    /** Ojos y boca del gesto, o los suyos donde el gesto no diga nada. */
    private void face(Doll d, @Nullable com.hmc.zenkai.client.face.MasterFaces.Gesture g) {
        d.gesture = g;
        PlayerVisualAttachment v = PlayerVisualAttachment.get(d);
        v.setFacePart(FaceCategory.EYES, zenkai("eyes/" + (g != null && g.eyes() != null ? g.eyes() : look.eyes())));
        v.setFacePart(FaceCategory.MOUTH, zenkai("mouth/" + (g != null && g.mouth() != null ? g.mouth() : look.mouth())));
    }

    /** La escena del maestro, con los clips del jugador ({@code zenkai.master_<escena>}). El muñeco no está en el mundo: PAL avanza aquí. */
    private void act(Doll d, ZenkaiMasterEntity master) {
        String clip = com.hmc.zenkai.feature.master.MasterLife.walks(master.shownClip()) ? "" : master.shownClip();   // andar es el paso normal
        var gesture = com.hmc.zenkai.client.face.MasterFaces.now(master);
        if (gesture != d.gesture) face(d, gesture);
        if (clip.isEmpty() && d.scene.isEmpty()) return;
        if (!clip.equals(d.scene)) {
            d.scene = clip;
            var layer = (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(d, ZenkaiPalLayers.PHYS_LAYER);
            if (clip.isEmpty()) ZenkaiTransitions.stop(layer, 0);
            else ZenkaiTransitions.play(layer, zenkai("zenkai.master_" + clip), ZenkaiTransitions.COMBAT);
        }
        d.setItemSlot(EquipmentSlot.MAINHAND, master.sceneItem());
        if (d.palTick != d.tickCount) {
            d.palTick = d.tickCount;
            ((IAnimatedPlayer) (Object) d).playerAnimLib$getAnimProcessor().handleAnimations(0, true);
        }
    }

    @Override
    public @NotNull ResourceLocation getTextureLocation(@NotNull T npc) { return DefaultPlayerSkin.getDefaultTexture(); }

    /** El jugador falso no enseña su nombre inventado. */
    @EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
    public static final class NameTag {
        private NameTag() {}

        @SubscribeEvent
        public static void onNameTag(RenderNameTagEvent e) {
            if (e.getEntity() instanceof Doll) e.setCanRender(TriState.FALSE);
        }
    }
}
