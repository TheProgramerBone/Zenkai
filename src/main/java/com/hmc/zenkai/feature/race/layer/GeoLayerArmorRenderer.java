package com.hmc.zenkai.feature.race.layer;

import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import software.bernie.geckolib.util.Color;

public class GeoLayerArmorRenderer extends GeoArmorRenderer<GeoLayerArmorItem> {

    /**
     * Pasada de IMAGEN RESIDUAL (AfterImageClient): distinto de 0 = ARGB de la silueta. Mientras
     * está puesto, el arte GeckoLib entero del mod (pelo, cola, halo) se dibuja como una silueta
     * plana translúcida de ese color, sin capas de cara/tinte, y no se oculta por invisibilidad.
     * Solo hilo de render, y lo pone y quita siempre el mismo bloque try/finally.
     */
    public static int ghostArgb = 0;

    public static boolean isGhostPass() { return ghostArgb != 0; }

    public GeoLayerArmorRenderer(GeoLayerArmorItem item) {
        super(new GeoLayerArmorModel());
        // Tinte de cuerpo multicapa (detalle + líneas) — razas multicolor (Namek).
        // VA ANTES que la cara: las capas se ejecutan en el orden en que se añaden y, a igual
        // profundidad, gana el ÚLTIMO pase. Con la cara primero, cualquier _layer_N que cubriera
        // los píxeles de la cara la tapaba: pasó con la forma final arcosiana, cuya cara está
        // pintada con el color de armadura (capa 2) y se quedaba sin ojos ni boca (2026-10-10).
        if (item.hasBodyTint()) {
            addRenderLayer(new BodyTintGeoLayer(this));
        }
        // Cara (ojos/cejas/nariz/boca) solo para items de cuerpo (no pelo). Una sola capa que
        // recorre las categorías del catálogo, ver FaceOverlayGeoLayer. Siempre por encima del tinte.
        if (item.hasFaceOverlays()) {
            addRenderLayer(new MorphSkinLayer());
            // Sangre por vida baja (opción de cliente): ANTES que la cara para que ojos y boca queden encima.
            addRenderLayer(new BloodGeoLayer(this));
            faceLayer = new FaceOverlayGeoLayer(this);
            addRenderLayer(faceLayer);
        }
        if (item.hasDyeTint()) {
            addRenderLayer(new DyedTintGeoLayer(this));
        }
    }

    /**
     * GeckoLib copia del modelo del jugador la rotación y la posición de cada parte, pero NO la escala. PAL sí la escribe en las
     * partes (clips que hinchan o estiran huesos, p. ej. el paso entre formas del Arcosiano), y sin copiarla el cuerpo de raza, el
     * pelo y la cola se quedaban de su tamaño. Se copia en cada pintado, también el 1: el BakedGeoModel es compartido.
     */
    @Override
    protected void applyBaseTransformations(net.minecraft.client.model.HumanoidModel<?> base) {
        super.applyBaseTransformations(base);
        copyScale(base.head, head);
        copyScale(base.body, body);
        copyScale(base.rightArm, rightArm);
        copyScale(base.leftArm, leftArm);
        copyScale(base.rightLeg, rightLeg);
        copyScale(base.leftLeg, leftLeg);
        copyScale(base.rightLeg, rightBoot);
        copyScale(base.leftLeg, leftBoot);
        raiseNpcScouter();
    }

    /** {@code zenkai:scouter_height}: se suma a la posición que GeckoLib acaba de escribir en el hueso, así que no se acumula. */
    private void raiseNpcScouter() {
        ItemStack stack = getCurrentStack();
        if (head == null || stack == null || getCurrentEntity() instanceof Player) return;
        Float height = stack.get(com.hmc.zenkai.registry.ModDataComponents.SCOUTER_HEIGHT.get());
        if (height != null) head.setPosY(head.getPosY() + height);
    }

    /** Copia la escala de una parte vanilla a su hueso GeckoLib (si el modelo lo tiene). La usa también {@code ZenkaiArmorRenderer}. */
    public static void copyScale(net.minecraft.client.model.geom.ModelPart from,
                                 @org.jetbrains.annotations.Nullable software.bernie.geckolib.cache.object.GeoBone to) {
        if (to == null) return;
        to.setScaleX(from.xScale);
        to.setScaleY(from.yScale);
        to.setScaleZ(from.zScale);
    }

