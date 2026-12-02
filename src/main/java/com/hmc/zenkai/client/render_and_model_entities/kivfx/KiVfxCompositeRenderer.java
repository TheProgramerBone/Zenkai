package com.hmc.zenkai.client.render_and_model_entities.kivfx;

import com.hmc.zenkai.client.aura.ModAuraRenderType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;

/**
 * Envolvente + cáscara + núcleo explícito de una bola o haz de ki: la parte que comparten el
 * proyectil ya disparado ({@link com.hmc.zenkai.client.render_and_model_entities.entity.KiVfxProjectileRenderer})
 * y la bola que se carga en la mano ({@link com.hmc.zenkai.client.KiVfxChargeRenderer}). Con una
 * única fuente, cargar y disparar dibujan el MISMO cuerpo a distinto tamaño y con distinta malla
 * (esfera fija durante la carga, la forma real de la técnica una vez volando) — color, bandas y
 * alfas salen del mismo {@link KiVfxProfile} en los dos casos.
 *
 * DOS RUTAS, misma fuente de parámetros: con el shader disponible el cuerpo lo pinta el fragment
 * por píxel (tres bandas) MÁS un núcleo explícito aparte; sin él se cae al respaldo, cáscara
 * teñida con textura + núcleo encogido y lavado a blanco. Ver {@link KiVfxRenderTypes#available()}
 * — un fallo del shader (driver viejo, shaderpack) no puede hacer desaparecer técnicas que hacen
 * daño real.
 *
 * ORDEN DE DIBUJO (de fuera hacia dentro): envolvente → cáscara → núcleo. Los tres comparten
 * uniforms (mismo RenderType de energía) salvo el núcleo, que va en un SEGUNDO volcado aditivo —
 * un {@code MultiBufferSource.BufferSource} solo tiene un {@code sharedBuffer} para un RenderType
 * custom no-fijo, así que hay que cerrar (endBatch) el de energía antes de pedir el aditivo.
 */
public final class KiVfxCompositeRenderer {
    private KiVfxCompositeRenderer() {}

    public static void render(MultiBufferSource buffer, KiVfxProfile p, KiVfxMesh mesh,
                              PoseStack pose, float size, float r, float g, float b) {
        // proximity 1f: caller sin cámara de mundo real (vista previa de TechniqueEditScreen).
        // coreMesh null: esa vista previa no necesita nailar el núcleo, solo el aspecto general.
        render(buffer, p, mesh, null, pose, size, r, g, b, 1f, false, 1f);
    }

    public static void render(MultiBufferSource buffer, KiVfxProfile p, KiVfxMesh mesh, @Nullable KiVfxMesh coreMesh,
                              PoseStack pose, float size, float r, float g, float b,
                              float alphaMul, float proximity) {
        render(buffer, p, mesh, coreMesh, pose, size, r, g, b, alphaMul, false, proximity);
    }

    /**
     * @param coreMesh   null = sin núcleo explícito para esta técnica, o el caller no lo calculó.
     * @param frozenAnim true SOLO para entidades congeladas por "/zenkai debug kivfx" — fija la
     *                   fase del parpadeo del shader para que dos capturas de la MISMA copia
     *                   congelada se vean siempre igual.
     * @param proximity  ver {@link KiVfxRenderTypes#proximity(double, float)}.
     */
    public static void render(MultiBufferSource buffer, KiVfxProfile p, KiVfxMesh mesh, @Nullable KiVfxMesh coreMesh,
                              PoseStack pose, float size, float r, float g, float b,
                              float alphaMul, boolean frozenAnim, float proximity) {
        render(buffer, p, mesh, coreMesh, pose, size, r, g, b, alphaMul, frozenAnim, proximity, 1f);
    }

