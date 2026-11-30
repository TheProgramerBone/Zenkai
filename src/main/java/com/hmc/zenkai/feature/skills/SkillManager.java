package com.hmc.zenkai.feature.skills;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hmc.zenkai.Zenkai;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.util.*;
import com.hmc.zenkai.feature.datareport.DataLoadReport;
import net.minecraft.network.chat.Component;

/**
 * Carga las habilidades desde datapack (data/&lt;ns&gt;/zenkai_skills/*.json) y las
 * sincroniza al cliente (login y /reload). El id es la RUTA del archivo sin carpeta ni
 * extensión ("focus", "masters/kaio_fist") — si dos namespaces definen el mismo path,
 * gana el último y se avisa por log.
 *
 * JSON: { "tp_cost": 100, "mind_req": 5, "purchasable": true }  (cada uno opcional;
 * purchasable=false -> solo maestros / /zenkai skill give).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class SkillManager {
    private SkillManager() {}

    private static final Logger LOGGER = LoggerFactory.getLogger("Zenkai-Skills");

    /** Fuente en el informe de errores de datos (P8.3). */

    private static final String SRC = "zenkai_skills";
    private static final String FOLDER = "zenkai_skills";

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new Loader());
    }

    /** Login de un jugador (getPlayer() != null) o /reload (null = broadcast). */
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        SkillSyncPacket pkt = new SkillSyncPacket(List.copyOf(SkillDef.all()));
        if (event.getPlayer() != null) {
            PacketDistributor.sendToPlayer(event.getPlayer(), pkt);
        } else {
            PacketDistributor.sendToAllPlayers(pkt);
        }
    }

    private static final class Loader extends SimplePreparableReloadListener<Map<String, SkillDef>> {

        @Override
        protected @NotNull Map<String, SkillDef> prepare(@NotNull ResourceManager rm, @NotNull ProfilerFiller profiler) {
            DataLoadReport.begin(SRC);
            Map<String, SkillDef> out = new LinkedHashMap<>();
            var found = rm.listResources(FOLDER, loc -> loc.getPath().endsWith(".json"));
            for (var entry : found.entrySet()) {
                ResourceLocation file = entry.getKey();
                String id = file.getPath().substring(
                        FOLDER.length() + 1,
                        file.getPath().length() - ".json".length());
                try (BufferedReader reader = entry.getValue().openAsReader()) {
                    JsonObject o = JsonParser.parseReader(reader).getAsJsonObject();

                    List<Integer> mind = new ArrayList<>();
                    if (o.has("mind_req") && o.get("mind_req").isJsonArray()) {
                        for (var el : o.getAsJsonArray("mind_req")) mind.add(el.getAsInt());
                    } else {
                        // Compat con el formato viejo: un solo número = mismo MND en cada nivel.
                        int flat = GsonHelper.getAsInt(o, "mind_req", 0);
                        if (flat > 0) mind.add(flat);
                    }

                    Map<String, List<Double>> values = new LinkedHashMap<>();
                    if (o.has("values") && o.get("values").isJsonObject()) {
                        JsonObject vo = o.getAsJsonObject("values");
                        for (String key : vo.keySet()) {
                            List<Double> curve = new ArrayList<>();
                            for (var el : vo.getAsJsonArray(key)) curve.add(el.getAsDouble());
                            values.put(key, List.copyOf(curve));
                        }
                    }

                    List<String> masters = new ArrayList<>();
                    if (o.has("masters") && o.get("masters").isJsonArray()) {
                        for (var el : o.getAsJsonArray("masters")) masters.add(el.getAsString());
                    } else if (o.has("master")) {
                        // Compat con el formato viejo (un solo maestro como string suelto).
                        masters.add(GsonHelper.getAsString(o, "master"));
                    }

                    SkillDef def = new SkillDef(id,
                            GsonHelper.getAsInt(o, "tp_cost", 0),
                            Math.max(1, GsonHelper.getAsInt(o, "max_level", 1)),
                            List.copyOf(mind),
                            GsonHelper.getAsBoolean(o, "purchasable", true),
                            List.copyOf(masters),
                            Collections.unmodifiableMap(values),
                            GsonHelper.getAsBoolean(o, "race_innate", false));
                    if (out.put(id, def) != null) {
                        DataLoadReport.warn(LOGGER, SRC, file, Component.translatable("datareport.zenkai.duplicate", id, file.toString()));
                    }
                } catch (Exception ex) {
                    DataLoadReport.fail(LOGGER, SRC, file, entry.getValue().sourcePackId(), ex);
                }
            }
            return out;
        }

        @Override
        protected void apply(@NotNull Map<String, SkillDef> defs, @NotNull ResourceManager rm, @NotNull ProfilerFiller profiler) {
            SkillDef.replaceAll(defs);
            LOGGER.info("[Zenkai] Skills cargadas: {} definición(es).", defs.size());
        }
    }
}