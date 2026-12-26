package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.mojang.logging.LogUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.objectweb.asm.Type;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Elige qué gametests corren y mide cuánto tarda cada uno, para que la espera no crezca con el mod.
 * <pre>
 * ./gradlew runGameTestServer                      completas (GitHub y cierre de sesión)
 * ./gradlew runGameTestServer -Ppruebas=rapidas    sin las {@link HeavyTest}
 * ./gradlew runGameTestServer -Ppruebas=pesadas    solo las {@link HeavyTest}
 * ./gradlew runGameTestServer -Pzona=majin,clash   rápidas cuyo nombre (clase.prueba) contiene alguno de esos textos
 * </pre>
 * Solo actúa en el servidor de gametests: en el juego normal {@link #ACTIVE} es falso.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class GameTestSelection {
    private GameTestSelection() {}

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ACTIVE = Boolean.getBoolean("neoforge.gameTestServer");
    /** Por encima de esto, una prueba sin marcar se avisa al terminar. */
    private static final long HEAVY_MS = 2000;
    private static final int SLOWEST_SHOWN = 10;

    private static final Map<String, Long> MILLIS = new ConcurrentHashMap<>();
    /** Nombre de la prueba → clases que la declaran: el registro guarda solo el nombre de la prueba, sin la clase. */
    private static Map<String, Set<String>> owners = Map.of();
    private static Set<String> heavy = Set.of();
    private static boolean applied;

    /**
     * El servidor de gametests copia la lista del registro al construirse, después de cargar los datapacks: este evento es el
     * último punto en que aún se puede recortar. Los {@code /reload} de las propias pruebas vuelven a dispararlo.
     */
    @SubscribeEvent
    public static void onLoad(AddReloadListenerEvent event) {
        if (!ACTIVE || applied) return;
        applied = true;
        owners = annotated(GameTest.class);
        heavy = annotated(HeavyTest.class).keySet();

        String zoneText = System.getProperty("zenkai.gametest.zona", "").trim().toLowerCase(Locale.ROOT);
        List<String> zones = Arrays.stream(zoneText.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        String mode = System.getProperty("zenkai.gametest.pruebas", "").trim();
        if (mode.isEmpty()) mode = zones.isEmpty() ? "completas" : "rapidas";
        if (!Set.of("completas", "rapidas", "pesadas").contains(mode)) {
            throw new IllegalArgumentException("-Ppruebas admite completas, rapidas o pesadas, no «" + mode + "»");
        }

        Collection<TestFunction> registry = GameTestRegistry.getAllTestFunctions();
        int total = registry.size();
        List<TestFunction> chosen = new ArrayList<>();
        for (TestFunction test : registry) {
            boolean isHeavy = heavy.contains(test.testName());
            if (mode.equals("rapidas") && isHeavy || mode.equals("pesadas") && !isHeavy) continue;
            if (!zones.isEmpty() && zones.stream().noneMatch(fullName(test.testName())::contains)) continue;
            chosen.add(timed(test));
        }
        // Sin esto, una zona mal escrita terminaría en «All 0 required tests passed», un verde falso.
        if (chosen.isEmpty()) {
            throw new IllegalStateException("Ningún gametest coincide con pruebas=" + mode + " zona=" + zoneText);
        }
        registry.clear();
        registry.addAll(chosen);
        LOGGER.info("[GameTests] {} de {} pruebas ({}{})", chosen.size(), total, mode, zones.isEmpty() ? "" : ", zona " + zoneText);
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        if (!ACTIVE || MILLIS.isEmpty()) return;
        LOGGER.info("[GameTests] Las más lentas (sin contar esperas de ticks):");
        MILLIS.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(SLOWEST_SHOWN)
                .forEach(e -> LOGGER.info("[GameTests]   {} ms  {}{}", e.getValue(), fullName(e.getKey()),
                        heavy.contains(e.getKey()) ? "  (pesada)" : ""));
        MILLIS.forEach((name, ms) -> {
            if (ms > HEAVY_MS && !heavy.contains(name)) {
                LOGGER.warn("[GameTests] {} tarda {} ms: aligerarla o marcarla con @HeavyTest", fullName(name), ms);
            }
        });
    }

    private static TestFunction timed(TestFunction t) {
        Consumer<GameTestHelper> body = helper -> {
            long start = System.nanoTime();
            try {
                t.function().accept(helper);
            } finally {
                MILLIS.merge(t.testName(), (System.nanoTime() - start) / 1_000_000L, Math::max);
            }
        };
        return new TestFunction(t.batchName(), t.testName(), t.structureName(), t.rotation(), t.maxTicks(), t.setupTicks(),
                t.required(), t.manualOnly(), t.maxAttempts(), t.requiredSuccesses(), t.skyAccess(), body);
    }

    private static String fullName(String test) {
        return String.join("/", owners.getOrDefault(test, Set.of("?"))) + "." + test;
    }

    /** Pruebas con esa anotación → sus clases, en minúsculas como las nombra el registro de vanilla. */
    private static Map<String, Set<String>> annotated(Class<?> annotation) {
        Type wanted = Type.getType(annotation);
        return ModList.get().getAllScanData().stream()
                .flatMap(scan -> scan.getAnnotations().stream())
                .filter(a -> wanted.equals(a.annotationType()))
                .collect(Collectors.groupingBy(
                        a -> a.memberName().substring(0, a.memberName().indexOf('(')).toLowerCase(Locale.ROOT),
                        Collectors.mapping(a -> {
                            String owner = a.clazz().getClassName();
                            return owner.substring(owner.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                        }, Collectors.toCollection(TreeSet::new))));
    }
}