    /** @param envelopeMul MUL del alfa de la envolvente (la bola del origen de un haz la lleva más tenue, ver
     *                     KiVfxTuning ki.origin_envelope). */
    public static void render(MultiBufferSource buffer, KiVfxProfile p, KiVfxMesh mesh, @Nullable KiVfxMesh coreMesh,
                              PoseStack pose, float size, float r, float g, float b,
                              float alphaMul, boolean frozenAnim, float proximity, float envelopeMul) {
        render(buffer, p, mesh, coreMesh, pose, size, r, g, b, alphaMul, frozenAnim, proximity, envelopeMul, 1f);
    }

    /** @param envelopeScaleMul MUL del TAMAÑO de la envolvente (la cabeza de un haz la lleva más ceñida, ver KiVfxTuning
     *                          ki.head_envelope). */
    public static void render(MultiBufferSource buffer, KiVfxProfile p, KiVfxMesh mesh, @Nullable KiVfxMesh coreMesh,
                              PoseStack pose, float size, float r, float g, float b,
                              float alphaMul, boolean frozenAnim, float proximity, float envelopeMul,
                              float envelopeScaleMul) {
        boolean shaded = KiVfxRenderTypes.available() && buffer instanceof MultiBufferSource.BufferSource;
        if (shaded) {
            renderShaded((MultiBufferSource.BufferSource) buffer, p, mesh, coreMesh, pose, size, r, g, b,
                    alphaMul, frozenAnim, proximity, envelopeMul, envelopeScaleMul);
        } else {
            renderFallback(buffer, p, mesh, pose, size, r, g, b, alphaMul);
        }
    }

    private static void renderShaded(MultiBufferSource.BufferSource buffer, KiVfxProfile p, KiVfxMesh mesh,
                                     @Nullable KiVfxMesh coreMesh, PoseStack pose, float size,
                                     float r, float g, float b,
                                     float alphaMul, boolean frozenAnim, float proximity, float envelopeMul,
                                     float envelopeScaleMul) {
        KiVfxDebugMode dbg = KiVfxDebugMode.current();

        if (dbg.wireframe()) {
            KiVfxRenderTypes.withWireframe(() -> drawShellAndEnvelope(buffer, p, mesh, pose, size, r, g, b,
                    alphaMul, frozenAnim, proximity, dbg, envelopeMul, envelopeScaleMul));
            return;
        }

        if (dbg.showsShell()) {
            drawShellAndEnvelope(buffer, p, mesh, pose, size, r, g, b, alphaMul, frozenAnim, proximity, dbg, envelopeMul,
                    envelopeScaleMul);
        }

        if (dbg.showsCore() && coreMesh != null && p.hasExplicitCore()) {
            drawCore(buffer, p, coreMesh, pose, size, r, g, b, alphaMul);
        }
    }

    private static void drawShellAndEnvelope(MultiBufferSource.BufferSource buffer, KiVfxProfile p, KiVfxMesh mesh,
                                             PoseStack pose, float size, float r, float g, float b,
                                             float alphaMul, boolean frozenAnim, float proximity,
                                             KiVfxDebugMode dbg, float envelopeMul, float envelopeScaleMul) {
        RenderType type = KiVfxRenderTypes.energy(p);
        KiVfxRenderTypes.setupEnergy(p, frozenAnim, proximity, KiVfxGeometry.isSphere(mesh));
        VertexConsumer vc = buffer.getBuffer(type);

        if (dbg.showsEnvelope() && p.envelope().enabled() && envelopeMul > 0f) {
            pose.pushPose();
            // La envolvente nunca más pequeña que la cáscara: con el MUL por debajo quedaría DENTRO de ella.
            float es = size * Math.max(1.05f, p.envelope().scale() * envelopeScaleMul);
            pose.scale(es, es, es);
            mesh.emit(vc, pose.last(), r, g, b, p.envelope().alpha() * alphaMul * envelopeMul, 0f, false);
            pose.popPose();
        }

        pose.pushPose();
        pose.scale(size, size, size);
        // whiteMul 0: el tinte llega puro — la blancura horneada en la malla es la aproximación
        // de la ruta de respaldo; con shader el centro brillante lo pone el núcleo explícito.
        mesh.emit(vc, pose.last(), r, g, b, p.shell().alpha() * alphaMul, 0f, false);
        pose.popPose();

        buffer.endBatch(type);
    }