    /**
     * Invisibilidad: el arte GeckoLib del mod (pelo, cola, halo, scouter, pesas...) NO se dibuja
     * mientras su dueño está "esfumado" (Paso rápido) ni con una poción de invisibilidad. La
     * armadura vainilla sí se queda (como en el juego base), pero esto es nuestro: pelo o cola
     * flotando sin cuerpo era un fallo. firePreRenderEvent devuelve false = GeckoLib no pinta nada.
     */
    @Override
    public boolean firePreRenderEvent(com.mojang.blaze3d.vertex.PoseStack poseStack,
                                      software.bernie.geckolib.cache.object.BakedGeoModel model,
                                      net.minecraft.client.renderer.MultiBufferSource bufferSource,
                                      float partialTick, int packedLight) {
        if (!isGhostPass() && getCurrentEntity() != null
                && com.hmc.zenkai.client.AfterImageClient.isVanished(getCurrentEntity())) {
            return false;
        }
        return super.firePreRenderEvent(poseStack, model, bufferSource, partialTick, packedLight);
    }

    /** Cada pieza del cuerpo empieza un grupo de dibujado nuevo: si no, Iris puede pintar la base sobre la cara y las capas. */
    @Override
    public void renderToBuffer(com.mojang.blaze3d.vertex.PoseStack poseStack,
                               @org.jetbrains.annotations.Nullable com.mojang.blaze3d.vertex.VertexConsumer buffer,
                               int packedLight, int packedOverlay, int colour) {
        if (getAnimatable() != null && getAnimatable().hasFaceOverlays()) {
            com.hmc.zenkai.compat.IrisCompat.splitDrawGroup(
                    net.minecraft.client.Minecraft.getInstance().renderBuffers().bufferSource());
        }
        super.renderToBuffer(poseStack, buffer, packedLight, packedOverlay, colour);
    }

    /** En la pasada de imagen residual, silueta plana translúcida (textura blanca, sin cutout). */
    @Override
    public net.minecraft.client.renderer.RenderType getRenderType(GeoLayerArmorItem animatable,
            net.minecraft.resources.ResourceLocation texture,
            @org.jetbrains.annotations.Nullable net.minecraft.client.renderer.MultiBufferSource bufferSource,
            float partialTick) {
        if (isGhostPass()) {
            return net.minecraft.client.renderer.RenderType.entityTranslucentEmissive(
                    net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/misc/white.png"));
        }
        return super.getRenderType(animatable, texture, bufferSource, partialTick);
    }

    /** Sin capas (cara, tinte) en la imagen residual: serían pasadas a color pleno encima de la silueta. */
    @Override
    public java.util.List<software.bernie.geckolib.renderer.layer.GeoRenderLayer<GeoLayerArmorItem>> getRenderLayers() {
        return isGhostPass() ? java.util.List.of() : super.getRenderLayers();
    }

    /**
     * Tiñe el modelo con el color del canal indicado por el item, leído del jugador que lo "lleva".
     * REQUISITO: la textura debe estar en ESCALA DE GRISES para que el tinte multiplique bien.
     *
     * Color FIJO por forma (p. ej. cola/pelo con un tono propio por transformación, independiente
     * de lo que el jugador haya elegido en piel/pelo): si el stack trae DYED_COLOR, ese color GANA
     * sobre el canal. Quien lo pone es el resolver correspondiente (TailResolver/HairResolver),
     * leyendo FormDef.tailRgb()/hairRgb() de la forma activa — el jugador jamás "lleva" estos
     * ítems de verdad (son virtuales, inyectados solo para el render), así que no hace falta pasar
     * por .dyeTint()/DyedTintGeoLayer (eso es para tintes vanilla reales, craftear con tinte).
     */
    @Override
    public Color getRenderColor(GeoLayerArmorItem animatable, float partialTick, int packedLight) {
        if (isGhostPass()) {
            return Color.ofARGB((ghostArgb >>> 24) & 0xFF, (ghostArgb >> 16) & 0xFF,
                    (ghostArgb >> 8) & 0xFF, ghostArgb & 0xFF);
        }
        ItemStack current = getCurrentStack();
        if (current != null && com.hmc.zenkai.feature.race.hair.HairStacks.isStrandHair(current)) return Color.WHITE;
        // OJO: un ítem con capa de tinte propia (dyeTint, p. ej. el scouter: solo el CRISTAL se tiñe, por su máscara _tint.png)
        // NO debe teñir aquí la pasada base con el DYED_COLOR: pintaba el aparato entero del color del tinte (2026-11-02).
        // Su tinte lo pone DyedTintGeoLayer. Esta rama es solo para los ítems virtuales de color fijo por forma (pelo, cola).
        if (current != null && !animatable.hasDyeTint() && current.has(DataComponents.DYED_COLOR)) {
            return Color.ofOpaque(DyedItemColor.getOrDefault(current, 0xFFFFFF));
        }

        GeoLayerArmorItem.ColorChannel ch = animatable.getColorChannel();
        if (ch == GeoLayerArmorItem.ColorChannel.NONE) return Color.WHITE;

        Entity wearer = getCurrentEntity();
        if (!(wearer instanceof Player player)) return Color.WHITE;

        var visual = player.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get());
        // La capa 0 es la piel: si la forma activa le impone color (layer_colors), manda sobre el del jugador.
        var form = com.hmc.zenkai.feature.forms.FormDef.get(
                player.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId());
        int formSkin = form == null ? -1 : form.layerColor(0);
        int rgb = switch (ch) {
            case SKIN   -> formSkin >= 0 ? formSkin
                    : com.hmc.zenkai.feature.race.MajinFormLook.skin(player, visual.getSkinColorRgb());
            case HAIR   -> visual.getHairColorRgb();
            default     -> 0xFFFFFF;
        };

        return Color.ofOpaque(rgb);
    }



