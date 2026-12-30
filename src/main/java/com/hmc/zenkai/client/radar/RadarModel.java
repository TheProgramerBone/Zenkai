package com.hmc.zenkai.client.radar;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.item.DragonRadarItem;
import com.hmc.zenkai.feature.radar.DragonBallTracker.Ball;
import com.hmc.zenkai.feature.radar.RadarTier;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pantalla en vivo del Radar del Dragón: el modelo del ítem de siempre más unos quads que se recalculan en cada fotograma
 * (puntos, flecha y barrido). Arriba en la pantalla = hacia donde mira el jugador. Al salir de {@code ItemOverrides} vale igual
 * en la mano y en la barra de acceso. Solo lo ve quien lo lleva: los pulsos no se mandan a nadie más.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class RadarModel extends BakedModelWrapper<BakedModel> {

    // Medidas de la textura de 64x64 (tools/gen_dragon_radar.py): centro de la pantalla y radio útil para las marcas.
    private static final float CX = 32, CY = 36, RADIUS = 17, RIM = 18.5f;
    /** Justo delante de la cara del ítem generado, que acaba en 8,5/16. */
    private static final float FRONT = 8.5f / 16f + 0.004f;

    /** Celdas de 8x8 de {@code dragon_ball_radar_marks}. */
    private enum Mark { BALL, NEAREST, CARRIED, SWEEP }

    private final ItemOverrides overrides;

    private RadarModel(BakedModel original) {
        super(original);
        this.overrides = new ItemOverrides() {
            @Override
            public BakedModel resolve(@NotNull BakedModel model, @NotNull ItemStack stack, @Nullable ClientLevel level,
                                      @Nullable LivingEntity entity, int seed) {
                BakedModel base = original.getOverrides().resolve(original, stack, level, entity, seed);
                LocalPlayer player = Minecraft.getInstance().player;
                if (base == null || player == null || entity != null && entity != player || !DragonRadarItem.isActive(stack)) return base;
                return new Live(base, marks(player, stack));
            }
        };
    }

    @Override
    public @NotNull ItemOverrides getOverrides() { return overrides; }

    /** El modelo ya resuelto más las marcas. BakedModelWrapper delega en el original y las perdería: por eso devuelve `this`. */
    private static final class Live extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> marks;

        Live(BakedModel base, List<BakedQuad> marks) { super(base); this.marks = marks; }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand) {
            List<BakedQuad> base = originalModel.getQuads(state, side, rand);
            if (side != null) return base;
            List<BakedQuad> all = new ArrayList<>(base);
            all.addAll(marks);
            return all;
        }

        @Override
        public @NotNull BakedModel applyTransform(@NotNull ItemDisplayContext ctx, @NotNull com.mojang.blaze3d.vertex.PoseStack pose, boolean left) {
            originalModel.applyTransform(ctx, pose, left);
            return this;
        }

        @Override
        public @NotNull List<BakedModel> getRenderPasses(@NotNull ItemStack stack, boolean fabulous) { return List.of(this); }
    }

    // ── Marcas ───────────────────────────────────────────────────────────────

    private static List<BakedQuad> marks(LocalPlayer player, ItemStack stack) {
        List<BakedQuad> out = new ArrayList<>();
        boolean near = DragonRadarItem.scale(stack) <= RadarTier.scales(1)[0];
        // El cristal encendido alumbra: se repite encima, con luz propia, para que se lea igual de noche que de día.
        bake(out, near ? GLASS_NEAR : GLASS, FRONT, new float[]{0, 0, 0, 1, 1, 1, 1, 0}, 0, 0, 0, 64, 64, 64, 64, 0);
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        float time = player.tickCount + partial;
        if (RadarClientState.searching()) {
            double a = time * 0.12;
            line(out, (float) Math.sin(a), (float) -Math.cos(a));
        }

        Vec3 eye = player.getPosition(partial);
        double yaw = Math.toRadians(player.getViewYRot(partial));
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double scale = DragonRadarItem.scale(stack);
        Ball nearest = RadarClientState.nearest(player);
        int layer = 1;
        for (Ball b : RadarClientState.balls()) {
            double dx = b.pos().getX() + 0.5 - eye.x, dz = b.pos().getZ() + 0.5 - eye.z;
            // Derecha del jugador = (-fz, fx).
            double right = -dx * fz + dz * fx, ahead = dx * fx + dz * fz, dist = Math.sqrt(dx * dx + dz * dz);
            boolean main = b == nearest;
            Mark mark = b.carried() ? Mark.CARRIED : main ? Mark.NEAREST : Mark.BALL;
            float z = FRONT + 0.001f * ++layer;
            if (dist <= scale) {
                float size = main ? 1.6f + 0.35f * Mth.sin(time * 0.35f) : 1f;
                float x = CX + (float) (right / scale * RADIUS), y = CY - (float) (ahead / scale * RADIUS);
                quad(out, mark, z, x - size, y - size, x - size, y + size, x + size, y + size, x + size, y - size);
            } else {
                float ux = (float) (right / dist), uy = (float) (-ahead / dist);
                float len = main ? 6f : 3f, half = main ? 3.2f : 1.6f;
                float tx = CX + ux * RIM, ty = CY + uy * RIM, bx = tx - ux * len, by = ty - uy * len;
                // Triángulo: la punta va repetida.
                quad(out, mark, z, tx, ty, bx + uy * half, by - ux * half, bx - uy * half, by + ux * half, tx, ty);
            }
        }
        return out;
    }

    private static void line(List<BakedQuad> out, float ux, float uy) {
        float w = 0.5f, ex = CX + ux * RIM, ey = CY + uy * RIM;
        quad(out, Mark.SWEEP, FRONT + 0.001f, CX + uy * w, CY - ux * w, CX - uy * w, CY + ux * w, ex - uy * w, ey + ux * w, ex + uy * w, ey - ux * w);
    }

    /** Cuatro puntos en píxeles de la textura; se ordenan aquí para que la cara mire al frente (la Y crece hacia abajo: área negativa). */
    private static void quad(List<BakedQuad> out, Mark mark, float z, float... p) {
        float area = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            area += p[i * 2] * p[j * 2 + 1] - p[j * 2] * p[i * 2 + 1];
        }
        // El centro de su celda de color: lejos del borde, para que los mipmaps no mezclen dos.
        float u = (mark.ordinal() % 2 * 8 + 4) / 16f, v = (mark.ordinal() / 2 * 8 + 4) / 16f;
        if (area >= 0) p = new float[]{p[6], p[7], p[4], p[5], p[2], p[3], p[0], p[1]};
        bake(out, MARKS, z, new float[]{u, v, u, v, u, v, u, v}, p);
    }

    private static void bake(List<BakedQuad> out, ResourceLocation texture, float z, float[] uv, float... p) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texture);
        QuadBakingVertexConsumer c = new QuadBakingVertexConsumer();
        c.setSprite(sprite);
        c.setDirection(Direction.SOUTH);
        c.setTintIndex(-1);
        c.setShade(false);
        for (int k = 0; k < 4; k++) {
            // Normal a 45°: las dos luces del mundo suman el máximo mire a donde mire el jugador. Con la de frente (0, 0, 1) la
            // pantalla se apagaba al girarse.
            c.addVertex(p[k * 2] / 64f, 1f - p[k * 2 + 1] / 64f, z).setColor(0xFFFFFFFF)
                    .setUv(sprite.getU(uv[k * 2]), sprite.getV(uv[k * 2 + 1])).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0.7071f, 0.7071f);
        }
        out.add(c.bakeQuad());
    }

    // ── Registro ─────────────────────────────────────────────────────────────

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path); }

    private static final ResourceLocation MARKS = id("item/dragon_balls/dragon_ball_radar_marks"),
            GLASS = id("item/dragon_balls/dragon_ball_radar_glass"), GLASS_NEAR = id("item/dragon_balls/dragon_ball_radar_glass_near");

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        event.getModels().computeIfPresent(ModelResourceLocation.inventory(id("dragon_ball_radar")), (k, m) -> new RadarModel(m));
    }

    /** La capa 1 es el botón: su color es el nivel. */
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tint) -> tint == 1 ? 0xFF000000 | RadarTier.color(RadarTier.level(stack)) : 0xFFFFFFFF,
                ModItems.DRAGON_BALL_RADAR.get());
    }

    /** {@code zenkai:screen}: 0 apagado, 0,25 sin batería, 0,5 encendido, 1 encendido y de cerca (rejilla ancha). */
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(ModItems.DRAGON_BALL_RADAR.get(), id("screen"), (stack, level, entity, seed) -> {
            if (DragonRadarItem.isActive(stack)) return DragonRadarItem.scale(stack) <= RadarTier.scales(1)[0] ? 1f : 0.5f;
            return DragonRadarItem.isEmpty(stack) ? 0.25f : 0f;
        }));
    }
}
