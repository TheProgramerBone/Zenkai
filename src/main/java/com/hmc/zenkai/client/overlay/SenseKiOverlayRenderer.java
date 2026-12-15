package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.event.ClientZenkaiHooks;
import com.hmc.zenkai.feature.sense.SenseKiDataPacket;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.List;

/**
 * Sentir Ki «Resonancia»: cada presencia es una LLAMA de ki sobre su cabeza (SenseKiFlames). Tamaño = fuerza relativa,
 * color = intención (hostil, neutral, aliado). Dirección de arte en .claude/docs/combate/ki-sense-resonancia.md.
 *
 * POR QUÉ EN PANTALLA: la versión en el mundo (quads en AFTER_PARTICLES) salió emborronada en juego. Con el HUD cada
 * píxel cae sobre píxeles enteros y se ve nítido. El punto de anclaje se proyecta con las matrices REALES del último
 * frame del mundo (FOV dinámico incluido), guardadas en AFTER_PARTICLES.
 *
 * Sobre el objetivo fijado salen además los iconos de estado (nivel 4+) y, aparte, su panel (TargetReadingOverlay).
 * Concentrándose, el mundo se apaga bajo el HUD.
 *
 * PRESUPUESTO: SenseKiClientState.select reparte calidad por prioridad; este render solo recorre esa lista.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SenseKiOverlayRenderer {
    private SenseKiOverlayRenderer() {}

    private static final int STATUS_ICON = ClientZenkaiHooks.ICON_DRAW;
    private static final int ICON_GAP = 1;
    /** Altura (bloques) sobre la cabeza a la que se apoya la llama; más si lleva nombre. */
    private static final double HEAD_LIFT = 0.15, NAMED_LIFT = 0.6;

    // ── Paleta oficial ───────────────────────────────────────────────────────
    public static final int C_INK = 0x151D27;
    public static final int C_CYAN = 0x63C8D6;
    public static final int C_GOLD = 0xD8A64D;
    public static final int C_CORAL = 0xE78C68;
    public static final int C_CORE = 0xE9F5F2;
    /** Reservas con el color de la HUD propia: ki cian, stamina verde y vida roja. */
    public static final int C_KI = 0x3CC6E8;
    public static final int C_STAMINA = 0x3CB371;
    public static final int C_LOW_HEALTH = 0xE14B3C;

    /** Ticks por "paso" del parpadeo irregular (ki contenido, firma ilegible, oculto). */
    private static final float FLICKER_STEP = 3f;
    /** Cuánto se apaga el mundo al concentrarse. */
    private static final float FOCUS_DIM = 0.52f;
    private static final int FOCUS_DIM_COLOR = 0x10141C;

    /** Margen fuera de pantalla hasta el que aún se dibuja (entra poco a poco por el borde). */
    private static final int OFFSCREEN_MARGIN = 24;

    // ── Matrices del último frame del mundo ──────────────────────────────────

    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJ = new Matrix4f();
    private static Vec3 camPos = Vec3.ZERO;
    private static float partial = 0f;
    private static boolean haveMatrices = false;

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        VIEW.set(e.getModelViewMatrix());
        PROJ.set(e.getProjectionMatrix());
        camPos = e.getCamera().getPosition();
        partial = e.getPartialTick().getGameTimeDeltaPartialTick(true);
        haveMatrices = true;
    }

    private static final Vector4f TMP = new Vector4f();

    /**
     * Proyección para otros indicadores de HUD (el anillo del lock-on): {x, y, píxeles de GUI por
     * bloque a esa distancia}, o null si el punto queda detrás de la cámara o aún no hay matrices.
     * Sin recorte por pantalla: quien llama decide qué hacer con lo que cae fuera.
     */
    public static float[] projectWorld(Vec3 world, int guiW, int guiH) {
        if (!haveMatrices) return null;
        TMP.set((float) (world.x - camPos.x), (float) (world.y - camPos.y), (float) (world.z - camPos.z), 1f);
        VIEW.transform(TMP);
        PROJ.transform(TMP);
        if (TMP.w <= 0.05f) return null;
        float ndcX = TMP.x / TMP.w, ndcY = TMP.y / TMP.w;
        float pxPerBlock = PROJ.m11() * 0.5f * guiH / TMP.w;
        return new float[]{(ndcX * 0.5f + 0.5f) * guiW, (1f - (ndcY * 0.5f + 0.5f)) * guiH, pxPerBlock};
    }
    /** Resultado de {@link #project}: x, y en píxeles de GUI. */
    private static float projX, projY;

    /** El mundo se apaga DEBAJO del HUD: las barras propias y las llamas quedan encendidas. */
    @SubscribeEvent
    public static void onRenderGuiPre(RenderGuiEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        float focus = SenseKiClientState.focusAmount();
        if (focus <= 0f || mc.level == null) return;
        GuiGraphics g = e.getGuiGraphics();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (focus * FOCUS_DIM * 255f) << 24 | FOCUS_DIM_COLOR);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!haveMatrices || mc.level == null || mc.player == null || mc.options.hideGui || mc.screen != null) return;
        int level = SenseKiClientState.level();
        if (!SenseKiClientState.isOn() || SkillEffects.senseLevel(mc.player) <= 0 || level <= 0) return;

        GuiGraphics g = e.getGuiGraphics();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        long now = System.nanoTime();
        float time = mc.level.getGameTime() + partial;
        float fade = SenseKiClientState.fadeIn() * ClientConfig.senseOpacity();
        for (SenseKiClientState.Cluster c : SenseKiClientState.clusters()) {
            if (!project(new Vec3(c.x(), c.y(), c.z()), g.guiWidth(), g.guiHeight())) continue;
            SenseKiFlames.draw(g, Math.round(projX), Math.round(projY), c.maxStrength(), SenseKiFlames.NEUTRAL, time,
                    c.count() * 7919, 1f, fade * 0.7f, true);
        }
        // De menor a mayor prioridad: lo importante queda encima.
        List<SenseKiPresence> sel = SenseKiClientState.selected();
        for (int i = sel.size() - 1; i >= 0; i--) {
            drawPresence(g, mc, sel.get(i), level, time, now, fade);
        }
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    // ── Presencia ────────────────────────────────────────────────────────────

    private static void drawPresence(GuiGraphics g, Minecraft mc, SenseKiPresence p, int level,
                                     float time, long now, float fade) {
        SenseKiDataPacket.Entry e = p.entry;
        boolean named = false;
        double height = e.height();
        if (mc.level.getEntity(p.id) instanceof LivingEntity le && le.isAlive()) {
            named = le.hasCustomName() || le instanceof Player;
            height = le.getBbHeight();
        }
        // El ancla es el pecho (0,55 de la altura): de ahí a la coronilla queda el resto.
        Vec3 headAt = p.anchor(mc, partial, now).add(0, height * 0.45 + (named ? NAMED_LIFT : HEAD_LIFT), 0);
        // Sin límite vertical: muy de cerca la coronilla se sale por arriba y la llama se queda en el borde.
        if (!project(headAt, g.guiWidth(), g.guiHeight(), false)) return;

        float alpha = fade * p.lifeAlpha(now);
        if (alpha <= 0.01f) return;
        boolean states = level >= 4;
        boolean threat = states && e.has(SenseKiDataPacket.FLAG_TARGETING_YOU);
        boolean busy = states && (e.has(SenseKiDataPacket.FLAG_CHARGING) || e.has(SenseKiDataPacket.FLAG_KAIOKEN)
                || e.has(SenseKiDataPacket.FLAG_PREPARING) || e.has(SenseKiDataPacket.FLAG_TRANSFORMING));
        if (states && e.has(SenseKiDataPacket.FLAG_SUPPRESSING)) alpha *= flicker(time, p.id);
        if (e.has(SenseKiDataPacket.FLAG_DIVINE_UNKNOWN)) alpha *= 0.55f + 0.45f * flicker(time, p.id);
        if (p.hidden) alpha *= 0.4f + 0.2f * flicker(time, p.id);

        int strength = Mth.clamp(e.strength(), 0, SenseKiDataPacket.STRENGTH_UNFATHOMABLE);
        int flame = SenseKiFlames.height(strength);
        int cx = Math.round(projX);
        int bottom = Math.min(g.guiHeight(),
                Math.max(flame + 2, Math.round(projY) - MajinMarksOverlay.heightOver(p.id)));
        SenseKiFlames.draw(g, cx, bottom, strength, SenseKiClientState.intentOf(e), time, p.id,
                busy ? 2.2f : threat ? 1.6f : 1f, alpha, p.hidden || p.tier == SenseKiPresence.Tier.SIMPLE);

        if (states && p.id == LockOnClientState.targetId()) {
            statusIcons(g, e.flags(), cx, bottom, flame, fade * p.lifeAlpha(now));
        }
    }

    /** Los iconos de estado, a los lados de la llama y alternando: izquierda, derecha, izquierda... */
    private static void statusIcons(GuiGraphics g, int flags, int cx, int bottom, int flame, float alpha) {
        int half = Math.round(flame * 0.36f) + 3;
        int top = Math.max(2, bottom - Math.max(STATUS_ICON, flame / 2 + STATUS_ICON / 2));
        g.setColor(1f, 1f, 1f, alpha);
        int n = 0;
        // Orden por urgencia: primero lo que pide reaccionar ya, que queda pegado a la llama.
        for (IconState state : ICONS) {
            if ((flags & state.flag) == 0) continue;
            int step = (n / 2) * (STATUS_ICON + ICON_GAP);
            int x = n % 2 == 0 ? cx - half - STATUS_ICON - step : cx + half + step;
            ClientZenkaiHooks.drawBadge(g, x, top, state.uv);
            n++;
        }
        g.setColor(1f, 1f, 1f, 1f);
    }

    private record IconState(int flag, ClientZenkaiHooks.IconUV uv) {}

    /** Estados con icono propio (te fija se cuenta con color y ritmo; «en combate» y la forma ya activa se ven solos). */
    private static final IconState[] ICONS = {
            new IconState(SenseKiDataPacket.FLAG_PREPARING, ClientZenkaiHooks.ICON_PREPARING),
            new IconState(SenseKiDataPacket.FLAG_STUNNED, ClientZenkaiHooks.ICON_STUNNED),
            new IconState(SenseKiDataPacket.FLAG_TRANSFORMING, ClientZenkaiHooks.ICON_TRANSFORMING),
            new IconState(SenseKiDataPacket.FLAG_KAIOKEN, ClientZenkaiHooks.ICON_KAIOKEN),
            new IconState(SenseKiDataPacket.FLAG_CHARGING, ClientZenkaiHooks.ICON_KI_CHARGE),
            new IconState(SenseKiDataPacket.FLAG_SUPPRESSING, ClientZenkaiHooks.ICON_SUPPRESSING),
    };

    /** Parpadeo irregular pero DETERMINISTA (tiempo de juego + id): nada aleatorio por frame. */
    private static float flicker(float time, int id) {
        int h = Mth.murmurHash3Mixer((int) (time / FLICKER_STEP) * 31 + id);
        return 0.35f + 0.65f * ((h & 0xFF) / 255f);
    }

    /**
     * Proyecta un punto del mundo a píxeles de GUI con las matrices del último frame del mundo.
     * @return false si queda detrás de la cámara o fuera de pantalla (más allá del margen).
     */
    private static boolean project(Vec3 world, int guiW, int guiH) {
        return project(world, guiW, guiH, true);
    }

    private static boolean project(Vec3 world, int guiW, int guiH, boolean clipVertical) {
        TMP.set((float) (world.x - camPos.x), (float) (world.y - camPos.y), (float) (world.z - camPos.z), 1f);
        VIEW.transform(TMP);
        PROJ.transform(TMP);
        if (TMP.w <= 0.05f) return false;
        float ndcX = TMP.x / TMP.w, ndcY = TMP.y / TMP.w;
        projX = (ndcX * 0.5f + 0.5f) * guiW;
        projY = (1f - (ndcY * 0.5f + 0.5f)) * guiH;
        if (projX <= -OFFSCREEN_MARGIN || projX >= guiW + OFFSCREEN_MARGIN) return false;
        float low = clipVertical ? guiH + OFFSCREEN_MARGIN : guiH * 1.25f;
        float high = clipVertical ? -OFFSCREEN_MARGIN : -guiH * 0.5f;
        return projY > high && projY < low;
    }
}