    /**
     * Reaplica en CADA pintado qué huesos se ocultan por casco real (casco/cuernos arcosianos,
     * antenas namek). Antes solo lo hacía GeoLayerArmorModel.setCustomAnimations: el BakedGeoModel
     * es compartido entre pintados y esa función no corre en cualquier pasada (p. ej. el muñeco
     * del inventario), así que el estado "oculto" de un jugador con casco se quedaba pegado y el
     * muñeco sin casco salía con la cabeza arcosiana sin el casco (captura 2026-10-06).
     */
    @Override
    public void preRender(com.mojang.blaze3d.vertex.PoseStack poseStack, GeoLayerArmorItem animatable,
                          software.bernie.geckolib.cache.object.BakedGeoModel model,
                          net.minecraft.client.renderer.MultiBufferSource bufferSource,
                          com.mojang.blaze3d.vertex.VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay, int colour) {
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, colour);
        boolean hide = GeoLayerArmorModel.wearerHasRealHeadwear;
        for (String name : animatable.getHideOnHelmetBones()) {
            boolean hideBone = GeoLayerArmorModel.underHelmet(name);
            model.getBone(name).ifPresent(b -> {
                b.setHidden(hideBone);
                b.setChildrenHidden(hideBone);
            });
        }
        GeoLayerArmorModel.applyArmorVolumes(model);
        // Oreja que tapa el scouter (#zenkai:covers_ear): se oculta con el scouter o con un casco real.
        for (String name : animatable.getHideOnEarGearBones()) {
            boolean hideEar = GeoLayerArmorModel.wearerHasEarGear || GeoLayerArmorModel.underHelmet(name);
            model.getBone(name).ifPresent(b -> {
                b.setHidden(hideEar);
                b.setChildrenHidden(hideEar);
            });
        }
        // Opciones de cuerpo del catálogo: solo se ven los huesos de la opción elegida en cada categoría (y
        // ninguno de la cabeza bajo un casco real, como las antenas namek). Cada opción lista sus huesos RAÍZ;
        // ocultar un hueso oculta también a sus hijos.
        for (var def : com.hmc.zenkai.feature.race.body.BodyCatalog.all()) {
            boolean chosen = def.name().equals(GeoLayerArmorModel.wearerBodyOptions.get(def.category()));
            boolean hideOpt = !chosen || (hide && com.hmc.zenkai.feature.race.body.BodyCatalog.HEAD.equals(def.category()));
            for (String bone : def.bones()) {
                model.getBone(bone).ifPresent(b -> {
                    b.setHidden(hideOpt);
                    b.setChildrenHidden(hideOpt);
                });
            }
        }
        // Apéndice del Majin más largo o recogido según la forma. El modelo se comparte entre pintados: se fija
        // en cada uno, también a 1 para quien no lo cambia.
        float appendage = getCurrentEntity() instanceof Player owner
                ? com.hmc.zenkai.feature.race.MajinFormLook.appendageScale(owner) : 1f;
        for (var def : com.hmc.zenkai.feature.race.body.BodyCatalog.all()) {
            if (!com.hmc.zenkai.feature.race.body.BodyCatalog.HEAD.equals(def.category())) continue;
            for (String name : def.bones()) {
                model.getBone(name).ifPresent(b -> {
                    b.setScaleX(appendage);
                    b.setScaleY(appendage);
                    b.setScaleZ(appendage);
                });
            }
        }
        if (!isReRender) {
            morphFeatures(model, animatable, partialTick);
            poseCape(model, getCurrentEntity(), partialTick);
        }
    }

    /** Textura y avance de la transición en curso del pintado actual (null = ninguna). */
    private net.minecraft.resources.ResourceLocation morphTexture;
    private float morphProgress;
    private GeoLayerArmorItem morphGoal;
    private com.hmc.zenkai.feature.forms.FormDef morphForm;
    private FaceOverlayGeoLayer faceLayer;

    private static boolean isArcosian(net.minecraft.resources.ResourceLocation model) {
        return model.getPath().startsWith("geo/races/arcosian_");
    }

    /** Funde sobre el cuerpo las texturas de la forma de destino: el color cambia a la vez que la forma. */
    private final class MorphSkinLayer extends software.bernie.geckolib.renderer.layer.GeoRenderLayer<GeoLayerArmorItem> {
        private MorphSkinLayer() { super(GeoLayerArmorRenderer.this); }

        @Override
        public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, GeoLayerArmorItem animatable,
                           software.bernie.geckolib.cache.object.BakedGeoModel model,
                           net.minecraft.client.renderer.RenderType renderType,
                           net.minecraft.client.renderer.MultiBufferSource bufferSource,
                           com.mojang.blaze3d.vertex.VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay) {
            if (morphTexture == null || morphProgress <= 0f) return;
            var backup = new java.util.ArrayList<java.util.List<software.bernie.geckolib.cache.object.GeoCube>>();
            if (!com.hmc.zenkai.client.longtransform.FeatureMorph.showOverlay(model, false, backup)) return;
            try {
                // El aspecto de un rasgo son varias texturas apiladas (base y capas de tinte): se funden todas, en su orden.
                int alpha = (int) (Math.min(1f, morphProgress) * 255f) << 24;
                int skin = morphForm.layerColor(0) >= 0 ? morphForm.layerColor(0)
                        : getRenderColor(animatable, partialTick, packedLight).argbInt();
                pass(morphTexture, alpha | (skin & 0xFFFFFF),
                        poseStack, animatable, model, bufferSource, partialTick, packedLight, packedOverlay);
                if (morphGoal.hasBodyTint() && getCurrentEntity() instanceof Player player) {
                    for (var layer : RaceLayerDiscovery.layersFor(morphGoal)) {
                        if (layer.index() == 0 || !layer.visibleFor(player, morphGoal)) continue;
                        pass(layer.texture(), alpha | (layer.rgb(player, morphForm) & 0xFFFFFF),
                                poseStack, animatable, model, bufferSource, partialTick, packedLight, packedOverlay);
                    }
                }
            } finally {
                com.hmc.zenkai.client.longtransform.FeatureMorph.hideOverlay(model, backup);
            }
            // La piel nueva tapa la cara pintada antes: se vuelve a pintar encima.
            var head = new java.util.ArrayList<java.util.List<software.bernie.geckolib.cache.object.GeoCube>>();
            if (!com.hmc.zenkai.client.longtransform.FeatureMorph.showOverlay(model, true, head)) return;
            try {
                faceLayer.render(poseStack, animatable, model, renderType, bufferSource, buffer, partialTick, packedLight, packedOverlay);
            } finally {
                com.hmc.zenkai.client.longtransform.FeatureMorph.hideOverlay(model, head);
            }
        }

        private void pass(net.minecraft.resources.ResourceLocation texture, int argb, com.mojang.blaze3d.vertex.PoseStack poseStack,
                          GeoLayerArmorItem animatable, software.bernie.geckolib.cache.object.BakedGeoModel model,
                          net.minecraft.client.renderer.MultiBufferSource bufferSource, float partialTick, int packedLight,
                          int packedOverlay) {
            var type = net.minecraft.client.renderer.RenderType.entityTranslucent(texture);
            getRenderer().reRender(model, poseStack, bufferSource, animatable, type, bufferSource.getBuffer(type),
                    partialTick, packedLight, packedOverlay, argb);
        }
    }

    /**
     * Antes de pintar el cuerpo de un jugador a mitad de una transformación larga, deforma cráneo, cuernos y púas hacia los del
     * cuerpo de destino ({@code FeatureMorph}). Se llama en cada pintado, también sin cambio pendiente: restaura el modelo.
     */
    private void morphFeatures(software.bernie.geckolib.cache.object.BakedGeoModel model, GeoLayerArmorItem animatable,
                               float partialTick) {
        software.bernie.geckolib.cache.object.BakedGeoModel target = null;
        float progress = 0f;
        morphTexture = null;
        var pending = getCurrentEntity() instanceof Player p
                ? com.hmc.zenkai.client.longtransform.LongTransformScene.morph(p, partialTick) : null;
        // Solo el cuerpo del Arcosiano: en otras razas el cuerpo de una forma no es una deformación del anterior (el Oozaru).
        if (pending != null && animatable.hasFaceOverlays() && isArcosian(animatable.getModelPath())) {
            var def = com.hmc.zenkai.feature.forms.FormRegistry.get(pending.form());
            var id = def == null ? null : def.bodyItem("head");
            if (id != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id) instanceof GeoLayerArmorItem goal
                    && isArcosian(goal.getModelPath())
                    && com.hmc.zenkai.feature.race.RaceTextureUtil.resourceExists(goal.getModelPath())) {
                target = getGeoModel().getBakedModel(goal.getModelPath());
                progress = pending.progress();
                morphTexture = goal.resolveTexture(getCurrentStack());
                morphGoal = goal;
                morphForm = def;
                morphProgress = progress;
                // getBakedModel deja al procesador mirando el último modelo pedido: se le devuelve el que se está pintando.
                getGeoModel().getBakedModel(animatable.resolveModel(getCurrentStack()));
            }
        }
        com.hmc.zenkai.client.longtransform.FeatureMorph.apply(model, target, progress, !GeoLayerArmorModel.wearerHasRealHeadwear);
    }

    /** Primer tramo de la capa que se mece como la vanilla (hoy la capa con peso, `weighted_cape`); ver {@link #poseCape}. */
    static final String CAPE_BONE = "capa";
    /**
     * Fracción del vaivén de la capa vanilla (CapeLayer): la entera, ≈32° andando y ≈42° a la carrera. La capa quieta
     * cuelga RECTA (pegada al cuerpo: pedido del usuario tras probarla dos veces, 2026-12-06), así que es el
     * vaivén lo que aparta la tela de las piernas (que en vanilla se balancean hasta ±60-80°) y de la mano que va atrás al
     * andar. Medido con `tools/visor_armadura.py` (poses andar/correr, que suman estos mismos grados): si cambia, cambiar
     * también el visor.
     */
    private static final float CAPE_SWING = 1.0F;
    /** Tope en grados: volando a toda velocidad la capa vanilla subiría 75° y se metería en la espalda al girar. */
    private static final float CAPE_MAX = 45.0F;

    /**
     * Reparte el vaivén entre los tramos de la capa ({@code capa}, {@code capa2}…, cada uno hijo del anterior): el primero
     * coge el giro que la aparta de brazos y piernas y los de abajo se abren un poco más, con una onda que baja por la tela
     * (casi nada en reposo, más cuanto más viento lleva). Una sola pieza girando se veía tiesa (usuario, 2026-12-27). La onda
     * solo suma hacia atrás: hacia delante metería la tela en las pantorrillas. `tools/visor_armadura.py` repite el reparto.
     */
    private static void poseCape(software.bernie.geckolib.cache.object.BakedGeoModel model,
                                 @org.jetbrains.annotations.Nullable Entity entity, float pt) {
        int n = 0;
        while (model.getBone(capeBone(n)).isPresent()) n++;
        if (n == 0) return;
        float swing = capeSwingDegrees(entity, pt);
        float time = entity == null ? 0.0F : entity.tickCount + pt;
        float before = 0.0F;
        for (int i = 0; i < n; i++) {
            float u = n == 1 ? 0.0F : i / (float) (n - 1);
            float wave = 1.0F + net.minecraft.util.Mth.sin(time * 0.11F - u * 3.2F);
            float angle = swing * (1.0F + 0.2F * u * (2.0F - u)) + u * (2.0F + swing * 0.12F) * wave;
            // Nunca hacia dentro: ahí la bisagra se abriría por fuera y se vería una raya entre tramos.
            angle = Math.max(angle, before);
            float turn = (float) Math.toRadians(angle - before);
            before = angle;
            model.getBone(capeBone(i)).ifPresent(b -> b.setRotX(b.getInitialSnapshot().getRotX() - turn));
        }
    }

    private static String capeBone(int i) {
        return i == 0 ? CAPE_BONE : CAPE_BONE + (i + 1);
    }

    /**
     * Grados que la capa se va hacia atrás, con la fórmula de CapeLayer de vanilla (la capa queda rezagada de la posición
     * del jugador: `xCloak` lo persigue a un 25 % por tick) sin su inclinación fija de 6°, que en Zenkai ya trae el modelo.
     */
    private static float capeSwingDegrees(@org.jetbrains.annotations.Nullable Entity entity, float pt) {
        if (!(entity instanceof Player p)) return 0.0F;
        double dx = net.minecraft.util.Mth.lerp(pt, p.xCloakO, p.xCloak) - net.minecraft.util.Mth.lerp(pt, p.xo, p.getX());
        double dy = net.minecraft.util.Mth.lerp(pt, p.yCloakO, p.yCloak) - net.minecraft.util.Mth.lerp(pt, p.yo, p.getY());
        double dz = net.minecraft.util.Mth.lerp(pt, p.zCloakO, p.zCloak) - net.minecraft.util.Mth.lerp(pt, p.zo, p.getZ());
        float yaw = net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot) * ((float) Math.PI / 180F);
        double sin = net.minecraft.util.Mth.sin(yaw), cos = -net.minecraft.util.Mth.cos(yaw);
        float vertical = net.minecraft.util.Mth.clamp((float) dy * 10.0F, -6.0F, 32.0F);
        float forward = net.minecraft.util.Mth.clamp((float) (dx * sin + dz * cos) * 100.0F, 0.0F, 150.0F);
        float bob = net.minecraft.util.Mth.lerp(pt, p.oBob, p.bob);
        vertical += net.minecraft.util.Mth.sin(net.minecraft.util.Mth.lerp(pt, p.walkDistO, p.walkDist) * 6.0F) * 32.0F * bob;
        if (p.isCrouching()) vertical += 25.0F;
        return net.minecraft.util.Mth.clamp((forward / 2.0F + vertical) * CAPE_SWING, 0.0F, CAPE_MAX);
    }

    /** Textura efectiva según el stack que se pinta (embudo único, ver resolveTexture). */
    @Override
    public net.minecraft.resources.ResourceLocation getTextureLocation(GeoLayerArmorItem animatable) {
        ItemStack stack = getCurrentStack();
        // Pelo por mechones: textura-rampa del color de pelo (tonos en Oklab, ver HairRampColors);
        // el modelo apunta cada cara a su franja. El color ya va en la textura (getRenderColor = blanco).
        if (stack != null && com.hmc.zenkai.feature.race.hair.HairStacks.isStrandHair(stack)) {
            int hair = strandHairRgb(stack);
            // Colores propios de los mechones (StrandColors): una columna por color, mezclada con
            // el de pelo según el peso que fija HairResolver (interruptor, forma que tiñe, transición).
            Integer weight = stack.get(com.hmc.zenkai.registry.ModDataComponents.HAIR_STRAND_COLORS.get());
            if (weight != null && weight > 0) {
                var palette = com.hmc.zenkai.feature.race.hair.strand.CustomHairCodes.palette(
                        com.hmc.zenkai.feature.race.hair.HairStacks.model(stack));
                if (palette != null && !palette.plain()) {
                    return com.hmc.zenkai.client.hair.HairRampTextures.forColors(palette.resolve(hair,
                            weight / (float) com.hmc.zenkai.feature.race.HairResolver.COLOR_STEPS));
                }
            }
            return com.hmc.zenkai.client.hair.HairRampTextures.forColor(hair);
        }
        return animatable.resolveTexture(stack);
    }

    /** Color de un pelo por mechones: el fijado en el stack (forma que tiñe) o el del jugador. */
    private int strandHairRgb(ItemStack stack) {
        if (stack.has(DataComponents.DYED_COLOR)) return DyedItemColor.getOrDefault(stack, 0xFFFFFF);
        if (getCurrentEntity() instanceof Player player) {
            return player.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get()).getHairColorRgb();
        }
        return 0x1A1A1A;
    }
}