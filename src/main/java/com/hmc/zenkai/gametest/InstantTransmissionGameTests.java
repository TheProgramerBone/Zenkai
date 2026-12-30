package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import com.hmc.zenkai.event.tick.InstantTransmissionSystem;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.spacepod.SpacePodDestination;
import com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Transmisión Instantánea y viaje en nave: llegada a Namek, punto de retorno y destino del salto corto. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InstantTransmissionGameTests {
    private InstantTransmissionGameTests() {}

    /** El viaje entero a Namek: el piloto llega montado, la nave se posa y Namek queda como destino de la Transmisión. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 1200)
    public static void podLandsOnNamekAndLeavesAnEntryPoint(GameTestHelper h) {
        var namek = h.getLevel().getServer().getLevel(ModDimensions.NAMEK_LEVEL);
        if (namek == null) {   // GameTestServer solo monta el Overworld: esta corre con «/test run» en un servidor de verdad
            h.succeed();
            return;
        }
        long worst = 0;
        for (int i = 0; i < 24; i++) {
            long t = System.nanoTime();
            BlockPos land = SpacePodEntity.nearestLand(namek, i * 1700 - 20000, i * 2900 - 34000);
            long ms = (System.nanoTime() - t) / 1_000_000;
            if (ms > 100) Zenkai.LOGGER.info("[Nave] tierra desde la muestra {}: {} ms, {}", i, ms, land);
            worst = Math.max(worst, ms);
        }
        Zenkai.LOGGER.info("[Nave] peor búsqueda de tierra: {} ms", worst);
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 2, 1.5));
        sp.moveTo(at);
        SpacePodEntity pod = new SpacePodEntity(ModEntities.SPACE_POD.get(), h.getLevel());
        pod.moveTo(at);
        h.getLevel().addFreshEntity(pod);
        h.assertTrue(sp.startRiding(pod, true), "el piloto no se monta");
        long start = System.nanoTime();
        pod.beginLaunch(sp, SpacePodDestination.NAMEK);
        h.succeedWhen(() -> {
            h.assertTrue(sp.level().dimension() == ModDimensions.NAMEK_LEVEL, "sigue en " + sp.level().dimension().location());
            h.assertTrue(sp.getVehicle() instanceof SpacePodEntity, "en Namek sin nave, y=" + sp.getY());
            SpacePodEntity arrived = (SpacePodEntity) sp.getVehicle();
            h.assertTrue(!arrived.isFlying(), "la nave sigue en vuelo, y=" + arrived.getY());
            BlockPos entry = InstantTransmissionAttachment.get(sp).getLastEntryPos(ModDimensions.NAMEK_LEVEL);
            h.assertTrue(entry != null, "Namek sin punto de entrada: la Transmisión no puede volver");
            h.assertTrue(entry.closerToCenterThan(arrived.position(), 6), "punto de entrada lejos de la nave: " + entry);
            Zenkai.LOGGER.info("[Nave] Namek en {} ms, posada en {}", (System.nanoTime() - start) / 1_000_000, arrived.blockPosition());
            arrived.discard();
            sp.discard();
        });
    }

    /** Mirando una pared desde cada lado, el salto deja delante de ella y no dentro ni al otro lado; y sin daño de caída guardado. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void blinkStopsInFrontOfTheWall(GameTestHelper h) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(sp);
        stats.skills().setLevel(SkillEffects.INSTANT_TRANSMISSION, 1);
        BlockPos base = h.absolutePos(new BlockPos(0, 60, 0));
        for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos wall = base.relative(dir, 4);
            for (int side = -2; side <= 2; side++) {
                for (int y = -1; y <= 4; y++) {
                    h.getLevel().setBlock(wall.relative(dir.getClockWise(), side).above(y), Blocks.STONE.defaultBlockState(), 2);
                }
            }
            var behind = h.getLevel().addFreshEntity(zombieAt(h, wall.relative(dir, 1)));
            stats.addKi(10_000);
            InstantTransmissionAttachment att = InstantTransmissionAttachment.get(sp);
            att.setCooldownTicks(0);
            att.setHolding(true);
            sp.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, dir.toYRot(), 0);
            sp.setYHeadRot(dir.toYRot());
            sp.fallDistance = 50;
            InstantTransmissionSystem.confirmBlink(sp);
            h.assertTrue(sp.blockPosition().equals(wall.relative(dir.getOpposite()).above(sp.getBlockY() - wall.getY()))
                    && Math.abs(sp.getBlockY() - wall.getY()) <= 1, dir + ": cayó en " + sp.blockPosition() + ", pared " + wall
                    + ", ki " + stats.getKiCurrent() + ", zombi " + behind);
            h.assertTrue(sp.fallDistance == 0, "conserva la caída acumulada");
        }
        sp.discard();
        h.succeed();
    }

    private static net.minecraft.world.entity.monster.Zombie zombieAt(GameTestHelper h, BlockPos abs) {
        var z = new net.minecraft.world.entity.monster.Zombie(h.getLevel());
        z.moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
        z.setNoAi(true);
        z.setNoGravity(true);
        return ZenkaiGameTestHelpers.prepare(z);
    }

    /** La nave de Freezer se apunta en los dos planetas, por separado, y se llega de pie en su cabina, cerca de él. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void freezerShipArrivesInTheCabin(GameTestHelper h) {
        var level = h.getLevel();
        var mgr = level.getStructureManager();
        var template = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "freezer_ship");
        var data = com.hmc.zenkai.worldgen.structure.TemplateTiles.get(mgr, template).orElseThrow();
        var att = new InstantTransmissionAttachment();
        var ship = com.hmc.zenkai.feature.teleport.TeleportDestination.FREEZER_SHIP;
        var namekKey = com.hmc.zenkai.feature.teleport.StructureWaypoints.NAMEK_FREEZER_SHIP;
        BlockPos earth = new BlockPos(100, 70, -300), namek = new BlockPos(-905, 64, 17);
        for (var e : java.util.Map.of("freezer_ship", earth, "namek_freezer_ship", namek).entrySet()) {
            var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, e.getKey());
            var structure = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(id);
            var piece = new com.hmc.zenkai.worldgen.structure.TemplateTilePiece(mgr, template, data.tiles().getLast(), e.getValue());
            var start = new net.minecraft.world.level.levelgen.structure.StructureStart(structure, new net.minecraft.world.level.ChunkPos(e.getValue()), 0,
                    new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(java.util.List.of(piece)));
            h.assertTrue(com.hmc.zenkai.feature.teleport.StructureWaypoints.visit(att, id, start), "Visita nueva a " + id);
        }
        h.assertTrue(att.isDiscovered(ship), "La de la Tierra se descubre");
        h.assertTrue(earth.offset(69, 31, 24).equals(att.getWaypoint(ship.id())), "Tierra: " + att.getWaypoint(ship.id()));
        h.assertTrue(namek.offset(69, 31, 24).equals(att.getWaypoint(namekKey)), "Namek: " + att.getWaypoint(namekKey));
        h.succeed();
    }

    /** Sin la skill se apunta la dimensión, y la última visita a una estructura manda sobre la anterior y sobrevive al guardado. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void discoversWithoutSkillAndKeepsLastVisit(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = InstantTransmissionAttachment.get(sp);
        helper.assertTrue(!SkillEffects.instantTransmissionMenuUnlocked(sp), "premisa: sin la skill");
        ZenkaiGameTestHelpers.invokeHandler(() -> com.hmc.zenkai.event.tick.TeleportDiscoverySystem.tick(
                new com.hmc.zenkai.event.tick.TickCtx(sp, PlayerStatsAttachment.get(sp), null, null)));
        helper.assertTrue(att.hasVisitedDimension(sp.level().dimension()), "La dimensión se apunta sin la skill");

        var level = helper.getLevel();
        var mgr = level.getStructureManager();
        var guru = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_guru_house");
        var tiles = com.hmc.zenkai.worldgen.structure.TemplateTiles.get(mgr, guru).orElseThrow().tiles();
        var structure = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(guru);
        var key = com.hmc.zenkai.feature.teleport.StructureWaypoints.GRAND_ELDER;
        for (var corner : java.util.List.of(new net.minecraft.core.BlockPos(100, 70, -300), new net.minecraft.core.BlockPos(-905, 64, 17))) {
            // Solo el último trozo: el punto no puede depender de cuál se mire.
            var piece = new com.hmc.zenkai.worldgen.structure.TemplateTilePiece(mgr, guru, tiles.getLast(), corner);
            var start = new net.minecraft.world.level.levelgen.structure.StructureStart(structure, new net.minecraft.world.level.ChunkPos(corner), 0,
                    new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(java.util.List.of(piece)));
            helper.assertTrue(com.hmc.zenkai.feature.teleport.StructureWaypoints.visit(att, guru, start), "Visita nueva");
            helper.assertTrue(!com.hmc.zenkai.feature.teleport.StructureWaypoints.visit(att, guru, start), "Repetirla no resincroniza");
            helper.assertTrue(corner.offset(16, 63, 27).equals(att.getWaypoint(key)), "Llegada: " + att.getWaypoint(key));
        }
        var copy = new InstantTransmissionAttachment();
        copy.load(att.save());
        helper.assertTrue(copy.hasWaypoint(key) && copy.getWaypoint(key).equals(att.getWaypoint(key)), "Se guarda con la partida");

        // Kame House: se descubre al pisarla, y el menú la resuelve por jugador.
        var kame = com.hmc.zenkai.feature.teleport.TeleportDestination.KAME_HOUSE;
        helper.assertTrue(!att.isDiscovered(kame) && com.hmc.zenkai.feature.teleport.TeleportAnchors.forPlayer(sp, kame) == null, "Sin descubrir");
        // Los puntos de llegada siguen dentro de sus plantillas.
        for (var e : java.util.Map.of("namek_guru_house", new int[]{16, 63, 27}, "kame_house", new int[]{8, 3, 19}).entrySet()) {
            var t = com.hmc.zenkai.worldgen.structure.TemplateTiles.get(mgr,
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, e.getKey())).orElseThrow();
            helper.assertTrue(t.size().getX() > e.getValue()[0] && t.size().getY() > e.getValue()[1] && t.size().getZ() > e.getValue()[2],
                    "Fuera de la plantilla: " + e.getKey());
        }
        helper.succeed();
    }
}
