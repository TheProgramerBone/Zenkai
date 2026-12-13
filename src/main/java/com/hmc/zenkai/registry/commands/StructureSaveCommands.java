package com.hmc.zenkai.registry.commands;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.structure.TemplateKeep;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code /zenkai struct save <nombre> <desde> <hasta> [entities]}: guarda una caja del mundo como plantilla .nbt SIN el
 * tope de 48 por eje del bloque de estructura.
 *
 * <p>Por qué un comando y no un mixin al bloque de estructura: el 48 está repartido por {@code StructureBlockEntity}
 * (lectura del NBT, detección por esquinas) y, sobre todo, el packet {@code ServerboundSetStructureBlockPacket} manda
 * tamaño y offset como BYTE (nunca pasaría de 127). Habría que cambiar el codec de un packet vainilla en los dos lados y
 * el renderer del contorno: 4-5 mixins frágiles para una herramienta de desarrollo. Aquí basta con
 * {@code StructureTemplate.fillFromWorld}, que no tiene tope.
 *
 * <p>Igual que el bloque de estructura: el aire se guarda (pisa al colocar), {@code structure_void} no (marca «no
 * tocar»), y las entidades solo con {@code entities}. Los bloques de estructura en modo Data viajan dentro (anclas de
 * {@code StructureAnchors}).
 *
 * <p>Al sobrescribir una plantilla del mismo tamaño se conservan las anclas que el mundo ya consumió y los huecos que
 * siguen vacíos: ver {@link TemplateKeep}.
 *
 * <p>Dónde escribe:
 * <ul>
 *   <li>En el entorno de desarrollo (run/ junto a src/): en {@code src/main/resources/data/<ns>/structure/} (el archivo
 *   que se comitea) y en {@code build/resources/main/...} (lo que lee el juego abierto tras {@code /reload}).</li>
 *   <li>Fuera de desarrollo: donde lo guarda vainilla, {@code <mundo>/generated/<ns>/structures/}.</li>
 * </ul>
 * En los dos casos la plantilla queda ya en la caché del {@link StructureTemplateManager}: {@code /zenkai struct place}
 * y la generación de chunks nuevos la usan en esta misma sesión, sin reiniciar.
 *
 * <p>Sin espacio de nombres en el nombre ({@code kami}, {@code namek/casa_1}) va a {@code zenkai}.
 */
public final class StructureSaveCommands {
    private StructureSaveCommands() {}

    private static final Logger LOGGER = LoggerFactory.getLogger("Zenkai-Structures");