    // Fracción del alfa del núcleo explícito en la pasada del mundo: KiVfxTuning.CORE_WORLD_ALPHA
    // (/zkvfx set core.world_alpha), ver drawCore.

    /** Capa caliente/interior: el segundo color de la técnica actual o, sin él, el derivado del
     *  primero — ver {@link KiVfxColors}. */
    public static float[] hot(float r, float g, float b) { return KiVfxColors.hot(r, g, b); }

    /** Radio con el que nace la boca de la envolvente de un haz, respecto al suyo (P4.11: la bola del origen mide ~0,85 de la
     *  cabeza, así que la envolvente arranca más o menos donde acaba la bola). */
    private static final float ROOT_FLARE_START = 0.35f;

    /** Radio de la capa interior (blanca) del núcleo respecto a la exterior (caliente). */
    private static final float CORE_INNER_SCALE = 0.55f;
    /** Alfa de la capa exterior respecto al del núcleo — es un resplandor de color, no un sólido. */
    private static final float CORE_OUTER_ALPHA = 0.60f;

    private static void drawCore(MultiBufferSource.BufferSource buffer, KiVfxProfile p, KiVfxMesh coreMesh,
                                 PoseStack pose, float size, float r, float g, float b, float alphaMul) {
        // NÚCLEO EN DOS CAPAS (dirección de arte 2026-09-24). Antes era UNA malla de color
        // uniforme (HALO_TEXTURE con UV plana) casi blanca: sobre una bola pequeña o el Kienzan se
        // leía como un disco blanco PLANO recortado (vídeo 10-01-17, 35-37 s) — sin degradado no
        // hay volumen. Ahora: capa exterior del tono caliente (cian/amarillo/rosa) y una interior
        // más pequeña lavada a blanco por coreWhite. El paso de una a otra es el degradado
        // caliente → blanco que en las referencias marca "aquí está lo más caliente".
        float white = Math.min(1f, p.shell().coreWhite()
                * KiVfxTuning.get(KiVfxTuning.Param.CORE_WHITE_MUL, p) * KiVfxColors.coreWhiteScale());
        float[] h = hot(r, g, b);
        float wr = h[0] + (1f - h[0]) * white;
        float wg = h[1] + (1f - h[1]) * white;
        float wb = h[2] + (1f - h[2]) * white;
        RenderType type = KiVfxRenderTypes.glow(KiVfxRenderTypes.HALO_TEXTURE);
        VertexConsumer cvc = buffer.getBuffer(type);
        pose.pushPose();
        pose.scale(size, size, size);
        // Desplazamiento opcional del núcleo (KiVfxProfile.Core, hoy sin uso en la tabla) — EN EL
        // ESPACIO YA ESCALADO por size: offsetX/Y son fracciones del tamaño de la técnica.
        if (p.core().offsetX() != 0f || p.core().offsetY() != 0f) {
            pose.translate(p.core().offsetX(), p.core().offsetY(), 0f);
        }
        // Pasada del MUNDO: núcleo translúcido. Desde que glow() dejó de ser aditivo (2026-09-24),
        // un núcleo casi blanco a su alfa de tabla (~0.9) TAPABA lo de detrás — conos blancos
        // macizos y, en EXPLOSION, una esfera opaca que ocultaba al propio jugador (vídeo
        // 2026-09-24 09-10-44). El brillo del centro lo aporta la pasada de BLOOM, que lo usa
        // entero (ver KiVfxFrameQueue.bloomPass).
        float coreAlpha = coreAlpha(p, alphaMul);
        coreMesh.emit(cvc, pose.last(), h[0], h[1], h[2], coreAlpha * CORE_OUTER_ALPHA, 0f, true);
        // Capa interior: en la esfera se encoge entera; en el hilo de un haz solo en sección (el
        // hilo sigue midiendo lo mismo de largo). La bola de CARGA de un haz también es esfera.
        boolean round = KiVfxGeometry.isRound(coreMesh);
        pose.scale(CORE_INNER_SCALE, CORE_INNER_SCALE, round ? CORE_INNER_SCALE : 1f);
        coreMesh.emit(cvc, pose.last(), wr, wg, wb, coreAlpha, 0f, true);
        pose.popPose();
        buffer.endBatch(type);
    }

