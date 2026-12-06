package com.hmc.zenkai.compat.ponder.scenes;

import com.hmc.zenkai.registry.ModBlocks;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/**
 * Escenas Ponder de las máquinas de taller de la 0.7.0: fabricadora, estación de imbuido, infusora de Ki y triturador.
 * Las cuatro comparten el esquema de tools/gen_ponder_schematics.py (gen_workshop_machine): generador, cable, máquina,
 * tubería y tanque de fluidos en línea a lo largo de x (z = 2), así que cada una cuenta primero qué hace y después qué le
 * entra (energía por el oeste, fluido de Ki por el este).
 *
 * El id de scene.title(...) es el mismo que el del registro y decide TODAS las claves de lang
 * (zenkai.ponder.<id>.header/text_N, en orden de llamada .text); ver la skill add-ponder-scene.
 */
public final class WorkshopPonderScenes {
    private WorkshopPonderScenes() {}

    private static final BlockPos MACHINE = new BlockPos(2, 1, 2);

    public static void register(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        helper.addStoryBoard(ModBlocks.ARMOR_FABRICATOR.getId(), "armor_fabricator", WorkshopPonderScenes::fabricator);
        helper.addStoryBoard(ModBlocks.IMBUING_STATION.getId(), "imbuing_station", WorkshopPonderScenes::imbuingStation);
        helper.addStoryBoard(ModBlocks.KI_INFUSER.getId(), "ki_infuser", WorkshopPonderScenes::kiInfuser);
        helper.addStoryBoard(ModBlocks.CRUSHER.getId(), "crusher", WorkshopPonderScenes::crusher);
    }

    /** Suelo y máquina a la vista; el resto (energía y fluido) entra después con {@link #power} y {@link #fluid}. */
    private static void start(SceneBuilder scene, SceneBuildingUtil util, String id, String title) {
        scene.title(id, title);
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.world().showSection(util.select().position(MACHINE), Direction.DOWN);
        scene.idle(15);
    }

    private static void say(SceneBuilder scene, SceneBuildingUtil util, Direction face, String text) {
        scene.overlay().showText(90).placeNearTarget().pointAt(util.vector().blockSurface(MACHINE, face)).text(text);
        scene.idle(100);
    }

    /** Generador y cable por el oeste: la máquina gasta FE. */
    private static void power(SceneBuilder scene, SceneBuildingUtil util, String text) {
        var feed = util.select().position(0, 1, 2).add(util.select().position(1, 1, 2));
        scene.world().showSection(feed, Direction.EAST);
        scene.idle(15);
        scene.overlay().showOutlineWithText(feed, 90).colored(PonderPalette.GREEN).text(text);
        scene.idle(100);
    }

    /** Tubería y tanque por el este: el fluido de Ki. */
    private static void fluid(SceneBuilder scene, SceneBuildingUtil util, String text) {
        var feed = util.select().position(3, 1, 2).add(util.select().position(4, 1, 2));
        scene.world().showSection(feed, Direction.WEST);
        scene.idle(15);
        scene.overlay().showOutlineWithText(feed, 90).colored(PonderPalette.BLUE).text(text);
        scene.idle(100);
    }

    private static void fabricator(SceneBuilder scene, SceneBuildingUtil util) {
        start(scene, util, "armor_fabricator", "Fabricadora");
        say(scene, util, Direction.SOUTH, "Pon un patrón (no se gasta), elige la pieza con los botones y llena las nueve ranuras con material de Katchin");
        power(scene, util, "Gasta FE repartida durante la fabricación: aliméntala con cables");
        fluid(scene, util, "Con fluido de Ki tolerado en el tanque trabaja el doble de rápido");
        say(scene, util, Direction.EAST, "El botón Pausar te deja llenar las ranuras sin gastar material ni energía");
        say(scene, util, Direction.NORTH, "También duplica plantillas de atributos: menos material, pero más FE");
        scene.markAsFinished();
    }

    private static void imbuingStation(SceneBuilder scene, SceneBuildingUtil util) {
        start(scene, util, "imbuing_station", "Estación de imbuido");
        say(scene, util, Direction.SOUTH, "Mete una armadura (de Zenkai, vanilla o de otro mod) y una sangre: sube en la pieza el atributo de esa sangre");
        say(scene, util, Direction.EAST, "La pestaña Atributos también usa plantillas; la pestaña Infundir le da un nivel de Ki a cualquier armadura");
        power(scene, util, "Gasta FE, y la carga dura unos instantes: si falta algo, se cancela sin gastar nada");
        fluid(scene, util, "Pide fluido de Ki del tipo de la armadura; uno superior también vale y gasta menos");
        scene.markAsFinished();
    }

    private static void kiInfuser(SceneBuilder scene, SceneBuildingUtil util) {
        start(scene, util, "ki_infuser", "Infusora de Ki");
        say(scene, util, Direction.SOUTH, "Mete un lingote de Katchin: la infusora lo envuelve en el Ki del fluido y sale infundido");
        fluid(scene, util, "Gasta 250 mB de fluido de Ki por lingote y lo sube directo al nivel de ese fluido");
        power(scene, util, "Además gasta 10 000 FE y tarda unos 5 segundos por lingote");
        scene.overlay().showText(90).placeNearTarget().pointAt(util.vector().blockSurface(MACHINE, Direction.EAST))
                .colored(PonderPalette.RED)
                .text("Sin la mejora de tolerancia de ese tipo no trabaja, y rechaza un lingote que ya tiene ese nivel o más");
        scene.idle(100);
        say(scene, util, Direction.NORTH, "Con el lingote infundido se fabrican el hilo, la tela y la armadura: heredan su nivel");
        scene.markAsFinished();
    }

    private static void crusher(SceneBuilder scene, SceneBuildingUtil util) {
        start(scene, util, "crusher", "Triturador");
        say(scene, util, Direction.SOUTH, "Tritura menas, crudos y lingotes hasta polvo; la mena de Katchin da dos polvos y a veces adoquín");
        say(scene, util, Direction.EAST, "También recicla armaduras: devuelve en media un 40 % de su material y conserva el nivel infundido");
        power(scene, util, "Gasta FE; si cambias el ingrediente por otra receta, el avance vuelve a empezar");
        fluid(scene, util, "El fluido de Ki tolerado lo acelera ×2 (es opcional)");
        say(scene, util, Direction.NORTH, "Tolvas y tuberías: entra por un lado y salen hasta cuatro resultados; no trabaja si no caben todos");
        scene.markAsFinished();
    }
}
