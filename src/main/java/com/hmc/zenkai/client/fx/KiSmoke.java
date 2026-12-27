package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.AuraChargeGroundFx;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.config.ClientConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Humo y polvo con shader (P4.9 de Notas: archivo/2026-12-07-plan-auditorias-mods.md, 2026-11-27): un renderizador de nubes
 * PROPIO en vez de una partícula vainilla por voxel. Tres piezas:
 * <ul>
 *   <li><b>Simulación en CPU</b> en arrays planos (posición, velocidad, edad…), con el reloj de {@link PostFx}: se para en
 *       pausa y obedece la cámara lenta de {@code /zkvfx}. Nada de objetos por nube ni de colisiones: el fundido contra el
 *       depth disimula el contacto con el suelo.</li>
 *   <li><b>Un solo dibujo instanciado</b> por frame ({@code glDrawArraysInstanced}, quad de 4 vértices + 16 floats por nube)
 *       con el shader {@code fx_smoke}: disolución por umbral de alfa en una rejilla de píxeles, borde oscuro, fundido suave
 *       contra la geometría con el depth principal y tinte de las cuatro luces de ki del frame ({@link KiLights}).</li>
 *   <li><b>Emisores</b> de los usos: humo de una detonación de ki grande ({@link #detonation}), polvo donde un haz roza el
 *       suelo ({@link #beamGraze}) y estela de dash ({@link #dashTrail}).</li>
 * </ul>
 *
 * <p>Se dibuja en el stage del ki ({@code KiVfxBloomPipeline}: AFTER_PARTICLES sin shaderpack, AFTER_LEVEL con pack), justo
 * ANTES de la cola de ki: el ki es luz y va por encima del humo. No entra en el bloom (no es emisivo). Con shaderpack sigue
 * encendido (decisión del usuario: apagar con pack solo lo que falle probado).
 *
 * <p>Interruptor de cliente {@code fx.smoke}; {@code fx.quality} solo quita (tope de nubes: 2048 / 1024 / 512 / nada). Con el
 * humo apagado, los usos que antes eran partículas vainilla vuelven a serlo (la nube del dash); los nuevos simplemente no salen.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class KiSmoke {
    private KiSmoke() {}

    /** Tipos (InstC.z del shader). */
    public static final int SMOKE = 0, DUST = 1, EMBER = 2;

    private static final int CAP_MAX = 2048;
    /** Floats por instancia: InstA, InstB, InstC, InstD. */
    private static final int STRIDE = 16;

    // ── Estado de cada nube (SoA) ──
    private static final double[] X = new double[CAP_MAX], Y = new double[CAP_MAX], Z = new double[CAP_MAX];
    private static final float[] VX = new float[CAP_MAX], VY = new float[CAP_MAX], VZ = new float[CAP_MAX];
    private static final float[] AGE = new float[CAP_MAX], LIFE = new float[CAP_MAX];
    private static final float[] SIZE = new float[CAP_MAX], GROW = new float[CAP_MAX];
    private static final float[] R = new float[CAP_MAX], G = new float[CAP_MAX], B = new float[CAP_MAX], A = new float[CAP_MAX];
    private static final float[] SEED = new float[CAP_MAX], ROLL = new float[CAP_MAX];
    private static final float[] DRAG = new float[CAP_MAX], BUOY = new float[CAP_MAX];
    private static final byte[] KIND = new byte[CAP_MAX];
    /** Se dibuja DESPUÉS de la cola de ki ({@link #renderEmbers}): las brasas y la ceniza del aura, que nacen dentro del aura
     *  translúcida y quedarían tapadas por ella (P4.10). */
    private static final boolean[] LATE = new boolean[CAP_MAX];
    private static final float[] BLOCK_L = new float[CAP_MAX], SKY_L = new float[CAP_MAX];
    private static int count;
    private static int frameNo;
    private static double lastClock = -1.0;
    private static final RandomSource RNG = RandomSource.create();

    // ── GL ──
    private static @Nullable ShaderInstance shader;
    private static int vao, quadVbo, instVbo, vaoProgram = -1;
    private static @Nullable FloatBuffer upload;
    private static @Nullable TextureTarget depthCopy;
    /** El blit de depth falló una vez (formato distinto, p. ej. un shaderpack que cambia el depth): se lee el principal. */
    private static boolean blitBroken;
    private static final long[] ORDER = new long[CAP_MAX];

    // ── Emisores con duración (estela de dash, «hold» del banco) ──
    private static final class Trail {
        final int entityId; final double until; double carry;
        Trail(int id, double until) { this.entityId = id; this.until = until; }
    }
    private static final List<Trail> TRAILS = new ArrayList<>();
    /** Último roce de cada haz (reloj de PostFx), para no sembrar polvo cada frame. */
    private static final Map<Integer, Double> GRAZE_AT = new HashMap<>();
    /** {@code /zkvfx smoke hold}: nubes que se mantienen vivas delante de la cámara (banco de 200 partículas). */
    private static int holdCount;
    private static @Nullable Vec3 holdAt;

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent e) {
        shader = null;
        vaoProgram = -1;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "fx_smoke");
        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), id, DefaultVertexFormat.POSITION), s -> shader = s);
        } catch (Exception ex) {
            Zenkai.LOGGER.error("[Zenkai] El shader {} NO cargó ({}): el humo de Zenkai queda apagado.", id, ex.toString());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
        depthCopy = FxTargets.destroy(depthCopy);
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone e) { clear(); }

    public static void clear() {
        count = 0;
        legacyCount = 0;
        legacyAt = null;
        TRAILS.clear();
        GRAZE_AT.clear();
        holdCount = 0;
        holdAt = null;
    }

    public static int alive() { return count; }

    // ------------------------------------------------------------------ disponibilidad

    /** ¿Se dibuja el humo propio? Interruptor, calidad, shader cargado e instanciado disponible. */
    public static boolean enabled() {
        return ClientConfig.fxSmoke() && ClientConfig.fxQuality().postFx() && shader != null && instancing() != 0;
    }

    /** Tope de nubes según {@code fx.quality}: solo quita. */
    private static int cap() {
        return switch (ClientConfig.fxQuality()) {
            case FULL -> CAP_MAX;
            case MEDIUM -> CAP_MAX / 2;
            case LOW -> CAP_MAX / 4;
            case OFF -> 0;
        };
    }

    /** 1 = GL 3.3, 2 = ARB_instanced_arrays, 0 = sin divisor de atributos (el humo no se dibuja). */
    private static int instancingMode = -1;

    private static int instancing() {
        if (instancingMode < 0) {
            GLCapabilities caps = GL.getCapabilities();
            instancingMode = caps.OpenGL33 ? 1 : caps.GL_ARB_instanced_arrays ? 2 : 0;
            if (instancingMode == 0) Zenkai.LOGGER.warn("[Zenkai] Sin instanciado de atributos (GL 3.3): el humo de Zenkai queda apagado.");
        }
        return instancingMode;
    }

    private static float tune(KiVfxTuning.Param p) {
        return KiVfxTuning.get(p, (com.hmc.zenkai.feature.technique.KiTechniqueType) null);
    }

    // ------------------------------------------------------------------ API de bajo nivel

    /**
     * Una nube. {@code vel} en bloques/segundo; {@code size} = medio lado inicial en bloques; {@code grow} = cuánto crece al
     * final de su vida (×); {@code drag} = fracción de velocidad que queda tras un segundo; {@code buoy} = aceleración
     * vertical (bloques/s², positiva sube). Devuelve false si se llegó al tope.
     */
    public static boolean spawn(int kind, Vec3 pos, Vec3 vel, float size, float grow, float life, int rgb, float alpha,
                                float drag, float buoy) {
        return spawn(kind, pos, vel, size, grow, life, rgb, alpha, drag, buoy, kind == EMBER);
    }

    /** Igual, eligiendo si se dibuja después de la cola de ki ({@code late}: ceniza del aura, P4.10). Las brasas siempre. */
    public static boolean spawn(int kind, Vec3 pos, Vec3 vel, float size, float grow, float life, int rgb, float alpha,
                                float drag, float buoy, boolean late) {
        if (!enabled() || count >= cap()) return false;
        int i = count++;
        X[i] = pos.x; Y[i] = pos.y; Z[i] = pos.z;
        VX[i] = (float) vel.x; VY[i] = (float) vel.y; VZ[i] = (float) vel.z;
        AGE[i] = 0f;
        LIFE[i] = Math.max(0.05f, life * tune(KiVfxTuning.Param.FX_SMOKE_LIFE));
        SIZE[i] = size * tune(KiVfxTuning.Param.FX_SMOKE_SIZE);
        GROW[i] = grow;
        R[i] = ((rgb >> 16) & 0xFF) / 255f; G[i] = ((rgb >> 8) & 0xFF) / 255f; B[i] = (rgb & 0xFF) / 255f;
        A[i] = Mth.clamp(alpha, 0f, 1f);
        SEED[i] = RNG.nextFloat();
        ROLL[i] = RNG.nextFloat() * Mth.TWO_PI;
        DRAG[i] = drag;
        BUOY[i] = buoy;
        KIND[i] = (byte) kind;
        LATE[i] = late || kind == EMBER;
        sampleLight(i);
        return true;
    }

    // ------------------------------------------------------------------ emisores

    /** Gris del humo de ki: algo cálido, sin llegar a negro (con el borde oscuro del shader ya se lee). */
    private static final int SMOKE_RGB = 0x6E6A66;

    /**
     * Detonación grande (ki con radio ≥ 3,5, HEAVY_BLOW al máximo, EXPLOSION): columna de humo que sube desde el centro y, si
     * hay suelo debajo a menos de un radio, un anillo de polvo que corre por el suelo hacia fuera.
     */
    public static void detonation(Vec3 c, float radius) {
        detonation(c, radius, 1f);
    }

    /** {@code density} (0,2-1): cuánto del humo entero; también acorta su vida. */
    public static void detonation(Vec3 c, float radius, float density) {
        if (!enabled()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float rad = Math.max(1f, radius);
        int smoke = Math.round(Math.min(90, 14 + Math.round(rad * 6f)) * density);
        float lasting = 0.45f + 0.55f * density;
        for (int i = 0; i < smoke; i++) {
            Vec3 dir = randomDir().multiply(1.0, 0.6, 1.0);
            double r0 = RNG.nextDouble() * rad * 0.5;
            Vec3 p = c.add(dir.scale(r0));
            Vec3 v = dir.scale(rad * (0.8 + RNG.nextDouble() * 0.9)).add(0, 0.6 + RNG.nextDouble() * rad * 0.25, 0);
            spawn(SMOKE, p, v, 0.35f + rad * 0.09f + RNG.nextFloat() * 0.25f, 2.4f + RNG.nextFloat(),
                    (2.2f + RNG.nextFloat() * 1.6f) * lasting, shade(SMOKE_RGB, 0.85f + RNG.nextFloat() * 0.3f), 0.85f, 0.25f,
                    0.9f + RNG.nextFloat() * 0.6f);
        }
        Ground g = groundBelow(level, c, rad + 1.0);
        if (g != null) groundRing(level, new Vec3(c.x, g.surfaceY + 0.15, c.z), rad, g.rgb);
    }

    /** Anillo de polvo que sale corriendo por el suelo desde {@code at}. */
    public static void groundRing(ClientLevel level, Vec3 at, float radius, int rgb) {
        int n = Math.min(72, 12 + Math.round(radius * 5f));
        for (int i = 0; i < n; i++) {
            double ang = (i + RNG.nextDouble() * 0.6) / n * Math.PI * 2.0;
            Vec3 dir = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 p = at.add(dir.scale(radius * 0.25));
            // Rozamiento 0,15/s: recorre ~v/ln(1/0,15) ≈ v·0,53 bloques. Que llegue a ~1,3 radios.
            Vec3 v = dir.scale(radius * (2.0 + RNG.nextDouble() * 0.8)).add(0, 0.25 + RNG.nextDouble() * 0.35, 0);
            spawn(DUST, p, v, 0.3f + radius * 0.05f + RNG.nextFloat() * 0.15f, 2.6f, 1.6f + RNG.nextFloat() * 1.2f,
                    shade(rgb, 0.9f + RNG.nextFloat() * 0.2f), 1f, 0.15f, 0.25f);
        }
    }

    /**
     * Haz que pasa a ras de suelo: polvo levantado bajo los puntos del cuerpo que estén a menos de medio diámetro + 1,5 bloques
     * del suelo. Lo llama {@code KiVfxProjectileRenderer} cada frame; aquí se limita a 12 veces por segundo por haz.
     */
    public static void beamGraze(int entityId, List<Vec3> path, float diameter, int rgb, boolean held) {
        if (!enabled() || path == null || path.size() < 2) return;
        double now = PostFx.clock();
        Double last = GRAZE_AT.get(entityId);
        if (last != null && now - last < 1.0 / (held ? 3.0 : 12.0) && now >= last) return;
        GRAZE_AT.put(entityId, now);
        if (GRAZE_AT.size() > 64) GRAZE_AT.clear();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        // Quieto en un choque, solo levanta polvo si toca el suelo: si no, se junta una nube que tapa a los dos.
        double reach = diameter * 0.5 + (held ? 0.2 : 1.5);
        // Puntos repartidos por el cuerpo (como mucho 8 muestras), solo hasta 64 bloques de la cámara.
        Vec3 a = path.get(0), b = path.get(path.size() - 1);
        double len = a.distanceTo(b);
        int samples = (int) Mth.clamp(len / 3.0, 2, 8);
        for (int s = 0; s < samples; s++) {
            Vec3 p = a.lerp(b, (s + RNG.nextDouble()) / samples);
            if (p.distanceToSqr(cam) > 64 * 64) continue;
            Ground g = groundBelow(level, p, reach);
            if (g == null) continue;
            float near = (float) (1.0 - (p.y - g.surfaceY) / reach);
            if (p.y - g.surfaceY < diameter * 0.5 + 0.4) ScorchFx.graze(new Vec3(p.x, g.surfaceY, p.z), diameter, rgb);
            int n = 1 + Math.round(near * 2f);
            Vec3 axis = b.subtract(a).normalize();
            Vec3 side = new Vec3(-axis.z, 0, axis.x);
            if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
            side = side.normalize();
            for (int k = 0; k < n; k++) {
                double sgn = RNG.nextBoolean() ? 1.0 : -1.0;
                Vec3 at = new Vec3(p.x, g.surfaceY + 0.1, p.z).add(side.scale(sgn * diameter * 0.3));
                Vec3 v = side.scale(sgn * (2.0 + RNG.nextDouble() * 2.5) * (0.5 + near))
                        .add(axis.scale(1.0 + RNG.nextDouble())).add(0, 0.6 + RNG.nextDouble() * 1.2, 0);
                spawn(DUST, at, v, 0.25f + diameter * 0.06f + RNG.nextFloat() * 0.2f, 2.2f, 1.1f + RNG.nextFloat() * 0.8f,
                        shade(g.rgb, 0.9f + RNG.nextFloat() * 0.2f), 0.95f, 0.2f, 0.5f);
            }
        }
    }

    /**
     * Polvo del dash normal (desde {@code DashAnimPacket}). Hasta P4.9 lo mandaba el servidor como 6 {@code ParticleTypes.CLOUD};
     * ahora lo decide cada cliente: estela pixelada o, con {@code fx.smoke} apagado, la nube vanilla de siempre. Vive AQUÍ y no en
     * el packet, y recibe EXACTAMENTE {@code AbstractClientPlayer} (el tipo de la variable del packet): si recibiera
     * {@code Entity}, el verificador del packet tendría que cargar {@code AbstractClientPlayer} para comprobar la conversión y el
     * servidor dedicado no arranca (lo cazaron los gametests, 2026-11-27).
     */
    public static void dashDust(net.minecraft.client.player.AbstractClientPlayer p) {
        if (enabled()) { dashTrail(p); return; }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (int i = 0; i < 6; i++) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.CLOUD,
                    p.getX() + RNG.nextGaussian() * 0.25, p.getY() + 0.1 + RNG.nextGaussian() * 0.05,
                    p.getZ() + RNG.nextGaussian() * 0.25, 0.0, 0.02, 0.0);
        }
    }

    /** Estela de dash: unos décimos de segundo de polvo (si hay suelo cerca) o de aire levantado detrás de la entidad. */
    public static void dashTrail(Entity e) {
        if (!enabled()) return;
        TRAILS.add(new Trail(e.getId(), PostFx.clock() + 0.28));
        // Arranque: un golpe de polvo en los pies, como la nube vanilla de antes pero en píxeles.
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Ground g = groundBelow(level, e.position().add(0, 0.2, 0), 1.6);
        if (g != null) {
            for (int i = 0; i < 6; i++) {
                Vec3 d = randomDir().multiply(1.0, 0.0, 1.0);
                spawn(DUST, new Vec3(e.getX(), g.surfaceY + 0.1, e.getZ()).add(d.scale(0.3)),
                        d.scale(1.5 + RNG.nextDouble()).add(0, 0.3, 0), 0.22f + RNG.nextFloat() * 0.1f, 2.2f,
                        0.7f + RNG.nextFloat() * 0.4f, shade(g.rgb, 0.95f + RNG.nextFloat() * 0.1f), 0.9f, 0.1f, 0.3f);
            }
        }
    }

    // ------------------------------------------------------------------ banco y /zkvfx

    /** {@code /zkvfx smoke hold <n>}: mantiene {@code n} nubes vivas en {@code at} (0 = para). */
    public static void hold(int n, @Nullable Vec3 at) {
        holdCount = Math.max(0, n);
        holdAt = at;
    }

    /**
     * {@code /zkvfx smoke hold <n> legacy}: el «antes» del banco. Mantiene ~{@code n} partículas VAINILLA ({@code aura_dust},
     * la nube que usaban el polvo del aura y la EXPLOSION) vivas en {@code at}: una partícula de vida media 50 ticks, así que
     * se siembran n/50 por tick.
     */
    public static void holdLegacy(int n, @Nullable Vec3 at) {
        legacyCount = Math.max(0, n);
        legacyAt = at;
    }

    private static int legacyCount;
    private static @Nullable Vec3 legacyAt;
    private static double legacyCarry;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        if (legacyCount <= 0 || legacyAt == null) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || Minecraft.getInstance().isPaused()) return;
        legacyCarry += legacyCount / 50.0;
        while (legacyCarry >= 1.0) {
            legacyCarry -= 1.0;
            Vec3 d = randomDir();
            Vec3 p = legacyAt.add(d.scale(RNG.nextDouble() * 2.5));
            level.addParticle(com.hmc.zenkai.registry.ModParticles.auraDust(shade(SMOKE_RGB, 0.9f + RNG.nextFloat() * 0.2f), 2.2f),
                    p.x, p.y, p.z, d.x * 0.015, 0.02, d.z * 0.015);
        }
    }

    /** Ráfaga de prueba ({@code /zkvfx smoke burst}): una detonación del radio pedido en {@code at}. */
    public static void burst(Vec3 at, float radius) { detonation(at, radius); }

    // ------------------------------------------------------------------ simulación

    private static void update(double dt) {
        frameNo++;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) { count = 0; return; }
        if (dt > 0) {
            for (int i = 0; i < count; ) {
                AGE[i] += (float) dt;
                if (AGE[i] >= LIFE[i]) { removeAt(i); continue; }
                float keep = (float) Math.pow(DRAG[i], dt);
                VX[i] *= keep; VY[i] *= keep; VZ[i] *= keep;
                VY[i] += BUOY[i] * (float) dt;
                X[i] += VX[i] * dt; Y[i] += VY[i] * dt; Z[i] += VZ[i] * dt;
                i++;
            }
            emitTrails(level, dt);
        }
        if (holdCount > 0 && holdAt != null) {
            while (count < Math.min(holdCount, cap())) {
                Vec3 d = randomDir();
                if (!spawn(SMOKE, holdAt.add(d.scale(RNG.nextDouble() * 2.5)), d.scale(0.3).add(0, 0.4, 0),
                        0.45f + RNG.nextFloat() * 0.2f, 1.8f, 2.5f, shade(SMOKE_RGB, 0.9f + RNG.nextFloat() * 0.2f), 0.85f,
                        0.4f, 0.2f)) break;
            }
        }
        // Luz del mundo: una nube de cada ocho por frame (la luz cambia despacio y getBrightness no es gratis).
        for (int i = frameNo & 7; i < count; i += 8) sampleLight(i);
    }

    private static void emitTrails(ClientLevel level, double dt) {
        double now = PostFx.clock();
        for (int t = TRAILS.size() - 1; t >= 0; t--) {
            Trail tr = TRAILS.get(t);
            Entity e = level.getEntity(tr.entityId);
            if (e == null || now >= tr.until) { TRAILS.remove(t); continue; }
            tr.carry += dt * 40.0; // 40 nubes por segundo de dash
            Ground g = groundBelow(level, e.position().add(0, 0.2, 0), 2.5);
            while (tr.carry >= 1.0) {
                tr.carry -= 1.0;
                Vec3 back = e.getDeltaMovement().scale(-1.0);
                if (g != null) {
                    Vec3 at = new Vec3(e.getX() + (RNG.nextDouble() - 0.5) * 0.6, g.surfaceY + 0.1, e.getZ() + (RNG.nextDouble() - 0.5) * 0.6);
                    spawn(DUST, at, back.scale(4.0).add(0, 0.5 + RNG.nextDouble() * 0.5, 0), 0.2f + RNG.nextFloat() * 0.1f,
                            2.4f, 0.6f + RNG.nextFloat() * 0.4f, shade(g.rgb, 0.95f + RNG.nextFloat() * 0.1f), 0.85f, 0.12f, 0.4f);
                } else {
                    // En el aire: estela de aire desplazado, clara y muy breve.
                    Vec3 at = e.position().add(0, e.getBbHeight() * 0.5, 0).add(randomDir().scale(0.3));
                    spawn(SMOKE, at, back.scale(2.0), 0.18f + RNG.nextFloat() * 0.08f, 2.0f, 0.35f + RNG.nextFloat() * 0.2f,
                            0xD8D8D8, 0.45f, 0.05f, 0.1f);
                }
            }
        }
    }

    private static void removeAt(int i) {
        int last = --count;
        if (i == last) return;
        X[i] = X[last]; Y[i] = Y[last]; Z[i] = Z[last];
        VX[i] = VX[last]; VY[i] = VY[last]; VZ[i] = VZ[last];
        AGE[i] = AGE[last]; LIFE[i] = LIFE[last]; SIZE[i] = SIZE[last]; GROW[i] = GROW[last];
        R[i] = R[last]; G[i] = G[last]; B[i] = B[last]; A[i] = A[last];
        SEED[i] = SEED[last]; ROLL[i] = ROLL[last]; DRAG[i] = DRAG[last]; BUOY[i] = BUOY[last];
        KIND[i] = KIND[last]; LATE[i] = LATE[last]; BLOCK_L[i] = BLOCK_L[last]; SKY_L[i] = SKY_L[last];
    }

    private static void sampleLight(int i) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        BlockPos p = BlockPos.containing(X[i], Y[i], Z[i]);
        // La nube que nace bajo tierra (impacto en el suelo) toma la luz de la superficie: con la del bloque macizo salía negra.
        for (int up = 0; up < 6 && level.getBlockState(p).isSolidRender(level, p); up++) p = p.above();
        BLOCK_L[i] = level.getBrightness(LightLayer.BLOCK, p);
        SKY_L[i] = level.getBrightness(LightLayer.SKY, p);
    }

    // ------------------------------------------------------------------ dibujo

    /**
     * Avanza la simulación y dibuja el lote en {@code world} (el target del mundo en ese stage: particlesTarget en Fabulous,
     * el principal si no). Lo llama {@code KiVfxBloomPipeline} en su stage, antes de la cola de ki. Al acabar vuelve a
     * enganchar el framebuffer que había (con shaderpack, el de Iris): sin humo vivo no toca nada.
     */
    public static void render(RenderTarget world, Camera camera, Matrix4f projection) {
        double clock = PostFx.clock();
        double dt = lastClock < 0 || clock < lastClock ? 0.0 : Math.min(0.25, clock - lastClock);
        lastClock = clock;
        depthThisPass = 0;
        if (IrisCompat.renderingShadowPass()) return;
        if (!enabled()) { count = 0; return; }
        update(dt);
        draw(world, camera, projection, false);
    }

    /**
     * Brasas del aura (P4.10), DESPUÉS de la cola de ki: el aura es translúcida y se dibuja tras el humo, así que tapaba las
     * brasas que nacen dentro de ella igual que tapa al propio jugador (capturas del 2026-11-27: solo se veían las del Oozaru,
     * cuya aura es transparente junto al cuerpo). Una brasa es luz, como el ki: va encima. Sin simular otra vez (ya lo hizo
     * {@link #render} este frame).
     */
    public static void renderEmbers(RenderTarget world, Camera camera, Matrix4f projection) {
        if (IrisCompat.renderingShadowPass() || !enabled() || count == 0) return;
        draw(world, camera, projection, true);
    }

    /** Depth copiado en la pasada de humo de este frame (0 = aún no): la de brasas lo reutiliza. */
    private static int depthThisPass;

    private static void draw(RenderTarget world, Camera camera, Matrix4f projection, boolean embers) {
        ShaderInstance sh = shader;
        if (sh == null) return;

        GpuProfiler.begin(GpuProfiler.Stage.SMOKE);
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        Vec3 cam = camera.getPosition();
        int n = fillInstances(cam, embers);
        int prevFbo = FxTargets.boundFramebuffer();
        if (n > 0 && ensureVao(sh)) {
            int depthTex = depthThisPass != 0 ? depthThisPass : depthTexture(world, main);
            depthThisPass = depthTex;
            world.bindWrite(true);
            List<KiLights.Light> lights = ClientConfig.fxKiLights() ? KiLights.pick(cam, PostFx.clock()) : List.of();
            for (int k = 0; k < KiLights.MAX; k++) {
                if (k < lights.size()) {
                    KiLights.Light l = lights.get(k);
                    sh.safeGetUniform("LightA" + k).set((float) (l.a().x - cam.x), (float) (l.a().y - cam.y), (float) (l.a().z - cam.z),
                            l.radius() * tune(KiVfxTuning.Param.FX_LIGHT_RADIUS));
                    sh.safeGetUniform("LightB" + k).set((float) (l.b().x - cam.x), (float) (l.b().y - cam.y), (float) (l.b().z - cam.z),
                            l.intensity());
                    sh.safeGetUniform("LightC" + k).set(l.r(), l.g(), l.bl(), 0f);
                } else {
                    sh.safeGetUniform("LightA" + k).set(0f, 0f, 0f, 0f);
                    sh.safeGetUniform("LightB" + k).set(0f, 0f, 0f, 0f);
                }
            }
            Matrix4f view = new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf()));
            sh.safeGetUniform("ViewMat").set(view);
            sh.safeGetUniform("ProjMat2").set(projection);
            sh.safeGetUniform("TintGain").set(tune(KiVfxTuning.Param.FX_SMOKE_TINT));
            sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
            sh.safeGetUniform("DepthParams").set(projection.m22(), projection.m32());
            sh.safeGetUniform("SoftRange").set(tune(KiVfxTuning.Param.FX_SMOKE_SOFT));
            sh.safeGetUniform("PixelSize").set(tune(KiVfxTuning.Param.FX_SMOKE_TEXEL));
            sh.safeGetUniform("EdgeDark").set(tune(KiVfxTuning.Param.FX_SMOKE_EDGE));
            mc.gameRenderer.lightTexture().turnOnLightLayer();
            sh.setSampler("Sampler2", RenderSystem.getShaderTexture(2));
            sh.setSampler("DepthSampler", depthTex);

            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            sh.apply();
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instVbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, upload, GL15.GL_STREAM_DRAW);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_STRIP, 0, 4, n);
            GlStateManager._glBindVertexArray(0);
            BufferUploader.invalidate();
            sh.clear();
            mc.gameRenderer.lightTexture().turnOffLightLayer();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            FxTargets.restore(prevFbo, main);
        }
        GpuProfiler.end(GpuProfiler.Stage.SMOKE);
    }

    /** Ordena de lejos a cerca y escribe las instancias en {@link #upload}: solo brasas o solo lo demás. @return cuántas. */
    private static int fillInstances(Vec3 cam, boolean embers) {
        int n = 0;
        for (int i = 0; i < count; i++) {
            if (LATE[i] != embers) continue;
            double dx = X[i] - cam.x, dy = Y[i] - cam.y, dz = Z[i] - cam.z;
            float d2 = (float) (dx * dx + dy * dy + dz * dz);
            // Distancia positiva: sus bits de float ordenan igual que el número. Índice en la parte baja.
            ORDER[n++] = ((long) Float.floatToRawIntBits(d2) << 32) | i;
        }
        Arrays.sort(ORDER, 0, n);
        if (upload == null) upload = MemoryUtil.memAllocFloat(CAP_MAX * STRIDE);
        FloatBuffer buf = upload;
        buf.clear();
        for (int k = n - 1; k >= 0; k--) {
            int i = (int) (ORDER[k] & 0xFFFFFFFFL);
            float t = AGE[i] / LIFE[i];
            float ease = 1f - (1f - t) * (1f - t);
            float size = SIZE[i] * (1f + (GROW[i] - 1f) * ease);
            buf.put((float) (X[i] - cam.x)).put((float) (Y[i] - cam.y)).put((float) (Z[i] - cam.z)).put(size);
            buf.put(R[i]).put(G[i]).put(B[i]).put(A[i]);
            buf.put(t).put(SEED[i]).put(KIND[i]).put(ROLL[i]);
            buf.put(BLOCK_L[i]).put(SKY_L[i]).put(KIND[i] == EMBER ? 1f : 0f).put(0f);
        }
        buf.flip();
        return n;
    }

    /**
     * Depth de la escena para el fundido suave: copia del depth del framebuffer del mundo (leer un depth enganchado al mismo
     * framebuffer en el que se dibuja con test de profundidad sería un bucle de realimentación). Si el blit falla (un
     * shaderpack con otro formato de depth), se lee el depth principal tal cual a partir de ahí.
     */
    private static int depthTexture(RenderTarget world, RenderTarget main) {
        if (blitBroken) return main.getDepthTextureId();
        int fbo = world.frameBufferId;
        if (depthCopy == null) {
            depthCopy = new TextureTarget(world.width, world.height, true, Minecraft.ON_OSX);
        } else if (depthCopy.width != world.width || depthCopy.height != world.height) {
            depthCopy.resize(world.width, world.height, Minecraft.ON_OSX);
        }
        while (GL11.glGetError() != GL11.GL_NO_ERROR) { /* vaciar errores ajenos */ }
        GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, fbo);
        GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, depthCopy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, world.width, world.height, 0, 0, depthCopy.width, depthCopy.height,
                GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        if (GL11.glGetError() != GL11.GL_NO_ERROR) {
            blitBroken = true;
            Zenkai.LOGGER.warn("[Zenkai] No se pudo copiar el depth para el humo (formato distinto): se lee el depth principal.");
        }
        return blitBroken ? main.getDepthTextureId() : depthCopy.getDepthTextureId();
    }

    /** VAO con el quad (Position, por vértice) y el búfer de instancias (InstA..D, divisor 1). Se rehace si cambia el programa. */
    private static boolean ensureVao(ShaderInstance sh) {
        int program = sh.getId();
        if (vao != 0 && vaoProgram == program) return true;
        if (vao == 0) {
            vao = GlStateManager._glGenVertexArrays();
            quadVbo = GlStateManager._glGenBuffers();
            instVbo = GlStateManager._glGenBuffers();
        }
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, quadVbo);
        FloatBuffer quad = MemoryUtil.memAllocFloat(12);
        quad.put(new float[]{-1f, -1f, 0f, 1f, -1f, 0f, -1f, 1f, 0f, 1f, 1f, 0f}).flip();
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, quad, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(quad);
        // Position va en la 0: ShaderInstance enlaza así los atributos del formato (POSITION).
        GL20.glEnableVertexAttribArray(0);
        GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 12, 0L);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instVbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) CAP_MAX * STRIDE * 4, GL15.GL_STREAM_DRAW);
        String[] names = {"InstA", "InstB", "InstC", "InstD"};
        for (int k = 0; k < names.length; k++) {
            int loc = GL20.glGetAttribLocation(program, names[k]);
            if (loc < 0) continue; // el compilador puede quitar uno que no se use
            GL20.glEnableVertexAttribArray(loc);
            GL20.glVertexAttribPointer(loc, 4, GL11.GL_FLOAT, false, STRIDE * 4, (long) k * 16);
            if (instancing() == 1) GL33.glVertexAttribDivisor(loc, 1);
            else ARBInstancedArrays.glVertexAttribDivisorARB(loc, 1);
        }
        GlStateManager._glBindVertexArray(0);
        BufferUploader.invalidate();
        vaoProgram = program;
        return true;
    }

    // ------------------------------------------------------------------ utilidades

    private record Ground(double surfaceY, int rgb) {}

    /** Primer bloque sólido y visible bajo {@code p} hasta {@code reach} bloques, con el color de su polvo. */
    private static @Nullable Ground groundBelow(ClientLevel level, Vec3 p, double reach) {
        int steps = (int) Math.ceil(reach) + 1;
        for (int dy = 0; dy <= steps; dy++) {
            BlockPos pos = BlockPos.containing(p.x, p.y - 0.01 - dy, p.z);
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || !state.getFluidState().isEmpty() || state.getRenderShape() == RenderShape.INVISIBLE) continue;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            double surface = pos.getY() + shape.max(Direction.Axis.Y);
            if (p.y - surface > reach) return null;
            int c = AuraChargeGroundFx.dustColor(level, new AuraChargeGroundFx.Ground(state, pos, surface, Math.max(0.0, p.y - surface)));
            return new Ground(surface, mix(c, DUST_GREY, 0.4f));
        }
        return null;
    }

    private static Vec3 randomDir() {
        double u = RNG.nextDouble() * 2.0 - 1.0, th = RNG.nextDouble() * Math.PI * 2.0, s = Math.sqrt(1.0 - u * u);
        return new Vec3(s * Math.cos(th), u, s * Math.sin(th));
    }

    /** Gris pardo hacia el que se lleva el polvo: con el tinte del bloque tal cual, la hierba levantaba polvo verde lima
     *  (la nube vainilla lo disimulaba con el sombreado de su textura; la del shader es plana). */
    private static final int DUST_GREY = 0x9C9286;

    private static int mix(int a, int b, float t) {
        int r = Math.round(Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF));
        int g = Math.round(Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF));
        int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
        return (r << 16) | (g << 8) | bl;
    }

    private static int shade(int rgb, float k) {
        int r = Mth.clamp(Math.round(((rgb >> 16) & 0xFF) * k), 0, 255);
        int g = Mth.clamp(Math.round(((rgb >> 8) & 0xFF) * k), 0, 255);
        int b = Mth.clamp(Math.round((rgb & 0xFF) * k), 0, 255);
        return (r << 16) | (g << 8) | b;
    }
}
