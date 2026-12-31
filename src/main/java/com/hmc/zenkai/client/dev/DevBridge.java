package com.hmc.zenkai.client.dev;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hmc.zenkai.Zenkai;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.repository.PackRepository;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * HERRAMIENTA DE DESARROLLO (2026-11-26, P0.1 de Notas: archivo/2026-12-07-plan-auditorias-mods.md): puente por carpeta para
 * que un agente externo maneje un cliente ABIERTO sin reiniciarlo. Idea tomada del {@code PhotonMcpBridge} del mod de
 * Jujutsu Kaisen (auditoría en Notas: referencias/mods/jujutsukaisen-0.0.0/AUDITORIA-zenkai.md, §5); código propio.
 *
 * <p>A diferencia de los arneses {@code *Shots} (abren un mundo, sacan capturas y CIERRAN el juego), este se queda escuchando:
 * cada iteración visual de datapack, JSON de VFX, aura por comando o textura recargable deja de pagar un arranque completo.
 * Los cambios de Java siguen necesitando reiniciar (regla de no compilar con el juego abierto).
 *
 * <p>Activación: existe {@code <run>/zenkai_bridge.txt}. Su primera línea es OPCIONAL: si trae la carpeta de una COPIA de
 * mundo, la abre desde la pantalla de título; vacía, solo atiende peticiones (el mundo se abre a mano o con {@code open_world}).
 * Borrar el .txt apaga el puente en caliente (lo revisa cada 2 s) sin cerrar el juego. Nunca corre en producción.
 *
 * <p>Protocolo, carpeta {@code <run>/zenkai_bridge/}:
 * <ul>
 *   <li>{@code requests/<id>.json}: {@code {"id": "...", "ops": [ {...}, ... ]}}. Quien escribe debe crear primero un
 *       {@code .tmp} y renombrarlo (aquí solo se leen los {@code .json}, así nunca se lee un archivo a medias). Se atiende
 *       UNA petición cada vez, por orden de nombre, y se borra al tomarla (no puede ejecutarse dos veces).</li>
 *   <li>{@code responses/<id>.json}: {@code {"id", "ok", "results": [...]}}, escrita de forma atómica al terminar.</li>
 *   <li>{@code screenshots/<nombre>.png} y {@code status.json} (cada segundo: sesión, si hay mundo, posición…).</li>
 * </ul>
 * Las operaciones se ejecutan en orden; si una falla, las siguientes se marcan como saltadas (resultado predecible).
 * Operaciones: {@code status}, {@code exec} (comando de SERVIDOR con su salida capturada), {@code client_cmd} (comando
 * enviado como si lo tecleara el jugador: sirve para los comandos de cliente como {@code /zenkaiaura}), {@code reload}
 * ({@code data}, {@code assets} o {@code all}), {@code camera}, {@code wait}, {@code screenshot}, {@code window}, {@code close_screen},
 * {@code open_world} y {@code quit}. Detalle de campos en Guía: general/herramientas-de-desarrollo.md y cliente de
 * línea de comandos en {@code tools/dev_bridge.py}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class DevBridge {
    private DevBridge() {}

    private static final String TRIGGER = "zenkai_bridge.txt";
    private static final String ROOT = "zenkai_bridge";
    private static final int POLL_EVERY = 5;            // 4 lecturas de carpeta por segundo
    private static final int STATUS_EVERY = 20;
    private static final int TRIGGER_CHECK_EVERY = 40;
    private static final int DEFAULT_TIMEOUT = 600;     // 30 s por operación
    private static final long MAX_REQUEST_BYTES = 256 * 1024;
    private static final long STALE_MS = 120_000;
    /** Ticks entre ocultar la GUI y capturar: el búfer que se copia es el del ÚLTIMO fotograma, que aún podía llevarla. */
    private static final int SCREENSHOT_SETTLE = 4;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String SESSION = UUID.randomUUID().toString();

    private static Boolean enabled;
    private static String world = "";
    private static boolean opened;
    private static Boolean savedPauseOnLostFocus;
    private static long tick;
    private static Request current;
    private static boolean quitAfterResponse;
    private static final List<Watcher> WATCHERS = new ArrayList<>();

    // ------------------------------------------------------------------ ciclo

    private static boolean enabled(Minecraft mc) {
        if (enabled == null) {
            enabled = false;
            if (FMLEnvironment.production) return false;
            File trigger = new File(mc.gameDirectory, TRIGGER);
            if (trigger.isFile()) {
                try {
                    List<String> lines = Files.readAllLines(trigger.toPath());
                    world = lines.isEmpty() ? "" : lines.get(0).trim();
                } catch (IOException ignored) {}
                enabled = true;
                Zenkai.LOGGER.info("DevBridge activo (sesión {}), carpeta {}", SESSION, root(mc));
            }
        }
        return enabled;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled(mc)) return;
        tick++;

        if (tick % TRIGGER_CHECK_EVERY == 0 && !new File(mc.gameDirectory, TRIGGER).isFile()) {
            shutdown(mc, "se borró " + TRIGGER);
            return;
        }

        if (!opened && !world.isEmpty() && mc.level == null && mc.screen instanceof TitleScreen) {
            opened = true;
            mc.createWorldOpenFlows().openWorld(world, () -> {});
        }

        // Sin esto, perder el foco (el agente trabaja en otra ventana) abre el menú de pausa y el servidor
        // integrado deja de tickear: los comandos se quedarían esperando. Se restaura al apagar el puente.
        if (mc.level != null) {
            if (savedPauseOnLostFocus == null) savedPauseOnLostFocus = mc.options.pauseOnLostFocus;
            mc.options.pauseOnLostFocus = false;
        }

        recordSample(mc);
        tickWatchers();
        if (current != null) current.advance(mc);
        if (current == null && quitAfterResponse) {
            mc.stop();
            return;
        }
        if (current == null && tick % POLL_EVERY == 0) pickRequest(mc);
        if (tick % STATUS_EVERY == 0) writeStatus(mc);
    }

    private static void shutdown(Minecraft mc, String why) {
        enabled = false;
        WATCHERS.clear();
        current = null;
        for (var k : HELD.keySet()) k.setDown(false);
        HELD.clear();
        samples = null;
        com.hmc.zenkai.util.DevTelemetry.set("flight", false);
        com.hmc.zenkai.util.DevTelemetry.set("npc_air", false);
        // El contador de VFX solo vive con el puente: apagarlo lo desarma y suelta sus consultas de GL.
        com.hmc.zenkai.client.fx.GpuProfiler.disarm();
        VfxBenchScene.restoreOptions(mc);
        if (savedPauseOnLostFocus != null) mc.options.pauseOnLostFocus = savedPauseOnLostFocus;
        Zenkai.LOGGER.info("DevBridge apagado: {}", why);
    }

    // ------------------------------------------------------------------ carpetas

    private static Path root(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve(ROOT);
    }

    private static Path dir(Minecraft mc, String name) throws IOException {
        Path d = root(mc).resolve(name);
        Files.createDirectories(d);
        return d;
    }

    /** Escritura atómica: un lector externo nunca ve el archivo a medias. */
    private static void writeAtomic(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicNotSupported) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void pickRequest(Minecraft mc) {
        Path file;
        try (Stream<Path> files = Files.list(dir(mc, "requests"))) {
            file = files.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().findFirst().orElse(null);
        } catch (IOException ex) {
            return;
        }
        if (file == null) return;

        String fallbackId = file.getFileName().toString().replaceFirst("\\.json$", "");
        try {
            // Una petición vieja es de otra sesión (el juego estaba cerrado): ejecutarla ahora pillaría otro mundo o estado.
            if (System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() > STALE_MS) {
                deleteQuietly(file);
                respondError(mc, fallbackId, "petición caducada (más de 2 min en la carpeta)");
                return;
            }
        } catch (IOException ignored) {}
        String text;
        try {
            if (Files.size(file) > MAX_REQUEST_BYTES) throw new IOException("petición de más de 256 KB");
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            deleteQuietly(file);
            respondError(mc, fallbackId, "no se pudo leer la petición: " + ex.getMessage());
            return;
        }
        deleteQuietly(file);   // tomada: aunque falle después, no se repite

        try {
            JsonObject req = JsonParser.parseString(text).getAsJsonObject();
            String id = req.has("id") ? req.get("id").getAsString() : fallbackId;
            if (!id.matches("[A-Za-z0-9_.-]{1,80}")) id = fallbackId;
            JsonArray ops = req.has("ops") ? req.getAsJsonArray("ops") : new JsonArray();
            current = new Request(id, ops);
        } catch (RuntimeException ex) {
            respondError(mc, fallbackId, "JSON no válido: " + ex.getMessage());
        }
    }

    private static void deleteQuietly(Path p) {
        try { Files.deleteIfExists(p); } catch (IOException ignored) {}
    }

    private static void respondError(Minecraft mc, String id, String error) {
        JsonObject res = new JsonObject();
        res.addProperty("id", id);
        res.addProperty("session", SESSION);
        res.addProperty("ok", false);
        res.addProperty("error", error);
        res.add("results", new JsonArray());
        try { writeAtomic(dir(mc, "responses").resolve(id + ".json"), GSON.toJson(res)); } catch (IOException ignored) {}
    }

    private static void writeStatus(Minecraft mc) {
        try { writeAtomic(root(mc).resolve("status.json"), GSON.toJson(status(mc))); } catch (IOException ignored) {}
    }

    // ------------------------------------------------------------------ espera por ticks o por condición

    private record Watcher(BooleanSupplier ready, Runnable action, long deadline, Runnable onTimeout) {}

    static void later(int ticks, Runnable action) {
        long at = tick + Math.max(1, ticks);
        WATCHERS.add(new Watcher(() -> tick >= at, action, Long.MAX_VALUE, () -> {}));
    }

    private static void until(BooleanSupplier ready, int timeoutTicks, Runnable action, Runnable onTimeout) {
        WATCHERS.add(new Watcher(ready, action, tick + timeoutTicks, onTimeout));
    }

    private static void tickWatchers() {
        if (WATCHERS.isEmpty()) return;
        List<Watcher> due = new ArrayList<>();
        for (Iterator<Watcher> it = WATCHERS.iterator(); it.hasNext(); ) {
            Watcher w = it.next();
            if (w.ready.getAsBoolean()) { it.remove(); due.add(w); }
            else if (tick >= w.deadline) { it.remove(); w.onTimeout.run(); }
        }
        // Fuera del bucle: una acción puede registrar otro watcher sin romper el iterador.
        for (Watcher w : due) w.action.run();
    }

    // ------------------------------------------------------------------ petición en curso

    private static final class Request {
        final String id;
        final JsonArray ops;
        final JsonArray results = new JsonArray();
        int index;
        boolean failed;
        CompletableFuture<JsonObject> pending;
        long pendingDeadline;

        Request(String id, JsonArray ops) {
            this.id = id;
            this.ops = ops;
        }

        void advance(Minecraft mc) {
            while (true) {
                if (pending != null) {
                    if (!pending.isDone()) {
                        if (tick < pendingDeadline) return;
                        pending.cancel(false);
                        record(fail(opName(index), "tiempo agotado"));
                    } else {
                        JsonObject r;
                        try { r = pending.join(); }
                        catch (RuntimeException ex) { r = fail(opName(index), String.valueOf(ex.getCause() != null ? ex.getCause() : ex)); }
                        record(r);
                    }
                    pending = null;
                    index++;
                    continue;
                }
                if (index >= ops.size()) {
                    finish(mc);
                    return;
                }
                JsonObject op;
                try { op = ops.get(index).getAsJsonObject(); }
                catch (RuntimeException ex) { record(fail("?", "operación no es un objeto JSON")); index++; continue; }

                if (failed) {
                    JsonObject skip = new JsonObject();
                    skip.addProperty("op", opName(index));
                    skip.addProperty("ok", false);
                    skip.addProperty("skipped", true);
                    results.add(skip);
                    index++;
                    continue;
                }
                int timeout = op.has("timeout_ticks") ? op.get("timeout_ticks").getAsInt() : DEFAULT_TIMEOUT;
                try {
                    pending = start(mc, op);
                } catch (RuntimeException ex) {
                    pending = CompletableFuture.completedFuture(fail(opName(index), ex.toString()));
                }
                pendingDeadline = tick + timeout;
                // Si ya terminó (operación inmediata), el bucle la recoge en esta misma vuelta.
            }
        }

        private String opName(int i) {
            try { return ops.get(i).getAsJsonObject().get("op").getAsString(); }
            catch (RuntimeException ex) { return "?"; }
        }

        private void record(JsonObject r) {
            if (!r.has("ok") || !r.get("ok").getAsBoolean()) failed = true;
            results.add(r);
        }

        private void finish(Minecraft mc) {
            JsonObject res = new JsonObject();
            res.addProperty("id", id);
            res.addProperty("session", SESSION);
            res.addProperty("ok", !failed);
            res.add("results", results);
            try {
                writeAtomic(dir(mc, "responses").resolve(id + ".json"), GSON.toJson(res));
            } catch (IOException ex) {
                Zenkai.LOGGER.warn("DevBridge: no se pudo escribir la respuesta {}", id, ex);
            }
            current = null;
        }
    }

    // ------------------------------------------------------------------ operaciones

    private static JsonObject ok(String op) {
        JsonObject o = new JsonObject();
        o.addProperty("op", op);
        o.addProperty("ok", true);
        return o;
    }

    private static JsonObject fail(String op, String error) {
        JsonObject o = new JsonObject();
        o.addProperty("op", op);
        o.addProperty("ok", false);
        o.addProperty("error", error);
        return o;
    }

    private static String str(JsonObject op, String key, String def) {
        JsonElement e = op.get(key);
        return e == null || e.isJsonNull() ? def : e.getAsString();
    }

    private static CompletableFuture<JsonObject> start(Minecraft mc, JsonObject op) {
        String name = str(op, "op", "");
        return switch (name) {
            case "status" -> {
                JsonObject r = ok(name);
                r.add("status", status(mc));
                yield CompletableFuture.completedFuture(r);
            }
            case "wait" -> {
                CompletableFuture<JsonObject> f = new CompletableFuture<>();
                int ticks = op.has("ticks") ? op.get("ticks").getAsInt() : 20;
                later(ticks, () -> f.complete(ok(name)));
                yield f;
            }
            case "exec" -> exec(mc, name, str(op, "cmd", ""));
            case "client_cmd" -> clientCommand(mc, name, str(op, "cmd", ""));
            case "reload" -> reload(mc, name, str(op, "what", "data"));
            case "camera" -> camera(mc, name, op);
            case "screenshot" -> screenshot(mc, name, op);
            case "film" -> film(mc, name, op);
            case "window" -> window(mc, name, op);
            case "close_screen" -> {
                mc.setScreen(null);
                yield CompletableFuture.completedFuture(ok(name));
            }
            case "click" -> {
                // Clic de ratón en la pantalla abierta (2026-11-29): `x`/`y` en píxeles de GUI, relativos a la esquina del
                // panel si se da `panel` (ancho y alto del panel, centrado como TechPanelScreen) o a la ventana si no;
                // `button` 0 izquierdo (por defecto) o 1 derecho. Antes el puente no podía pulsar botones de pantalla.
                if (mc.screen == null) yield CompletableFuture.completedFuture(fail(name, "no hay pantalla abierta"));
                double x = op.get("x").getAsDouble(), y = op.get("y").getAsDouble();
                if (op.has("panel")) {
                    var pnl = op.getAsJsonArray("panel");
                    x += (mc.getWindow().getGuiScaledWidth() - pnl.get(0).getAsInt()) / 2;
                    y += (mc.getWindow().getGuiScaledHeight() - pnl.get(1).getAsInt()) / 2;
                }
                int button = op.has("button") ? op.get("button").getAsInt() : 0;
                var screen = mc.screen;                    // el propio clic puede cerrarla
                screen.mouseMoved(x, y);
                screen.mouseClicked(x, y, button);
                if (mc.screen == screen) screen.mouseReleased(x, y, button);
                yield CompletableFuture.completedFuture(ok(name));
            }
            case "mouse" -> {
                // {"op":"mouse","x":40,"y":-20}: deja el ratón a esa distancia del CENTRO de la ventana, en píxeles de GUI. Se
                // escriben los campos de MouseHandler porque las pantallas (la rueda) leen el ratón en cada fotograma.
                try {
                    var w = mc.getWindow();
                    double gx = w.getGuiScaledWidth() / 2.0 + op.get("x").getAsDouble();
                    double gy = w.getGuiScaledHeight() / 2.0 + op.get("y").getAsDouble();
                    var fx = net.minecraft.client.MouseHandler.class.getDeclaredField("xpos");
                    var fy = net.minecraft.client.MouseHandler.class.getDeclaredField("ypos");
                    fx.setAccessible(true);
                    fy.setAccessible(true);
                    fx.setDouble(mc.mouseHandler, gx * w.getScreenWidth() / w.getGuiScaledWidth());
                    fy.setDouble(mc.mouseHandler, gy * w.getScreenHeight() / w.getGuiScaledHeight());
                } catch (ReflectiveOperationException ex) {
                    yield CompletableFuture.completedFuture(fail(name, ex.toString()));
                }
                yield CompletableFuture.completedFuture(ok(name));
            }
            case "wheel_weapons" -> {
                // {"op":"wheel_weapons","ids":["ki_sword"]}: las mete en la rueda como el clic del árbol «Mis habilidades».
                MinecraftServer server = mc.getSingleplayerServer();
                if (server == null || mc.player == null) yield CompletableFuture.completedFuture(fail(name, "no hay mundo abierto"));
                UUID uuid = mc.player.getUUID();
                CompletableFuture<JsonObject> f = new CompletableFuture<>();
                JsonArray ids = op.getAsJsonArray("ids");
                server.execute(() -> {
                    ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
                    JsonObject r = ok(name);
                    JsonArray done = new JsonArray();
                    for (JsonElement e : ids) {
                        if (sp != null && com.hmc.zenkai.feature.skills.SkillToggles.flipWheel(sp, e.getAsString())) done.add(e.getAsString());
                    }
                    r.add("flipped", done);
                    f.complete(r);
                });
                yield f;
            }
            case "open_world" -> openWorld(mc, name, str(op, "world", ""));
            case "input" -> input(mc, name, op);
            case "telemetry" -> {
                JsonObject r = ok(name);
                for (String ch : new String[]{"flight", "npc_air"}) {
                    if (op.has(ch)) com.hmc.zenkai.util.DevTelemetry.set(ch, op.get(ch).getAsBoolean());
                }
                r.addProperty("flight", com.hmc.zenkai.util.DevTelemetry.flight);
                r.addProperty("npc_air", com.hmc.zenkai.util.DevTelemetry.npcAir);
                yield CompletableFuture.completedFuture(r);
            }
            case "fx" -> {
                // {"op":"fx","quality":"medium","bloom_style":"wide","chromatic":3.0}: opciones de efectos en caliente y un
                // efecto de pantalla de prueba (segundos) para fotografiarlo sin tener que provocarlo jugando.
                JsonObject r = ok(name);
                if (op.has("quality")) com.hmc.zenkai.config.ClientConfig.setFxQuality(
                        com.hmc.zenkai.client.fx.EffectsQuality.valueOf(str(op, "quality", "full").toUpperCase(Locale.ROOT)));
                if (op.has("bloom_style")) com.hmc.zenkai.config.ClientConfig.setFxBloomStyle(
                        com.hmc.zenkai.client.fx.BloomStyle.valueOf(str(op, "bloom_style", "classic").toUpperCase(Locale.ROOT)));
                if (op.has("chromatic")) com.hmc.zenkai.client.fx.PostFx.chromatic(1f, op.get("chromatic").getAsDouble());
                // P4.6/P4.7 (2026-11-27): {"flashes":"soft"}, {"shockwave":6} (onda a 6 bloques delante de la cámara, radio 4),
                // {"impact_frame":"black_flash","hold":1.0} (fotograma sostenido 1 s para poder fotografiarlo) y
                // {"black_flash":3} (Black Flash completo a 3 bloques delante).
                if (op.has("flashes")) com.hmc.zenkai.config.ClientConfig.setFxImpactFlashes(
                        com.hmc.zenkai.client.fx.ImpactFlashes.valueOf(str(op, "flashes", "intense").toUpperCase(Locale.ROOT)));
                net.minecraft.world.phys.Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
                net.minecraft.world.phys.Vec3 look = new net.minecraft.world.phys.Vec3(mc.gameRenderer.getMainCamera().getLookVector());
                if (op.has("shockwave")) com.hmc.zenkai.client.fx.PostFx.shockwave(
                        camPos.add(look.scale(op.get("shockwave").getAsDouble())), 4f);
                if (op.has("impact_frame")) {
                    int style = "black_flash".equalsIgnoreCase(str(op, "impact_frame", "normal"))
                            ? com.hmc.zenkai.client.fx.PostFx.STYLE_BLACK_FLASH : com.hmc.zenkai.client.fx.PostFx.STYLE_NORMAL;
                    com.hmc.zenkai.client.fx.PostFx.debugImpactFrame(style, op.has("hold") ? op.get("hold").getAsDouble() : 0.1);
                }
                if (op.has("black_flash")) {
                    net.minecraft.world.phys.Vec3 at = camPos.add(look.scale(op.get("black_flash").getAsDouble()));
                    com.hmc.zenkai.client.fx.ImpactFxClient.handle(new com.hmc.zenkai.feature.combat.ImpactFxPacket(at.x, at.y, at.z,
                            2f, (byte) 0,
                            com.hmc.zenkai.feature.combat.ImpactFxPacket.STYLE_BLACK_FLASH, (float) look.x, (float) look.y, (float) look.z, 2f, 1f));
                }
                r.addProperty("flashes", com.hmc.zenkai.config.ClientConfig.fxImpactFlashes().name());
                r.addProperty("quality", com.hmc.zenkai.config.ClientConfig.fxQuality().name());
                r.addProperty("bloom_style", com.hmc.zenkai.config.ClientConfig.fxBloomStyle().name());
                yield CompletableFuture.completedFuture(r);
            }
            case "notice" -> {
                // {"op":"notice","text":"...","key":"..."}: aviso de error de prueba (ZenkaiNotice, P6.1); con "key" igual cuenta ×N.
                com.hmc.zenkai.client.overlay.ZenkaiNotice.show(str(op, "key", str(op, "text", "")),
                        net.minecraft.network.chat.Component.literal(str(op, "text", "")));
                yield CompletableFuture.completedFuture(ok(name));
            }
            case "open_tab" -> {
                // {"op":"open_tab","tab":"stats"}: abre una pestaña del menú de Zenkai (para ver avisos sobre una pantalla).
                mc.setScreen(com.hmc.zenkai.client.gui.screens.ZenkaiMenuScreen.createScreen(
                        com.hmc.zenkai.client.gui.screens.ZenkaiTab.valueOf(str(op, "tab", "stats").toUpperCase(Locale.ROOT))));
                yield CompletableFuture.completedFuture(ok(name));
            }
            case "vfx_scene" -> vfxScene(mc, name, op);
            case "ki_lineup" -> kiLineup(mc, name, op);
            case "ki_freeze" -> wrap(name, VfxBenchScene.freezeAll(mc));
            case "ki_charge" -> kiCharge(mc, name, op);
            case "capsule" -> capsuleOp(mc, name, op);
            case "self_form" -> selfForm(mc, name, str(op, "form", ""));
            case "combat_bind" -> combatBind(mc, name, str(op, "tech", "heavy_blow"), op.has("slot") ? op.get("slot").getAsInt() : 0);
            case "gpu_profile" -> gpuProfile(mc, name, op);
            case "quit" -> {
                quitAfterResponse = true;
                yield CompletableFuture.completedFuture(ok(name));
            }
            default -> CompletableFuture.completedFuture(fail(name, "operación desconocida"));
        };
    }

    private static String stripSlash(String cmd) {
        String c = cmd.trim();
        return c.startsWith("/") ? c.substring(1) : c;
    }

    /** Comando de servidor en el servidor integrado, como el jugador con permiso 4, capturando lo que responde. */
    private static CompletableFuture<JsonObject> exec(Minecraft mc, String name, String rawCmd) {
        String cmd = stripSlash(rawCmd);
        MinecraftServer server = mc.getSingleplayerServer();
        if (cmd.isEmpty()) return CompletableFuture.completedFuture(fail(name, "falta \"cmd\""));
        if (server == null || mc.player == null) return CompletableFuture.completedFuture(fail(name, "no hay mundo de un jugador abierto"));
        UUID id = mc.player.getUUID();
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) { f.complete(fail(name, "el jugador aún no está en el servidor")); return; }
            List<String> out = new ArrayList<>();
            CommandSource collector = new CommandSource() {
                @Override public void sendSystemMessage(Component c) { out.add(c.getString()); }
                @Override public boolean acceptsSuccess() { return true; }
                @Override public boolean acceptsFailure() { return true; }
                @Override public boolean shouldInformAdmins() { return false; }
            };
            boolean[] success = {false};
            int[] result = {0};
            boolean[] called = {false};
            CommandSourceStack src = sp.createCommandSourceStack().withPermission(4).withSource(collector)
                    .withCallback((s, r) -> { called[0] = true; success[0] |= s; result[0] = r; });
            try {
                server.getCommands().performPrefixedCommand(src, cmd);
            } catch (RuntimeException ex) {
                f.complete(fail(name, ex.toString()));
                return;
            }
            // Sin callback = el comando ni se analizó (no existe o sintaxis mala): vanilla lo cuenta como fallo.
            JsonObject r = called[0] && success[0] ? ok(name) : fail(name, "el comando falló o no existe");
            r.addProperty("cmd", cmd);
            r.addProperty("result", result[0]);
            JsonArray lines = new JsonArray();
            out.forEach(lines::add);
            r.add("output", lines);
            f.complete(r);
        });
        return f;
    }

    /** Comando enviado como si lo escribiera el jugador: NeoForge prueba antes los comandos de cliente. Sin salida capturada. */
    private static CompletableFuture<JsonObject> clientCommand(Minecraft mc, String name, String rawCmd) {
        String cmd = stripSlash(rawCmd);
        if (cmd.isEmpty()) return CompletableFuture.completedFuture(fail(name, "falta \"cmd\""));
        if (mc.player == null) return CompletableFuture.completedFuture(fail(name, "no hay mundo abierto"));
        mc.player.connection.sendCommand(cmd);
        JsonObject r = ok(name);
        r.addProperty("cmd", cmd);
        return CompletableFuture.completedFuture(r);
    }

    private static CompletableFuture<JsonObject> reload(Minecraft mc, String name, String what) {
        boolean data = what.equals("data") || what.equals("all");
        boolean assets = what.equals("assets") || what.equals("all");
        if (!data && !assets) return CompletableFuture.completedFuture(fail(name, "\"what\" debe ser data, assets o all"));

        CompletableFuture<Void> dataDone = CompletableFuture.completedFuture(null);
        if (data) {
            MinecraftServer server = mc.getSingleplayerServer();
            if (server == null) return CompletableFuture.completedFuture(fail(name, "\"data\" necesita un mundo de un jugador abierto"));
            CompletableFuture<Void> d = new CompletableFuture<>();
            server.execute(() -> {
                // Igual que /reload pero esperando a que acabe (el comando solo lo lanza). Recuerda: lee build/, no src/
                // (antes, ./gradlew processResources; ver build-reload-y-datapacks.md).
                PackRepository repo = server.getPackRepository();
                repo.reload();
                server.reloadResources(repo.getSelectedIds()).whenComplete((v, ex) -> {
                    if (ex != null) d.completeExceptionally(ex); else d.complete(null);
                });
            });
            dataDone = d;
        }
        CompletableFuture<Void> chain = assets ? dataDone.thenCompose(v -> {
            CompletableFuture<Void> a = new CompletableFuture<>();
            mc.execute(() -> mc.reloadResourcePacks().whenComplete((r, ex) -> {
                if (ex != null) { a.completeExceptionally(ex); return; }
                // El futuro acaba ANTES de que se desvanezca la pantalla de carga de Mojang (~1 s): una captura justo
                // después salía tapada por el logo (visto en la primera prueba, 2026-11-26). Se espera a que no haya overlay.
                mc.execute(() -> until(() -> mc.getOverlay() == null, 400, () -> a.complete(null),
                        () -> a.completeExceptionally(new IllegalStateException("la pantalla de carga no se fue"))));
            }));
            return a;
        }) : dataDone;
        return chain.handle((v, ex) -> {
            if (ex != null) return fail(name, String.valueOf(ex.getCause() != null ? ex.getCause() : ex));
            JsonObject r = ok(name);
            r.addProperty("what", what);
            return r;
        });
    }

    /** Coloca la cámara: {@code mode} (first/back/front), {@code yaw}/{@code pitch} y, opcional, {@code pos} [x,y,z] con tp. */
    private static CompletableFuture<JsonObject> camera(Minecraft mc, String name, JsonObject op) {
        if (mc.player == null) return CompletableFuture.completedFuture(fail(name, "no hay mundo abierto"));
        String mode = str(op, "mode", "");
        switch (mode) {
            case "" -> {}
            case "first" -> mc.options.setCameraType(CameraType.FIRST_PERSON);
            case "back" -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            case "front" -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            default -> { return CompletableFuture.completedFuture(fail(name, "\"mode\" debe ser first, back o front")); }
        }
        float yaw = op.has("yaw") ? op.get("yaw").getAsFloat() : mc.player.getYRot();
        float pitch = op.has("pitch") ? op.get("pitch").getAsFloat() : mc.player.getXRot();
        if (op.has("hide_gui")) mc.options.hideGui = op.get("hide_gui").getAsBoolean();

        if (op.has("pos")) {
            JsonArray p = op.getAsJsonArray("pos");
            double x = p.get(0).getAsDouble(), y = p.get(1).getAsDouble(), z = p.get(2).getAsDouble();
            MinecraftServer server = mc.getSingleplayerServer();
            if (server == null) return CompletableFuture.completedFuture(fail(name, "\"pos\" necesita un mundo de un jugador abierto"));
            UUID id = mc.player.getUUID();
            server.execute(() -> {
                ServerPlayer sp = server.getPlayerList().getPlayer(id);
                if (sp != null) sp.teleportTo(sp.serverLevel(), x, y, z, yaw, pitch);
            });
        }
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        // Se reafirma la rotación unos ticks después: el tp del servidor llega después y el cliente es quien manda en la mirada.
        later(3, () -> {
            if (mc.player != null) setRotation(mc, yaw, pitch);
            later(2, () -> {
                JsonObject r = ok(name);
                r.add("status", status(mc));
                f.complete(r);
            });
        });
        setRotation(mc, yaw, pitch);
        return f;
    }

    /**
     * {@code {"op":"self_form","form":"ikari"}} (P4.10): pone esa forma al jugador EN EL SERVIDOR y la sincroniza, sin la rueda
     * ni la carga de transformación. Para probar el aura propia (contorno, brasas, calor) volando con teclas reales
     * (operación {@code input}); la raza tiene que admitirla ({@code /zenkai race set}). {@code "form":""} = Base.
     */
    /**
     * {@code {"op":"combat_bind","tech":"heavy_blow","slot":0}} (P4.1): desbloquea esa técnica física, la asigna a la casilla
     * {@code slot} (0-8) en el servidor y enciende el modo combate en el cliente; después basta un {@code input} con la tecla
     * {@code key.zenkai.combat_slot_<slot+1>} para usarla de verdad (la carga del HEAVY_BLOW, manteniéndola).
     */
    private static CompletableFuture<JsonObject> combatBind(Minecraft mc, String name, String tech, int slot) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return CompletableFuture.completedFuture(fail(name, "no hay mundo de un jugador abierto"));
        if (tech.startsWith("ki:")) {
            // "ki:N": asigna a la casilla la técnica de ki N que el jugador YA tiene creada (devuelve la lista en "ki_slots").
            // "ki:new:TIPO": crea antes una técnica de ki de ese KiTechniqueType (tamaño 3) y asigna esa.
            String newType = tech.startsWith("ki:new:") ? tech.substring(7).toUpperCase(Locale.ROOT) : null;
            int idx = newType != null ? -1 : Integer.parseInt(tech.substring(3));
            java.util.UUID id = mc.player.getUUID();
            CompletableFuture<JsonObject> kf = new CompletableFuture<>();
            server.execute(() -> {
                net.minecraft.server.level.ServerPlayer sp = server.getPlayerList().getPlayer(id);
                if (sp == null) { kf.complete(fail(name, "jugador no está en el servidor")); return; }
                var techs = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp).techniques();
                int target = idx;
                if (newType != null) {
                    var type = com.hmc.zenkai.feature.technique.KiTechniqueType.valueOf(newType);
                    techs.unlock(type);
                    techs.addSlot(new com.hmc.zenkai.feature.technique.KiTechnique("", type, 0x33CCFF, 3,
                            com.hmc.zenkai.feature.technique.TechniqueEffect.values()[0]));
                    int n = 0;
                    while (techs.slot(n + 1) != null) n++;
                    target = n;
                }
                JsonArray list = new JsonArray();
                for (int i = 0; techs.slot(i) != null; i++) list.add(i + ": " + techs.slot(i).type().name() + " size " + techs.slot(i).size());
                if (techs.slot(target) == null) {
                    JsonObject r = fail(name, "no hay técnica de ki en el índice " + target);
                    r.add("ki_slots", list);
                    kf.complete(r);
                    return;
                }
                techs.bind(slot, target);
                com.hmc.zenkai.feature.player.PlayerLifeCycle.sync(sp);
                mc.execute(() -> {
                    if (!com.hmc.zenkai.client.CombatModeClientState.isActive()) com.hmc.zenkai.client.CombatModeClientState.toggle(mc);
                    JsonObject r = ok(name);
                    r.add("ki_slots", list);
                    kf.complete(r);
                });
            });
            return kf;
        }
        com.hmc.zenkai.feature.technique.PhysicalTechnique t;
        try {
            t = com.hmc.zenkai.feature.technique.PhysicalTechnique.valueOf(tech.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return CompletableFuture.completedFuture(fail(name, "técnica física desconocida: " + tech));
        }
        java.util.UUID uuid = mc.player.getUUID();
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        server.execute(() -> {
            net.minecraft.server.level.ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
            if (sp == null) { f.complete(fail(name, "jugador no está en el servidor")); return; }
            var techs = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp).techniques();
            // Las innatas (Absorción del Majin) salen de un nodo del árbol: sin él, el servidor las olvida al tick siguiente.
            var node = com.hmc.zenkai.feature.skilltree.SkillTreeData.forTechnique(tech.toLowerCase(java.util.Locale.ROOT));
            if (node != null) {
                var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp);
                att.skillTree().setOwned(node.node(), 1);
                com.hmc.zenkai.feature.technique.InnateTechniques.ensure(sp, att);
            }
            techs.unlock(t);
            techs.bindPhysical(slot, t);
            com.hmc.zenkai.feature.player.PlayerLifeCycle.sync(sp);
            mc.execute(() -> {
                if (!com.hmc.zenkai.client.CombatModeClientState.isActive()) com.hmc.zenkai.client.CombatModeClientState.toggle(mc);
                f.complete(ok(name));
            });
        });
        return f;
    }

    /**
     * Cápsula por capas (P6.6), con el código REAL del servidor integrado:
     * {@code {"op":"capsule","action":"capture","pos":[x,y,z],"tier":"netherite"}} captura la zona de una cápsula apoyada en
     * {@code pos} y deja la LLENA colocada un bloque más abajo (donde estaba el suelo guardado, como el control remoto);
     * {@code {"op":"capsule","action":"open","pos":[x,y,z]}} la abre como un clic del jugador (pegado y escaneo de verdad);
     * {@code {"op":"capsule","action":"replay","pos":[x,y,z],"radius":5,"slow":4}} repite solo en el cliente el escaneo
     * sobre lo construido (ancla = {@code pos}, como {@code /zkvfx capsule}).
     */
    private static CompletableFuture<JsonObject> capsuleOp(Minecraft mc, String name, JsonObject op) {
        String action = str(op, "action", "");
        if (action.isEmpty()) return CompletableFuture.completedFuture(ok(name));
        if (!op.has("pos")) return CompletableFuture.completedFuture(fail(name, "falta pos"));
        JsonArray p = op.getAsJsonArray("pos");
        net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(p.get(0).getAsInt(), p.get(1).getAsInt(), p.get(2).getAsInt());
        if ("replay".equals(action)) {
            int radius = op.has("radius") ? op.get("radius").getAsInt() : 3;
            float slow = op.has("slow") ? op.get("slow").getAsFloat() : 1f;
            int n = com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuningCommand.capsuleAt(null, pos, radius, slow);
            JsonObject r = n > 0 ? ok(name) : fail(name, "zona vacía");
            r.addProperty("blocks", n);
            return CompletableFuture.completedFuture(r);
        }
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return CompletableFuture.completedFuture(fail(name, "no hay mundo de un jugador abierto"));
        java.util.UUID uuid = mc.player.getUUID();
        String tierName = str(op, "tier", "copper").toUpperCase(Locale.ROOT);
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        server.execute(() -> {
            net.minecraft.server.level.ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
            if (sp == null) { f.complete(fail(name, "jugador no está en el servidor")); return; }
            net.minecraft.server.level.ServerLevel sl = sp.serverLevel();
            if ("capture".equals(action)) {
                com.hmc.zenkai.feature.capsule.CapsuleTier tier = com.hmc.zenkai.feature.capsule.CapsuleTier.valueOf(tierName);
                var res = com.hmc.zenkai.feature.capsule.CapsuleCapture.capture(sl, pos, tier.radius(), sp);
                if (res.outcome() != com.hmc.zenkai.feature.capsule.CapsuleCapture.Outcome.OK) {
                    f.complete(fail(name, "captura: " + res.outcome())); return;
                }
                net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.capsule(tier));
                stack.set(com.hmc.zenkai.registry.ModDataComponents.CAPSULE_CONTENT.get(), res.content());
                net.minecraft.core.BlockPos at = pos.below();
                sl.setBlock(at, com.hmc.zenkai.registry.ModBlocks.CAPSULE.get().defaultBlockState()
                        .setValue(com.hmc.zenkai.content.block.CapsuleBlock.TIER, tier)
                        .setValue(com.hmc.zenkai.content.block.CapsuleBlock.FULL, true), 3);
                if (sl.getBlockEntity(at) instanceof com.hmc.zenkai.content.blockentity.CapsuleBlockEntity be) be.setCapsule(stack);
                JsonObject r = ok(name);
                r.addProperty("blocks", res.content().blocks());
                r.addProperty("placed", at.toShortString());
                f.complete(r);
            } else if ("open".equals(action)) {
                if (!(sl.getBlockEntity(pos) instanceof com.hmc.zenkai.content.blockentity.CapsuleBlockEntity be)) {
                    f.complete(fail(name, "no hay cápsula en " + pos.toShortString())); return;
                }
                be.onUse(sp);
                f.complete(ok(name));
            } else {
                f.complete(fail(name, "acción desconocida: " + action));
            }
        });
        return f;
    }

    private static CompletableFuture<JsonObject> selfForm(Minecraft mc, String name, String form) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return CompletableFuture.completedFuture(fail(name, "no hay mundo de un jugador abierto"));
        net.minecraft.resources.ResourceLocation id = form.isEmpty() ? null
                : form.contains(":") ? net.minecraft.resources.ResourceLocation.parse(form)
                : net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, form);
        if (id != null && com.hmc.zenkai.feature.forms.FormRegistry.get(id) == null) {
            return CompletableFuture.completedFuture(fail(name, "forma desconocida: " + form));
        }
        java.util.UUID uuid = mc.player.getUUID();
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        server.execute(() -> {
            net.minecraft.server.level.ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
            if (sp == null) { f.complete(fail(name, "jugador no está en el servidor")); return; }
            sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(id);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp, com.hmc.zenkai.feature.player.SyncPlayerFormPacket.from(sp));
            f.complete(ok(name));
        });
        return f;
    }

    /**
     * Escenario fijo del banco de VFX ({@link VfxBenchScene}, P4.0): {@code {"op":"vfx_scene","preset":"p40"}} lo monta;
     * {@code {"op":"vfx_scene","preset":"clear"}} lo quita y devuelve VSync, tope de FPS y cámara.
     */
    /**
     * {@code {"op":"ki_lineup","types":["KAMEHAMEHA","FINAL_FLASH","SPIRAL"],"size":5,"dist":10,"height":2}} (P4.11): técnicas
     * CONGELADAS en fila delante del jugador, de lado a la cámara, para capturas de dirección de arte; {@code "types":[]} las retira.
     * {@code "fly":true} las dispara de verdad hacia la derecha ({@code "turn"}: grados por tick que curva el vuelo, P4.13);
     * {@code {"op":"ki_freeze"}} las congela con el largo recorrido.
     */
    private static CompletableFuture<JsonObject> kiLineup(Minecraft mc, String name, JsonObject op) {
        List<com.hmc.zenkai.feature.technique.KiTechniqueType> types = new ArrayList<>();
        if (op.has("types")) {
            for (JsonElement e : op.getAsJsonArray("types")) {
                try {
                    types.add(com.hmc.zenkai.feature.technique.KiTechniqueType.valueOf(e.getAsString().toUpperCase(java.util.Locale.ROOT)));
                } catch (IllegalArgumentException ex) {
                    return CompletableFuture.completedFuture(fail(name, "tipo de técnica desconocido: " + e.getAsString()));
                }
            }
        }
        int size = op.has("size") ? op.get("size").getAsInt() : 5;
        double dist = op.has("dist") ? op.get("dist").getAsDouble() : 10.0;
        double height = op.has("height") ? op.get("height").getAsDouble() : 2.0;
        boolean fly = op.has("fly") && op.get("fly").getAsBoolean();
        // "turn" (P4.13): grados por tick que gira el vuelo, como un HOMING sin lock-on.
        float turn = op.has("turn") ? op.get("turn").getAsFloat() : 0f;
        VfxBenchScene.kiPower = op.has("power") ? op.get("power").getAsDouble() : 0.0;
        return wrap(name, VfxBenchScene.lineup(mc, types, size, dist, height, fly, turn));
    }

    /**
     * {@code {"op":"ki_charge","type":"FINAL_FLASH","size":5,"set":1}}: bola de carga FALSA en el jugador local, solo en este
     * cliente (no gasta ki ni dispara), para capturar la carga en 1.ª y 3.ª persona. {@code "type":"none"} la quita. Con
     * {@code "entity"} (id) la pone en otra entidad viva, p. ej. un NPC. Sin {@code "set"}, el de firma del tipo o el 1.
     */
    private static CompletableFuture<JsonObject> kiCharge(Minecraft mc, String name, JsonObject op) {
        if (mc.player == null || mc.level == null) return CompletableFuture.completedFuture(fail(name, "sin jugador"));
        int id = op.has("entity") ? op.get("entity").getAsInt() : mc.player.getId();
        String t = str(op, "type", "none");
        if (t.equalsIgnoreCase("none")) {
            com.hmc.zenkai.client.KiChargeClientState.forget(id);
            return CompletableFuture.completedFuture(ok(name));
        }
        com.hmc.zenkai.feature.technique.KiTechniqueType type;
        try {
            type = com.hmc.zenkai.feature.technique.KiTechniqueType.valueOf(t.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return CompletableFuture.completedFuture(fail(name, "tipo de técnica desconocido: " + t));
        }
        int size = op.has("size") ? op.get("size").getAsInt() : 5;
        int set = op.has("set") ? op.get("set").getAsInt() : Math.max(1, type.signatureAnimSet());
        com.hmc.zenkai.client.KiChargeClientState.forget(id);
        com.hmc.zenkai.client.KiChargeClientState.accept(new com.hmc.zenkai.feature.technique.KiChargeStatePacket(
                id, true, type.defaultRgb(), size, type.ordinal(), set, type.defaultRgb2(), 100));
        JsonObject res = ok(name);
        res.addProperty("entity", id);
        return CompletableFuture.completedFuture(res);
    }

    private static CompletableFuture<JsonObject> wrap(String name, CompletableFuture<JsonObject> src) {
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        src.whenComplete((r, ex) -> {
            if (ex != null) { f.complete(fail(name, String.valueOf(ex))); return; }
            JsonObject res = ok(name);
            res.add("result", r);
            f.complete(res);
        });
        return f;
    }

    private static CompletableFuture<JsonObject> vfxScene(Minecraft mc, String name, JsonObject op) {
        String preset = str(op, "preset", "p40");
        // "power": ki-power de las técnicas de prueba (escala visual por PL; 1000 ≈ ×1,5, 30000 = ×2,0). Sin él, ×1,0.
        VfxBenchScene.kiPower = op.has("power") ? op.get("power").getAsDouble() : 0.0;
        if (preset.equals("clear")) {
            VfxBenchScene.clear(mc);
            return CompletableFuture.completedFuture(ok(name));
        }
        if (preset.equals("p49") || preset.equals("p49_legacy")) return smokeScene(mc, name, op, preset.endsWith("legacy"));
        if (preset.equals("p41")) return pixelScene(mc, name, op);
        if (preset.equals("base")) return baseScene(mc, name, op);
        boolean outlines = preset.equals("p410");
        if (!preset.equals("p40") && !outlines) return CompletableFuture.completedFuture(fail(name, "preset desconocido: " + preset));
        // p410 (P4.10): 6 muñecos con contorno de silueta a "dist" bloques (7 por defecto), sin técnicas.
        double dist = op.has("dist") ? op.get("dist").getAsDouble() : 7.0;
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return CompletableFuture.completedFuture(fail(name, "no hay mundo de un jugador abierto"));
        }
        VfxBenchScene.clear(mc);
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        // Tras el tp y la hora: el servidor manda la hora una vez por segundo y el cliente recibe el tp un tick después.
        VfxBenchScene.prepareServer(mc).whenComplete((feet, ex) -> mc.execute(() -> {
            if (ex != null) { f.complete(fail(name, String.valueOf(ex))); return; }
            later(30, () -> VfxBenchScene.populate(mc, feet, outlines, dist).whenComplete((r, ex2) -> mc.execute(() -> {
                if (ex2 != null) { f.complete(fail(name, String.valueOf(ex2))); return; }
                // Que las técnicas lleguen al cliente, la bola de carga llegue a tope (crece unos segundos: las
                // primeras capturas de antes/después salían con tamaños distintos) y las auras entren en régimen.
                until(() -> VfxBenchScene.chargeReady(mc), 1200, () -> later(40, () -> {
                    JsonObject res = ok(name);
                    res.add("scene", r);
                    f.complete(res);
                }), () -> f.complete(fail(name, "la bola de carga no llegó a tope")));
            })));
        }));
        return f;
    }

    /**
     * Escenario del humo (P4.9): el MISMO entorno fijo que {@code p40} (hora, cámara, sin VSync ni tope de FPS) pero solo con
     * {@code count} nubes (200 por defecto) mantenidas vivas a 8 bloques: {@code p49} con el humo propio, {@code p49_legacy}
     * con partículas vainilla ({@code aura_dust}), el «antes».
     */
    /**
     * Escenario de las primitivas pixeladas (P4.1): el mismo entorno fijo que {@code p40}, solo con {@code count} emisores (40 por
     * defecto) de la carga del HEAVY_BLOW a nivel máximo y del remate, repetidos sin parar en un anillo a 8 bloques. A/B en la
     * misma sesión: {@code count} 0 (el «antes», sin primitivas) frente al valor de prueba.
     */
    private static CompletableFuture<JsonObject> pixelScene(Minecraft mc, String name, JsonObject op) {
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return CompletableFuture.completedFuture(fail(name, "no hay mundo de un jugador abierto"));
        }
        int count = op.has("count") ? op.get("count").getAsInt() : 40;
        VfxBenchScene.clear(mc);
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        VfxBenchScene.prepareServer(mc).whenComplete((feet, ex) -> mc.execute(() -> {
            if (ex != null) { f.complete(fail(name, String.valueOf(ex))); return; }
            later(30, () -> {
                VfxBenchScene.populateSmoke(mc, feet, 0, false);
                Vec3 fwd = Vec3.directionFromRotation(0f, mc.player.getYRot()).normalize();
                com.hmc.zenkai.client.fx.PixelPrims.benchHold(count, feet.add(fwd.scale(8.0)).add(0, 1.6, 0));
                later(60, () -> {
                    JsonObject res = ok(name);
                    res.addProperty("prims_alive", com.hmc.zenkai.client.fx.PixelPrims.liveCount());
                    f.complete(res);
                });
            });
        }));
        return f;
    }

    /** Muchas máquinas de base a la vez ({@link BaseMachinesBench}): {@code turrets}, {@code barriers}, {@code targets},
     *  {@code range}, {@code multishot} y {@code tier} (0..3). */
    private static CompletableFuture<JsonObject> baseScene(Minecraft mc, String name, JsonObject op) {
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return CompletableFuture.completedFuture(fail(name, "no hay mundo de un jugador abierto"));
        }
        BaseMachinesBench.Params p = new BaseMachinesBench.Params(
                op.has("turrets") ? op.get("turrets").getAsInt() : 0, op.has("barriers") ? op.get("barriers").getAsInt() : 0,
                op.has("targets") ? op.get("targets").getAsInt() : 0, op.has("range") && op.get("range").getAsBoolean(),
                op.has("multishot") && op.get("multishot").getAsBoolean(), op.has("tier") ? op.get("tier").getAsInt() : 0);
        VfxBenchScene.clear(mc);
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        VfxBenchScene.prepareServer(mc).whenComplete((feet, ex) -> mc.execute(() -> {
            if (ex != null) { f.complete(fail(name, String.valueOf(ex))); return; }
            later(30, () -> {
                VfxBenchScene.populateSmoke(mc, feet, 0, false);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                BaseMachinesBench.build(mc, feet, p).whenComplete((r, ex2) -> mc.execute(() -> {
                    if (ex2 != null) { f.complete(fail(name, String.valueOf(ex2))); return; }
                    // Que las torretas lleguen a su ritmo y las cúpulas se enciendan.
                    later(100, () -> {
                        JsonObject res = ok(name);
                        res.add("scene", r);
                        f.complete(res);
                    });
                }));
            });
        }));
        return f;
    }

    private static CompletableFuture<JsonObject> smokeScene(Minecraft mc, String name, JsonObject op, boolean legacy) {
        if (mc.getSingleplayerServer() == null || mc.player == null) {
            return CompletableFuture.completedFuture(fail(name, "no hay mundo de un jugador abierto"));
        }
        int count = op.has("count") ? op.get("count").getAsInt() : 200;
        VfxBenchScene.clear(mc);
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        VfxBenchScene.prepareServer(mc).whenComplete((feet, ex) -> mc.execute(() -> {
            if (ex != null) { f.complete(fail(name, String.valueOf(ex))); return; }
            later(30, () -> {
                VfxBenchScene.populateSmoke(mc, feet, count, legacy);
                // Que el conjunto llegue a régimen (las vainilla viven 40-60 ticks).
                later(100, () -> {
                    JsonObject res = ok(name);
                    res.addProperty("smoke_alive", com.hmc.zenkai.client.fx.KiSmoke.alive());
                    res.addProperty("particles", mc.particleEngine.countParticles());
                    f.complete(res);
                });
            });
        }));
        return f;
    }

    /**
     * Medición por etapa ({@link com.hmc.zenkai.client.fx.GpuProfiler}, P4.0):
     * {@code {"op":"gpu_profile","warmup":60,"frames":600,"label":"antes_p40","gpu":true}}. Devuelve la tabla y la guarda en
     * {@code run/zenkai_bridge/bench/<label>.json}. {@code gpu:false} mide solo tiempos de CPU (coste del propio contador).
     * El plazo va en frames, no en ticks: con muchos frames, subir {@code timeout_ticks}.
     */
    private static CompletableFuture<JsonObject> gpuProfile(Minecraft mc, String name, JsonObject op) {
        int warmup = op.has("warmup") ? op.get("warmup").getAsInt() : 60;
        int frames = op.has("frames") ? op.get("frames").getAsInt() : 600;
        boolean gpu = !op.has("gpu") || op.get("gpu").getAsBoolean();
        String label = str(op, "label", "bench_" + tick).replaceAll("[^A-Za-z0-9_-]", "_");
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        com.hmc.zenkai.client.fx.GpuProfiler.measure(warmup, frames, gpu, data -> {
            JsonObject ctx = new JsonObject();
            ctx.addProperty("label", label);
            ctx.addProperty("time", java.time.LocalDateTime.now().toString());
            ctx.addProperty("window", mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
            ctx.addProperty("graphics", mc.options.graphicsMode().get().name());
            ctx.addProperty("render_distance", mc.options.renderDistance().get());
            ctx.addProperty("shaderpack", com.hmc.zenkai.compat.IrisCompat.shaderPackActive());
            ctx.addProperty("ki_bloom", com.hmc.zenkai.config.ClientConfig.kiBloomEnabled());
            ctx.addProperty("aura_bloom", com.hmc.zenkai.config.ClientConfig.auraBloomEnabled());
            ctx.addProperty("gl_renderer", com.mojang.blaze3d.platform.GlUtil.getRenderer());
            data.add("context", ctx);
            JsonObject r = ok(name);
            try {
                Path out = dir(mc, "bench").resolve(label + ".json");
                writeAtomic(out, GSON.toJson(data));
                r.addProperty("path", out.toAbsolutePath().normalize().toString());
            } catch (IOException ex) {
                r.addProperty("write_error", ex.toString());
            }
            Zenkai.LOGGER.info("[Zenkai] Banco de VFX {}: {}", label, com.hmc.zenkai.client.fx.GpuProfiler.brief(data));
            r.add("result", data);
            f.complete(r);
        });
        return f;
    }

    static void setRotation(Minecraft mc, float yaw, float pitch) {
        var p = mc.player;
        p.setYRot(yaw); p.yRotO = yaw; p.yHeadRot = yaw; p.yHeadRotO = yaw; p.yBodyRot = yaw; p.yBodyRotO = yaw;
        p.setXRot(pitch); p.xRotO = pitch;
    }

    private static CompletableFuture<JsonObject> screenshot(Minecraft mc, String name, JsonObject op) {
        String file = str(op, "name", "shot_" + tick).replaceAll("[^A-Za-z0-9_-]", "_");
        boolean hideGui = !op.has("hide_gui") || op.get("hide_gui").getAsBoolean();
        boolean before = mc.options.hideGui;
        mc.options.hideGui = hideGui;
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        // Nunca con una pantalla de carga encima (recarga de recursos lanzada por otro lado); después, unos ticks para
        // que el último fotograma ya refleje el cambio de GUI.
        until(() -> mc.getOverlay() == null, 400, () -> later(SCREENSHOT_SETTLE, () -> {
            JsonObject r;
            try (NativeImage shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                Path out = dir(mc, "screenshots").resolve(file + ".png");
                shot.writeToFile(out);
                r = ok(name);
                r.addProperty("path", out.toAbsolutePath().normalize().toString());
                r.addProperty("width", shot.getWidth());
                r.addProperty("height", shot.getHeight());
            } catch (Exception ex) {
                r = fail(name, ex.toString());
            }
            mc.options.hideGui = before;
            f.complete(r);
        }), () -> {
            mc.options.hideGui = before;
            f.complete(fail(name, "la pantalla de carga no se fue"));
        });
        return f;
    }

    /** Un fotograma por tick, para efectos que duran menos que lo que tarda una captura. {@code when: "clash_end"} espera a que se
     *  resuelva un choque. Se escriben a disco al final, para no frenar lo que se filma. */
    private static CompletableFuture<JsonObject> film(Minecraft mc, String name, JsonObject op) {
        String file = str(op, "name", "film").replaceAll("[^A-Za-z0-9_-]", "_");
        int frames = Math.min(80, op.has("frames") ? op.get("frames").getAsInt() : 30);
        boolean before = mc.options.hideGui, hide = !op.has("hide_gui") || op.get("hide_gui").getAsBoolean();
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        java.util.List<NativeImage> shots = new java.util.ArrayList<>();
        java.util.function.BooleanSupplier go = !"clash_end".equals(str(op, "when", "")) ? () -> true : () -> {
            if (mc.level == null) return false;
            for (var e : mc.level.entitiesForRendering()) {
                if (e instanceof com.hmc.zenkai.content.entity.technique.ClashOrbEntity o && o.resolvedAt() >= 0) return true;
            }
            return false;
        };
        mc.options.hideGui = hide;
        until(go, 900, new Runnable() {
            @Override
            public void run() {
                shots.add(Screenshot.takeScreenshot(mc.getMainRenderTarget()));
                if (shots.size() < frames) { later(1, this); return; }
                mc.options.hideGui = before;
                JsonObject r = ok(name);
                for (int i = 0; i < shots.size(); i++) {
                    try (NativeImage shot = shots.get(i)) {
                        shot.writeToFile(dir(mc, "screenshots").resolve(file + String.format(java.util.Locale.ROOT, "_%03d.png", i)));
                    } catch (Exception ex) {
                        r = fail(name, ex.toString());
                    }
                }
                f.complete(r);
            }
        }, () -> {
            mc.options.hideGui = before;
            f.complete(fail(name, "no empezó"));
        });
        return f;
    }

    /** Tamaño de la ventana (los arneses usan 1600x900); unos ticks para que se reajusten los búferes. */
    private static CompletableFuture<JsonObject> window(Minecraft mc, String name, JsonObject op) {
        int w = op.has("width") ? op.get("width").getAsInt() : 1600;
        int h = op.has("height") ? op.get("height").getAsInt() : 900;
        if (w < 320 || h < 240 || w > 7680 || h > 4320) return CompletableFuture.completedFuture(fail(name, "tamaño fuera de rango"));
        mc.getWindow().setWindowed(w, h);
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        later(5, () -> {
            JsonObject r = ok(name);
            r.addProperty("width", mc.getWindow().getWidth());
            r.addProperty("height", mc.getWindow().getHeight());
            f.complete(r);
        });
        return f;
    }

    private static CompletableFuture<JsonObject> openWorld(Minecraft mc, String name, String folder) {
        if (folder.isEmpty()) return CompletableFuture.completedFuture(fail(name, "falta \"world\""));
        if (mc.level != null) return CompletableFuture.completedFuture(fail(name, "ya hay un mundo abierto"));
        if (!(mc.screen instanceof TitleScreen)) return CompletableFuture.completedFuture(fail(name, "no estoy en la pantalla de título"));
        mc.createWorldOpenFlows().openWorld(folder, () -> {});
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        // El plazo lo pone la operación (timeout_ticks); aquí solo se espera a que aparezca el jugador.
        until(() -> mc.level != null && mc.player != null, Integer.MAX_VALUE / 2, () -> f.complete(ok(name)), () -> {});
        return f;
    }

    // ------------------------------------------------------------------ teclas

    /** Teclas mantenidas por la operación input: tecla → ticks que faltan. Se aplican en ClientTickEvent.Pre, ANTES de que
     *  vanilla lea el teclado del tick (Input.tick, handleKeybinds), igual que una pulsación real. */
    private static final java.util.Map<net.minecraft.client.KeyMapping, Integer> HELD = new java.util.LinkedHashMap<>();

    /** Tecla que el puente mantiene pulsada: quien lee la tecla física (KeyBindings.slotHeld) no la ve de otro modo. */
    public static boolean holds(net.minecraft.client.KeyMapping k) { return HELD.containsKey(k); }
    /** Muestras por tick de la operación input en curso (null = sin muestreo). */
    private static JsonArray samples;

    /** Nombre corto o nombre de traducción de cualquier KeyMapping («forward», «jump», «key.zenkai.charge_ki»…). */
    private static net.minecraft.client.KeyMapping key(Minecraft mc, String n) {
        var o = mc.options;
        switch (n) {
            case "forward", "w": return o.keyUp;
            case "back", "s": return o.keyDown;
            case "left", "a": return o.keyLeft;
            case "right", "d": return o.keyRight;
            case "jump", "space": return o.keyJump;
            case "shift", "sneak": return o.keyShift;
            case "sprint", "ctrl", "control": return o.keySprint;
            case "attack": return o.keyAttack;
            case "use": return o.keyUse;
            default: break;
        }
        for (var k : o.keyMappings) if (k.getName().equals(n)) return k;
        return null;
    }

    /**
     * {"op":"input","keys":["forward","sprint"],"ticks":40,"sample":true}: mantiene esas teclas pulsadas {@code ticks} ticks
     * (pulsación nueva: cuenta como clic al empezar) y las suelta. {@code ticks} 1 = un toque; dos input de 1 tick con un wait de
     * 2 entre medias = doble toque. Con {@code sample} devuelve una muestra por tick del jugador (posición, desplazamiento real,
     * acelerador y estado del motor de vuelo): el agente lee el comportamiento sin mirar capturas.
     */
    /**
     * Un clic en ESTE KeyMapping. {@code KeyMapping.click(key)} se lo da al mapping que vanilla guarda para esa tecla física, que es
     * UNO solo: con la casilla de combate 1 y la casilla 1 de la hotbar en la misma tecla, el clic se lo quedaba la hotbar y el
     * modo combate no veía nada (la carga del HEAVY_BLOW no arrancaba, 2026-11-29). Se suma a su contador por reflexión: el puente
     * solo existe en desarrollo, donde los nombres son los de Mojang.
     */
    private static void clickMapping(net.minecraft.client.KeyMapping k) {
        try {
            java.lang.reflect.Field f = net.minecraft.client.KeyMapping.class.getDeclaredField("clickCount");
            f.setAccessible(true);
            f.setInt(k, f.getInt(k) + 1);
        } catch (ReflectiveOperationException ex) {
            net.minecraft.client.KeyMapping.click(k.getKey());
        }
    }

    private static CompletableFuture<JsonObject> input(Minecraft mc, String name, JsonObject op) {
        if (mc.player == null) return CompletableFuture.completedFuture(fail(name, "no hay jugador"));
        int ticks = op.has("ticks") ? Math.max(1, op.get("ticks").getAsInt()) : 1;
        List<net.minecraft.client.KeyMapping> keys = new ArrayList<>();
        if (op.has("keys")) {
            for (JsonElement e : op.getAsJsonArray("keys")) {
                var k = key(mc, e.getAsString());
                if (k == null) return CompletableFuture.completedFuture(fail(name, "tecla desconocida: " + e.getAsString()));
                keys.add(k);
            }
        }
        boolean sample = op.has("sample") && op.get("sample").getAsBoolean();
        for (var k : keys) {
            if (!HELD.containsKey(k)) clickMapping(k);
            // Abajo YA, no en el tick siguiente: quien lee el clic y mira isDown() en el mismo tick (la carga del HEAVY_BLOW) veía
            // la tecla suelta, golpeaba al instante y las pulsaciones siguientes chocaban con la recarga (2026-11-29).
            k.setDown(true);
            HELD.put(k, ticks);
        }
        // "nowait": las teclas quedan pulsadas sus ticks y la respuesta vuelve YA, para capturar a mitad de una acción sostenida
        // (la carga del HEAVY_BLOW, P4.1): el puente atiende una operación a la vez y un input normal la bloquea hasta soltar.
        if (op.has("nowait") && op.get("nowait").getAsBoolean()) return CompletableFuture.completedFuture(ok(name));
        samples = sample ? new JsonArray() : null;
        JsonArray mine = samples;
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        long end = tick + ticks;
        until(() -> tick >= end, ticks + 5, () -> {
            JsonObject r = ok(name);
            if (mine != null) {
                r.add("samples", mine);
                if (samples == mine) samples = null;
            }
            f.complete(r);
        }, () -> {});
        return f;
    }

    @SubscribeEvent
    public static void onTickPre(ClientTickEvent.Pre e) {
        if (HELD.isEmpty()) return;
        for (var it = HELD.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            int left = en.getValue();
            if (left <= 0) {
                en.getKey().setDown(false);
                it.remove();
            } else {
                en.getKey().setDown(true);
                en.setValue(left - 1);
            }
        }
    }

    /** Una muestra por tick para la operación input con sample (se llama desde onTick, después del tick del jugador). */
    private static void recordSample(Minecraft mc) {
        if (samples == null || mc.player == null) return;
        var p = mc.player;
        JsonObject s = new JsonObject();
        s.addProperty("t", tick);
        s.addProperty("x", round(p.getX()));
        s.addProperty("y", round(p.getY()));
        s.addProperty("z", round(p.getZ()));
        s.addProperty("moved", round(new net.minecraft.world.phys.Vec3(p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo).length()));
        s.addProperty("flying", p.getAbilities().flying);
        s.addProperty("ground", p.onGround());
        s.addProperty("state", com.hmc.zenkai.client.fly.FlightMotor.state().name());
        s.addProperty("thr", round(com.hmc.zenkai.client.fly.FlightMotor.throttle()));
        s.addProperty("lock", com.hmc.zenkai.client.fly.FlightMotor.locked());
        s.addProperty("imp", com.hmc.zenkai.client.fly.FlightMotor.imposing());
        s.addProperty("vel", round(com.hmc.zenkai.client.fly.FlightMotor.vel().length()));
        s.addProperty("keys", com.hmc.zenkai.client.fly.FlightMotor.keys());
        s.addProperty("bbH", round(p.getBbHeight()));
        s.addProperty("hp", round(p.getHealth()));
        samples.add(s);
    }

    private static double round(double d) {
        return Math.round(d * 1000.0) / 1000.0;
    }

    // ------------------------------------------------------------------ estado

    private static JsonObject status(Minecraft mc) {
        JsonObject s = new JsonObject();
        s.addProperty("session", SESSION);
        s.addProperty("tick", tick);
        s.addProperty("time_ms", System.currentTimeMillis());
        s.addProperty("busy", current != null);
        s.addProperty("in_world", mc.level != null && mc.player != null);
        s.addProperty("screen", mc.screen == null ? "" : mc.screen.getClass().getSimpleName());
        s.addProperty("fps", mc.getFps());
        s.addProperty("camera", mc.options.getCameraType().name().toLowerCase(Locale.ROOT));
        s.addProperty("hide_gui", mc.options.hideGui);
        s.addProperty("gpu_profiler_armed", com.hmc.zenkai.client.fx.GpuProfiler.armed());
        if (mc.player != null && mc.level != null) {
            s.addProperty("dimension", mc.level.dimension().location().toString());
            JsonArray pos = new JsonArray();
            pos.add(mc.player.getX()); pos.add(mc.player.getY()); pos.add(mc.player.getZ());
            s.add("pos", pos);
            s.addProperty("yaw", mc.player.getYRot());
            s.addProperty("pitch", mc.player.getXRot());
            s.addProperty("game_time", mc.level.getGameTime());
            s.addProperty("paused", mc.isPaused());
        }
        return s;
    }
}
