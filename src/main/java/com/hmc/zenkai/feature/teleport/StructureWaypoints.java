package com.hmc.zenkai.feature.teleport;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.structure.TemplateTilePiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Estructuras que se generan repartidas por el mundo y a las que se puede volver: de cada una se guarda, por jugador, la
 * última que visitó. El punto de llegada es una posición DENTRO de la plantilla, así que vale para cualquier copia.
 * Se apunta tenga o no la skill: quien la consiga después ya encuentra sus lugares en el menú.
 */
public final class StructureWaypoints {
    private StructureWaypoints() {}

    public static final String GRAND_ELDER = "grand_elder";
    /** Distinta de la de la Tierra ({@link TeleportDestination#FREEZER_SHIP}): cada planeta recuerda la suya. */
    public static final String NAMEK_FREEZER_SHIP = "namek_freezer_ship";

    /** En el puente, a la espalda de Freezer (su marcador está en 69 31 18, ver tools/gen_freezer_ship_markers.py). */
    private static final BlockPos FREEZER_CABIN = new BlockPos(69, 31, 24);

    private static final ResourceKey<Level> NAMEK = ResourceKey.create(Registries.DIMENSION, id("namek"));

    /** Margen alrededor de la caja; en horizontal lo limitan además los chunks que toca la estructura. */
    private static final int MARGIN = 32;

    /**
     * @param local punto de llegada, medido desde la esquina mínima de la plantilla
     * @param dest  destino del menú que se descubre a la vez; null si lo muestra un sub-destino por su {@code key}
     */
    private record Spot(ResourceKey<Level> dimension, ResourceLocation structure, String key, BlockPos local,
                        @Nullable TeleportDestination dest) {
        static Spot of(String structure, BlockPos local, TeleportDestination dest) {
            return new Spot(dest.realm().dimension(), id(structure), dest.id(), local, dest);
        }
    }

    private static final List<Spot> SPOTS = List.of(
            // Los dos marcadores de datos de kami.nbt (kami_lookout y korins_tower).
            Spot.of("kami_palace", new BlockPos(53, 206, 37), TeleportDestination.KAMI_PALACE),
            Spot.of("kami_palace", new BlockPos(47, 44, 46), TeleportDestination.KORIN_TOWER),
            // En el césped, delante del porche.
            Spot.of("kame_house", new BlockPos(8, 3, 19), TeleportDestination.KAME_HOUSE),
            // En la terraza de la aguja, delante de la puerta.
            new Spot(NAMEK, id("namek_guru_house"), GRAND_ELDER, new BlockPos(16, 63, 27), null),
            Spot.of("freezer_ship", FREEZER_CABIN, TeleportDestination.FREEZER_SHIP),
            new Spot(NAMEK, id("namek_freezer_ship"), NAMEK_FREEZER_SHIP, FREEZER_CABIN, null));

    /** Apunta las estructuras en las que está el jugador; true si algo cambió. */
    public static boolean track(ServerPlayer sp, InstantTransmissionAttachment att) {
        ServerLevel level = sp.serverLevel();
        BlockPos at = sp.blockPosition();
        boolean changed = false;
        for (Spot spot : SPOTS) {
            if (!spot.dimension().equals(level.dimension())) continue;
            var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(spot.structure());
            if (structure == null) continue;   // otro datapack la quitó
            for (StructureStart start : level.structureManager().startsForStructure(SectionPos.of(at), structure)) {
                if (start.getBoundingBox().inflatedBy(MARGIN).isInside(at)) changed |= visit(att, spot, start);
            }
        }
        return changed;
    }

    /** Apunta una estructura concreta por su id: lo mismo que hace {@link #track} al pisarla. */
    public static boolean visit(InstantTransmissionAttachment att, ResourceLocation structure, StructureStart start) {
        boolean changed = false;
        for (Spot spot : SPOTS) if (spot.structure().equals(structure)) changed |= visit(att, spot, start);
        return changed;
    }

    private static boolean visit(InstantTransmissionAttachment att, Spot spot, StructureStart start) {
        for (var piece : start.getPieces()) {
            if (!(piece instanceof TemplateTilePiece tile)) continue;
            boolean changed = att.setWaypoint(spot.key(), tile.structureOrigin().offset(spot.local()));
            return spot.dest() != null && att.markDiscovered(spot.dest()) || changed;
        }
        return false;   // torre de un mundo viejo, hecha de otras piezas: la resuelve TeleportAnchors
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }
}
