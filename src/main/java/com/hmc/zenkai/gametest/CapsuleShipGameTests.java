package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.hmc.zenkai.feature.capsuleship.ShipCargo;
import com.hmc.zenkai.feature.spacepod.SpacePodDestination;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Nave comunitaria: quién puede subir, quién es el capitán, quién puede despegar y que a bordo no se recibe daño. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CapsuleShipGameTests {
    private CapsuleShipGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void crewCaptainAndLaunchRules(GameTestHelper helper) {
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer guest = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        owner.getAbilities().instabuild = false;
        guest.getAbilities().instabuild = false;
        CapsuleShipEntity ship = new CapsuleShipEntity(ModEntities.CAPSULE_SHIP.get(), helper.getLevel());
        // Muy arriba: sin nada encima y sin tocar las pruebas vecinas.
        Vec3 at = helper.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(1, 120, 1)));
        ship.moveTo(at.x, at.y, at.z, 0f, 0f);
        ship.setOwner(owner.getUUID());
        helper.getLevel().addFreshEntity(ship);

        ship.interact(guest, InteractionHand.MAIN_HAND);
        helper.assertTrue(guest.getVehicle() == null, "Un extraño no sube a una nave cerrada");
        ship.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(owner.getVehicle() == ship, "El dueño sube");
        helper.assertTrue(owner.getUUID().equals(ship.captain()), "El dueño a bordo es el capitán");

        ship.setAccess(guest, CapsuleShipEntity.Access.ALL);
        helper.assertTrue(ship.access() == CapsuleShipEntity.Access.PARTY, "Solo el capitán decide quién sube");
        var parties = com.hmc.zenkai.feature.party.PartyManager.get(owner.server);
        var party = parties.createFor(owner.getUUID());
        parties.addMember(party, guest.getUUID());
        helper.assertTrue(ship.mayBoard(guest), "Con «equipo» sube su equipo");
        ship.setAccess(owner, CapsuleShipEntity.Access.NOBODY);
        helper.assertTrue(!ship.mayBoard(guest) && ship.mayBoard(owner), "Con «nadie» no sube ni su equipo; el dueño sí");
        parties.disband(party);
        ship.setAccess(owner, CapsuleShipEntity.Access.ALL);
        ship.interact(guest, InteractionHand.MAIN_HAND);
        helper.assertTrue(guest.getVehicle() == ship, "Abierta, sube cualquiera");
        ship.beginLaunch(guest, SpacePodDestination.NAMEK);
        helper.assertTrue(ship.phase() == CapsuleShipEntity.Phase.IDLE, "Solo el capitán despega");
        ship.interact(guest, InteractionHand.MAIN_HAND);
        helper.assertTrue(ship.isReady(guest.getUUID()), "Clic derecho a bordo marca listo");

        float health = guest.getHealth();
        guest.hurt(guest.damageSources().generic(), 4f);
        helper.assertTrue(guest.getHealth() == health, "A bordo no se recibe daño");

        owner.stopRiding();
        helper.assertTrue(guest.getUUID().equals(ship.captain()), "Sin el dueño manda quien queda");
        ship.beginLaunch(guest, SpacePodDestination.NAMEK);
        helper.assertTrue(ship.phase() == CapsuleShipEntity.Phase.COUNTDOWN, "El capitán arranca la cuenta atrás");

        guest.stopRiding();
        ship.discard();
        helper.succeed();
    }

    /** La regla de carga, la rienda, el cupo aparte y que la carga cruza de dimensión. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void cargoTravelsAndUnloads(GameTestHelper helper) {
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        owner.getAbilities().instabuild = false;
        var level = helper.getLevel();
        CapsuleShipEntity ship = new CapsuleShipEntity(ModEntities.CAPSULE_SHIP.get(), level);
        Vec3 at = helper.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(1, 180, 1)));
        ship.moveTo(at.x, at.y, at.z, 0f, 0f);
        ship.setOwner(owner.getUUID());
        level.addFreshEntity(ship);
        owner.moveTo(at.x + 7, at.y, at.z, 0f, 0f);

        var cow = net.minecraft.world.entity.EntityType.COW.create(level);
        cow.moveTo(at.x + 7, at.y, at.z + 1, 0f, 0f);
        level.addFreshEntity(cow);
        helper.assertTrue(ShipCargo.allows(cow, owner), "Un animal de granja viaja");
        helper.assertTrue(ShipCargo.allows(ModEntities.NAMEK_SAUROPOD.get().create(level), owner), "El saurópodo viaja");
        helper.assertTrue(ShipCargo.allows(ModEntities.NAMEK_FROG.get().create(level), owner), "La rana viaja");
        helper.assertTrue(ShipCargo.allows(ModEntities.NAMEKIAN.get().create(level), owner), "Un namekiano viaja");
        helper.assertTrue(!ShipCargo.allows(ModEntities.TREX.get().create(level), owner), "El T-Rex no");
        helper.assertTrue(!ShipCargo.allows(ModEntities.NAMEK_FISH.get().create(level), owner), "El pez va en cubeta");
        helper.assertTrue(!ShipCargo.allows(ModEntities.NAMEK_MANTA.get().create(level), owner), "La manta salvaje no");
        helper.assertTrue(!ShipCargo.allows(net.minecraft.world.entity.EntityType.ZOMBIE.create(level), owner), "Un monstruo no");
        helper.assertTrue(!ShipCargo.allows(net.minecraft.world.entity.EntityType.HOGLIN.create(level), owner), "Un hoglin no");

        owner.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEAD));
        cow.setLeashedTo(owner, true);
        ship.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(cow.getVehicle() == ship && !cow.isLeashed(), "Con la rienda sube el animal");
        helper.assertTrue(owner.getVehicle() == null && ship.crew().isEmpty(), "La carga no es tripulación");
        ship.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(cow.getVehicle() == null, "Con la rienda y sin nada atado se descarga");
        ship.boardMob(cow);
        owner.setItemInHand(InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        ship.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(owner.getVehicle() == ship, "El jugador sube con carga a bordo");

        ship.unload(owner, cow.getUUID());
        helper.assertTrue(cow.getVehicle() == null, "El capitán baja a un animal concreto");
        ship.boardMob(cow);
        ship.unload(owner, null);
        helper.assertTrue(cow.getVehicle() == null, "El capitán baja a todos");
        helper.assertTrue(!ShipCargo.allows(ModEntities.SHADOW_KINTOUN.get().create(level), owner), "Un vehículo no es carga");

        // El salto real no cabe aquí (no hay Namek en el servidor de pruebas): se prueba el cruce de dimensión de la carga.
        var nether = level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        helper.assertTrue(nether != null, "Hay otra dimensión a la que cruzar");
        CapsuleShipEntity other = new CapsuleShipEntity(ModEntities.CAPSULE_SHIP.get(), nether);
        other.moveTo(0.5, 100, 0.5, 0f, 0f);
        nether.addFreshEntity(other);
        var id = cow.getUUID();
        other.takeCargo(java.util.List.of(cow));
        helper.assertTrue(cow.isRemoved() && other.cargo().size() == 1 && other.cargo().getFirst().getUUID().equals(id),
                "La carga cruza y queda a bordo en el destino");
        other.cargo().forEach(m -> m.discard());
        other.discard();
        owner.stopRiding();
        ship.discard();
        helper.succeed();
    }

    /** La rampa y el casco son sólidos en los ocho giros, y quien llega al umbral entra solo si tiene permiso. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void rampIsSolidAndBoards(GameTestHelper helper) {
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer guest = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        owner.getAbilities().instabuild = false;
        guest.getAbilities().instabuild = false;
        CapsuleShipEntity ship = new CapsuleShipEntity(ModEntities.CAPSULE_SHIP.get(), helper.getLevel());
        Vec3 at = helper.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(1, 150, 1)));
        ship.moveTo(at.x, at.y, at.z, 0f, 0f);
        ship.setOwner(owner.getUUID());
        helper.getLevel().addFreshEntity(ship);

        for (int yaw = 0; yaw < 360; yaw += 45) {
            ship.setYRot(yaw);
            ship.placeParts();
            Vec3 front = Vec3.directionFromRotation(0f, yaw);
            // Subir andando: cada paso apoya más arriba que el anterior sin pasar de lo que sube un jugador (0,6).
            double feet = 0;
            for (double d = 9; d >= 5.5; d -= 0.05) {
                var body = owner.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(at.add(front.scale(d)));
                double top = 0;
                for (var part : ship.getParts()) {
                    if (part.canBeCollidedWith() && part.getBoundingBox().minY < at.y + 0.1
                            && part.getBoundingBox().intersects(body)) top = Math.max(top, part.getBoundingBox().maxY - at.y);
                }
                helper.assertTrue(top - feet <= 0.6, "Escalón de " + (top - feet) + " a " + d + " con giro " + yaw);
                feet = Math.max(feet, top);
            }
            helper.assertTrue(feet > 1.7, "La rampa llega a la puerta con giro " + yaw + ": " + feet);

            Vec3 door = at.add(front.scale(5.4)).add(0, 2.25, 0);
            guest.moveTo(door.x, door.y, door.z);
            ship.tickCount = 1;
            ship.tick();
            ship.tickCount = 2;
            ship.tick();
            helper.assertTrue(guest.getVehicle() == null, "Un extraño no entra por la puerta de una nave cerrada");
            guest.moveTo(at.x, at.y + 30, at.z);
            owner.moveTo(door.x, door.y, door.z);
            ship.tickCount = 2;
            ship.tick();
            helper.assertTrue(owner.getVehicle() == ship, "El dueño entra al llegar al umbral con giro " + yaw);
            owner.stopRiding();
            owner.moveTo(at.x, at.y + 30, at.z);
        }
        ship.discard();
        helper.succeed();
    }

    /** Con un bloque al pie de la rampa se baja a un lado, nunca dentro de él. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void leavesToAFreeSpot(GameTestHelper helper) {
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var level = helper.getLevel();
        CapsuleShipEntity ship = new CapsuleShipEntity(ModEntities.CAPSULE_SHIP.get(), level);
        BlockPos at = helper.absolutePos(new BlockPos(1, 180, 1));
        ship.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        BlockPos.betweenClosed(at.offset(-10, -1, -10), at.offset(10, -1, 10))
                .forEach(p -> level.setBlock(p, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2));
        BlockPos.betweenClosed(at.offset(-1, 0, 8), at.offset(1, 5, 10))
                .forEach(p -> level.setBlock(p, net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState(), 2));

        BlockPos out = BlockPos.containing(ship.getDismountLocationForPassenger(owner));
        boolean free = level.getBlockState(out).isAir() && level.getBlockState(out.above()).isAir();
        BlockPos.betweenClosed(at.offset(-10, -1, -10), at.offset(10, 5, 10))
                .forEach(p -> level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2));
        helper.assertTrue(free && out.getY() == at.getY(), "Baja a un hueco libre sobre el suelo: " + out + " nave " + at);
        ship.discard();
        helper.succeed();
    }

    /** Su cápsula colocada despliega la nave donde enseña el holograma; sin sitio no se gasta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void capsuleDeploysOnlyWhereItFits(GameTestHelper helper) {
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var level = helper.getLevel();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        BlockPos at = helper.absolutePos(new BlockPos(1, 210, 1));
        BlockPos.betweenClosed(at.offset(-16, -1, -16), at.offset(16, -1, 16)).forEach(p -> level.setBlock(p, stone, 2));
        owner.moveTo(at.getX() + 0.5, at.getY() + 30, at.getZ() + 0.5);
        var box = new net.minecraft.world.phys.AABB(at).inflate(20);

        for (int turn = 0; turn < 8; turn++) {
            var state = com.hmc.zenkai.registry.ModBlocks.SHIP_CAPSULE.get().defaultBlockState()
                    .setValue(com.hmc.zenkai.content.block.ShipCapsuleBlock.TURN, turn);
            level.setBlock(at, state, 2);
            BlockPos center = com.hmc.zenkai.content.item.CapsuleShipItem.shipSpot(at, turn * 45f);
            var hit = new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.UP, at, false);
            level.setBlock(center.above(4), stone, 2);
            state.useWithoutItem(level, owner, hit);
            helper.assertTrue(level.getBlockState(at).is(state.getBlock()), "Con un bloque en medio la cápsula se queda, giro " + turn);
            level.setBlock(center.above(4), air, 2);
            state.useWithoutItem(level, owner, hit);
            var ships = level.getEntitiesOfClass(CapsuleShipEntity.class, box);
            helper.assertTrue(level.getBlockState(at).isAir() && ships.size() == 1, "Se despliega una nave, giro " + turn);
            CapsuleShipEntity ship = ships.getFirst();
            helper.assertTrue(ship.blockPosition().equals(center) && ship.getYRot() == turn * 45f, "Donde decía el holograma");
            for (var part : ship.getParts()) {
                helper.assertTrue(!part.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(at).deflate(0.35)),
                        "La rampa no pisa la cápsula, giro " + turn);
            }
            ship.discard();
        }
        BlockPos.betweenClosed(at.offset(-16, -1, -16), at.offset(16, -1, 16)).forEach(p -> level.setBlock(p, air, 2));
        helper.succeed();
    }
}