    private static float coreAlpha(KiVfxProfile p, float alphaMul) {
        return p.core().alpha() * alphaMul
                * KiVfxTuning.get(KiVfxTuning.Param.CORE_ALPHA_MUL, p)
                * (KiVfxFrameQueue.bloomPass() ? 1f : KiVfxTuning.get(KiVfxTuning.Param.CORE_WORLD_ALPHA, p));
    }

    /**
     * Cuerpo de un HAZ ANCLADO ({@link KiVfxProfile#column()}): envolvente, cáscara y núcleo en
     * dos capas, como tubos barridos a lo largo de la trayectoria real de la cabeza (ver
     * {@link KiVfxGeometry#emitSweptTube}: con HOMING el haz se curva con ella). El PoseStack
     * llega SIN escalar ni rotar, con el origen en la cabeza; la trayectoria ya va en esas
     * coordenadas. {@code radius} ya va en bloques.
     */
    public static void renderColumn(MultiBufferSource.BufferSource buffer, KiVfxProfile p, PoseStack pose,
                                    KiVfxGeometry.TubePath path, float radius, float rootMul,
                                    float r, float g, float b, float alphaMul,
                                    boolean frozenAnim, float proximity) {
        renderColumn(buffer, p, pose, path, radius, rootMul, r, g, b, alphaMul, frozenAnim, proximity, 0f);
    }

