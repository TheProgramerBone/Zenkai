package com.hmc.zenkai.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterLife;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Lo que los maestros hacen por su cuenta: gestos, paseo corto y visita. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MasterLifeGameTests {
    private MasterLifeGameTests() {}

    /** Con cuerpo de jugador: su clip es de PAL y su paso, el normal. */
    private static final Set<String> PLAYER_BODY = Set.of("goku", "vegeta", "freezer", "piccolo");
    private static final Set<String> SHARED = Set.of("roshi", "babidi", "cell", "popo");

    /** Ticks del clip en los assets, o -1 si no está. */
    private static int ticks(String file, String clip) {
        try (var in = MasterLifeGameTests.class.getResourceAsStream("/assets/zenkai/" + file)) {
            if (in == null) return -1;
            JsonObject anims = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("animations");
            return anims.has(clip) ? Math.round(anims.getAsJsonObject(clip).get("animation_length").getAsFloat() * 20) : -1;
        } catch (java.io.IOException e) {
            return -1;
        }
    }

    /** Las duraciones están en dos sitios: los clips y la tabla. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void lifeClipsMatchTheirTicks(GameTestHelper helper) {
        MasterLife.HABITS.forEach((id, habit) -> {
            boolean player = PLAYER_BODY.contains(id);
            String file = "animations/entity/" + (SHARED.contains(id) ? "maestro" : id) + ".animation.json";
            for (MasterLife.Idle g : habit.idles()) {
                int idle = player ? ticks("player_animations/master_" + g.clip() + ".animation.json", "zenkai.master_" + g.clip()) : ticks(file, "scene." + g.clip());
                helper.assertTrue(idle == g.ticks(), g.clip() + " dura " + idle + " y la tabla dice " + g.ticks());
            }
            if (!player && habit.pace() > 0) helper.assertTrue(ticks(file, "scene.walk_" + id) > 0, id + " pasea sin clip de andar");
        });
        for (String id : new String[]{"bills", "whis"}) {
            String file = "animations/entity/" + id + ".animation.json";
            helper.assertTrue(ticks(file, "scene.arrive_" + id) == MasterLife.ARRIVE_TICKS && ticks(file, "scene.depart_" + id) == MasterLife.DEPART_TICKS, "Visita de " + id);
        }
        helper.succeed();
    }

    private static void floor(GameTestHelper helper, Vec3 at, int r, net.minecraft.world.level.block.Block block) {
        BlockPos c = BlockPos.containing(at).below();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, 0, -r), c.offset(r, 0, r))) helper.getLevel().setBlockAndUpdate(p, block.defaultBlockState());
    }

    private static ZenkaiMasterEntity goku(GameTestHelper helper, Vec3 at) {
        ZenkaiMasterEntity m = ModEntities.GOKU.get().create(helper.getLevel());
        m.setPos(at);
        m.setRestYaw(90f);
        m.aiStep();   // toma nota de su punto
        return m;
    }

    /** Pasea sin salirse del radio ni del suelo y acaba en su punto, mirando a su sitio. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void theyStrollAndComeBack(GameTestHelper helper) {
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 130, 1.5));
        floor(helper, at, 5, Blocks.STONE);
        ZenkaiMasterEntity m = goku(helper, at);
        helper.assertTrue(m.life().debug("walk"), "Con sitio debe salir a pasear");
        double far = 0;
        int back = -1;
        for (int i = 0; i < 1200 && back < 0; i++) {
            m.tickCount++;
            m.aiStep();
            far = Math.max(far, m.position().distanceTo(at));
            if (far > 1 && !m.life().wandering()) back = i;
        }
        for (int i = 0; i < 40; i++) m.aiStep();
        floor(helper, at, 5, Blocks.AIR);
        helper.assertTrue(far >= 1 && far <= MasterLife.RADIUS + 0.01, "Se apartó " + far);
        helper.assertTrue(back > 0 && m.position().distanceTo(at) < 0.01, "No volvió a su punto: " + m.position().distanceTo(at));
        helper.assertTrue(Math.abs(net.minecraft.util.Mth.degreesDifference(m.getYRot(), 90f)) < 1, "Mira a otro lado: " + m.getYRot());
        helper.succeed();
    }

    /** En un pedestal o con agua alrededor no se mueve. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void theyDoNotWalkOffLedges(GameTestHelper helper) {
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 145, 1.5));
        floor(helper, at, 0, Blocks.STONE);
        ZenkaiMasterEntity m = goku(helper, at);
        boolean walked = m.life().debug("walk");
        floor(helper, at, 0, Blocks.AIR);
        helper.assertTrue(!walked, "Se iba a caer");
        helper.succeed();
    }

    /** Movido por lo que sea, vuelve a su sitio al minuto; un teletransporte a propósito le cambia el punto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void draggedMastersGoBack(GameTestHelper helper) {
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 175, 1.5));
        floor(helper, at, 5, Blocks.STONE);
        ZenkaiMasterEntity m = goku(helper, at);
        m.knockback(2, 1, 0);
        m.setDeltaMovement(1, 1, 0);
        m.aiStep();
        boolean still = m.position().distanceTo(at) < 0.01;
        m.setPos(at.add(2, 6, 0));
        for (int i = 0; i < MasterLife.CHECK_TICKS; i++) {
            m.life().interrupt();   // sin paseos ni gestos propios de por medio
            if ((helper.getLevel().getGameTime() + m.getId()) % MasterLife.CHECK_TICKS != 0) m.setId(m.getId() + 1);
            else break;
        }
        m.aiStep();
        boolean back = m.position().distanceTo(at) < 0.01;
        Vec3 there = at.add(3, 0, 0);
        m.teleportTo(there.x, there.y, there.z);
        m.aiStep();
        boolean stays = m.position().distanceTo(there) < 0.01;
        floor(helper, at, 5, Blocks.AIR);
        helper.assertTrue(still, "Un empujón lo movió");
        helper.assertTrue(back, "No volvió: " + m.position());
        helper.assertTrue(stays, "El teletransporte no cambió su punto");
        helper.succeed();
    }

    /** Un gesto no lo ocupa y se corta al atender; guardado a mitad de un paseo recuerda su punto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void talkingCutsTheGesture(GameTestHelper helper) {
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 160, 1.5));
        floor(helper, at, 5, Blocks.STONE);
        ZenkaiMasterEntity m = goku(helper, at);
        helper.assertTrue(m.life().debug("idle") && m.shownClip().equals("idle_goku") && !m.isActing(), "El gesto no lo ocupa");
        m.life().interrupt();
        helper.assertTrue(m.shownClip().isEmpty(), "Al atender lo deja");
        m.life().debug("walk");
        for (int i = 0; i < 40; i++) m.aiStep();
        var tag = new net.minecraft.nbt.CompoundTag();
        m.addAdditionalSaveData(tag);
        floor(helper, at, 5, Blocks.AIR);
        helper.assertTrue(tag.contains("HomeX") && Math.abs(tag.getDouble("HomeX") - at.x) < 1.0E-6, "Recuerda su punto");
        helper.succeed();
    }
}
