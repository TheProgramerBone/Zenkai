package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.content.blockentity.AllDragonBalls.AllDragonBallsEntity;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity.Phase;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import static com.hmc.zenkai.client.render_and_model_entities.entity.ShenlongRenderer.eyeLight;
import static com.hmc.zenkai.client.render_and_model_entities.entity.ShenlongRenderer.ramp;

/**
 * La luz de Shenlong: las esferas laten, revientan en un pilar por el que él sube, el deseo cae sobre quien lo pidió y, al irse, el
 * pilar se lo traga. Lo continuo se pinta por fotograma con la edad de la fase; lo de una vez
 * (onda, rayos, temblor) sale del tick. Con {@code fx.quality} Apagada queda solo la animación.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ShenlongFx {
    private ShenlongFx() {}

    private static final int GOLD = 0xFFC83C;
    private static final float[] GOLD_RGB = SoftFx.rgb(GOLD), PALE = SoftFx.pale(GOLD_RGB, 0.8f);
    private static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0), Z = new Vec3(0, 0, 1);
    /** Segundo del clip en que revientan las esferas (SALIDA en tools/gen_shenlong_animations.py). */
    private static final float BURST = 1.5f;
    /** Segundo en que la cabeza llega a las esferas al regresar (lo imprime el mismo script). */
    private static final float DIVE = 4.2f;
    private static final float PILLAR = 24f;

    private static final Set<ShenLongEntity> ACTIVE = new LinkedHashSet<>();

    /** Centro del bloque de las esferas: el dragón se crea un bloque por encima. */
    private static Vec3 balls(Vec3 dragon) { return dragon.add(0, -0.7, 0); }

    private static boolean off() { return ClientConfig.fxQuality() == EffectsQuality.OFF; }

    // ── La noche prestada ─────────────────────────────────────────────────────
    // En las dimensiones de hora fija el servidor no puede adelantar el reloj (AllDragonBallsEntity.darkenSky no hace nada),
    // así que el anochecer lo pinta el cliente mientras ve un dragón. Se aclara en lo que tardan las esferas en irse.
    private static float night, nightBefore;
    private static long dragonSeen = Long.MIN_VALUE;

    /** 0 = hora normal, 1 = noche de invocación. No depende de {@code fx.quality}: es parte de la escena, no un adorno. */
    public static float night(float partial) { return Mth.lerp(partial, nightBefore, night); }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        var level = Minecraft.getInstance().level;
        if (level == null || Minecraft.getInstance().isPaused()) return;
        boolean out = dragonSeen != Long.MIN_VALUE && Math.abs(level.getGameTime() - dragonSeen) <= 5;
        nightBefore = night;
        night = Mth.clamp(night + (out ? 1f / 30f : -1f / AllDragonBallsEntity.SKY_CLEARS), 0f, 1f);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        ACTIVE.clear();
        night = nightBefore = 0f;
        dragonSeen = Long.MIN_VALUE;
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post e) {
        if (!(e.getEntity() instanceof ShenLongEntity dragon) || !dragon.level().isClientSide) return;
        dragonSeen = dragon.level().getGameTime();
        Phase phase = dragon.getPhase();
        if (phase == Phase.IDLE || off()) { ACTIVE.remove(dragon); return; }
        ACTIVE.add(dragon);
        int age = dragon.phaseAge() - ShenLongEntity.BLEND;
        Vec3 at = balls(dragon.position());
        RandomSource rng = dragon.getRandom();
        switch (phase) {
            case EMERGE -> {
                if (age == (int) (BURST * 20)) {
                    GroundWaveFx.start(at, 7f, GOLD, 0);
                    KiBolts.burst(at.add(0, 1, 0), Y, 7f, 7, GOLD, 0xFFF3B0);
                }
                // Rayos que bajan alrededor mientras sube.
                if (age > BURST * 20 && age < 105 && age % 7 == 0) {
                    double a = rng.nextDouble() * Math.PI * 2, r = 4 + rng.nextDouble() * 5;
                    KiBolts.bolt(at.add(Math.cos(a) * r, 15 + rng.nextDouble() * 4, Math.sin(a) * r), new Vec3(0, -1, 0), 9f, GOLD, rng);
                }
            }
            case DEPART -> {
                if (age == (int) (DIVE * 20)) {
                    GroundWaveFx.start(at, 5f, GOLD, 0);
                    CameraTremor.shake(0.35f, 0);
                }
                if (age == 111) farewell(at);
            }
            default -> {}
        }
    }

    /** Se cierra el pilar. Lo que hacen después las esferas es de su bloque: {@link DragonBallsAwayFx}. */
    private static void farewell(Vec3 at) {
        SoftFx.add(at, 3f, 0, 0.6f, (b, age) -> {
            float k = age / 0.6f, a = (1f - k) * (1f - k);
            b.ring(at.add(0, 0.1, 0), X, Z, 1f + 5f * (float) Math.sqrt(k), 1.4f, GOLD_RGB, 0.8f * a);
        });
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ACTIVE.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        ACTIVE.removeIf(d -> d.isRemoved() || d.level() != level);
        Vec3 cam = e.getCamera().getPosition();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (ShenLongEntity dragon : ACTIVE) {
            float t = dragon.clipSeconds(partial);
            Vec3 at = balls(dragon.getPosition(partial));
            switch (dragon.getPhase()) {
                case EMERGE -> {
                    emerge(at, cam, t);
                    eyeGlow(dragon, cam, t, partial);
                }
                case GRANT -> {
                    grant(dragon, cam, t, partial);
                    eyeGlow(dragon, cam, t, partial);
                }
                case DEPART -> depart(at, cam, t);
                default -> {}
            }
        }
    }

    private static void emerge(Vec3 at, Vec3 cam, float t) {
        // Latido: tres pulsos cada vez más fuertes, y se quedan encendidas mientras sale.
        float beat = t < BURST ? (float) Math.pow(Mth.sin(Mth.PI * (Math.max(0f, t + 0.3f) / 0.6f % 1f)), 2) * (0.45f + 0.35f * Math.max(0f, t)) : 1f;
        float balls = beat * (1f - ramp(t, 5.2f, 6.4f));
        float grow = ramp(t, BURST - 0.05f, BURST + 0.3f), fade = 1f - ramp(t, 4.4f, 5.8f);
        // Destello al reventar y luego más tenue: tiene que verse el dragón dentro.
        float strength = grow * fade * (0.42f + 0.58f * (1f - ramp(t, BURST + 0.2f, BURST + 0.9f)));
        KiLights.add(at.add(0, 1, 0), GOLD, 16f, Math.max(balls * 0.6f, strength * 1.2f));
        SoftFx.paint(at, cam, t, 1f, (b, age) -> {
            glow(b, at, 1.7f + 0.5f * balls, GOLD_RGB, 0.85f * balls);
            b.ring(at.add(0, -0.2, 0), X, Z, 1.4f + 0.8f * balls, 1.1f, GOLD_RGB, 0.6f * balls);
            pillar(b, at, PILLAR * grow, 1.25f + 0.1f * Mth.sin(age * 23f), strength);
            helix(b, at, PILLAR * 0.75f * ramp(age, BURST, BURST + 1.6f), age, 0.8f * grow * fade);
        });
    }

    private static final float[] RED = SoftFx.rgb(0xFF2814), HOT = SoftFx.pale(RED, 0.75f);
    /** Dónde tiene los ojos en este fotograma, respecto a su posición: lo dice el renderer, que es quien conoce el hueso. */
    private static final Map<ShenLongEntity, Vec3[]> EYES = new WeakHashMap<>();

    public static void eyes(ShenLongEntity dragon, Vec3 one, Vec3 other) { EYES.put(dragon, new Vec3[]{one, other}); }

    /** El brillo de los ojos: con un fogonazo al encenderse y un halo corto: más grande se comía la cabeza y ya no se leían dos ojos. */
    private static void eyeGlow(ShenLongEntity dragon, Vec3 cam, float t, float partial) {
        float k = eyeLight(dragon.getPhase(), t);
        Vec3[] eyes = EYES.get(dragon);
        if (k <= 0.01f || eyes == null) return;
        Vec3 base = dragon.getPosition(partial);
        float flash = dragon.getPhase() == Phase.GRANT ? 1f - ramp(t, 0.15f, 0.7f) : 0f;
        KiLights.add(base.add(eyes[0]), 0xFF2814, 7f, k);
        for (Vec3 eye : eyes) {
            Vec3 p = base.add(eye), at = p.add(cam.subtract(p).normalize().scale(0.3));   // hacia la cámara: si no, media bola queda dentro de la cabeza
            SoftFx.paint(at, cam, t, 1f, (b, age) -> {
                float beat = 1f + 0.08f * Mth.sin(age * 22f);
                glow(b, at, (0.75f + 0.55f * flash) * beat, RED, 0.3f * k);
                glow(b, at, (0.34f + 0.2f * flash) * beat, RED, k);
                glow(b, at, 0.17f + 0.1f * flash, HOT, k);
            });
        }
    }

    private static void grant(ShenLongEntity dragon, Vec3 cam, float t, float partial) {
        float k = ramp(t, 0f, 0.4f) * (1f - ramp(t, 1.3f, 1.95f));
        Entity wisher = dragon.getWisher();
        if (k <= 0.01f || wisher == null) return;
        Vec3 feet = wisher.getPosition(partial);
        KiLights.add(feet.add(0, 1, 0), GOLD, 9f, k);
        // En primera persona solo el aro del suelo y las cintas que suben: el velo taparía la pantalla.
        boolean own = wisher == Minecraft.getInstance().getCameraEntity() && Minecraft.getInstance().options.getCameraType().isFirstPerson();
        SoftFx.paint(feet, cam, t, 1f, (b, age) -> {
            b.ring(feet.add(0, 0.06, 0), X, Z, 1.6f, 0.9f, GOLD_RGB, 0.7f * k);
            for (int i = 0; i < 3; i++) {
                float u = (age * 0.8f + i / 3f) % 1f;
                b.ring(feet.add(0, 0.1 + 2.6 * u, 0), X, Z, 1.25f - 0.35f * u, 0.22f, GOLD_RGB, k * Mth.sin(Mth.PI * u));
            }
            for (int i = 0; i < 6; i++) {
                double a = age * 1.6 + i * Math.PI / 3;
                float len = 1.6f + 0.9f * Mth.sin(age * 5f + i * 2.1f);
                b.tongue(feet.add(Math.cos(a) * 1.35, 0, Math.sin(a) * 1.35), Y, len, 0.13f, GOLD_RGB, 0.8f * k);
            }
            if (!own) pillar(b, feet, 12f * ramp(age, 0f, 0.3f), 0.7f, 0.35f * k);
        });
    }

    /** Las esferas se encienden mientras da la vuelta y abren el pilar justo antes de que se lance de cabeza por él. */
    private static void depart(Vec3 at, Vec3 cam, float t) {
        float close = 1f - ramp(t, 5.3f, 5.75f), k = ramp(t, 2.2f, 3.8f) * close, open = ramp(t, 3.0f, 3.9f);
        float swallow = ramp(t, DIVE - 0.1f, DIVE + 0.25f);
        KiLights.add(at.add(0, 1, 0), GOLD, 16f, k);
        SoftFx.paint(at, cam, t, 1f, (b, age) -> {
            glow(b, at, 1.6f + 1.1f * swallow + 0.15f * Mth.sin(age * 20f) * swallow, GOLD_RGB, 0.9f * k);
            b.ring(at.add(0, -0.2, 0), X, Z, 2.2f, 1.1f, GOLD_RGB, 0.6f * k);
            // Aros que se cierran sobre las esferas mientras se lo tragan.
            for (int i = 0; i < 2; i++) {
                float u = (age * 1.6f + i * 0.5f) % 1f;
                b.ring(at.add(0, -0.1, 0), X, Z, 5f - 4f * u, 0.5f, GOLD_RGB, 0.7f * swallow * close * Mth.sin(Mth.PI * u));
            }
            // El pilar baja con la cola.
            float h = PILLAR * 0.7f * (1f - ramp(age, DIVE + 0.3f, 5.7f)) * open;
            pillar(b, at, h, 1.0f, 0.4f * k);
            helix(b, at, h * 0.9f, -age * 1.4f, 0.8f * k);
        });
    }

    // ── Piezas ────────────────────────────────────────────────────────────────────────────────

    /** Haz vertical: halo ancho, cuerpo dorado y núcleo casi blanco, fundido en la punta. */
    private static void pillar(SoftFx.Brush b, Vec3 at, float height, float width, float alpha) {
        if (alpha <= 0.01f || height <= 0.1f) return;
        final int n = 9;
        Vec3[] pts = new Vec3[n];
        float[] halo = new float[n], body = new float[n], core = new float[n], ha = new float[n], ba = new float[n], ca = new float[n];
        for (int i = 0; i < n; i++) {
            float u = i / (float) (n - 1), end = 1f - u * u * u;
            pts[i] = at.add(0, height * u, 0);
            body[i] = width * (1f + 0.35f * u);
            halo[i] = body[i] * 2.1f;
            core[i] = body[i] * 0.4f;
            ha[i] = 0.35f * alpha * end;
            ba[i] = 0.8f * alpha * end;
            ca[i] = alpha * end;
        }
        b.ribbon(pts, halo, GOLD_RGB, ha);
        b.ribbon(pts, body, GOLD_RGB, ba);
        b.ribbon(pts, core, PALE, ca);
    }

    /** Dos cintas finas que se enroscan en el pilar. */
    private static void helix(SoftFx.Brush b, Vec3 at, float height, float age, float alpha) {
        if (alpha <= 0.01f || height <= 0.5f) return;
        final int n = 40;
        for (int s = 0; s < 2; s++) {
            Vec3[] pts = new Vec3[n];
            float[] w = new float[n], a = new float[n];
            for (int i = 0; i < n; i++) {
                float u = i / (float) (n - 1);
                double ang = u * Math.PI * 5 - age * 5 + s * Math.PI;
                double r = 1.2 + 2.6 * u;
                pts[i] = at.add(Math.cos(ang) * r, height * u, Math.sin(ang) * r);
                w[i] = 0.16f;
                a[i] = alpha * Mth.sin(Mth.PI * (0.08f + 0.92f * u));
            }
            b.ribbon(pts, w, GOLD_RGB, a);
        }
    }

    /** Resplandor redondo de cara a la cámara. */
    static void glow(SoftFx.Brush b, Vec3 at, float radius, float[] c, float alpha) {
        if (alpha <= 0.01f) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3[] uv = SoftFx.basis(at.subtract(camera.getPosition()).normalize());
        final int n = 24;
        for (int i = 0; i < n; i++) {
            Vec3 p = rim(at, uv, radius, i, n), q = rim(at, uv, radius, i + 1, n);
            b.vertex(at.x, at.y, at.z, c, alpha);
            b.vertex(p.x, p.y, p.z, c, 0f);
            b.vertex(q.x, q.y, q.z, c, 0f);
            b.vertex(at.x, at.y, at.z, c, alpha);
        }
    }

    private static Vec3 rim(Vec3 at, Vec3[] uv, float r, int i, int n) {
        double a = i * Math.PI * 2 / n;
        return at.add(uv[0].scale(Math.cos(a) * r)).add(uv[1].scale(Math.sin(a) * r));
    }
}
