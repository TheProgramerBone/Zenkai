package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiMouthShape;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiAxis;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiRibbon;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxFrameQueue;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxColors;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxCompositeRenderer;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxDebugMode;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxGeometry;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxMesh;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxProfile;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxRenderTypes;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxShape;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.registry.ModParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Render de proyectil de ki — reconstrucción completa del pipeline de VFX (2026-09-23, ver
 * .claude/trabajo/pendientes si queda algún resumen de sesión; el diseño en sí vive aquí y en el resto del
 * paquete {@code kivfx}).
 *
 * EL CUERPO (malla + envolvente + núcleo, shader o respaldo) VIVE EN {@link KiVfxCompositeRenderer},
 * compartido con la bola que se carga en la mano ({@link com.hmc.zenkai.client.KiVfxChargeRenderer})
 * — cargar y disparar son la MISMA energía, nunca cambian de aspecto en el instante del disparo.
 * Lo exclusivo de aquí, porque solo tiene sentido con un proyectil que VUELA, es la estela, los
 * rayos radiales, las chispas y la orientación por velocidad.
 *
 * LA ESCALA ES UNIFORME. La longitud de los haces va HORNEADA en la malla (ver KiVfxGeometry):
 * escalar Z aparte estiraría también el tubo de las hélices.
 *
 * Capas, de fuera hacia dentro: estela → halo → envolvente → cáscara → núcleo. Cada capa consulta
 * {@link KiVfxDebugMode#current()} para aislarse (ver STEP 11 de la auditoría).
 */
public class KiVfxProjectileRenderer extends EntityRenderer<KiProjectileEntity> {

    private static final int FULL_BRIGHT = 0xF000F0;

    /** Techo global de chispas por tick entre todos los proyectiles — una ráfaga de veinte bolas
     *  grandes pedía cientos de partículas por tick y hundía los frames sin diferencia visible. */
    private static final int SPARK_BUDGET_PER_TICK = 24;
    private static int sparkBudget = SPARK_BUDGET_PER_TICK;
    private static long sparkBudgetTick = Long.MIN_VALUE;

    /** Ticks tras el disparo en los que el cuerpo crece de 0 a tamaño completo. Solo afecta al
     *  CUERPO — el halo mantiene su alfa/tamaño normal desde el primer frame, a propósito, para
     *  no interferir con su propio pulso. */
    private static final float POP_TICKS = 5f;

    public KiVfxProjectileRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(KiProjectileEntity entity, float entityYaw, float partialTick,
                       PoseStack pose, MultiBufferSource buffer, int packedLight) {
        // Iris llama de nuevo a este render() en su pase de sombras. Lo de abajo (encolar,
        // partículas, consumeFxTick, afterglow) debe ocurrir UNA vez por frame: ver
        // IrisCompat.renderingShadowPass.
        if (IrisCompat.renderingShadowPass()) return;
        KiVfxProfile v = KiVfxProfile.of(entity.techniqueType());
        int rgb = entity.rgb();
        KiVfxDebugMode dbg = KiVfxDebugMode.current();

        // Lo que no viaja (BARRIER, la mecha de EXPLOSION) va pegado al dueño, y en primera
        // persona su cáscara puede llegar a envolver la cámara: se OCULTA TOTALMENTE ahí, no solo
        // atenuada.
        boolean hiddenFirstPerson = false;
        if (!entity.techniqueType().travels()) {
            Minecraft mc = Minecraft.getInstance();
            hiddenFirstPerson = entity.getOwner() == mc.player && mc.options.getCameraType().isFirstPerson();
        }

        // Congelada por "/zenkai debug kivfx": la posición nunca cambia, así que tick() nunca
        // construiría un historial de estela real.
        if (entity.isFrozen() && v.hasTrail() && entity.trailHistory().isEmpty()) {
            synthesizeFrozenTrail(entity, v);
        }

        // DIBUJADO DIFERIDO (ver KiVfxFrameQueue): aquí solo se encola; KiVfxBloomPipeline lo
        // reproduce en un stage fijo, una vez para el mundo y otra para el bloom. Lo que debe
        // pasar UNA sola vez por frame (partículas, consumeFxTick) se queda fuera de la tarea.
        if (!hiddenFirstPerson) {
            Vec3 center = visualFeet(entity, partialTick).add(0, entity.getBbHeight() * 0.5, 0);
            // Camino del cuerpo del haz (origen → cabeza, curvado si hubo HOMING): se calcula UNA
            // vez por frame y lo comparten las dos pasadas (mundo y bloom) y el afterglow.
            List<Vec3> columnPts = null;
            // Haz anclado: se ordena por el PUNTO MEDIO del tubo, no por la cabeza — un haz de
            // treinta bloques con la cabeza lejos tiene casi la totalidad del cuerpo cerca de la cámara.
            Vec3 head = center;
            if (v.column()) {
                columnPts = columnPath(entity, center);
                center = center.add(columnPts.get(0)).scale(0.5);
                KiBeamAfterglow.track(entity, v, columnPts);
                // Polvo donde el haz roza el suelo (P4.9); KiSmoke lo limita a 12 veces por segundo por haz.
                com.hmc.zenkai.client.fx.KiSmoke.beamGraze(entity.getId(), columnPts,
                        (float) entity.techniqueType().visualDiameter(entity.size()) * entity.drawScale(partialTick), rgb, entity.isClashHeld());
            }
            if (columnPts != null && !entity.isFrozen()) {
                float age = entity.tickCount + partialTick;
                Vec3 out = head.subtract(columnPts.get(0));
                float wide = (float) entity.techniqueType().visualDiameter(entity.size()) * entity.drawScale(partialTick);
                com.hmc.zenkai.client.fx.KiImpactFx.muzzle(entity.getId(), entity.getOwner(), columnPts.get(0), out, wide, age, rgb,
                        this.entityRenderDispatcher.camera.getPosition());
            }
            emitLight(entity, columnPts != null ? columnPts.get(0) : head, head);
            Vec3 fromCamera = center.subtract(this.entityRenderDispatcher.camera.getPosition());
            final List<Vec3> pts = columnPts;
            KiVfxFrameQueue.submit(pose, fromCamera, (p, buf) -> drawTechnique(entity, v, partialTick, p, buf, pts));
        }

        if (dbg.showsParticles()) {
            boolean fxTick = entity.consumeFxTick();
            if (fxTick && v.column() && entity.tickCount <= 2 && !entity.isFrozen()) {
                com.hmc.zenkai.client.fx.KiImpactFx.recoilDust(entity.getOwner(), entity.getDeltaMovement(),
                        (float) entity.techniqueType().visualDiameter(entity.size()));
            }
            spawnSparks(entity, v, rgb, fxTick);
            spawnArcs(entity, v, rgb, fxTick);
        } else {
            entity.consumeFxTick(); // sigue avanzando el flag aunque no se gaste, ver su javadoc
        }

        super.render(entity, entityYaw, partialTick, pose, buffer, packedLight);
    }

    /**
     * Luz del ki sobre el mundo (P4.8, {@code KiLights}): una bola ilumina desde su centro; un haz, a lo largo del segmento
     * origen → cabeza. Alcance e intensidad crecen con el diámetro visible (una ráfaga pequeña apenas tiñe el suelo; una Genki
     * Dama ilumina un claro entero). Se declara cada frame: al desaparecer la entidad, su luz se va con ella.
     */
    private static void emitLight(KiProjectileEntity e, Vec3 from, Vec3 to) {
        float d = (float) e.techniqueType().visualDiameter(e.size()) * e.drawScale(1f);
        float radius = Math.min(24f, 3f + d * 2.5f);
        float intensity = Math.min(1.6f, 0.6f + d * 0.15f);
        com.hmc.zenkai.client.fx.KiLights.add(from, to, e.rgb(), radius, intensity);
        // Calor para la refracción (P4.5): solo ki grande (diámetro 2 → nada, 6 o más → pleno).
        com.hmc.zenkai.client.fx.KiLights.heat((d - 2f) / 4f, to, d * 0.6f);
    }

    /** Cuerpo completo de la técnica: estela → halo → envolvente/cáscara/núcleo → rayos. Se
     *  ejecuta DOS veces por frame (mundo y bloom), así que no puede tener efectos laterales. */
    private void drawTechnique(KiProjectileEntity entity, KiVfxProfile v, float partialTick,
                               PoseStack pose, MultiBufferSource.BufferSource buffer,
                               List<Vec3> columnPts) {
        KiVfxColors.begin(entity.rgb2());
        int rgb = entity.rgb();
        float r = ((rgb >> 16) & 0xFF) / 255f;
        float g = ((rgb >> 8) & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        KiVfxDebugMode dbg = KiVfxDebugMode.current();

        if (!entity.techniqueType().travels()) {
            alignToOwner(entity, partialTick, pose);
        }

        // Makankosappo con la hélice sobre el haz entero (P4.13): la estela ya no la dibuja, la pinta renderColumn.
        if (dbg.showsRibbons() && v.hasTrail() && entity.trailHistory().size() >= 2 && !beamHelix(v)) {
            renderTrail(entity, v, partialTick, pose, buffer, r, g, b);
        }

        // Retenido en un choque de haces: la cabeza (y su halo) la sustituye el lóbulo de su
        // color en ClashOrbEntity. Si se pintara, una bola grande se tragaba la esfera entera y
        // el bloom de las dos cabezas la lavaba a blanco (capturas 2026-10-08). El cuerpo de un
        // haz anclado SÍ se sigue pintando: es el chorro que llega al punto de choque.
        boolean clashHeld = entity.isClashHeld();

        if (dbg.showsHalo() && !clashHeld) {
            renderHalo(entity, v, partialTick, pose, buffer, r, g, b);
        }

        float animT = animTime(entity, partialTick);

        // Respiración: una energía contenida no está nunca perfectamente quieta. Dos senos de
        // frecuencias no múltiplos: con uno solo el latido se lee mecánico, de metrónomo.
        float breathe = 1f + 0.028f * Mth.sin(animT * 0.31f) + 0.014f * Mth.sin(animT * 0.87f + 1.3f);
        float popT = Mth.clamp((entity.tickCount + partialTick) / POP_TICKS, 0f, 1f);
        float popScale = popT * popT * (3f - 2f * popT);
        // Escala visual por PL del tirador (×1,0-×1,5): solo pinta, el hitbox y el choque no la leen.
        float size = (float) entity.techniqueType().visualDiameter(entity.size()) * entity.drawScale(partialTick) * breathe * popScale;
        // La mecha de la EXPLOSION sigue donde acabó la esfera de carga (mismo radio, sin el «pop» de nacimiento): antes
        // encogía de golpe al soltar, justo antes de la detonación.
        if (entity.techniqueType() == com.hmc.zenkai.feature.technique.KiTechniqueType.EXPLOSION) {
            size = 2f * com.hmc.zenkai.client.KiVfxChargeRenderer.explosionRadius(entity.size(), 1f) * breathe;
        }

        if (columnPts != null && (dbg.showsShell() || dbg.showsCore())) {
            renderColumn(v, pose, buffer, columnPts,
                    entity.getBbHeight() * 0.5f, size, animT, r, g, b, 1f, entity.isFrozen(),
                    this.entityRenderDispatcher.camera.getPosition());
        }

        pose.pushPose();
        pose.translate(0, entity.getBbHeight() * 0.5, 0);

        // Giro propio de las esferas grandes (KiVfxProfile.spin): el hervor del shader y la capa
        // de detalle viajan con la normal de la malla, así que girar la malla hace girar su
        // superficie — rotación interna visible, no solo un contorno que tiembla.
        if (v.shape() == KiVfxShape.SPHERE && v.spin() != 0f) {
            pose.mulPose(Axis.YP.rotationDegrees(animT * v.spin()));
        }

        // Las formas alargadas se orientan con la VELOCIDAD, no con el yaw.
        if (v.shape() != KiVfxShape.SPHERE) {
            Vec3 vel = entity.getDeltaMovement();
            if (vel.lengthSqr() > 1.0e-6) {
                vel = vel.normalize();
                if (!v.column()) KiVfxRenderTypes.setAxis(vel.x, vel.y, vel.z);
                pose.mulPose(Axis.YP.rotationDegrees(
                        (float) (Math.atan2(vel.x, vel.z) * 180.0 / Math.PI)));
                pose.mulPose(Axis.XP.rotationDegrees(
                        (float) (-Math.asin(vel.y) * 180.0 / Math.PI)));
            }
        }

        if (v.shape() == KiVfxShape.DISK) {
            pose.mulPose(Axis.XP.rotationDegrees(DISK_CANT_DEGREES));
            pose.mulPose(Axis.ZP.rotationDegrees(animT * 22f));
        }

        if ((dbg.showsShell() || dbg.showsCore()) && !clashHeld) {
            // Haz anclado: aquí solo la cabeza — el cuerpo ya lo ha puesto renderColumn.
            KiVfxMesh mesh = v.column() ? KiVfxGeometry.head(v) : KiVfxGeometry.shell(v);
            // proximity: ver "BUG DE CÁMARA" en ki_energy.fsh. El radio ya escalado decide qué
            // cuenta como "cerca" para ESTA técnica, no una distancia fija en bloques.
            float proximity = KiVfxRenderTypes.proximity(
                    this.entityRenderDispatcher.camera.getPosition().distanceTo(
                            visualFeet(entity, partialTick).add(0, entity.getBbHeight() * 0.5, 0)),
                    v.worldRadius(size));
            float headSize = size;
            // Recién disparado, la cabeza pasa pegada a los ojos de quien dispara y llenaba la pantalla de color.
            if (v.column() && entity.getOwner() == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
                double at = this.entityRenderDispatcher.camera.getPosition().distanceTo(visualFeet(entity, partialTick).add(0, entity.getBbHeight() * 0.5, 0));
                headSize = Math.min(size, KiMouthShape.ownBallCap(at) / v.shell().headScale());
            }
            KiVfxMesh coreMesh = v.column() ? KiVfxGeometry.headCore(v) : KiVfxGeometry.core(v, true);
            // Cabeza de un haz: envolvente más ceñida (ki.head_envelope). En el Final Flash, 1,75 × una cabeza ya ×1,3 dibujaba
            // un disco translúcido del doble del haz alrededor de la cabeza (el «arco» de las capturas de noche, 2026-11-30).
            KiVfxCompositeRenderer.render(buffer, v, mesh, coreMesh, pose,
                    v.column() ? headSize * beamPulse(v, animT) * KiVfxTuning.get(KiVfxTuning.Param.KI_HEAD_SCALE, v) : size, r, g, b,
                    1f, entity.isFrozen(), proximity, 1f,
                    v.column() ? KiVfxTuning.get(KiVfxTuning.Param.KI_HEAD_ENVELOPE, v) : 1f);
        }

        pose.popPose();

        if (dbg.showsRibbons()) {
            renderRays(entity, v, partialTick, pose, buffer, r, g, b);
        }
    }

    // ── Haz anclado ─────────────────────────────────────────────────────────

    /** Radio del tubo en el extremo del disparo respecto a la punta. Casi cilindro (las
     *  referencias muestran un chorro de grosor casi constante), con un leve estrechamiento que
     *  dice de dónde SALE la energía. */
    private static final float COLUMN_ROOT_MUL = 0.80f;
    /** Hasta esta distancia de la boca, en primera persona, el haz es «el mío». */
    private static final double OWN_VIEW_DISTANCE = 2.5;
    /** Tamaño de la bola del extremo del disparo respecto a la cabeza (kamehameha_2: la energía
     *  se acumula en las manos mientras el haz sale). */
    private static final float ORIGIN_BULB = 0.85f;
    /** Radio de la hélice alrededor de un haz anclado, en radios del haz (P4.11, Makankosappo: spiral_1/2). */
    private static final float HELIX_AROUND_COLUMN = 3.0f;
    /** Fracción del radio de la cabeza que el tubo se queda CORTO dentro de ella — el zCut de
     *  dragonminez: sin él, el extremo abierto del tubo asoma a través de la cabeza translúcida. */
    private static final float HEAD_CUT = 0.5f;
    /** Largo del tubo de una copia congelada por "/zenkai debug kivfx" (no tiene disparo real). */
    private static final float FROZEN_COLUMN_LENGTH = 12f;
    /** Pulsos del cuerpo del haz: bloques entre uno y otro, bloques por tick y cuánto engordan. */
    private static final float PULSE_GAP = 6f, PULSE_SPEED = 0.9f, PULSE_SWELL = 0.16f;

    /** Ticks tras el disparo en los que la boca del haz sigue a las manos del dueño: lo que dura el clip de disparo más largo
     *  (ki_attack_5_release, 0,75 s). */
    private static final int ORIGIN_FOLLOW_TICKS = 15;
    /** Distancia máxima (en bloques de jugador) entre la boca recién fijada y el ancla más cercana del dueño para seguirla. */
    private static final double ORIGIN_FOLLOW_REACH = 1.6;

    private static Vec3 columnOrigin(KiProjectileEntity e, Vec3 center) {
        if (e.isFrozen()) {
            Vec3 dir = e.getDeltaMovement();
            if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, 0, 1);
            return e.beamOrigin(center.subtract(dir.normalize().scale(FROZEN_COLUMN_LENGTH)));
        }
        if (e.beamSpawn() == null && e.isClashHeld() && e.getOwner() instanceof net.minecraft.world.entity.LivingEntity le) {
            // Llega a un choque ya empezado: no vio salir el haz y, con la cabeza como boca, quedaba sin cuerpo.
            Vec3 chest = com.hmc.zenkai.feature.technique.KiAim.chest(le), out = center.subtract(chest);
            if (out.lengthSqr() > 1.0) center = chest.add(out.normalize().scale(le.getBbWidth()));
        }
        Vec3 origin = e.beamOrigin(center);
        // La boca SIGUE A LAS MANOS mientras dura el clip de disparo (2026-11-28, reporte del usuario): en el Kamehameha y el
        // Galick Gun las manos van de la cadera/costado al frente al soltar, y el servidor coloca el proyectil en un punto fijo
        // del empuje (no tiene huesos, ver KiFirePacket.spawnCenter): el haz salía por delante del pecho mientras las manos aún
        // venían. Se elige UNA vez el ancla más cercana a la boca (manos, boca, frente) y se sigue; pasado el clip se queda
        // fija, como siempre (si siguiera al dueño, un haz disparado en vuelo se doblaría con él). Sin huesos de este frame (1ª
        // persona sin pasada corporal, dueño fuera de pantalla, un NPC) no se mueve.
        if (e.tickCount < ORIGIN_FOLLOW_TICKS && e.beamAnchor() != -2
                && e.getOwner() instanceof net.minecraft.world.entity.player.Player owner) {
            com.hmc.zenkai.client.PlayerHandTracker.Anchors a = com.hmc.zenkai.client.PlayerHandTracker.getWorld(owner.getId());
            if (a != null) {
                if (e.beamAnchor() == -1) {
                    double best = Math.pow(ORIGIN_FOLLOW_REACH * owner.getScale(), 2);
                    int pick = -2;
                    for (com.hmc.zenkai.feature.technique.TechniquePosition p : com.hmc.zenkai.feature.technique.TechniquePosition.values()) {
                        if (p == com.hmc.zenkai.feature.technique.TechniquePosition.EYES) continue;
                        double d = a.resolve(p).distanceToSqr(origin);
                        if (d < best) { best = d; pick = p.ordinal(); }
                    }
                    e.setBeamAnchor(pick);
                }
                if (e.beamAnchor() >= 0) {
                    origin = a.resolve(com.hmc.zenkai.feature.technique.TechniquePosition.byOrdinal(e.beamAnchor()));
                    e.moveBeamOrigin(origin);
                }
            }
        }
        return origin;
    }

    /**
     * HAZ ANCLADO (KiVfxProfile.column, modelo de dragonminez KiWaveRenderer adaptado): tubo 3D
     * desde el punto de disparo hasta la cabeza, más una bola en el extremo del disparo.
     * <ul>
     *   <li>EXTENSIÓN: la longitud es la distancia real disparo → cabeza, así que el haz se
     *       alarga solo mientras la cabeza vuela (el getBeamLength de DMZ).</li>
     *   <li>CRECIMIENTO: el grosor sale de {@code size}, que ya incluye el pop de 5 ticks — el
     *       haz nace fino y se ensancha (el castTime de DMZ).</li>
     *   <li>PULSO: dos senos pequeños sobre el grosor ("presión de energía", no un metrónomo; DMZ
     *       usa uno solo de ±15 %). ±7.5 % combinado la primera vez; bajado a ±4.5 % a petición del
     *       usuario (2026-09-24: "se ve increíble pero tal vez se podría reducir un poco"). Ajuste
     *       fino en vivo: /zkvfx set beam.pulse.</li>
     *   <li>DESVANECIDO: al desaparecer la entidad lo sigue dibujando {@link KiBeamAfterglow}.</li>
     * </ul>
     * Público y estático para que KiBeamAfterglow dibuje exactamente lo mismo.
     * @param pose     en los pies de la entidad; {@code headLift} sube hasta el centro.
     * @param alphaMul 1 en vida; el afterglow lo baja hasta 0.
     */
    public static void renderColumn(KiVfxProfile v, PoseStack pose, MultiBufferSource.BufferSource buffer,
                                    List<Vec3> pathWorld, float headLift, float size, float animT,
                                    float r, float g, float b, float alphaMul, boolean frozen, Vec3 cam) {
        Vec3 originWorld = pathWorld.get(0);
        Vec3 headWorld = pathWorld.get(pathWorld.size() - 1);
        float headR = size * Math.max(v.shell().headScale(), v.shell().meshRadius());
        float cut = headR * HEAD_CUT;

        // Trayectoria RELATIVA A LA CABEZA (la pose se traslada a ella), de la raíz a la punta.
        List<Vec3> rel = new ArrayList<>(pathWorld.size());
        for (Vec3 p : pathWorld) rel.add(p.subtract(headWorld));
        float pulse = beamPulse(v, animT);
        float radius = size * v.shell().meshRadius() * pulse;
        KiMouthShape shapeOf = KiVfxTuning.get(KiVfxTuning.Param.KI_MOUTH, v) > 0f ? KiMouthShape.of(KiVfxProfile.typeOf(v)) : null;
        float dome = 0f, far = shapeOf == null ? 0f : shapeOf.far(radius, cam.distanceTo(originWorld));
        // Con la cámara en la boca del haz (primera persona), la bola de siempre: la silueta no se ve y sus anillos salían como dientes.
        KiMouthShape mouth = far > 0.02f ? shapeOf : null;
        double camAt = cam.distanceTo(originWorld);
        // Primera persona de quien dispara: se mira a lo largo del haz desde su boca y las capas llenaban la pantalla de blanco.
        boolean own = !frozen && camAt < OWN_VIEW_DISTANCE && Minecraft.getInstance().options.getCameraType().isFirstPerson();
        if (mouth != null) {
            dome = mouth.radius(radius, originWorld.distanceTo(headWorld), far);
            rel = KiMouthShape.densify(rel, mouth.reach(radius, dome), Math.max(0.05f, dome * 0.15f));
        }
        if (own) rel = KiMouthShape.densify(rel, KiMouthShape.ownViewReach(radius), 0.3f);
        KiVfxGeometry.TubePath path = KiVfxGeometry.tubePath(rel, cut);
        if (path == null) return;
        final float domeR = dome;
        java.util.function.Function<Float, Float> shape = s -> {
            float k = mouth == null ? 1f : mouth.swell(s, radius, domeR);
            return own ? Math.min(k, KiMouthShape.ownViewCap(s, camAt) / radius) : k;
        };
        if (frozen) {
            if (mouth != null) path.withSwell(shape);
        } else {
            // Pulsos que corren de las manos a la cabeza: la energía se ve avanzar aunque el haz esté quieto en un choque.
            float gap = PULSE_GAP + size * 2f, at = (animT * PULSE_SPEED) % gap, w = 0.6f + size * 0.5f;
            path.withSwell(s -> {
                float d = Math.abs(((s - at) % gap + gap) % gap);
                d = Math.min(d, gap - d) / w;
                return shape.apply(s) * (1f + PULSE_SWELL * (float) Math.exp(-d * d));
            });
        }
        // Eje del haz en la PUNTA, en ejes de mundo, para el fresnel axial (ver "EJE DE VUELO" en
        // ki_energy.vsh). En un haz curvado el eje varía a lo largo del tubo y el uniform es uno
        // solo por técnica: el error es del orden de lo que se curva el haz, y la cabeza (lo que
        // más se mira) lleva exactamente el suyo.
        Vec3 tip = path.tipTangent();
        KiVfxRenderTypes.setAxis(tip.x, tip.y, tip.z);

        float proximity = KiVfxRenderTypes.proximity(distanceToSegment(cam, originWorld, headWorld), radius);

        pose.pushPose();
        pose.translate(0, headLift, 0);

        pose.pushPose();
        Vec3 bulb = originWorld;
        float bulbSize = size * ORIGIN_BULB * pulse;
        if (mouth != null) {
            Vec3 dir = path.rootTangent();
            bulb = originWorld.add(dir.scale(mouth.centerAt(dome, far)));
            bulbSize = dome / v.shell().headScale();
        }
        if (own) bulbSize = Math.min(bulbSize, KiMouthShape.ownViewCap(0f, camAt) / v.shell().headScale());
        pose.translate(bulb.x - headWorld.x, bulb.y - headWorld.y, bulb.z - headWorld.z);
        KiVfxCompositeRenderer.render(buffer, v, KiVfxGeometry.head(v), KiVfxGeometry.headCore(v), pose,
                bulbSize, r, g, b, alphaMul, frozen,
                KiVfxRenderTypes.proximity(cam.distanceTo(bulb), mouth != null ? dome : headR),
                KiVfxTuning.get(KiVfxTuning.Param.KI_ORIGIN_ENVELOPE, v));
        if (mouth != null && !own) {
            mouth.flames(buffer, v, pose, path.rootTangent(), cam.subtract(bulb), dome, animT, frozen, r, g, b, alphaMul * far);
        }
        pose.popPose();

        // Sin rotar: los vértices del tubo ya van en las coordenadas de la trayectoria.
        // Radio de la envolvente de la CABEZA, el mismo que pone drawTechnique (cabeza × ki.head_scale, envolvente × ki.head_envelope,
        // suelo de 1,05): el cono de la envolvente del cuerpo acaba exactamente ahí (ver KiVfxCompositeRenderer.renderColumn).
        float envTip = v.envelope().enabled()
                ? headR * pulse * KiVfxTuning.get(KiVfxTuning.Param.KI_HEAD_SCALE, v)
                        * Math.max(1.05f, v.envelope().scale() * KiVfxTuning.get(KiVfxTuning.Param.KI_HEAD_ENVELOPE, v))
                : 0f;
        KiVfxCompositeRenderer.renderColumn(buffer, v, pose, path, radius, COLUMN_ROOT_MUL,
                r, g, b, alphaMul, frozen, proximity, envTip);
        if (beamHelix(v)) {
            // Borde suave de las hebras (ki.helix_soft): la cámara en las coordenadas de la trayectoria (relativas a la cabeza).
            float soft = KiVfxTuning.get(KiVfxTuning.Param.KI_HELIX_SOFT, v);
            if (soft > 0f) KiVfxGeometry.softEdgeOn(cam.x - headWorld.x, cam.y - headWorld.y, cam.z - headWorld.z, soft);
            try {
                // En los ojos de quien dispara la hélice se cierra: a su ancho entero era un muro delante de la mira.
                renderBeamHelix(v, pose, buffer, path, own ? radius * 0.45f : radius, animT, r, g, b, alphaMul);
            } finally {
                KiVfxGeometry.softEdgeOff();
            }
        }
        pose.popPose();
    }

    // ── Hélice del Makankosappo sobre el haz entero (P4.13) ────────────────

    /** ¿Esta técnica lleva la hélice barrida sobre el camino del haz? (Makankosappo: hélice + haz anclado.) Entonces la estela
     *  en hélice de {@link #renderHelixTrail} no se dibuja: la hélice entera la pone {@link #renderColumn}. */
    static boolean beamHelix(KiVfxProfile v) {
        return v.helixTrail() && v.column() && KiVfxDebugMode.current().showsRibbons();
    }

    /** Muestras por vuelta de cada hebra. 14 en la maqueta; 10 no se distingue al grosor de la hebra y ahorra un 30 % de vértices. */
    private static final int HELIX_PER_TURN = 10;
    /** Tramo en el que la hélice nace desde el eje, en radios de la hélice (spiral_2: la espiral se abre desde el dedo). */
    private static final float HELIX_ROOT_GROW = 2.5f;
    /** Fundido de la hélice al llegar a la cabeza, en radios de la hélice. */
    private static final float HELIX_TIP_FADE = 1.5f;
    /** Sectores del núcleo claro de cada hebra (la mitad de grosor que la hebra: con 4 ya es redondo). */
    private static final int HELIX_CORE_SECTORS = 4;

    /**
     * Las DOS hebras de la hélice enroscadas a lo largo del camino ENTERO del haz ({@link KiVfxGeometry#helixAlong}), de la boca a
     * la cabeza (P4.13, 2026-11-28; variante «tubos lisos» elegida por el usuario en la maqueta frente a cintas encaradas y tubos
     * con el shader del ki, que de día salían blanquecinos y ruidosos). Antes la hélice salía de la estela (26 puntos) y el
     * Makankosappo se «condensaba» en un haz liso por detrás. Sobre el mismo {@link KiVfxGeometry.TubePath} que el cuerpo: con
     * HOMING se curva con él, y en un choque de haces llega al punto de choque. Gira como un taladro ({@code ki.helix_spin}).
     * Cada hebra es un tubo 3D del primer color (morado) con un núcleo del primer color aclarado, NUNCA del segundo (amarillo, el
     * del haz). En la pasada de bloom solo va el núcleo: con la hebra entera el bloom costaba 2,2 ms con tres haces largos.
     */
    private static void renderBeamHelix(KiVfxProfile v, PoseStack pose, MultiBufferSource.BufferSource buffer,
                                        KiVfxGeometry.TubePath path, float beamRadius, float animT,
                                        float r, float g, float b, float alphaMul) {
        float helixR = beamRadius * HELIX_AROUND_COLUMN;
        float pitch = helixR * Math.max(0.3f, KiVfxTuning.get(KiVfxTuning.Param.KI_HELIX_PITCH, v));
        float tube = helixR * KiVfxTuning.get(KiVfxTuning.Param.KI_HELIX_TUBE, v);
        double spin = -2 * Math.PI * KiVfxTuning.get(KiVfxTuning.Param.KI_HELIX_SPIN, v) * animT / 20.0;
        float grow = helixR * HELIX_ROOT_GROW;
        float tipFade = helixR * HELIX_TIP_FADE;
        float cr = r + (1f - r) * 0.15f, cg = g + (1f - g) * 0.15f, cb = b + (1f - b) * 0.15f;
        boolean bloom = KiVfxFrameQueue.bloomPass();

        net.minecraft.client.renderer.RenderType type = KiVfxRenderTypes.glow(KiVfxRenderTypes.HALO_TEXTURE);
        VertexConsumer vc = buffer.getBuffer(type);
        float a = v.trail().alpha() * alphaMul;
        int sectors = KiVfxGeometry.strandSectors();
        for (int s = 0; s < 2; s++) {
            List<Vec3> pts = KiVfxGeometry.helixAlong(path, helixR, pitch, spin + Math.PI * s, grow, HELIX_PER_TURN);
            if (pts.size() < 2) continue;
            // Paso de anillo enorme: conserva las muestras de helixAlong tal cual (ya van al paso que toca).
            KiVfxGeometry.TubePath tp = KiVfxGeometry.tubePath(pts, 0f, 1000f);
            if (tp == null) continue;
            tp.withRadiusProfile((sArc, len) -> 0.35f + 0.65f * Math.min(1f, sArc / Math.max(1.0e-3f, grow)));
            if (!bloom) {
                KiVfxGeometry.emitSweptTube(vc, pose.last(), tp, tube, 1f, r, g, b, a * 0.75f, true, tipFade, 0f, 1f, sectors);
            }
            KiVfxGeometry.emitSweptTube(vc, pose.last(), tp, tube * 0.5f, 1f, cr, cg, cb, a, true, tipFade, 0f, 1f,
                    HELIX_CORE_SECTORS);
        }
        buffer.endBatch(type);
    }

    /**
     * Camino que dibuja el cuerpo de un haz anclado, de la RAÍZ (extremo del disparo) a la CABEZA
     * (último punto, el centro interpolado de este frame). Sale de {@link KiProjectileEntity#beamPath}:
     * la trayectoria que la cabeza recorrió de verdad, así que con HOMING el haz se curva. Sin
     * trayectoria grabada (copia congelada) o sin curva, son dos puntos y el tubo es el recto de
     * siempre. El último punto grabado es la posición del tick ACTUAL, que va por delante de la
     * cabeza interpolada: se descarta y se pone la cabeza en su lugar.
     */
    private static List<Vec3> columnPath(KiProjectileEntity e, Vec3 head) {
        List<Vec3> out = new ArrayList<>();
        Vec3 origin = columnOrigin(e, head);
        // El camino se construye desde el punto de SALIDA real del proyectil; si la boca se movió a las manos (columnOrigin),
        // después se inclina entero hacia ella (abajo).
        Vec3 spawn = e.beamSpawn() != null ? e.beamSpawn() : origin;
        out.add(spawn);
        List<Vec3> rec = e.beamPath();
        Vec3 last = spawn;
        for (int i = 0; i < rec.size() - 1; i++) {
            Vec3 p = rec.get(i);
            if (p.distanceToSqr(last) < 0.04 || p.distanceToSqr(head) < 0.04) continue;
            out.add(p);
            last = p;
        }
        if (head.distanceToSqr(last) > 1.0e-6 || out.size() == 1) out.add(head);
        Vec3 offset = origin.subtract(spawn);
        if (offset.lengthSqr() > 1.0e-8) {
            // INCLINACIÓN, no un punto nuevo (2026-11-28, reporte del usuario: «los ataques de ki se curvan antes de salir»):
            // con la boca en las manos y los puntos grabados saliendo del punto fijo del servidor, el Catmull-Rom del tubo unía
            // los dos con una curva al arrancar. Cada punto se desplaza `offset` por (1 − fracción de arco): pleno en la boca,
            // nada en la cabeza. Una transformación así mantiene recta una trayectoria recta (y la curva del homing, curva).
            double total = 0;
            double[] arc = new double[out.size()];
            for (int i = 1; i < out.size(); i++) { total += out.get(i - 1).distanceTo(out.get(i)); arc[i] = total; }
            if (total > 1.0e-6) {
                for (int i = 0; i < out.size() - 1; i++) out.set(i, out.get(i).add(offset.scale(1.0 - arc[i] / total)));
            } else {
                out.set(0, origin);
            }
        }
        return out;
    }

    /** Pulso del grosor del haz. Lo comparten el tubo, la bola de origen Y la cabeza: si la cabeza
     *  no lo aplicaba, su radio quedaba hasta un 4.5 % fuera de fase con el del tubo y la unión
     *  mostraba un escalón que latía. */
    private static float beamPulse(KiVfxProfile v, float animT) {
        return 1f + KiVfxTuning.get(KiVfxTuning.Param.BEAM_PULSE, v)
                * (0.03f * Mth.sin(animT * 1.5f) + 0.015f * Mth.sin(animT * 3.7f + 1.1f));
    }

    private static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double l2 = ab.lengthSqr();
        if (l2 < 1.0e-9) return p.distanceTo(a);
        double t = Mth.clamp(p.subtract(a).dot(ab) / l2, 0.0, 1.0);
        return p.distanceTo(a.add(ab.scale(t)));
    }

    /** Mismo ladeo que la bola de carga (ver KiVfxChargeRenderer.DISK_CANT_DEGREES): un disco
     *  visto exactamente de frente se lee como una lámina de canto, no como un plato. */
    public static final float DISK_CANT_DEGREES = 60f;

    private static float animTime(KiProjectileEntity e, float partialTick) {
        return e.isFrozen() ? 0f : (e.tickCount + partialTick);
    }

    private static void alignToOwner(KiProjectileEntity entity, float partialTick, PoseStack pose) {
        Vec3 wantFeet = visualFeet(entity, partialTick);
        Vec3 haveFeet = entity.getPosition(partialTick);
        pose.translate(wantFeet.x - haveFeet.x, wantFeet.y - haveFeet.y, wantFeet.z - haveFeet.z);
    }

    /**
     * Dónde se DIBUJA de verdad la técnica este frame, en mundo: la posición interpolada y, para
     * lo que no viaja, re-anclada al dueño igual que {@link #alignToOwner}. Cualquier cálculo en
     * coordenadas de MUNDO (distancia a cámara del halo, proximity) tiene que salir de aquí y no
     * de {@code getX()/getY()/getZ()}, que es la posición del TICK sin interpolar ni re-anclar:
     * con ella las fuentes de bloom antiguas iban un tick por delante de un haz rápido o por
     * detrás del dueño en vuelo.
     */
    private static Vec3 visualFeet(KiProjectileEntity entity, float partialTick) {
        Entity owner = entity.getOwner();
        if (entity.techniqueType().travels() || owner == null) return entity.getPosition(partialTick);
        return owner.getPosition(partialTick)
                .add(0, owner.getBbHeight() * 0.5 - entity.getBbHeight() * 0.5, 0);
    }

    // ── Halo ────────────────────────────────────────────────────────────────

    private void renderHalo(KiProjectileEntity e, KiVfxProfile v, float partialTick, PoseStack pose,
                            MultiBufferSource buffer, float r, float g, float b) {
        if (!v.halo().enabled()) return;

        float pulse = 1f + 0.07f * Mth.sin(animTime(e, partialTick) * 0.22f);
        float half = e.getBbWidth() * v.halo().scale() * 0.5f * pulse;
        Vec3 center = visualFeet(e, partialTick).add(0, e.getBbHeight() * 0.5, 0);
        float camFade = KiVfxRenderTypes.billboardCameraFade(
                this.entityRenderDispatcher.camera.getPosition().distanceTo(center), half);
        if (camFade <= 0f) return;

        VertexConsumer vc = buffer.getBuffer(KiVfxRenderTypes.glow(KiVfxRenderTypes.HALO_TEXTURE));
        float a = v.halo().alpha() * camFade * KiVfxTuning.get(KiVfxTuning.Param.HALO_ALPHA_MUL, v);
        pose.pushPose();
        pose.translate(0, e.getBbHeight() * 0.5, 0);
        pose.mulPose(this.entityRenderDispatcher.cameraOrientation());
        PoseStack.Pose mat = pose.last();
        vert(vc, mat, -half, -half, 0, r, g, b, a, 0f, 1f);
        vert(vc, mat,  half, -half, 0, r, g, b, a, 1f, 1f);
        vert(vc, mat,  half,  half, 0, r, g, b, a, 1f, 0f);
        vert(vc, mat, -half,  half, 0, r, g, b, a, 0f, 0f);
        pose.popPose();
    }

    // ── Estela ──────────────────────────────────────────────────────────────

    private void renderTrail(KiProjectileEntity e, KiVfxProfile v, float partialTick, PoseStack pose,
                             MultiBufferSource buffer, float r, float g, float b) {
        List<Vec3> all = new ArrayList<>(e.trailHistory());
        int n = Math.min(all.size(), v.trail().points());
        if (n < 2) return;

        List<Vec3> pts = new ArrayList<>(n + 1);
        Vec3 feet = e.getPosition(partialTick);
        pts.add(feet.add(0, e.getBbHeight() * 0.5, 0));
        for (int i = 0; i < n; i++) pts.add(all.get(i));

        Vec3 cam = this.entityRenderDispatcher.camera.getPosition();
        float scroll = -animTime(e, partialTick) * v.trail().scroll() * 0.05f;
        float outer = e.getBbWidth() * v.trail().width();

        if (v.helixTrail()) {
            renderHelixTrail(e, v, pts, feet, cam, outer, scroll, r, g, b, pose.last(), buffer);
            return;
        }

        Vec3[] basis = e.flightBasis();
        VertexConsumer outerVc = buffer.getBuffer(KiVfxRenderTypes.soft(KiVfxRenderTypes.TRAIL_TEXTURE));
        float headClear = headClear(e);
        float trailAlpha = v.trail().alpha() * KiVfxTuning.get(KiVfxTuning.Param.TRAIL_ALPHA_MUL, v);
        KiRibbon.draw(outerVc, pose.last(), pts, feet, basis[0], basis[1], cam, outer, scroll,
                r, g, b, trailAlpha, headClear);

        // Núcleo: el tinte empujado hacia blanco, no blanco puro, y con menos alfa que la capa
        // teñida. Opcional: en cuerpos grandes y lentos sobra
        // (trailInnerMul 0).
        if (v.trail().hasCore()) {
            float[] in = innerTrailColor(r, g, b);
            float cr = in[0], cg = in[1], cb = in[2];
            VertexConsumer innerVc = buffer.getBuffer(KiVfxRenderTypes.glow(KiVfxRenderTypes.TRAIL_TEXTURE));
            KiRibbon.draw(innerVc, pose.last(), pts, feet, basis[0], basis[1], cam,
                    outer * v.trail().innerMul(), scroll, cr, cg, cb, trailAlpha * 0.70f, headClear);
        }
    }

    /** Núcleo de la estela: el tinte empujado hacia blanco — o, con segundo color
     *  (KiVfxColors), ESE color algo aclarado: el interior de la estela es el interior de la
     *  técnica. */
    private static float[] innerTrailColor(float r, float g, float b) {
        if (KiVfxColors.secondary() >= 0) {
            float[] h = KiVfxColors.hot(r, g, b);
            return new float[]{h[0] + (1f - h[0]) * 0.30f, h[1] + (1f - h[1]) * 0.30f, h[2] + (1f - h[2]) * 0.30f};
        }
        return new float[]{r + (1f - r) * 0.55f, g + (1f - g) * 0.55f, b + (1f - b) * 0.55f};
    }

    /** Rampa de entrada de la estela (ver KiRibbon.strand, headClear): algo más que el radio de
     *  la cabeza, para que el arranque de la cinta quede escondido dentro de ella. */
    private static float headClear(KiProjectileEntity e) {
        return e.getBbWidth() * 0.75f;
    }

    private static final float FROZEN_TRAIL_STEP_MIN = 0.15f;

    private static void synthesizeFrozenTrail(KiProjectileEntity e, KiVfxProfile v) {
        Vec3 dir = e.getDeltaMovement();
        if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, 0, 1);
        dir = dir.normalize();

        Vec3 head = e.position().add(0, e.getBbHeight() * 0.5, 0);
        float step = Math.max(FROZEN_TRAIL_STEP_MIN, e.techniqueType().speed());
        int n = Math.min(v.trail().points(), KiProjectileEntity.TRAIL_MAX);
        for (int i = 0; i < n; i++) {
            e.trailHistory().addLast(head.add(dir.scale(-step * (i + 1))));
        }
    }

    /**
     * Estela en doble hélice CONTINUA (hoy solo SPIRAL): cada una de las dos hebras desplaza los
     * puntos históricos con la MISMA fórmula de torsión que hornea la malla
     * ({@link KiVfxGeometry#helixAngleFromTip}), evaluada más allá de {@code meshLength} — la
     * estela sigue girando en el mismo sentido y ritmo en vez de cortar a una cinta recta donde
     * termina la malla horneada. La base perpendicular sale de {@code flightBasis()}, fijada una
     * sola vez al disparar.
     */
    private void renderHelixTrail(KiProjectileEntity e, KiVfxProfile v, List<Vec3> pts, Vec3 feet,
                                  Vec3 cam, float outer, float scroll,
                                  float r, float g, float b,
                                  PoseStack.Pose mat, MultiBufferSource buffer) {
        // MARCOS POR TRANSPORTE PARALELO desde la cabeza, no el par fijo de flightBasis(): con
        // HOMING la trayectoria gira y un par fijo la deja de canto (la hélice se aplasta y las
        // cintas desaparecen). El de partida es el de la dirección de vuelo ACTUAL — el mismo que
        // orienta la malla de la cabeza — así la estela sigue empalmando con ella; sin giro, es el
        // mismo par de siempre.
        Vec3 vel = e.getDeltaMovement();
        // KiAxis.basis = [adelante, derecha, arriba]; flightBasis = [derecha, arriba].
        Vec3 startNormal = vel.lengthSqr() > 1.0e-8 ? KiAxis.basis(vel)[1] : e.flightBasis()[0];
        Vec3[][] frames = KiRibbon.transportFrames(pts, startNormal);
        float headClear = headClear(e);
        float trailAlpha = v.trail().alpha() * KiVfxTuning.get(KiVfxTuning.Param.TRAIL_ALPHA_MUL, v);
        // Con haz anclado debajo (Makankosappo), la hélice se enrosca a su alrededor, no sobre su superficie.
        float radius = v.shell().meshRadius() * (v.column() ? HELIX_AROUND_COLUMN : 1f);
        float length = v.shell().meshLength();
        // El interior de la HÉLICE sale del primer color aclarado, nunca del segundo (P4.11, Makankosappo anime: núcleo
        // amarillo = segundo color, espiral morada = primero; con innerTrailColor la espiral se volvía amarilla también).
        // Poco aclarado (0,15): con más, el interior de las dos cintas sumaba a blanco y de día la espiral se perdía.
        float cr = r + (1f - r) * 0.15f, cg = g + (1f - g) * 0.15f, cb = b + (1f - b) * 0.15f;

        List<List<Vec3>> strands = new ArrayList<>(2);
        strands.add(KiRibbon.helixStrand(pts, frames, radius, length, 0));
        strands.add(KiRibbon.helixStrand(pts, frames, radius, length, Math.PI));

        // Orden por facing de los dos planos contra los laterales de la cabeza: calculado una vez,
        // reutilizado en las dos pasadas. Cada plano usa su lateral PROPIO por punto.
        Vec3[] sidesN = KiRibbon.sidesOf(frames, 0), sidesB = KiRibbon.sidesOf(frames, 1);
        Vec3[] order = KiAxis.orderByFacing(pts.get(0), cam, frames[0][0], frames[0][1]);
        Vec3[][] orderSides = order[0] == frames[0][0] ? new Vec3[][]{sidesN, sidesB} : new Vec3[][]{sidesB, sidesN};

        // DOS PASADAS, no un solo draw con outerVc/innerVc simultáneos: un
        // MultiBufferSource.BufferSource solo tiene un sharedBuffer para un RenderType custom
        // no-fijo, así que hay que cerrar (endBatch) el anterior antes de pedir otro.
        VertexConsumer outerVc = buffer.getBuffer(KiVfxRenderTypes.soft(KiVfxRenderTypes.TRAIL_TEXTURE));
        for (List<Vec3> strand : strands) {
            KiRibbon.strand(outerVc, mat, strand, feet, orderSides[0], outer, scroll, r, g, b, trailAlpha, headClear);
            KiRibbon.strand(outerVc, mat, strand, feet, orderSides[1], outer, scroll, r, g, b, trailAlpha, headClear);
        }

        if (v.trail().hasCore()) {
            VertexConsumer innerVc = buffer.getBuffer(KiVfxRenderTypes.glow(KiVfxRenderTypes.TRAIL_TEXTURE));
            float innerW = outer * v.trail().innerMul();
            for (List<Vec3> strand : strands) {
                KiRibbon.strand(innerVc, mat, strand, feet, orderSides[0], innerW, scroll, cr, cg, cb, trailAlpha * 0.70f, headClear);
                KiRibbon.strand(innerVc, mat, strand, feet, orderSides[1], innerW, scroll, cr, cg, cb, trailAlpha * 0.70f, headClear);
            }
        }
    }

    // ── Rayos radiales ──────────────────────────────────────────────────────

    private static final float RAY_WIDTH_FRAC = 0.35f;
    private static final float RAY_WIDTH_MAX = 2.5f;
    private static final float RAY_LENGTH_MAX = 20f;

    /** Haces de luz rectos desde el centro hacia fuera — Death Ball, Supernova, Spirit Bomb. Usa
     *  {@link KiRibbon} con un camino de 2 puntos (centro, punta) en vez del historial de
     *  posiciones de la estela. */
    private void renderRays(KiProjectileEntity e, KiVfxProfile v, float partialTick, PoseStack pose,
                            MultiBufferSource buffer, float r, float g, float b) {
        if (!v.hasRays()) return;

        Vec3 feet = e.getPosition(partialTick);
        Vec3 center = feet.add(0, e.getBbHeight() * 0.5, 0);
        Vec3 cam = this.entityRenderDispatcher.camera.getPosition();
        float radius = e.getBbWidth() * 0.75f;
        float length = Math.min(RAY_LENGTH_MAX, radius * v.rays().length());
        float width = Math.min(RAY_WIDTH_MAX, radius * RAY_WIDTH_FRAC);

        VertexConsumer vc = buffer.getBuffer(KiVfxRenderTypes.soft(KiVfxRenderTypes.TRAIL_TEXTURE));
        for (int i = 0; i < v.rays().count(); i++) {
            Vec3 dir = rayDirection(e.getId(), i);
            Vec3[] basis = KiAxis.basis(dir);
            List<Vec3> pts = List.of(center, center.add(dir.scale(length)));
            KiRibbon.draw(vc, pose.last(), pts, center, basis[1], basis[2], cam, width, 0f,
                    r, g, b, v.rays().alpha());
        }
    }

    private static Vec3 rayDirection(int entityId, int index) {
        Random rnd = new Random(entityId * 97L + index * 131L);
        double theta = rnd.nextDouble() * Math.PI * 2.0;
        double z = rnd.nextDouble() * 2.0 - 1.0;
        double planar = Math.sqrt(Math.max(0.0, 1.0 - z * z));
        return new Vec3(planar * Math.cos(theta), z, planar * Math.sin(theta));
    }

    // ── Chispas ─────────────────────────────────────────────────────────────

    private static float particleScale(float base, float perBlockWidth, float bbWidth, float max) {
        return Math.min(max, base + bbWidth * perBlockWidth);
    }

    private static void spawnSparks(KiProjectileEntity e, KiVfxProfile v, int rgb, boolean fxTick) {
        if (v.particles().sparkRate() <= 0f || !fxTick) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        long now = mc.level.getGameTime();
        if (now != sparkBudgetTick) {
            sparkBudgetTick = now;
            sparkBudget = SPARK_BUDGET_PER_TICK;
        }
        if (sparkBudget <= 0) return;

        float rate = v.particles().sparkRate() * (0.6f + 0.4f * e.size());
        // Chorro de la cabeza de los haces (P4.11): más chispas, más rápidas hacia atrás y abiertas en cono.
        float jet = v.column() ? KiVfxTuning.get(KiVfxTuning.Param.KI_SPARK_JET, v) : 0f;
        rate *= 1f + 1.5f * jet;
        int count = (int) rate;
        if (mc.level.random.nextFloat() < rate - count) count++;
        count = Math.min(count, sparkBudget);
        if (count <= 0) return;
        sparkBudget -= count;

        double cx = e.getX(), cy = e.getY() + e.getBbHeight() * 0.5, cz = e.getZ();
        double spread = e.getBbWidth() * 0.55;
        Vec3 back = e.getDeltaMovement().scale(-(0.25 + 0.35 * jet));
        double side = 0.06 + 0.2 * jet;
        float scale = particleScale(0.6f, 0.15f, e.getBbWidth(), 3.0f);
        for (int i = 0; i < count; i++) {
            mc.level.addParticle(ModParticles.spark(rgb, scale),
                    cx + (mc.level.random.nextDouble() - 0.5) * spread,
                    cy + (mc.level.random.nextDouble() - 0.5) * spread,
                    cz + (mc.level.random.nextDouble() - 0.5) * spread,
                    back.x + (mc.level.random.nextDouble() - 0.5) * side,
                    back.y + (mc.level.random.nextDouble() - 0.5) * side,
                    back.z + (mc.level.random.nextDouble() - 0.5) * side);
        }
    }

    private static final int ARC_BUDGET_PER_TICK = 12;
    private static int arcBudget = ARC_BUDGET_PER_TICK;
    private static long arcBudgetTick = Long.MIN_VALUE;

    private static void spawnArcs(KiProjectileEntity e, KiVfxProfile v, int rgb, boolean fxTick) {
        // Interior oscuro (Genki Dama malvada): rayos carmesí aunque el perfil no los tenga.
        boolean dark = KiVfxColors.isDarkInterior(e.rgb2());
        float baseRate = dark ? Math.max(v.particles().chargeSparkRate(), 1.0f) : v.particles().chargeSparkRate();
        if (baseRate <= 0f || !fxTick) return;
        if (dark) rgb = KiVfxColors.CRIMSON;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        long now = mc.level.getGameTime();
        if (now != arcBudgetTick) {
            arcBudgetTick = now;
            arcBudget = ARC_BUDGET_PER_TICK;
        }
        if (arcBudget <= 0) return;

        float rate = baseRate * (0.6f + 0.4f * e.size());
        int count = (int) rate;
        if (mc.level.random.nextFloat() < rate - count) count++;
        count = Math.min(count, arcBudget);
        if (count <= 0) return;
        arcBudget -= count;

        double cx = e.getX(), cy = e.getY() + e.getBbHeight() * 0.5, cz = e.getZ();
        double surfaceRadius = e.getBbWidth() * 0.75;
        float scale = particleScale(0.20f, 0.05f, e.getBbWidth(), 0.65f);
        for (int i = 0; i < count; i++) {
            Vec3 dir = rayDirection(e.getId(), mc.level.random.nextInt(1_000_000));
            // La velocidad es la normal hacia fuera de la superficie: KiArcParticle la usa de
            // dirección del rayo (no se mueve).
            mc.level.addParticle(ModParticles.arc(rgb, scale),
                    cx + dir.x * surfaceRadius, cy + dir.y * surfaceRadius, cz + dir.z * surfaceRadius,
                    dir.x, dir.y, dir.z);
        }
    }

    // ── Utilidades ──────────────────────────────────────────────────────────

    private static void vert(VertexConsumer vc, PoseStack.Pose mat, float x, float y, float z,
                             float r, float g, float b, float a, float u, float v) {
        vc.addVertex(mat, x, y, z)
                .setColor(r, g, b, a).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
                .setNormal(mat, 0, 1, 0);
    }

    @Override
    public ResourceLocation getTextureLocation(KiProjectileEntity entity) {
        return KiVfxRenderTypes.BALL_TEXTURE;
    }
}