    /**
     * Tope por eje. No es un límite del formato: evita que una coordenada mal tecleada (un 1000 por un 100) congele el
     * servidor leyendo millones de bloques. 1024 cubre la altura del mundo y la estructura más larga del mod (el palacio
     * del Otro Mundo, 927 con su serpentina; con 512 no se podía volver a guardar). Constante fija a propósito, no config.
     */
    public static final int MAX_AXIS = 1024;

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("save")
                .then(Commands.argument("name", ResourceLocationArgument.id())
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                        .executes(ctx -> save(ctx, false))
                                        .then(Commands.literal("entities").executes(ctx -> save(ctx, true))))));
    }

    private static int save(CommandContext<CommandSourceStack> ctx, boolean entities) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        ResourceLocation id = resolveName(ctx);
        BlockPos from = BlockPosArgument.getBlockPos(ctx, "from");
        BlockPos to = BlockPosArgument.getBlockPos(ctx, "to");
        return saveBox(src, level, id, BoundingBox.fromCorners(from, to), entities);
    }

    /**
     * Guarda la caja {@code box} de {@code level} como la plantilla {@code id} y responde por chat. La comparten
     * {@code save} y {@code /zenkai struct resave} (estructuras fijas, que conocen su propia caja).
     */
    public static int saveBox(CommandSourceStack src, ServerLevel level, ResourceLocation id, BoundingBox box,
                              boolean entities) {
        Vec3i size = new Vec3i(box.getXSpan(), box.getYSpan(), box.getZSpan());
        if (size.getX() > MAX_AXIS || size.getY() > MAX_AXIS || size.getZ() > MAX_AXIS) {
            src.sendFailure(Component.translatable("command.zenkai.struct.save.too_big",
                    size.getX(), size.getY(), size.getZ(), MAX_AXIS));
            return 0;
        }

        StructureTemplateManager mgr = level.getStructureManager();
        // La versión anterior se resume ANTES de rellenar (el gestor devuelve el mismo objeto que se va a pisar).
        TemplateKeep.Previous previous = mgr.get(id)
                .map(old -> TemplateKeep.read(old.save(new CompoundTag()))).orElse(null);
        StructureTemplate tpl = mgr.getOrCreate(id);
        tpl.fillFromWorld(level, new BlockPos(box.minX(), box.minY(), box.minZ()), size, entities, Blocks.STRUCTURE_VOID);
        tpl.setAuthor(src.getTextName());
        CompoundTag tag = tpl.save(new CompoundTag());
        TemplateKeep.Kept kept = previous == null ? new TemplateKeep.Kept(0, 0) : TemplateKeep.apply(previous, tag);
        if (kept.anchors() > 0 || kept.voids() > 0) tpl.load(level.holderLookup(Registries.BLOCK), tag);
        // Los trozos en memoria de la versión anterior ya no valen; se rehacen desde esta al pedirlos.
        com.hmc.zenkai.worldgen.structure.TemplateTiles.invalidate(id);

        List<Path> written = new ArrayList<>();
        try {
            if (!FMLLoader.isProduction() && devProjectDir() != null) {
                Path project = devProjectDir();
                for (Path root : List.of(project.resolve("src/main/resources"), project.resolve("build/resources/main"))) {
                    if (!Files.isDirectory(root)) continue;
                    Path file = root.resolve("data").resolve(id.getNamespace()).resolve("structure")
                            .resolve(id.getPath() + ".nbt");
                    Files.createDirectories(file.getParent());
                    NbtIo.writeCompressed(tag, file);
                    written.add(project.relativize(file));
                }
            } else if (mgr.save(id)) {
                written.add(Path.of("generated", id.getNamespace(), "structures", id.getPath() + ".nbt"));
            }
        } catch (IOException e) {
            LOGGER.error("No se pudo escribir la plantilla {}", id, e);
        }

        if (written.isEmpty()) {
            src.sendFailure(Component.translatable("command.zenkai.struct.save.fail", id.toString()));
            return 0;
        }
        String where = String.join(", ", written.stream().map(p -> p.toString().replace('\\', '/')).toList());
        src.sendSuccess(() -> Component.translatable("command.zenkai.struct.save.ok", id.toString(),
                size.getX(), size.getY(), size.getZ(), where), true);
        if (kept.anchors() > 0 || kept.voids() > 0) {
            src.sendSuccess(() -> Component.translatable("command.zenkai.struct.save.kept",
                    kept.anchors(), kept.voids()), true);
        }
        return 1;
    }

    /** El comando que vuelve a guardar {@code box} como {@code id}, listo para pegar (lo sugiere {@code struct place}). */
    public static String saveCommandFor(ResourceLocation id, BoundingBox box) {
        String name = id.getNamespace().equals(Zenkai.MOD_ID) ? id.getPath() : id.toString();
        return "/zenkai struct save " + name + " " + box.minX() + " " + box.minY() + " " + box.minZ() + " "
                + box.maxX() + " " + box.maxY() + " " + box.maxZ();
    }

    /** Carpeta del proyecto (la madre de run/) si es un entorno de desarrollo con src/; si no, null. */
    private static Path devProjectDir() {
        Path parent = FMLPaths.GAMEDIR.get().toAbsolutePath().normalize().getParent();
        return parent != null && Files.isDirectory(parent.resolve("src/main/resources")) ? parent : null;
    }

    /**
     * {@code ResourceLocationArgument} rellena «minecraft» cuando no se escribe espacio de nombres; aquí lo que se quiere
     * es «zenkai». Se mira el texto tal cual se tecleó para distinguir «kami» de un «minecraft:kami» explícito.
     */
    private static ResourceLocation resolveName(CommandContext<CommandSourceStack> ctx) {
        ResourceLocation parsed = ResourceLocationArgument.getId(ctx, "name");
        String raw = ctx.getNodes().stream()
                .filter(n -> n.getNode().getName().equals("name"))
                .findFirst()
                .map(ParsedCommandNode::getRange)
                .map(r -> r.get(ctx.getInput()))
                .orElse("");
        return raw.contains(":") ? parsed : ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, parsed.getPath());
    }
}
