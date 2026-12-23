package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity;
import com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity;
import com.hmc.zenkai.content.entity.namek.ZarbonEntity;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Fuerzas de Freezer y Nail (2026-12-23): ficha y kit cargados, bandos, la forma monstruo de Zarbon y el rig común. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriezaForceGameTests {
    private FriezaForceGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void everyoneHasStatsAndKit(GameTestHelper helper) {
        for (EntityType<? extends ZenkaiDefaultMob> type : List.of(ModEntities.ZARBON.get(), ModEntities.DODORIA.get(), ModEntities.CUI.get(), ModEntities.FRIEZA_SOLDIER.get(),
                ModEntities.FRIEZA_SCOUT.get(), ModEntities.GULDO.get(),
                ModEntities.RECOOME.get(), ModEntities.BURTER.get(), ModEntities.JEICE.get(), ModEntities.GINYU.get(), ModEntities.NAIL.get())) {
            ZenkaiDefaultMob mob = helper.spawnWithNoFreeWill(type, new Vec3(2.5, 2.0, 2.5));
            EntityStats st = ZenkaiStats.entityStats(mob);
            helper.assertTrue(st != null && st.getBodyMax() > 0, type + " sin stats");
            helper.assertTrue(mob.statDef() != null && !mob.statDef().kiAttacks().isEmpty(), type + " sin ataques de ki");
            helper.assertTrue(!mob.removeWhenFarAway(1.0E6), type + " desaparece al alejarse");
            boolean scouter = mob.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SCOUTER.get());
            helper.assertTrue(scouter == (type != ModEntities.ZARBON.get() && type != ModEntities.GULDO.get() && type != ModEntities.NAIL.get()),
                    type + (scouter ? " lleva" : " no lleva") + " el scouter de casco");
            mob.discard();
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void sidesAreRight(GameTestHelper helper) {
        ZenkaiDefaultMob ginyu = helper.spawnWithNoFreeWill(ModEntities.GINYU.get(), new Vec3(2.5, 2.0, 2.5));
        ZenkaiDefaultMob zarbon = helper.spawnWithNoFreeWill(ModEntities.ZARBON.get(), new Vec3(4.5, 2.0, 2.5));
        ZenkaiDefaultMob nail = helper.spawnWithNoFreeWill(ModEntities.NAIL.get(), new Vec3(2.5, 2.0, 5.5));
        NamekianWarriorEntity warrior = helper.spawnWithNoFreeWill(ModEntities.NAMEKIAN_WARRIOR.get(), new Vec3(4.5, 2.0, 5.5));
        helper.assertTrue(ginyu.isAlliedTo(zarbon) && zarbon.isAlliedTo(ginyu), "los hombres de Freezer no son aliados");
        helper.assertTrue(nail.isAlliedTo(warrior) && warrior.isAlliedTo(nail), "Nail y el guerrero no son aliados");
        helper.assertFalse(nail.isAlliedTo(ginyu) || ginyu.isAlliedTo(nail), "Nail es aliado de Ginyu");
        List.of(ginyu, zarbon, nail, warrior).forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    /** Con objetivo y poca vida se transforma por su goal de verdad: misma entidad, dato sincronizado y más talla. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void zarbonBecomesMonsterWithoutChangingEntity(GameTestHelper helper) {
        ZarbonEntity zarbon = helper.spawn(ModEntities.ZARBON.get(), new Vec3(2.5, 2.0, 2.5));
        var target = ZenkaiGameTestHelpers.zombie(helper, new Vec3(2.5, 2.0, 7.5));
        target.setInvulnerable(true);
        EntityStats st = ZenkaiStats.entityStats(zarbon);
        float before = zarbon.getBbHeight();
        helper.assertFalse(zarbon.isMonster(), "nace ya transformado");
        zarbon.setTarget(target);
        st.addBody(-(int) (st.getBody() * 0.6));
        helper.succeedWhen(() -> {
            helper.assertTrue(st.getStage() == 1 && zarbon.isMonster(), "no ha llegado a la forma monstruo");
            helper.assertTrue(zarbon.isAlive() && zarbon.getBbHeight() > before, "no creció");
            target.discard();
            zarbon.discard();
        });
    }

    /** Los clips comunes piden estos huesos con estos pivotes de altura; si uno falta, esa parte no se anima. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void modelsShareTheCommonRig(GameTestHelper helper) {
        Map<String, Double> rig = Map.of("body", 12.0, "waist", 12.0, "torso", 24.0, "head", 24.0, "right_arm", 22.0, "left_arm", 22.0,
                "right_leg", 12.0, "left_leg", 12.0);
        for (String id : List.of("zarbon", "zarbon_monster", "dodoria", "cui", "frieza_soldier", "frieza_scout", "guldo", "recoome", "burter", "jeice", "ginyu", "nail")) {
            var in = FriezaForceGameTests.class.getResourceAsStream("/assets/zenkai/geo/entity/" + id + ".geo.json");
            helper.assertTrue(in != null, "falta el modelo de " + id);
            JsonObject geo = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Set<String> found = new HashSet<>();
            for (var b : geo.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
                JsonObject bone = b.getAsJsonObject();
                String name = bone.get("name").getAsString();
                Double y = rig.get(name);
                if (y == null) continue;
                helper.assertTrue(bone.getAsJsonArray("pivot").get(1).getAsDouble() == y, id + ": pivote de " + name);
                found.add(name);
            }
            helper.assertTrue(found.equals(rig.keySet()), id + " no trae el rig completo: " + found);
            List<String> skins = switch (id) {
                case "frieza_soldier" -> FriezaSoldierEntity.SOLDIER_SKINS.stream().map(s -> id + "_" + s).toList();
                case "frieza_scout" -> FriezaSoldierEntity.SCOUT_SKINS.stream().map(s -> id + "_" + s).toList();
                default -> List.of(id);
            };
            for (String tex : skins.stream().flatMap(s -> java.util.stream.Stream.of(s, s + "_blink")).toList()) {
                helper.assertTrue(FriezaForceGameTests.class.getResource("/assets/zenkai/textures/entity/" + tex + ".png") != null, "falta " + tex + ".png");
            }
        }
        helper.succeed();
    }

    /** La piel se reparte al aparecer, sobrevive al guardado, y el explorador sale unas veces con scouter y otras sin él. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void soldiersComeInSeveralSkins(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2));
        for (var type : List.of(ModEntities.FRIEZA_SOLDIER.get(), ModEntities.FRIEZA_SCOUT.get())) {
            Set<String> skins = new HashSet<>();
            int scouters = 0;
            for (int i = 0; i < 200; i++) {
                FriezaSoldierEntity s = type.create(level);
                s.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), net.minecraft.world.entity.MobSpawnType.SPAWN_EGG, null);
                skins.add(s.getSkin());
                if (s.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SCOUTER.get())) scouters++;
                FriezaSoldierEntity copy = type.create(level);
                var tag = new net.minecraft.nbt.CompoundTag();
                s.saveWithoutId(tag);
                copy.load(tag);
                helper.assertTrue(copy.getSkin().equals(s.getSkin()), type + ": la piel cambia al recargar");
                helper.assertTrue(copy.getItemBySlot(EquipmentSlot.HEAD).isEmpty() == s.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                        type + ": el scouter cambia al recargar");
            }
            helper.assertTrue(skins.size() == 5, type + " solo salió con " + skins);
            helper.assertTrue(type == ModEntities.FRIEZA_SOLDIER.get() ? scouters == 200 : scouters > 50 && scouters < 150, type + ": scouters " + scouters);
        }
        helper.succeed();
    }

    /** Teñir la pechera cambia su estilo y su nombre, pero no la devuelve nueva: conserva el desgaste y lo que lleve puesto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void restylingKeepsThePiece(GameTestHelper helper) {
        var item = com.hmc.zenkai.registry.ModItems.dbArmor(com.hmc.zenkai.feature.armor.ArmorSets.FRIEZA_FORCE_ARMOR,
                net.minecraft.world.item.ArmorItem.Type.CHESTPLATE);
        var chest = new net.minecraft.world.item.ItemStack(item);
        chest.setDamageValue(17);
        String[][] cases = {{"white", "navy", "blue_dye"}, {"navy", "black", "black_dye"}, {"black", "ginyu_black", "black_dye", "orange_dye"},
                {"ginyu_black", "ginyu_white", "white_dye", "orange_dye"}, {"ginyu_white", "white", "white_dye"}};
        for (String[] c : cases) {
            var stacks = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
            stacks.add(chest);
            for (int i = 2; i < c.length; i++) stacks.add(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(c[i]))));
            var in = net.minecraft.world.item.crafting.CraftingInput.of(stacks.size(), 1, stacks);
            var recipe = helper.getLevel().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, in, helper.getLevel());
            helper.assertTrue(recipe.isPresent(), "No hay receta para " + c[0] + " -> " + c[1]);
            var out = recipe.get().value().assemble(in, helper.getLevel().registryAccess());
            String style = com.hmc.zenkai.feature.armor.ArmorSets.styleOf(out);
            helper.assertTrue(c[1].equals(style == null ? "white" : style), "Debería quedar " + c[1] + " y queda " + style);
            helper.assertTrue(out.getDamageValue() == 17, "Teñir reparó la pechera");
            helper.assertTrue(out.getDescriptionId().endsWith(style == null ? "_chestplate" : "_chestplate." + style),
                    "El nombre no dice el estilo: " + out.getDescriptionId());
            chest = out;
        }
        helper.succeed();
    }
}
