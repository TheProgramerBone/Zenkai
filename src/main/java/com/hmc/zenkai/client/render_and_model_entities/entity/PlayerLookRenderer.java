package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.armor.ArmorSets;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.face.FaceCategory;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.mojang.authlib.GameProfile;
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

    private static final class Doll extends RemotePlayer {
        Doll(ClientLevel level, GameProfile profile) { super(level, profile); }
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
        v.setFacePart(FaceCategory.EYES, zenkai("eyes/" + look.eyes()));
        v.setFacePart(FaceCategory.MOUTH, zenkai("mouth/" + look.mouth()));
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
        entityRenderDispatcher.getRenderer(d).render(d, yaw, partialTick, ps, buffers, light);
        super.render(npc, yaw, partialTick, ps, buffers, light);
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
