package com.hmc.zenkai.client.dev;

import com.hmc.zenkai.util.DevPaths;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.screens.*;
import com.hmc.zenkai.client.gui.screens.skilltree.SkillTreeScreen;
import com.hmc.zenkai.client.gui.screens.skilltree.SkillsTreeScreen;
import com.hmc.zenkai.client.gui.screens.wishes.*;
import com.hmc.zenkai.client.gui.wheel.WheelMenu;
import com.hmc.zenkai.client.gui.wheel.WheelScreen;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.network.OpenMasterPayload;
import com.hmc.zenkai.registry.ModItems;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * HERRAMIENTA DE DESARROLLO: una captura de CADA pantalla del mod (auditoría de diseño/paleta), mismo patrón que
 * SkillTreeShots. Solo se activa si existe {@code <run>/zenkai_screenshots.txt}; su primera línea es la CARPETA del
 * mundo que se abre (usar una COPIA: cambia raza y TP del jugador). Salida en {@code zenkai_screenshots/}; al
 * terminar escribe done.txt y cierra el juego.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ScreenShots {
    private ScreenShots() {}

    private static final int WAIT_LOAD = 160, WAIT = 25;

    private static Boolean enabled;
    private static String world;
    /** 2ª línea del trigger: «wishes» = solo las pantallas de deseos de Shenlong. */
    private static String mode = "";
    private static boolean opened;
    private static int ticks, step, wait;
    private static final List<Runnable> PLAN = new ArrayList<>();

    private static boolean enabled(Minecraft mc) {
        if (enabled == null) {
            enabled = false;
            if (FMLEnvironment.production) return false;
            File trigger = new File(mc.gameDirectory, "zenkai_screenshots.txt");
            if (trigger.isFile()) {
                try {
                    world = Files.readAllLines(trigger.toPath()).get(0).trim();
                    var lines = Files.readAllLines(trigger.toPath());
                    if (lines.size() > 1) mode = lines.get(1).trim();
                    enabled = !world.isEmpty();
                } catch (Exception ignored) {}
            }
        }
        return enabled;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled(mc)) return;
        if (mc.level == null || mc.player == null) {
            if (!opened && mc.screen instanceof TitleScreen) {
                capture(mc, "00_vanilla_title");
                opened = true;
                mc.getWindow().setWindowed(1600, 900);
                if (world.startsWith("new:")) createFreshWorld(mc, world.substring(4));
                else mc.createWorldOpenFlows().openWorld(world, () -> {});
            }
            return;
        }
        mc.options.pauseOnLostFocus = false;
        if (++ticks < WAIT_LOAD) return;
        if (PLAN.isEmpty() && step == 0) buildPlan(mc);
        if (!Float.isNaN(bodyTurn)) mc.player.yBodyRot = mc.player.yBodyRotO = mc.player.yHeadRot = mc.player.yHeadRotO = bodyTurn;
        if (wait > 0) { wait--; return; }
        if (step < PLAN.size()) {
            try { PLAN.get(step++).run(); }
            catch (Throwable ex) { Zenkai.LOGGER.warn("ScreenShots: paso {} falló", step - 1, ex); }
            return;
        }
        try { Files.writeString(out(mc).toPath().resolve("done.txt"), "ok"); } catch (Exception ignored) {}
        enabled = false;
        mc.stop();
    }

    /** Giro del cuerpo sostenido mientras la cámara mira al sur (NaN = libre). */
    private static float bodyTurn = Float.NaN;

    private static File out(Minecraft mc) {
        File d = new File(mc.gameDirectory, "zenkai_screenshots");
        d.mkdirs();
        return d;
    }

    private static void capture(Minecraft mc, String name) {
        try (NativeImage shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            shot.writeToFile(new File(out(mc), name + ".png"));
        } catch (Exception ex) {
            Zenkai.LOGGER.warn("ScreenShots: no se pudo capturar {}", name, ex);
        }
    }

    /** Abre la pantalla, espera y captura; si construirla revienta lo deja en el log y sigue con la siguiente. */
    private static void shot(Minecraft mc, String name, Supplier<Screen> s) { shot(mc, name, s, WAIT); }

    /** Igual, con espera propia: las pantallas con fundido de entrada (skill trees) necesitan más de 25 ticks. */
    private static void shot(Minecraft mc, String name, Supplier<Screen> s, int settle) {
        PLAN.add(() -> {
            try { mc.setScreen(s.get()); }
            catch (Throwable ex) { Zenkai.LOGGER.warn("ScreenShots: {} no se pudo abrir", name, ex); mc.setScreen(null); }
            wait = settle;
        });
        PLAN.add(() -> { capture(mc, name); mc.setScreen(null); wait = 5; });
    }

    private static void setup(Minecraft mc, Race race) {
        mc.setScreen(null);
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var sp = server.getPlayerList().getPlayers().get(0);
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            att.setRace(race);
            att.setRaceChosen(true);
            att.skills().clear();
            com.hmc.zenkai.feature.skilltree.FormAccess.grantChain(att, 2, false);
            att.skills().setLevel("ki_sense", 3);
            att.skills().setLevel("fly", 2);
            att.skills().setLevel("run", 4);
            att.skills().setLevel("meditation", 5);
            att.markMasterMet("kami");
            att.markMasterMet("korin");
            att.addTP(60000 - att.getTP());
            att.refreshSkillTree();
            PlayerLifeCycle.sync(sp);
        });
    }

    /** Mundo superplano nuevo en creativo: limpio, sin entidades de pruebas anteriores y con sitio para colocar bloques. */
    private static void createFreshWorld(Minecraft mc, String name) {
        var settings = new net.minecraft.world.level.LevelSettings(name, net.minecraft.world.level.GameType.CREATIVE, false,
                net.minecraft.world.Difficulty.PEACEFUL, true, new net.minecraft.world.level.GameRules(),
                net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
        var options = new net.minecraft.world.level.levelgen.WorldOptions(1234L, "favors".equals(mode) || "travel".equals(mode) || "radar".equals(mode), false);   // con estructuras solo donde se buscan
        mc.createWorldOpenFlows().createFreshLevel(name, settings, options, access -> access
                .registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                .getHolderOrThrow("travel".equals(mode) || "radar".equals(mode) ? net.minecraft.world.level.levelgen.presets.WorldPresets.NORMAL
                        : net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)
                .value().createWorldDimensions(), mc.screen);
    }

    /** Pantallas de contenedor: se colocan los bloques delante del jugador y se abren como lo haría el clic derecho. */
    private static void containersPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        containerShot(mc, "80_upgrade_bench", com.hmc.zenkai.registry.ModBlocks.UPGRADE_BENCH.get());
        containerShot(mc, "81_energy_generator", com.hmc.zenkai.registry.ModBlocks.ENERGY_GENERATOR.get());
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                sp.openMenu(new net.minecraft.world.SimpleMenuProvider(
                        (id, inv, ply) -> new com.hmc.zenkai.client.gui.menu.StackWishMenu(id, inv),
                        net.minecraft.network.chat.Component.translatable("screen.zenkai.option.stack")));
            });
            wait = 40;
        });
        PLAN.add(() -> { capture(mc, "82_wish_stack"); mc.setScreen(null); wait = 5; });
    }

    /** Entidad de frente, sin perspectiva, a tamaño grande y sobre un fondo magenta liso. */
    private static final class HeadShot extends net.minecraft.client.gui.screens.Screen {
        private final net.minecraft.world.entity.LivingEntity who;

        HeadShot(net.minecraft.world.entity.LivingEntity who) {
            super(net.minecraft.network.chat.Component.empty());
            this.who = who;
        }

        @Override
        public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {
            g.fill(0, 0, width, height, 0xFFFF00FF);
        }

        @Override
        public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {
            super.render(g, mx, my, pt);
            float body = who.yBodyRot, bodyO = who.yBodyRotO, yaw = who.getYRot(), pitch = who.getXRot(), head = who.yHeadRot, headO = who.yHeadRotO;
            who.yBodyRot = who.yBodyRotO = who.yHeadRot = who.yHeadRotO = 180f;
            who.setYRot(180f);
            who.setXRot(0f);
            float scale = height * 0.8f;     // la cabeza ocupa casi la mitad del alto
            net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, width / 2f, height * 0.75f, scale,
                    new org.joml.Vector3f(0f, 1.4f, 0f), new org.joml.Quaternionf().rotateZ((float) Math.PI), null, who);
            who.yBodyRot = body;
            who.yBodyRotO = bodyO;
            who.setYRot(yaw);
            who.setXRot(pitch);
            who.yHeadRot = head;
            who.yHeadRotO = headO;
        }
    }

    /** Yemma en su palacio de verdad (modo «yemma», mundo «new:»): con su mesa de bloques, trabajando, hablando y con los dos gestos. */
    private static void yemmaPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); mc.options.hideGui = true; wait = WAIT * 2; });
        java.util.function.BiConsumer<String, float[]> from = (name, v) -> {
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    var ow = sp.server.getLevel(com.hmc.zenkai.registry.ModDimensions.OTHERWORLD_LEVEL);
                    if (ow == null) return;
                    var base = com.hmc.zenkai.feature.player.OtherworldManager.OTHERWORLD_SPAWN;
                    sp.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                    sp.getAbilities().flying = true;
                    sp.onUpdateAbilities();
                    double x = base.getX() + 0.5 + v[0], y = base.getY() + v[1], z = base.getZ() + 50.5 + v[2];
                    double dx = -v[0], dy = v[3] - v[1] - 1.62, dz = -v[2];
                    sp.teleportTo(ow, x, y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
                });
                wait = name == null ? 400 : 40;
            });
            if (name != null) PLAN.add(() -> { capture(mc, name); wait = 2; });
        };
        // {x, y, z respecto a sus pies, altura a la que se mira}
        from.accept(null, new float[]{0, 4, -14, 6});
        from.accept("YE_frente", new float[]{0, 5, -12, 6});
        from.accept("YE_suelo", new float[]{1, 0, -8, 7});
        from.accept("YE_mesa", new float[]{-5, 9, -7, 5.5f});
        from.accept("YE_lado", new float[]{11, 7, -2, 5.5f});
        from.accept("YE_espalda", new float[]{6, 10, 8, 6});
        from.accept("YE_cara", new float[]{1.5f, 7, -6.5f, 8.5f});
        from.accept("YE_cerca", new float[]{0, 5, -7, 7});
        java.util.function.Consumer<java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, com.hmc.zenkai.content.entity.otherworld.YemmaEntity>> yemma = act ->
                onServer(mc, sp -> {
                    var all = sp.serverLevel().getEntitiesOfClass(com.hmc.zenkai.content.entity.otherworld.YemmaEntity.class, sp.getBoundingBox().inflate(24));
                    Zenkai.LOGGER.info("[yemma] encontrados={} {}", all.size(), all.stream().map(e -> e.position() + " yaw " + e.getYRot()).toList());
                    if (!all.isEmpty()) act.accept(sp, all.getFirst());
                });
        PLAN.add(() -> { yemma.accept((sp, y) -> y.interact(sp, net.minecraft.world.InteractionHand.MAIN_HAND)); wait = 1; });
        for (int i = 0; i < 7; i++) { int n = i; PLAN.add(() -> { capture(mc, "YE_golpe_" + n); wait = 4; }); }
        PLAN.add(() -> { wait = 60; });
        PLAN.add(() -> { capture(mc, "YE_charla"); mc.setScreen(null); wait = 30; });
        PLAN.add(() -> { yemma.accept((sp, y) -> Zenkai.LOGGER.info("[yemma] tras cerrar atiende={}", y.isListening())); wait = 2; });
        // Muerto y esperando: el diálogo de dos botones y la pantalla de servicios, con lo permanente a medias y completo.
        PLAN.add(() -> { yemma.accept((sp, y) -> {
            var att = PlayerStatsAttachment.get(sp);
            att.setInOtherworld(true);
            att.setOtherworldSince(sp.level().getGameTime() - 1100);
            att.flags().setSoulBalance(4);
            att.flags().setHfilRegions(3);
            att.flags().setYemmaMeritSouls(1);
            sp.getInventory().add(new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.SOUL.get(), 2));
            com.hmc.zenkai.feature.player.PlayerLifeCycle.sync(sp);
            y.interact(sp, net.minecraft.world.InteractionHand.MAIN_HAND);
        }); mc.options.hideGui = false; wait = 80; });
        PLAN.add(() -> { capture(mc, "YE_dialogo_espera"); mc.setScreen(null); wait = 10; });
        PLAN.add(() -> { yemma.accept((sp, y) -> y.onDialogueChoice(sp, "services")); wait = 20; });
        PLAN.add(() -> { capture(mc, "YE_servicios"); wait = 5; });
        PLAN.add(() -> { yemma.accept((sp, y) -> { y.onDialogueChoice(sp, "merit"); y.onDialogueChoice(sp, "merit"); }); wait = 20; });
        PLAN.add(() -> { capture(mc, "YE_servicios_completo"); mc.setScreen(null); mc.options.hideGui = true; wait = 10; });
        PLAN.add(() -> { yemma.accept((sp, y) -> {
            var att = PlayerStatsAttachment.get(sp);
            att.setInOtherworld(true);
            att.setOtherworldSince(sp.level().getGameTime() - com.hmc.zenkai.feature.player.OtherworldManager.reviveDelayTicks() - 1);
            y.onDialogueChoice(sp, "revive");
        }); wait = 1; });
        for (int i = 0; i < 7; i++) { int n = i; PLAN.add(() -> { capture(mc, "YE_sello_" + n); wait = 4; }); }
        PLAN.add(() -> { onServer(mc, sp -> Zenkai.LOGGER.info("[yemma] tras el sello: {} muerto={}", sp.level().dimension().location(),
                PlayerStatsAttachment.get(sp).isInOtherworld())); mc.options.hideGui = false; wait = 20; });
    }

    /** Gurú (modo «guru», con mundo «new:»): su trono de frente, en diagonal, de perfil y de espalda, con la IA puesta (el cuerpo no debe
     *  girar y la cabeza sí), y su diálogo abierto por el clic real. */
    private static void guruPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final double[] at = new double[3];
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.serverLevel().setDayTime(6000);
                var g = com.hmc.zenkai.registry.ModEntities.GURU.get().create(sp.serverLevel());
                if (g == null) return;
                at[0] = sp.getX(); at[1] = sp.getY(); at[2] = sp.getZ() + 12;
                g.moveTo(at[0], at[1], at[2], 180f, 0f);
                sp.serverLevel().addFreshEntity(g);
            });
            wait = 30;
        });
        // {ángulo alrededor del trono, distancia, altura de los pies}; 0 = de frente.
        for (float[] v : new float[][]{{0, 7, 0}, {40, 7, 2}, {-40, 7, 2}, {90, 8, 1}, {180, 8, 2}, {0, 4.5f, 3}}) {
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    double a = Math.toRadians(v[0]);
                    double x = at[0] + Math.sin(a) * v[1], z = at[2] - Math.cos(a) * v[1], y = at[1] + v[2];
                    sp.getAbilities().flying = v[2] > 0;
                    sp.onUpdateAbilities();
                    double dx = at[0] - x, dz = at[2] - z, dy = at[1] + (v[1] < 5 ? 4.0 : 2.4) - (y + 1.62);
                    sp.teleportTo(sp.serverLevel(), x, y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)),
                            (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
                });
                wait = 45;
            });
            PLAN.add(() -> { capture(mc, "GU_" + (int) v[0] + "_" + (int) v[1]); wait = 2; });
        }
        PLAN.add(() -> {
            onServer(mc, sp -> sp.serverLevel().getEntitiesOfClass(com.hmc.zenkai.content.entity.namek.GuruEntity.class,
                    sp.getBoundingBox().inflate(16)).stream().findFirst()
                    .ifPresent(g -> g.interact(sp, net.minecraft.world.InteractionHand.MAIN_HAND)));
            wait = 90;
        });
        PLAN.add(() -> { capture(mc, "GU_dialogue"); mc.setScreen(null); wait = 2; });
        // Su casa con la plantilla real: el marcador del NBT tiene que hacerlo aparecer sentado en el estrado.
        final BlockPos[] home = new BlockPos[1];
        PLAN.add(() -> {
            onServer(mc, sp -> {
                home[0] = BlockPos.containing(at[0] + 40, at[1], at[2]);
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                sp.teleportTo(sp.serverLevel(), home[0].getX() + 16.5, home[0].getY() + 64, home[0].getZ() + 22.5, 180f, 0f);
                sp.serverLevel().getStructureManager().getOrCreate(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_guru_house"))
                        .placeInWorld(sp.serverLevel(), home[0], home[0],
                                new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setKnownShape(true),
                                sp.getRandom(), 2);
            });
            wait = 260;
        });
        for (float[] v : new float[][]{{16.5f, 63.2f, 23.5f, 180, -8}, {21.5f, 64, 21.5f, 140, 0},
                {16.5f, 67.5f, 12.5f, 0, 25}, {9.5f, 63.5f, 17.5f, 90, 18}, {23, 63.5f, 17.5f, -90, 18}, {16.5f, 63.2f, 22, 179, -45}}) {
            PLAN.add(() -> {
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), home[0].getX() + v[0], home[0].getY() + v[1], home[0].getZ() + v[2], v[3], v[4]));
                wait = 30;
            });
            PLAN.add(() -> { capture(mc, "GU_house_" + (int) v[3]); wait = 2; });
        }
    }

    /** Interiores de la aldea namek (modo «interiors», con mundo «new:»): cada casa derivada, leída del proyecto, y al lado su versión
     *  anterior si está en el banco. Vistas {x, y de los pies, z, yaw, pitch} en coordenadas de la pieza. */
    private static void interiorsPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        PLAN.add(() -> onServer(mc, sp -> {
            sp.serverLevel().setDayTime(6000);
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
        }));
        final java.util.Map<String, float[][]> views = new java.util.LinkedHashMap<>();
        views.put("house_small", new float[][]{{5.5f, 1.2f, 9f, 180, 12}, {2.6f, 2.4f, 2.8f, -45, 30}, {5.5f, 1.2f, 8.5f, 180, -30}});
        views.put("house_large", new float[][]{{5.5f, 1.2f, 13f, 180, -8}, {8.6f, 1.6f, 7.5f, -150, 18}, {8.5f, 2.2f, 7.5f, 50, 15}});
        views.put("house_elder", new float[][]{{8.5f, 1.2f, 14.5f, 180, -15}, {8.5f, 2.5f, 5.6f, 0, 20}, {10f, 1.6f, 11.4f, -50, 25}});
        views.put("hall", new float[][]{{9.5f, 1.2f, 16.5f, 180, -15}, {9.5f, 3.2f, 5.6f, 0, 20}, {13f, 3f, 14f, 135, 12}});
        final BlockPos[] at = new BlockPos[1];
        int slot = 0;
        for (String[] version : new String[][]{{"antes", DevPaths.banco(mc.gameDirectory.toPath().toAbsolutePath().normalize().getParent())
                        .resolve("activo/aldea-interiores/antes/village/namek").toAbsolutePath() + "/"},
                {"ahora", "../src/main/resources/data/zenkai/structure/village/namek/"}}) {
            for (var house : views.entrySet()) {
                final java.nio.file.Path file = mc.gameDirectory.toPath().resolve(version[1] + house.getKey() + ".nbt");
                if (!java.nio.file.Files.exists(file)) continue;
                final int offset = 40 * ++slot;
                PLAN.add(() -> {
                    onServer(mc, sp -> {
                        at[0] = new BlockPos(offset, sp.serverLevel().getMinBuildHeight() + 3, 40);
                        sp.teleportTo(sp.serverLevel(), offset + 8, at[0].getY() + 25, 48, 180f, 0f);
                        try {
                            var tag = net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                            sp.serverLevel().getStructureManager().readStructure(tag).placeInWorld(sp.serverLevel(), at[0], at[0],
                                    new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setKnownShape(true),
                                    sp.getRandom(), 2);
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    });
                    wait = 40;
                });
                int n = 0;
                for (float[] v : house.getValue()) {
                    final String shot = "IN_" + house.getKey() + "_" + n++ + "_" + version[0];
                    PLAN.add(() -> {
                        onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() + v[0], at[0].getY() + v[1], at[0].getZ() + v[2], v[3], v[4]));
                        wait = 25;
                    });
                    PLAN.add(() -> { capture(mc, shot); wait = 2; });
                }
            }
        }
    }

    /** Pone a un NPC con transformación en su primera fase, por el mismo camino que la pelea. */
    private static void monsterForm(net.minecraft.world.entity.Entity e) {
        if (!(e instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob mob)) return;
        var stats = com.hmc.zenkai.feature.combat.ZenkaiStats.entityStats(mob);
        var def = mob.statDef();
        if (stats != null && def != null && !def.transformations().isEmpty()) stats.advanceStage(def, mob, def.transformations().get(0));
    }

    /**
     * Maestros (modo «masters», con mundo «new:»): los doce y los NPC de combate en el mundo, uno a uno y de frente, y la
     * pantalla de cada maestro abierta por el camino real (el servidor manda sus servicios), con una captura por pestaña.
     */
    private static void mastersPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        PLAN.add(() -> onServer(mc, sp -> sp.serverLevel().setDayTime(6000)));
        final net.minecraft.world.entity.Entity[] now = new net.minecraft.world.entity.Entity[1];
        // «masters goku,nail» captura solo esos, sin el árbol del final.
        String[] only = mode.startsWith("masters ") ? mode.substring(8).trim().split(",") : null;
        for (String id : only != null ? only : new String[]{"roshi", "goku", "vegeta", "freezer", "piccolo", "cell", "babidi", "kami", "korin", "kaio", "toribot",
                "bills", "whis", "red_ogre", "blue_ogre", "angel", "saibaman", "shadow_clone",
                "zarbon", "zarbon_monster", "dodoria", "cui", "frieza_soldier", "frieza_scout", "guldo", "recoome", "burter", "jeice", "ginyu", "nail", "yemma"}) {
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (now[0] != null) now[0].discard();
                    var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, id.replace("_monster", "").split("\\+")[0]));
                    var e = type.create(sp.serverLevel());
                    if (e == null) return;
                    sp.teleportTo(sp.serverLevel(), sp.getX(), sp.getY(), sp.getZ(), 0f, 8f);
                    e.moveTo(sp.getX() - 0.6, sp.getY(), sp.getZ() + (id.equals("yemma") ? 14 : 3.2), 155f, 0f);
                    e.setYBodyRot(155f);
                    e.setYHeadRot(155f);
                    if (e instanceof net.minecraft.world.entity.Mob m) m.setNoAi(true);
                    sp.serverLevel().addFreshEntity(e);
                    now[0] = e;
                    if (id.endsWith("_monster")) monsterForm(e);
                    // «frieza_soldier+red»: con esa piel; type.create no pasa por finalizeSpawn y saldría siempre la primera.
                    if (id.equals("piccolo+bare") && e instanceof com.hmc.zenkai.content.entity.master.PiccoloEntity p) p.setBare(24000);
                    if (id.contains("+") && e instanceof com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity f) f.setSkin(id.substring(id.indexOf('+') + 1));
                });
                wait = 30;
            });
            PLAN.add(() -> { capture(mc, "MA_" + id); wait = 2; });
            // De espaldas y de los dos perfiles los calcados de una hoja: ahí se ve si quedó pintado algo que tapaba la pieza.
            if (java.util.Set.of("yemma", "piccolo", "freezer", "cell", "babidi", "zarbon", "zarbon_monster", "dodoria", "cui", "frieza_soldier", "frieza_scout", "guldo", "recoome", "burter", "jeice", "ginyu", "nail").contains(id.split("\\+")[0])) for (float turn : new float[]{-25f, 80f, 230f}) {
                PLAN.add(() -> {
                    onServer(mc, sp -> {
                        if (now[0] == null) return;
                        now[0].setYRot(turn);
                        now[0].setYBodyRot(turn);
                        now[0].setYHeadRot(turn);
                    });
                    wait = 25;
                });
                PLAN.add(() -> { capture(mc, "MT_" + id + "_" + (int) turn); wait = 2; });
            }
            // El parpadeo no sale en una foto al azar: con «masters …» se espera a que toque (un ciclo entero como mucho).
            if (only != null) {
                final int[] seen = new int[1];
                PLAN.add(() -> {
                    onServer(mc, sp -> {
                        if (now[0] == null) return;
                        now[0].setYRot(155f);
                        now[0].setYBodyRot(155f);
                        now[0].setYHeadRot(155f);
                    });
                    wait = 25;
                });
                for (int i = 0; i < 260; i++) PLAN.add(() -> {
                    // La foto coge el último fotograma pintado: dos ticks después de empezar, con los ojos ya cerrados en pantalla.
                    if (seen[0] > 2 || now[0] == null) return;
                    if (com.hmc.zenkai.client.face.FaceExpression.blinking(now[0].getId(), 0f)) {
                        if (++seen[0] == 3) capture(mc, "MB_" + id);
                    } else seen[0] = 0;
                });
            }
            // Los que pelean: una patada y la marcha de perfil, con lo que cuelga (faldón, capa, melena) en movimiento.
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (!(now[0] instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob m)) return;
                    m.setYRot(120f);
                    m.setYBodyRot(120f);
                    m.setYHeadRot(120f);
                    m.triggerAnim(com.hmc.zenkai.content.entity.ZenkaiDefaultMob.MELEE_CONTROLLER, "kick");
                });
                wait = 7;
            });
            PLAN.add(() -> { if (now[0] instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob) capture(mc, "MK_" + id); wait = 15; });
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (!(now[0] instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob m)) return;
                    m.moveTo(sp.getX() - 4, sp.getY(), sp.getZ() + 4, -90f, 0f);
                    m.setNoAi(false);
                });
                wait = 8;   // recién encendida la IA aún no «toca suelo» y no aceptaría la ruta
            });
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (now[0] instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob m)
                        m.getNavigation().moveTo(sp.getX() + 6, sp.getY(), sp.getZ() + 4, 1.0);
                });
                wait = 14;
            });
            for (int f = 0; f < 3; f++) {
                final int n = f;
                PLAN.add(() -> { if (now[0] instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob) capture(mc, "MW_" + id + "_" + n); wait = 4; });
            }
            // Cabeza de frente sobre magenta: de aquí salen los retratos de los maestros sin modelo propio (cuerpo de jugador).
            PLAN.add(() -> {
                var found = mc.level == null || mc.player == null ? null : mc.level.getEntitiesOfClass(com.hmc.zenkai.content.entity.ZenkaiMasterEntity.class,
                        mc.player.getBoundingBox().inflate(8)).stream().filter(m -> m.masterId().equals(id.split("\\+")[0])).findFirst().orElse(null);
                if (found != null) mc.setScreen(new HeadShot(found));
                wait = 6;
            });
            PLAN.add(() -> { if (mc.screen instanceof HeadShot) { capture(mc, "MR_" + id); mc.setScreen(null); } wait = 2; });
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (now[0] instanceof com.hmc.zenkai.content.entity.ZenkaiMasterEntity m) {
                        PlayerStatsAttachment.get(sp).markMasterMet(m.masterId());
                        m.onDialogueChoice(sp, "learn");
                    }
                });
                wait = 25;
            });
            for (int t = 0; t < 3; t++) {
                final int tab = t;
                PLAN.add(() -> { if (mc.screen instanceof MasterScreen ms) ms.selectTab(tab); wait = 8; });
                PLAN.add(() -> { if (mc.screen instanceof MasterScreen) capture(mc, "MB_" + id + "_" + tab); wait = 2; });
            }
            PLAN.add(() -> { mc.setScreen(null); wait = 3; });
        }
        if (only != null) return;
        // El árbol de skills con los doce maestros.
        shot(mc, "MC_skills_tree", com.hmc.zenkai.client.gui.screens.skilltree.SkillsTreeScreen::new, 80);
    }

    /** Coloca el ratón en un punto de la GUI (sin foco, mover el cursor del sistema no cuenta: va por reflexión). */
    private static void hoverGui(Minecraft mc, double x, double y) {
        double k = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        try {
            var fx = net.minecraft.client.MouseHandler.class.getDeclaredField("xpos");
            var fy = net.minecraft.client.MouseHandler.class.getDeclaredField("ypos");
            fx.setAccessible(true);
            fy.setAccessible(true);
            fx.setDouble(mc.mouseHandler, x * k);
            fy.setDouble(mc.mouseHandler, y * k);
        } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: hover", ex); }
    }

    /**
     * Modo «travel»: visita de verdad Kame House, la torre de Kami y la casa de Gurú SIN la skill, luego la concede, abre el
     * menú y viaja por los paquetes reales. Lo que se guarda y adónde se llega queda en el log como «[travel]».
     */
    private static void travelPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        var namek = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek"));
        for (String id : new String[]{"kame_house", "kami_palace", "namek_guru_house"}) {
            PLAN.add(() -> { onServer(mc, sp -> {
                var level = id.startsWith("namek") ? sp.server.getLevel(namek) : sp.server.overworld();
                var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE,
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, id));
                var holder = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getHolderOrThrow(key);
                var search = new com.hmc.zenkai.feature.master.KaioStructures.Search(level, holder, BlockPos.ZERO, key.location(), -1);
                while (!search.advance()) { }
                BlockPos hit = search.found();
                if (hit == null) { Zenkai.LOGGER.info("[travel] {} no aparece", id); return; }
                var chunk = level.getChunk(hit.getX() >> 4, hit.getZ() >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS);
                var box = chunk.getStartForStructure(holder.value()).getBoundingBox();
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                sp.teleportTo(level, box.getCenter().getX() + 0.5, box.maxY() + 3, box.getCenter().getZ() + 0.5, 0, 60);
                Zenkai.LOGGER.info("[travel] {} en {}", id, box);
            }); wait = 200; });
            PLAN.add(() -> { onServer(mc, sp -> {
                var att = com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment.get(sp);
                Zenkai.LOGGER.info("[travel] sin skill tras {}: descubiertos {} puntos {} kame {} kami {} karin {} guru {}", id,
                        att.discoveredIdsView(), att.waypointIdsView(), att.getWaypoint("kame_house"), att.getWaypoint("kami_palace"),
                        att.getWaypoint("korin_tower"), att.getWaypoint("grand_elder"));
            }); wait = 5; });
        }
        PLAN.add(() -> { onServer(mc, sp -> {
            var att = PlayerStatsAttachment.get(sp);
            att.skills().setLevel("instant_transmission", 10);
            PlayerLifeCycle.sync(sp);
        }); wait = 20; });
        for (int[] rows : new int[][]{{}, {0}, {1}}) {   // planetas, Tierra, Namek
            PLAN.add(() -> { mc.setScreen(new com.hmc.zenkai.client.gui.screens.InstantTransmissionMenuScreen()); hoverGui(mc, 2, 2); wait = 8; });
            for (int row : rows) PLAN.add(() -> {
                try {
                    var m = com.hmc.zenkai.client.gui.screens.InstantTransmissionMenuScreen.class.getDeclaredMethod("rowTop", int.class);
                    m.setAccessible(true);
                    mc.screen.mouseClicked(mc.screen.width / 2.0, (int) m.invoke(mc.screen, row) + 6, 0);
                } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: fila", ex); }
                wait = 8;
            });
            PLAN.add(() -> { capture(mc, "TR_menu_" + (rows.length == 0 ? "realms" : rows[0] == 0 ? "earth" : "namek")); mc.setScreen(null); wait = 5; });
        }
        for (String dest : new String[]{"kame_house", "kami_palace", "korin_tower", "namek/grand_elder", "namek/ship_landing"}) {
            PLAN.add(() -> { onServer(mc, sp -> {
                com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment.get(sp).setCooldownTicks(0);
                var att = PlayerStatsAttachment.get(sp);
                att.addKi(1.0e9);
                sp.getAbilities().flying = false;
                sp.onUpdateAbilities();
            }); wait = 5; });
            PLAN.add(() -> {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(dest.startsWith("namek/")
                        ? new com.hmc.zenkai.feature.teleport.GenericDimensionTeleportPacket("zenkai:namek", dest.substring(6))
                        : new com.hmc.zenkai.feature.teleport.TeleportRequestPacket(dest));
                wait = 160;
            });
            PLAN.add(() -> { onServer(mc, sp -> Zenkai.LOGGER.info("[travel] llegada a {}: {} {} sobre {}", dest, sp.level().dimension().location(),
                    sp.blockPosition(), sp.level().getBlockState(sp.blockPosition().below()))); mc.player.setYRot(dest.equals("kame_house") ? -90 : 180);
                mc.player.setXRot(0); wait = 10; });
            PLAN.add(() -> { capture(mc, "TR_at_" + dest.replace('/', '_')); wait = 3; });
        }
    }

    /** Modo «pride»: el Orgullo en el HUD, el inventario y los multiplicadores; las pociones en la pestaña y en JEI. */
    private static void pridePlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        PLAN.add(() -> { onServer(mc, sp -> {
            sp.serverLevel().setDayTime(6000);
            sp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            sp.addEffect(com.hmc.zenkai.content.effect.SaiyanPrideEffect.instance());
        }); wait = 30; });
        PLAN.add(() -> { capture(mc, "PA_hud"); mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); hoverGui(mc, 5, 5); wait = 10; });
        PLAN.add(() -> {
            capture(mc, "PB_inventory");
            try {
                var f = com.hmc.zenkai.client.overlay.hud.BadgeTooltips.class.getDeclaredField("AREAS");
                f.setAccessible(true);
                for (Object a : List.copyOf((List<?>) f.get(null))) {
                    String s = a.toString();
                    if (!s.contains("id=saiyan_pride")) continue;
                    String[] v = s.substring(s.indexOf('[') + 1).split(", ");
                    hoverGui(mc, Double.parseDouble(v[0].substring(3)) + 8, Double.parseDouble(v[1].substring(3)) + 8);
                }
            } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: insignia", ex); }
            wait = 6;
        });
        PLAN.add(() -> { capture(mc, "PC_tooltip"); mc.setScreen(new StatsScreen()); wait = 10; });
        PLAN.add(() -> {
            // El botón «Stats» del popup izquierdo, si no está ya abierto.
            for (var c : mc.screen.children()) {
                if (c instanceof net.minecraft.client.gui.components.AbstractButton b
                        && b.getMessage().equals(net.minecraft.network.chat.Component.translatable("screen.zenkai.stats_screen.popup.stats"))) b.onPress();
            }
            wait = 10;
        });
        PLAN.add(() -> { capture(mc, "PD_stats"); onServer(mc, sp -> sp.setGameMode(net.minecraft.world.level.GameType.CREATIVE)); wait = 10; });
        PLAN.add(() -> {
            var screen = new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), true);
            mc.setScreen(screen);
            try {
                var select = screen.getClass().getDeclaredMethod("selectTab", net.minecraft.world.item.CreativeModeTab.class);
                select.setAccessible(true);
                for (var tab : net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB) {
                    if (!Zenkai.MOD_ID.equals(net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab).getNamespace())) continue;
                    for (var page : screen.getClass().getDeclaredFields()) {
                        if (!page.getName().equals("pages")) continue;
                        page.setAccessible(true);
                        for (var pg : (List<net.neoforged.neoforge.client.gui.CreativeTabsScreenPage>) page.get(screen)) {
                            if (pg.getVisibleTabs().contains(tab)) screen.setCurrentPage(pg);
                        }
                    }
                    select.invoke(screen, tab);
                    int i = 0;
                    for (var st : screen.getMenu().items) {
                        if (st.is(net.minecraft.world.item.Items.POTION)) break;
                        i++;
                    }
                    Zenkai.LOGGER.info("[pride] primera poción en la casilla {} de {}", i, screen.getMenu().items.size());
                    int rows = net.minecraft.util.Mth.positiveCeilDiv(screen.getMenu().items.size(), 9) - 5;
                    screen.getMenu().scrollTo(Math.max(0f, (i / 9 - 2) / (float) rows));
                }
            } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: creativo", ex); }
            wait = 10;
        });
        PLAN.add(() -> { capture(mc, "PE_creative"); wait = 5; });
        PLAN.add(() -> {
            if (net.neoforged.fml.ModList.get().isLoaded("jei")) {
                com.hmc.zenkai.compat.jei.JeiDev.brewing().forEach(l -> Zenkai.LOGGER.info("[pride] jei: {}", l));
                com.hmc.zenkai.compat.jei.JeiDev.showRecipesFor(net.minecraft.world.item.alchemy.PotionContents.createItemStack(
                        net.minecraft.world.item.Items.POTION, com.hmc.zenkai.registry.ModPotions.HARVEST));
            }
            wait = 15;
        });
        PLAN.add(() -> { capture(mc, "PF_jei"); mc.setScreen(null); wait = 5; });
    }

    /** Los submenús de servicio (carta de Bills, selector de objeto y confirmación), abiertos por sus paquetes reales. */
    private static void serviceScreens(Minecraft mc) {
        final net.minecraft.world.entity.Entity[] master = new net.minecraft.world.entity.Entity[1];
        PLAN.add(() -> { onServer(mc, sp -> {
            var att = PlayerStatsAttachment.get(sp);
            for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 5000);
            att.setBody(att.getBodyMax());
            PlayerLifeCycle.sync(sp);
            var inv = sp.getInventory();
            var pick = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
            pick.setDamageValue(900);
            inv.setItem(0, pick);
            inv.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 8));
            inv.setItem(12, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE, 2));
            inv.setItem(13, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COOKED_BEEF, 16));
            var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
            sword.setDamageValue(100);
            inv.setItem(22, sword);
            com.hmc.zenkai.feature.master.MasterFavors.taste(sp, "minecraft:bread");
        }); wait = 20; });
        String[][] shots = {{"bills", "offering"}, {"toribot", "redraw"}, {"korin", "divine_water"}};
        // (la carta sale con pan ya probado y con comida y sin ella en el inventario)
        for (String[] shot : shots) {
            PLAN.add(() -> { onServer(mc, sp -> {
                if (master[0] != null) master[0].discard();
                var e = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, shot[0])).create(sp.serverLevel());
                if (!(e instanceof com.hmc.zenkai.content.entity.ZenkaiMasterEntity m)) return;
                e.moveTo(sp.getX(), sp.getY(), sp.getZ() + 3, 180f, 0f);
                m.setNoAi(true);
                sp.serverLevel().addFreshEntity(e);
                master[0] = e;
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                        new com.hmc.zenkai.network.OpenMasterPayload(m.masterId(), m.getId(), m.serviceEntries(sp)));
            }); wait = 25; });
            PLAN.add(() -> { if (mc.screen instanceof MasterScreen ms) { ms.selectTab(2); ms.selectTab(1); ms.selectTab(2); } wait = 5; });
            PLAN.add(() -> {
                if (!(mc.screen instanceof MasterScreen ms)) return;
                if ("divine_water".equals(shot[1])) {
                    ms.mouseClicked(ms.width / 2.0 + 20, (ms.height - 210) / 2.0 + 54 + 2 * 20 + 8, 0);
                } else {
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.hmc.zenkai.network.MasterChoicePacket(
                            shot[0], master[0].getId(), shot[1], com.hmc.zenkai.network.MasterChoicePacket.OPEN, ""));
                }
                wait = 25;
            });
            PLAN.add(() -> {
                // En la carta se pulsa la primera casilla (la que se lleva) para ver el botón encendido.
                if (mc.screen != null && "offering".equals(shot[1])) {
                    double x = (mc.screen.width - 360) / 2.0 + 126 + 10, y = (mc.screen.height - 210) / 2.0 + 24 + 34 + 13 + 10;
                    mc.screen.mouseClicked(x, y, 0);
                    hoverGui(mc, x, y);
                } else {
                    hoverGui(mc, 5, 5);
                }
                wait = 8;
            });
            PLAN.add(() -> { capture(mc, "FS_" + shot[1]); mc.setScreen(null); wait = 3; });
        }
        PLAN.add(() -> { onServer(mc, sp -> { if (master[0] != null) master[0].discard(); sp.getInventory().clearContent(); }); wait = 5; });
    }

    /**
     * Servicios de los maestros (modo «favors», con mundo «new:»): la insignia de Whis en el HUD y su tooltip, la pestaña
     * Servicios de cada maestro con servicios nuevos y el selector de estructuras de Kaio-sama, pidiendo de verdad la aldea de
     * Namek (el resultado queda en el log como «[favors]»).
     */
    private static void favorsPlan(Minecraft mc) {
        if ("pride".equals(mode)) { pridePlan(mc); return; }
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        PLAN.add(() -> { onServer(mc, sp -> {
            sp.serverLevel().setDayTime(6000);
            PlayerStatsAttachment.get(sp).setFriezaForce(true);
            com.hmc.zenkai.feature.master.WhisWard.grant(sp);
        }); wait = 40; });
        PLAN.add(() -> { capture(mc, "FA_hud"); mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("")); wait = 10; });
        PLAN.add(() -> {
            try {
                var f = com.hmc.zenkai.client.overlay.hud.BadgeTooltips.class.getDeclaredField("AREAS");
                f.setAccessible(true);
                for (Object a : List.copyOf((List<?>) f.get(null))) {
                    String s = a.toString();   // record: Area[x1=…, y1=…, x2=…, y2=…, id=whis_ward]
                    if (!s.contains("id=whis_ward")) continue;
                    String[] v = s.substring(s.indexOf('[') + 1).split(", ");
                    hoverGui(mc, Double.parseDouble(v[0].substring(3)) + 8, Double.parseDouble(v[1].substring(3)) + 8);
                }
            } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: insignia", ex); }
            wait = 6;
        });
        PLAN.add(() -> { capture(mc, "FB_hud_tooltip"); mc.setScreen(null); wait = 3; });
        // Los ítems y efectos nuevos en el inventario, con las cuatro pociones de la cosecha.
        PLAN.add(() -> { onServer(mc, sp -> {
            var inv = sp.getInventory();
            sp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);   // en creativo el inventario es otra pantalla
            inv.setItem(9, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.TURTLE_MILK.get()));
            inv.setItem(10, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.PRIDE_FLASK.get()));
            inv.setItem(11, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.KAIO_NOTE.get()));
            int slot = 12;
            for (var p : com.hmc.zenkai.registry.ModPotions.POTIONS.getEntries()) {
                inv.setItem(slot++, net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION, p));
            }
            sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.hmc.zenkai.registry.ModEffects.TURTLE_REST, 12000));
            sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.hmc.zenkai.registry.ModEffects.SAIYAN_PRIDE, 3600));
        }); wait = 20; });
        PLAN.add(() -> { mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); hoverGui(mc, 5, 5); wait = 10; });
        PLAN.add(() -> { capture(mc, "FB_inventory"); mc.setScreen(null); wait = 3; });
        PLAN.add(() -> { onServer(mc, sp -> { sp.setGameMode(net.minecraft.world.level.GameType.CREATIVE); sp.getInventory().clearContent(); }); wait = 5; });
        serviceScreens(mc);
        final net.minecraft.world.entity.Entity[] now = new net.minecraft.world.entity.Entity[1];
        for (String id : new String[]{"korin", "kami", "toribot", "whis", "bills", "roshi", "goku", "vegeta", "freezer", "kaio"}) {
            PLAN.add(() -> { onServer(mc, sp -> {
                if (now[0] != null) now[0].discard();
                var e = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, id)).create(sp.serverLevel());
                if (e == null) return;
                e.moveTo(sp.getX(), sp.getY(), sp.getZ() + 3, 180f, 0f);
                if (e instanceof net.minecraft.world.entity.Mob m) m.setNoAi(true);
                sp.serverLevel().addFreshEntity(e);
                now[0] = e;
            }); wait = 20; });
            PLAN.add(() -> { onServer(mc, sp -> {
                if (!(now[0] instanceof com.hmc.zenkai.content.entity.ZenkaiMasterEntity m)) return;
                PlayerStatsAttachment.get(sp).markMasterMet(m.masterId());
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                        new com.hmc.zenkai.network.OpenMasterPayload(m.masterId(), m.getId(), m.serviceEntries(sp)));
            }); wait = 15; });
            PLAN.add(() -> { if (mc.screen instanceof MasterScreen ms) { ms.selectTab(2); ms.selectTab(1); ms.selectTab(2); } wait = 5; });
            // Se recorre cada fila para ver su descripción en el panel.
            for (int r = 0; r < 4; r++) {
                final int row = r;
                PLAN.add(() -> {
                    if (mc.screen instanceof MasterScreen ms) hoverGui(mc, ms.width / 2.0 + 20, (ms.height - 210) / 2.0 + 54 + row * 20 + 8);
                    wait = 4;
                });
                PLAN.add(() -> { if (mc.screen instanceof MasterScreen) capture(mc, "FC_" + id + "_" + row); wait = 1; });
            }
        }
        // Kaio-sama sigue abierto: su selector, por los paquetes reales.
        PLAN.add(() -> { if (now[0] != null) net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.hmc.zenkai.network.MasterServicePacket("kaio", now[0].getId(), "locate")); hoverGui(mc, 5, 5); wait = 25; });
        PLAN.add(() -> { capture(mc, "FD_picker"); wait = 2; });
        PLAN.add(() -> { if (mc.screen != null) for (int i = 0; i < 12; i++) mc.screen.mouseScrolled(mc.screen.width / 2.0 + 20, mc.screen.height / 2.0, 0, -1); wait = 5; });
        PLAN.add(() -> { capture(mc, "FD_picker_scroll"); wait = 2; });
        PLAN.add(() -> { if (mc.screen != null) for (char c : "namek".toCharArray()) mc.screen.charTyped(c, 0); wait = 5; });
        PLAN.add(() -> {
            if (mc.screen != null) mc.screen.mouseClicked(mc.screen.width / 2.0 + 20, (mc.screen.height - 210) / 2.0 + 44 + 2 * 14 + 6, 0);
            wait = 5;
        });
        PLAN.add(() -> { capture(mc, "FD_picker_search"); wait = 2; });
        PLAN.add(() -> { onServer(mc, sp -> {
            var realms = com.hmc.zenkai.feature.master.KaioStructures.realms(sp);
            Zenkai.LOGGER.info("[favors] dimensiones: {}", realms);
        }); if (mc.screen != null) mc.screen.mouseClicked(mc.screen.width / 2.0 + 140, (mc.screen.height + 210) / 2.0 - 18, 0); wait = 20; });
        PLAN.add(() -> { capture(mc, "FE_reply"); wait = 2; });
        PLAN.add(() -> onServer(mc, sp -> {
            for (var st : sp.getInventory().items) {
                var note = st.get(com.hmc.zenkai.registry.ModDataComponents.KAIO_NOTE.get());
                if (note != null) Zenkai.LOGGER.info("[favors] nota: {}", note);
            }
            // Lo que tarda cada una en ticks simulados, y el tick más largo: es lo que notaría el servidor.
            for (var level : sp.server.getAllLevels()) for (var h : com.hmc.zenkai.feature.master.KaioStructures.structures(level)) {
                var search = new com.hmc.zenkai.feature.master.KaioStructures.Search(level, h, level.getSharedSpawnPos(),
                        h.unwrapKey().orElseThrow().location(), -1);
                long worst = 0;
                int ticks = 0;
                for (boolean end = false; !end; ticks++) {
                    long t0 = System.nanoTime();
                    end = search.advance();
                    worst = Math.max(worst, System.nanoTime() - t0);
                }
                Zenkai.LOGGER.info("[favors] {} {} -> {} en {} ticks, el peor de {} ms", level.dimension().location(),
                        h.getRegisteredName(), search.found(), ticks, worst / 1_000_000);
            }
        }));
        // Se cierra al acabar las medidas, no a un plazo fijo.
        final boolean[] done = new boolean[1];
        PLAN.add(() -> { onServer(mc, sp -> done[0] = true); wait = 20; });
        for (int i = 0; i < 90; i++) PLAN.add(() -> wait = done[0] ? 0 : 20);
        PLAN.add(() -> { mc.setScreen(null); wait = 5; });
    }

    /**
     * Cámara de contención de ki (modo «chamber», con mundo «new:»): el bloque apagado visto desde fuera, encendido con
     * cada uno de los cuatro tipos de ki (el brillo se fuerza a mano: una carga real exige la pantalla abierta, que
     * taparía el modelo) y la pantalla con el tanque a medias, cargando y convirtiendo a FE.
     */
    private static void chamberPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos pos = sp.blockPosition().offset(3, 0, 0);
            at[0] = pos;
            var lower = com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER.get().defaultBlockState()
                    .setValue(com.hmc.zenkai.content.block.KiContainmentChamberBlock.FACING, net.minecraft.core.Direction.WEST);
            level.setBlock(pos, lower, 3);
            level.setBlock(pos.above(), lower, 3);   // segunda pieza: cámara multibloque de 1x1x2
            if (level.getBlockEntity(pos) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece cp) com.hmc.zenkai.feature.chamber.ChamberFormation.build(cp);
            sp.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(
                    com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER.get()));
            sp.teleportTo(level, sp.getX(), sp.getY(), sp.getZ(), -90f, 0f);
        }));
        PLAN.add(() -> wait = 40);
        PLAN.add(() -> { capture(mc, "90_ki_chamber_idle"); wait = 5; });
        // Las seis caras: los dos lados, la espalda, desde arriba y desde abajo (en diagonal), y dos
        // vistas desde dentro (sin sesión: solo se coloca al jugador). Columnas: dx, dy, dz, yaw, pitch.
        float[][] views = { {0.5f, 0f, 3.5f, 180f, 0f}, {0.5f, 0f, -2.5f, 0f, 0f}, {3.5f, 0f, 0.5f, 90f, 0f},
                {-1.2f, 2.6f, -1.2f, -45f, 50f}, {2.2f, 2.6f, 2.2f, 135f, 50f},
                {0.5f, 0f, 0.5f, 0f, 0f}, {0.5f, 0f, 0.5f, 90f, 0f} };
        String[] names = { "side_south", "side_north", "back", "top_front", "top_back", "inside_a", "inside_b" };
        for (int v = 0; v < views.length; v++) {
            final float[] view = views[v];
            final String name = names[v];
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (view[1] > 1f) { sp.getAbilities().flying = true; sp.onUpdateAbilities(); }
                    sp.teleportTo(sp.serverLevel(), at[0].getX() + view[0], at[0].getY() + view[1],
                            at[0].getZ() + view[2], view[3], view[4]);
                });
                wait = 15;
            });
            PLAN.add(() -> { capture(mc, "90_ki_chamber_" + name); wait = 3; });
        }
        // Puerta abierta, de frente y en diagonal.
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.getAbilities().flying = false;
                sp.onUpdateAbilities();
                sp.teleportTo(sp.serverLevel(), at[0].getX() - 2.5, at[0].getY(), at[0].getZ() + 0.5, -90f, 0f);
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) be.toggleDoor();
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "90_ki_chamber_door_open"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() - 1.5, at[0].getY() + 0.5, at[0].getZ() - 1.5, -45f, 10f));
            wait = 15;
        });
        PLAN.add(() -> { capture(mc, "90_ki_chamber_door_open_diag"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) be.toggleDoor();
            });
            wait = 20;
        });
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() - 2.5, at[0].getY(), at[0].getZ() + 0.5, -90f, 0f));
            wait = 15;
        });
        for (com.hmc.zenkai.feature.kichamber.KiEnergyType type : com.hmc.zenkai.feature.kichamber.KiEnergyType.values()) {
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    var st = sp.serverLevel().getBlockState(at[0]);
                    sp.serverLevel().setBlock(at[0], st.setValue(com.hmc.zenkai.content.block.KiContainmentChamberBlock.ACTIVE, true), 3);
                });
                wait = 23;
            });
            PLAN.add(() -> {
                if (mc.level != null && mc.level.getBlockEntity(at[0])
                        instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) be.devSetGlow(type.ordinal());
                wait = 4;
            });
            PLAN.add(() -> { capture(mc, "91_ki_chamber_glow_" + type.fluidName()); wait = 3; });
        }
        PLAN.add(() -> {
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                var st = level.getBlockState(at[0]);
                level.setBlock(at[0], st.setValue(com.hmc.zenkai.content.block.KiContainmentChamberBlock.ACTIVE, false), 3);
                if (level.getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) {
                    be.tank().fill(new net.neoforged.neoforge.fluids.FluidStack(
                            com.hmc.zenkai.registry.ModFluids.KI_BASE.source().get(), 8000),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                    be.toggleConvert();     // apagado: el tanque se queda a medias para la captura
                    // Ranuras: SIN tolerancia (una sola ranura desde el 2026-11-23 y cualquier mejora ya tolera
                    // Súper: vacía para la captura de sobrecarga), dos de velocidad, una de almacenamiento y una batería.
                    var up = be.upgradeHandler();
                    up.setStackInSlot(com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity.SLOT_SPEED,
                            new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.MACHINE_SPEED_UPGRADE.get(), 2));
                    up.setStackInSlot(com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity.SLOT_STORAGE,
                            new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.MACHINE_STORAGE_UPGRADE.get()));
                    up.setStackInSlot(com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity.SLOT_BATTERY,
                            new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get()));
                    sp.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.KI_TOLERANCE_SUPER.get()));
                    sp.getInventory().setItem(2, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get()));
                    PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
                    att.addKi(att.getKiPool());
                    be.openMenuFor(sp);
                }
            });
            wait = 40;
        });
        PLAN.add(() -> { capture(mc, "92_ki_chamber_gui_ready"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) {
                    // Entrar de verdad: puerta abierta y el jugador dentro; el ticker lo atrapa y arranca.
                    be.toggleDoor();
                    sp.teleportTo(sp.serverLevel(), at[0].getX() + 0.5, at[0].getY(), at[0].getZ() + 0.5, 90f, 0f);
                }
            });
            wait = 60;
        });
        PLAN.add(() -> { capture(mc, "93_ki_chamber_inside_charging"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) {
                    be.openMenuFor(sp);
                }
            });
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "93_ki_chamber_gui_charging"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) {
                    be.toggleConvert();
                }
            });
            wait = 40;
        });
        PLAN.add(() -> { capture(mc, "94_ki_chamber_gui_converting"); wait = 3; });
        // Sobrecarga: en SSJ1 y sin la tolerancia de Súper. Se limpia el cooldown y el tanque (tenía Ki Base)
        // para poder cargar otra vez, y se captura pasado el 40 % de calor, con la alarma ya sonando.
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) {
                    if (!be.isFree()) be.toggleDoor();   // libera al jugador y deja la puerta abierta
                    be.toggleDoor();                     // cerrada, para que no lo atrape antes de tiempo
                    be.tank().setFluid(net.neoforged.neoforge.fluids.FluidStack.EMPTY);
                    PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
                    att.addKi(att.getKiPool());
                    sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get())
                            .setFormId(com.hmc.zenkai.feature.forms.FormIds.SSJ1);
                    PlayerLifeCycle.syncForm(sp);
                    PlayerLifeCycle.sync(sp);
                }
            });
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "96_ki_chamber_gui_no_tolerance"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) {
                    be.toggleDoor();                     // abierta: el jugador sigue dentro y vuelve a ser atrapado
                }
            });
            wait = 125;
        });
        PLAN.add(() -> { capture(mc, "97_ki_chamber_gui_overload"); mc.player.closeContainer(); wait = 30; });
        PLAN.add(() -> { capture(mc, "95_ki_chamber_after_exit"); wait = 3; });
    }

    /**
     * Rebote de genes (modo «genes», con mundo «new:»): pantalla de la cámara vacía y con cebo, cebo en el suelo,
     * iconos de los efectos y los ítems, y unas sondas de comportamiento que escriben «GENES-PROBE» en el log.
     */
    /** Cambia el estilo de las barras (null = minimalista) y devuelve el que había. El ajuste es privado: reflexión. */
    @SuppressWarnings("unchecked")
    private static Object swapHudStyle(Object to) {
        try {
            var field = com.hmc.zenkai.config.ClientConfig.class.getDeclaredField("HUD_BARS_STYLE");
            field.setAccessible(true);
            var value = (net.neoforged.neoforge.common.ModConfigSpec.EnumValue<com.hmc.zenkai.client.overlay.hud.HudBarsStyle>) field.get(null);
            var before = value.get();
            value.set(to == null ? com.hmc.zenkai.client.overlay.hud.HudBarsStyle.MINIMALIST
                    : (com.hmc.zenkai.client.overlay.hud.HudBarsStyle) to);
            return before;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void genesPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos pos = sp.blockPosition().offset(3, 0, 0);
            at[0] = pos;
            var lower = com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER.get().defaultBlockState()
                    .setValue(com.hmc.zenkai.content.block.KiContainmentChamberBlock.FACING, net.minecraft.core.Direction.WEST);
            level.setBlock(pos, lower, 3);
            level.setBlock(pos.above(), lower, 3);   // segunda pieza: cámara multibloque de 1x1x2
            if (level.getBlockEntity(pos) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece cp) com.hmc.zenkai.feature.chamber.ChamberFormation.build(cp);
            level.setDayTime(6000);
            sp.teleportTo(level, pos.getX() - 1.5, pos.getY(), pos.getZ() + 0.5, -90f, 20f);
            if (level.getBlockEntity(pos) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) be.openMenuFor(sp);
        }));
        PLAN.add(() -> wait = 40);
        PLAN.add(() -> { capture(mc, "G0_gui_empty"); mc.player.closeContainer(); wait = 15; });

        // Sondas: clic derecho real (con sus eventos) sobre la cámara llevando distintas cosas.
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            if (!(level.getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be)) return;
            var hit = new net.minecraft.world.phys.BlockHitResult(at[0].getCenter(), net.minecraft.core.Direction.WEST, at[0], false);
            var slot = com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity.SLOT_BAIT;
            for (var item : java.util.List.of(net.minecraft.world.item.Items.DIAMOND_SWORD,
                    com.hmc.zenkai.registry.ModItems.WRENCH.get(), com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get(),
                    net.minecraft.world.item.Items.MILK_BUCKET)) {
                be.upgradeHandler().setStackInSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
                boolean openBefore = be.isOpen();
                var stack = new net.minecraft.world.item.ItemStack(item);
                sp.setItemInHand(InteractionHand.MAIN_HAND, stack);
                sp.gameMode.useItemOn(sp, level, stack, InteractionHand.MAIN_HAND, hit);
                Zenkai.LOGGER.info("GENES-PROBE clic con {}: cebo={} puertaCambio={}", item, be.bait(), openBefore != be.isOpen());
            }

            // Correa: un cerdo atado y el resto del montón de correas todavía en la mano.
            be.upgradeHandler().setStackInSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
            var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.moveTo(sp.getX(), sp.getY(), sp.getZ() + 1.5);
            level.addFreshEntity(pig);
            pig.setLeashedTo(sp, true);
            var leads = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEAD, 5);
            sp.setItemInHand(InteractionHand.MAIN_HAND, leads);
            sp.gameMode.useItemOn(sp, level, leads, InteractionHand.MAIN_HAND, hit);
            Zenkai.LOGGER.info("GENES-PROBE correa: cebo={} cerdoDentro={} cerdoAtado={}", be.bait(), be.isOccupant(pig), pig.getLeashHolder() == sp);
            if (!be.isFree()) be.release();
            pig.discard();

            // Leche y tótem sobre el rebote.
            for (var cure : java.util.List.of(net.neoforged.neoforge.common.EffectCures.MILK,
                    net.neoforged.neoforge.common.EffectCures.PROTECTED_BY_TOTEM)) {
                sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO, 1800));
                sp.removeEffectsCuredBy(cure);
                Zenkai.LOGGER.info("GENES-PROBE cura {}: sigueElRebote={}", cure.name(),
                        sp.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO));
                sp.removeEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
            }

            // Shift-clic de la cuarta mejora de velocidad (el tope de la ranura es 3).
            be.upgradeHandler().setStackInSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
            be.upgradeHandler().setStackInSlot(com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity.SLOT_SPEED,
                    new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.MACHINE_SPEED_UPGRADE.get(), 3));
            sp.getInventory().clearContent();
            sp.getInventory().setItem(9, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.MACHINE_SPEED_UPGRADE.get()));
            be.openMenuFor(sp);
            for (var s : sp.containerMenu.slots) {
                if (s.container == sp.getInventory() && s.getContainerSlot() == 9) { sp.containerMenu.quickMoveStack(sp, s.index); break; }
            }
            Zenkai.LOGGER.info("GENES-PROBE shift-clic mejora de velocidad sobrante: cebo={}", be.bait());
            sp.closeContainer();

            be.upgradeHandler().setStackInSlot(slot, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CARROT, 64));
            if (!be.isOpen()) be.toggleDoor();
            sp.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.GENES_VACCINE.get()));
            sp.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.GENES_ANTIBIOTIC.get()));
            sp.getInventory().selected = 0;
            sp.teleportTo(level, at[0].getX() - 0.9, at[0].getY(), at[0].getZ() + 0.5, -90f, 45f);
        }));
        PLAN.add(() -> wait = 40);
        PLAN.add(() -> { capture(mc, "G1_bait_floor"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity be) be.openMenuFor(sp);
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "G2_gui_bait"); mc.player.closeContainer(); wait = 15; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO, 1800));
                sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.hmc.zenkai.registry.ModEffects.GENES_ESTABILIZADOS, 12000));
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "G3_hud_effects"); wait = 3; });
        // El mismo tramo bloqueado con las barras minimalistas; se deja el estilo como estaba.
        Object[] style = new Object[1];
        PLAN.add(() -> { style[0] = swapHudStyle(null); wait = 20; });
        PLAN.add(() -> { capture(mc, "G3b_hud_minimalist"); swapHudStyle(style[0]); wait = 10; });
        shot(mc, "G4_inventory_effects", () -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
        // Popup «Stats» con la fila del rebote: se abre por su bandera y se pasea el cursor hasta que salga su explicación.
        PLAN.add(() -> {
            try {
                var f = StatsScreen.class.getDeclaredField("showStats");
                f.setAccessible(true);
                f.setBoolean(null, true);
            } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: popup", ex); }
            mc.setScreen(new StatsScreen());
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "G5_stats_popup"); wait = 3; });
        // El cursor se escribe en MouseHandler (mover el del sistema no cuenta sin foco) y se baja por el popup hasta que
        // la fila del rebote reclame su explicación: su altura cambia con el tamaño real de la ventana.
        final boolean[] found = new boolean[1];
        for (int py = 300; py <= 480; py += 10) {
            final int y = py;
            PLAN.add(() -> {
                if (found[0]) return;
                try {
                    var fx = net.minecraft.client.MouseHandler.class.getDeclaredField("xpos");
                    var fy = net.minecraft.client.MouseHandler.class.getDeclaredField("ypos");
                    fx.setAccessible(true);
                    fy.setAccessible(true);
                    fx.setDouble(mc.mouseHandler, 340);
                    fy.setDouble(mc.mouseHandler, y);
                } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: tooltip", ex); }
                wait = 4;
            });
            PLAN.add(() -> {
                if (found[0]) return;
                try {
                    var f = StatsScreen.class.getDeclaredField("pendingTip");
                    f.setAccessible(true);
                    if (f.get(mc.screen) != null) {
                        found[0] = true;
                        capture(mc, "G6_stats_tooltip");
                    }
                } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: tooltip", ex); }
            });
        }
        PLAN.add(() -> { Zenkai.LOGGER.info("GENES-PROBE tooltip hallado={}", found[0]); mc.setScreen(null); wait = 5; });
        // Gestos de la medicina en primera persona: clic mantenido sobre uno mismo y estocada hacia un animal.
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.removeAllEffects();
                sp.getInventory().selected = 0;
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                        new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.GENES_VACCINE.get(), 3));
            });
            mc.player.getInventory().selected = 0;
            mc.player.setXRot(0f);
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "G7_vaccine_idle"); mc.options.keyUse.setDown(true); wait = 12; });
        PLAN.add(() -> { capture(mc, "G8_vaccine_self_a"); wait = 14; });
        PLAN.add(() -> { capture(mc, "G9_vaccine_self_b"); mc.options.keyUse.setDown(false); wait = 30; });
        PLAN.add(() -> { com.hmc.zenkai.client.fx.GenesInjectionFx.jab(true, false); wait = 5; });
        PLAN.add(() -> { capture(mc, "G10_vaccine_animal"); wait = 20; });
    }

    /**
     * Forma final del Arcosiano (modo «finalform», con mundo «new:»; 2026-12-23): el jugador desde cuatro lados, sin nada, con una
     * armadura del mod y con la de diamante (los volúmenes no deben asomar), la mano en 1ª persona y la cabeza del maestro Freezer.
     * «goldenblack» y «earlyforms» (primera, segunda y tercera) hacen lo mismo con las demás formas.
     */
    private static void finalFormPlan(Minecraft mc, String... forms) {
        PLAN.add(() -> { setup(mc, Race.ARCOSIAN); wait = WAIT * 2; });
        for (String form : forms) formBodyShots(mc, form, form.equals("final_form") ? "FF_" : form + "_");
        if (!java.util.Arrays.asList(forms).contains("final_form")) {
            PLAN.add(() -> { mc.options.hideGui = false; wait = 2; });
            return;
        }
        masterFreezerShot(mc);
    }

    /** Modo «bodies»: cuerpos de Humano, Humana, Saiyan con pelaje de SSJ4 y Majin femenina, sin ropa, con ropa del mod y con diamante; «bodies human_f», solo ese. */
    private static void bodiesPlan(Minecraft mc) {
        for (String b : new String[]{"human_tint_m base", "human_f base", "human_tint_f base", "saiyan_f ssj4", "majin_f base", "majin_f majin_super"}) {
            String who = b.split(" ")[0], form = b.split(" ")[1];
            if (mode.contains(" ") && !who.equals(mode.split(" ")[1])) continue;
            PLAN.add(() -> {
                setup(mc, who.startsWith("majin") ? Race.MAJIN : who.startsWith("saiyan") ? Race.SAIYAN : Race.HUMAN);
                onServer(mc, sp -> {
                    var vis = com.hmc.zenkai.feature.player.PlayerVisualAttachment.get(sp);
                    vis.setGender(who.endsWith("_f") ? com.hmc.zenkai.feature.player.PlayerVisualAttachment.Gender.FEMALE
                            : com.hmc.zenkai.feature.player.PlayerVisualAttachment.Gender.MALE);
                    vis.setCustomSkinColor(who.contains("tint"));
                    vis.setSkinColorRgb(who.startsWith("majin") ? 0xF2A0C4 : 0x8D5A3C);
                    PlayerLifeCycle.syncVisual(sp);
                    PlayerLifeCycle.sync(sp);
                });
                wait = WAIT * 2;
            });
            formBodyShots(mc, form, who + "_" + form + "_");
        }
        PLAN.add(() -> { mc.options.hideGui = false; wait = 2; });
    }

    private static void formBodyShots(Minecraft mc, String form, String prefix) {
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.serverLevel().setDayTime(6000);
                sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get())
                        .setFormId(sp, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, form));
                PlayerLifeCycle.syncFormToTrackersAndSelf(sp);
            });
            mc.options.hideGui = true;
            wait = 160;
        });
        for (String worn : new String[]{"nada", "vegeta", "diamante"}) {
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    for (var slot : new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.HEAD,
                            net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS,
                            net.minecraft.world.entity.EquipmentSlot.FEET}) {
                        String piece = switch (slot) { case HEAD -> "helmet"; case CHEST -> "chestplate"; case LEGS -> "leggings"; default -> "boots"; };
                        var id = worn.equals("diamante") ? net.minecraft.resources.ResourceLocation.withDefaultNamespace("diamond_" + piece)
                                : net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "vegeta_saiyan_saga_" + piece);
                        sp.setItemSlot(slot, worn.equals("nada") ? net.minecraft.world.item.ItemStack.EMPTY
                                : new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id)));
                    }
                });
                wait = 30;
            });
            for (float turn : new float[]{180f, 145f, 90f, 0f}) {
                PLAN.add(() -> {
                    mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
                    mc.player.setYRot(0f);
                    mc.player.yRotO = 0f;
                    mc.player.setXRot(12f);
                    mc.player.yBodyRot = mc.player.yBodyRotO = mc.player.yHeadRot = mc.player.yHeadRotO = turn;
                    bodyTurn = turn;
                    wait = 2;
                });
                PLAN.add(() -> { capture(mc, prefix + worn + "_" + (int) turn); wait = 2; });
            }
            PLAN.add(() -> { bodyTurn = Float.NaN; mc.options.hideGui = false; mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); wait = 25; });
            PLAN.add(() -> { capture(mc, prefix + worn + "_mano"); mc.options.hideGui = true; wait = 2; });
        }
    }

    private static void masterFreezerShot(Minecraft mc) {
        PLAN.add(() -> {
            onServer(mc, sp -> {
                var e = com.hmc.zenkai.registry.ModEntities.FREEZER.get().create(sp.serverLevel());
                if (e == null) return;
                e.moveTo(sp.getX(), sp.getY(), sp.getZ() + 3, 180f, 0f);
                e.setNoAi(true);
                sp.serverLevel().addFreshEntity(e);
            });
            wait = 40;
        });
        PLAN.add(() -> {
            mc.level.getEntitiesOfClass(com.hmc.zenkai.content.entity.ZenkaiMasterEntity.class, mc.player.getBoundingBox().inflate(8))
                    .stream().findFirst().ifPresent(e -> mc.setScreen(new HeadShot(e)));
            wait = 6;
        });
        PLAN.add(() -> { capture(mc, "MR_freezer"); mc.setScreen(null); mc.options.hideGui = false; wait = 2; });
    }

    private static void onServer(Minecraft mc, java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> action.accept(server.getPlayerList().getPlayers().get(0)));
    }

    private static void containerShot(Minecraft mc, String name, net.minecraft.world.level.block.Block block) {
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var level = sp.serverLevel();
                BlockPos pos = sp.blockPosition().offset(2, 0, 0);
                level.setBlock(pos, block.defaultBlockState(), 3);
                block.defaultBlockState().useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(
                        pos.getCenter(), net.minecraft.core.Direction.UP, pos, false));
            });
            wait = 40;
        });
        PLAN.add(() -> { capture(mc, name); mc.setScreen(null); wait = 5; });
    }

    /**
     * Tanques multibloque (modo «tanks», con mundo «new:»): un tanque de energía 2x2x3 al 40 %, uno de fluidos
     * 3x3x2 con agua al 60 %, uno suelto de energía con placa de salida y otro de lava con una de entrada, vistos desde las cuatro
     * esquinas y desde arriba. Sirve para ver que la textura conectada empalma y que el marco va por FUERA
     * del grupo en cada cara (si la izquierda y la derecha de una cara estuvieran cambiadas, saldría por dentro).
     */
    /**
     * Textura conectada (modo «ctm», con mundo «new:»): para cada bloque conectado, en fila cada 7 bloques,
     * una pared en L con un hueco (esquinas interiores), delante un suelo 4x3 con un agujero y una fila de
     * tres slabs inferiores; el primero (piedra sagrada) añade slabs superiores, dobles y dos inferiores
     * apilados (no deben unirse en vertical). Una foto de frente por bloque (se ven pared, suelo y slabs),
     * la trasera de los slabs de la piedra sagrada y una vista general ({@code E0_ctm_*}).
     */
    private static void ctmPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        final String[] names = { "sacred", "katchin", "pale", "scorched", "void", "flesh", "blue",
                "glass", "red_glass", "tinted_glass", "glass_pane", "red_pane" };
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos o = sp.blockPosition().offset(-4, 0, 6);
            at[0] = o;
            var type = net.minecraft.world.level.block.SlabBlock.TYPE;
            java.util.List<net.minecraft.world.level.block.Block> blocks = new java.util.ArrayList<>();
            java.util.List<net.minecraft.world.level.block.Block> slabs = new java.util.ArrayList<>();
            blocks.add(com.hmc.zenkai.registry.ModBlocks.POLISHED_SACRED_STONE.get());
            slabs.add(com.hmc.zenkai.registry.ModBlocks.POLISHED_SACRED_STONE_SLAB.get());
            blocks.add(com.hmc.zenkai.registry.ModBlocks.CUT_KATCHIN.get());
            slabs.add(com.hmc.zenkai.registry.ModBlocks.CUT_KATCHIN_SLAB.get());
            for (var block : java.util.List.of(com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_PALE_STONE,
                    com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_SCORCHED_STONE,
                    com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_VOID_STONE,
                    com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_CORRUPTED_FLESH,
                    com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_JANEMBA_BLUE_MASS)) {
                for (var fam : com.hmc.zenkai.registry.ModBlocks.buildingFamilies()) {
                    if (fam.block() == block) { blocks.add(block.get()); slabs.add(fam.slab().get()); }
                }
            }
            // Cristales vanilla (sin slab; el CTM lo pone ConnectedTextureModels#connectVanillaGlass).
            for (var glass : java.util.List.of(net.minecraft.world.level.block.Blocks.GLASS,
                    net.minecraft.world.level.block.Blocks.RED_STAINED_GLASS,
                    net.minecraft.world.level.block.Blocks.TINTED_GLASS)) {
                blocks.add(glass);
                slabs.add(null);
            }
            int panesFrom = blocks.size();
            blocks.add(net.minecraft.world.level.block.Blocks.GLASS_PANE);
            slabs.add(null);
            blocks.add(net.minecraft.world.level.block.Blocks.RED_STAINED_GLASS_PANE);
            slabs.add(null);
            for (int i = 0; i < blocks.size(); i++) {
                BlockPos c = o.offset(i * 7, 0, 0);
                if (i >= panesFrom) {
                    // Paneles (los brazos se recalculan con updateFromNeighbourShapes), con una vuelta en esquina hacia
                    // atrás y, encima de la columna x=0, un poste suelto (no debe unirse: tiene otros brazos).
                    var pane = blocks.get(i).defaultBlockState();
                    java.util.List<BlockPos> put = new java.util.ArrayList<>();
                    // Rojo: pared con hueco (filas con brazos distintos). Blanco: pared 4x3 entera (un solo marco).
                    boolean hole = blocks.get(i) != net.minecraft.world.level.block.Blocks.GLASS_PANE;
                    for (int x = 0; x < 4; x++) for (int y = 0; y < 3; y++) {
                        if (hole && ((x >= 2 && y == 2) || (x == 1 && y == 1))) continue;
                        put.add(c.offset(x, y, 0));
                    }
                    for (int y = 0; y < 2; y++) put.add(c.offset(3, y, 1));
                    put.add(c.offset(0, 3, 0));
                    for (BlockPos q : put) level.setBlock(q, pane, 3);
                    for (BlockPos q : put) {
                        var st = level.getBlockState(q);
                        level.setBlock(q, net.minecraft.world.level.block.Block.updateFromNeighbourShapes(st, level, q), 3);
                    }
                    continue;
                }
                var block = blocks.get(i).defaultBlockState();
                // Pared en L (x 0..3, y 0..2) sin la esquina de arriba a la derecha y con un hueco en medio.
                for (int x = 0; x < 4; x++) for (int y = 0; y < 3; y++) {
                    if ((x >= 2 && y == 2) || (x == 1 && y == 1)) continue;
                    level.setBlock(c.offset(x, y, 0), block, 3);
                }
                // Suelo 4x3 delante (al ras), con un agujero.
                for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) {
                    if (x == 2 && z == 1) continue;
                    level.setBlock(c.offset(x, -1, -2 - z), block, 3);
                }
                // Fila de tres slabs inferiores delante del suelo.
                if (slabs.get(i) == null) continue;
                var slab = slabs.get(i).defaultBlockState();
                for (int x = 0; x < 3; x++) level.setBlock(c.offset(x, 0, -6), slab.setValue(type,
                        net.minecraft.world.level.block.state.properties.SlabType.BOTTOM), 3);
            }
            // Solo la piedra sagrada: superiores, dobles y dos inferiores apilados, detrás de la pared.
            var slab = slabs.get(0).defaultBlockState();
            for (int x = 0; x < 3; x++) {
                level.setBlock(o.offset(x, 1, 2), slab.setValue(type, net.minecraft.world.level.block.state.properties.SlabType.TOP), 3);
                level.setBlock(o.offset(x, 0, 4), slab.setValue(type, net.minecraft.world.level.block.state.properties.SlabType.DOUBLE), 3);
            }
            level.setBlock(o.offset(4, 0, 2), slab.setValue(type, net.minecraft.world.level.block.state.properties.SlabType.BOTTOM), 3);
            level.setBlock(o.offset(4, 1, 2), slab.setValue(type, net.minecraft.world.level.block.state.properties.SlabType.BOTTOM), 3);
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
            level.setDayTime(6000);
        }));
        PLAN.add(() -> wait = 40);
        // dx, dy, dz desde la esquina de la primera pared, yaw (0 = mirando al sur, hacia la pared), pitch.
        java.util.List<float[]> views = new java.util.ArrayList<>();
        java.util.List<String> shots = new java.util.ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            views.add(new float[]{ i * 7 + 2f, 2.2f, -9.5f, 0f, 12f });
            shots.add("front_" + names[i]);
        }
        views.add(new float[]{ 2f, 2.5f, 8.5f, 180f, 12f }); shots.add("back_sacred_slabs");
        views.add(new float[]{ -6f, 9f, -14f, -45f, 30f }); shots.add("overview");
        // Paneles desde arriba (los dos últimos de names): canto superior y caras vistas en rasante.
        for (int k = names.length - 2; k < names.length; k++) {
            views.add(new float[]{ k * 7 + 1.5f, 5f, -2.5f, 0f, 45f }); shots.add("top_" + names[k]);
        }
        for (int v = 0; v < views.size(); v++) {
            final float[] view = views.get(v);
            final String name = shots.get(v);
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    // Volando en cada vista: si no, las fotos altas (vista general, paneles desde arriba) caen al suelo.
                    sp.getAbilities().mayfly = true;
                    sp.getAbilities().flying = true;
                    sp.onUpdateAbilities();
                    sp.teleportTo(sp.serverLevel(), at[0].getX() + view[0], at[0].getY() + view[1],
                            at[0].getZ() + view[2], view[3], view[4]);
                });
                wait = 20;
            });
            PLAN.add(() -> { capture(mc, "E0_ctm_" + name); wait = 3; });
        }
    }

    /**
     * Escaleras con textura conectada y muros con marco (modo «ctmstairs», con mundo «new:»; 2026-12-05): fila de
     * cuatro escaleras de piedra sagrada pulida, una suelta, fila de tres invertidas, una escalinata de dos de
     * ancho; muro de piedra sagrada en línea con vuelta en esquina y otro encima (alto), un poste suelto, y una
     * línea de muro de katchin cortado, vacío y pálida del HFIL ({@code E1_ctm_*}).
     */
    private static void ctmStairsPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos o = sp.blockPosition().offset(-4, 0, 6);
            at[0] = o;
            var facing = net.minecraft.world.level.block.StairBlock.FACING;
            var half = net.minecraft.world.level.block.StairBlock.HALF;
            var stairs = com.hmc.zenkai.registry.ModBlocks.POLISHED_SACRED_STONE_STAIRS.get().defaultBlockState()
                    .setValue(facing, net.minecraft.core.Direction.SOUTH);
            java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> states = new java.util.LinkedHashMap<>();
            for (int x = 0; x < 4; x++) states.put(o.offset(x, 0, 0), stairs);
            states.put(o.offset(5, 0, 0), stairs);
            var top = stairs.setValue(half, net.minecraft.world.level.block.state.properties.Half.TOP);
            for (int x = 7; x < 10; x++) states.put(o.offset(x, 0, 0), top);
            for (int x = 12; x < 14; x++) for (int k = 0; k < 3; k++) states.put(o.offset(x, k, k), stairs);
            // Pirámide 3x3 (cada escalera mirando al centro; las esquinas salen exteriores) con otra encima en el centro.
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                if (x == 0 && z == 0) continue;
                net.minecraft.core.Direction f = z == -1 ? net.minecraft.core.Direction.SOUTH : z == 1
                        ? net.minecraft.core.Direction.NORTH : x == -1 ? net.minecraft.core.Direction.EAST
                        : net.minecraft.core.Direction.WEST;
                states.put(o.offset(45 + x, 0, 1 + z), stairs.setValue(facing, f));
            }
            states.put(o.offset(45, 0, 1), com.hmc.zenkai.registry.ModBlocks.POLISHED_SACRED_STONE.get().defaultBlockState());
            states.put(o.offset(45, 1, 1), stairs);
            // La misma pirámide con las escaleras de katchin cortado y de las cinco pulidas del HFIL (x 52, 57, ...).
            java.util.List<net.minecraft.world.level.block.Block[]> others = new java.util.ArrayList<>();
            others.add(new net.minecraft.world.level.block.Block[]{com.hmc.zenkai.registry.ModBlocks.CUT_KATCHIN_STAIRS.get(),
                    com.hmc.zenkai.registry.ModBlocks.CUT_KATCHIN.get()});
            for (var b : java.util.List.of(com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_PALE_STONE,
                    com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_SCORCHED_STONE,
                    com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_VOID_STONE,
                    com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_CORRUPTED_FLESH,
                    com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_JANEMBA_BLUE_MASS)) {
                for (var fam : com.hmc.zenkai.registry.ModBlocks.buildingFamilies()) {
                    if (fam.block() == b) others.add(new net.minecraft.world.level.block.Block[]{fam.stairs().get(), b.get()});
                }
            }
            for (int i = 0; i < others.size(); i++) {
                var st = others.get(i)[0].defaultBlockState().setValue(facing, net.minecraft.core.Direction.SOUTH);
                int cx = 52 + i * 5;
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                    if (x == 0 && z == 0) continue;
                    net.minecraft.core.Direction f = z == -1 ? net.minecraft.core.Direction.SOUTH : z == 1
                            ? net.minecraft.core.Direction.NORTH : x == -1 ? net.minecraft.core.Direction.EAST
                            : net.minecraft.core.Direction.WEST;
                    states.put(o.offset(cx + x, 0, 1 + z), st.setValue(facing, f));
                }
                states.put(o.offset(cx, 0, 1), others.get(i)[1].defaultBlockState());
                states.put(o.offset(cx, 1, 1), st);
            }
            var wall = com.hmc.zenkai.registry.ModBlocks.POLISHED_SACRED_STONE_WALL.get().defaultBlockState();
            for (int x = 17; x < 21; x++) states.put(o.offset(x, 0, 0), wall);
            states.put(o.offset(20, 0, 1), wall);
            states.put(o.offset(20, 0, 2), wall);
            states.put(o.offset(18, 1, 0), wall);
            states.put(o.offset(22, 0, 0), wall);
            // Rejilla en el aire: cruces sin poste, en T y esquinas; un tramo con bloque encima (brazos altos).
            for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
                if (x % 2 == 0 || z % 2 == 0) states.put(o.offset(17 + x, 3, 4 + z), wall);
            }
            for (int x = 1; x < 4; x++) states.put(o.offset(17 + x, 4, 6), wall);
            int x0 = 25;
            for (var fam : com.hmc.zenkai.registry.ModBlocks.buildingFamilies()) {
                if (fam.block() != com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_VOID_STONE
                        && fam.block() != com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_PALE_STONE) continue;
                for (int x = 0; x < 4; x++) states.put(o.offset(x0 + 6 + x, 0, 0), fam.wall().get().defaultBlockState());
                x0 += 6;
            }
            for (int x = 0; x < 4; x++) states.put(o.offset(25 + x, 0, 0),
                    com.hmc.zenkai.registry.ModBlocks.CUT_KATCHIN_WALL.get().defaultBlockState());
            // 3x3 LLENO de muros (el caso del usuario): morado y azul del HFIL, al sur de la rejilla.
            for (var fam : com.hmc.zenkai.registry.ModBlocks.buildingFamilies()) {
                int dx = fam.block() == com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_CORRUPTED_FLESH ? 17
                        : fam.block() == com.hmc.zenkai.registry.ModBlocks.POLISHED_HFIL_JANEMBA_BLUE_MASS ? 21 : 0;
                if (dx == 0) continue;
                for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) {
                    states.put(o.offset(dx + x, 0, 14 + z), fam.wall().get().defaultBlockState());
                }
            }
            // Concreto estructural (x 82+): bloque, slab y escaleras de un color mezclados, y otro color pegado.
            for (var fam : com.hmc.zenkai.registry.ModBlocks.STRUCTURAL_CONCRETE_FAMILIES) {
                boolean red = fam.name().endsWith("_red") && !fam.name().endsWith("_dark_red");
                if (!red && !fam.name().endsWith("_white")) continue;
                var full = fam.block().get().defaultBlockState();
                var slab = fam.slab().get().defaultBlockState();
                var st = fam.stairs().get().defaultBlockState().setValue(facing, net.minecraft.core.Direction.SOUTH);
                if (!red) {
                    for (int k = 0; k < 3; k++) states.put(o.offset(88, k, 3), full);
                    states.put(o.offset(88, 0, 2), slab);
                    continue;
                }
                states.put(o.offset(94, 0, 0), st); // escalera suelta: su lateral en L
                for (int x = 82; x < 88; x++) {
                    states.put(o.offset(x, 0, 0), x < 85 ? slab : st);
                    states.put(o.offset(x, 0, 1), x < 84 ? st : full);
                    states.put(o.offset(x, 1, 2), x < 85 ? slab : st);
                    states.put(o.offset(x, 0, 2), full);
                    for (int k = 0; k < 3; k++) states.put(o.offset(x, k, 3), full);
                }
            }
            states.forEach((q, st) -> level.setBlock(q, st, 3));
            for (BlockPos q : states.keySet()) {
                var st = level.getBlockState(q);
                level.setBlock(q, net.minecraft.world.level.block.Block.updateFromNeighbourShapes(st, level, q), 3);
            }
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
            level.setDayTime(6000);
        }));
        PLAN.add(() -> wait = 40);
        // dx, dy, dz desde la primera escalera, yaw (0 = mirando al sur), pitch.
        float[][] views = {
                { 3f, 2.2f, -5f, 0f, 25f }, { -2.5f, 2.5f, -3.5f, -45f, 30f }, { 8f, 2.2f, -4f, 0f, 15f },
                { 9f, 2.5f, 1f, -90f, 15f }, { 13f, 4.5f, -4f, -25f, 30f },
                { 19.5f, 2.2f, -4.5f, 0f, 20f }, { 16f, 2.5f, -3f, -40f, 25f }, { 23.5f, 2.2f, 1.5f, 90f, 20f },
                { 19.5f, 5f, -1.5f, 0f, 70f }, { 27f, 2.2f, -4.5f, 0f, 20f }, { 33f, 2.2f, -4.5f, 0f, 20f },
                { 39f, 2.2f, -4.5f, 0f, 20f }, { 45.5f, 2f, -3.5f, 0f, 20f }, { 45.5f, 4.5f, 1.5f, 0f, 89f },
                { 43f, 2.5f, -2f, -40f, 30f }, { 6.8f, 0.9f, 0.5f, 90f, 5f }, { 3.8f, 1.3f, -1.2f, -45f, 15f },
                { 45.5f, 0.6f, -0.7f, 0f, 62f }, { 45.5f, 1.2f, 0.2f, 0f, 75f }, { 7.4f, 0.0f, 0.5f, 90f, 32f },
                { 50.5f, 1.4f, -2.2f, -35f, 35f }, { 55.5f, 1.4f, -2.2f, -35f, 35f }, { 60.5f, 1.4f, -2.2f, -35f, 35f },
                { 65.5f, 1.4f, -2.2f, -35f, 35f }, { 70.5f, 1.4f, -2.2f, -35f, 35f }, { 75.5f, 1.4f, -2.2f, -35f, 35f },
                { 85f, 1.6f, -3f, 0f, 25f }, { 80f, 1.8f, -2f, -55f, 28f }, { 85.5f, 3.5f, -1f, 0f, 55f },
                { 96.2f, 0f, 0.5f, 90f, 36f }, { 19.5f, 5f, 4.5f, 0f, 70f }, { 19.5f, 0f, 5.5f, 0f, -70f }, { 18.5f, 0.8f, 12.4f, 0f, 48f }, { 22.5f, 0.8f, 12.4f, 0f, 48f },
                { 20.5f, 3.5f, 15.5f, 0f, 90f } };
        String[] names = { "stairs_front", "stairs_diag", "stairs_top_half", "stairs_side", "staircase",
                "wall_front", "wall_diag", "wall_side", "wall_top", "wall_katchin", "wall_hfil_a", "wall_hfil_b",
                "pyramid_front", "pyramid_top", "pyramid_diag", "lone_side", "lone_diag",
                "tread_close", "tread_top_close", "lone_side_close",
                "pyr_katchin", "pyr_pale", "pyr_scorched", "pyr_void", "pyr_flesh", "pyr_blue",
                "concrete_front", "concrete_diag", "concrete_top", "concrete_lone", "wall_grid_top", "wall_grid_bottom", "wall_3x3_morado", "wall_3x3_azul", "wall_3x3_planta" };
        for (int v = 0; v < views.length; v++) {
            final float[] view = views[v];
            final String name = names[v];
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    sp.getAbilities().mayfly = true;
                    sp.getAbilities().flying = true;
                    sp.onUpdateAbilities();
                    sp.teleportTo(sp.serverLevel(), at[0].getX() + view[0], at[0].getY() + view[1],
                            at[0].getZ() + view[2], view[3], view[4]);
                });
                wait = 20;
            });
            PLAN.add(() -> { capture(mc, "E1_ctm_" + name); wait = 3; });
        }
    }

    private static void tanksPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos o = sp.blockPosition().offset(4, 0, -4);
            at[0] = o;
            var energy = com.hmc.zenkai.registry.ModBlocks.ENERGY_TANK.get().defaultBlockState();
            var fluid = com.hmc.zenkai.registry.ModBlocks.FLUID_TANK.get().defaultBlockState();
            for (int y = 0; y < 3; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) level.setBlock(o.offset(x, y, z), energy, 3);
            for (int y = 0; y < 2; y++) for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) level.setBlock(o.offset(x, y, z + 4), fluid, 3);
            level.setBlock(o.offset(0, 0, 9), energy, 3);
            level.setBlock(o.offset(0, 0, 11), fluid, 3);
            // Niveles para ver el cristal: agua al ~60 % del 3x3x2 (sube por las dos capas), energía al
            // ~40 % del 2x2x3, el suelto de energía a la mitad y el suelto de fluidos con lava (brilla).
            fillFluid(level, o.offset(0, 0, 4), net.minecraft.world.level.material.Fluids.WATER, 0.6);
            fillFluid(level, o.offset(0, 0, 11), net.minecraft.world.level.material.Fluids.LAVA, 0.5);
            fillEnergy(level, o, 0.4);
            fillEnergy(level, o.offset(0, 0, 9), 0.5);
            if (level.getBlockEntity(o.offset(0, 0, 9)) instanceof com.hmc.zenkai.content.blockentity.TransportBlockEntity t) {
                t.cycleMode(net.minecraft.core.Direction.WEST);   // salida
            }
            if (level.getBlockEntity(o.offset(0, 0, 11)) instanceof com.hmc.zenkai.content.blockentity.TransportBlockEntity t) {
                t.cycleMode(net.minecraft.core.Direction.WEST);
                t.cycleMode(net.minecraft.core.Direction.WEST);   // entrada
            }
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
        }));
        PLAN.add(() -> wait = 40);
        // dx, dy, dz desde la esquina del grupo de energía, yaw, pitch.
        float[][] views = { {-4.5f, 2.5f, -3.5f, -45f, 20f}, {6.5f, 2.5f, -3.5f, 45f, 20f},
                {-5.5f, 2.5f, 13.5f, -135f, 20f}, {7.5f, 2.5f, 13.5f, 135f, 20f},
                {-6f, 1.5f, 6f, -90f, 10f}, {1.5f, 9f, 4.5f, 0f, 89f} };
        String[] names = { "nw", "ne", "sw", "se", "west", "top" };
        for (int v = 0; v < views.length; v++) {
            final float[] view = views[v];
            final String name = names[v];
            PLAN.add(() -> {
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() + view[0], at[0].getY() + view[1],
                        at[0].getZ() + view[2], view[3], view[4]));
                wait = 20;
            });
            PLAN.add(() -> { capture(mc, "98_tanks_" + name); wait = 3; });
        }
    }

    /**
     * Consola de la cámara de gravedad (modo «gravity», con mundo «new:»): una apagada y otra encendida, las dos
     * mirando al norte sobre un escalón de piedra, vistas desde cada cara (frente, espalda, oeste, este), en
     * diagonal, de perfil a la altura del cabezal, desde arriba y como la ve un jugador de pie delante. Sirve para
     * comprobar que cada cara lee su propio mapa de textura (frente != espalda, oeste != este) y que el panel
     * inclinado baja hacia el jugador con la pantalla derecha.
     */
    /**
     * Máquinas de base con lente (modo «basemachines», con mundo «new:»; §3.8): tres filas (baliza, torreta, barrera
     * apagada) con las cinco lentes (sin, base, súper, divina, legendaria) de frente, de espaldas y desde arriba; la torreta
     * Súper apuntando a un zombi quieto e invulnerable tras unos disparos; y una cúpula Base encendida entera, con huecos
     * (70 % de daño) y parpadeando (bajo el 25 %). Capturas {@code BM_*}.
     */
    private static void baseMachinesPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[3];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos o = sp.blockPosition().offset(-4, 0, 5);
            at[0] = o;
            net.minecraft.world.level.block.Block[] rows = {
                    com.hmc.zenkai.registry.ModBlocks.TRANSMISSION_BEACON.get(),
                    com.hmc.zenkai.registry.ModBlocks.KI_TURRET.get(),
                    com.hmc.zenkai.registry.ModBlocks.BARRIER_GENERATOR.get() };
            for (int r = 0; r < rows.length; r++) {
                for (int i = 0; i < 5; i++) {
                    BlockPos q = o.offset(i * 2, 0, r * 3);
                    var state = rows[r].defaultBlockState();
                    if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
                        state = state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,
                                net.minecraft.core.Direction.NORTH);
                    }
                    level.setBlock(q, state, 3);
                    if (i == 0) continue;
                    var lens = new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.NAMEK_LENSES
                            .get(com.hmc.zenkai.feature.kichamber.KiEnergyType.byOrdinal(i - 1)).get());
                    var be = level.getBlockEntity(q);
                    if (be instanceof com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity b) {
                        b.lens().setStackInSlot(com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity.SLOT_LENS, lens);
                    } else if (be instanceof com.hmc.zenkai.content.blockentity.KiTurretBlockEntity t) {
                        t.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.SLOT_LENS, lens);
                    } else if (be instanceof com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity g) {
                        g.items().setStackInSlot(com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity.SLOT_LENS, lens);
                    }
                }
            }
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
            level.setDayTime(6000);
        }));
        PLAN.add(() -> wait = 40);
        // x, y, z relativos al centro de las filas; yaw, pitch.
        float[][] views = { {4.5f, 2.2f, -4.5f, 0f, 22f}, {4.5f, 2.2f, 11.5f, 180f, 22f}, {4.5f, 12f, 3.5f, 0f, 89f},
                {-1.5f, 1.6f, -2.0f, -45f, 18f}, {10.5f, 1.6f, -2.0f, 45f, 18f} };
        String[] names = { "front", "back", "top", "diag_w", "diag_e" };
        for (int v = 0; v < views.length; v++) {
            final float[] view = views[v];
            final String name = names[v];
            PLAN.add(() -> {
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() + view[0], at[0].getY() + view[1],
                        at[0].getZ() + view[2], view[3], view[4]));
                wait = 25;
            });
            PLAN.add(() -> { capture(mc, "BM_rows_" + name); wait = 3; });
        }
        // Primeros planos con la mira en el centro de la máquina Divina de cada fila: se ve también el contorno de selección.
        String[] rowNames = { "beacon", "turret", "barrier" };
        for (int r = 0; r < 3; r++) {
            final int row = r;
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    BlockPos t = at[0].offset(6, 0, row * 3);
                    double x = t.getX() + 0.5 - 1.3, y = t.getY() + 0.9 - sp.getEyeHeight(), z = t.getZ() + 0.5 - 1.3;
                    double ex = 1.3, ey = (t.getY() + 0.45) - (y + sp.getEyeHeight()), ez = 1.3;
                    float yaw = (float) Math.toDegrees(Math.atan2(-ex, ez));
                    float pitch = (float) Math.toDegrees(-Math.atan2(ey, Math.sqrt(ex * ex + ez * ez)));
                    sp.teleportTo(sp.serverLevel(), x, y, z, yaw, pitch);
                });
                wait = 25;
            });
            PLAN.add(() -> { capture(mc, "BM_close_" + rowNames[row]); wait = 3; });
        }
        // Torreta Súper apuntando: zombi quieto e invulnerable en diagonal, unos disparos de verdad.
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos t = at[0].offset(30, 0, 0);
            at[1] = t;
            level.setBlock(t, com.hmc.zenkai.registry.ModBlocks.KI_TURRET.get().defaultBlockState(), 3);
            if (!(level.getBlockEntity(t) instanceof com.hmc.zenkai.content.blockentity.KiTurretBlockEntity be)) return;
            be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.SLOT_LENS,
                    new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.NAMEK_LENSES
                            .get(com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER).get()));
            be.fillEnergyForTests(10_000);
            be.tank().fill(new net.neoforged.neoforge.fluids.FluidStack(
                    com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE.fluid().source().get(), 1000),
                    net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            // El mundo nuevo nace en Pacífico y ahí un zombi se borra al momento: la torreta no tendría a quién apuntar.
            level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
            var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            if (z == null) return;
            z.moveTo(t.getX() + 4.5, t.getY(), t.getZ() + 5.5, 0f, 0f);
            z.setNoAi(true);
            z.setInvulnerable(true);
            z.setPersistenceRequired();
            level.addFreshEntity(z);
        }));
        PLAN.add(() -> wait = 20);
        PLAN.add(() -> onServer(mc, sp -> {
            if (sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.KiTurretBlockEntity be) {
                be.tryShoot(sp.serverLevel());
            }
            sp.teleportTo(sp.serverLevel(), at[1].getX() - 2.0, at[1].getY() + 2.4, at[1].getZ() - 2.0, -40f, 30f);
        }));
        PLAN.add(() -> wait = 30);
        PLAN.add(() -> { capture(mc, "BM_turret_aim"); wait = 3; });
        PLAN.add(() -> onServer(mc, sp -> {
            if (sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.KiTurretBlockEntity be) {
                be.tryShoot(sp.serverLevel());
            }
        }));
        PLAN.add(() -> wait = 1);
        PLAN.add(() -> { capture(mc, "BM_turret_recoil"); wait = 3; });
        // Cúpula Base encendida (radio 12): entera, con huecos y parpadeando.
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos g = at[0].offset(0, 0, 70);
            at[2] = g;
            level.setBlock(g, com.hmc.zenkai.registry.ModBlocks.BARRIER_GENERATOR.get().defaultBlockState(), 3);
            if (!(level.getBlockEntity(g) instanceof com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity be)) return;
            be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity.SLOT_LENS,
                    new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.NAMEK_LENSES
                            .get(com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE).get()));
            be.fillEnergyForTests(200_000);   // setForTests recorta al búfer
            sp.teleportTo(level, g.getX() + 0.5, g.getY() + 8, g.getZ() - 22.0, 0f, 15f);
        }));
        PLAN.add(() -> wait = 60);
        PLAN.add(() -> { capture(mc, "BM_dome_full"); wait = 3; });
        PLAN.add(() -> onServer(mc, sp -> {
            if (sp.serverLevel().getBlockEntity(at[2]) instanceof com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity be) {
                be.absorb(sp.serverLevel(), be.maxIntegrity() * 0.7);
            }
        }));
        PLAN.add(() -> wait = 30);
        PLAN.add(() -> { capture(mc, "BM_dome_holes"); wait = 3; });
        PLAN.add(() -> onServer(mc, sp -> {
            if (sp.serverLevel().getBlockEntity(at[2]) instanceof com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity be) {
                be.absorb(sp.serverLevel(), be.maxIntegrity() * 0.15);
            }
        }));
        PLAN.add(() -> wait = 30);
        PLAN.add(() -> { capture(mc, "BM_dome_flicker_a"); wait = 2; });
        PLAN.add(() -> { capture(mc, "BM_dome_flicker_b"); wait = 2; });
        PLAN.add(() -> { capture(mc, "BM_dome_flicker_c"); wait = 3; });
        PLAN.add(() -> onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[2].getX() + 2.5, at[2].getY() + 1.6,
                at[2].getZ() - 2.0, 20f, 20f)));
        PLAN.add(() -> wait = 25);
        PLAN.add(() -> { capture(mc, "BM_barrier_on_close"); wait = 3; });
    }

    private static void gravityPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos o = sp.blockPosition().offset(0, 0, 5);
            at[0] = o.above();
            var console = com.hmc.zenkai.registry.ModBlocks.GRAVITY_CHAMBER.get().defaultBlockState();
            var stone = net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState();
            level.setBlock(o, stone, 3);
            level.setBlock(o.offset(4, 0, 0), stone, 3);
            level.setBlock(o.above(), console, 3);
            level.setBlock(o.offset(4, 1, 0), console.setValue(com.hmc.zenkai.content.block.GravityChamberBlock.ACTIVE, true), 3);
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
            level.setDayTime(6000);
        }));
        PLAN.add(() -> wait = 40);
        // dx, dy (pies, desde la base de la consola), dz desde el centro de la consola, yaw, pitch; el último campo
        // es 1 para la encendida (4 bloques al este).
        float[][] views = {
                {0f, 0.2f, -2.3f, 0f, 12f, 0}, {0f, 0.2f, 2.3f, 180f, 12f, 0},
                {-2.3f, 0.2f, 0f, -90f, 12f, 0}, {2.3f, 0.2f, 0f, 90f, 12f, 0},
                {-1.7f, 0.4f, -1.7f, -45f, 20f, 0}, {1.7f, 0.4f, 1.7f, 135f, 20f, 0},
                {-2.2f, -1.0f, 0f, -90f, 4f, 0}, {2.2f, -1.0f, 0f, 90f, 4f, 0},
                {0f, 2.6f, 0.01f, 0f, 89f, 0}, {0f, 0f, -1.6f, 0f, 24f, 0},
                {0f, 0f, -1.6f, 0f, 24f, 1}, {-1.7f, 0.4f, -1.7f, -45f, 20f, 1} };
        String[] names = { "front", "back", "west", "east", "diag_nw", "diag_se", "profile_west", "profile_east",
                "top", "player_view", "on_player_view", "on_diag_nw" };
        for (int v = 0; v < views.length; v++) {
            final float[] view = views[v];
            final String name = names[v];
            PLAN.add(() -> {
                double cx = at[0].getX() + 0.5 + (view[5] > 0 ? 4 : 0), cz = at[0].getZ() + 0.5;
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), cx + view[0], at[0].getY() + view[1],
                        cz + view[2], view[3], view[4]));
                wait = 20;
            });
            PLAN.add(() -> { capture(mc, "A9_gravity_" + name); wait = 3; });
        }
    }

    /**
     * Drones de entrenamiento (modo «drones», con mundo «new:»; Fase 4): sala esférica de CRISTAL de radio 6 (4 drones)
     * con la consola a ×10 y cuatro drones con desgaste 0..3. Captura la pantalla en la vista Drones parada y con una
     * ronda en marcha, la ronda pasiva desde dentro (todos pendientes y luego dos golpeados, ojo verde) y la agresiva
     * (disparando), más una vista desde fuera a través del cristal.
     */
    private static void dronesPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        final int radius = 6;
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos console = sp.blockPosition().offset(0, 0, 9);
            at[0] = console;
            level.setBlock(console, com.hmc.zenkai.registry.ModBlocks.GRAVITY_CHAMBER.get().defaultBlockState(), 3);
            if (!(level.getBlockEntity(console) instanceof com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity be)) return;
            be.setRadiusForTests(radius);
            BlockPos c = com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity.sphereCenter(console, radius);
            for (int dx = -radius; dx <= radius; dx++) for (int dy = -radius; dy <= radius; dy++) for (int dz = -radius; dz <= radius; dz++) {
                BlockPos q = c.offset(dx, dy, dz);
                if (!q.equals(console) && com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity.insideSphere(dx, dy, dz, radius))
                    level.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            }
            for (long k : be.shell()) level.setBlock(BlockPos.of(k), net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState(), 2);
            be.upgradeHandler().setStackInSlot(0, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.GRAVITY_UPGRADE_COPPER.get()));
            be.setTargetGravityForTests(10);
            be.fillEnergyForTests(200_000);
            for (int i = 0; i < 4; i++) {
                var d = new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.TRAINING_DRONE.get());
                d.setDamageValue(i * 3);
                be.droneHandler().setStackInSlot(i, d);
            }
            be.cycleDroneDifficulty();       // Normal -> Difícil: que se vea la esquiva y el daño mayor
            be.cycleDroneDifficulty();
            be.revalidateNow();
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
            sp.teleportTo(level, console.getX() + 0.5, console.getY() + 2, console.getZ() - 3.5, 0f, 10f);
            level.setDayTime(6000);
        }));
        PLAN.add(() -> wait = 60);
        Runnable openScreen = () -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity be)
                    sp.openMenu(be, buf -> { buf.writeBlockPos(at[0]); buf.writeBoolean(true); });
            });
            com.hmc.zenkai.client.gui.screens.GravityChamberScreen.devSetDroneView(true);
            wait = 25;
        };
        PLAN.add(openScreen);
        PLAN.add(() -> { capture(mc, "D0_drones_screen_idle"); wait = 3; });
        PLAN.add(() -> { com.hmc.zenkai.client.gui.screens.GravityChamberScreen.devSetDroneView(false); wait = 5; });
        PLAN.add(() -> { capture(mc, "D0b_gravity_view"); com.hmc.zenkai.client.gui.screens.GravityChamberScreen.devSetDroneView(true); wait = 5; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity be) be.pressRound(sp);
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "D1_drones_screen_running"); mc.setScreen(null); wait = 30; });
        PLAN.add(() -> { capture(mc, "D2_drones_passive"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (!(sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity be)) return;
                var list = sp.serverLevel().getEntitiesOfClass(com.hmc.zenkai.content.entity.misc.TrainingDroneEntity.class,
                        new net.minecraft.world.phys.AABB(at[0]).inflate(12));
                for (int i = 0; i < Math.min(2, list.size()); i++) be.droneRound().onDroneHit(sp.serverLevel(), list.get(i), sp);
            });
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "D3_drones_passive_two_hit"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() + 0.5, at[0].getY() + 1.6, at[0].getZ() - 2.5, 0f, 25f));
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "D4_drones_passive_close"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (!(sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity be)) return;
                be.pressRound(sp);          // cancela la pasiva
                be.toggleDroneMode();
                be.pressRound(sp);          // empieza la agresiva
                sp.teleportTo(sp.serverLevel(), at[0].getX() + 0.5, at[0].getY() + 2, at[0].getZ() - 3.5, 0f, 10f);
            });
            wait = 50;
        });
        PLAN.add(() -> { capture(mc, "D5_drones_aggressive_a"); wait = 25; });
        PLAN.add(() -> { capture(mc, "D6_drones_aggressive_b"); wait = 3; });
        PLAN.add(openScreen);
        PLAN.add(() -> { capture(mc, "D7_drones_screen_aggressive"); mc.setScreen(null); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() + 0.5, at[0].getY() + 6, at[0].getZ() - 11, 0f, 15f));
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "D8_drones_from_outside"); wait = 3; });
        // Resultado de la última ronda en la vista Drones y el estado más largo de la vista Gravedad (sin mejora).
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.teleportTo(sp.serverLevel(), at[0].getX() + 0.5, at[0].getY() + 2, at[0].getZ() - 3.5, 0f, 10f);
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity be)
                    be.droneRound().cancel(sp.serverLevel());
            });
            wait = 10;
        });
        PLAN.add(openScreen);
        PLAN.add(() -> { capture(mc, "D9_drones_last_result"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity be)
                    be.upgradeHandler().setStackInSlot(0, net.minecraft.world.item.ItemStack.EMPTY);
            });
            com.hmc.zenkai.client.gui.screens.GravityChamberScreen.devSetDroneView(false);
            wait = 15;
        });
        PLAN.add(() -> { capture(mc, "DA_gravity_no_upgrade"); mc.setScreen(null); wait = 3; });
    }

    /**
     * Motor de Ki (modo «motor», con mundo «new:», necesita Create en run/mods): dos motores, uno con el eje
     * mirando al jugador y otro de espaldas, vistos de frente, de espaldas y en diagonal; luego la pantalla
     * en modo motor (FE a medias, Ki Súper en el tanque, un puerto en Tirar y otro en Nada) y en modo dínamo.
     */
    private static void motorPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos pos = sp.blockPosition().offset(3, 0, 0);
            at[0] = pos;
            var motor = com.hmc.zenkai.registry.ModBlocks.KI_MOTOR.get().defaultBlockState();
            var facing = com.hmc.zenkai.compat.create.KiMotorBlock.FACING;
            level.setBlock(pos, motor.setValue(facing, net.minecraft.core.Direction.WEST), 3);
            level.setBlock(pos.offset(0, 0, 2), motor.setValue(facing, net.minecraft.core.Direction.EAST), 3);
            level.setBlock(pos.offset(0, 0, -2), motor.setValue(facing, net.minecraft.core.Direction.UP), 3);
            // Con FE para que giren, y un generador con carbón al lado: su rejilla solo se anima encendido.
            for (BlockPos m : new BlockPos[]{pos, pos.offset(0, 0, 2), pos.offset(0, 0, -2)}) {
                if (level.getBlockEntity(m) instanceof com.hmc.zenkai.compat.create.KiMotorBlockEntity be) {
                    be.energyAt(null).receiveEnergy(Integer.MAX_VALUE, false);
                }
            }
            BlockPos gen = pos.offset(0, 0, 4);
            level.setBlock(gen, com.hmc.zenkai.registry.ModBlocks.ENERGY_GENERATOR.get().defaultBlockState(), 3);
            var slots = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, gen, null);
            for (int i = 0; slots != null && i < slots.getSlots(); i++) {
                if (slots.insertItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL, 16), false).getCount() < 16) break;
            }
            sp.teleportTo(level, sp.getX(), sp.getY(), sp.getZ(), -90f, 0f);
        }));
        PLAN.add(() -> wait = 40);
        PLAN.add(() -> { capture(mc, "99_ki_motor_front"); wait = 3; });
        float[][] views = { {-1.5f, 1.2f, -2.5f, -45f, 25f}, {5.5f, 1.2f, 3.5f, 135f, 25f}, {1.5f, 0.6f, 0.5f, -90f, 20f} };
        String[] names = { "diag_front", "diag_back", "close" };
        for (int v = 0; v < views.length; v++) {
            final float[] view = views[v];
            final String name = names[v];
            PLAN.add(() -> {
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() + view[0], at[0].getY() + view[1],
                        at[0].getZ() + view[2], view[3], view[4]));
                wait = 20;
            });
            PLAN.add(() -> { capture(mc, "99_ki_motor_" + name); wait = 3; });
        }
        // Dos instantes de lo mismo: el eje y la rejilla tienen que haber cambiado.
        PLAN.add(() -> { onServer(mc, sp -> lookAt(sp, at[0], -1.4, -0.1, 0)); wait = 20; });
        PLAN.add(() -> { capture(mc, "99_ki_motor_shaft_a"); wait = 2; });
        PLAN.add(() -> { capture(mc, "99_ki_motor_shaft_b"); wait = 3; });
        PLAN.add(() -> { onServer(mc, sp -> lookAt(sp, at[0].offset(0, 0, 4), -1.2, 1.2, 0)); wait = 20; });
        PLAN.add(() -> { capture(mc, "99_generator_top_a"); wait = 7; });
        PLAN.add(() -> { capture(mc, "99_generator_top_b"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.teleportTo(sp.serverLevel(), at[0].getX() - 2.5, at[0].getY(), at[0].getZ() + 0.5, -90f, 0f);
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.compat.create.KiMotorBlockEntity be) {
                    var e = be.energyAt(null);
                    e.receiveEnergy(e.getMaxEnergyStored(), false);   // lleno: si no, el fluido se convierte y el tanque sale vacío
                    be.tank().fill(new net.neoforged.neoforge.fluids.FluidStack(
                            com.hmc.zenkai.registry.ModFluids.KI_SUPER.source().get(), be.tank().getCapacity() / 2),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                    be.cyclePort(net.minecraft.core.Direction.SOUTH, false);
                    be.cyclePort(net.minecraft.core.Direction.SOUTH, false);   // Tirar
                    for (int i = 0; i < 3; i++) be.cyclePort(net.minecraft.core.Direction.UP, true);   // Nada
                }
            });
            wait = 30;
        });
        PLAN.add(() -> { mc.setScreen(com.hmc.zenkai.client.gui.screens.KiMotorScreen.forShots(at[0])); wait = 30; });
        PLAN.add(() -> { capture(mc, "99_ki_motor_gui_motor"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.compat.create.KiMotorBlockEntity be) {
                    be.setMode(com.hmc.zenkai.compat.create.KiMotorControl.Mode.GENERATOR);
                }
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "99_ki_motor_gui_dynamo"); mc.setScreen(null); wait = 5; });
    }

    /**
     * Tanda de tecnología 0.7.0 (modo «tech», con mundo «new:»): los cuatro ki derramados con agua y lava al
     * lado (interacciones), la pantalla del tanque de energía con una batería, la del de fluidos con Ki Súper y
     * un cubo vacío, y, con Create, el motor con su cruz.
     */
    private static void techPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos o = sp.blockPosition().offset(4, 0, -4);
            at[0] = o;
            var kis = com.hmc.zenkai.feature.kichamber.KiEnergyType.values();
            for (int i = 0; i < kis.length; i++) {
                BlockPos p = o.offset(0, 0, i * 3);
                level.setBlock(p, kis[i].fluid().source().get().defaultFluidState().createLegacyBlock(), 3);
            }
            // Agua y lava a un bloque de distancia del Base y del Súper: al fluir, se solidifican.
            level.setBlock(o.offset(2, 0, 0), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
            level.setBlock(o.offset(2, 0, 3), net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState(), 3);
            sp.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.WRENCH.get()));
            sp.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.KI_DIVINE_BUCKET.get()));
            sp.getInventory().setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BUCKET, 4));
            sp.getInventory().setItem(3, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get()));
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
            sp.teleportTo(level, o.getX() - 4.5, o.getY() + 3.5, o.getZ() + 4.5, -90f, 35f);
        }));
        PLAN.add(() -> wait = 100);   // que fluyan y reaccionen
        PLAN.add(() -> { capture(mc, "A0_ki_fluids_world"); wait = 3; });

        // Tanques: uno de energía al 50 % con una batería vacía en «cargar» y uno de fluidos con Ki Súper.
        final BlockPos[] tanks = new BlockPos[2];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos e = at[0].offset(-3, 0, -3), f = at[0].offset(-3, 0, -6);
            tanks[0] = e; tanks[1] = f;
            level.setBlock(e, com.hmc.zenkai.registry.ModBlocks.ENERGY_TANK.get().defaultBlockState(), 3);
            level.setBlock(f, com.hmc.zenkai.registry.ModBlocks.FLUID_TANK.get().defaultBlockState(), 3);
            sp.getAbilities().flying = false;
            sp.onUpdateAbilities();
            sp.teleportTo(level, e.getX() - 2.5, e.getY(), e.getZ() + 0.5, -90f, 0f);
        }));
        PLAN.add(() -> wait = 30);
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            fillEnergy(level, tanks[0], 0.5);
            fillFluid(level, tanks[1], com.hmc.zenkai.registry.ModFluids.KI_SUPER.source().get(), 0.4);
            if (level.getBlockEntity(tanks[0]) instanceof com.hmc.zenkai.content.blockentity.EnergyTransportBlockEntity t) {
                t.items().setStackInSlot(0, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get()));
            }
            if (level.getBlockEntity(tanks[1]) instanceof com.hmc.zenkai.content.blockentity.FluidTransportBlockEntity t) {
                t.items().setStackInSlot(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BUCKET, 3));
            }
            var st = level.getBlockState(tanks[0]);
            st.useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(tanks[0].getCenter(),
                    net.minecraft.core.Direction.WEST, tanks[0], false));
        }));
        PLAN.add(() -> wait = 40);
        PLAN.add(() -> { capture(mc, "A1_tank_energy_gui"); if (mc.player != null) mc.player.closeContainer(); wait = 10; });
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            var st = level.getBlockState(tanks[1]);
            st.useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(tanks[1].getCenter(),
                    net.minecraft.core.Direction.WEST, tanks[1], false));
        }));
        PLAN.add(() -> wait = 40);
        PLAN.add(() -> { capture(mc, "A2_tank_fluid_gui"); if (mc.player != null) mc.player.closeContainer(); wait = 10; });

        if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            final BlockPos[] motor = new BlockPos[1];
            PLAN.add(() -> onServer(mc, sp -> {
                var level = sp.serverLevel();
                BlockPos m = tanks[0].offset(0, 0, 3);
                motor[0] = m;
                level.setBlock(m, com.hmc.zenkai.registry.ModBlocks.KI_MOTOR.get().defaultBlockState()
                        .setValue(com.hmc.zenkai.compat.create.KiMotorBlock.FACING, net.minecraft.core.Direction.NORTH), 3);
                sp.teleportTo(level, m.getX() - 2.5, m.getY(), m.getZ() + 0.5, -90f, 0f);
            }));
            PLAN.add(() -> wait = 30);
            PLAN.add(() -> { mc.setScreen(com.hmc.zenkai.client.gui.screens.KiMotorScreen.forShots(motor[0])); wait = 25; });
            PLAN.add(() -> { capture(mc, "A4_ki_motor_cross"); mc.setScreen(null); wait = 5; });
        }
    }

    /**
     * Único sitio que nombra PonderUI. Va en una clase anidada aparte: la JVM verifica las lambdas de
     * ScreenShots al cargarla y resolvería PonderUI aunque no se ejecutaran, rompiendo el arranque sin Create.
     */
    private static final class PonderBridge {
        static void open(Minecraft mc, net.minecraft.world.item.ItemStack stack) {
            mc.setScreen(net.createmod.ponder.foundation.ui.PonderUI.of(stack));
        }

        static void seek(Minecraft mc, int time) {
            if (mc.screen instanceof net.createmod.ponder.foundation.ui.PonderUI ui) ui.seekToTime(time);
        }
    }

    /**
     * Escenas Ponder de la tecnología (modo «ponder», con mundo «new:»): abre la escena de cada bloque como el
     * botón «?» de su tooltip y la captura dos veces, al poco de empezar y avanzada con seekToTime.
     * Nombra PonderUI solo dentro de las lambdas: sin Ponder este plan no se usa y la clase no se carga.
     */
    private static void ponderPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        java.util.List<java.util.function.Supplier<? extends net.minecraft.world.level.ItemLike>> items = java.util.List.of(
                com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER, com.hmc.zenkai.registry.ModBlocks.ENERGY_CABLE,
                com.hmc.zenkai.registry.ModBlocks.FLUID_PIPE, com.hmc.zenkai.registry.ModBlocks.ENERGY_TANK,
                com.hmc.zenkai.registry.ModItems.WRENCH, com.hmc.zenkai.registry.ModBlocks.KI_MOTOR);
        String[] names = {"chamber", "cables", "pipes", "tanks", "wrench", "motor"};
        for (int i = 0; i < items.size(); i++) {
            final int k = i;
            PLAN.add(() -> {
                PonderBridge.open(mc, new net.minecraft.world.item.ItemStack(items.get(k).get()));
                wait = 80;
            });
            PLAN.add(() -> { capture(mc, "B" + k + "_ponder_" + names[k] + "_a"); wait = 2; });
            PLAN.add(() -> {
                PonderBridge.seek(mc, 260);
                wait = 40;
            });
            PLAN.add(() -> { capture(mc, "B" + k + "_ponder_" + names[k] + "_b"); mc.setScreen(null); wait = 10; });
        }
    }

    /** Tubería de ítems (modo «itempipe», con mundo «new:»): cofre, tres tuberías y barril, con la llave, y su escena. */
    private static void itemPipePlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos o = sp.blockPosition().offset(3, 0, 0);
            at[0] = o;
            level.setBlock(o.north(2), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
            for (int z = -1; z <= 1; z++) {
                level.setBlock(o.offset(0, 0, z), com.hmc.zenkai.registry.ModBlocks.ITEM_PIPE.get().defaultBlockState(), 3);
            }
            level.setBlock(o.south(2), net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState(), 3);
            if (level.getBlockEntity(o.north()) instanceof com.hmc.zenkai.content.blockentity.TransportBlockEntity t) {
                t.setMode(net.minecraft.core.Direction.NORTH, com.hmc.zenkai.feature.transport.SideMode.PULL);
            }
            sp.getInventory().selected = 0;
            sp.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.WRENCH.get()));
            sp.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModBlocks.ITEM_PIPE.get(), 6));
            lookAt(sp, o, -2.4, 0.6, 1.0);
        }));
        PLAN.add(() -> wait = 50);
        PLAN.add(() -> { capture(mc, "A0_item_pipes"); wait = 3; });
        PLAN.add(() -> {
            PonderBridge.open(mc, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModBlocks.ITEM_PIPE.get()));
            wait = 80;
        });
        PLAN.add(() -> { PonderBridge.seek(mc, 260); wait = 40; });
        PLAN.add(() -> { capture(mc, "A1_item_pipes_ponder"); mc.setScreen(null); wait = 10; });
    }

    /**
     * Llave y ranuras (modo «wrench», con mundo «new:»): sombreado de puertos con la llave en la mano sobre un
     * tanque con una cara de cada modo y sobre el Motor de Ki (canal energía y canal fluido), y las pantallas del
     * generador (tres ranuras de carga) y del tanque de energía (3 + 3).
     */
    private static void wrenchPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[4];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos tank = sp.blockPosition().offset(3, 0, 0);
            at[0] = tank;
            at[1] = tank.offset(0, 0, 3);
            at[2] = tank.offset(0, 0, -3);
            at[3] = tank.offset(0, 0, -6);
            level.setBlock(tank, com.hmc.zenkai.registry.ModBlocks.FLUID_TANK.get().defaultBlockState(), 3);
            if (level.getBlockEntity(tank) instanceof com.hmc.zenkai.content.blockentity.TransportBlockEntity t) {
                t.setMode(net.minecraft.core.Direction.WEST, com.hmc.zenkai.feature.transport.SideMode.PUSH);
                t.setMode(net.minecraft.core.Direction.UP, com.hmc.zenkai.feature.transport.SideMode.PULL);
                t.setMode(net.minecraft.core.Direction.SOUTH, com.hmc.zenkai.feature.transport.SideMode.NONE);
            }
            if (net.neoforged.fml.ModList.get().isLoaded("create")) {
                level.setBlock(at[1], com.hmc.zenkai.registry.ModBlocks.KI_MOTOR.get().defaultBlockState()
                        .setValue(com.hmc.zenkai.compat.create.KiMotorBlock.FACING, net.minecraft.core.Direction.EAST), 3);
                if (level.getBlockEntity(at[1]) instanceof com.hmc.zenkai.feature.sideconfig.SideModeConfigurable c) {
                    c.setSideMode(com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel.ENERGY,
                            net.minecraft.core.Direction.WEST, com.hmc.zenkai.feature.transport.SideMode.PULL);
                    c.setSideMode(com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel.FLUID,
                            net.minecraft.core.Direction.WEST, com.hmc.zenkai.feature.transport.SideMode.NONE);
                    c.setSideMode(com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel.FLUID,
                            net.minecraft.core.Direction.UP, com.hmc.zenkai.feature.transport.SideMode.PUSH);
                }
            }
            level.setBlock(at[2], com.hmc.zenkai.registry.ModBlocks.ENERGY_GENERATOR.get().defaultBlockState(), 3);
            level.setBlock(at[3], com.hmc.zenkai.registry.ModBlocks.ENERGY_TANK.get().defaultBlockState(), 3);
            sp.getInventory().selected = 0;
            sp.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.WRENCH.get()));
            sp.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get()));
            // Mirando al tanque desde arriba-izquierda: se ven la cara oeste, la de arriba y la sur.
            lookAt(sp, tank, -1.6, 1.0, 2.2);
        }));
        PLAN.add(() -> wait = 40);
        PLAN.add(() -> { capture(mc, "C0_wrench_tank"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> lookAt(sp, at[1], -1.6, 1.0, 2.2));
            wait = 25;
        });
        PLAN.add(() -> { capture(mc, "C1_wrench_motor_energy"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> net.minecraft.world.item.component.CustomData.update(
                    net.minecraft.core.component.DataComponents.CUSTOM_DATA, sp.getMainHandItem(), t -> t.putInt("Mode", 1)));
            wait = 15;
        });
        PLAN.add(() -> { capture(mc, "C2_wrench_motor_fluid"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.teleportTo(sp.serverLevel(), at[2].getX() - 2.5, at[2].getY(), at[2].getZ() + 0.5, -90f, 0f);
                var st = sp.serverLevel().getBlockState(at[2]);
                st.useWithoutItem(sp.serverLevel(), sp, new net.minecraft.world.phys.BlockHitResult(at[2].getCenter(),
                        net.minecraft.core.Direction.WEST, at[2], false));
            });
            wait = 40;
        });
        PLAN.add(() -> { capture(mc, "C3_generator_gui"); if (mc.player != null) mc.player.closeContainer(); wait = 10; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                fillEnergy(level, at[3], 0.6);
                if (level.getBlockEntity(at[3]) instanceof com.hmc.zenkai.content.blockentity.EnergyTransportBlockEntity t) {
                    t.items().setStackInSlot(0, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get()));
                    t.items().setStackInSlot(4, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.ENERGY_BATTERY.get()));
                }
                var st = level.getBlockState(at[3]);
                st.useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(at[3].getCenter(),
                        net.minecraft.core.Direction.WEST, at[3], false));
            });
            wait = 40;
        });
        PLAN.add(() -> { capture(mc, "C4_tank_energy_gui"); if (mc.player != null) mc.player.closeContainer(); wait = 10; });
        // Tanque de energía de 1x2 cargado con una placa de Tirar en la cara oeste de abajo (el nivel debe verse
        // ALREDEDOR de la placa) y un cable pegado a esa cara (sombreado de la llave sin paneles flotando).
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos t = at[3];
            level.setBlock(t.above(), com.hmc.zenkai.registry.ModBlocks.ENERGY_TANK.get().defaultBlockState(), 3);
            level.setBlock(t.west(), com.hmc.zenkai.registry.ModBlocks.ENERGY_CABLE.get().defaultBlockState(), 3);
            if (level.getBlockEntity(t) instanceof com.hmc.zenkai.content.blockentity.TransportBlockEntity b) {
                b.setMode(net.minecraft.core.Direction.WEST, com.hmc.zenkai.feature.transport.SideMode.PULL);
            }
        }));
        PLAN.add(() -> wait = 30);
        PLAN.add(() -> onServer(mc, sp -> fillEnergy(sp.serverLevel(), at[3], 0.95)));
        PLAN.add(() -> {
            onServer(mc, sp -> {
                net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                        sp.getMainHandItem(), tag -> tag.putInt("Mode", 0));
                lookAt(sp, at[3].west(), -2.2, 0.2, 1.4);
            });
            wait = 40;
        });
        PLAN.add(() -> { capture(mc, "C5_tank_plate_fill_cable_overlay"); wait = 3; });
        // Modo Rotar sobre el generador: se gira con el evento real (una llamada a la misma ruta que el clic).
        PLAN.add(() -> {
            onServer(mc, sp -> {
                net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                        sp.getMainHandItem(), tag -> tag.putInt("Mode", 2));
                var hit = new net.minecraft.world.phys.BlockHitResult(at[2].getCenter(), net.minecraft.core.Direction.WEST, at[2], false);
                var ev = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
                        sp, net.minecraft.world.InteractionHand.MAIN_HAND, at[2], hit);
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(ev);
                Zenkai.LOGGER.info("ScreenShots: generador tras rotar = {}", sp.serverLevel().getBlockState(at[2]));
                lookAt(sp, at[2], -2.2, 0.2, 1.4);
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "C6_rotate_generator"); wait = 3; });
    }

    /** Coloca al jugador en target + (dx, dy, dz) mirando al CENTRO del bloque (para que la mira lo apunte). */
    private static void lookAt(net.minecraft.server.level.ServerPlayer sp, BlockPos target, double dx, double dy, double dz) {
        double x = target.getX() + 0.5 + dx, y = target.getY() + dy, z = target.getZ() + 0.5 + dz;
        double ex = target.getX() + 0.5 - x, ey = target.getY() + 1.1 - (y + sp.getEyeHeight()), ez = target.getZ() + 0.5 - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-ex, ez));
        float pitch = (float) Math.toDegrees(-Math.atan2(ey, Math.sqrt(ex * ex + ez * ez)));
        sp.teleportTo(sp.serverLevel(), x, y, z, yaw, pitch);
    }

    private static void fillFluid(net.minecraft.server.level.ServerLevel level, BlockPos pos,
                                  net.minecraft.world.level.material.Fluid fluid, double fraction) {
        if (!(level.getBlockEntity(pos) instanceof com.hmc.zenkai.content.blockentity.FluidTransportBlockEntity t)) return;
        var h = t.fluidAt(null);
        int want = (int) (h.getTankCapacity(0) * fraction);
        for (int i = 0; i < 5000 && h.getFluidInTank(0).getAmount() < want; i++) {
            int n = Math.min(2_000, want - h.getFluidInTank(0).getAmount());
            if (h.fill(new net.neoforged.neoforge.fluids.FluidStack(fluid, n),
                    net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE) <= 0) break;
        }
    }

    private static void fillEnergy(net.minecraft.server.level.ServerLevel level, BlockPos pos, double fraction) {
        if (!(level.getBlockEntity(pos) instanceof com.hmc.zenkai.content.blockentity.EnergyTransportBlockEntity t)) return;
        var e = t.energyAt(null);
        int want = (int) (e.getMaxEnergyStored() * fraction);
        for (int i = 0; i < 100_000 && e.getEnergyStored() < want; i++) {
            if (e.receiveEnergy(want - e.getEnergyStored(), false) <= 0) break;
        }
    }

    private static void wishesPlan(Minecraft mc) {
        shot(mc, "70_wish_main", ShenlongWishScreen::new);
        shot(mc, "71_wish_immortal", () -> new ImmortalWishScreen(null));
        shot(mc, "72_wish_legendary", () -> new LegendaryWishScreen(null));
        shot(mc, "73_wish_revive_player", () -> new RevivePlayerWishScreen(null));
        shot(mc, "74_wish_revive_pet", () -> new RevivePetWishScreen(null));
        shot(mc, "75_wish_enchant_villager", () -> new EnchantVillagerWishScreen(null));
        shot(mc, "76_wish_training_points", () -> new TrainingPointsWishScreen(null));
        shot(mc, "77_wish_potential", () -> new PotentialWishScreen(null));
    }

    /** Solo el hub y los minijuegos de Training (rediseño de la plantilla de minijuegos). */
    private static void trainingPlan(Minecraft mc) {
        shot(mc, "12_tab_training", TrainingHubScreen::new);
        shot(mc, "30_training_shadow", ShadowTrainingScreen::new);
        shot(mc, "31_training_meditation", MeditationScreen::new);
        shot(mc, "32_training_target", TargetPracticeScreen::new);
    }

    /**
     * Máquina de fabricación (modo «fabricator», con mundo «new:»): pestaña Fabricar pausada y en marcha, pestaña
     * Atributos vacía, con pieza imbuida + sangre (Ki Base), con una pieza que pide Ki Súper y Base en el tanque
     * (rojo) y con Ki Divino (la mitad). Primero en el idioma del juego y luego en es_mx (se restaura al acabar).
     * Con JEI en run/mods, además las tres categorías propias (fabricación, imbuir, sangre). Prefijo F.
     */
    private static void fabricatorPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[4];   // 0 = fabricadora, 1 = estación de imbuido, 2 = infusora, 3 = triturador
        final String originalLang = mc.options.languageCode;
        PLAN.add(() -> onServer(mc, sp -> {
            BlockPos pos = sp.blockPosition().offset(2, 0, 0);
            at[0] = pos;
            sp.serverLevel().setBlock(pos, com.hmc.zenkai.registry.ModBlocks.ARMOR_FABRICATOR.get().defaultBlockState(), 3);
            at[1] = pos.offset(0, 0, -2);
            sp.serverLevel().setBlock(at[1], com.hmc.zenkai.registry.ModBlocks.IMBUING_STATION.get().defaultBlockState(), 3);
            at[2] = pos.offset(0, 0, -4);
            sp.serverLevel().setBlock(at[2], com.hmc.zenkai.registry.ModBlocks.KI_INFUSER.get().defaultBlockState(), 3);
            at[3] = pos.offset(0, 0, 4);
            sp.serverLevel().setBlock(at[3], com.hmc.zenkai.registry.ModBlocks.CRUSHER.get().defaultBlockState(), 3);
        }));
        PLAN.add(() -> wait = 10);
        for (String lang : new String[]{"", "es_mx"}) {
            String sfx = lang.isEmpty() ? "" : "_" + lang;
            if (!lang.isEmpty()) {
                PLAN.add(() -> {
                    mc.setScreen(null);
                    mc.options.languageCode = lang;
                    mc.getLanguageManager().setSelected(lang);
                    mc.reloadResourcePacks();
                    wait = 120;
                });
            }
            fabricatorStep(mc, at, "F0_craft_paused" + sfx, be -> {
                be.fillEnergyForTests(60_000);
                be.tank().setFluid(new net.neoforged.neoforge.fluids.FluidStack(
                        com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE.fluid().source().get(), 4000));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ArmorFabricatorBlockEntity.SLOT_PATTERN,
                        com.hmc.zenkai.feature.armor.ArmorSets.pattern(com.hmc.zenkai.feature.armor.ArmorSets.FRIEZA_FORCE_ARMOR));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ArmorFabricatorBlockEntity.SLOT_MATERIAL_FIRST,
                        new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.KATCHIN_INGOT.get(), 20));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ArmorFabricatorBlockEntity.SLOT_OUTPUT,
                        net.minecraft.world.item.ItemStack.EMPTY);
                be.selectPiece(1);
                if (be.craftEnabled()) be.toggleCraft();
            });
            fabricatorStep(mc, at, "F1_craft_working" + sfx, be -> { if (!be.craftEnabled()) be.toggleCraft(); });
            stationStep(mc, at, "F2_attr_empty" + sfx, be -> {
                be.setLastTab(com.hmc.zenkai.client.gui.menu.ImbuingStationMenu.TAB_ATTR);
                be.fillEnergyForTests(60_000);
                be.tank().setFluid(new net.neoforged.neoforge.fluids.FluidStack(
                        com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE.fluid().source().get(), 4000));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_ARMOR,
                        net.minecraft.world.item.ItemStack.EMPTY);
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_BLOOD,
                        net.minecraft.world.item.ItemStack.EMPTY);
            });
            stationStep(mc, at, "F3_attr_base" + sfx, be -> {
                var piece = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
                piece.set(com.hmc.zenkai.registry.ModDataComponents.IMBUED.get(), com.hmc.zenkai.feature.armor.ImbuedAttributes.NONE
                        .plus(com.hmc.zenkai.feature.ZenkaiAttributes.STRENGTH, 5)
                        .plus(com.hmc.zenkai.feature.ZenkaiAttributes.CONSTITUTION, 3)
                        .plus(com.hmc.zenkai.feature.ZenkaiAttributes.DEXTERITY, 12)
                        .plus(com.hmc.zenkai.feature.ZenkaiAttributes.WILLPOWER, 1)
                        .plus(com.hmc.zenkai.feature.ZenkaiAttributes.SPIRIT, 40));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_ARMOR, piece);
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_BLOOD,
                        com.hmc.zenkai.content.item.BloodItem.of(com.hmc.zenkai.registry.ModItems.STRENGTH_BLOOD.get(), 5, 64));
            });
            // Carga de imbuir a medias: se arranca con la pantalla ya abierta y se captura a los ~12 ticks.
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity be)
                        be.startImbue();
                });
                wait = 12;
            });
            PLAN.add(() -> { capture(mc, "F3b_attr_charging" + sfx); wait = 30; });
            stationStep(mc, at, "F4_attr_super_missing" + sfx, be -> be.items().setStackInSlot(
                    com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_ARMOR,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE)));
            stationStep(mc, at, "F5_attr_divine_half" + sfx, be -> be.tank().setFluid(new net.neoforged.neoforge.fluids.FluidStack(
                    com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE.fluid().source().get(), 4000)));
            // Pieza sin infundir al tope (25): barra llena y aviso de tope en vez del coste (rework 2026-11-23).
            stationStep(mc, at, "F5b_attr_over_cap" + sfx, be -> {
                var piece = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
                piece.set(com.hmc.zenkai.registry.ModDataComponents.IMBUED.get(), com.hmc.zenkai.feature.armor.ImbuedAttributes.NONE
                        .plus(com.hmc.zenkai.feature.ZenkaiAttributes.STRENGTH, 20)
                        .plus(com.hmc.zenkai.feature.ZenkaiAttributes.DEXTERITY, 3));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_ARMOR, piece);
            });
            // Pestaña Infundir: peto de diamante + 8 lingotes Súper con Ki Súper y tolerancia Divina (absorbe a la Súper).
            stationStep(mc, at, "F5c_infuse_ready" + sfx, be -> {
                be.setLastTab(com.hmc.zenkai.client.gui.menu.ImbuingStationMenu.TAB_INFUSE);
                be.tank().setFluid(new net.neoforged.neoforge.fluids.FluidStack(
                        com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER.fluid().source().get(), 4000));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity.SLOT_TOLERANCE,
                        new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.KI_TOLERANCE_DIVINE.get()));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_INFUSE_PIECE,
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
                be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_INFUSE_INGOTS,
                        new net.minecraft.world.item.ItemStack(com.hmc.zenkai.feature.armor.KiInfusion.ingot(
                                com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER), 8));
            });
            stationStep(mc, at, "F5d_infuse_not_enough" + sfx, be -> be.items().setStackInSlot(
                    com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity.SLOT_INFUSE_INGOTS,
                    new net.minecraft.world.item.ItemStack(com.hmc.zenkai.feature.armor.KiInfusion.ingot(
                            com.hmc.zenkai.feature.kichamber.KiEnergyType.LEGENDARY), 3)));
            // Infusora (base común KiMachine* desde el 2026-11-23): lingote normal, Ki Súper y tolerancia Divina.
            PLAN.add(() -> {
                mc.setScreen(null);
                onServer(mc, sp -> {
                    if (!(sp.serverLevel().getBlockEntity(at[2]) instanceof com.hmc.zenkai.content.blockentity.KiInfuserBlockEntity be)) return;
                    be.fillEnergyForTests(30_000);
                    be.tank().setFluid(new net.neoforged.neoforge.fluids.FluidStack(
                            com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER.fluid().source().get(), 2000));
                    be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity.SLOT_TOLERANCE,
                            new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.KI_TOLERANCE_DIVINE.get()));
                    be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiInfuserBlockEntity.SLOT_INPUT,
                            new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.KATCHIN_INGOT.get(), 5));
                    sp.openMenu(be, buf -> buf.writeBlockPos(at[2]));
                });
                wait = 40;
            });
            PLAN.add(() -> { capture(mc, "F5e_infuser" + sfx); wait = 3; });
            // Triturador (Fase 5d): mena de katchin con FE, sin fluido; tooltip del panel con las probabilidades.
            PLAN.add(() -> {
                mc.setScreen(null);
                onServer(mc, sp -> {
                    if (!(sp.serverLevel().getBlockEntity(at[3]) instanceof com.hmc.zenkai.content.blockentity.CrusherBlockEntity be)) return;
                    be.fillEnergyForTests(50_000);
                    be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.CrusherBlockEntity.SLOT_INPUT,
                            new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModBlocks.KATCHIN_ORE.get(), 8));
                    sp.openMenu(be, buf -> buf.writeBlockPos(at[3]));
                });
                wait = 60;
            });
            PLAN.add(() -> { capture(mc, "F5f_crusher" + sfx); wait = 3; });
            if (net.neoforged.fml.ModList.get().isLoaded("jei")) {
                for (int c = 0; c < 3; c++) {
                    final int cat = c;
                    PLAN.add(() -> { mc.setScreen(null); com.hmc.zenkai.compat.jei.JeiDev.show(cat); wait = 30; });
                    PLAN.add(() -> { capture(mc, "F" + (6 + cat) + "_jei_" + cat + sfx); mc.setScreen(null); wait = 5; });
                }
            }
        }
        // Consola de gravedad abierta por el camino REAL (clic en el bloque) con la vista Drones guardada: debe reabrir en Drones.
        PLAN.add(() -> {
            mc.setScreen(null);
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                BlockPos pos = at[0].offset(0, 0, 2);
                level.setBlock(pos, com.hmc.zenkai.registry.ModBlocks.GRAVITY_CHAMBER.get().defaultBlockState(), 3);
                if (level.getBlockEntity(pos) instanceof com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity be) be.setScreenView(com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity.VIEW_DRONES);
                level.getBlockState(pos).useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(
                        pos.getCenter(), net.minecraft.core.Direction.UP, pos, false));
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "F9_gravity_remembers_drones"); mc.setScreen(null); wait = 3; });
        PLAN.add(() -> {
            mc.options.languageCode = originalLang;
            mc.getLanguageManager().setSelected(originalLang);
            mc.options.save();
            wait = 5;
        });
    }

    /**
     * Pantallas de TODAS las máquinas (modo «machines», con mundo «new:»; 2026-11-23, para revisar el piloto y la placa
     * del título de la cabecera de una tanda): cada una se coloca, se carga un poco y se abre por clic real. Con Create,
     * también el Motor de Ki; con JEI, las categorías de infusión y triturador. Prefijo M.
     */
    private static void machinesPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        var B = new Object() {
            void shot(String name, net.minecraft.world.level.block.state.BlockState state,
                      java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> fill) {
                // Modo «portfaces»: solo las que no son un cubo (la cruz las dibuja en 3D).
                if ("portfaces".equals(mode) && !(name.startsWith("M1_") || name.startsWith("M7_") || name.startsWith("MC_"))) return;
                PLAN.add(() -> {
                    mc.setScreen(null);
                    onServer(mc, sp -> {
                        var level = sp.serverLevel();
                        // Siempre en el mismo sitio, a 2 bloques: en fila desde z-12 las primeras quedaban a más de 8 y
                        // stillValid cerraba el menú al momento (salía el cielo en la captura).
                        BlockPos pos = sp.blockPosition().offset(2, 0, 0);
                        level.setBlock(pos.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        level.setBlock(pos, state, 3);
                        if (state.getBlock() instanceof com.hmc.zenkai.content.block.ChamberBlock) {
                            level.setBlock(pos.above(), state, 3);   // cámara multibloque: segunda pieza
                        } else if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                            level.setBlock(pos.above(), state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF,
                                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 3);
                        }
                        var be = level.getBlockEntity(pos);
                        if (be != null && fill != null) fill.accept(be);
                        // La cámara de contención abre la pantalla agachado (clic normal = puerta): directo.
                        if (be instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity ch) { ch.openMenuFor(sp); return; }
                        if (be instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity rt) { rt.openMenuFor(sp); return; }
                        level.getBlockState(pos).useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(
                                pos.getCenter(), net.minecraft.core.Direction.WEST, pos, false));
                    });
                    wait = 40;
                });
                PLAN.add(() -> {
                    capture(mc, name);
                    // La tira de puertos (izquierda), canal por canal: energía, fluido e ítems.
                    if (mc.screen instanceof com.hmc.zenkai.client.gui.screens.TechPanelScreen<?> tp) { tp.devOpenPortsTab(0); wait = 30; }
                });
                PLAN.add(() -> {
                    if (mc.screen instanceof com.hmc.zenkai.client.gui.screens.TechPanelScreen<?> tp) {
                        capture(mc, name + "_puertos");
                        tp.devOpenPortsTab(1); wait = 8;
                    }
                });
                PLAN.add(() -> {
                    if (mc.screen instanceof com.hmc.zenkai.client.gui.screens.TechPanelScreen<?> tp) {
                        capture(mc, name + "_puertos_fluido");
                        tp.devOpenPortsTab(2); wait = 8;
                    }
                });
                PLAN.add(() -> {
                    if (mc.screen instanceof com.hmc.zenkai.client.gui.screens.TechPanelScreen<?> tp) {
                        capture(mc, name + "_puertos_items");
                        // Las dos tiras a la vez (2026-12-09 la derecha): se abre la primera pestaña y se espera la animación.
                        tp.devOpenSideTab(0); wait = 30;
                    }
                });
                PLAN.add(() -> {
                    if (mc.screen instanceof com.hmc.zenkai.client.gui.screens.TechPanelScreen<?> tp) capture(mc, name + "_tira");
                    if (mc.player != null) mc.player.closeContainer(); mc.setScreen(null); wait = 10;
                });
            }
        };
        java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> ki = be -> {
            if (be instanceof com.hmc.zenkai.content.blockentity.KiMachineBlockEntity m) {
                m.fillEnergyForTests(20_000);
                m.tank().fill(new net.neoforged.neoforge.fluids.FluidStack(
                        com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER.fluid().source().get(), 2000),
                        net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            }
        };
        B.shot("M0_generator", com.hmc.zenkai.registry.ModBlocks.ENERGY_GENERATOR.get().defaultBlockState(), null);
        B.shot("M1_upgrade_bench", com.hmc.zenkai.registry.ModBlocks.UPGRADE_BENCH.get().defaultBlockState(), null);
        B.shot("M2_ki_chamber", com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER.get().defaultBlockState()
                .setValue(com.hmc.zenkai.content.block.KiContainmentChamberBlock.FACING, net.minecraft.core.Direction.WEST), null);
        B.shot("M3_fabricator", com.hmc.zenkai.registry.ModBlocks.ARMOR_FABRICATOR.get().defaultBlockState(), ki);
        B.shot("M4_imbuing_station", com.hmc.zenkai.registry.ModBlocks.IMBUING_STATION.get().defaultBlockState(), ki);
        B.shot("M5_ki_infuser", com.hmc.zenkai.registry.ModBlocks.KI_INFUSER.get().defaultBlockState(), ki);
        B.shot("M6_crusher", com.hmc.zenkai.registry.ModBlocks.CRUSHER.get().defaultBlockState(), ki);
        B.shot("MR_condenser", com.hmc.zenkai.registry.ModBlocks.KI_CONDENSER.get().defaultBlockState(), ScreenShots::fillCondenser);
        B.shot("MR_refiner", com.hmc.zenkai.registry.ModBlocks.KI_REFINER.get().defaultBlockState(), be -> fillRefiner(be, true));
        B.shot("MR_refiner_falta", com.hmc.zenkai.registry.ModBlocks.KI_REFINER.get().defaultBlockState(), be -> fillRefiner(be, false));
        B.shot("MR_condenser_grafica", com.hmc.zenkai.registry.ModBlocks.KI_CONDENSER.get().defaultBlockState(), be -> {
            fillCondenser(be);
            com.hmc.zenkai.client.gui.screens.KiCondenserScreen.devSetGraphView(true);
        });
        B.shot("MR_refiner_grafica", com.hmc.zenkai.registry.ModBlocks.KI_REFINER.get().defaultBlockState(), be -> {
            fillRefiner(be, true);
            com.hmc.zenkai.client.gui.screens.KiRefinerScreen.devSetGraphView(true);
        });
        refineryBlocksShot(mc);
        if (net.neoforged.fml.ModList.get().isLoaded("jei")) fluidUsesShot(mc);
        B.shot("MB_recovery_tank", com.hmc.zenkai.registry.ModBlocks.RECOVERY_TANK.get().defaultBlockState(), null);
        B.shot("M7_gravity_console", com.hmc.zenkai.registry.ModBlocks.GRAVITY_CHAMBER.get().defaultBlockState(), null);
        B.shot("MC_turret", com.hmc.zenkai.registry.ModBlocks.KI_TURRET.get().defaultBlockState(), ki);
        B.shot("MC_turret_collector", com.hmc.zenkai.registry.ModBlocks.KI_TURRET.get().defaultBlockState(), be -> {
            ki.accept(be);
            if (be instanceof com.hmc.zenkai.content.blockentity.KiTurretBlockEntity t) {
                t.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.SLOT_LENS,
                        new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.NAMEK_LENSES.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER).get()));
                t.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.SLOT_MODULE,
                        new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.TURRET_MODULE.get()));
                t.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.SLOT_COLLECTOR,
                        new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.TURRET_COLLECTOR_UPGRADE.get()));
            }
        });
        B.shot("MC_barrier", com.hmc.zenkai.registry.ModBlocks.BARRIER_GENERATOR.get().defaultBlockState(), null);
        B.shot("M8_energy_tank", com.hmc.zenkai.registry.ModBlocks.ENERGY_TANK.get().defaultBlockState(), null);
        B.shot("M9_fluid_tank", com.hmc.zenkai.registry.ModBlocks.FLUID_TANK.get().defaultBlockState(), null);
        if ("portfaces".equals(mode)) return;
        if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            final BlockPos[] motor = new BlockPos[1];
            PLAN.add(() -> onServer(mc, sp -> {
                motor[0] = sp.blockPosition().offset(-3, 0, 0);
                sp.serverLevel().setBlock(motor[0], com.hmc.zenkai.registry.ModBlocks.KI_MOTOR.get().defaultBlockState(), 3);
            }));
            PLAN.add(() -> { mc.setScreen(com.hmc.zenkai.client.gui.screens.KiMotorScreen.forShots(motor[0])); wait = 30; });
            PLAN.add(() -> {
                capture(mc, "MA_ki_motor");
                if (mc.screen instanceof com.hmc.zenkai.client.gui.screens.TechPanelScreen<?> tp) { tp.devOpenPortsTab(0); wait = 30; }
            });
            PLAN.add(() -> { capture(mc, "MA_ki_motor_puertos"); mc.setScreen(null); wait = 5; });
        }
        if (net.neoforged.fml.ModList.get().isLoaded("jei")) {
            for (int c = 3; c <= 4; c++) {
                final int cat = c;
                PLAN.add(() -> { mc.setScreen(null); com.hmc.zenkai.compat.jei.JeiDev.show(cat); wait = 30; });
                PLAN.add(() -> { capture(mc, "MJ" + cat + "_jei"); mc.setScreen(null); wait = 5; });
            }
        }
    }

    /** U de verdad sobre el tanque de entrada del refinador: tiene que abrir los usos de ese fluido en JEI. */
    private static void fluidUsesShot(Minecraft mc) {
        PLAN.add(() -> {
            mc.setScreen(null);
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                BlockPos pos = sp.blockPosition().offset(2, 0, 0);
                level.setBlock(pos, com.hmc.zenkai.registry.ModBlocks.KI_REFINER.get().defaultBlockState(), 3);
                fillRefiner(level.getBlockEntity(pos), true);
                level.getBlockState(pos).useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(
                        pos.getCenter(), net.minecraft.core.Direction.WEST, pos, false));
            });
            wait = 40;
        });
        PLAN.add(() -> {
            if (!(mc.screen instanceof com.hmc.zenkai.client.gui.screens.TechPanelScreen<?> tp) || tp.devFluidAreas().isEmpty()) return;
            var r = tp.devFluidAreas().get(0).area();
            double scale = mc.getWindow().getGuiScale();
            org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),
                    (r.getX() + r.getWidth() / 2.0) * scale, (r.getY() + r.getHeight() - 4) * scale);
            wait = 20;
        });
        PLAN.add(() -> {
            capture(mc, "MU_antes");
            int key = org.lwjgl.glfw.GLFW.GLFW_KEY_U;
            mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key, org.lwjgl.glfw.GLFW.glfwGetKeyScancode(key), 1, 0);
            wait = 30;
        });
        PLAN.add(() -> {
            capture(mc, "MU_usos");
            mc.setScreen(null);
            wait = 10;
        });
    }

    private static void fillKi(net.neoforged.neoforge.fluids.capability.templates.FluidTank tank,
                               com.hmc.zenkai.feature.kichamber.KiEnergyType type, int mb) {
        tank.fill(new net.neoforged.neoforge.fluids.FluidStack(type.fluid().source().get(), mb),
                net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
    }

    private static net.minecraft.world.item.ItemStack namekLens(com.hmc.zenkai.feature.kichamber.KiEnergyType type) {
        return new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.NAMEK_LENSES.get(type).get());
    }

    private static void fillCondenser(net.minecraft.world.level.block.entity.BlockEntity be) {
        if (!(be instanceof com.hmc.zenkai.content.blockentity.KiCondenserBlockEntity c)) return;
        c.fillEnergyForTests(60_000);
        c.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiCondenserBlockEntity.SLOT_LENS,
                namekLens(com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE));
        fillKi(c.tank(), com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE, 5_000);
        fillKi(c.trace(), com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER, 220);
    }

    private static void fillRefiner(net.minecraft.world.level.block.entity.BlockEntity be, boolean seeded) {
        if (!(be instanceof com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity r)) return;
        r.fillEnergyForTests(100_000);
        // Un cristal a medias, para ver la barra de lotes bajo su ranura.
        var tag = r.saveCustomOnly(be.getLevel().registryAccess());
        tag.putInt("CatalystLeft", 3);
        r.loadCustomOnly(tag, be.getLevel().registryAccess());
        r.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity.SLOT_LENS,
                namekLens(com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE));
        r.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity.SLOT_CATALYST,
                new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.NAMEK_CRYSTAL.get(), 8));
        fillKi(r.tank(), com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER, 8_000);
        if (seeded) fillKi(r.seedTank(), com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE, 300);
    }

    /** Los bloques en el mundo: condensador produciendo y el refinador con la escotilla vacía, Divina y Legendaria. */
    private static void refineryBlocksShot(Minecraft mc) {
        PLAN.add(() -> {
            mc.setScreen(null);
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                BlockPos at = sp.blockPosition().offset(3, 0, -3);
                for (int dx = -4; dx <= 4; dx++) {
                    for (int dy = 0; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 7; dz++) {
                            level.setBlock(at.offset(dx - 1, dy, dz), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                }
                var west = net.minecraft.core.Direction.WEST;
                level.setBlock(at, com.hmc.zenkai.registry.ModBlocks.KI_CONDENSER.get().defaultBlockState()
                        .setValue(com.hmc.zenkai.content.block.KiCondenserBlock.FACING, west), 3);
                fillCondenser(level.getBlockEntity(at));
                var hatches = new com.hmc.zenkai.feature.kichamber.KiEnergyType[]{null,
                        com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE, com.hmc.zenkai.feature.kichamber.KiEnergyType.LEGENDARY};
                for (int i = 0; i < hatches.length; i++) {
                    BlockPos pos = at.offset(0, 0, 2 + i * 2);
                    level.setBlock(pos, com.hmc.zenkai.registry.ModBlocks.KI_REFINER.get().defaultBlockState()
                            .setValue(com.hmc.zenkai.content.block.KiRefinerBlock.FACING, west), 3);
                    if (hatches[i] != null && level.getBlockEntity(pos)
                            instanceof com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity r) {
                        fillKi(r.seedTank(), hatches[i], 100);
                    }
                }
                sp.teleportTo(level, at.getX() - 4.5, at.getY() + 1.5, at.getZ() + 4.0, -90f, 40f);
            });
            mc.options.hideGui = true;
            wait = 60;
        });
        PLAN.add(() -> {
            capture(mc, "MR_blocks");
            mc.options.hideGui = false;
            wait = 5;
        });
    }

    /**
     * Banco de mejoras (modo «upgradebench", con mundo «new:»; 2026-11-29, columna sin barra de avance y pestaña de color
     * «A · columna lateral»): S0 la pantalla con un scouter puesto; S1 el panel del tinte abierto por clic real en su botón,
     * con 4 tintes verdes en su hueco y los otros dos vacíos (siluetas). Prefijo S.
     */
    private static void upgradeBenchPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        PLAN.add(() -> {
            mc.setScreen(null);
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                BlockPos pos = sp.blockPosition().offset(2, 0, 0);
                level.setBlock(pos, com.hmc.zenkai.registry.ModBlocks.UPGRADE_BENCH.get().defaultBlockState(), 3);
                if (level.getBlockEntity(pos) instanceof com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity be) {
                    be.setItem(com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity.SLOT_SCOUTER,
                            new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.SCOUTER.get()));
                    be.setItem(com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity.SLOT_DYE_GREEN,
                            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GREEN_DYE, 4));
                }
                level.getBlockState(pos).useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(
                        pos.getCenter(), net.minecraft.core.Direction.WEST, pos, false));
            });
            wait = 40;
        });
        PLAN.add(() -> { capture(mc, "S0_upgrade_bench"); wait = 5; });
        PLAN.add(() -> {
            if (mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs) {
                cs.mouseClicked(cs.getGuiLeft() + 71, cs.getGuiTop() + 101, 0);
            }
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "S1_upgrade_bench_tint"); if (mc.player != null) mc.player.closeContainer(); mc.setScreen(null); wait = 10; });
        // 2026-12-30: ficha en supervivencia (con y sin materiales), scroll, radar, trabajo en marcha y el bloque por fuera.
        PLAN.add(() -> { onServer(mc, sp -> {
            sp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            sp.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 5));
            sp.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.REDSTONE, 3));
            benchWith(sp, new net.minecraft.world.item.ItemStack(ModItems.SCOUTER.get()), true);
        }); wait = 30; });
        PLAN.add(() -> { capture(mc, "S2_supervivencia"); wait = 5; });
        PLAN.add(() -> {
            if (mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs) {
                cs.mouseScrolled(cs.getGuiLeft() + 150, cs.getGuiTop() + 50, 0, -1);
                cs.mouseScrolled(cs.getGuiLeft() + 150, cs.getGuiTop() + 50, 0, -1);
                cs.mouseClicked(cs.getGuiLeft() + 150, cs.getGuiTop() + 31 + 4 * 12 + 5, 0);
            }
            wait = 10;
        });
        PLAN.add(() -> { capture(mc, "S3_scroll"); if (mc.player != null) mc.player.closeContainer(); mc.setScreen(null); wait = 10; });
        PLAN.add(() -> { onServer(mc, sp -> benchWith(sp, new net.minecraft.world.item.ItemStack(ModItems.DRAGON_BALL_RADAR.get()), true)); wait = 30; });
        PLAN.add(() -> { capture(mc, "S4_radar"); if (mc.player != null) mc.player.closeContainer(); mc.setScreen(null); wait = 10; });
        PLAN.add(() -> { onServer(mc, sp -> {
            var broken = new net.minecraft.world.item.ItemStack(ModItems.SCOUTER.get());
            broken.set(com.hmc.zenkai.registry.ModDataComponents.SCOUTER_BROKEN.get(), true);
            benchWith(sp, broken, true);
        }); wait = 30; });
        PLAN.add(() -> { capture(mc, "S4b_roto"); wait = 5; });
        PLAN.add(() -> { onServer(mc, sp -> { var be = benchWith(sp, new net.minecraft.world.item.ItemStack(ModItems.SCOUTER.get()), false);
            be.energyHandler().generate(100_000); be.startJob(sp, 1); }); wait = 200; });
        PLAN.add(() -> { capture(mc, "S4c_pausado"); onServer(mc, sp -> benchWith(sp, net.minecraft.world.item.ItemStack.EMPTY, false)); wait = 15; });
        PLAN.add(() -> { capture(mc, "S4d_vacio"); if (mc.player != null) mc.player.closeContainer(); mc.setScreen(null); wait = 10; });
        PLAN.add(() -> { onServer(mc, sp -> {
            BlockPos t = sp.blockPosition().above(3);
            sp.serverLevel().setBlock(t, com.hmc.zenkai.registry.ModBlocks.CREATIVE_ENERGY_TANK.get().defaultBlockState(), 3);
            if (sp.serverLevel().getBlockEntity(t) instanceof com.hmc.zenkai.content.blockentity.CreativeEnergyTankBlockEntity be) {
                be.items().setStackInSlot(0, new net.minecraft.world.item.ItemStack(ModItems.ENERGY_BATTERY.get()));
                be.items().setStackInSlot(1, new net.minecraft.world.item.ItemStack(ModItems.DRAGON_BALL_RADAR.get()));
            }
            sp.serverLevel().getBlockState(t).useWithoutItem(sp.serverLevel(), sp,
                    new net.minecraft.world.phys.BlockHitResult(t.getCenter(), net.minecraft.core.Direction.WEST, t, false));
        }); wait = 30; });
        PLAN.add(() -> { capture(mc, "S4e_tanque_infinito"); if (mc.player != null) mc.player.closeContainer(); wait = 5; });
        PLAN.add(() -> { onServer(mc, sp -> {
            sp.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            benchWith(sp, new net.minecraft.world.item.ItemStack(ModItems.DRAGON_BALL_RADAR.get()), false).startJob(sp,
                    com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity.JOB_RADAR);
        }); wait = 25; });
        PLAN.add(() -> { capture(mc, "S5_trabajando"); if (mc.player != null) mc.player.closeContainer(); mc.setScreen(null); wait = 5; });
        PLAN.add(() -> onServer(mc, sp -> {   // al lado de otras máquinas: tiene que parecer de la misma fábrica
            sp.serverLevel().setBlock(benchAt.west(2), com.hmc.zenkai.registry.ModBlocks.ENERGY_GENERATOR.get().defaultBlockState(), 3);
            sp.serverLevel().setBlock(benchAt.east(2), com.hmc.zenkai.registry.ModBlocks.CRUSHER.get().defaultBlockState(), 3);
        }));
        PLAN.add(() -> { onServer(mc, sp -> lookAt(sp, benchAt, -1.1, 0.0, -2.2)); mc.options.hideGui = true; wait = 5; });
        for (int i = 0; i < 6; i++) { final int n = i; PLAN.add(() -> { capture(mc, "S6_trabajo_" + n); wait = 14; }); }
        PLAN.add(() -> { onServer(mc, sp -> { if (sp.serverLevel().getBlockEntity(benchAt)
                instanceof com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity be) be.cancelJob(); }); wait = 14; });
        PLAN.add(() -> { capture(mc, "S7_final"); wait = 60; });
        PLAN.add(() -> { capture(mc, "S8_reposo"); onServer(mc, sp -> lookAt(sp, benchAt, -1.3, 0.0, 2.0)); wait = 15; });
        PLAN.add(() -> { capture(mc, "S9_espalda"); mc.options.hideGui = false; wait = 5; });
    }

    private static final List<Supplier<com.hmc.zenkai.feature.radar.DragonBallTracker.Scan>> RADAR_SAMPLES = new ArrayList<>();

    private static BlockPos benchAt;

    /** Vacía o pone el aparato en el banco de las capturas (dos bloques al este de donde se colocó) y, si se pide, abre su pantalla. */
    private static com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity benchWith(net.minecraft.server.level.ServerPlayer sp,
                                                                                    net.minecraft.world.item.ItemStack device, boolean open) {
        var level = sp.serverLevel();
        if (benchAt == null) {
            for (BlockPos p : BlockPos.betweenClosed(sp.blockPosition().offset(-4, -2, -4), sp.blockPosition().offset(4, 2, 4))) {
                if (level.getBlockState(p).is(com.hmc.zenkai.registry.ModBlocks.UPGRADE_BENCH.get())) benchAt = p.immutable();
            }
        }
        var be = (com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity) level.getBlockEntity(benchAt);
        java.util.Objects.requireNonNull(be).setItem(com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity.SLOT_SCOUTER, device);
        if (open) level.getBlockState(benchAt).useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(
                benchAt.getCenter(), net.minecraft.core.Direction.WEST, benchAt, false));
        return be;
    }

    /** Pone en la mano un radar del nivel pedido, encendido y con {@code zoom} pasos de acercamiento. */
    private static net.minecraft.world.item.ItemStack radarStack(int level, int zoom) {
        var stack = new net.minecraft.world.item.ItemStack(ModItems.DRAGON_BALL_RADAR.get());
        com.hmc.zenkai.feature.radar.RadarTier.setLevel(stack, level);
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putBoolean("RadarActive", true);
        tag.putInt("RadarZoom", zoom);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
        return stack;
    }

    /**
     * Radar del Dragón (modo «radar», mundo «new:» NORMAL con estructuras). R1..R4: cada nivel en la mano; R5: el IV tras girar 90°;
     * R6: de cerca, con una esfera colocada a 20 bloques; R7: el banco con el radar puesto; R8: su tooltip. El log dice el tick
     * de servidor más largo desde que se enciende, con la búsqueda entera en frío ([RADARSHOTS]).
     */
    private static void radarPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.HUMAN); wait = 200; });
        PLAN.add(() -> { mc.setScreen(null); mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); wait = 10; });
        // Distancia a la esfera más cercana desde 16 sitios separados: dice si el alcance de cada nivel sirve de algo.
        PLAN.add(() -> { onServer(mc, sp -> {
            for (int i = 0; i < 16; i++) {
                BlockPos from = new BlockPos((i % 4) * 9000 - 13500, 64, (i / 4) * 9000 - 13500);
                var level = sp.serverLevel();
                RADAR_SAMPLES.add(() -> com.hmc.zenkai.feature.radar.DragonBallTracker.scan(level, from, 4096, 1, false));
            }
        }); wait = 5; });
        for (int k = 0; k < 40; k++) PLAN.add(() -> { onServer(mc, sp -> RADAR_SAMPLES.forEach(Supplier::get)); wait = 10; });
        PLAN.add(() -> { onServer(mc, sp -> {
            int i = 0;
            for (var s : RADAR_SAMPLES) {
                BlockPos from = new BlockPos((i % 4) * 9000 - 13500, 64, (i++ / 4) * 9000 - 13500);
                var scan = s.get();
                Zenkai.LOGGER.info("[RADARSHOTS] muestra {} {}: {}", i, scan.searching() ? "INCOMPLETA" : "ok",
                        scan.balls().isEmpty() ? "ninguna en 4096" : (int) Math.sqrt(scan.balls().getFirst().flatSqr(from)));
            }
        }); wait = 5; });
        for (int l = 1; l <= 4; l++) {
            final int level = l;
            PLAN.add(() -> { onServer(mc, sp -> sp.setItemInHand(InteractionHand.MAIN_HAND, radarStack(level, 0))); wait = 160; });
            PLAN.add(() -> {
                var server = mc.getSingleplayerServer();
                if (server != null) {
                    long max = 0;
                    for (long t : server.getTickTimesNanos()) max = Math.max(max, t);
                    Zenkai.LOGGER.info("[RADARSHOTS] nivel {}: tick mas largo de los ultimos 100 = {} ms, media {} ms, marcas {}, buscando {}", level,
                            max / 1_000_000, server.getAverageTickTimeNanos() / 1_000_000,
                            com.hmc.zenkai.client.radar.RadarClientState.balls(), com.hmc.zenkai.client.radar.RadarClientState.searching());
                }
                capture(mc, "R" + level + "_nivel"); wait = 5;
            });
        }
        PLAN.add(() -> { if (mc.player != null) mc.player.setYRot(mc.player.getYRot() + 90); wait = 25; });
        PLAN.add(() -> { capture(mc, "R5_girado"); wait = 5; });
        PLAN.add(() -> { onServer(mc, sp -> {
            sp.serverLevel().setBlock(sp.blockPosition().offset(20, 3, 0), com.hmc.zenkai.registry.ModBlocks.DRAGON_BALL_4.get().defaultBlockState(), 3);
            sp.setItemInHand(InteractionHand.MAIN_HAND, radarStack(4, 3));
        }); wait = 50; });
        PLAN.add(() -> { capture(mc, "R6_cerca"); wait = 5; });
        PLAN.add(() -> { onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos pos = sp.blockPosition().offset(2, 0, 0);
            level.setBlock(pos, com.hmc.zenkai.registry.ModBlocks.UPGRADE_BENCH.get().defaultBlockState(), 3);
            if (level.getBlockEntity(pos) instanceof com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity be) {
                be.setItem(com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity.SLOT_SCOUTER, radarStack(2, 0));
            }
            level.getBlockState(pos).useWithoutItem(level, sp, new net.minecraft.world.phys.BlockHitResult(
                    pos.getCenter(), net.minecraft.core.Direction.WEST, pos, false));
        }); wait = 40; });
        PLAN.add(() -> { capture(mc, "R7_banco"); wait = 5; });
        PLAN.add(() -> { if (mc.player != null) mc.player.closeContainer(); mc.setScreen(null); wait = 10; });
    }

    /**
     * Cápsulas Hoi-Poi (modo «capsule», con mundo «new:»; 2026-11-24, arte de pie y pantalla tecnológica con visor 3D).
     * K0: las seis cápsulas colocadas de pie en fila (una llena) con los seis ítems en la barra. K1–K3: pantalla de una
     * cápsula de oro en medio de una casita (cofre, puerta, cama, antorcha y una vaca) abierta por el flujo REAL
     * (onUse dos veces: contorno y pantalla): girando sola, girada arrastrando y con zoom. Prefijo K.
     */
    private static void capsulePlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[2];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos base = sp.blockPosition().offset(-12, 0, 0);
            com.hmc.zenkai.feature.capsule.CapsuleTier[] tiers = com.hmc.zenkai.feature.capsule.CapsuleTier.values();
            for (int i = 0; i < tiers.length; i++) {
                BlockPos p = base.offset(i, 0, 0);
                level.setBlock(p, com.hmc.zenkai.registry.ModBlocks.CAPSULE.get().defaultBlockState()
                        .setValue(com.hmc.zenkai.content.block.CapsuleBlock.TIER, tiers[i])
                        .setValue(com.hmc.zenkai.content.block.CapsuleBlock.FULL, i == 3)
                        .setValue(com.hmc.zenkai.content.block.CapsuleBlock.FACING, net.minecraft.core.Direction.SOUTH), 3);
                sp.getInventory().setItem(i, new net.minecraft.world.item.ItemStack(
                        com.hmc.zenkai.registry.ModItems.capsule(tiers[i])));
            }
            sp.getInventory().selected = 8;
            at[0] = base;
            lookAt(sp, base.offset(2, 0, 0), 0.5, -0.6, 2.6);
        }));
        PLAN.add(() -> { wait = 40; });
        PLAN.add(() -> { capture(mc, "K0_capsules_placed"); wait = 5; });

        // Casita con la cápsula de oro en el centro (radio 5: la zona de 11 abarca casa, suelo y un poco de césped).
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            BlockPos c = at[0].offset(24, 0, 0);
            var planks = net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState();
            var cobble = net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState();
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    level.setBlock(c.offset(dx, -1, dz), planks, 3);
                    boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                    for (int dy = 0; dy < 3; dy++) {
                        level.setBlock(c.offset(dx, dy, dz), wall ? cobble : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    }
                    level.setBlock(c.offset(dx, 3, dz), net.minecraft.world.level.block.Blocks.OAK_SLAB.defaultBlockState(), 3);
                }
            }
            level.setBlock(c.offset(3, 0, 0), net.minecraft.world.level.block.Blocks.OAK_DOOR.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.EAST), 3);
            level.setBlock(c.offset(3, 1, 0), net.minecraft.world.level.block.Blocks.OAK_DOOR.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.EAST)
                    .setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 3);
            level.setBlock(c.offset(-2, 0, -2), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
            level.setBlock(c.offset(-2, 0, 2), net.minecraft.world.level.block.Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
            level.setBlock(c.offset(0, 1, -3), net.minecraft.world.level.block.Blocks.GLASS_PANE.defaultBlockState(), 3);
            level.setBlock(c.offset(2, 1, -2), net.minecraft.world.level.block.Blocks.WALL_TORCH.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.WallTorchBlock.FACING, net.minecraft.core.Direction.SOUTH), 3);
            level.setBlock(c.offset(4, 0, 2), net.minecraft.world.level.block.Blocks.ROSE_BUSH.defaultBlockState(), 3);
            var cow = net.minecraft.world.entity.EntityType.COW.create(level);
            if (cow != null) {
                cow.moveTo(c.getX() - 0.5, c.getY(), c.getZ() + 1.5, 30f, 0f);
                cow.setNoAi(true);
                level.addFreshEntity(cow);
            }
            level.setBlock(c, com.hmc.zenkai.registry.ModBlocks.CAPSULE.get().defaultBlockState()
                    .setValue(com.hmc.zenkai.content.block.CapsuleBlock.TIER, com.hmc.zenkai.feature.capsule.CapsuleTier.GOLD), 3);
            if (level.getBlockEntity(c) instanceof com.hmc.zenkai.content.blockentity.CapsuleBlockEntity be) {
                be.setCapsule(new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.CAPSULE_GOLD.get()));
            }
            at[1] = c;
            // Fuera de la zona (radio 5) y a menos de 8 bloques, que es lo que aguanta la pantalla abierta.
            lookAt(sp, c, 7, 0, 0);
        }));
        PLAN.add(() -> { wait = 20; });
        PLAN.add(() -> onServer(mc, sp -> {
            if (sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.CapsuleBlockEntity be) {
                be.onUse(sp);   // IDLE → contorno
                be.onUse(sp);   // contorno → pantalla (OpenCapsuleScreenPayload)
            }
        }));
        PLAN.add(() -> { wait = 50; });
        PLAN.add(() -> { capture(mc, "K1_screen_spin"); wait = 2; });
        PLAN.add(() -> {
            if (mc.screen != null) {
                double cx = mc.screen.width / 2.0, cy = mc.screen.height / 2.0 - 46;
                mc.screen.mouseClicked(cx, cy, 0);
                mc.screen.mouseDragged(cx + 70, cy + 20, 0, 70, 20);
                mc.screen.mouseReleased(cx + 70, cy + 20, 0);
            }
            wait = 5;
        });
        PLAN.add(() -> { capture(mc, "K2_screen_dragged"); wait = 2; });
        PLAN.add(() -> {
            if (mc.screen != null) {
                double cx = mc.screen.width / 2.0, cy = mc.screen.height / 2.0 - 46;
                for (int i = 0; i < 5; i++) mc.screen.mouseScrolled(cx, cy, 0, 1);
            }
            wait = 5;
        });
        PLAN.add(() -> { capture(mc, "K3_screen_zoom"); wait = 2; });
        // K4: el ojo pulsado (vista previa oculta). Centro del ojo == CapsuleScreen.EYE_X/EYE_Y + 8 (EYE_X = 246 - 3 - 16).
        PLAN.add(() -> {
            if (mc.screen != null) {
                double ex = (mc.screen.width - 256) / 2.0 + 235, ey = (mc.screen.height - 256) / 2.0 + 128;
                mc.screen.mouseClicked(ex, ey, 0);
                mc.screen.mouseMoved(ex, ey);
            }
            wait = 5;
        });
        PLAN.add(() -> { capture(mc, "K4_screen_hidden"); });
        PLAN.add(() -> {   // vuelve a mostrarla para no dejar la elección de sesión en «oculta»
            if (mc.screen != null) {
                mc.screen.mouseClicked((mc.screen.width - 256) / 2.0 + 235, (mc.screen.height - 256) / 2.0 + 128, 0);
            }
            mc.setScreen(null);
            wait = 5;
        });

        // K5/K6: holograma de una cápsula LLENA. Se guarda la casa de verdad (arm; el jugador está fuera de la zona), se
        // recoge el ítem lleno que cae y se coloca lleno en otro sitio con un pilar de piedra que estorba (debe salir rojo).
        final BlockPos[] anchor = new BlockPos[1];
        PLAN.add(() -> onServer(mc, sp -> {
            if (sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.CapsuleBlockEntity be) be.arm(sp);
        }));
        PLAN.add(() -> { wait = 40; });
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            net.minecraft.world.item.ItemStack full = net.minecraft.world.item.ItemStack.EMPTY;
            for (var ie : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(at[1]).inflate(3))) {
                if (com.hmc.zenkai.content.item.CapsuleItem.isFull(ie.getItem())) { full = ie.getItem().copy(); ie.discard(); }
            }
            if (full.isEmpty()) { com.hmc.zenkai.Zenkai.LOGGER.warn("ScreenShots: la captura de la casa no soltó cápsula llena"); return; }
            BlockPos a = at[1].offset(0, 0, 22);
            level.setBlock(a.offset(2, 0, 2), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(a.offset(2, 1, 2), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(a, com.hmc.zenkai.registry.ModBlocks.CAPSULE.get().defaultBlockState()
                    .setValue(com.hmc.zenkai.content.block.CapsuleBlock.TIER, com.hmc.zenkai.feature.capsule.CapsuleTier.GOLD)
                    .setValue(com.hmc.zenkai.content.block.CapsuleBlock.FULL, true), 3);
            if (level.getBlockEntity(a) instanceof com.hmc.zenkai.content.blockentity.CapsuleBlockEntity be) be.setCapsule(full);
            anchor[0] = a;
            lookAt(sp, a, 9, 3, 9);
        }));
        PLAN.add(() -> { wait = 40; });
        PLAN.add(() -> { capture(mc, "K5_hologram"); wait = 2; });
        PLAN.add(() -> onServer(mc, sp -> { if (anchor[0] != null) lookAt(sp, anchor[0], 3, 0, 7); }));
        PLAN.add(() -> { wait = 20; });
        PLAN.add(() -> { capture(mc, "K6_hologram_low"); wait = 5; });
    }

    /**
     * Pantallas de la torreta y del generador de barrera (modo «basescreens», con mundo «new:»), en es_mx y en_us: las dos
     * páginas de cada uno y el popup de la lista de la barrera, abiertas y recorridas con clics reales. Capturas {@code BS_*}.
     */
    private static void baseScreensPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final String originalLang = mc.options.languageCode;
        final BlockPos[] at = new BlockPos[1];
        var lens = com.hmc.zenkai.registry.ModItems.NAMEK_LENSES.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE);
        for (String lang : new String[]{"es_mx", "en_us"}) {
            PLAN.add(() -> {
                mc.setScreen(null);
                mc.gui.getChat().clearMessages(false);   // recargar fuentes con el chat lleno cerraba el cliente
                mc.options.languageCode = lang;
                mc.getLanguageManager().setSelected(lang);
                mc.reloadResourcePacks();
                wait = 120;
            });
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    var level = sp.serverLevel();
                    at[0] = sp.blockPosition().offset(2, 0, 0);
                    level.setBlock(at[0], net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(at[0], com.hmc.zenkai.registry.ModBlocks.KI_TURRET.get().defaultBlockState(), 3);
                    if (level.getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiTurretBlockEntity be) {
                        be.machineLock().claim(sp);
                        be.fillEnergyForTests(20_000);
                        be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.SLOT_LENS,
                                new net.minecraft.world.item.ItemStack(lens.get()));
                        be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.SLOT_MODULE,
                                new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.TURRET_MODULE.get()));
                        be.storeXp(12_345);
                        sp.openMenu(be, buf -> buf.writeBlockPos(at[0]));
                    }
                });
                wait = 40;
            });
            PLAN.add(() -> { capture(mc, "BS0_turret_" + lang); hoverPanel(mc, 170, 51); wait = 8; });
            PLAN.add(() -> { capture(mc, "BS0b_turret_damage_" + lang); hoverPanel(mc, 0, 0); clickPanel(mc, 185, 11); wait = 15; });
            PLAN.add(() -> { capture(mc, "BS1_turret_module_" + lang); if (mc.player != null) mc.player.closeContainer(); wait = 10; });
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    var level = sp.serverLevel();
                    level.setBlock(at[0], net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(at[0], com.hmc.zenkai.registry.ModBlocks.BARRIER_GENERATOR.get().defaultBlockState(), 3);
                    if (level.getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity be) {
                        be.machineLock().claim(sp);
                        be.fillEnergyForTests(100_000);
                        be.items().setStackInSlot(com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity.SLOT_LENS,
                                new net.minecraft.world.item.ItemStack(lens.get()));
                        sp.openMenu(be, buf -> buf.writeBlockPos(at[0]));
                    }
                });
                wait = 40;
            });
            PLAN.add(() -> { capture(mc, "BS2_barrier_" + lang); clickPanel(mc, 185, 11); wait = 20; });
            PLAN.add(() -> { capture(mc, "BS3_barrier_empty_" + lang); wait = 5; });
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (!(sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity be)) return;
                    for (String id : new String[]{"enderman", "witch", "zombified_piglin", "elder_guardian", "wither_skeleton", "cave_spider", "creeper"}) {
                        be.setAllowed(net.minecraft.resources.ResourceLocation.withDefaultNamespace(id), true);
                    }
                    be.toggleClosed();
                });
                wait = 20;
            });
            PLAN.add(() -> { capture(mc, "BS4_barrier_list_" + lang); clickPanel(mc, 128, 136); wait = 15; });
            PLAN.add(() -> { capture(mc, "BS5_barrier_popup_" + lang); if (mc.screen != null) for (char c : "ske".toCharArray()) mc.screen.charTyped(c, 0); wait = 10; });
            PLAN.add(() -> { capture(mc, "BS6_barrier_search_" + lang); clickPanel(mc, 100, 66); wait = 20; });
            PLAN.add(() -> { capture(mc, "BS7_barrier_added_" + lang); if (mc.player != null) mc.player.closeContainer(); wait = 10; });
        }
        // Las entradas del Manual técnico (si Patchouli está), en español: es el texto más largo.
        if (net.neoforged.fml.ModList.get().isLoaded("patchouli")) {
            PLAN.add(() -> {
                mc.setScreen(null);
                mc.gui.getChat().clearMessages(false);   // recargar fuentes con el chat lleno cerraba el cliente
                mc.options.languageCode = "es_mx";
                mc.getLanguageManager().setSelected("es_mx");
                mc.reloadResourcePacks();
                wait = 120;
            });
            PLAN.add(() -> { command(mc, "advancement grant @s everything"); wait = 40; });
            for (String entry : new String[]{"turret_defense", "barrier_dome", "turret_lens_effect_upgrade"}) {
                PLAN.add(() -> { mc.setScreen(null); command(mc, "open-patchouli-book @s zenkai:tecnologia zenkai:maquinas/" + entry + " 0"); wait = 40; });
                PLAN.add(() -> { capture(mc, "BS8_book_" + entry); mc.setScreen(null); wait = 5; });
            }
        }
        PLAN.add(() -> {
            mc.options.languageCode = originalLang;
            mc.getLanguageManager().setSelected(originalLang);
            mc.options.save();
            wait = 5;
        });
    }

    private static void command(Minecraft mc, String text) {
        onServer(mc, sp -> sp.server.getCommands().performPrefixedCommand(sp.createCommandSourceStack().withPermission(4), text));
    }

    /** Clic izquierdo en un punto LOCAL de un panel de 256x256 centrado. */
    /** Pone el ratón sobre un punto del panel (sin foco, mover el cursor del sistema no cuenta: va por reflexión). */
    private static void hoverPanel(Minecraft mc, int x, int y) {
        if (mc.screen == null) return;
        double k = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        try {
            var fx = net.minecraft.client.MouseHandler.class.getDeclaredField("xpos");
            var fy = net.minecraft.client.MouseHandler.class.getDeclaredField("ypos");
            fx.setAccessible(true);
            fy.setAccessible(true);
            fx.setDouble(mc.mouseHandler, ((mc.screen.width - 256) / 2 + x) * k);
            fy.setDouble(mc.mouseHandler, ((mc.screen.height - 256) / 2 + y) * k);
        } catch (Exception ex) { Zenkai.LOGGER.warn("ScreenShots: hover", ex); }
    }

    private static void clickPanel(Minecraft mc, int x, int y) {
        if (mc.screen == null) return;
        double px = (mc.screen.width - 256) / 2 + x, py = (mc.screen.height - 256) / 2 + y;
        mc.screen.mouseClicked(px, py, 0);
        mc.screen.mouseReleased(px, py, 0);
    }

    /** Cambia la fabricadora en el servidor, la (re)abre y captura. */
    private static void fabricatorStep(Minecraft mc, BlockPos[] at, String name,
                                       java.util.function.Consumer<com.hmc.zenkai.content.blockentity.ArmorFabricatorBlockEntity> change) {
        PLAN.add(() -> {
            mc.setScreen(null);
            onServer(mc, sp -> {
                if (!(sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.ArmorFabricatorBlockEntity be)) return;
                change.accept(be);
                sp.openMenu(be, buf -> buf.writeBlockPos(at[0]));
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, name); wait = 3; });
    }

    /** Cambia la estación de imbuido en el servidor, la (re)abre con su pestaña guardada y captura. */
    private static void stationStep(Minecraft mc, BlockPos[] at, String name,
                                    java.util.function.Consumer<com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity> change) {
        PLAN.add(() -> {
            mc.setScreen(null);
            onServer(mc, sp -> {
                if (!(sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity be)) return;
                change.accept(be);
                sp.openMenu(be, buf -> { buf.writeBlockPos(at[1]); buf.writeVarInt(be.lastTab()); });
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, name); wait = 3; });
    }

    /**
     * Cámaras multibloque por celdas (modo «chambersizes», mundo «new:»): contención 1x1x2, 2x2x2 y 3x3x4 y tanque de
     * recuperación 1x1x2 y 2x2x3, cada una armada con ChamberFormation.build y fotografiada de frente, de espalda, en
     * diagonal desde arriba y con la puerta abierta (E1_chsize_*). Sirve para ver que no hay estirado ni líneas.
     */
    private static void chamberSizesPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        // {bloque (0 contención, 1 tanque), ancho, alto}
        final int[][] specs = { {0, 1, 2}, {0, 2, 2}, {0, 3, 4}, {1, 1, 2}, {1, 2, 3} };
        final BlockPos[] at = new BlockPos[specs.length];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            level.setDayTime(6000);
            for (int i = 0; i < specs.length; i++) {
                BlockPos origin = sp.blockPosition().offset(8, 0, i * 8);
                at[i] = origin;
                net.minecraft.world.level.block.Block blk = specs[i][0] == 0
                        ? com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER.get()
                        : com.hmc.zenkai.registry.ModBlocks.RECOVERY_TANK.get();
                var st = blk.defaultBlockState().setValue(com.hmc.zenkai.content.block.ChamberBlock.FACING, net.minecraft.core.Direction.WEST);
                for (int y = 0; y < specs[i][2]; y++) for (int x = 0; x < specs[i][1]; x++) for (int z = 0; z < specs[i][1]; z++) {
                    level.setBlock(origin.offset(x, y, z), st, 3);
                }
                if (level.getBlockEntity(origin) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece cp) com.hmc.zenkai.feature.chamber.ChamberFormation.build(cp);
            }
        }));
        PLAN.add(() -> wait = 40);
        for (int i = 0; i < specs.length; i++) {
            final int k = i;
            final int w = specs[i][1], h = specs[i][2];
            final String tag = (specs[i][0] == 0 ? "cont" : "tank") + w + "x" + w + "x" + h;
            // dx, dy, dz, yaw, pitch (desde el origen de la cámara; el frente mira a -x)
            float[][] views = { {-4.5f - h * 0.3f, 0.2f, w / 2f, -90f, 0f}, {w + 4.5f + h * 0.3f, 0.2f, w / 2f, 90f, 0f},
                    {-2.5f - w, h + 1.5f, -2.5f, -45f, 35f}, {w + 2.5f + w, h + 1.5f, w + 2.5f, 135f, 35f},
                    // A ras de suelo y con la mirada casi rasante sobre el borde (fallo de las líneas estiradas, 2026-12-09)
                    {-2.5f, 0.35f, -1.5f, -50f, 14f}, {-1.8f, 0.2f, w / 2f, -90f, 6f} };
            String[] names = { "front", "back", "top_front", "top_back", "low_a", "low_b" };
            for (int v = 0; v < views.length; v++) {
                final float[] view = views[v];
                final String name = names[v];
                PLAN.add(() -> {
                    onServer(mc, sp -> {
                        boolean fly = view[1] > 1f;
                        sp.getAbilities().mayfly = true;
                        sp.getAbilities().flying = fly;
                        sp.onUpdateAbilities();
                        sp.teleportTo(sp.serverLevel(), at[k].getX() + view[0], at[k].getY() + view[1],
                                at[k].getZ() + view[2], view[3], view[4]);
                    });
                    wait = 15;
                });
                PLAN.add(() -> { capture(mc, "E1_chsize_" + tag + "_" + name); wait = 3; });
            }
            // DESDE DENTRO (pedido del usuario 2026-12-10: los fallos de las caras internas —zócalo, suelo, marco del
            // techo— solo se ven desde el sitio del ocupante, y se repetían en las dos cámaras). Jugador volando en el centro
            // de la cámara cerrada (su colisión es hueca para quien está dentro): suelo, techo, fondo, frente y lados, y en
            // diagonal hacia las esquinas de abajo.
            float[][] inside = { {90f, 85f}, {90f, -85f}, {90f, 25f}, {-90f, 25f}, {0f, 25f}, {180f, 25f},
                    {45f, 55f}, {135f, 55f}, {45f, -50f} };
            String[] insideNames = { "in_floor", "in_ceiling", "in_back", "in_front", "in_side_s", "in_side_n",
                    "in_corner_a", "in_corner_b", "in_corner_up" };
            for (int v = 0; v < inside.length; v++) {
                final float[] view = inside[v];
                final String name = insideNames[v];
                PLAN.add(() -> {
                    onServer(mc, sp -> {
                        sp.getAbilities().mayfly = true;
                        sp.getAbilities().flying = true;
                        sp.onUpdateAbilities();
                        // Pies en h/2 - 1 (como poco 0,05 sobre el suelo): ojos algo por encima de la mitad.
                        double feet = Math.max(0.05, h / 2.0 - 1.0);
                        sp.teleportTo(sp.serverLevel(), at[k].getX() + w / 2.0, at[k].getY() + feet,
                                at[k].getZ() + w / 2.0, view[0], view[1]);
                    });
                    wait = 15;
                });
                PLAN.add(() -> { capture(mc, "E1_chsize_" + tag + "_" + name); wait = 3; });
            }
            // Puerta abierta (solo la contención: el tanque la abre igual desde su block entity)
            PLAN.add(() -> {
                onServer(mc, sp -> {
                    var be = sp.serverLevel().getBlockEntity(at[k]);
                    if (be instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity c && c.chamberLeader() != null) ((com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity) c.chamberLeader()).toggleDoor();
                    else if (be instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t && t.chamberLeader() != null) ((com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity) t.chamberLeader()).toggleDoor();
                    sp.getAbilities().flying = false;
                    sp.onUpdateAbilities();
                    sp.teleportTo(sp.serverLevel(), at[k].getX() - 3.5 - h * 0.3, at[k].getY() + 0.5, at[k].getZ() + w / 2f, -90f, 5f);
                });
                wait = 30;
            });
            PLAN.add(() -> { capture(mc, "E1_chsize_" + tag + "_door_open"); wait = 3; });
        }
    }

    /**
     * Pestaña lateral del cupo (modo «cupo», mundo «new:»; 2026-12-09): una contención 2x2x2 con tres zombis fijados en
     * espera y un tanque 2x2x3 con dos zombis heridos, cada una con su pantalla abierta por clic real y la pestaña del
     * cupo pulsada, más la misma con el popup cerrado. Mide que el popup no tapa el panel y que el plano se lee.
     */
    private static void cupoPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[2];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            level.setDayTime(6000);
            level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);   // en Pacífico el zombi se borra
            for (int i = 0; i < 2; i++) {
                BlockPos origin = sp.blockPosition().offset(8, 0, i * 8);
                at[i] = origin;
                net.minecraft.world.level.block.Block blk = i == 0
                        ? com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER.get()
                        : com.hmc.zenkai.registry.ModBlocks.RECOVERY_TANK.get();
                var st = blk.defaultBlockState().setValue(com.hmc.zenkai.content.block.ChamberBlock.FACING, net.minecraft.core.Direction.WEST);
                int h = i == 0 ? 2 : 3;
                for (int y = 0; y < h; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) level.setBlock(origin.offset(x, y, z), st, 3);
                if (level.getBlockEntity(origin) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece cp) com.hmc.zenkai.feature.chamber.ChamberFormation.build(cp);
                int mobs = i == 0 ? 3 : 2;
                double[][] spots = { {0.5, 0.5}, {1.5, 0.5}, {0.5, 1.5} };
                for (int m = 0; m < mobs; m++) {
                    var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
                    if (z == null) continue;
                    z.moveTo(origin.getX() + spots[m][0], origin.getY(), origin.getZ() + spots[m][1], 0f, 0f);
                    z.setNoAi(true);
                    z.setInvulnerable(true);
                    z.setPersistenceRequired();
                    if (i == 1) z.setHealth(2f);
                    level.addFreshEntity(z);
                }
            }
            if (level.getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity c
                    && c.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity l) l.toggleDoor();
            if (level.getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t
                    && t.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity l) l.toggleDoor();
        }));
        PLAN.add(() -> wait = 60);   // los mobs se fijan al entrar (holdArrivals, cada tick)
        for (int i = 0; i < 2; i++) {
            final int k = i;
            final String tag = i == 0 ? "cont" : "tank";
            PLAN.add(() -> {
                mc.setScreen(null);
                onServer(mc, sp -> {
                    sp.teleportTo(sp.serverLevel(), at[k].getX() - 3, at[k].getY(), at[k].getZ() + 1, -90f, 0f);
                    var be = sp.serverLevel().getBlockEntity(at[k]);
                    if (be instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity c && c.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity l) l.openMenuFor(sp);
                    else if (be instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t && t.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity l) l.openMenuFor(sp);
                });
                wait = 30;
            });
            PLAN.add(() -> { capture(mc, "H0_cupo_" + tag + "_closed"); clickPanel(mc, 256 + 2 + 10, 22 + 10); wait = 30; });
            PLAN.add(() -> { capture(mc, "H1_cupo_" + tag + "_open"); mc.setScreen(null); wait = 3; });
        }
    }

    /**
     * Cebos (modo «bait», mundo «new:»; 2026-12-09): contenciones de 1x1x2, 2x2x2 y 3x3x2 con la puerta abierta y cuatro
     * cebos de 64, 30, 10 y 1 (montones al fondo que crecen con la cantidad), vistas desde la puerta (`I0_bait_w*`) y desde
     * arriba en diagonal (`I1_bait_w*`); la pantalla de la 2x2 con las cuatro ranuras (`I2_gui`) y con la pestaña del cupo
     * abierta (`I3_gui_cupo`: con JEI en run/mods, su lista debe apartarse de la tira).
     */
    private static void baitPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[3];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            level.setDayTime(6000);
            var items = java.util.List.of(net.minecraft.world.item.Items.WHEAT, net.minecraft.world.item.Items.CARROT,
                    net.minecraft.world.item.Items.APPLE, net.minecraft.world.item.Items.WHEAT_SEEDS);
            int[] counts = {64, 30, 10, 1};
            for (int i = 0; i < 3; i++) {
                int w = i + 1;
                BlockPos origin = sp.blockPosition().offset(6, 0, i * 6 - 6);
                at[i] = origin;
                var st = com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER.get().defaultBlockState()
                        .setValue(com.hmc.zenkai.content.block.ChamberBlock.FACING, net.minecraft.core.Direction.WEST);
                for (int y = 0; y < 2; y++) for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) level.setBlock(origin.offset(x, y, z), st, 3);
                if (level.getBlockEntity(origin) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece cp) com.hmc.zenkai.feature.chamber.ChamberFormation.build(cp);
                if (level.getBlockEntity(origin) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity c
                        && c.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity l) {
                    for (int b = 0; b < 4; b++) {
                        l.upgradeHandler().setStackInSlot(com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity.SLOT_BAIT + b,
                                new net.minecraft.world.item.ItemStack(items.get(b), counts[b]));
                    }
                    if (!l.isOpen()) l.toggleDoor();
                }
            }
        }));
        PLAN.add(() -> wait = 40);
        for (int i = 0; i < 3; i++) {
            final int k = i, w = i + 1;
            PLAN.add(() -> {
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[k].getX() - 1.6, at[k].getY(), at[k].getZ() + w / 2.0, -90f, 35f));
                wait = 30;
            });
            PLAN.add(() -> { capture(mc, "I0_bait_w" + w); wait = 3; });
            PLAN.add(() -> {
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[k].getX() - 1.2, at[k].getY() + 2.6, at[k].getZ() - 0.8, -60f, 55f));
                wait = 30;
            });
            PLAN.add(() -> { capture(mc, "I1_bait_w" + w); wait = 3; });
        }
        PLAN.add(() -> {
            onServer(mc, sp -> {
                sp.teleportTo(sp.serverLevel(), at[1].getX() - 2, at[1].getY(), at[1].getZ() + 1, -90f, 0f);
                if (sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity c
                        && c.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity l) l.openMenuFor(sp);
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "I2_gui"); clickPanel(mc, 256 + 10, 22 + 26 + 10); wait = 30; });
        PLAN.add(() -> { capture(mc, "I3_gui_cupo"); mc.setScreen(null); wait = 3; });
    }

    /**
     * Lecturas y fluido de las cámaras (modo «chamberfx», mundo «new:»; 2026-12-09): una contención 2x2x2 y un tanque de
     * recuperación 2x2x3 con zombis dentro. `J0`/`J1`: frente con la puerta abierta y gente de pie (tira ámbar) y espalda
     * de la contención (plano C + barra fina); `J2`/`J3`: lo mismo con la puerta cerrada (trabajando). `J4..J8`: el tanque
     * abierto (ámbar), llenándose, curando, vaciándose y otra vez abierto (verde).
     */
    private static void chamberFxPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        final BlockPos[] at = new BlockPos[2];
        PLAN.add(() -> onServer(mc, sp -> {
            var level = sp.serverLevel();
            level.setDayTime(18000);   // de noche: se leen mejor las luces
            level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
            for (int i = 0; i < 2; i++) {
                BlockPos origin = sp.blockPosition().offset(6, 0, i * 7 - 3);
                at[i] = origin;
                net.minecraft.world.level.block.Block blk = i == 0
                        ? com.hmc.zenkai.registry.ModBlocks.KI_CONTAINMENT_CHAMBER.get()
                        : com.hmc.zenkai.registry.ModBlocks.RECOVERY_TANK.get();
                var st = blk.defaultBlockState().setValue(com.hmc.zenkai.content.block.ChamberBlock.FACING, net.minecraft.core.Direction.WEST);
                int h = i == 0 ? 2 : 3;
                for (int y = 0; y < h; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) level.setBlock(origin.offset(x, y, z), st, 3);
                if (level.getBlockEntity(origin) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece cp) com.hmc.zenkai.feature.chamber.ChamberFormation.build(cp);
                double[][] spots = { {0.5, 0.5}, {1.5, 1.5} };
                for (double[] sp2 : spots) {
                    var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
                    if (z == null) continue;
                    z.moveTo(origin.getX() + sp2[0], origin.getY(), origin.getZ() + sp2[1], 0f, 0f);
                    z.setNoAi(true);
                    z.setPersistenceRequired();
                    if (i == 1) z.setHealth(4f);
                    level.addFreshEntity(z);
                }
            }
            if (level.getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity c
                    && c.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity l) {
                if (!l.isOpen()) l.toggleDoor();
            }
            if (level.getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t
                    && t.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity l) {
                l.fillEnergyForTests(100_000);
                l.tank().fill(new net.neoforged.neoforge.fluids.FluidStack(com.hmc.zenkai.registry.ModFluids.HEALING_WATER.get(), 16_000),
                        net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                if (!l.isOpen()) l.toggleDoor();
            }
        }));
        PLAN.add(() -> wait = 40);
        // Contención: frente y espalda, abierta y luego cerrada.
        for (int phase = 0; phase < 2; phase++) {
            final int ph = phase;
            if (ph == 1) PLAN.add(() -> {
                onServer(mc, sp -> {
                    if (sp.serverLevel().getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity c
                            && c.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity l && l.isOpen()) l.toggleDoor();
                });
                wait = 40;
            });
            PLAN.add(() -> {
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() - 2.5, at[0].getY() + 0.5, at[0].getZ() + 1, -90f, -12f));
                wait = 30;
            });
            PLAN.add(() -> { capture(mc, "J" + (ph * 2) + "_cont_front"); wait = 3; });
            PLAN.add(() -> {
                onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() + 4.2, at[0].getY() + 0.3, at[0].getZ() + 1, 90f, -14f));
                wait = 30;
            });
            PLAN.add(() -> { capture(mc, "J" + (ph * 2 + 1) + "_cont_back"); wait = 3; });
        }
        // Tanque: abierto, cierra y se ve el ciclo entero.
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[1].getX() - 3.2, at[1].getY() + 0.8, at[1].getZ() + 1, -90f, -10f));
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "J4_tank_open"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t
                        && t.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity l) l.closeAndStart(null);
            });
            wait = 35;
        });
        PLAN.add(() -> { capture(mc, "J5_tank_filling"); wait = 50; });
        PLAN.add(() -> { capture(mc, "J6_tank_healing"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t
                        && t.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity l) l.abort();
            });
            wait = 10;
        });
        PLAN.add(() -> { capture(mc, "J7_tank_draining"); wait = 60; });
        PLAN.add(() -> { capture(mc, "J8_tank_done"); wait = 3; });
        // De día: un zombi dentro de cada cámara (puerta abierta, de pie) y otro de control fuera. Dentro NO deben arder:
        // la tapa corta la luz del cielo (ChamberBlock#propagatesSkylightDown). Resultado en el log («[chamberfx] sol»).
        final java.util.List<net.minecraft.world.entity.monster.Zombie> sun = new java.util.ArrayList<>();
        PLAN.add(() -> {
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                level.setDayTime(6000);
                for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.monster.Zombie.class, sp.getBoundingBox().inflate(40))) e.discard();
                BlockPos[] spots = { at[0], at[1], at[0].offset(-4, 0, -3) };
                for (BlockPos b : spots) {
                    var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
                    if (z == null) continue;
                    z.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5, 0f, 0f);
                    z.setNoAi(true);
                    z.setPersistenceRequired();
                    level.addFreshEntity(z);
                    sun.add(z);
                }
                sp.teleportTo(level, at[0].getX() - 4, at[0].getY() + 0.5, at[0].getZ() + 3, -120f, 5f);
            });
            wait = 100;
        });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                String[] names = {"contencion", "tanque", "fuera"};
                for (int i = 0; i < sun.size(); i++) {
                    var z = sun.get(i);
                    BlockPos eye = BlockPos.containing(z.getX(), z.getEyeY(), z.getZ());
                    com.hmc.zenkai.Zenkai.LOGGER.info("[chamberfx] sol {}: ardiendo={} cielo={} luzCielo={}", names[i], z.isOnFire(),
                            z.level().canSeeSky(eye), z.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, eye));
                }
            });
            capture(mc, "J9_day_sun");
            wait = 3;
        });
        // De día y de cerca: el tanque curando con el zombi dentro (cómo se ve el agua con luz de día) y la espalda de la
        // contención con algo de fluido en el tanque (la barra fina del monitor).
        PLAN.add(() -> {
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                if (sun.size() > 1) sun.get(1).setHealth(4f);
                if (level.getBlockEntity(at[1]) instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t
                        && t.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity l) {
                    l.tank().fill(new net.neoforged.neoforge.fluids.FluidStack(com.hmc.zenkai.registry.ModFluids.HEALING_WATER.get(), 16_000),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                    l.closeAndStart(null);
                }
                if (level.getBlockEntity(at[0]) instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity c
                        && c.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity l) {
                    l.tank().fill(new net.neoforged.neoforge.fluids.FluidStack(
                            com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE.fluid().source().get(), l.tank().getCapacity() * 2 / 5),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                }
                sp.teleportTo(level, at[1].getX() - 2.2, at[1].getY() + 0.9, at[1].getZ() + 1.3, -90f, 14f);
            });
            wait = 32;
        });
        PLAN.add(() -> { capture(mc, "J10_day_tank_filling"); wait = 60; });
        PLAN.add(() -> { capture(mc, "J10b_day_tank_healing"); wait = 3; });
        // Muro de lana roja detrás del tanque (2026-12-09, «a través del agua se ve el mundo de detrás»): si bajo el agua
        // asoma rojo, el fluido tapa en profundidad la pared del fondo. Frente, en diagonal y de lado, con el agua arriba.
        PLAN.add(() -> {
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                for (int y = 0; y < 5; y++) for (int z = -2; z < 4; z++)
                    level.setBlock(at[1].offset(3, y, z), net.minecraft.world.level.block.Blocks.RED_WOOL.defaultBlockState(), 3);
                sp.teleportTo(level, at[1].getX() - 2.6, at[1].getY() + 1.2, at[1].getZ() + 1, -90f, 6f);
            });
            mc.options.hideGui = true;
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "J12_tank_red_front"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[1].getX() - 2.2, at[1].getY() + 1.4, at[1].getZ() - 1.6, -55f, 10f));
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "J13_tank_red_diag"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[1].getX() + 1, at[1].getY() + 1.4, at[1].getZ() - 2.8, 0f, 8f));
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "J14_tank_red_side"); wait = 3; });
        // Tanque 2x2x2 con el frente al NORTE y agua a medias (la captura del usuario del 2026-12-09: la pared norte del
        // agua se apilaba en el bloque de abajo y salía doble). Dos aldeanos dentro; captura mientras se llena y llena.
        final BlockPos[] north = new BlockPos[1];
        PLAN.add(() -> {
            onServer(mc, sp -> {
                var level = sp.serverLevel();
                BlockPos o = at[1].offset(0, 0, -9);
                north[0] = o;
                var st = com.hmc.zenkai.registry.ModBlocks.RECOVERY_TANK.get().defaultBlockState()
                        .setValue(com.hmc.zenkai.content.block.ChamberBlock.FACING, net.minecraft.core.Direction.NORTH);
                for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) level.setBlock(o.offset(x, y, z), st, 3);
                if (level.getBlockEntity(o) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece cp) com.hmc.zenkai.feature.chamber.ChamberFormation.build(cp);
                for (double[] p : new double[][]{{0.5, 1.5}, {1.5, 1.5}}) {
                    var v = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
                    if (v == null) continue;
                    v.moveTo(o.getX() + p[0], o.getY(), o.getZ() + p[1], 180f, 0f);
                    v.setNoAi(true);
                    v.setHealth(4f);
                    level.addFreshEntity(v);
                }
                if (level.getBlockEntity(o) instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t
                        && t.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity l) {
                    l.fillEnergyForTests(100_000);
                    l.tank().fill(new net.neoforged.neoforge.fluids.FluidStack(com.hmc.zenkai.registry.ModFluids.HEALING_WATER.get(), 16_000),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                    if (!l.isOpen()) l.toggleDoor();
                }
                sp.teleportTo(level, o.getX() + 1, o.getY() + 0.9, o.getZ() - 2.4, 0f, 12f);
            });
            wait = 40;
        });
        PLAN.add(() -> {
            onServer(mc, sp -> {
                if (sp.serverLevel().getBlockEntity(north[0]) instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity t
                        && t.chamberLeader() instanceof com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity l) l.closeAndStart(null);
            });
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "J15_tank_north_half"); wait = 60; });
        PLAN.add(() -> { capture(mc, "J16_tank_north_full"); wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), north[0].getX() - 1.4, north[0].getY() + 1.6, north[0].getZ() - 2.0, -35f, 20f));
            wait = 20;
        });
        PLAN.add(() -> { capture(mc, "J17_tank_north_diag"); mc.options.hideGui = false; wait = 3; });
        PLAN.add(() -> {
            onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), at[0].getX() + 3.4, at[0].getY() + 0.6, at[0].getZ() + 1, 90f, -8f));
            mc.options.hideGui = true;   // sin la mano delante del monitor
            wait = 30;
        });
        PLAN.add(() -> { capture(mc, "J11_day_cont_back_bar"); mc.options.hideGui = false; wait = 3; });
    }

    /**
     * Habitación del Tiempo (modo «htc», con mundo «new:»): despensas llena y vacía, Mr. Popo, sus servicios y el submenú de las
     * oleadas, y las dos pruebas en marcha con su panel de arriba. Prefijo H. El log dice por qué no empezó una si no empieza.
     */
    private static void htcPlan(Minecraft mc) {
        final net.minecraft.world.entity.Entity[] popo = new net.minecraft.world.entity.Entity[1];
        final BlockPos base = com.hmc.zenkai.registry.ModStructureSegments.HTC_BASE;
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        PLAN.add(() -> { onServer(mc, sp -> {
            sp.server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
            var att = PlayerStatsAttachment.get(sp);
            for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 5000);
            att.setBody(att.getBodyMax());
            att.addEnergy(att.getEnergyMax());
            var type = com.hmc.zenkai.feature.technique.KiTechniqueType.valueOf("BLAST");
            att.techniques().unlock(type);
            att.techniques().addSlot(new com.hmc.zenkai.feature.technique.KiTechnique("", type, 0x66CCFF, 1, com.hmc.zenkai.feature.technique.TechniqueEffect.values()[0]));
            PlayerLifeCycle.sync(sp);
            com.hmc.zenkai.worldgen.HtcTravel.enterHtc(sp);
        }); wait = 120; });
        PLAN.add(() -> { capture(mc, "H0_entrada"); onServer(mc, sp -> {
            BlockPos chest = base.offset(23, 2, 24);
            if (sp.level().getBlockEntity(chest) instanceof com.hmc.zenkai.content.blockentity.RefillChestBlockEntity c) c.clearContent();
            Zenkai.LOGGER.info("[htc] cofre {} suelo {}", sp.level().getBlockState(chest), sp.level().getHeight(
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 39, 74));
            lookAt(sp, base.offset(23, 2, 24), 0.5, 0.2, 2.4);
        }); wait = 40; });
        PLAN.add(() -> { mc.options.hideGui = true; wait = 3; });
        PLAN.add(() -> { capture(mc, "H1_despensas"); mc.options.hideGui = false; onServer(mc, sp -> {
            var e = com.hmc.zenkai.registry.ModEntities.POPO.get().create(sp.serverLevel());
            if (e == null) return;
            BlockPos at = com.hmc.zenkai.registry.ModStructureSegments.HTC_ENTRANCE;
            e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
            sp.serverLevel().addFreshEntity(e);
            popo[0] = e;
            lookAt(sp, e.blockPosition(), 0, 0, 3);
        }); wait = 40; });
        PLAN.add(() -> { capture(mc, "H2_popo"); onServer(mc, sp -> {
            var m = (com.hmc.zenkai.content.entity.ZenkaiMasterEntity) popo[0];
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                    new com.hmc.zenkai.network.OpenMasterPayload(m.masterId(), m.getId(), m.serviceEntries(sp)));
        }); wait = 30; });
        PLAN.add(() -> { if (mc.screen instanceof MasterScreen ms) { ms.selectTab(2); ms.selectTab(1); ms.selectTab(2); } wait = 5; });
        PLAN.add(() -> {
            capture(mc, "H3_servicios");
            if (mc.screen instanceof MasterScreen ms) ms.openViewForShots(com.hmc.zenkai.feature.master.MasterServiceRules.VIEW_WAVES);
            wait = 25;
        });
        PLAN.add(() -> { capture(mc, "H4_oleadas"); mc.setScreen(null); onServer(mc, sp -> {
            var why = com.hmc.zenkai.feature.training.ShadowWaves.whyNot(sp);
            boolean ok = com.hmc.zenkai.feature.training.ShadowWaves.start(sp, com.hmc.zenkai.feature.training.ShadowWaves.Level.SOFT);
            Zenkai.LOGGER.info("[htc] oleadas empieza={} motivo={} en {}", ok, why, sp.position());
        }); wait = 75; });
        PLAN.add(() -> { capture(mc, "H5_cuenta_atras"); wait = 65; });
        // El borde de la zona: de lejos, de cerca por dentro y ya fuera con la cuenta atrás.
        PLAN.add(() -> { capture(mc, "H6_oleada_1"); onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), 39.5 + 40, sp.getY(), 134.5, -90f, 5f)); wait = 15; });
        PLAN.add(() -> { capture(mc, "H6b_borde_cerca"); onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), 39.5 + 57, sp.getY(), 134.5, 90f, 5f)); wait = 50; });
        PLAN.add(() -> { capture(mc, "H6c_fuera"); onServer(mc, sp ->
                com.hmc.zenkai.feature.training.ShadowWaves.finish(sp, com.hmc.zenkai.feature.training.ShadowWaves.Outcome.WON)); wait = 15; });
        PLAN.add(() -> { capture(mc, "H7_premio"); onServer(mc, sp -> {
            sp.teleportTo(sp.serverLevel(), 39.5, sp.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 39, 74), 74.5, 0f, -15f);
        }); wait = 120; });
        PLAN.add(() -> { onServer(mc, sp -> {
            var why = com.hmc.zenkai.feature.training.TargetPractice.whyNot(sp);
            Zenkai.LOGGER.info("[htc] tiro empieza={} motivo={}", com.hmc.zenkai.feature.training.TargetPractice.start(sp, 30, 1.0), why);
        }); wait = 175; });
        PLAN.add(() -> { capture(mc, "H8_tiro"); onServer(mc, sp -> sp.teleportTo(sp.serverLevel(), sp.getX(), sp.getY(), sp.getZ(), 80f, 0f)); wait = 12; });
        PLAN.add(() -> { capture(mc, "H9_tiro_flechas"); onServer(mc, sp -> com.hmc.zenkai.feature.training.TargetPractice.finish(sp, null)); wait = 10; });
        shot(mc, "HA_pantalla_tiro", TargetPracticeScreen::new);
        shot(mc, "HA2_editor_cofre", () -> new com.hmc.zenkai.client.gui.screens.RefillChestScreen(BlockPos.ZERO, "zenkai:chests/htc", 24_000L, false));
        PLAN.add(() -> { onServer(mc, sp -> sp.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModBlocks.REFILL_CHEST.get()))); wait = 10; });
        PLAN.add(() -> { onServer(mc, sp -> sp.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(com.hmc.zenkai.registry.ModItems.POPO_SPAWN_EGG.get()))); wait = 10; });
        PLAN.add(() -> { capture(mc, "HB_items"); wait = 3; });
    }

    /**
     * La pantalla de maestros y sus submenús (modo «mastertext», con mundo «new:»): para revisar que ningún texto se corte,
     * alargando antes el lang.
     */
    private static void masterTextPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        // Una espada gastada: sin nada que reparar, Tori-Bot no abre su selección de objeto.
        PLAN.add(() -> { onServer(mc, sp -> {
            var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
            sword.setDamageValue(100);
            sp.getInventory().setItem(0, sword);
        }); wait = 10; });
        final net.minecraft.world.entity.Entity[] now = new net.minecraft.world.entity.Entity[1];
        for (String id : new String[]{"toribot", "bills", "kaio"}) {
            PLAN.add(() -> { mc.setScreen(null); onServer(mc, sp -> {
                if (now[0] != null) now[0].discard();
                var e = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, id)).create(sp.serverLevel());
                if (e == null) return;
                e.moveTo(sp.getX(), sp.getY(), sp.getZ() + 3, 180f, 0f);
                if (e instanceof net.minecraft.world.entity.Mob m) m.setNoAi(true);
                sp.serverLevel().addFreshEntity(e);
                now[0] = e;
            }); wait = 20; });
            PLAN.add(() -> { onServer(mc, sp -> {
                if (!(now[0] instanceof com.hmc.zenkai.content.entity.ZenkaiMasterEntity m)) return;
                PlayerStatsAttachment.get(sp).markMasterMet(m.masterId());
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                        new com.hmc.zenkai.network.OpenMasterPayload(m.masterId(), m.getId(), m.serviceEntries(sp)));
            }); wait = 15; });
            for (int t = 0; t < 3; t++) {
                final int tab = t;
                PLAN.add(() -> { if (mc.screen instanceof MasterScreen ms) { ms.selectTab(tab); hoverGui(mc, 5, 5); } wait = 6; });
                PLAN.add(() -> { if (mc.screen instanceof MasterScreen) capture(mc, "TX_" + id + "_" + tab); wait = 1; });
            }
            String view = switch (id) {
                case "popo" -> com.hmc.zenkai.feature.master.MasterServiceRules.VIEW_WAVES;
                case "bills" -> com.hmc.zenkai.feature.master.ItemChoiceService.VIEW_FOOD;
                case "babidi" -> com.hmc.zenkai.feature.master.MasterServiceRules.VIEW_CONFIRM;
                case "toribot" -> com.hmc.zenkai.feature.master.ItemChoiceService.VIEW_ITEMS;
                default -> null;
            };
            if (view != null) {
                PLAN.add(() -> { if (mc.screen instanceof MasterScreen ms) ms.openViewForShots(view); wait = 20; });
                PLAN.add(() -> { capture(mc, "TY_" + id); wait = 2; });
            } else {
                PLAN.add(() -> { if (now[0] != null) net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new com.hmc.zenkai.network.MasterServicePacket("kaio", now[0].getId(), "locate")); wait = 25; });
                PLAN.add(() -> { capture(mc, "TY_" + id); wait = 2; });
            }
        }
    }

    private static void buildPlan(Minecraft mc) {
        if (world.startsWith("new:")) {
            if ("chamber".equals(mode)) chamberPlan(mc);
            else if (mode.equals("masters") || mode.startsWith("masters ")) mastersPlan(mc);
            else if ("travel".equals(mode)) travelPlan(mc);
            else if ("favors".equals(mode) || "pride".equals(mode)) favorsPlan(mc);
            else if ("guru".equals(mode)) guruPlan(mc);
            else if ("yemma".equals(mode)) yemmaPlan(mc);
            else if ("mastertext".equals(mode)) masterTextPlan(mc);
            else if ("interiors".equals(mode)) interiorsPlan(mc);
            else if ("finalform".equals(mode)) finalFormPlan(mc, "final_form");
            else if ("goldenblack".equals(mode)) finalFormPlan(mc, "golden_form", "black_form");
            else if (mode.startsWith("bodies")) bodiesPlan(mc);
            else if ("earlyforms".equals(mode)) { finalFormPlan(mc, "base", "second_form", "third_form"); masterFreezerShot(mc); }
            else if ("chambersizes".equals(mode)) chamberSizesPlan(mc);
            else if ("cupo".equals(mode)) cupoPlan(mc);
            else if ("bait".equals(mode)) baitPlan(mc);
            else if ("chamberfx".equals(mode)) chamberFxPlan(mc);
            else if ("genes".equals(mode)) genesPlan(mc);
            else if ("tanks".equals(mode)) tanksPlan(mc);
            else if ("ctm".equals(mode)) ctmPlan(mc);
            else if ("ctmstairs".equals(mode)) ctmStairsPlan(mc);
            else if ("motor".equals(mode)) motorPlan(mc);
            else if ("gravity".equals(mode)) gravityPlan(mc);
            else if ("basemachines".equals(mode)) baseMachinesPlan(mc);
            else if ("drones".equals(mode)) dronesPlan(mc);
            else if ("tech".equals(mode)) techPlan(mc);
            else if ("wrench".equals(mode)) wrenchPlan(mc);
            else if ("ponder".equals(mode)) ponderPlan(mc);
            else if ("itempipe".equals(mode)) itemPipePlan(mc);
            else if ("fabricator".equals(mode)) fabricatorPlan(mc);
            else if ("machines".equals(mode) || "portfaces".equals(mode)) machinesPlan(mc);
            else if ("capsule".equals(mode)) capsulePlan(mc);
            else if ("upgradebench".equals(mode)) upgradeBenchPlan(mc);
            else if ("radar".equals(mode)) radarPlan(mc);
            else if ("basescreens".equals(mode)) baseScreensPlan(mc);
            else if ("htc".equals(mode)) htcPlan(mc);
            else containersPlan(mc);
            return;
        }
        PLAN.add(() -> { setup(mc, Race.SAIYAN); wait = WAIT * 2; });
        if ("wishes".equals(mode)) { wishesPlan(mc); return; }
        if ("training".equals(mode)) { trainingPlan(mc); return; }
        // HUD en juego, sin pantalla.
        PLAN.add(() -> { mc.setScreen(null); wait = 20; });
        PLAN.add(() -> { capture(mc, "01_hud_ingame"); });
        shot(mc, "02_pause", () -> new PauseScreen(true));
        // Pestañas del menú Zenkai.
        shot(mc, "10_tab_stats", StatsScreen::new);
        shot(mc, "11_tab_techniques", TechniquesScreen::new);
        shot(mc, "12_tab_training", TrainingHubScreen::new);
        shot(mc, "13_tab_party", PartyScreen::new);
        shot(mc, "14_tab_config", ClientConfigScreen::new);
        shot(mc, "15_credits", CreditsScreen::new);
        shot(mc, "16_tab_story_comingsoon", () -> new ComingSoonScreen(ZenkaiTab.STORY));
        // Skill trees (solo captura, no se tocan).
        shot(mc, "20_skilltree_masters", SkillsTreeScreen::new, 120);
        shot(mc, "21_skilltree_transformations", SkillTreeScreen::new, 120);
        // Training.
        shot(mc, "30_training_shadow", ShadowTrainingScreen::new);
        shot(mc, "31_training_meditation", MeditationScreen::new);
        shot(mc, "32_training_target", TargetPracticeScreen::new);
        // Creación de personaje.
        shot(mc, "40_race_selection", RaceSelectionScreen::new);
        shot(mc, "41_appearance", () -> new AppearanceScreen(null, null, null));
        shot(mc, "42_head_appearance", () -> new HeadAppearanceScreen(null, null, null, false));
        shot(mc, "43_body_colors", () -> new BodyColorsScreen(new AppearanceScreen(null, null, null), null, null));
        shot(mc, "44_style_selection", () -> new StyleSelectionScreen(null, null, null));
        // Técnicas, HUD, ruedas.
        shot(mc, "50_technique_edit", () -> new TechniqueEditScreen(0));
        shot(mc, "51_hud_placement", () -> new HudPlacementScreen(null));
        shot(mc, "52_wheel", () -> new WheelScreen(WheelMenu.build(mc.player)));
        shot(mc, "53_instant_transmission", InstantTransmissionMenuScreen::new);
        shot(mc, "54_galactic_menu", GalacticMenuScreen::new);
        // Maestros y NPC.
        for (String m : new String[]{"kami", "korin", "kaio", "toribot", "bills", "whis", "roshi", "goku", "vegeta",
                "freezer", "cell", "babidi"}) {
            shot(mc, "60_master_" + m, () -> new MasterScreen(m, -1, List.of(
                    new OpenMasterPayload.ServiceEntry("train", net.minecraft.network.chat.Component.literal("Entrenar"), true,
                            net.minecraft.network.chat.Component.empty(), net.minecraft.network.chat.Component.literal("Lo que hace."), ""),
                    new OpenMasterPayload.ServiceEntry("other", net.minecraft.network.chat.Component.literal("Bloqueado"), false,
                            net.minecraft.network.chat.Component.literal("No disponible"), net.minecraft.network.chat.Component.literal("Lo que hace."), ""))));
        }
        shot(mc, "61_npc_marker", () -> new NpcMarkerScreen(BlockPos.ZERO, "saibaman", 0f, 0, 0, 0, 60, 6, 8, 48));
        shot(mc, "62_piece_connector", () -> new PieceConnectorScreen(BlockPos.ZERO, "default", "north"));
        shot(mc, "63_weight", () -> {
            WeightScreen.open(InteractionHand.MAIN_HAND, ModItems.WEIGHTED_STRAPS.get(), 0.5);
            Screen s = mc.screen;
            mc.screen = null;
            return s;
        });
        // Deseos de Shenlong.
        shot(mc, "70_wish_main", ShenlongWishScreen::new);
        shot(mc, "71_wish_immortal", () -> new ImmortalWishScreen(null));
        shot(mc, "72_wish_legendary", () -> new LegendaryWishScreen(null));
        shot(mc, "73_wish_revive_player", () -> new RevivePlayerWishScreen(null));
        shot(mc, "74_wish_revive_pet", () -> new RevivePetWishScreen(null));
        shot(mc, "75_wish_enchant_villager", () -> new EnchantVillagerWishScreen(null));
        shot(mc, "76_wish_training_points", () -> new TrainingPointsWishScreen(null));
        shot(mc, "77_wish_potential", () -> new PotentialWishScreen(null));
    }
}
