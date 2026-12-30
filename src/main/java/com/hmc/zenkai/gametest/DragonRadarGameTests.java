package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity;
import com.hmc.zenkai.content.item.DragonRadarItem;
import com.hmc.zenkai.feature.radar.DragonBallTracker;
import com.hmc.zenkai.feature.radar.RadarPulsePacket;
import com.hmc.zenkai.feature.radar.RadarTier;
import com.hmc.zenkai.feature.radar.RadarUpgradeCost;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.worldgen.LootedDragonBalls;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Radar del Dragón (0.8.0): búsqueda por bloques y registro, batería, niveles en el banco y migración del id del banco. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DragonRadarGameTests {
    private DragonRadarGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    private static boolean sees(GameTestHelper h, BlockPos ball) {
        return DragonBallTracker.scan(h.getLevel(), h.absolutePos(POS), 16, 50, false).balls().stream()
                .anyMatch(b -> b.pos().equals(ball) && b.exact());
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void radarFindsRealBallsAndForgetsThem(GameTestHelper h) {
        BlockPos ball = h.absolutePos(POS);
        h.setBlock(POS, ModBlocks.DRAGON_BALL_4.get());
        LootedDragonBalls registry = LootedDragonBalls.get(h.getLevel());
        registry.markPlaced(ball);
        var seen = DragonBallTracker.scan(h.getLevel(), ball, 16, 50, false).balls().stream().filter(b -> b.pos().equals(ball)).findFirst();
        h.assertTrue(seen.isPresent() && seen.get().stars() == 4, "Ve la esfera colocada y sus cuatro estrellas: " + seen);

        // Desaparece sin evento de rotura (fusión, explosión, comando): el radar no puede seguir apuntando ahí.
        h.setBlock(POS, net.minecraft.world.level.block.Blocks.AIR);
        h.assertFalse(sees(h, ball), "Una esfera que ya no está no sale");
        h.assertFalse(registry.placed().contains(ball.asLong()), "Y se borra del registro de colocadas");
        h.assertFalse(registry.isLootedNear(ball, 4), "Sin marcar la zona como recogida");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void starsComeFromTheId(GameTestHelper h) {
        h.assertTrue(DragonBallTracker.starsOf(ResourceLocation.parse("zenkai:namek_village_ball_7")) == 7, "Aldea 7");
        h.assertTrue(DragonBallTracker.starsOf(ResourceLocation.parse("zenkai:dragon_ball_1")) == 1, "Tierra 1");
        h.assertTrue(DragonBallTracker.starsOf(ResourceLocation.parse("zenkai:dragon_ball_stone")) == 0, "La piedra no tiene");
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        RadarPulsePacket pkt = new RadarPulsePacket(true, List.of(new DragonBallTracker.Ball(new BlockPos(-900, 70, 4000), 7, true, false),
                new DragonBallTracker.Ball(new BlockPos(16, -3, -48), 0, false, true)));
        RadarPulsePacket.STREAM_CODEC.encode(buf, pkt);
        h.assertTrue(RadarPulsePacket.STREAM_CODEC.decode(buf).equals(pkt), "Pulso ida y vuelta");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void batteryChargesButNeverGivesEnergy(GameTestHelper h) {
        ItemStack radar = new ItemStack(ModItems.DRAGON_BALL_RADAR.get());
        h.assertTrue(DragonRadarItem.energy(radar) == RadarTier.capacity(1), "Sale de fábrica cargado");
        RadarTier.setLevel(radar, 2);
        h.assertTrue(DragonRadarItem.energy(radar) == RadarTier.capacity(1), "Subir de nivel no regala energía");
        var cell = radar.getCapability(Capabilities.EnergyStorage.ITEM);
        h.assertTrue(cell != null && cell.canReceive() && !cell.canExtract() && cell.extractEnergy(500, false) == 0, "Solo se carga");
        int got = cell.receiveEnergy(500, false);
        h.assertTrue(got == 500 && DragonRadarItem.energy(radar) == RadarTier.capacity(1) + 500, "Carga 500 FE");
        int[] scales = RadarTier.scales(1);
        h.assertTrue(DragonRadarItem.scale(radar) == RadarTier.range(2) && scales[scales.length - 1] == 512, "Arranca en la escala más amplia");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void benchRaisesRadarLevel(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.UPGRADE_BENCH.get());
        UpgradeBenchBlockEntity be = (UpgradeBenchBlockEntity) h.getBlockEntity(POS);
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        h.assertTrue(RadarUpgradeCost.snapshot().size() == RadarTier.MAX - 1, "El datapack pone precio a los tres niveles");
        for (int lvl = 2; lvl <= RadarTier.MAX; lvl++) {
            for (var m : RadarUpgradeCost.forLevel(lvl).materials()) {
                h.assertTrue(!m.displayItems().isEmpty() && m.displayItems().getFirst() != net.minecraft.world.item.Items.AIR, "Existe " + m.id());
            }
        }
        be.setItem(UpgradeBenchBlockEntity.SLOT_SCOUTER, new ItemStack(ModItems.DRAGON_BALL_RADAR.get()));
        h.assertFalse(be.startJob(sp, 0), "Una mejora del scouter no entra en un radar");
        h.assertFalse(be.startJob(sp, UpgradeBenchBlockEntity.JOB_REPAIR), "Un radar no se repara");
        h.assertTrue(be.startJob(sp, UpgradeBenchBlockEntity.JOB_RADAR), "Arranca la subida de nivel");
        // Cambiarlo por un scouter a mitad cancela.
        be.setItem(UpgradeBenchBlockEntity.SLOT_SCOUTER, new ItemStack(ModItems.SCOUTER.get()));
        UpgradeBenchBlockEntity.serverTick(h.getLevel(), h.absolutePos(POS), be.getBlockState(), be);
        h.assertTrue(be.job() == UpgradeBenchBlockEntity.JOB_NONE, "Otro aparato cancela el trabajo");
        h.assertFalse(be.startJob(sp, UpgradeBenchBlockEntity.JOB_RADAR), "Un scouter no sube de nivel como radar");
        h.succeed();
    }

    /** El único botón de la pantalla, por el mismo camino que el clic: el id viaja al menú y de ahí al banco. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void benchButtonReachesEveryJob(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.UPGRADE_BENCH.get());
        UpgradeBenchBlockEntity be = (UpgradeBenchBlockEntity) h.getBlockEntity(POS);
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        var menu = be.createMenu(1, sp.getInventory(), sp);
        h.assertTrue(menu != null, "Hay menú");
        ItemStack broken = new ItemStack(ModItems.SCOUTER.get());
        broken.set(com.hmc.zenkai.registry.ModDataComponents.SCOUTER_BROKEN.get(), true);
        Object[][] cases = {{new ItemStack(ModItems.DRAGON_BALL_RADAR.get()), UpgradeBenchBlockEntity.JOB_RADAR},
                {new ItemStack(ModItems.SCOUTER.get()), 6}, {broken, UpgradeBenchBlockEntity.JOB_REPAIR}};
        for (Object[] c : cases) {
            be.setItem(UpgradeBenchBlockEntity.SLOT_SCOUTER, (ItemStack) c[0]);
            h.assertTrue(menu.clickMenuButton(sp, (int) c[1]) && be.job() == (int) c[1], "Arranca el trabajo " + c[1]);
            h.assertTrue(menu.clickMenuButton(sp, com.hmc.zenkai.client.gui.menu.UpgradeBenchMenu.BTN_CANCEL)
                    && be.job() == UpgradeBenchBlockEntity.JOB_NONE, "Y se cancela");
        }
        h.succeed();
    }

    /** scouter_bench está publicado desde la 0.2.0: un banco guardado con ese id tiene que volver entero. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void oldScouterBenchIdBecomesUpgradeBench(GameTestHelper h) {
        ResourceLocation old = ResourceLocation.parse("zenkai:scouter_bench");
        h.assertTrue(BuiltInRegistries.ITEM.get(old) == ModBlocks.UPGRADE_BENCH.get().asItem(), "Ítem");
        CompoundTag state = new CompoundTag();
        state.putString("Name", old.toString());
        var registries = h.getLevel().registryAccess();
        h.assertTrue(NbtUtils.readBlockState(registries.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), state)
                .is(ModBlocks.UPGRADE_BENCH.get()), "Bloque guardado en plantilla");
        h.assertTrue(BuiltInRegistries.BLOCK.byNameCodec().parse(net.minecraft.nbt.NbtOps.INSTANCE,
                net.minecraft.nbt.StringTag.valueOf(old.toString())).getOrThrow() == ModBlocks.UPGRADE_BENCH.get(), "Bloque guardado en chunk");

        h.setBlock(POS, ModBlocks.UPGRADE_BENCH.get());
        UpgradeBenchBlockEntity be = (UpgradeBenchBlockEntity) h.getBlockEntity(POS);
        be.setItem(UpgradeBenchBlockEntity.SLOT_SCOUTER, new ItemStack(ModItems.SCOUTER.get()));
        be.energyHandler().generate(1234);
        CompoundTag saved = be.saveWithFullMetadata(registries);
        saved.putString("id", old.toString());
        BlockEntity loaded = BlockEntity.loadStatic(h.absolutePos(POS), be.getBlockState(), saved, registries);
        h.assertTrue(loaded instanceof UpgradeBenchBlockEntity b && b.scouter().is(ModItems.SCOUTER.get())
                && b.energyHandler().get() == 1234, "El banco conserva scouter y energía");
        h.succeed();
    }
}
