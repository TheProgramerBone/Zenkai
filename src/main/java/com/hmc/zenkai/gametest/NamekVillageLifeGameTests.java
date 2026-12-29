package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.content.entity.namek.NamekianJob;
import com.hmc.zenkai.content.entity.namek.NamekianTalk;
import com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity;
import com.hmc.zenkai.content.entity.namek.VillageCenter;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Vida de la aldea namek: charla, intercambio entre oficios y rondas de los guerreros sin aldea y de Nail. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekVillageLifeGameTests {
    private NamekVillageLifeGameTests() {}

    private static void floor(GameTestHelper helper, Vec3 at, int r, Block block) {
        BlockPos c = BlockPos.containing(at).below();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, 0, -r), c.offset(r, 0, r))) helper.getLevel().setBlock(p, block.defaultBlockState(), 2);
    }

    /** Un namekiano con oficio y sus ofertas de nivel 1 agotadas. */
    private static NamekianEntity villager(GameTestHelper helper, Vec3 at, NamekianJob job) {
        NamekianEntity e = ModEntities.NAMEKIAN.get().create(helper.getLevel());
        CompoundTag tag = new CompoundTag();
        e.addAdditionalSaveData(tag);
        tag.putString("NamekJob", job.id());
        e.readAdditionalSaveData(tag);
        e.setPos(at);
        e.getOffers().forEach(o -> { while (!o.isOutOfStock()) o.increaseUses(); });
        return e;
    }

    private static int spent(NamekianEntity e) { return (int) e.getOffers().stream().filter(o -> o.getUses() > 0).count(); }

    private static void step(Mob m) {
        m.tickCount++;
        m.aiStep();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyJobHasSomethingToTalkAbout(GameTestHelper helper) {
        for (NamekianJob job : NamekianJob.values()) {
            var tag = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namekian_talk/" + job.id()));
            helper.assertTrue(BuiltInRegistries.ITEM.getTag(tag).map(s -> s.size() >= 3).orElse(false), "Faltan temas de " + job.id());
        }
        helper.succeed();
    }

    /** Se turnan con globos, se dan algo y cada uno repone UNA oferta; la segunda charla seguida ya no intercambia. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tradersSwapAndRestock(GameTestHelper helper) {
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 175, 1.5));
        floor(helper, at, 4, Blocks.STONE);
        NamekianEntity a = villager(helper, at, NamekianJob.FARMER), b = villager(helper, at.add(3, 0, 0), NamekianJob.MINER);
        int before = spent(a), beforeB = spent(b);
        helper.assertTrue(before > 0 && beforeB > 0, "Deben empezar con ofertas gastadas");
        NamekianTalk talk = NamekianTalk.begin(a, b);
        helper.assertTrue(talk.isSwap(), "Oficios distintos deben intercambiar");
        boolean spokeA = false, spokeB = false, gave = false, both = false;
        for (int i = 0; i < 400; i++) {
            step(a);
            step(b);
            boolean ba = !a.getBubble().isEmpty() && !a.isGiving(), bb = !b.getBubble().isEmpty() && !b.isGiving();
            spokeA |= ba;
            spokeB |= bb;
            both |= ba && bb;
            gave |= a.isGiving() && b.isGiving() && !a.getBubble().isEmpty() && !b.getBubble().isEmpty();
        }
        floor(helper, at, 4, Blocks.AIR);
        helper.assertTrue(spokeA && spokeB && !both, "Hablan por turnos: " + spokeA + " " + spokeB + " a la vez " + both);
        helper.assertTrue(gave, "No llegaron a darse el objeto");
        helper.assertTrue(a.getBubble().isEmpty() && b.getBubble().isEmpty() && !a.isGiving(), "Se quedaron con el globo puesto");
        helper.assertTrue(spent(a) == before - 1 && spent(b) == beforeB - 1, "Repusieron " + (before - spent(a)) + " y " + (beforeB - spent(b)));
        helper.assertTrue(!NamekianTalk.begin(a, b).isSwap(), "Un segundo intercambio seguido repondría sin parar");
        helper.succeed();
    }

    /** Si uno muere a media charla, el otro suelta el globo y sigue con lo suyo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void talkEndsWhenOneIsGone(GameTestHelper helper) {
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 190, 1.5));
        floor(helper, at, 4, Blocks.STONE);
        NamekianEntity a = villager(helper, at, NamekianJob.SAGE), b = villager(helper, at.add(2, 0, 0), NamekianJob.SAGE);
        helper.assertTrue(!NamekianTalk.begin(a, b).isSwap(), "El mismo oficio solo charla");
        for (int i = 0; i < 20; i++) { step(a); step(b); }
        boolean talking = !a.getBubble().isEmpty();
        b.discard();
        for (int i = 0; i < 4; i++) step(a);
        floor(helper, at, 4, Blocks.AIR);
        helper.assertTrue(talking, "No empezó a hablar");
        helper.assertTrue(a.getBubble().isEmpty(), "Sigue hablando solo");
        helper.succeed();
    }

    /** Ronda en una plataforma sobre el vacío: se mueve, vuelve a tener el mismo puesto tras guardar y no se cae. */
    private static void patrols(GameTestHelper helper, EntityType<? extends NamekianWarriorEntity> type, int y) {
        Vec3 at = helper.absoluteVec(new Vec3(1.5, y, 1.5));
        floor(helper, at, 7, Blocks.STONE);
        NamekianWarriorEntity m = type.create(helper.getLevel());
        m.setPos(at);
        double far = 0, low = at.y;
        for (int i = 0; i < 1500; i++) {
            step(m);
            far = Math.max(far, m.position().distanceTo(at));
            low = Math.min(low, m.getY());
        }
        CompoundTag tag = new CompoundTag();
        m.addAdditionalSaveData(tag);
        floor(helper, at, 7, Blocks.AIR);
        helper.assertTrue(low > at.y - 0.6, "Se cayó a " + (low - at.y));
        helper.assertTrue(far >= 3, "No patrulla: se apartó " + far);
        helper.assertTrue(tag.contains("PatrolPost") && BlockPos.of(tag.getLong("PatrolPost")).equals(BlockPos.containing(at)), "No recuerda su puesto");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void looseWarriorPatrolsItsPost(GameTestHelper helper) { patrols(helper, ModEntities.NAMEKIAN_WARRIOR.get(), 205); }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void nailPatrolsTheTerrace(GameTestHelper helper) { patrols(helper, ModEntities.NAIL.get(), 220); }

    /** La casa del Gurú lleva los dos marcadores: el Gurú y Nail, que sale sin esperar a su plazo de reaparición. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void guruHouseHasNail(GameTestHelper helper) {
        var house = helper.getLevel().getStructureManager().get(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_guru_house")).orElseThrow();
        var types = house.filterBlocks(BlockPos.ZERO, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(),
                        com.hmc.zenkai.registry.ModBlocks.NPC_MARKER.get()).stream()
                .map(b -> b.nbt() == null ? "" : b.nbt().getString("NpcType")).sorted().toList();
        helper.assertTrue(types.equals(java.util.List.of("zenkai:guru", "zenkai:nail")), "Marcadores: " + types);
        helper.succeed();
    }

    /** La casa del Gurú es zona protegida y el aviso nombra a quien la guarda. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void guruHouseIsProtected(GameTestHelper helper) {
        var structures = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        var id = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_guru_house");
        var house = structures.getHolderOrThrow(net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, id));
        helper.assertTrue(house.is(com.hmc.zenkai.registry.ZenkaiStructureTags.PROTECTED), "Falta en el tag de zonas protegidas");
        // Con un comienzo de estructura en el chunk, como el que deja la generación.
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(BlockPos.ZERO);
        var chunk = level.getChunkAt(at);
        var piece = new net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces.BuriedTreasurePiece(at);
        var start = new net.minecraft.world.level.levelgen.structure.StructureStart(house.value(), chunk.getPos(), 0,
                new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(java.util.List.of(piece)));
        chunk.setStartForStructure(house.value(), start);
        chunk.addReferenceForStructure(house.value(), chunk.getPos().toLong());
        com.hmc.zenkai.worldgen.ProtectedZones.invalidateAll();
        String here = com.hmc.zenkai.worldgen.ProtectedZones.protectorAt(level, at);
        chunk.setAllStarts(java.util.Map.of());
        chunk.setAllReferences(java.util.Map.of());
        com.hmc.zenkai.worldgen.ProtectedZones.invalidateAll();
        helper.assertTrue("protector.zenkai.namek_guru_house".equals(here), "Protector: " + here);
        helper.succeed();
    }

    private static BlockPos place(GameTestHelper helper, BlockPos at, String piece, boolean crater) {
        var level = helper.getLevel();
        var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings();
        if (crater) settings.addProcessor(com.hmc.zenkai.worldgen.structure.BiomeSoilProcessor.INSTANCE);
        level.getStructureManager().getOrCreate(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, piece))
                .placeInWorld(level, at, at, settings, level.random, 2);
        return at;
    }

    /** El centro de la aldea es la esfera del altar; robada, el sitio sigue siendo el centro pero ya no se le reza. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void altarBallIsTheVillageCenter(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos plaza = place(helper, helper.absolutePos(new BlockPos(0, 190, 0)), "village/namek/plaza_ball_4", false);
        BlockPos ball = plaza.offset(7, 3, 7);
        helper.assertTrue(level.getBlockState(ball).is(com.hmc.zenkai.registry.ModBlocks.NAMEK_DRAGON_BALL_4.get()), "La esfera no está en el altar");
        for (BlockPos p : BlockPos.betweenClosed(plaza, plaza.offset(14, 5, 14))) {
            var s = level.getBlockState(p);
            helper.assertTrue(!s.is(Blocks.BELL) && !s.is(Blocks.STONECUTTER) && !s.is(Blocks.GRINDSTONE), "Estorbo en la plaza: " + s);
        }
        helper.assertTrue(ball.equals(VillageCenter.find(level, plaza.offset(2, 1, 7))), "No encuentran el altar");
        helper.assertTrue(VillageCenter.isHallowed(level, ball), "La esfera del altar no se venera");
        level.setBlock(ball, Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(VillageCenter.stands(level, ball) && !VillageCenter.isHallowed(level, ball), "Altar saqueado mal tratado");
        level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(plaza).inflate(20)).forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    /** El cráter de una esfera toma el suelo de donde cae y no se confunde con un altar. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void fallenBallCraterKeepsLocalSoil(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(0, 215, 0));
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-1, -2, -1), base.offset(7, 2, 7))) {
            level.setBlock(p, (p.getY() == base.getY() + 2 ? Blocks.RED_SANDSTONE : Blocks.TERRACOTTA).defaultBlockState(), 2);
        }
        place(helper, base, "namek_dragon_ball_2_star_structure", true);
        BlockPos ball = base.offset(3, 1, 3);
        helper.assertTrue(level.getBlockState(ball).is(com.hmc.zenkai.registry.ModBlocks.NAMEK_DRAGON_BALL_2.get()), "Falta la esfera");
        helper.assertFalse(VillageCenter.stands(level, ball), "Un cráter no es un altar");
        helper.assertTrue(level.getBlockState(base.offset(3, 2, 3)).isAir(), "El hueco no se excavó");
        int soil = 0;
        for (BlockPos p : BlockPos.betweenClosed(base, base.offset(6, 5, 6))) {
            var s = level.getBlockState(p);
            helper.assertTrue(!s.is(com.hmc.zenkai.registry.ModBlocks.NAMEKIAN_GRASS_BLOCK.get()) && !s.is(Blocks.DIRT), "Suelo ajeno al bioma: " + s);
            if (s.is(Blocks.RED_SANDSTONE)) soil++;
        }
        helper.assertTrue(soil >= 20, "El borde no tomó el suelo local: " + soil);
        helper.succeed();
    }
}
