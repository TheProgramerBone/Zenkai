package com.hmc.zenkai.client.render_and_model_entities.kivfx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.util.Arrays;
import java.util.Locale;

/**
 * {@code /zkvfx} — calibración EN VIVO del VFX de ki (ver {@link KiVfxTuning}). Solo cliente,
 * mismo patrón que {@code AuraFlameDebugCommand}: es un ajuste visual local, no necesita servidor.
 * <pre>
 * /zkvfx list                          valores actuales y ayuda de cada parámetro
 * /zkvfx set &lt;param&gt; &lt;valor&gt;             global
 * /zkvfx set &lt;param&gt; &lt;valor&gt; &lt;técnica&gt;   solo esa técnica (si el parámetro lo admite)
 * /zkvfx reset [técnica]               vuelve a fábrica (el conjunto, o los overrides de una técnica)
 * /zkvfx dump                          lo cambiado, en chat Y en latest.log
 * </pre>
 * El dump va también al log a propósito: así el asistente puede leer los valores calibrados
 * directamente de {@code run/logs/latest.log} sin que el usuario tenga que copiarlos a mano.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class KiVfxTuningCommand {
    private KiVfxTuningCommand() {}

    private static final SuggestionProvider<CommandSourceStack> PARAMS = (ctx, b) ->
            SharedSuggestionProvider.suggest(Arrays.stream(KiVfxTuning.Param.values()).map(p -> p.key), b);

    private static final SuggestionProvider<CommandSourceStack> TECHNIQUES = (ctx, b) ->
            SharedSuggestionProvider.suggest(Arrays.stream(KiTechniqueType.values())
                    .map(t -> t.name().toLowerCase(Locale.ROOT)), b);

    @SubscribeEvent
    public static void onRegister(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("zkvfx")
                .then(Commands.literal("blackflash")
                        .executes(ctx -> blackFlash(ctx, 3f, 1f))
                        .then(Commands.argument("distance", FloatArgumentType.floatArg(1f, 16f))
                                .executes(ctx -> blackFlash(ctx, FloatArgumentType.getFloat(ctx, "distance"), 1f))
                                .then(Commands.argument("slow", FloatArgumentType.floatArg(1f, 20f))
                                        .executes(ctx -> blackFlash(ctx, FloatArgumentType.getFloat(ctx, "distance"),
                                                FloatArgumentType.getFloat(ctx, "slow"))))))
                // /zkvfx candybeam [distancia] [lento]: el zigzag del Rayo de caramelo delante de la cámara, sin lanzar nada.
                .then(Commands.literal("candybeam")
                        .executes(ctx -> candyBeam(ctx, 8f, 1))
                        .then(Commands.argument("distance", FloatArgumentType.floatArg(2f, 16f))
                                .executes(ctx -> candyBeam(ctx, FloatArgumentType.getFloat(ctx, "distance"), 1))
                                .then(Commands.argument("slow", FloatArgumentType.floatArg(1f, 20f))
                                        .executes(ctx -> candyBeam(ctx, FloatArgumentType.getFloat(ctx, "distance"),
                                                Math.round(FloatArgumentType.getFloat(ctx, "slow")))))))
                // /zkvfx candyturn [lento]: tiñe y encoge la criatura que estás mirando, sin lanzar nada ni hacerle daño.
                .then(Commands.literal("candyturn")
                        .executes(ctx -> candyTurn(1f))
                        .then(Commands.argument("slow", FloatArgumentType.floatArg(1f, 20f))
                                .executes(ctx -> candyTurn(FloatArgumentType.getFloat(ctx, "slow")))))
                // /zkvfx light [radio] [segundos] [distancia]: luz de ki de prueba (P4.8) delante de la cámara, sin lanzar nada.
                .then(Commands.literal("light")
                        .executes(ctx -> light(ctx, 8f, 10f, 4f))
                        .then(Commands.argument("radius", FloatArgumentType.floatArg(1f, 32f))
                                .executes(ctx -> light(ctx, FloatArgumentType.getFloat(ctx, "radius"), 10f, 4f))
                                .then(Commands.argument("seconds", FloatArgumentType.floatArg(0.5f, 120f))
                                        .executes(ctx -> light(ctx, FloatArgumentType.getFloat(ctx, "radius"),
                                                FloatArgumentType.getFloat(ctx, "seconds"), 4f))
                                        .then(Commands.argument("distance", FloatArgumentType.floatArg(0f, 32f))
                                                .executes(ctx -> light(ctx, FloatArgumentType.getFloat(ctx, "radius"),
                                                        FloatArgumentType.getFloat(ctx, "seconds"),
                                                        FloatArgumentType.getFloat(ctx, "distance")))))))
                // /zkvfx heat [nivel] [segundos]: fuerza el calor de la refracción (P4.5) para verla con cualquier ki o aura.
                .then(Commands.literal("heat")
                        .executes(ctx -> heat(ctx, 1f, 15f))
                        .then(Commands.argument("level", FloatArgumentType.floatArg(0f, 1f))
                                .executes(ctx -> heat(ctx, FloatArgumentType.getFloat(ctx, "level"), 15f))
                                .then(Commands.argument("seconds", FloatArgumentType.floatArg(0.5f, 120f))
                                        .executes(ctx -> heat(ctx, FloatArgumentType.getFloat(ctx, "level"),
                                                FloatArgumentType.getFloat(ctx, "seconds"))))))
                // /zkvfx smoke burst [radio] [distancia] [lento] | hold <n> [legacy] | stop: humo y polvo propios (P4.9).
                .then(Commands.literal("smoke")
                        .then(Commands.literal("burst")
                                .executes(ctx -> smokeBurst(ctx, 5f, 10f, 1f))
                                .then(Commands.argument("radius", FloatArgumentType.floatArg(1f, 24f))
                                        .executes(ctx -> smokeBurst(ctx, FloatArgumentType.getFloat(ctx, "radius"), 10f, 1f))
                                        .then(Commands.argument("distance", FloatArgumentType.floatArg(2f, 48f))
                                                .executes(ctx -> smokeBurst(ctx, FloatArgumentType.getFloat(ctx, "radius"),
                                                        FloatArgumentType.getFloat(ctx, "distance"), 1f))
                                                .then(Commands.argument("slow", FloatArgumentType.floatArg(1f, 20f))
                                                        .executes(ctx -> smokeBurst(ctx, FloatArgumentType.getFloat(ctx, "radius"),
                                                                FloatArgumentType.getFloat(ctx, "distance"),
                                                                FloatArgumentType.getFloat(ctx, "slow")))))))
                        .then(Commands.literal("hold")
                                .then(Commands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 2048))
                                        .executes(ctx -> smokeHold(ctx, false))
                                        .then(Commands.literal("legacy").executes(ctx -> smokeHold(ctx, true)))))
                        .then(Commands.literal("stop").executes(ctx -> {
                            com.hmc.zenkai.client.fx.KiSmoke.hold(0, null);
                            com.hmc.zenkai.client.fx.KiSmoke.holdLegacy(0, null);
                            return say(ctx, "Humo de prueba parado.");
                        })))
                // /zkvfx pixel <efecto> [nivel] [distancia] [lento]: primitivas pixeladas de un efecto de zenkai_vfx_effects/ (P4.1).
                .then(Commands.literal("pixel")
                        .then(Commands.argument("effect", StringArgumentType.greedyString()).suggests(PIXEL_EFFECTS)
                                .executes(ctx -> pixel(ctx, StringArgumentType.getString(ctx, "effect")))))
                // /zkvfx embers [lento]: brasas y ceniza del aura (P4.10) en cámara lenta. Se ven sobre el aura propia en 3ª persona
                // o sobre muñecos: /zenkaiaura dummies beast ssj3 ssj4 ikari oozaru.
                .then(Commands.literal("embers")
                        .executes(ctx -> embers(ctx, 6f))
                        .then(Commands.argument("slow", FloatArgumentType.floatArg(1f, 20f))
                                .executes(ctx -> embers(ctx, FloatArgumentType.getFloat(ctx, "slow")))))
                // /zkvfx presence <0..1> [segundos]: viñeta de presencia (P4.2) forzada, sin rival abrumador ni Ki Sense.
                .then(Commands.literal("presence")
                        .then(Commands.argument("level", FloatArgumentType.floatArg(0f, 1f))
                                .executes(ctx -> presence(ctx, FloatArgumentType.getFloat(ctx, "level"), 10f))
                                .then(Commands.argument("seconds", FloatArgumentType.floatArg(0.1f, 600f))
                                        .executes(ctx -> presence(ctx, FloatArgumentType.getFloat(ctx, "level"),
                                                FloatArgumentType.getFloat(ctx, "seconds"))))))
                // /zkvfx capsule <radio> [lento]: escaneo por capas de la cápsula (P6.6) sobre lo YA construido en la zona de una
                // cápsula soltada en el bloque mirado (solo cliente).
                .then(Commands.literal("capsule")
                        .then(Commands.argument("radius", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 31))
                                .executes(ctx -> capsule(ctx, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "radius"), 1f))
                                .then(Commands.argument("slow", FloatArgumentType.floatArg(1f, 20f))
                                        .executes(ctx -> capsule(ctx, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "radius"),
                                                FloatArgumentType.getFloat(ctx, "slow"))))))
                // /zkvfx sigcam <spirit_bomb|final_flash> [segundos]: cámara de técnica firma (P4.3) sin cargar nada.
                .then(Commands.literal("sigcam")
                        .then(Commands.literal("spirit_bomb")
                                .executes(ctx -> sigcam(ctx, KiTechniqueType.SPIRIT_BOMB, 4f))
                                .then(Commands.argument("seconds", FloatArgumentType.floatArg(0.5f, 60f))
                                        .executes(ctx -> sigcam(ctx, KiTechniqueType.SPIRIT_BOMB,
                                                FloatArgumentType.getFloat(ctx, "seconds")))))
                        .then(Commands.literal("final_flash")
                                .executes(ctx -> sigcam(ctx, KiTechniqueType.FINAL_FLASH, 4f))
                                .then(Commands.argument("seconds", FloatArgumentType.floatArg(0.5f, 60f))
                                        .executes(ctx -> sigcam(ctx, KiTechniqueType.FINAL_FLASH,
                                                FloatArgumentType.getFloat(ctx, "seconds"))))))
                .then(Commands.literal("list").executes(KiVfxTuningCommand::list))
                .then(Commands.literal("dump").executes(KiVfxTuningCommand::dump))
                .then(Commands.literal("reset")
                        .executes(ctx -> {
                            KiVfxTuning.resetAll();
                            return say(ctx, "Todo a valores de fábrica.");
                        })
                        .then(Commands.argument("technique", StringArgumentType.word()).suggests(TECHNIQUES)
                                .executes(ctx -> {
                                    KiTechniqueType t = technique(ctx);
                                    if (t == null) return 0;
                                    KiVfxTuning.reset(t);
                                    return say(ctx, "Overrides de " + t.name().toLowerCase(Locale.ROOT) + " borrados.");
                                })))
                .then(Commands.literal("set")
                        .then(Commands.argument("param", StringArgumentType.word()).suggests(PARAMS)
                                .then(Commands.argument("value", FloatArgumentType.floatArg(0f, 10f))
                                        .executes(ctx -> set(ctx, false))
                                        .then(Commands.argument("technique", StringArgumentType.word())
                                                .suggests(TECHNIQUES)
                                                .executes(ctx -> set(ctx, true)))))));
    }

    private static int set(CommandContext<CommandSourceStack> ctx, boolean perTechnique) {
        KiVfxTuning.Param p = KiVfxTuning.Param.byKey(StringArgumentType.getString(ctx, "param"));
        if (p == null) return fail(ctx, "Parámetro desconocido. /zkvfx list");
        float v = FloatArgumentType.getFloat(ctx, "value");
        if (!perTechnique) {
            KiVfxTuning.setGlobal(p, v);
            return say(ctx, p.key + " = " + v + " (global)");
        }
        if (!p.perTechnique) return fail(ctx, p.key + " es solo global.");
        KiTechniqueType t = technique(ctx);
        if (t == null) return 0;
        KiVfxTuning.setFor(t, p, v);
        return say(ctx, p.key + "[" + t.name().toLowerCase(Locale.ROOT) + "] = " + v);
    }

    /**
     * {@code /zkvfx blackflash [distancia] [lento]}: Black Flash completo delante de la cámara SIN tener que esperar al proc
     * (máx. 25 % por golpe perfecto con Ki Infuse). Reproduce lo que manda {@code BlackFlash.fx} en servidor: chispas rojas, sonido y el impacto en el mundo ({@code BlackFlashFx}: estrella, anillo y rayos). {@code lento}
     * frena el reloj de los efectos (2-20 veces) para poder ver la estrella y los rayos, que duran 0,18 y 0,45 s.
     */
    private static int candyBeam(CommandContext<CommandSourceStack> ctx, float distance, int slow) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        var look = mc.player.getLookAngle();
        var side = look.cross(new net.minecraft.world.phys.Vec3(0, 1, 0)).normalize();
        // Sale un poco por encima y a un lado de los ojos: de frente se vería como un punto.
        var from = mc.player.getEyePosition().add(look.scale(1.5)).add(side.scale(-1.5)).add(0, 0.4, 0);
        var to = mc.player.getEyePosition().add(look.scale(distance)).add(side.scale(1.5));
        mc.level.addEntity(com.hmc.zenkai.content.entity.technique.CandyBeamEntity.preview(mc.level, from, to, 0xFF6EBE, slow));
        return 1;
    }

    /** {@code /zkvfx presence}: fuerza la viñeta de presencia; sube y baja con su suavizado normal (~1 s / ~2 s). */
    private static int presence(CommandContext<CommandSourceStack> ctx, float level, float seconds) {
        com.hmc.zenkai.client.fx.PresenceVignette.debugForce(level, seconds);
        return say(ctx, "Viñeta de presencia a " + level + " durante " + seconds + " s.");
    }

    /** {@code /zkvfx sigcam}: plano de carga de la técnica durante {@code seconds} y luego 1,5 s de salida siguiendo un punto. */
    private static int capsule(CommandContext<CommandSourceStack> ctx, int radius, float slow) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return fail(ctx, "Sin mundo.");
        // Ancla = encima del bloque mirado (como una cápsula soltada ahí); sin bloque mirado, los pies del jugador.
        net.minecraft.core.BlockPos anchor = mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bh
                && bh.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? bh.getBlockPos().above() : mc.player.blockPosition();
        return capsuleAt(ctx, anchor, radius, slow);
    }

    /** También lo usa el puente (operación {@code capsule}, acción {@code replay}) con un ancla fija. */
    public static int capsuleAt(CommandContext<CommandSourceStack> ctx, net.minecraft.core.BlockPos anchor, int radius, float slow) {
        int n = com.hmc.zenkai.client.capsule.CapsuleRevealClient.startDebug(anchor, radius);
        if (n == 0) return ctx == null ? 0 : fail(ctx, "No hay bloques en la zona de radio " + radius + " sobre " + anchor.toShortString() + ".");
        if (slow > 1f) com.hmc.zenkai.client.fx.PostFx.slowMotion(slow, 4.0);
        return ctx == null ? n : say(ctx, n + " bloques"
                + (slow > 1f ? ", ×" + slow + " más lento" : "") + ". El servidor no se entera: si algo queda raro, recargar el chunk.");
    }

    private static int sigcam(CommandContext<CommandSourceStack> ctx, KiTechniqueType t, float seconds) {
        // El comando se ejecuta con el chat abierto, que cortaría el plano: se lanza en el siguiente tick, ya cerrado.
        net.minecraft.client.Minecraft.getInstance().tell(() ->
                com.hmc.zenkai.client.fx.SignatureCameraFx.debugPlay(t, seconds));
        return say(ctx, "Cámara de " + t.name().toLowerCase(Locale.ROOT) + ": " + seconds + " s de carga + 1,5 s de salida. "
                + "Mover el ratón la corta.");
    }

    private static int blackFlash(CommandContext<CommandSourceStack> ctx, float distance, float slow) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null) return fail(ctx, "Sin mundo.");
        net.minecraft.client.Camera cam = mc.gameRenderer.getMainCamera();
        net.minecraft.world.phys.Vec3 look = new net.minecraft.world.phys.Vec3(cam.getLookVector());
        net.minecraft.world.phys.Vec3 at = cam.getPosition().add(look.scale(distance));

        for (int i = 0; i < 26; i++) {
            mc.level.addParticle(com.hmc.zenkai.registry.ModParticles.blackFlashSpark(1.0f),
                    at.x + mc.level.random.nextGaussian() * 0.25, at.y + mc.level.random.nextGaussian() * 0.2,
                    at.z + mc.level.random.nextGaussian() * 0.25,
                    mc.level.random.nextGaussian() * 0.55, mc.level.random.nextGaussian() * 0.55,
                    mc.level.random.nextGaussian() * 0.55);
        }
        mc.level.playLocalSound(at.x, at.y, at.z, com.hmc.zenkai.registry.ModSounds.BLACK_FLASH.get(),
                net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 1.5f, false);

        // Primero la cámara lenta y luego el efecto: así arranca ya con el reloj frenado. 0,5 s de reloj = la vida de los rayos.
        if (slow > 1f) com.hmc.zenkai.client.fx.PostFx.slowMotion(slow, 0.5);
        com.hmc.zenkai.client.fx.ImpactFxClient.handle(new com.hmc.zenkai.feature.combat.ImpactFxPacket(at.x, at.y, at.z,
                2f, (byte) 0, com.hmc.zenkai.feature.combat.ImpactFxPacket.STYLE_BLACK_FLASH,
                (float) look.x, (float) look.y, (float) look.z));
        return say(ctx, String.format(Locale.ROOT, "Black Flash a %.1f bloques%s.", distance,
                slow > 1f ? String.format(Locale.ROOT, ", %.0f veces más lento", slow) : ""));
    }

    /**
     * {@code /zkvfx light [radio] [segundos] [distancia]}: luz de ki azul de prueba (la de un Kamehameha) fija delante de la
     * cámara, para ver la luz sobre el mundo (P4.8) de noche o en una cueva sin lanzar nada. No es un efecto breve: no lleva
     * cámara lenta.
     */
    private static int light(CommandContext<CommandSourceStack> ctx, float radius, float seconds, float distance) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null) return fail(ctx, "Sin mundo.");
        if (!com.hmc.zenkai.config.ClientConfig.fxKiLights()) return fail(ctx, "La opción «Luz del ki sobre el mundo» está apagada.");
        net.minecraft.client.Camera cam = mc.gameRenderer.getMainCamera();
        net.minecraft.world.phys.Vec3 at = cam.getPosition().add(new net.minecraft.world.phys.Vec3(cam.getLookVector()).scale(distance));
        com.hmc.zenkai.client.fx.KiLights.addTest(at, 0x6FB8FF, radius, 1.2f, seconds);
        return say(ctx, String.format(Locale.ROOT, "Luz de prueba: radio %.0f, %.0f s, a %.1f bloques.", radius, seconds, distance));
    }

    /**
     * {@code /zkvfx heat [nivel] [segundos]}: fuerza un calor mínimo (P4.5) durante unos segundos, para ver la refracción
     * alrededor de cualquier ki o aura sin cargar una Genki Dama. Continuo, no breve: sin cámara lenta.
     */
    private static int heat(CommandContext<CommandSourceStack> ctx, float level, float seconds) {
        if (!com.hmc.zenkai.config.ClientConfig.fxDistortion()) return fail(ctx, "La opción «Calor y refracción» está apagada.");
        com.hmc.zenkai.client.fx.KiLights.forceHeat(level, seconds);
        return say(ctx, String.format(Locale.ROOT, "Calor forzado a %.2f durante %.0f s (necesita ki o aura en pantalla y bloom).",
                level, seconds));
    }

    /** Punto de prueba: {@code distance} bloques delante de la cámara, bajado al suelo si lo hay a menos de 6 bloques. */
    private static net.minecraft.world.phys.Vec3 aheadOnGround(net.minecraft.client.Minecraft mc, float distance) {
        net.minecraft.client.Camera cam = mc.gameRenderer.getMainCamera();
        net.minecraft.world.phys.Vec3 look = new net.minecraft.world.phys.Vec3(cam.getLookVector().x(), 0, cam.getLookVector().z());
        if (look.lengthSqr() < 1e-6) look = new net.minecraft.world.phys.Vec3(0, 0, 1);
        net.minecraft.world.phys.Vec3 at = cam.getPosition().add(look.normalize().scale(distance));
        for (int dy = 0; dy < 6 && mc.level != null; dy++) {
            net.minecraft.core.BlockPos p = net.minecraft.core.BlockPos.containing(at.x, at.y - dy - 1, at.z);
            if (!mc.level.getBlockState(p).getCollisionShape(mc.level, p).isEmpty()) return new net.minecraft.world.phys.Vec3(at.x, p.getY() + 1.6, at.z);
        }
        return at;
    }

    /** Efectos con primitivas del servidor integrado (en un servidor remoto el cliente no tiene el datapack). */
    private static final SuggestionProvider<CommandSourceStack> PIXEL_EFFECTS = (ctx, b) ->
            SharedSuggestionProvider.suggest(com.hmc.zenkai.feature.technique.vfx.ZenkaiVfxRegistry.all().entrySet().stream()
                    .filter(en -> !en.getValue().primitives().isEmpty()).map(en -> en.getKey().toString()), b);

    /**
     * {@code /zkvfx pixel <efecto> [nivel] [distancia] [lento]}: dispara las primitivas pixeladas (P4.1) de un efecto, con el color
     * del aura propia. Las ancladas (carga del HEAVY_BLOW) salen en el propio jugador; las demás, delante de la cámara.
     * {@code lento} frena el reloj de los efectos (2-20 veces) durante 1,5 s de efecto. Solo en un mundo propio (lee el registro del
     * servidor integrado). Los argumentos van en un único texto: {@code /zkvfx pixel zenkai:physical_impact/combo_finisher 0 4 8}.
     */
    private static int pixel(CommandContext<CommandSourceStack> ctx, String raw) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return fail(ctx, "Sin mundo.");
        if (!com.hmc.zenkai.client.fx.PixelPrims.enabled()) return fail(ctx, "Las primitivas están apagadas (opción «Efectos pixelados de golpe» o calidad Apagada).");
        String[] parts = raw.trim().split("\\s+");
        var id = net.minecraft.resources.ResourceLocation.tryParse(parts[0]);
        var fx = id == null ? null : com.hmc.zenkai.feature.technique.vfx.ZenkaiVfxRegistry.get(id);
        if (fx == null || fx.primitives().isEmpty()) return fail(ctx, "Efecto sin primitivas (o mundo remoto): " + parts[0]);
        int level;
        float distance, slow;
        try {
            level = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            distance = parts.length > 2 ? Float.parseFloat(parts[2]) : 4f;
            slow = parts.length > 3 ? Math.max(1f, Math.min(20f, Float.parseFloat(parts[3]))) : 1f;
        } catch (NumberFormatException ex) {
            return fail(ctx, "Uso: /zkvfx pixel <efecto> [nivel] [distancia] [lento]");
        }
        net.minecraft.client.Camera cam = mc.gameRenderer.getMainCamera();
        net.minecraft.world.phys.Vec3 look = new net.minecraft.world.phys.Vec3(cam.getLookVector());
        net.minecraft.world.phys.Vec3 at = cam.getPosition().add(look.scale(distance));
        if (slow > 1f) com.hmc.zenkai.client.fx.PostFx.slowMotion(slow, 1.5);
        com.hmc.zenkai.client.fx.PixelPrims.spawn(fx.primitives(), at.x, at.y, at.z, (float) look.x, (float) look.y,
                (float) look.z, com.hmc.zenkai.feature.aura.AuraColors.resolve(mc.player), mc.player.getId(), level);
        return say(ctx, String.format(Locale.ROOT, "%s nivel %d%s (%d primitivas vivas).", id, level,
                slow > 1f ? String.format(Locale.ROOT, ", %.0f veces más lento", slow) : "",
                com.hmc.zenkai.client.fx.PixelPrims.liveCount()));
    }

    /**
     * {@code /zkvfx smoke burst [radio] [distancia] [lento]}: detonación de humo y polvo (P4.9) delante de la cámara, sin lanzar
     * nada. {@code lento} frena el reloj de los efectos (del que cuelga la simulación del humo) durante 3 s de efecto.
     */
    private static int smokeBurst(CommandContext<CommandSourceStack> ctx, float radius, float distance, float slow) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null) return fail(ctx, "Sin mundo.");
        if (!com.hmc.zenkai.client.fx.KiSmoke.enabled()) return fail(ctx, "El humo propio está apagado (opción «Humo y polvo» o calidad Apagada).");
        if (slow > 1f) com.hmc.zenkai.client.fx.PostFx.slowMotion(slow, 3.0);
        com.hmc.zenkai.client.fx.KiSmoke.burst(aheadOnGround(mc, distance), radius);
        return say(ctx, String.format(Locale.ROOT, "Humo: radio %.0f a %.0f bloques%s (%d nubes vivas).", radius, distance,
                slow > 1f ? String.format(Locale.ROOT, ", %.0f veces más lento", slow) : "",
                com.hmc.zenkai.client.fx.KiSmoke.alive()));
    }

    /**
     * {@code /zkvfx embers [lento]}: frena el reloj de los efectos (del que cuelga la simulación del humo y de las brasas) durante
     * 4 s de efecto, para ver las brasas y la ceniza del aura (P4.10) subir. Muñecos con brasas:
     * {@code /zenkaiaura dummies beast ssj3 ssj4 ikari oozaru}.
     */
    private static int embers(CommandContext<CommandSourceStack> ctx, float slow) {
        if (!com.hmc.zenkai.client.fx.KiSmoke.enabled()) return fail(ctx, "El humo propio está apagado (opción «Humo y polvo» o calidad Apagada).");
        if (!com.hmc.zenkai.config.ClientConfig.fxAuraEmbers()) return fail(ctx, "Las brasas del aura están apagadas (opción «Brasas del aura»).");
        if (slow > 1f) com.hmc.zenkai.client.fx.PostFx.slowMotion(slow, 4.0);
        return say(ctx, String.format(Locale.ROOT, "Brasas del aura: %.0f veces más lento durante 4 s de efecto (%d nubes vivas).",
                slow, com.hmc.zenkai.client.fx.KiSmoke.alive()));
    }

    /** {@code /zkvfx smoke hold <n> [legacy]}: el banco de 200 partículas. Sin {@code legacy}, humo propio; con él, partículas vainilla. */
    private static int smokeHold(CommandContext<CommandSourceStack> ctx, boolean legacy) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null) return fail(ctx, "Sin mundo.");
        int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "count");
        net.minecraft.world.phys.Vec3 at = aheadOnGround(mc, 8f);
        com.hmc.zenkai.client.fx.KiSmoke.hold(legacy ? 0 : n, legacy ? null : at);
        com.hmc.zenkai.client.fx.KiSmoke.holdLegacy(legacy ? n : 0, legacy ? at : null);
        return say(ctx, n + (legacy ? " partículas vainilla" : " nubes propias") + " mantenidas a 8 bloques.");
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        for (KiVfxTuning.Param p : KiVfxTuning.Param.values()) {
            float v = KiVfxTuning.get(p, (KiTechniqueType) null);
            String mark = v != p.def ? " *" : "";
            say(ctx, String.format(Locale.ROOT, "%s = %.3f%s%s — %s", p.key, v, mark,
                    p.perTechnique ? " [por técnica]" : "", p.help));
        }
        return 1;
    }

    private static int dump(CommandContext<CommandSourceStack> ctx) {
        String d = KiVfxTuning.dump();
        Zenkai.LOGGER.info("[Zenkai KiVfxTuning] dump:\n{}", d);
        for (String line : d.split("\n")) say(ctx, line);
        return 1;
    }

    private static KiTechniqueType technique(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "technique");
        for (KiTechniqueType t : KiTechniqueType.values()) {
            if (t.name().equalsIgnoreCase(name)) return t;
        }
        fail(ctx, "Técnica desconocida: " + name);
        return null;
    }

    private static int say(CommandContext<CommandSourceStack> ctx, String msg) {
        ctx.getSource().sendSuccess(() -> Component.literal("[zkvfx] " + msg), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String msg) {
        ctx.getSource().sendFailure(Component.literal("[zkvfx] " + msg));
        return 0;
    }

    private static int candyTurn(float slow) {
        var looked = net.minecraft.client.Minecraft.getInstance().crosshairPickEntity;
        if (looked != null) com.hmc.zenkai.client.fx.CandyTurnFx.start(looked.getId(),
                com.hmc.zenkai.feature.race.MajinCandyBeam.TURN_TICKS, slow);
        return looked == null ? 0 : 1;
    }
}
