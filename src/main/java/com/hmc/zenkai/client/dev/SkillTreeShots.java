package com.hmc.zenkai.client.dev;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.screens.skilltree.SkillTreeScreen;
import com.hmc.zenkai.client.gui.screens.skilltree.SkillsTreeScreen;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.SkillTreeBuyPacket;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * HERRAMIENTA DE DESARROLLO: capturas automáticas de SkillTreeScreen (skill tree de transformaciones,
 * F2-F7), mismo patrón que FpWeaponShots. Solo se activa si existe {@code <run>/zenkai_treeshots.txt}; su
 * primera línea es la CARPETA del mundo que se abre (usar una COPIA: cambia raza, skills y TP del
 * jugador). Por cada raza de prueba pone el progreso, abre la pantalla, captura, simula rueda de zoom y
 * una compra real por SkillTreeBuyPacket, y vuelve a capturar. Salida en {@code zenkai_treeshots/}; al
 * terminar escribe done.txt y cierra el juego.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SkillTreeShots {
    private SkillTreeShots() {}

    private static final int WAIT_LOAD = 160, WAIT = 20;

    private static Boolean enabled;
    private static String world;
    private static boolean fadeOnly;
    private static boolean skillsOnly;
    private static boolean absorbOnly;
    private static boolean legendaryOnly;
    private static boolean godKiLostOnly;
    private static boolean mastersOnly;
    private static boolean perfOnly;
    private static boolean chronicleOnly;
    private static boolean longOnly;
    private static boolean addonsOnly;
    private static boolean iconsOnly;
    private static boolean majinOnly;
    private static boolean opened;
    private static boolean castOnly;
    private static boolean tipsOnly;
    private static boolean dominionOnly;
    private static boolean wheelOnly;
    private static boolean progressOnly;
    private static int ticks, step, wait;
    private static final List<Runnable> PLAN = new ArrayList<>();

    private static boolean enabled(Minecraft mc) {
        if (enabled == null) {
            enabled = false;
            if (FMLEnvironment.production) return false;
            File trigger = new File(mc.gameDirectory, "zenkai_treeshots.txt");
            if (trigger.isFile()) {
                try {
                    var lines = Files.readAllLines(trigger.toPath());
                    world = lines.get(0).trim();
                    fadeOnly = lines.size() > 1 && lines.get(1).trim().equals("fade"); // solo la prueba del fundido de fondos
                    skillsOnly = lines.size() > 1 && lines.get(1).trim().equals("skills"); // solo el árbol de skills por maestro
                    absorbOnly = lines.size() > 1 && lines.get(1).trim().equals("absorb"); // solo la absorción del Majin
                    godKiLostOnly = lines.size() > 1 && lines.get(1).trim().equals("godkilost"); // God Ki perdido con formas divinas compradas
                    legendaryOnly = lines.size() > 1 && lines.get(1).trim().equals("legendary"); // solo la línea del Legendario
                    mastersOnly = lines.size() > 1 && lines.get(1).trim().equals("masters"); // solo los retratos de los maestros
                    addonsOnly = lines.size() > 1 && lines.get(1).trim().equals("addons"); // packs integrados de ejemplo: ramas hermanas de dos autores
                    majinOnly = lines.size() > 1 && lines.get(1).trim().equals("majin"); // árbol de transformaciones del Majin (centrado de iconos)
                    tipsOnly = lines.size() > 1 && lines.get(1).trim().equals("majintips"); // tooltips por secciones: técnicas y Saciedad
                    progressOnly = lines.size() > 1 && lines.get(1).trim().equals("progress"); // Progreso del Majin e iconos divinos
                    wheelOnly = lines.size() > 1 && lines.get(1).trim().equals("wheel"); // rueda raíz por raza: hueco de raza y cabeza
                    dominionOnly = lines.size() > 1 && lines.get(1).trim().equals("dominion"); // nodo God Ki con el Dominio divino a 0, 37 y 100
                    castOnly = lines.size() > 1 && lines.get(1).trim().equals("majincast"); // apéndice y pose del Majin, de perfil
                    iconsOnly = lines.size() > 1 && lines.get(1).trim().equals("icons"); // pasivas de cada raza + icono de la técnica Absorción
                    perfOnly = lines.size() > 1 && lines.get(1).trim().equals("perf"); // tiempos de fotograma de SkillsTreeScreen
                    longOnly = lines.size() > 1 && lines.get(1).trim().equals("longtransform"); // secuencia larga de la primera transformación (3.ª persona, fotogramas)
                    chronicleOnly = lines.size() > 1 && lines.get(1).trim().equals("chronicle"); // la Crónica de Rage Forms (despertares reales por el servidor)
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
                opened = true;
                mc.getWindow().setWindowed(1600, 900);
                mc.createWorldOpenFlows().openWorld(world, () -> {});
            }
            return;
        }
        mc.options.pauseOnLostFocus = false;
        if (mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen) mc.setScreen(null);
        if (++ticks < WAIT_LOAD) return;
        if (PLAN.isEmpty() && step == 0) buildPlan(mc);
        if (wait > 0) { wait--; return; }
        if (step < PLAN.size()) {
            try { PLAN.get(step++).run(); }
            catch (Exception ex) { Zenkai.LOGGER.warn("SkillTreeShots: paso {} falló", step - 1, ex); }
            return;
        }
        try { Files.writeString(out(mc).toPath().resolve("done.txt"), "ok"); } catch (Exception ignored) {}
        enabled = false;
        mc.stop();
    }

    private static File out(Minecraft mc) {
        File d = new File(mc.gameDirectory, "zenkai_treeshots");
        d.mkdirs();
        return d;
    }

    /** Fundido entre fondos: hover en un nodo y en otro de otra rama, capturas a intervalos durante la transición. */
    private static void fadePlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN, 4, true, true, true, sp -> {}); wait = WAIT; });
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 60; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); mc.setScreen(new SkillTreeScreen()); wait = 10; });
        String[] ids = {"zenkai:ssj1", "zenkai:ssj_god"};
        for (int k = 0; k < ids.length; k++) {
            final String h = ids[k];
            final int kk = k;
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(ResourceLocation.parse(h));
                    SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                }
                wait = 14;
            });
            for (int i = 0; i < 6; i++) {
                final int ii = i;
                PLAN.add(() -> { capture(mc, "fade" + kk + "_" + ii); wait = 14; });
            }
            PLAN.add(() -> { wait = 90; });
        }
    }

    /** Jugador que tuvo God Ki y SSJ God y luego pierde la skill: la cadena debe volver a taparlo. */
    private static void godKiLostPlan(Minecraft mc) {
        PLAN.add(() -> {
            setup(mc, Race.SAIYAN, 4, true, true, false, sp -> {
                // God Ki como lo concede el juego (con suelo), no con setLevel.
                com.hmc.zenkai.feature.skilltree.SkillTree.grant(sp, com.hmc.zenkai.feature.skilltree.SkillTreeMigration.NODE_GOD_KI, 1,
                        com.hmc.zenkai.feature.skilltree.SkillTree.Via.RITUAL);
                PlayerStatsAttachment a = PlayerStatsAttachment.get(sp);
                a.skillTree().setOwned(ResourceLocation.parse("zenkai:ssj_god"), 1);
            });
            wait = WAIT;
        });
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 60; });
        PLAN.add(() -> capture(mc, "lost_0_with"));
        PLAN.add(() -> {
            mc.setScreen(null);
            var server = mc.getSingleplayerServer();
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                // Por el comando real, como lo hizo el usuario.
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPermission(4),
                        "zenkai skill revoke " + sp.getGameProfile().getName() + " god_ki");
            });
            wait = WAIT;
        });
        PLAN.add(() -> { mc.setScreen(new SkillTreeScreen()); wait = 60; });
        PLAN.add(() -> capture(mc, "lost_1_after"));
    }

    /**
     * Packs integrados de ejemplo (BuiltinExamplePacks): «Extra Transformations» y «AF Saiyan Transformations» cuelgan
     * formas del MISMO padre (SSJ4) desde dos namespaces. Activa ambos con /datapack enable + reload, compra por el
     * paquete real y vuelca por log qué posee y qué puede usar el jugador: las hermanas deben ser INDEPENDIENTES.
     */
    private static void addonsPlan(Minecraft mc) {
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var src = server.createCommandSourceStack().withPermission(4);
                for (String id : server.getPackRepository().getAvailableIds()) {
                    Zenkai.LOGGER.info("[ADDONS] pack disponible: {}", id);
                    if (id.contains("transformations") && !id.endsWith("(lang)")) {
                        server.getCommands().performPrefixedCommand(src, "datapack enable \"" + id + "\"");
                    }
                }
                server.getCommands().performPrefixedCommand(src, "reload");
            });
            wait = 160;
        });
        PLAN.add(() -> { setup(mc, Race.SAIYAN, 5, true, true, true, sp -> {
            PlayerStatsAttachment a = PlayerStatsAttachment.get(sp);
            a.addTP(3_000_000);
            a.skillTree().setOwned(ResourceLocation.parse("zenkai:ssj_god"), 1);
            a.skillTree().setOwned(ResourceLocation.parse("zenkai:ssj_blue"), 1);
            var vis = com.hmc.zenkai.feature.player.PlayerVisualAttachment.get(sp);   // Saiyan con pelo clásico negro, piel natural
            vis.setHairStyle(ResourceLocation.parse("zenkai_dmz:goku"));   // peinado de DMZ (por código, con variantes por forma)
            vis.setHairColorRgb(0x1A1A1A);
            vis.setCustomSkinColor(false);   // piel natural del Saiyan (el mundo de prueba trae la verde del Namekiano)
        }); wait = WAIT; });
        PLAN.add(() -> { addonLog(mc, "A) tras setup (nada comprado)"); wait = 5; });
        PLAN.add(() -> { mc.setScreen(new SkillTreeScreen()); wait = 60; });
        PLAN.add(() -> capture(mc, "addons_1_open"));
        PLAN.add(() -> { buy(mc, "af_saiyan_transformations:ssj5"); wait = 20; });
        PLAN.add(() -> { addonLog(mc, "B) tras comprar SSJ5 (Full Power NO debe estar poseída)"); wait = 5; });
        PLAN.add(() -> { buy(mc, "af_saiyan_transformations:ssj6"); wait = 20; });
        PLAN.add(() -> { buy(mc, "extra_transformations:ssj_blue_2"); wait = 20; });
        PLAN.add(() -> { buy(mc, "extra_transformations:ssj_blue_3"); wait = 20; });
        PLAN.add(() -> { addonLog(mc, "C) tras SSJ6, Blue 2 y Blue 3 (Full Power sigue sin comprar)"); wait = 5; });
        PLAN.add(() -> capture(mc, "addons_2_bought"));
        PLAN.add(() -> { buy(mc, "extra_transformations:ssj4_full_power"); wait = 20; });
        PLAN.add(() -> { addonLog(mc, "D) con las dos hermanas de SSJ4 compradas"); wait = 5; });
        PLAN.add(() -> { mc.setScreen(new SkillTreeScreen()); wait = 40; });
        PLAN.add(() -> capture(mc, "addons_3_all"));
        PLAN.add(() -> {   // alejar el lienzo para ver las ramas hermanas de SSJ4 y Blue
            if (mc.screen != null) for (int i = 0; i < 5; i++) mc.screen.mouseScrolled(mc.screen.width / 2.0, mc.screen.height / 2.0, 0, -1);
            wait = 30;
        });
        PLAN.add(() -> capture(mc, "addons_4_zoomout"));
        PLAN.add(() -> {   // tooltip de la forma de otro pack
            if (mc.screen instanceof SkillTreeScreen s) {
                int[] p = s.devFocus(ResourceLocation.parse("af_saiyan_transformations:ssj5"));
                SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
            }
            wait = 20;
        });
        PLAN.add(() -> capture(mc, "addons_5_tooltip"));
        // Las formas de ejemplo puestas: pelo (hair_style del JSON de la forma), aura y humo (aura_type), ojos y color de pelo.
        for (String f : new String[]{"zenkai:ssj3", "zenkai:ssj4", "af_saiyan_transformations:ssj5", "af_saiyan_transformations:ssj6", "extra_transformations:ssj_blue_2", "extra_transformations:ssj_blue_3", "extra_transformations:ssj4_full_power"}) {
            PLAN.add(() -> {
                mc.setScreen(null);
                var server = mc.getSingleplayerServer();
                if (server == null) return;
                server.execute(() -> {
                    var sp = server.getPlayerList().getPlayers().get(0);
                    sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(sp, ResourceLocation.parse(f));
                    PlayerLifeCycle.syncFormToTrackersAndSelf(sp);
                });
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                wait = 50;
            });
            PLAN.add(() -> capture(mc, "addons_form_" + f.substring(f.indexOf(':') + 1)));
        }
    }


    /** Pasiva de cada raza (hover en su nodo) y la pantalla de Técnicas como Majin (icono de Absorción). */
    private static void iconsPlan(Minecraft mc) {
        for (Race race : new Race[]{Race.HUMAN, Race.SAIYAN, Race.NAMEKIAN, Race.ARCOSIAN}) {
            final String tag = "passive_" + race.name().toLowerCase(java.util.Locale.ROOT);
            PLAN.add(() -> { setup(mc, race, 2, false, false, false, sp -> {}); wait = WAIT; });
            PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 30; });
            PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); mc.setScreen(new SkillTreeScreen()); wait = 10; });
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(com.hmc.zenkai.feature.skilltree.SkillTreeNodes.passiveNode(race));
                    SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                }
                wait = 40;
            });
            PLAN.add(() -> capture(mc, tag));
            PLAN.add(() -> { SkillTreeScreen.devMouse = null; });
        }
        // Ruta universal Potencial Desatado (su icono es una celda del atlas de formas): hover sobre su nodo, con un Saiyan.
        PLAN.add(() -> { setup(mc, Race.SAIYAN, 4, true, true, false, sp -> PlayerStatsAttachment.get(sp).skills().setLevel("potential_unlock", 1)); wait = WAIT; });  // comprada: el nodo sale en color, no apagado
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 30; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); mc.setScreen(new SkillTreeScreen()); wait = 10; });
        PLAN.add(() -> {
            if (mc.screen instanceof SkillTreeScreen s) {
                int[] p = s.devFocus(com.hmc.zenkai.feature.skilltree.SkillTreeMigration.NODE_POTENTIAL_UNLOCK);
                SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
            }
            wait = 40;
        });
        PLAN.add(() -> capture(mc, "potential_unlock"));
        PLAN.add(() -> { SkillTreeScreen.devMouse = null; });
        PLAN.add(() -> { setup(mc, Race.MAJIN, 2, false, false, false, sp ->
                com.hmc.zenkai.feature.technique.InnateTechniques.ensure(sp, PlayerStatsAttachment.get(sp))); wait = WAIT; });
        PLAN.add(() -> { mc.setScreen(new com.hmc.zenkai.client.gui.screens.TechniquesScreen()); wait = 30; });
        // Flecha derecha del selector (923,328 en píxeles de ventana): KI -> PHYSICAL -> MASTER -> SPECIAL, donde vive
        // Absorción (innata de raza = special()). Tres clics, uno por paso del plan para que la pantalla se reconstruya.
        for (int i = 0; i < 3; i++) {
            PLAN.add(() -> {
                double g = mc.getWindow().getGuiScale();
                if (mc.screen != null) { mc.screen.mouseClicked(923 / g, 328 / g, 0); mc.screen.mouseReleased(923 / g, 328 / g, 0); }
                wait = 15;
            });
        }
        PLAN.add(() -> capture(mc, "technique_absorb_majin"));
    }

    /** Escribe el cursor en píxeles de ventana (mover el del sistema no cuenta sin foco). */
    private static void cursor(Minecraft mc, double x, double y) {
        try {
            for (String n : new String[]{"xpos", "ypos"}) {
                var f = net.minecraft.client.MouseHandler.class.getDeclaredField(n);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, n.equals("xpos") ? x : y);
            }
        } catch (Exception ex) { Zenkai.LOGGER.warn("SkillTreeShots: cursor", ex); }
    }

    private static boolean hasTip(Object screen, String field) {
        try {
            var f = screen.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return f.get(screen) != null;
        } catch (Exception ex) { return false; }
    }

    /** Baja el cursor por la columna {@code x} y captura cada tooltip distinto (uno cada {@code gap} píxeles, hasta {@code max}). */
    private static void sweep(Minecraft mc, String name, String field, int x, int from, int to, int gap, int max) {
        int[] state = {0, -1000};
        for (int py = from; py <= to; py += 10) {
            final int y = py;
            PLAN.add(() -> { if (state[0] < max && y - state[1] >= gap) { cursor(mc, x, y); wait = 4; } });
            PLAN.add(() -> {
                if (state[0] >= max || y - state[1] < gap || mc.screen == null || !hasTip(mc.screen, field)) return;
                capture(mc, name + "_" + ++state[0]);
                state[1] = y;
            });
        }
    }

    /** Tooltips por secciones: Majin con la barra a medias, en el árbol, en Técnicas (físicas y especiales) y en Stats. */
    private static void progressPlan(Minecraft mc) {
        for (String f : new String[]{"base", "majin_god"}) {
            ResourceLocation form = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, f);
            PLAN.add(() -> { setup(mc, Race.MAJIN, 1, false, true, true, sp -> {
                PlayerStatsAttachment.get(sp).skills().setLevel("satiety", 2);
                PlayerStatsAttachment.get(sp).flags().setSatiety(30);
                sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get())
                        .addFormMastery(com.hmc.zenkai.feature.race.MajinSatiety.bodyId(2), 37.5f);
            }); wait = 30; });
            PLAN.add(() -> {
                mc.player.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(form);
                try {
                    var open = com.hmc.zenkai.client.gui.screens.StatsScreen.class.getDeclaredField("showProgress");
                    open.setAccessible(true);
                    open.setBoolean(null, true);
                } catch (ReflectiveOperationException ex) { Zenkai.LOGGER.error("[TreeShots] progreso", ex); }
                mc.setScreen(new com.hmc.zenkai.client.gui.screens.StatsScreen());
                wait = 5;
            });
            PLAN.add(() -> { capture(mc, "progreso_" + f); mc.setScreen(null); });
        }
        for (Race race : new Race[]{Race.HUMAN, Race.MAJIN}) {
            PLAN.add(() -> { setup(mc, race, 4, false, true, true, sp -> { }); wait = 30; });
            PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 30; });
            PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); mc.setScreen(new SkillTreeScreen()); wait = 10; });
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    s.devFocus(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, race == Race.HUMAN ? "human_god_evolution" : "majin_god_evolution"));
                }
                wait = 40;
            });
            PLAN.add(() -> capture(mc, "arbol_" + race.name().toLowerCase(java.util.Locale.ROOT)));
        }
    }

    private static void wheelPlan(Minecraft mc) {
        Object[][] who = {{Race.HUMAN, "base"}, {Race.HUMAN, "human_super"}, {Race.NAMEKIAN, "base"}, {Race.ARCOSIAN, "base"}, {Race.ARCOSIAN, "second_form"},
                {Race.SAIYAN, "oozaru"}, {Race.MAJIN, "base"}};
        for (Object[] w : who) {
            Race race = (Race) w[0];
            ResourceLocation form = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, (String) w[1]);
            PLAN.add(() -> { setup(mc, race, 4, false, false, false, sp -> {
                var look = com.hmc.zenkai.feature.player.PlayerVisualAttachment.get(sp);
                look.setSkinColorRgb(com.hmc.zenkai.feature.player.PlayerVisualAttachment.defaultSkinColorFor(race));
                look.setHairColorRgb(0x7A3A1A);
                var hair = com.hmc.zenkai.feature.race.hair.HairCatalog.options(race);
                if (!hair.isEmpty()) look.setHairStyle(hair.getFirst().id());
                PlayerLifeCycle.syncVisualToTrackersAndSelf(sp);
            }); wait = 30; });
            PLAN.add(() -> { var fm = mc.player.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get());
                    fm.setFormId(form); fm.setSelectedForm(form);
                    mc.setScreen(new com.hmc.zenkai.client.gui.wheel.WheelScreen(com.hmc.zenkai.client.gui.wheel.WheelMenu.build(mc.player))); wait = 3; });
            PLAN.add(() -> { capture(mc, "rueda_" + race.name().toLowerCase(java.util.Locale.ROOT) + "_" + w[1]); mc.setScreen(null); });
        }
    }

    private static void dominionPlan(Minecraft mc) {
        for (int d : new int[]{0, 37, 100}) {
            PLAN.add(() -> { setup(mc, Race.SAIYAN, 4, true, true, true, sp -> PlayerStatsAttachment.get(sp).flags().setDivineDominion(d)); wait = WAIT; });
            PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 30; });
            PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); mc.setScreen(new SkillTreeScreen()); wait = 10; });
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(com.hmc.zenkai.feature.skilltree.SkillTreeMigration.NODE_GOD_KI);
                    SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                }
                wait = 40;
            });
            PLAN.add(() -> { capture(mc, "dominion_" + d); SkillTreeScreen.devMouse = null; });
        }
    }

    private static void tipsPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.MAJIN, 1, false, false, false, sp -> {
            var att = PlayerStatsAttachment.get(sp);
            att.flags().setSatiety(10);
            att.skillTree().setOwned(com.hmc.zenkai.feature.skilltree.SkillTreeData.forTechnique("absorb").node(), 1);
            att.skillTree().setOwned(com.hmc.zenkai.feature.skilltree.SkillTreeData.forTechnique("candy_beam").node(), 1);
            for (var t : com.hmc.zenkai.feature.technique.PhysicalTechnique.values()) if (!t.special()) att.techniques().unlock(t);
            com.hmc.zenkai.feature.technique.InnateTechniques.ensure(sp, att);
        }); wait = WAIT; });
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 30; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); mc.setScreen(new SkillTreeScreen()); wait = 10; });
        for (String node : new String[]{"tech_absorb", "tech_candy_beam", "satiety"}) {
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "node/" + node));
                    SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                }
                wait = 40;
            });
            PLAN.add(() -> capture(mc, "arbol_" + node));
        }
        PLAN.add(() -> { SkillTreeScreen.devMouse = null; mc.setScreen(new com.hmc.zenkai.client.gui.screens.TechniquesScreen()); wait = 30; });
        Runnable next = () -> {
            double g = mc.getWindow().getGuiScale();
            if (mc.screen != null) { mc.screen.mouseClicked(923 / g, 328 / g, 0); mc.screen.mouseReleased(923 / g, 328 / g, 0); }
            wait = 15;
        };
        PLAN.add(next);
        sweep(mc, "tecnicas_fisicas", "rowTooltip", 760, 350, 620, 30, 6);
        PLAN.add(next);
        PLAN.add(next);
        sweep(mc, "tecnicas_especiales", "rowTooltip", 760, 350, 620, 30, 3);
        PLAN.add(() -> {
            try {
                var f = com.hmc.zenkai.client.gui.screens.StatsScreen.class.getDeclaredField("showStats");
                f.setAccessible(true);
                f.setBoolean(null, true);
            } catch (Exception ex) { Zenkai.LOGGER.warn("SkillTreeShots: popup", ex); }
            mc.setScreen(new com.hmc.zenkai.client.gui.screens.StatsScreen());
            wait = 20;
        });
        PLAN.add(() -> {
            double g = mc.getWindow().getGuiScale();
            if (mc.screen != null) { mc.screen.mouseClicked(980 / g, 540 / g, 0); mc.screen.mouseReleased(980 / g, 540 / g, 0); }
            wait = 15;
        });
        sweep(mc, "stats", "pendingTip", 340, 200, 700, 14, 20);
        PLAN.add(() -> { setup(mc, Race.MAJIN, 1, false, false, false, sp ->
                PlayerStatsAttachment.get(sp).skills().setLevel(com.hmc.zenkai.feature.race.MajinSatiety.SKILL, 2)); wait = WAIT; });
        PLAN.add(() -> { mc.setScreen(new com.hmc.zenkai.client.gui.wheel.WheelScreen(com.hmc.zenkai.client.gui.wheel.WheelMenu.build(mc.player))); wait = 20; });
        PLAN.add(() -> capture(mc, "rueda_majin"));
    }

    /** Árbol del Majin: vista general y un zoom por forma, para comprobar que cada icono queda centrado en su marco. */
    private static void majinPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.MAJIN, 6, false, false, true, sp -> {}); wait = WAIT; });
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 30; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); mc.setScreen(new SkillTreeScreen()); wait = 10; });
        PLAN.add(() -> capture(mc, "majin_0_open"));
        for (String f : new String[]{"majin_pure_evil", "majin_super", "majin_harmony", "majin_pure_chaos", "majin_god"}) {
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(ResourceLocation.parse("zenkai:" + f));
                    SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                    if (p == null) Zenkai.LOGGER.info("[TREESHOTS] majin sin nodo: {}", f);
                }
                wait = 30;
            });
            PLAN.add(() -> capture(mc, "majin_" + f));
        }
        for (String f : new String[]{"node/tech_absorb", "node/tech_candy_beam"}) {
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(ResourceLocation.parse("zenkai:" + f));
                    SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                    if (p == null) Zenkai.LOGGER.info("[TREESHOTS] majin sin nodo: {}", f);
                }
                wait = 30;
            });
            PLAN.add(() -> capture(mc, "majin_" + f.substring(5)));
        }
        // Rayo de caramelo: un zombi delante, convertido a cámara lenta (prueba también CandyTurnRenderMixin).
        PLAN.add(() -> {
            SkillTreeScreen.devMouse = null;
            mc.setScreen(null);
            mc.options.hideGui = true;
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().getFirst();
                sp.teleportTo(sp.serverLevel(), sp.getX(), sp.getY(), sp.getZ(), 0f, 8f);
                var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(sp.serverLevel());
                z.setPos(sp.getX(), sp.getY(), sp.getZ() + 3);
                z.setNoAi(true);
                z.setNoGravity(true);
                z.addTag("zenkai_shots");
                sp.serverLevel().addFreshEntity(z);
            });
            wait = 60;
        });
        PLAN.add(() -> capture(mc, "candy_0_before"));
        PLAN.add(() -> {
            for (var e : mc.level.entitiesForRendering()) {
                if (e instanceof net.minecraft.world.entity.monster.Zombie) {
                    com.hmc.zenkai.client.fx.CandyTurnFx.start(e.getId(), 20, 6f);
                }
            }
            wait = 50;
        });
        PLAN.add(() -> { capture(mc, "candy_1_tinted"); wait = 60; });
        PLAN.add(() -> capture(mc, "candy_2_shrunk"));
    }

    /** Rayo de caramelo y Absorción visto de perfil: reposo, carga y lanzamiento, con antena y con cola. */
    private static void castPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.MAJIN, 2, false, false, false, sp -> {}); wait = WAIT; });
        PLAN.add(() -> {
            mc.setScreen(null);
            mc.options.hideGui = true;
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().getFirst();
                sp.teleportTo(sp.serverLevel(), sp.getX(), sp.getY(), sp.getZ(), 0f, 0f);
                var cam = new net.minecraft.world.entity.decoration.ArmorStand(sp.serverLevel(),
                        sp.getX() - 2.6, sp.getY() + 0.1, sp.getZ() + 0.3);
                cam.setInvisible(true);
                cam.setNoGravity(true);
                cam.setYRot(-90f);
                cam.setYHeadRot(-90f);
                cam.addTag("zenkai_cam");
                sp.serverLevel().addFreshEntity(cam);
            });
            wait = 40;
        });
        PLAN.add(() -> {
            for (var e : mc.level.entitiesForRendering()) {
                if (e instanceof net.minecraft.world.entity.decoration.ArmorStand stand && stand.isInvisible()) {
                    mc.setCameraEntity(stand);
                }
            }
            wait = 20;
        });
        for (String head : new String[]{"tail", "antenna"}) {
            PLAN.add(() -> {
                com.hmc.zenkai.feature.player.PlayerVisualAttachment.get(mc.player).setBodyOption("head", head);
                wait = 20;
            });
            PLAN.add(() -> capture(mc, "cast_" + head + "_0_rest"));
            PLAN.add(() -> {
                com.hmc.zenkai.client.combat.MajinCastClient.localStart(
                        com.hmc.zenkai.feature.technique.PhysicalTechnique.CANDY_BEAM);
                wait = 20;
            });
            PLAN.add(() -> capture(mc, "cast_" + head + "_1_charge"));
            PLAN.add(() -> {
                var t = com.hmc.zenkai.feature.technique.PhysicalTechnique.CANDY_BEAM;
                com.hmc.zenkai.event.ZenkaiPalAnimations.playPhysical(mc.player, t);
                com.hmc.zenkai.client.combat.MajinCastClient.localRelease(t);
                wait = 4;
            });
            PLAN.add(() -> {
                var server = mc.getSingleplayerServer();
                server.execute(() -> {
                    var sp = server.getPlayerList().getPlayers().getFirst();
                    com.hmc.zenkai.feature.player.PlayerVisualAttachment.get(sp).setBodyOption("head", head);
                    com.hmc.zenkai.feature.race.MajinCandyBeam.cast(sp, 1.0, 1.0);
                });
                wait = 2;
            });
            PLAN.add(() -> { capture(mc, "cast_" + head + "_2_release"); wait = 40; });
        }
        PLAN.add(() -> {
            com.hmc.zenkai.client.combat.MajinCastClient.localStart(
                    com.hmc.zenkai.feature.technique.PhysicalTechnique.ABSORB);
            wait = 20;
        });
        PLAN.add(() -> capture(mc, "cast_absorb_1_charge"));
        PLAN.add(() -> {
            var t = com.hmc.zenkai.feature.technique.PhysicalTechnique.ABSORB;
            com.hmc.zenkai.event.ZenkaiPalAnimations.playPhysical(mc.player, t);
            com.hmc.zenkai.client.combat.MajinCastClient.localRelease(t);
            wait = 5;
        });
        PLAN.add(() -> capture(mc, "cast_absorb_2_release"));
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().getFirst();
                var level = sp.serverLevel();
                for (var old : level.getEntities(net.minecraft.world.entity.EntityType.ZOMBIE, x -> true)) old.discard();
                for (var old : level.getEntities(net.minecraft.world.entity.EntityType.IRON_GOLEM, x -> true)) old.discard();
                var att = PlayerStatsAttachment.get(sp);
                att.skillTree().setOwned(com.hmc.zenkai.feature.skilltree.SkillTreeData.forTechnique("absorb").node(), 1);
                com.hmc.zenkai.feature.technique.InnateTechniques.ensure(sp, att);
                att.flags().clearAbsorbedTypes();
                // El zombi ya cobrado (solo gota), la oveja nueva (las dos) y un golem sano y fuerte (solo flecha).
                att.flags().addAbsorbedType("minecraft:zombie");
                for (var at : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(at, 8);
                att.techniques().bindPhysical(0, com.hmc.zenkai.feature.technique.PhysicalTechnique.ABSORB);
                com.hmc.zenkai.feature.combat.CombatModeServerState.update(sp, true);
                com.hmc.zenkai.feature.player.PlayerLifeCycle.sync(sp);
                sp.teleportTo(level, sp.getX(), sp.getY(), sp.getZ(), 0f, 5f);
                var types = java.util.List.of(net.minecraft.world.entity.EntityType.ZOMBIE,
                        net.minecraft.world.entity.EntityType.SHEEP, net.minecraft.world.entity.EntityType.IRON_GOLEM);
                for (int i = 0; i < types.size(); i++) {
                    var m = (net.minecraft.world.entity.Mob) types.get(i).create(level);
                    m.setPos(sp.getX() + 2.5 - i * 2.5, sp.getY(), sp.getZ() + 6);
                    m.setNoAi(true);
                    level.addFreshEntity(m);
                }
            });
            mc.setCameraEntity(mc.player);
            mc.options.hideGui = false;
            wait = 20;
        });
        PLAN.add(() -> { if (!com.hmc.zenkai.client.CombatModeClientState.isActive()) {
            com.hmc.zenkai.client.CombatModeClientState.toggle(mc); } wait = 40; });
        PLAN.add(() -> capture(mc, "marks"));
    }

    private static void buy(Minecraft mc, String node) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.hmc.zenkai.feature.skilltree.SkillTreeBuyPacket(ResourceLocation.parse(node)));
    }

    private static void addonLog(Minecraft mc, String title) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var sp = server.getPlayerList().getPlayers().get(0);
            PlayerStatsAttachment a = PlayerStatsAttachment.get(sp);
            StringBuilder sb = new StringBuilder("[ADDONS] ").append(title).append(" | TP=").append(a.getTP());
            for (String id : new String[]{"zenkai:ssj4", "af_saiyan_transformations:ssj5", "af_saiyan_transformations:ssj6",
                    "extra_transformations:ssj4_full_power", "extra_transformations:ssj_blue_2", "extra_transformations:ssj_blue_3"}) {
                ResourceLocation rl = ResourceLocation.parse(id);
                var node = com.hmc.zenkai.feature.skilltree.SkillTreeNodes.find(Race.SAIYAN, rl);
                String state = node == null ? "SIN-NODO" : com.hmc.zenkai.feature.skilltree.SkillTreeNodes.evaluate(sp, node).state().name();
                sb.append("\n   ").append(id).append(": owned=").append(a.skillTree().owns(rl))
                        .append(" unlocked=").append(com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, rl))
                        .append(" estado=").append(state)
                        .append(" enCadena=").append(com.hmc.zenkai.feature.skilltree.FormAccess.depthOf(Race.SAIYAN, rl) > 0);
            }
            for (String base : new String[]{"zenkai:classic", "zenkai_dmz:goku", "zenkai_dmz:vegeta"}) {
                for (String id : new String[]{"zenkai:ssj3", "zenkai:ssj4", "af_saiyan_transformations:ssj5", "af_saiyan_transformations:ssj6",
                        "extra_transformations:ssj_blue_2", "extra_transformations:ssj_blue_3", "extra_transformations:ssj4_full_power"}) {
                    var hs = com.hmc.zenkai.feature.race.hair.HairCatalog.effectiveStyle(ResourceLocation.parse(base),
                            ResourceLocation.parse(id), Race.SAIYAN);
                    sb.append("\n   pelo ").append(base).append(" con ").append(id).append(" -> ").append(hs == null ? null : hs.id());
                }
            }
            for (String id : new String[]{"zenkai:ssj3", "zenkai:ssj4", "af_saiyan_transformations:ssj5", "af_saiyan_transformations:ssj6",
                    "extra_transformations:ssj_blue_2", "extra_transformations:ssj_blue_3", "extra_transformations:ssj4_full_power"}) {
                sb.append("\n   variante de pelo DMZ en ").append(id).append(" = ")
                        .append(com.hmc.zenkai.feature.race.hair.strand.HairFormVariants.wanted(ResourceLocation.parse(id)));
            }
            for (String cur : new String[]{"zenkai:ssj3", "zenkai:ssj4", "af_saiyan_transformations:ssj5", "af_saiyan_transformations:ssj6",
                    "zenkai:ssj_blue", "extra_transformations:ssj_blue_2", "extra_transformations:ssj_blue_3"}) {
                sb.append("\n   tecla de transformar desde ").append(cur).append(" -> ")
                        .append(com.hmc.zenkai.feature.player.PlayerFormAttachment.resolveNextForm(sp, Race.SAIYAN, ResourceLocation.parse(cur)));
            }
            var visLog = com.hmc.zenkai.feature.player.PlayerVisualAttachment.get(sp);
            sb.append("\n   estilo de pelo guardado=").append(visLog.getHairStyleId()).append(" existe=")
                    .append(com.hmc.zenkai.feature.race.hair.HairCatalog.get(visLog.getHairStyle()) != null);
            sb.append("\n   peldaños mortales poseídos=");
            for (var id : com.hmc.zenkai.feature.skilltree.FormAccess.purchasableChain(Race.SAIYAN)) {
                if (a.skillTree().owns(id)) sb.append(id).append(' ');
            }
            Zenkai.LOGGER.info(sb.toString());
        });
    }

    private static void buildPlan(Minecraft mc) {
        if (majinOnly) { majinPlan(mc); return; }
        if (castOnly) { castPlan(mc); return; }
        if (tipsOnly) { tipsPlan(mc); return; }
        if (iconsOnly) { iconsPlan(mc); return; }
        if (dominionOnly) { dominionPlan(mc); return; }
        if (wheelOnly) { wheelPlan(mc); return; }
        if (progressOnly) { progressPlan(mc); return; }
        if (fadeOnly) { fadePlan(mc); return; }
        if (skillsOnly) { skillsPlan(mc); return; }
        if (absorbOnly) { absorbPlan(mc); return; }
        if (legendaryOnly) { legendaryPlan(mc); return; }
        if (godKiLostOnly) { godKiLostPlan(mc); return; }
        if (mastersOnly) { mastersPlan(mc); return; }
        if (perfOnly) { perfPlan(mc); return; }
        if (chronicleOnly) { chroniclePlan(mc); return; }
        if (longOnly) { longPlan(mc); return; }
        if (addonsOnly) { addonsPlan(mc); return; }
        // Tutorial (F7): la primera apertura lo enseña; se captura y se cierra con Esc.
        PLAN.add(() -> {
            setup(mc, Race.SAIYAN, 3, false, false, false, sp -> {});
            wait = WAIT;
        });
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = WAIT; });
        PLAN.add(() -> capture(mc, "tutorial_1"));
        PLAN.add(() -> { if (mc.screen != null) mc.screen.mouseClicked(10, 10, 0); wait = 5; });
        PLAN.add(() -> capture(mc, "tutorial_2"));
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); wait = 5; });

        // Saiyan sin ritual: requisitos y pistas, ruta marcada hasta SSJ3, pasiva comprable.
        scene(mc, Race.SAIYAN, 2, false, false, false, sp -> {}, "zenkai:node/race_saiyan", "saiyan",
                "zenkai:ssj3", new String[]{"zenkai:ssj3", "zenkai:node/race_saiyan", "zenkai:oozaru"});
        // Ritual de SSJ4 hecho + audiencia: Súper Oozaru y SSJ4 se revelan (animación) y la cadena
        // queda HABILITADA con God Ki asomando.
        scene(mc, Race.SAIYAN, 4, true, true, false, sp -> {}, "zenkai:ssj4", "saiyan_audience",
                null, new String[]{"zenkai:super_oozaru", "zenkai:ssj4", "zenkai:node/god_ki"});
        // Saiyan con God Ki: SSJ God se compra como nodo propio; UI/UE desbloqueados.
        scene(mc, Race.SAIYAN, 4, true, false, true, sp -> {}, "zenkai:ssj_god", "saiyan_godki",
                "zenkai:ultra_instinct", new String[]{"zenkai:ssj_god", "zenkai:ssj_blue", "zenkai:node/ultra_instinct"});
        // Arcosiano con Black: el ritual (forzado) le da solo God Ki, que cuelga de Golden.
        scene(mc, Race.ARCOSIAN, 6, false, false, false,
                sp -> com.hmc.zenkai.feature.skilltree.GodKi.debugCompleteRitual(sp),
                "zenkai:node/race_arcosian", "arcosian_ritual",
                null, new String[]{"zenkai:node/god_ki", "zenkai:node/race_arcosian", "zenkai:black_form"});
        // Tutorial del hub de Training (mismo widget).
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new com.hmc.zenkai.client.gui.screens.TrainingHubScreen()); wait = WAIT; });
        PLAN.add(() -> capture(mc, "training_tutorial_1"));
        PLAN.add(() -> { if (mc.screen != null) mc.screen.mouseClicked(10, 10, 0); wait = 5; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.mouseClicked(10, 10, 0); wait = 5; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.mouseClicked(10, 10, 0); wait = 5; });
        PLAN.add(() -> capture(mc, "training_tutorial_4"));
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); wait = 5; });
        PLAN.add(() -> { mc.setScreen(null); wait = 5; });
        // Namekiano: Gigante como interruptor bajo la Base; Súper Namekiano primero y Naranja (oculta) después.
        scene(mc, Race.NAMEKIAN, 2, false, false, false, sp -> {}, "zenkai:node/namek_giant", "namek",
                null, new String[]{"zenkai:namek_orange", "zenkai:node/namek_giant"});
        // Saiyan divino: Evolution de Blue (la hermana Rosé no se dibuja).
        scene(mc, Race.SAIYAN, 4, true, false, true, sp -> {}, "zenkai:ssj_god", "saiyan_evo",
                null, new String[]{"zenkai:ssj_blue", "zenkai:ssj_blue_evolution"});
        // Humano sellado: Indomitable Spirit no puede quedar tapado por la cadena.
        scene(mc, Race.HUMAN, 3, false, false, false, sp -> {}, "zenkai:human_indomitable_spirit", "human_sealed",
                null, new String[]{"zenkai:human_indomitable_spirit", "zenkai:node/race_human"});
    }

    /**
     * Árbol de skills por maestro: kami y korin conocidos, kaio y toribot no. Tutorial, un hover por rama
     * (la primera espera el fundido del cielo), skill compartida, maestro desconocido con su pista, la
     * puerta y una subida de nivel real por SkillBuyPacket.
     */
    // ── Rendimiento de SkillsTreeScreen ─────────────────────────────────────────

    private static boolean perfMeasuring;
    private static long perfPre, perfLastPre;
    private static final java.util.ArrayList<Double> PERF_RENDER = new java.util.ArrayList<>(), PERF_FRAME = new java.util.ArrayList<>();
    private static final StringBuilder PERF_OUT = new StringBuilder();

    @SubscribeEvent
    public static void onScreenPre(net.neoforged.neoforge.client.event.ScreenEvent.Render.Pre e) {
        if (!perfMeasuring || !(e.getScreen() instanceof SkillsTreeScreen)) return;
        perfPre = System.nanoTime();
        if (perfLastPre != 0) PERF_FRAME.add((perfPre - perfLastPre) / 1e6);
        perfLastPre = perfPre;
    }

    @SubscribeEvent
    public static void onScreenPost(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post e) {
        if (!perfMeasuring || !(e.getScreen() instanceof SkillsTreeScreen)) return;
        PERF_RENDER.add((System.nanoTime() - perfPre) / 1e6);
    }

    private static String stats(java.util.List<Double> v) {
        if (v.isEmpty()) return "sin datos";
        var sorted = new ArrayList<>(v);
        java.util.Collections.sort(sorted);
        double sum = 0;
        for (double d : sorted) sum += d;
        return String.format(java.util.Locale.ROOT, "media %.2f ms, p95 %.2f, max %.2f (%d fotogramas)",
                sum / sorted.size(), sorted.get((int) (sorted.size() * 0.95)), sorted.get(sorted.size() - 1), sorted.size());
    }

    private static void perfCase(Minecraft mc, String label, boolean mine, boolean skipEdges, boolean skipBg, int zoomSteps) {
        PLAN.add(() -> {
            SkillsTreeScreen.devSkipEdges = skipEdges;
            SkillsTreeScreen.devSkipBg = skipBg;
            if (mc.screen instanceof SkillsTreeScreen s) {
                s.devSetMine(mine);
                // zoomSteps: rueda sobre el centro (positivo = acerca); el zoom persiste entre casos, se compensa abajo.
                for (int i = 0; i < Math.abs(zoomSteps); i++) s.mouseScrolled(s.width / 2.0, s.height / 2.0, 0, zoomSteps > 0 ? 1 : -1);
            }
            wait = 30; // calentar
        });
        PLAN.add(() -> { PERF_RENDER.clear(); PERF_FRAME.clear(); perfLastPre = 0; perfMeasuring = true; wait = 120; });
        PLAN.add(() -> {
            perfMeasuring = false;
            PERF_OUT.append(label).append("\n  screen.render: ").append(stats(PERF_RENDER))
                    .append("\n  intervalo entre fotogramas: ").append(stats(PERF_FRAME)).append("\n");
            if (mc.screen instanceof SkillsTreeScreen s && zoomSteps != 0) {
                for (int i = 0; i < Math.abs(zoomSteps); i++) s.mouseScrolled(s.width / 2.0, s.height / 2.0, 0, zoomSteps > 0 ? -1 : 1);
            }
        });
    }

    private static void perfPlan(Minecraft mc) {
        PLAN.add(() -> {
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(260);
            setup(mc, Race.SAIYAN, 3, false, false, false, sp -> {
                var att = PlayerStatsAttachment.get(sp);
                for (String id : new String[]{"ki_sense", "fly", "run", "meditation", "parry_mastery", "ki_infuse", "ki_fist",
                        "ki_control", "ki_block", "instant_transmission"}) att.skills().setLevel(id, 3);
                for (String w : new String[]{"ki_sword", "ki_axe", "ki_mace", "ki_scythe", "ki_hammer", "ki_shield"}) att.skills().setLevel(w, 1);
                for (String m : new String[]{"kami", "korin", "kaio", "toribot", "bills", "whis",
                "roshi", "goku", "vegeta", "freezer", "cell", "babidi", "popo", "piccolo"}) att.markMasterMet(m);
            });
            wait = WAIT;
        });
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillsTreeScreen()); wait = WAIT; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); wait = 5; });
        PLAN.add(() -> { mc.setScreen(new SkillsTreeScreen()); wait = WAIT; });
        perfCase(mc, "maestros, completo", false, false, false, 0);
        PLAN.add(() -> capture(mc, "perf_masters"));
        perfCase(mc, "maestros, sin aristas", false, true, false, 0);
        perfCase(mc, "maestros, sin fondo", false, false, true, 0);
        perfCase(mc, "maestros, sin aristas ni fondo", false, true, true, 0);
        perfCase(mc, "mis habilidades, completo", true, false, false, 0);
        PLAN.add(() -> capture(mc, "perf_mine"));
        perfCase(mc, "mis habilidades, sin aristas", true, true, false, 0);
        perfCase(mc, "mis habilidades, sin fondo", true, false, true, 0);
        perfCase(mc, "mis habilidades, sin aristas ni fondo", true, true, true, 0);
        perfCase(mc, "mis habilidades, completo, zoom 2x", true, false, false, 1);
        perfCase(mc, "mis habilidades, completo, zoom 0,5x", true, false, false, -1);
        PLAN.add(() -> {
            SkillsTreeScreen.devSkipEdges = false;
            SkillsTreeScreen.devSkipBg = false;
            try { Files.writeString(out(mc).toPath().resolve("perf.txt"), PERF_OUT.toString()); } catch (Exception ignored) {}
        });
    }

    private static void skillsPlan(Minecraft mc) {
        PLAN.add(() -> {
            setup(mc, Race.SAIYAN, 3, false, false, false, sp -> {
                var att = PlayerStatsAttachment.get(sp);
                att.skills().setLevel("ki_sense", 3);
                att.skills().setLevel("fly", 2);
                att.skills().setLevel("run", 4);
                att.skills().setLevel("meditation", 5);
                att.skills().setLevel("parry_mastery", 4);
                att.markMasterMet("kami");
                att.markMasterMet("korin");
            });
            wait = WAIT;
        });
        // Tutorial con la cámara LEJOS (rama de Tori-Bot): cada paso debe traerla al nodo que resalta.
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillsTreeScreen()); wait = WAIT; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); wait = 5; });
        // Si el tutorial no llegó a abrirse solo, el Escape de arriba cerró la PANTALLA y cada captura siguiente salía sobre el
        // mundo (2026-11-12): se reabre antes de seguir.
        PLAN.add(() -> { reopenSkills(mc); if (mc.screen instanceof SkillsTreeScreen s) { s.devFocus(3, null); s.devStartTutorial(); } wait = 40; });
        for (int i = 1; i <= 7; i++) {
            final int n = i;
            PLAN.add(() -> capture(mc, "skills_tutorial_" + n));
            PLAN.add(() -> { if (mc.screen != null) mc.screen.mouseClicked(10, 10, 0); wait = 40; });
        }
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); wait = 5; });
        PLAN.add(() -> { reopenSkills(mc); wait = WAIT; });
        String[][] hovers = {
                {"0", "m:kami", "kami_master"}, {"0", "ki_sense@kami", "kami_kisense"}, {"0", "meditation@kami", "kami_meditation"},
                {"1", "m:korin", "korin_master"}, {"1", "run@korin", "korin_run"}, {"1", "ki_fist@korin", "korin_fist_unlearned"},
                {"2", "m:kaio", "kaio_master_unknown"}, {"2", "kaioken@kaio", "kaio_kaioken_silhouette"},
                {"2", "meditation@kaio", "kaio_meditation_shared"},
                {"3", "m:toribot", "toribot_master_unknown"}, {"3", "gate", "toribot_gate"}};
        for (String[] h : hovers) {
            PLAN.add(() -> {
                if (mc.screen instanceof SkillsTreeScreen s) {
                    int[] p = s.devFocus(Integer.parseInt(h[0]), h[1]);
                    SkillsTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                }
                wait = 90; // el fundido del cielo dura 3,2 s
            });
            PLAN.add(() -> capture(mc, "skills_" + h[2]));
        }
        PLAN.add(() -> {
            if (mc.screen instanceof SkillsTreeScreen s) {
                int[] p = s.devFocus(1, "run@korin");
                SkillsTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                if (p != null) { s.mouseClicked(p[0] + 3, p[1] + 3, 0); s.mouseReleased(p[0] + 3, p[1] + 3, 0); }
            }
            wait = 20;
        });
        PLAN.add(() -> capture(mc, "skills_armed"));
        PLAN.add(() -> {
            if (mc.screen instanceof SkillsTreeScreen s) {
                int[] p = s.devFocus(1, "run@korin");
                if (p != null) { s.mouseClicked(p[0] + 3, p[1] + 3, 0); s.mouseReleased(p[0] + 3, p[1] + 3, 0); }
            }
            wait = WAIT;
        });
        PLAN.add(() -> capture(mc, "skills_bought"));
        PLAN.add(() -> {
            SkillsTreeScreen.devMouse = null;
            if (mc.screen != null) mc.screen.mouseScrolled(mc.getWindow().getGuiScaledWidth() / 2.0,
                    mc.getWindow().getGuiScaledHeight() / 2.0, 0, -1);
            wait = WAIT / 2;
        });
        PLAN.add(() -> capture(mc, "skills_overview"));
    }

    /**
     * Retratos de los maestros en el árbol de skills: los cuatro conocidos; por rama, el nodo sin hover, con
     * hover y con zoom x2; al final la vista general (zoom 0,5) con los cuatro a la vez.
     */
    private static void mastersPlan(Minecraft mc) {
        String[] masters = {"kami", "korin", "kaio", "toribot", "bills", "whis",
                "roshi", "goku", "vegeta", "freezer", "cell", "babidi", "popo", "piccolo"};
        PLAN.add(() -> {
            setup(mc, Race.SAIYAN, 3, false, false, false, sp -> {
                var att = PlayerStatsAttachment.get(sp);
                for (String m : masters) att.markMasterMet(m);
                att.skills().setLevel("ki_sense", 3);
                att.skills().setLevel("run", 4);
            });
            wait = WAIT;
        });
        PLAN.add(() -> { mc.setScreen(new SkillsTreeScreen()); wait = WAIT; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); wait = 5; });
        PLAN.add(() -> { mc.setScreen(new SkillsTreeScreen()); wait = WAIT; });
        for (int b = 0; b < masters.length; b++) {
            final int bb = b;
            final String m = masters[b];
            PLAN.add(() -> {
                SkillsTreeScreen.devMouse = null;
                if (mc.screen instanceof SkillsTreeScreen s) s.devFocus(bb, "m:" + m);
                wait = 90; // el fundido del cielo dura 3,2 s
            });
            PLAN.add(() -> capture(mc, "masters_" + m));
            PLAN.add(() -> {
                if (mc.screen instanceof SkillsTreeScreen s) {
                    int[] p = s.devFocus(bb, "m:" + m);
                    SkillsTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                }
                wait = 10;
            });
            PLAN.add(() -> capture(mc, "masters_" + m + "_hover"));
            PLAN.add(() -> {
                SkillsTreeScreen.devMouse = null;
                if (mc.screen instanceof SkillsTreeScreen s) {
                    int[] p = s.devFocus(bb, "m:" + m);
                    if (p != null) s.mouseScrolled(p[0], p[1], 0, 1);
                }
                wait = 10;
            });
            PLAN.add(() -> capture(mc, "masters_" + m + "_zoom2"));
            PLAN.add(() -> {
                if (mc.screen instanceof SkillsTreeScreen s) {
                    int[] p = s.devFocus(bb, "m:" + m);
                    if (p != null) s.mouseScrolled(p[0], p[1], 0, -1);
                }
                wait = 5;
            });
        }
        // Puerta «Transformaciones» de la rama de Tori-Bot: normal, con hover y con zoom x2.
        PLAN.add(() -> { SkillsTreeScreen.devMouse = null; if (mc.screen instanceof SkillsTreeScreen s) s.devFocus(3, "gate"); wait = 10; });
        PLAN.add(() -> capture(mc, "masters_gate"));
        PLAN.add(() -> {
            if (mc.screen instanceof SkillsTreeScreen s) {
                int[] p = s.devFocus(3, "gate");
                SkillsTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
            }
            wait = 10;
        });
        PLAN.add(() -> capture(mc, "masters_gate_hover"));
        PLAN.add(() -> {
            SkillsTreeScreen.devMouse = null;
            if (mc.screen instanceof SkillsTreeScreen s) {
                int[] p = s.devFocus(3, "gate");
                if (p != null) s.mouseScrolled(p[0], p[1], 0, 1);
            }
            wait = 10;
        });
        PLAN.add(() -> capture(mc, "masters_gate_zoom2"));
        PLAN.add(() -> {
            if (mc.screen instanceof SkillsTreeScreen s) {
                int[] p = s.devFocus(3, "gate");
                if (p != null) s.mouseScrolled(p[0], p[1], 0, -1);
            }
            wait = 5;
        });
        PLAN.add(() -> {
            SkillsTreeScreen.devMouse = null;
            if (mc.screen != null) mc.screen.mouseScrolled(mc.getWindow().getGuiScaledWidth() / 2.0,
                    mc.getWindow().getGuiScaledHeight() / 2.0, 0, -1);
            wait = WAIT / 2;
        });
        PLAN.add(() -> capture(mc, "masters_overview"));
    }

    private static net.minecraft.world.entity.LivingEntity absZ1, absZ2, absZ3;

    /** Zombi sin IA delante del jugador (+3 en X), con vida máxima y vida actual dadas. */
    private static net.minecraft.world.entity.LivingEntity absZombie(net.minecraft.server.level.ServerPlayer sp,
                                                                     double maxHealth, double health) {
        return absMob(sp, net.minecraft.world.entity.EntityType.ZOMBIE, maxHealth, health);
    }

    private static net.minecraft.world.entity.LivingEntity absMob(net.minecraft.server.level.ServerPlayer sp,
            net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.Mob> type, double maxHealth, double health) {
        var z = type.create(sp.serverLevel());
        z.moveTo(sp.getX() + 3.0, sp.getY(), sp.getZ(), 0f, 0f);
        z.setNoAi(true);
        z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(maxHealth);
        z.setHealth((float) health);
        sp.serverLevel().addFreshEntity(z);
        return z;
    }

    /**
     * Absorción del Majin como TÉCNICA con masa arrojada: (1) un zombi SANO muy por debajo del PL del Majin es absorbido
     * (dominado) lanzando la técnica por ActionResolver, el embudo real; (2) un objetivo FUERTE y sano se rechaza y sigue
     * vivo; (3) el mismo objetivo fuerte al 20 % de vida se absorbe. Cada resultado va al log ([TREESHOTS] absorb).
     */
    private static void absorbPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.MAJIN, 2, false, false, false, sp -> {}); wait = WAIT; });
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var level = sp.serverLevel();
                var att = PlayerStatsAttachment.get(sp);
                com.hmc.zenkai.feature.technique.InnateTechniques.ensure(sp, att);
                Zenkai.LOGGER.info("[TREESHOTS] absorb desbloqueada sola={}",
                        att.techniques().isUnlocked(com.hmc.zenkai.feature.technique.PhysicalTechnique.ABSORB));
                com.hmc.zenkai.feature.combat.CombatModeServerState.update(sp, true);
                sp.getInventory().clearContent();
                att.addEnergy(att.getEnergyMax());
                att.consumeStamina(-att.getStaminaMax());
                sp.setYRot(-90f); // mira al +X
                sp.setXRot(0f);
                // El mundo de pruebas es una copia reutilizada: fuera zombis de ejecuciones anteriores y masa vieja.
                for (var old : level.getEntities(net.minecraft.world.entity.EntityType.ZOMBIE, e -> true)) old.discard();
                for (var old : level.getEntities(net.minecraft.world.entity.EntityType.IRON_GOLEM, e -> true)) old.discard();
                att.flags().clearAbsorbedTypes();
                absZ1 = absZombie(sp, 20, 20);   // sano pero muy débil frente al Majin: dominado
                var r = com.hmc.zenkai.feature.action.ActionResolver.firePhysical(sp,
                        com.hmc.zenkai.feature.technique.PhysicalTechnique.ABSORB);
                Zenkai.LOGGER.info("[TREESHOTS] absorb 1 lanzada: {} motivo={} (PL mio {})", r.reject(),
                        com.hmc.zenkai.feature.race.MajinAbsorption.refusal(sp, absZ1), att.getPowerLevel());
            });
            wait = 80;
        });
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var att = PlayerStatsAttachment.get(sp);
                Zenkai.LOGGER.info("[TREESHOTS] absorb 1 resultado: dominado vivo={} (debe ser false) pilas={}",
                        absZ1.isAlive(), att.flags().getAbsorbedTypes().size());
                // Para probar la regla SIN dominio hay que ser débil: se bajan los atributos del Majin hasta
                // acercar su PL al de un zombi (176). Ver el log «PL mio».
                for (var at : new com.hmc.zenkai.feature.ZenkaiAttributes[]{com.hmc.zenkai.feature.ZenkaiAttributes.STRENGTH,
                        com.hmc.zenkai.feature.ZenkaiAttributes.WILLPOWER, com.hmc.zenkai.feature.ZenkaiAttributes.DEXTERITY,
                        com.hmc.zenkai.feature.ZenkaiAttributes.CONSTITUTION, com.hmc.zenkai.feature.ZenkaiAttributes.SPIRIT}) {
                    att.setAttribute(at, 8);
                }
                att.setStatMultiplier(1.0);
                absZ2 = absMob(sp, net.minecraft.world.entity.EntityType.IRON_GOLEM, 100, 100); // casi tan fuerte como yo y SANO -> exige vida baja
                Zenkai.LOGGER.info("[TREESHOTS] absorb PL mio ahora={} (zombi ~176)", att.getPowerLevel());
                Zenkai.LOGGER.info("[TREESHOTS] absorb 2 fuerte y sano: motivo={}",
                        com.hmc.zenkai.feature.race.MajinAbsorption.refusal(sp, absZ2));
                com.hmc.zenkai.feature.race.MajinAbsorption.throwMass(sp);
            });
            wait = 80;
        });
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var att = PlayerStatsAttachment.get(sp);
                Zenkai.LOGGER.info("[TREESHOTS] absorb 2 resultado: fuerte sano vivo={} (debe ser true) pilas={} (debe seguir igual)",
                        absZ2.isAlive(), att.flags().getAbsorbedTypes().size());
                absZ2.discard();
                absZ3 = absMob(sp, net.minecraft.world.entity.EntityType.IRON_GOLEM, 100, 20);  // el mismo, al 20 %
                Zenkai.LOGGER.info("[TREESHOTS] absorb 3 fuerte al 20%: motivo={} (debe ser null)",
                        com.hmc.zenkai.feature.race.MajinAbsorption.refusal(sp, absZ3));
                com.hmc.zenkai.feature.race.MajinAbsorption.throwMass(sp);
            });
            wait = 80;
        });
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var att = PlayerStatsAttachment.get(sp);
                Zenkai.LOGGER.info("[TREESHOTS] absorb 3 resultado: vivo={} (debe ser false) pilas={} bono={} total={}",
                        absZ3.isAlive(), att.flags().getAbsorbedTypes().size(),
                        com.hmc.zenkai.feature.race.MajinSatiety.bonus(sp), att.flags().getAbsorbedTypes().size());
            });
            wait = 5;
        });
        PLAN.add(() -> capture(mc, "absorb_after"));
    }

    /**
     * Línea del Legendario (solo Saiyan): sin isLegendary las formas están cerradas y el nodo oculto; con él se abre
     * ssj_green (con SSJ1) y ssj_green_max pide el 100 % de maestría de la anterior. La cadena de la rueda NO debe
     * cambiar (nextFrom). Se transforma de verdad en ssj_green para la captura (pelo verde, aura wild, escala). Al log.
     */
    private static void legendaryPlan(Minecraft mc) {
        PLAN.add(() -> { setup(mc, Race.SAIYAN, 4, true, false, false, sp -> {
            var att = PlayerStatsAttachment.get(sp);
            att.setLegendary(false);
            sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).addFormMastery(
                    com.hmc.zenkai.feature.forms.FormIds.SSJ_GREEN, -1000f);
        }); wait = WAIT; });
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var att = PlayerStatsAttachment.get(sp);
                var G = com.hmc.zenkai.feature.forms.FormIds.SSJ_GREEN;
                var M = com.hmc.zenkai.feature.forms.FormIds.SSJ_GREEN_MAX;
                Zenkai.LOGGER.info("[TREESHOTS] legendary cadena saiyan={}",
                        com.hmc.zenkai.feature.forms.FormRegistry.chainFor(Race.SAIYAN));
                Zenkai.LOGGER.info("[TREESHOTS] legendary SIN flag: ssj1={} verde={} max={} nodoVisible={}",
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, com.hmc.zenkai.feature.forms.FormIds.SSJ1),
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, G),
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, M),
                        com.hmc.zenkai.feature.skilltree.SkillTreeNodes.revealed(sp,
                                com.hmc.zenkai.feature.skilltree.SkillTreeNodes.find(Race.SAIYAN, G)));
                att.setLegendary(true);
                Zenkai.LOGGER.info("[TREESHOTS] legendary CON flag: verde={} max={} (max debe ser false: sin maestría) nodoVisible={}",
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, G),
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, M),
                        com.hmc.zenkai.feature.skilltree.SkillTreeNodes.revealed(sp,
                                com.hmc.zenkai.feature.skilltree.SkillTreeNodes.find(Race.SAIYAN, G)));
                var SU = com.hmc.zenkai.feature.skilltree.FormAccess.class;
                var I = com.hmc.zenkai.feature.forms.FormIds.IKARI;
                var S2 = com.hmc.zenkai.feature.forms.FormIds.SSJ2;
                var S3 = com.hmc.zenkai.feature.forms.FormIds.SSJ3;
                Zenkai.LOGGER.info("[TREESHOTS] legendary BLOQUEO: ikari usable={} ssj2 unlocked={} usable={} (debe ser true/false) ssj3 unlocked={} usable={} (true/false) ssj4 unlocked={}",
                        com.hmc.zenkai.feature.skilltree.FormAccess.usable(sp, I),
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, S2), com.hmc.zenkai.feature.skilltree.FormAccess.usable(sp, S2),
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, S3), com.hmc.zenkai.feature.skilltree.FormAccess.usable(sp, S3),
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, com.hmc.zenkai.feature.forms.FormIds.SSJ4));
                att.setLegendary(false);
                Zenkai.LOGGER.info("[TREESHOTS] legendary SIN flag: ikari usable={} ssj2 usable={} (debe ser false/true)",
                        com.hmc.zenkai.feature.skilltree.FormAccess.usable(sp, I), com.hmc.zenkai.feature.skilltree.FormAccess.usable(sp, S2));
                att.setLegendary(true);
                sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).addFormMastery(G, 250f);
                Zenkai.LOGGER.info("[TREESHOTS] legendary verde al 100%: max={} (debe ser true)",
                        com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(sp, M));
                sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(sp, G);
                PlayerLifeCycle.sync(sp);
                PlayerLifeCycle.syncFormToTrackersAndSelf(sp);
            });
            wait = 30;
        });
        PLAN.add(() -> { mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); wait = 40; });
        PLAN.add(() -> capture(mc, "legendary_form_3p"));
        PLAN.add(() -> { mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); mc.setScreen(new SkillTreeScreen()); wait = 30; });
        PLAN.add(() -> {
            if (mc.screen instanceof SkillTreeScreen sc) {
                int[] p = sc.devFocus(ResourceLocation.parse("zenkai:ssj2"));
                SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
            }
            wait = 90;
        });
        PLAN.add(() -> capture(mc, "legendary_tree"));
        PLAN.add(() -> { SkillTreeScreen.devMouse = null; });
    }

    /**
     * Crónica de Rage Forms: genera hechos REALES con RageSystem en el servidor integrado (despertar, progreso, un hecho ignorado por
     * el enfriamiento, mascotas hasta que salga la barra de desplazamiento), abre la pestaña con el botón de verdad (petición por
     * packet) y captura: árbol con el botón, lista, tooltip de una fila, lista desplazada y crónica vacía.
     */
    private static void chroniclePlan(Minecraft mc) {
        PLAN.add(() -> {
            setup(mc, Race.SAIYAN, 1, false, false, false, sp -> {});
            wait = WAIT;
        });
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                com.hmc.zenkai.feature.rage.RageChronicle.get(sp).load(null);
                PlayerStatsAttachment.get(sp).flags().setRageAllyEventTick(-1L);
                int prev = com.hmc.zenkai.config.ServerConfig.RAGE_ALLY_EVENT_COOLDOWN.get();
                com.hmc.zenkai.config.ServerConfig.RAGE_ALLY_EVENT_COOLDOWN.set(0);
                try {
                    com.hmc.zenkai.feature.rage.RageSystem.handle(sp, com.hmc.zenkai.feature.rage.RageTrigger.ALLY_DEATH, "dev-1", "Krillin");
                    com.hmc.zenkai.feature.rage.RageSystem.handle(sp, com.hmc.zenkai.feature.rage.RageTrigger.ALLY_DOWNED, "dev-2", "Yamcha");
                    com.hmc.zenkai.feature.rage.RageSystem.handle(sp, com.hmc.zenkai.feature.rage.RageTrigger.ALLY_RESCUED, "dev-3", "Piccolo");
                    for (int i = 0; i < 9; i++) {
                        com.hmc.zenkai.feature.rage.RageSystem.handle(sp, com.hmc.zenkai.feature.rage.RageTrigger.PET_DEATH, "dev-pet-" + i, "Rex " + i);
                    }
                } finally {
                    com.hmc.zenkai.config.ServerConfig.RAGE_ALLY_EVENT_COOLDOWN.set(prev);
                }
                // Un hecho dentro del enfriamiento (acaba de gastarse): queda anotado como ignorado.
                com.hmc.zenkai.config.ServerConfig.RAGE_ALLY_EVENT_COOLDOWN.set(36000);
                com.hmc.zenkai.feature.rage.RageSystem.handle(sp, com.hmc.zenkai.feature.rage.RageTrigger.ALLY_DEATH, "dev-late", "Gohan");
                com.hmc.zenkai.config.ServerConfig.RAGE_ALLY_EVENT_COOLDOWN.set(prev);
            });
            wait = WAIT;
        });
        PLAN.add(() -> { forgetTutorial(); mc.setScreen(new SkillTreeScreen()); wait = 40; });
        PLAN.add(() -> { if (mc.screen != null) mc.screen.keyPressed(256, 0, 0); mc.setScreen(new SkillTreeScreen()); wait = 40; });
        PLAN.add(() -> { SkillTreeScreen.devMouse = new int[]{5, 5}; wait = 5; });   // el ratón fuera del visor: un tooltip de nodo tapaba el botón
        PLAN.add(() -> capture(mc, "chronicle_0_tree"));
        PLAN.add(() -> { if (mc.screen instanceof SkillTreeScreen s) s.devOpenChronicle(); SkillTreeScreen.devMouse = new int[]{5, 5}; wait = 30; });
        PLAN.add(() -> capture(mc, "chronicle_1_list"));
        PLAN.add(() -> {
            if (mc.screen instanceof SkillTreeScreen s) SkillTreeScreen.devMouse = s.devChronicleRow(1);
            wait = 5;
        });
        PLAN.add(() -> capture(mc, "chronicle_2_tooltip"));
        PLAN.add(() -> {
            SkillTreeScreen.devMouse = null;
            if (mc.screen instanceof SkillTreeScreen s) {
                int[] c = s.devChronicleRow(2);
                s.mouseScrolled(c[0], c[1], 0, -4);
                SkillTreeScreen.devMouse = s.devChronicleRow(1);
            }
            wait = 5;
        });
        PLAN.add(() -> capture(mc, "chronicle_3_scrolled"));
        PLAN.add(() -> {
            SkillTreeScreen.devMouse = null;
            var server = mc.getSingleplayerServer();
            if (server != null) server.execute(() ->
                    com.hmc.zenkai.feature.rage.RageChronicle.get(server.getPlayerList().getPlayers().get(0)).load(null));
            if (mc.screen != null) mc.screen.keyPressed(256, 0, 0);   // Esc vuelve al árbol
            wait = 10;
        });
        PLAN.add(() -> { SkillTreeScreen.devMouse = new int[]{5, 5}; wait = 5; });
        PLAN.add(() -> capture(mc, "chronicle_4_back_to_tree"));
        PLAN.add(() -> { if (mc.screen instanceof SkillTreeScreen s) s.devOpenChronicle(); wait = 30; });
        PLAN.add(() -> capture(mc, "chronicle_5_empty"));
        PLAN.add(() -> SkillTreeScreen.devMouse = null);
    }

    /**
     * Secuencia LARGA de la primera transformación: despierta SSJ1 por RageSystem (la vía real: FormChangedEvent avisa por packet y el
     * compositor la consume al detectar el cambio) con la cámara en tercera persona, y captura un fotograma cada 6 ticks durante 4 s.
     * Después repite el mismo cambio (base y de nuevo SSJ1): ya no es la primera vez, así que sale la CORTA, para compararlas.
     */
    private static void longPlan(Minecraft mc) {
        PLAN.add(() -> {
            setup(mc, Race.SAIYAN, 1, false, false, false, sp -> {});
            wait = WAIT;
        });
        PLAN.add(() -> {
            mc.setScreen(null);
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            var server = mc.getSingleplayerServer();
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var att = PlayerStatsAttachment.get(sp);
                att.flags().setRageAllyEventTick(-1L);
                att.flags().forgetLongCinematicSeen("zenkai:ssj1");   // la migración de la copia lo marca como visto
                // Poder alto: con los atributos de partida el aura apenas se dibuja y no se vería el estallido.
                for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 3000);
                att.addEnergy(att.getEnergyMax());
                PlayerLifeCycle.sync(sp);
                var forms = sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get());
                forms.setFormId(sp, com.hmc.zenkai.feature.forms.FormIds.BASE);
            });
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
            wait = 60;
        });
        PLAN.add(() -> capture(mc, "long_before"));
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                com.hmc.zenkai.feature.rage.RageSystem.handle(sp, com.hmc.zenkai.feature.rage.RageTrigger.ALLY_DEATH, "long-1", "Krillin");
            });
            wait = 4;
        });
        // Escena de despertar (60 ticks): un fotograma cada 3 ticks para ver pose, viñeta, destello, título y grietas.
        for (int i = 0; i < 26; i++) {
            final int k = i;
            PLAN.add(() -> { capture(mc, String.format("long_%02d", k)); wait = 2; });
        }
        // Segunda vez: volver a base y a SSJ1 (la forma ya está vista: secuencia corta).
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var forms = sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get());
                forms.setFormId(sp, com.hmc.zenkai.feature.forms.FormIds.BASE);
                com.hmc.zenkai.feature.player.PlayerLifeCycle.syncFormToTrackersAndSelf(sp);
            });
            wait = 60;
        });
        PLAN.add(() -> {
            var server = mc.getSingleplayerServer();
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var forms = sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get());
                forms.setFormId(sp, com.hmc.zenkai.feature.forms.FormIds.SSJ1);
                com.hmc.zenkai.feature.player.PlayerLifeCycle.syncFormToTrackersAndSelf(sp);
            });
            wait = 4;
        });
        for (int i = 0; i < 6; i++) {
            final int k = i;
            PLAN.add(() -> { capture(mc, String.format("short_%02d", k)); wait = 5; });
        }
    }

    private static void forgetTutorial() {
        // La herramienta trabaja sobre un mundo de copia, pero el ClientConfig es el de la
        // instalación de desarrollo: se olvidan tutorial y revelados para volver a verlos.
        com.hmc.zenkai.config.ClientConfig.resetSeenForDev();
    }

    /** Pone raza y progreso en el servidor integrado: árbol limpio, peldaños de la cadena (nivel antiguo), ritual, audiencia, God Ki. */
    private static void setup(Minecraft mc, Race race, int superForms, boolean ritual, boolean audience,
                              boolean godKi, java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> extra) {
        mc.setScreen(null);
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var sp = server.getPlayerList().getPlayers().get(0);
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            att.setRace(race);
            att.setRaceChosen(true);
            att.skills().clear();
            att.skillTree().clear();
            com.hmc.zenkai.feature.skilltree.FormAccess.grantChain(att, superForms - 1, false);   // «superForms» = nivel antiguo (1 = solo la Base)
            if (godKi) att.skills().setLevel("god_ki", 1);
            att.setHasSsj4Ritual(ritual);
            att.setReachedSuperOozaru(ritual);
            att.setGodKiAudience(audience);
            att.setDivine(false); // ZenkaiFPTest guarda al jugador como divino: daría God Ki solo
            if (race == Race.ARCOSIAN) att.skills().setLevel("arcosian_power", 1);
            if (godKi) att.skills().setLevel("ultra_instinct", 9);
            att.setAttribute(com.hmc.zenkai.feature.ZenkaiAttributes.MIND, 3000);
            att.setAttribute(com.hmc.zenkai.feature.ZenkaiAttributes.SPIRIT, 400);
            att.addTP(400000 - att.getTP());
            sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).forceBase();
            att.refreshSkillTree();
            extra.accept(sp);
            PlayerLifeCycle.sync(sp);
            PlayerLifeCycle.syncFormToTrackersAndSelf(sp);
        });
    }

    /** Escena: progreso, abrir, hovers, ruta (clic derecho), zoom, una compra real y captura. */
    private static void scene(Minecraft mc, Race race, int superForms, boolean ritual, boolean audience,
                              boolean godKi, java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> extra,
                              String buy, String tag, String route, String[] hovers) {
        PLAN.add(() -> { setup(mc, race, superForms, ritual, audience, godKi, extra); wait = WAIT; });
        PLAN.add(() -> { mc.setScreen(new SkillTreeScreen()); wait = 6; });
        PLAN.add(() -> capture(mc, tag + "_1_open")); // a mitad de un posible revelado
        PLAN.add(() -> { wait = 40; });
        for (String h : hovers) {
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(ResourceLocation.parse(h));
                    SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
                }
                wait = 30; // el fundido de fondo dura 1 s
            });
            PLAN.add(() -> capture(mc, tag + "_hover_" + ResourceLocation.parse(h).getPath().replace('/', '_')));
        }
        if (route != null) {
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(ResourceLocation.parse(route));
                    if (p != null) {
                        s.mouseClicked(p[0] + 3, p[1] + 3, 1);
                        SkillTreeScreen.devMouse = new int[]{p[0] + 3, p[1] + 3};
                    }
                }
                wait = 20;
            });
            PLAN.add(() -> capture(mc, tag + "_route"));
            PLAN.add(() -> {
                if (mc.screen instanceof SkillTreeScreen s) {
                    int[] p = s.devFocus(ResourceLocation.parse(route));
                    if (p != null) s.mouseClicked(p[0] + 3, p[1] + 3, 1); // quitar la ruta
                }
                wait = 2;
            });
        }
        PLAN.add(() -> { SkillTreeScreen.devMouse = null; wait = 2; });
        PLAN.add(() -> {
            if (mc.screen != null) {
                double cx = mc.getWindow().getGuiScaledWidth() / 2.0, cy = mc.getWindow().getGuiScaledHeight() / 2.0 - 20;
                mc.screen.mouseScrolled(cx, cy, 0, 1);
            }
            wait = WAIT / 2;
        });
        PLAN.add(() -> capture(mc, tag + "_2_zoom"));
        PLAN.add(() -> {
            PacketDistributor.sendToServer(new SkillTreeBuyPacket(ResourceLocation.parse(buy)));
            wait = WAIT;
        });
        PLAN.add(() -> { mc.setScreen(new SkillTreeScreen()); wait = WAIT; });
        PLAN.add(() -> {
            if (mc.screen instanceof SkillTreeScreen s) {
                int[] p = s.devFocus(ResourceLocation.parse(buy));
                SkillTreeScreen.devMouse = p == null ? null : new int[]{p[0] + 3, p[1] + 3};
            }
            wait = 10;
        });
        PLAN.add(() -> capture(mc, tag + "_3_bought"));
        PLAN.add(() -> { SkillTreeScreen.devMouse = null; });
    }

    /** Reabre el árbol de skills si un Escape del plan lo cerró (en vez de cerrar solo el tutorial). */
    private static void reopenSkills(Minecraft mc) {
        if (!(mc.screen instanceof SkillsTreeScreen)) mc.setScreen(new SkillsTreeScreen());
    }

    private static void capture(Minecraft mc, String name) {
        if (mc.player != null) {
            var att = PlayerStatsAttachment.get(mc.player);
            Zenkai.LOGGER.info("[TREESHOTS] {} form={} tp={} nodes={}", name,
                    mc.player.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId(),
                    att.getTP(), att.skillTree().all());
        }
        try (NativeImage shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            shot.writeToFile(new File(out(mc), name + ".png"));
        } catch (Exception ex) {
            Zenkai.LOGGER.warn("SkillTreeShots: no se pudo capturar {}", name, ex);
        }
    }
}
