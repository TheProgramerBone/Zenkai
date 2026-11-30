package com.hmc.zenkai.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.datareport.DataLoadReport;
import com.hmc.zenkai.feature.datareport.DataReportEvents;
import com.hmc.zenkai.feature.technique.KiTechnique;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.feature.technique.TechniqueShareCode;
import com.hmc.zenkai.util.CompactCode;
import com.hmc.zenkai.worldgen.DimensionStructureData;
import com.hmc.zenkai.worldgen.FixedStructureRepair;
import com.hmc.zenkai.worldgen.StaticStructurePlacer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Fase 8 (2026-11-30): informe de errores de datos (P8.3), código de técnica {@code ZK1:} (P8.4) y reposición de
 * estructuras fijas en chunks regenerados (P8.5).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DataSupportGameTests {
    private DataSupportGameTests() {}

    private static final Logger LOG = LoggerFactory.getLogger("Zenkai-GameTest");
    private static final String SRC = "gametest_datareport";
    private static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai_forms/roto.json");

    // ── P8.3 ─────────────────────────────────────────────────────────────────

    /** Un JSON con la sintaxis rota sale con archivo, línea y columna; uno que pasa el Gson pero no el esquema, sin línea. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dataReportKeepsFileAndLine(GameTestHelper helper) {
        DataLoadReport.begin(SRC);
        try {
            JsonParser.parseString("{\n  \"a\": 1,\n  \"b\" 2\n}");
            helper.fail("premisa: el JSON roto debería fallar");
        } catch (Exception ex) {
            DataLoadReport.fail(LOG, SRC, FILE, "file/prueba", ex);
        }
        try {
            JsonObject o = JsonParser.parseString("{\"tp_cost\": \"mucho\"}").getAsJsonObject();
            GsonHelper.getAsInt(o, "tp_cost");
            helper.fail("premisa: el tipo equivocado debería fallar");
        } catch (Exception ex) {
            DataLoadReport.fail(LOG, SRC, FILE, ex);
        }
        List<DataLoadReport.Entry> mine = new ArrayList<>();
        for (var e : DataLoadReport.entries()) if (e.source().equals(SRC)) mine.add(e);
        helper.assertTrue(mine.size() == 2, "dos entradas: " + mine);
        var syntax = mine.stream().filter(e -> e.line() > 0).findFirst().orElse(null);
        helper.assertTrue(syntax != null && syntax.line() == 3 && syntax.column() > 0, "sintaxis con línea 3: " + mine);
        helper.assertTrue(syntax.file().equals(FILE.toString()) && "file/prueba".equals(syntax.pack()), "archivo y pack");
        helper.assertTrue(!syntax.message().getString().contains("Troubleshooting"), "sin el enlace de ayuda de Gson");
        helper.assertTrue(mine.stream().anyMatch(e -> e.line() == 0), "el error de esquema no inventa línea");

        DataLoadReport.begin(SRC);
        helper.assertTrue(DataLoadReport.entries().stream().noneMatch(e -> e.source().equals(SRC)), "begin vacía solo su fuente");
        helper.succeed();
    }

    /** Solo los ops reciben el aviso; un /reload sin cambios no lo repite; con cambios, sí; al arreglarlo, «arreglados». */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dataReportNotifiesOpsOnlyOnChange(GameTestHelper helper) {
        ServerPlayer op = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer guest = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var players = helper.getLevel().getServer().getPlayerList();
        // GameTestServer da nivel 0 a un op normal: se mete la entrada con nivel 2 a mano (el que pide el aviso).
        players.getOps().add(new net.minecraft.server.players.ServerOpListEntry(op.getGameProfile(), 2, false));
        try {
            DataLoadReport.begin(SRC);
            DataReportEvents.resetForTests();
            List<ServerPlayer> both = List.of(op, guest);
            helper.assertTrue(DataReportEvents.recipientsAfterReload(both).isEmpty(), "sin cambios no avisa");

            DataLoadReport.error(LOG, SRC, FILE, Component.literal("roto"));
            List<ServerPlayer> got = DataReportEvents.recipientsAfterReload(both);
            helper.assertTrue(got.size() == 1 && got.get(0) == op, "con cambios avisa SOLO al op: " + got.size());
            helper.assertTrue(DataReportEvents.recipientsAfterReload(both).isEmpty(), "el mismo informe otra vez: nada");

            DataLoadReport.begin(SRC);
            DataLoadReport.error(LOG, SRC, FILE, Component.literal("roto"));
            helper.assertTrue(DataReportEvents.recipientsAfterReload(both).isEmpty(),
                    "recargar y volver a encontrar el mismo error no es un cambio");

            DataLoadReport.begin(SRC);
            // Arreglado: la huella cambia y se avisa al op (línea verde si ya no queda nada, o el resumen de lo que quede).
            helper.assertTrue(DataReportEvents.recipientsAfterReload(both).size() == 1, "al arreglarlo se avisa");
            helper.assertTrue(DataReportEvents.recipientsAfterReload(both).isEmpty(), "y no se repite");
            helper.assertTrue(!DataReportEvents.isRecipient(guest), "un jugador sin permiso no es destinatario");
        } finally {
            players.getOps().remove(op.getGameProfile());
            DataLoadReport.begin(SRC);
        }
        helper.succeed();
    }

    // ── P8.4 ─────────────────────────────────────────────────────────────────

    /** Ida y vuelta, y los rechazos: otra versión, no es un código, enorme, dañado. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void techniqueCodeRoundTripAndRejects(GameTestHelper helper) throws Exception {
        KiTechnique t = new KiTechnique("Kame", KiTechniqueType.BLAST, 0x33AAFF, 3, TechniqueEffect.NONE, null, null, 1);
        t.setRgb2(0xFFFFFF);
        String code = TechniqueShareCode.encode(t);
        helper.assertTrue(code.startsWith("ZK1:") && code.length() < 400, "código corto con prefijo: " + code.length());
        KiTechnique back = TechniqueShareCode.decode(" " + code.substring(0, 10) + "\n" + code.substring(10) + " ");
        helper.assertTrue(back.name().equals("Kame") && back.type() == KiTechniqueType.BLAST && back.rgb() == 0x33AAFF
                && back.size() == 3 && back.rgb2() == 0xFFFFFF, "vuelve igual (aunque venga partido)");

        expect(helper, "ZK2:abc", "other_version");
        expect(helper, "hola", "not_a_code");
        expect(helper, "", "empty");
        expect(helper, "ZK1:" + "z".repeat(TechniqueShareCode.MAX_CODE_LENGTH), "too_long");
        expect(helper, "ZK1:" + code.substring(4, code.length() / 2), "corrupt");
        expect(helper, "ZK1:abc$%", "corrupt");
        helper.succeed();
    }

    /** Un código fabricado con valores imposibles sale saneado como en el editor (nombre, tamaño, efecto, set). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void techniqueCodeSanitizesForgedValues(GameTestHelper helper) throws Exception {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", "\u0007" + "x".repeat(200));
        tag.putString("type", KiTechniqueType.BLAST.name());
        tag.putInt("rgb", 0x7FFFFFFF);
        tag.putInt("size", 99);
        tag.putInt("effect", 999);
        tag.putInt("animSet", 999);
        tag.putString("chargeSound", "minecraft:entity.ender_dragon.death");
        KiTechnique t = TechniqueShareCode.decode(forge(tag, (byte) 1));
        helper.assertTrue(t.name().length() <= KiTechnique.MAX_NAME_LENGTH && !t.name().contains("\u0007"), "nombre saneado");
        helper.assertTrue(t.size() == KiTechnique.MAX_SIZE, "tamaño al tope: " + t.size());
        helper.assertTrue(t.effect() == TechniqueEffect.NONE, "efecto desconocido -> NONE");
        helper.assertTrue(t.rgb() <= 0xFFFFFF, "color en 24 bits");
        helper.assertTrue(t.chargeSound() == null, "un sonido que no es de técnica no entra");

        expect(helper, forge(tag, (byte) 2), "corrupt");
        CompoundTag bad = tag.copy();
        bad.putString("type", "NO_EXISTE");
        expect(helper, forge(bad, (byte) 1), "unknown_type");
        for (KiTechniqueType k : KiTechniqueType.values()) {
            if (!k.master().isEmpty() && k.enabled()) {
                CompoundTag sig = tag.copy();
                sig.putString("type", k.name());
                expect(helper, forge(sig, (byte) 1), "signature");
                break;
            }
        }
        helper.succeed();
    }

    private static String forge(CompoundTag tag, byte format) throws Exception {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(raw)) {
            NbtIo.write(tag, dos);
        }
        byte[] packed = CompactCode.deflate(raw.toByteArray());
        byte[] payload = new byte[packed.length + 1];
        payload[0] = format;
        System.arraycopy(packed, 0, payload, 1, packed.length);
        return TechniqueShareCode.PREFIX + CompactCode.toBase(payload, CompactCode.BASE62);
    }

    private static void expect(GameTestHelper helper, String code, String reason) {
        try {
            TechniqueShareCode.decode(code);
            helper.fail("debía rechazarse como " + reason + ": " + code.substring(0, Math.min(30, code.length())));
        } catch (TechniqueShareCode.InvalidCode e) {
            helper.assertTrue(e.reason().equals(reason), "esperaba " + reason + " y salió " + e.reason());
        }
    }

    // ── P8.5 ─────────────────────────────────────────────────────────────────

    /** Con caja, la plantilla solo escribe dentro: fuera queda como estaba. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void clippedPlacementStaysInsideTheBox(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var seg = List.of(StaticStructurePlacer.Segment.of("fallen_log_1", 0, 0, 0));
        BlockPos ref = helper.absolutePos(new BlockPos(0, 40, 0));
        BlockPos clipped = ref.offset(24, 0, 0);
        BoundingBox full = new BoundingBox(ref.getX(), ref.getY(), ref.getZ(), ref.getX() + 15, ref.getY() + 15, ref.getZ() + 15);
        try {
            helper.assertTrue(StaticStructurePlacer.place(level, ref, seg), "premisa: la plantilla existe");
            int fullCount = countSolid(level, full, BlockPos.ZERO);
            helper.assertTrue(fullCount > 1, "premisa: la plantilla pone más de un bloque");
            // Recorte: solo la primera columna en X.
            BoundingBox clip = new BoundingBox(clipped.getX(), clipped.getY(), clipped.getZ(),
                    clipped.getX(), clipped.getY() + 15, clipped.getZ() + 15);
            StaticStructurePlacer.place(level, clipped, seg, false, clip);
            BoundingBox outside = new BoundingBox(clipped.getX() + 1, clipped.getY(), clipped.getZ(),
                    clipped.getX() + 15, clipped.getY() + 15, clipped.getZ() + 15);
            helper.assertTrue(countSolid(level, outside, BlockPos.ZERO) == 0, "nada fuera de la caja");
            int inRef = countSolid(level, new BoundingBox(ref.getX(), ref.getY(), ref.getZ(), ref.getX(), ref.getY() + 15, ref.getZ() + 15), BlockPos.ZERO);
            int inClip = countSolid(level, clip, BlockPos.ZERO);
            helper.assertTrue(inClip == inRef, "dentro, lo mismo que la plantilla entera en esa columna: " + inClip + " vs " + inRef);
        } finally {
            clear(level, full);
            clear(level, new BoundingBox(clipped.getX(), clipped.getY(), clipped.getZ(), clipped.getX() + 15, clipped.getY() + 15, clipped.getZ() + 15));
        }
        helper.succeed();
    }

    /** Un chunk regenerado de una estructura MARCADA se repone una vez; sin marca, nunca. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void regeneratedChunkIsRepairedOnlyWhenMarked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        String key = "gametest_fixed_structure";
        BlockPos base = helper.absolutePos(new BlockPos(0, 60, 0));
        ChunkPos cp = new ChunkPos(base);
        var seg = List.of(StaticStructurePlacer.Segment.of("fallen_log_1", 0, 0, 0));
        BoundingBox area = new BoundingBox(base.getX() - 16, base.getY(), base.getZ() - 16, base.getX() + 31, base.getY() + 15, base.getZ() + 31);
        FixedStructureRepair.clearForTests(level);
        try {
            FixedStructureRepair.registerForTests(level, key, base, seg);
            helper.assertTrue(FixedStructureRepair.repairChunk(level, cp) == 0, "sin marca no se toca");
            FixedStructureRepair.clearForTests(level);
            FixedStructureRepair.registerForTests(level, key, base, seg);
            DimensionStructureData.get(level).markPlaced(key);
            helper.assertTrue(FixedStructureRepair.repairChunk(level, cp) == 1, "marcada: se repone");
            helper.assertTrue(FixedStructureRepair.repairChunk(level, cp) == 0, "una sola vez por chunk y sesión");
            BoundingBox chunk = new BoundingBox(cp.getMinBlockX(), base.getY(), cp.getMinBlockZ(), cp.getMaxBlockX(), base.getY() + 15, cp.getMaxBlockZ());
            int total = countSolid(level, area, BlockPos.ZERO);
            int inside = countSolid(level, chunk, BlockPos.ZERO);
            helper.assertTrue(total == inside && inside > 0, "solo dentro del chunk: " + inside + " de " + total);
        } finally {
            DimensionStructureData.get(level).unmarkPlaced(key);
            FixedStructureRepair.clearForTests(level);
            clear(level, area);
        }
        helper.succeed();
    }

    private static int countSolid(ServerLevel level, BoundingBox box, BlockPos unused) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (!level.getBlockState(p).isAir()) n++;
        }
        return n;
    }

    private static void clear(ServerLevel level, BoundingBox box) {
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        }
    }
}