    /**
     * @param envTipRadius radio, en bloques, de la envolvente de la CABEZA del haz (lo que dibuja KiVfxProjectileRenderer con
     *                     ki.head_envelope), o 0 para la envolvente recta de siempre (armas de ki, puño). Con él, la envolvente
     *                     del cuerpo es un CONO (2026-12-01, pedido del usuario con capturas del Final Flash y la onda): nace
     *                     ceñida a la cáscara en las manos y se abre hasta llegar a la cabeza con su mismo radio, sin fundirse
     *                     antes. El tubo recto de antes era más ancho que la envolvente de la cabeza y se apagaba a ~2 radios
     *                     de ella: se leía como un «cuadrado transparente» con un hueco antes de la cabeza. Referencias
     *                     kamehameha_1/2: el chorro se ensancha desde las manos.
     */
    public static void renderColumn(MultiBufferSource.BufferSource buffer, KiVfxProfile p, PoseStack pose,
                                    KiVfxGeometry.TubePath path, float radius, float rootMul,
                                    float r, float g, float b, float alphaMul,
                                    boolean frozenAnim, float proximity, float envTipRadius) {
        if (!KiVfxRenderTypes.available() || path == null) return;
        KiVfxDebugMode dbg = KiVfxDebugMode.current();

        if (dbg.showsShell()) {
            RenderType type = KiVfxRenderTypes.energy(p);
            KiVfxRenderTypes.setupEnergy(p, frozenAnim, proximity);
            VertexConsumer vc = buffer.getBuffer(type);
            float tipFade = radius * KiVfxTuning.get(KiVfxTuning.Param.KI_TIP_FADE, p);
            if (dbg.showsEnvelope() && p.envelope().enabled()) {
                float cone = KiVfxTuning.get(KiVfxTuning.Param.KI_ENVELOPE_CONE, p);
                if (envTipRadius > 0f && cone > 0f) {
                    // CONO: radio de la cabeza en la punta; en la raíz, `cone` veces más ancho que la cáscara de allí (que ya
                    // lleva COLUMN_ROOT_MUL). La punta se funde poco (el tramo final ya queda DENTRO de la envolvente esférica
                    // de la cabeza) y la boca entra con la apertura de siempre.
                    float rootR = radius * rootMul * cone;
                    float tipR = Math.max(envTipRadius, rootR);
                    float tipFadeCone = radius * KiVfxTuning.get(KiVfxTuning.Param.KI_ENVELOPE_TIP_FADE, p);
                    KiVfxGeometry.emitSweptTube(vc, pose.last(), path, tipR, rootR / tipR,
                            r, g, b, p.envelope().alpha() * alphaMul, false, tipFadeCone,
                            rootR * KiVfxTuning.get(KiVfxTuning.Param.KI_ROOT_FLARE, p) * 2f, ROOT_FLARE_START);
                } else {
                    // La envolvente nace estrecha y se abre desde la bola del origen (ver emitSweptTube con rootFlare).
                    float envR = radius * p.envelope().scale();
                    float flare = envR * KiVfxTuning.get(KiVfxTuning.Param.KI_ROOT_FLARE, p);
                    KiVfxGeometry.emitSweptTube(vc, pose.last(), path, envR, rootMul,
                            r, g, b, p.envelope().alpha() * alphaMul, false, tipFade * p.envelope().scale(),
                            flare, ROOT_FLARE_START);
                }
            }
            KiVfxGeometry.emitSweptTube(vc, pose.last(), path, radius, rootMul,
                    r, g, b, p.shell().alpha() * alphaMul, false, tipFade);
            buffer.endBatch(type);
        }

        if (dbg.showsCore() && p.hasExplicitCore()) {
            float white = Math.min(1f, p.shell().coreWhite()
                    * KiVfxTuning.get(KiVfxTuning.Param.CORE_WHITE_MUL, p) * KiVfxColors.coreWhiteScale());
            float[] h = hot(r, g, b);
            float a = coreAlpha(p, alphaMul);
            float cr = radius * p.core().scale() * KiVfxTuning.get(KiVfxTuning.Param.KI_CORE_SCALE, p);
            RenderType type = KiVfxRenderTypes.glow(KiVfxRenderTypes.HALO_TEXTURE);
            VertexConsumer cvc = buffer.getBuffer(type);
            KiVfxGeometry.emitSweptTube(cvc, pose.last(), path, cr, rootMul,
                    h[0], h[1], h[2], a * CORE_OUTER_ALPHA, true);
            KiVfxGeometry.emitSweptTube(cvc, pose.last(), path, cr * CORE_INNER_SCALE, rootMul,
                    h[0] + (1f - h[0]) * white, h[1] + (1f - h[1]) * white, h[2] + (1f - h[2]) * white,
                    a, true);
            buffer.endBatch(type);
        }
    }

    /** Ruta de respaldo (shader no disponible): cáscara teñida + núcleo encogido y lavado a
     *  blanco, sin modos de depuración — es una ruta de resiliencia, no la que se inspecciona. */
    private static void renderFallback(MultiBufferSource buffer, KiVfxProfile p, KiVfxMesh mesh,
                                       PoseStack pose, float size, float r, float g, float b,
                                       float alphaMul) {
        VertexConsumer vc = buffer.getBuffer(ModAuraRenderType.energyCrisp(KiVfxRenderTypes.BALL_TEXTURE));

        pose.pushPose();
        pose.scale(size, size, size);
        mesh.emit(vc, pose.last(), r, g, b, p.shell().alpha() * alphaMul, 1.0f, true);
        pose.popPose();

        if (p.core().alpha() > 0f) {
            pose.pushPose();
            float cs = size * p.core().scale();
            pose.scale(cs, cs, cs);
            mesh.emit(vc, pose.last(), r, g, b, p.core().alpha() * alphaMul, 4.0f, true);
            pose.popPose();
        }
    }
}
