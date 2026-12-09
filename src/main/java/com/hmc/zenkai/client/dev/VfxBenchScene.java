package com.hmc.zenkai.client.dev;

import com.google.gson.JsonObject;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.KiChargeClientState;
import com.hmc.zenkai.client.aura.compose.AuraDummies;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.technique.KiChargeStatePacket;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * HERRAMIENTA DE DESARROLLO (P4.0 de {@code .claude/archivo/2026-12-07-plan-auditorias-mods.md}, 2026-11-27): escenario FIJO y repetible
 * para medir el coste de los VFX antes y después de cada cambio de la Fase 4. Lo lanza la operación {@code vfx_scene} del puente
 * ({@link DevBridge}); nunca corre en producción.
 *
 * <p>Escenario {@code p40}: el jugador en el punto de aparición del mundo (a ras de suelo), mirando al sur, mediodía fijo sin
 * ciclo de día ni de tiempo, 3ª persona de espaldas; delante, 6 muñecos de aura ({@link AuraDummies}) cargando ki, uno por familia;
 * detrás de ellos, 4 técnicas grandes CONGELADAS ({@link KiProjectileEntity#freeze}, mismo patrón que el antiguo
 * {@code /zenkai debug kivfx spawnall}) y una bola de carga de Supernova sobre el primer muñeco. Siempre el mismo encuadre: lo
 * único que varía entre dos tandas es la animación de las auras, que se promedia.
 *
 * <p>Usar SOLO sobre una copia extraplana del Overworld: cambia la hora y dos gamerules del mundo.
 */
public final class VfxBenchScene {
    private VfxBenchScene() {}

    /** Una forma por familia de aura (flame, electric_flame, divine_flame, divine_radiance, wild, dark_dense). */
    static final List<String> FORMS = List.of("ssj1", "ssj3", "ssj_god", "ssj_blue", "beast", "ultra_ego");
    /**
     * Escenario {@code p410} (P4.10): 6 muñecos CON contorno de silueta (p40 solo lleva dos: ssj3 y ssj_god), sin técnicas ni
     * carga, a la distancia que se pida (5, 20, 40). Mide el coste del contorno con N jugadores, que es lo que se optimiza.
     */
    static final List<String> OUTLINE_FORMS = List.of("ikari", "ssj_green", "human_legendary", "namek_legendary",
            "arcosian_legendary", "majin_legendary");
    static final KiTechniqueType[] TECHNIQUES = {
            KiTechniqueType.SPIRIT_BOMB, KiTechniqueType.DEATH_BALL, KiTechniqueType.FINAL_FLASH, KiTechniqueType.KAMEHAMEHA};
    static final KiTechniqueType CHARGE = KiTechniqueType.SUPERNOVA;
    static final int SIZE = 5;
    static final double TECH_DIST = 18.0, TECH_HEIGHT = 3.0, TECH_GAP = 2.0;
    static final float YAW = 0f, PITCH = 4f;

    private static Integer savedFps;
    private static Boolean savedVsync;
    private static CameraType savedCamera;

    /** Paso 1 (servidor): hora, tiempo, gamerules y teletransporte al punto fijo. @return el punto de los pies. */
    static CompletableFuture<Vec3> prepareServer(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return CompletableFuture.failedFuture(new IllegalStateException("sin mundo de un jugador"));
        UUID id = mc.player.getUUID();
        CompletableFuture<Vec3> f = new CompletableFuture<>();
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) { f.completeExceptionally(new IllegalStateException("jugador no está en el servidor")); return; }
            ServerLevel sl = sp.serverLevel();
            discardTechniques(sl, sp.position());
            sl.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            sl.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            // Nada que se mueva por su cuenta delante de la cámara (primera tanda: una oveja entró en el encuadre).
            sl.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            BlockPos sp0 = sl.getSharedSpawnPos();
            for (net.minecraft.world.entity.Entity e : sl.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                    new AABB(sp0).inflate(64.0))) {
                e.discard();
            }
            sl.setDayTime(6000L);
            sl.setWeatherParameters(6000, 0, false, false);
            BlockPos spawn = sl.getSharedSpawnPos();
            int y = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, spawn.getX(), spawn.getZ());
            Vec3 feet = new Vec3(spawn.getX() + 0.5, y, spawn.getZ() + 0.5);
            sp.getAbilities().flying = false;
            sp.teleportTo(sl, feet.x, feet.y, feet.z, YAW, PITCH);
            f.complete(feet);
        });
        return f;
    }

    /** Paso 2 (cliente + servidor): cámara, límites de FPS, muñecos, técnicas congeladas y la bola de carga. */
    /** ki-power del tirador de las técnicas de prueba (0 = sin escala por PL, ×1,0). 1000 ≈ ×1,5 y 30000 = ×2,0 (KiCombatServer.powerVisualScale). Lo fija el puente con {@code "power"}. */
    static double kiPower = 0.0;

    static CompletableFuture<JsonObject> populate(Minecraft mc, Vec3 feet) {
        return populate(mc, feet, false, 7.0);
    }

    /** @param outlines escenario {@code p410}: muñecos con contorno a {@code dist} bloques, sin técnicas ni carga. */
    static CompletableFuture<JsonObject> populate(Minecraft mc, Vec3 feet, boolean outlines, double dist) {
        if (mc.player == null) return CompletableFuture.failedFuture(new IllegalStateException("sin jugador"));
        // Sin VSync ni tope de FPS: el tiempo de frame tiene que reflejar el trabajo, no la espera del monitor.
        if (savedFps == null) savedFps = mc.options.framerateLimit().get();
        if (savedVsync == null) savedVsync = mc.options.enableVsync().get();
        if (savedCamera == null) savedCamera = mc.options.getCameraType();
        mc.options.framerateLimit().set(260);
        mc.options.enableVsync().set(false);
        mc.getWindow().updateVsync(false);
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.hideGui = true;
        mc.player.setPos(feet);
        DevBridge.setRotation(mc, YAW, PITCH);

        List<String> unknown = new ArrayList<>();
        int dummies = outlines ? AuraDummies.spawn(OUTLINE_FORMS, unknown, dist) : AuraDummies.spawn(FORMS, unknown);
        if (outlines) {
            JsonObject r = new JsonObject();
            r.addProperty("dummies", dummies);
            r.addProperty("unknown_forms", String.join(",", unknown));
            r.addProperty("dist", dist);
            return CompletableFuture.completedFuture(r);
        }
        List<RemotePlayer> players = AuraDummies.players();
        if (!players.isEmpty()) {
            RemotePlayer first = players.get(0);
            KiChargeClientState.forget(first.getId());
            KiChargeClientState.accept(new KiChargeStatePacket(first.getId(), true, CHARGE.defaultRgb(), SIZE,
                    CHARGE.ordinal(), 1, -1, kiPower > 0 ? com.hmc.zenkai.feature.technique.KiCombatServer.powerVisualPct(kiPower) : 100));
        }

        MinecraftServer server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) { f.completeExceptionally(new IllegalStateException("jugador no está en el servidor")); return; }
            ServerLevel sl = sp.serverLevel();
            Vec3 fwd = Vec3.directionFromRotation(0f, YAW).normalize();
            Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 center = feet.add(fwd.scale(TECH_DIST)).add(0, TECH_HEIGHT, 0);
            double total = 0;
            for (KiTechniqueType t : TECHNIQUES) total += Math.max(0.5, t.visualDiameter(SIZE)) + TECH_GAP;
            double x = -total / 2.0;
            int spawned = 0;
            for (KiTechniqueType t : TECHNIQUES) {
                double half = Math.max(0.5, t.visualDiameter(SIZE)) / 2.0 + TECH_GAP / 2.0;
                x += half;
                Vec3 pos = center.add(right.scale(x));
                KiProjectileEntity proj = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), sl);
                proj.configure(sp, t, t.defaultRgb(), SIZE, 0.0, Integer.MAX_VALUE, TechniqueEffect.NONE);
                if (kiPower > 0) proj.setPowerScale(kiPower);
                proj.setPos(pos.x, pos.y, pos.z);
                // De lado a la cámara (hacia la derecha): los haces congelados enseñan su largo, no solo la cabeza.
                proj.freeze(right);
                if (sl.addFreshEntity(proj)) spawned++;
                x += half;
            }
            JsonObject r = new JsonObject();
            r.addProperty("dummies", dummies);
            r.addProperty("unknown_forms", String.join(",", unknown));
            r.addProperty("techniques", spawned);
            r.addProperty("charge", CHARGE.id());
            r.addProperty("feet", String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", feet.x, feet.y, feet.z));
            f.complete(r);
        });
        return f;
    }

    /** Escenario del humo (P4.9): opciones de cliente como {@link #populate}, sin muñecos ni técnicas, y las nubes de prueba. */
    static void populateSmoke(Minecraft mc, Vec3 feet, int count, boolean legacy) {
        if (mc.player == null) return;
        if (savedFps == null) savedFps = mc.options.framerateLimit().get();
        if (savedVsync == null) savedVsync = mc.options.enableVsync().get();
        if (savedCamera == null) savedCamera = mc.options.getCameraType();
        mc.options.framerateLimit().set(260);
        mc.options.enableVsync().set(false);
        mc.getWindow().updateVsync(false);
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.hideGui = true;
        mc.player.setPos(feet);
        DevBridge.setRotation(mc, YAW, PITCH);
        Vec3 fwd = Vec3.directionFromRotation(0f, YAW).normalize();
        Vec3 at = feet.add(fwd.scale(8.0)).add(0, 1.6, 0);
        com.hmc.zenkai.client.fx.KiSmoke.hold(legacy ? 0 : count, legacy ? null : at);
        com.hmc.zenkai.client.fx.KiSmoke.holdLegacy(legacy ? count : 0, legacy ? at : null);
    }

    /** ¿La bola de carga del primer muñeco ya está a tope? Hasta entonces crece y el escenario no es estacionario. */
    static boolean chargeReady(Minecraft mc) {
        List<RemotePlayer> players = AuraDummies.players();
        if (players.isEmpty() || mc.level == null) return true;
        KiChargeClientState.Charge c = KiChargeClientState.of(players.get(0));
        return c == null || KiChargeClientState.progress(c, mc.level.getGameTime()) >= 1f;
    }

    /** Quita muñecos, carga y técnicas congeladas, y devuelve VSync, tope de FPS y cámara. */
    static void clear(Minecraft mc) {
        for (RemotePlayer p : AuraDummies.players()) KiChargeClientState.forget(p.getId());
        AuraDummies.clear();
        com.hmc.zenkai.client.fx.KiSmoke.clear();
        com.hmc.zenkai.client.fx.PixelPrims.benchHold(0, null);
        BaseMachinesBench.clear(mc);
        restoreOptions(mc);
        MinecraftServer server = mc.getSingleplayerServer();
        if (server != null && mc.player != null) {
            UUID id = mc.player.getUUID();
            server.execute(() -> {
                ServerPlayer sp = server.getPlayerList().getPlayer(id);
                if (sp != null) discardTechniques(sp.serverLevel(), sp.position());
            });
        }
    }

    static void restoreOptions(Minecraft mc) {
        if (savedFps != null) mc.options.framerateLimit().set(savedFps);
        if (savedVsync != null) {
            mc.options.enableVsync().set(savedVsync);
            mc.getWindow().updateVsync(savedVsync);
        }
        if (savedCamera != null) mc.options.setCameraType(savedCamera);
        savedFps = null;
        savedVsync = null;
        savedCamera = null;
    }

    /**
     * Fila de técnicas CONGELADAS para capturas de dirección de arte (P4.11, maqueta del cuerpo del ki): delante del jugador, a
     * {@code dist} bloques y {@code height} sobre sus pies, de lado a la cámara (enseñan su largo). Retira antes las congeladas
     * que hubiera. Sin muñecos ni cambios de hora: lo demás se pone con {@code exec}. Con {@code fly} no se congelan: salen
     * DISPARADAS hacia la derecha desde la izquierda del encuadre (sin daño), así el haz real crece desde su origen como en juego;
     * {@link #freezeAll} las para luego con el largo recorrido.
     */
    static CompletableFuture<JsonObject> lineup(Minecraft mc, List<KiTechniqueType> types, int size, double dist, double height,
                                                boolean fly, float turn) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return CompletableFuture.failedFuture(new IllegalStateException("sin mundo de un jugador"));
        UUID id = mc.player.getUUID();
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) { f.completeExceptionally(new IllegalStateException("jugador no está en el servidor")); return; }
            ServerLevel sl = sp.serverLevel();
            discardTechniques(sl, sp.position());
            Vec3 fwd = Vec3.directionFromRotation(0f, sp.getYRot()).normalize();
            Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 center = sp.position().add(fwd.scale(dist)).add(0, height, 0);
            double total = 0;
            for (KiTechniqueType t : types) total += Math.max(0.5, t.visualDiameter(size)) + TECH_GAP;
            double x = -total / 2.0;
            int spawned = 0;
            for (KiTechniqueType t : types) {
                double half = Math.max(0.5, t.visualDiameter(size)) / 2.0 + TECH_GAP / 2.0;
                x += half;
                Vec3 pos = center.add(right.scale(fly ? x - dist * 0.9 : x));
                KiProjectileEntity proj = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), sl);
                proj.configure(sp, t, t.defaultRgb(), size, 0.0, Integer.MAX_VALUE, TechniqueEffect.NONE);
                if (kiPower > 0) proj.setPowerScale(kiPower);
                proj.setRgb2(t.defaultRgb2());
                proj.setPos(pos.x, pos.y, pos.z);
                if (fly) {
                    proj.setDeltaMovement(right.scale(t.speed()));
                    proj.setDevTurn(turn);
                    proj.addTag(KiProjectileEntity.DEBUG_TAG);
                } else {
                    proj.freeze(right);
                }
                if (sl.addFreshEntity(proj)) spawned++;
                x += half;
            }
            JsonObject r = new JsonObject();
            r.addProperty("techniques", spawned);
            f.complete(r);
        });
        return f;
    }

    /** Congela las técnicas de prueba DISPARADAS por {@link #lineup} con {@code fly}, en su sitio y con su dirección. */
    static CompletableFuture<JsonObject> freezeAll(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return CompletableFuture.failedFuture(new IllegalStateException("sin mundo de un jugador"));
        UUID id = mc.player.getUUID();
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) { f.completeExceptionally(new IllegalStateException("jugador no está en el servidor")); return; }
            int n = 0;
            for (KiProjectileEntity e : sp.serverLevel().getEntitiesOfClass(KiProjectileEntity.class,
                    new AABB(sp.position(), sp.position()).inflate(300.0),
                    e -> e.getTags().contains(KiProjectileEntity.DEBUG_TAG) && !e.isFrozen())) {
                e.freeze(e.getDeltaMovement());
                n++;
            }
            JsonObject r = new JsonObject();
            r.addProperty("frozen", n);
            f.complete(r);
        });
        return f;
    }

    private static void discardTechniques(ServerLevel sl, Vec3 around) {
        List<KiProjectileEntity> found = sl.getEntitiesOfClass(KiProjectileEntity.class, new AABB(around, around).inflate(300.0),
                e -> e.getTags().contains(KiProjectileEntity.DEBUG_TAG));
        for (KiProjectileEntity e : found) e.discard();
        if (!found.isEmpty()) Zenkai.LOGGER.info("[Zenkai] Banco de VFX: {} técnicas congeladas retiradas", found.size());
    }
}
