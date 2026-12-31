package com.hmc.zenkai.client.capsuleship;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.silhouette.SilhouetteFlameRenderer;
import com.hmc.zenkai.client.fx.CameraTremor;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import java.util.List;
import java.util.UUID;

/**
 * Lo que ve quien va en la nave comunitaria (ojo de buey en 1.ª persona, vista lejana en 3.ª, lista de tripulación), la
 * lectura al mirarla desde fuera y el temblor del viaje. Los pasajeros no se dibujan: van dentro.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class CapsuleShipClient {
    private CapsuleShipClient() {}

    private static final float DISTANCE = 22f;
    private static final float ZOOM_STEP = 0.07f;
    private static final double LOOK_REACH = 24;
    private static final double TREMOR_REACH = 48;
    private static final int HINT_TICKS = 120;
    /** Al cruzar de dimensión se va un momento sin nave: hasta aquí sigue contando como el mismo viaje. */
    private static final int CROSSING_TICKS = 240;

    private static final int DARK = 0xF0121E26, EDGE = 0xFF2F434E, GOLD = 0xFFFFC83C, WHITE = 0xFFEEF6F8,
            GRAY = 0xFF96A8B2, GREEN = 0xFF6EDC82;

    private static final ResourceLocation PORTHOLE = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
            "textures/gui/overlay/capsule_ship_porthole.png");
    private static final int PORTHOLE_W = 256, PORTHOLE_H = 104, WALL = 0xFF15171B;

    private static boolean travelling;
    private static CameraType previous;
    private static int idleTicks, aboardTicks;
    private static float zoom, zoomO;

    private static CapsuleShipEntity myShip() {
        var player = Minecraft.getInstance().player;
        return player != null && player.getVehicle() instanceof CapsuleShipEntity s ? s : null;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        CapsuleShipEntity ship = myShip();
        boolean flying = ship != null && (ship.isTravelling() || ship.landedTicks() >= 0);
        aboardTicks = ship != null ? aboardTicks + 1 : 0;
        // El aviso vanilla de «pulsa para desmontar» cae justo encima del nuestro, que ya lo dice.
        if (aboardTicks == 1) mc.gui.setOverlayMessage(Component.empty(), false);

        // El viaje se enseña desde fuera; F5 sigue siendo del jugador y si la cambia no se le toca más.
        if (flying && !travelling) {
            travelling = true;
            if (mc.options.getCameraType().isFirstPerson()) {
                previous = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
        }
        if (travelling) {
            if (previous != null && mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) previous = null;
            if (flying) idleTicks = 0;
            else if (!(mc.screen instanceof ReceivingLevelScreen)) idleTicks++;
            if (idleTicks >= (ship != null ? 10 : CROSSING_TICKS) || !mc.player.isAlive()) finish(mc);
        }
        zoomO = zoom;
        zoom = Mth.clamp(zoom + (ship != null || travelling ? ZOOM_STEP : -ZOOM_STEP), 0f, 1f);
        tremor(mc, ship);
    }

    /** Tiembla a bordo y cerca: crece en la cuenta atrás, fuerte al soltar y al acercarse al suelo, golpe al posarse. */
    private static void tremor(Minecraft mc, CapsuleShipEntity mine) {
        List<CapsuleShipEntity> near = mc.level.getEntitiesOfClass(CapsuleShipEntity.class,
                mc.player.getBoundingBox().inflate(TREMOR_REACH));
        for (CapsuleShipEntity ship : near) {
            float reach = ship == mine ? 1f : (float) Mth.clamp(1.0 - ship.distanceTo(mc.player) / TREMOR_REACH, 0, 1);
            int t = ship.phaseTicks();
            float degrees = switch (ship.phase()) {
                case COUNTDOWN -> Math.max(0, t - 44) / 56f * 0.5f;
                case ASCENT -> Mth.lerp(Math.min(1f, t / 60f), 1.0f, 0.3f);
                case ARRIVING -> 0.12f;
                case DESCENT -> 0.45f;
                case IDLE -> {
                    int landed = ship.landedTicks();
                    yield landed >= 0 && landed < 8 ? 1.0f - landed * 0.1f : 0f;
                }
            };
            if (degrees * reach > 0.02f) CameraTremor.shake(degrees * reach, 0);
        }
    }

    private static void finish(Minecraft mc) {
        if (previous != null) mc.options.setCameraType(previous);
        previous = null;
        travelling = false;
        idleTicks = 0;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        if (travelling) finish(Minecraft.getInstance());
        zoom = zoomO = 0f;
        aboardTicks = 0;
    }

    @SubscribeEvent
    public static void onDistance(CalculateDetachedCameraDistanceEvent e) {
        if (zoom <= 0f && zoomO <= 0f) return;
        float t = Mth.lerp(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false), zoomO, zoom);
        e.setDistance(Mth.lerp(t * t * (3f - 2f * t), e.getDistance(), Math.max(DISTANCE, e.getDistance())));
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre e) {
        // Solo en el mundo: el retrato del HUD y el del inventario también pasan por aquí.
        if (!SilhouetteFlameRenderer.drawingWorldEntities() && !IrisCompat.renderingShadowPass()) return;
        if (CapsuleShipEntity.aboard(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent e) {
        if (myShip() != null) e.setCanceled(true);
    }

    // ── HUD ──────────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent e) {
        e.registerBelowAll(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "capsule_ship_porthole"),
                CapsuleShipClient::porthole);
        e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "capsule_ship_crew"),
                CapsuleShipClient::hud);
    }

    /** La pared interior tapa la pantalla salvo el ojo de buey: la textura llena el alto y sobra por los lados. */
    private static void porthole(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (myShip() == null || !mc.options.getCameraType().isFirstPerson()) return;
        int w = g.guiWidth(), h = g.guiHeight();
        int tw = Mth.ceil(h * PORTHOLE_W / (float) PORTHOLE_H), x = (w - tw) / 2;
        RenderSystem.enableBlend();
        g.blit(PORTHOLE, x, 0, tw, h, 0, 0, PORTHOLE_W, PORTHOLE_H, PORTHOLE_W, PORTHOLE_H);
        if (x > 0) {                                      // pantallas más anchas que 2,46:1
            g.fill(0, 0, x, h, WALL);
            g.fill(x + tw, 0, w, h, WALL);
        }
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.player == null) return;
        CapsuleShipEntity ship = myShip();
        if (ship == null) {
            lookAt(g, mc);
            return;
        }
        if (!ship.isFlying()) {
            crewList(g, mc, ship, g.guiWidth() - 156, 40, 150);
        }
        if (aboardTicks < HINT_TICKS && !ship.isTravelling()) {
            boolean captain = mc.player.getUUID().equals(ship.captain());
            Component hint = Component.translatable(captain ? "hud.zenkai.capsule_ship.hint_captain"
                    : "hud.zenkai.capsule_ship.hint", mc.options.keyShift.getTranslatedKeyMessage(),
                    mc.options.keyTogglePerspective.getTranslatedKeyMessage());
            int width = mc.font.width(hint);
            int x = (g.guiWidth() - width) / 2, y = g.guiHeight() - 62;
            panel(g, x - 6, y - 5, width + 12, 18);
            g.drawString(mc.font, hint, x, y, WHITE);
        }
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, DARK);
    }

    /** Alto de fila que hace caber a la tripulación entera. */
    static int rowHeight(int screenHeight, int count) {
        return Mth.clamp((screenHeight - 90) / Math.max(1, count), 10, 15);
    }

    static void head(GuiGraphics g, Player player, int x, int y, int size) {
        if (player instanceof AbstractClientPlayer c) PlayerFaceRenderer.draw(g, c.getSkin(), x, y, size);
    }

    static void crewList(GuiGraphics g, Minecraft mc, CapsuleShipEntity ship, int x, int y, int w) {
        List<Player> crew = ship.crew();
        int row = rowHeight(g.guiHeight(), crew.size());
        panel(g, x, y, w, 24 + row * crew.size() + 2);
        g.drawString(mc.font, Component.translatable("hud.zenkai.capsule_ship.aboard"), x + 7, y + 6, GRAY);
        String count = ZenkaiNumbers.screen((long) crew.size()) + "/" + ZenkaiNumbers.screen((long) CapsuleShipEntity.CAPACITY);
        g.drawString(mc.font, count, x + w - 7 - mc.font.width(count), y + 6, WHITE);
        g.fill(x + 6, y + 18, x + w - 6, y + 19, EDGE);
        UUID captain = ship.captain();
        for (int i = 0; i < crew.size(); i++) {
            Player p = crew.get(i);
            int ry = y + 23 + i * row;
            boolean isCaptain = p.getUUID().equals(captain);
            Component state = Component.translatable("hud.zenkai.capsule_ship."
                    + (isCaptain ? "captain" : ship.isReady(p.getUUID()) ? "ready" : "waiting"));
            int color = isCaptain ? GOLD : ship.isReady(p.getUUID()) ? GREEN : GRAY;
            head(g, p, x + 7, ry, 8);
            int stateX = x + w - 7 - mc.font.width(state);
            String name = mc.font.plainSubstrByWidth(p.getGameProfile().getName(), stateX - x - 24);
            g.drawString(mc.font, name, x + 19, ry, isCaptain ? GOLD : WHITE);
            g.drawString(mc.font, state, stateX, ry, color);
        }
    }

    private static boolean hit(CapsuleShipEntity ship, Vec3 from, Vec3 to) {
        if (ship.getBoundingBox().clip(from, to).isPresent()) return true;
        for (var part : ship.getParts()) {
            if (part.isPickable() && part.getBoundingBox().clip(from, to).isPresent()) return true;
        }
        return false;
    }

    /** Al apuntar a la nave desde fuera: quién manda, cuántos van y si se puede subir. */
    private static void lookAt(GuiGraphics g, Minecraft mc) {
        Vec3 from = mc.player.getEyePosition();
        Vec3 to = from.add(mc.player.getViewVector(1f).scale(LOOK_REACH));
        if (mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            to = mc.hitResult.getLocation();
        }
        CapsuleShipEntity seen = null;
        for (CapsuleShipEntity ship : mc.level.getEntitiesOfClass(CapsuleShipEntity.class,
                new AABB(from, to).inflate(6))) {
            if (hit(ship, from, to)) seen = ship;
        }
        if (seen == null) return;

        List<Player> crew = seen.crew();
        Component title = Component.translatable("entity.zenkai.capsule_ship");
        int x = g.guiWidth() / 2 + 40, y = g.guiHeight() / 2 - 36;
        int heads = Math.min(crew.size(), 8);
        boolean closed = seen.access() == CapsuleShipEntity.Access.NOBODY && !seen.isOwner(mc.player.getUUID());
        Component board = closed ? Component.translatable("message.zenkai.capsule_ship.closed")
                : Component.translatable("hud.zenkai.capsule_ship.board", mc.options.keyUse.getTranslatedKeyMessage());
        int w = Math.max(130, Math.max(mc.font.width(title), mc.font.width(board)) + 14);
        int h = (crew.isEmpty() ? 44 : 60) + (seen.isTravelling() ? 0 : 12);
        panel(g, x, y, w, h);
        g.drawString(mc.font, title, x + 7, y + 6, GOLD);
        UUID captain = seen.captain();
        Component who = crew.stream().filter(p -> p.getUUID().equals(captain)).findFirst()
                .map(p -> (Component) Component.translatable("hud.zenkai.capsule_ship.captain_name", p.getGameProfile().getName()))
                .orElse(Component.translatable("hud.zenkai.capsule_ship.empty"));
        g.drawString(mc.font, who, x + 7, y + 18, WHITE);
        g.drawString(mc.font, Component.translatable("hud.zenkai.capsule_ship.count",
                ZenkaiNumbers.screen((long) crew.size()), ZenkaiNumbers.screen((long) CapsuleShipEntity.CAPACITY)),
                x + 7, y + 30, WHITE);
        for (int i = 0; i < heads; i++) head(g, crew.get(i), x + 7 + i * 15, y + 42, 12);
        if (!seen.isTravelling()) {
            g.drawString(mc.font, board, x + 7, y + h - 11, GRAY);
        }
    }
}
