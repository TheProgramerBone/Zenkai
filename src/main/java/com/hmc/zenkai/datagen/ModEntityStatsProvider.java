package com.hmc.zenkai.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.hmc.zenkai.Zenkai;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Genera data/zenkai/zenkai_entities/*.json — las fichas de stats de entidades.
 * POR QUÉ EN CÓDIGO Y NO A MANO: son 45 fichas que comparten el 90% de su forma. Sueltas, cada
 * campo nuevo (como `alignment`) obliga a abrir 45 archivos y basta un olvido para que una
 * entidad se comporte distinto sin que nadie sepa por qué. Aquí los PL están en conjunto en la misma
 * pantalla, que es lo que hace falta para calibrarlos unos contra otros.
 * IDEMPOTENTE: los dos directorios de recursos (src/main y src/generated) se montan juntos, así
 * que una copia vieja en src/main/resources/data/zenkai/zenkai_entities/ duplicaría cada ficha.
 * run() la borra sola antes de generar; ya no hay precondición manual.
 * ALINEAMIENTO (-100..+100): es la maldad SENTIDA, no la hostilidad mecánica. Un enderman es
 * peligroso pero no malvado; un piglin zombificado es una víctima. Alimenta el color de la
 * llama y de la silueta del sentir el ki.
 */
public class ModEntityStatsProvider implements DataProvider {

    private final PackOutput.PathProvider path;
    private final java.nio.file.Path outputRoot;

    public ModEntityStatsProvider(PackOutput output) {
        this.outputRoot = output.getOutputFolder();
        this.path = output.createPathProvider(PackOutput.Target.DATA_PACK, "zenkai_entities");
    }

    @Override
    public @NotNull String getName() { return "Zenkai Entity Stats"; }

    @Override
    public @NotNull CompletableFuture<?> run(@NotNull CachedOutput cache) {
        removeStaleHandCopy();
        Map<String, JsonObject> defs = new LinkedHashMap<>();
        build(defs);

        List<CompletableFuture<?>> out = new ArrayList<>(defs.size());
        for (Map.Entry<String, JsonObject> e : defs.entrySet()) {
            out.add(DataProvider.saveStable(cache, e.getValue(),
                    path.json(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, e.getKey()))));
        }
        return CompletableFuture.allOf(out.toArray(CompletableFuture[]::new));
    }

    /** Borra la copia de src/main/resources (hermana de src/generated/resources) si existe. */
    private void removeStaleHandCopy() {
        java.nio.file.Path stale = outputRoot.resolveSibling("../main/resources").normalize()
                .resolve("data").resolve(Zenkai.MOD_ID).resolve("zenkai_entities");
        if (outputRoot.normalize().equals(stale) || !java.nio.file.Files.isDirectory(stale)) return;
        try (var files = java.nio.file.Files.walk(stale)) {
            for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) files.sorted(java.util.Comparator.reverseOrder())::iterator) {
                java.nio.file.Files.delete(f);
            }
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException("No se pudo limpiar " + stale, ex);
        }
    }

    // ─────────────────────────────────────────────────────────── el catálogo

    private static void build(Map<String, JsonObject> out) {

        // --- Zenkai ---------------------------------------------------------
        // Vuelo de combate (canon: los Saibaman vuelan y se lanzan en picado contra el rival): agresivos, combos cortos,
        // poco ki, órbita cerrada; algo más rápidos que el resto, pero frágiles.
        put(out, "saibaman", Def.of("zenkai:saibaman", 1200, "brawler", -80)
                .attr("strength", "+20%").mults(1.0, 1.0)
                .combatFlight().airCombat(5, 0.8, 2, 0.15, 1.1)
                // Canon (contra Yamcha): con poca vida se abraza al rival y se autodetona. Tiene aviso y se puede
                // cortar matándolo durante la carrera; una vez agarrado, ya no.
                .selfDestruct(25, 2.5, 3)
                // Onda con UN brazo (set 1, mano derecha; decisión del usuario, 2026-11-29): la de serie del tipo (set 7)
                // empuja con las dos palmas, que es el gesto del Kamehameha.
                // Tiers (P3.3): onda WEAK (~315 ticks), bola MEDIUM (~240, ×1,25). Antes 400 y 200 (×1,3).
                .kiTier("wave",  3, "0x33CCFF", "weak", 20).animSet(1)
                .clashSkill(0.2)
                .kiTier("blast", 5, "0xFFAA00", "medium", 24));

        // Ogros del HFIL (Goz y Mez): trabajadores de Yemma, no malvados (alineamiento +30).
        // Tanques cuerpo a cuerpo sin ki: golpe pesado para romper guardias y embestida para
        // cerrar distancia. PL por encima del guerrero namekiano: son los guardias del infierno.
        put(out, "red_ogre", Def.of("zenkai:red_ogre", 4500, "tank", 30)
                .attr("strength", "+20%").mults(1.2, 0.5).canBlock(true)
                .canParry()   // guardianes curtidos: paran golpes de vez en cuando (sin Kiai en su kit)
                // Tiers (P3.3): golpe pesado MEDIUM (180 ticks, ×1,25), embestida WEAK (80). Antes 120 (×1,3) y 100.
                .physTier("heavy_blow", "medium", 3).launch()
                .physTier("dash_punch", "weak", 5));
        put(out, "blue_ogre", Def.of("zenkai:blue_ogre", 4500, "tank", 30)
                .attr("strength", "+20%").mults(1.2, 0.5).canBlock(true)
                .canParry()   // guardianes curtidos: paran golpes de vez en cuando (sin Kiai en su kit)
                // Tiers (P3.3): golpe pesado MEDIUM (180 ticks, ×1,25), embestida WEAK (80). Antes 120 (×1,3) y 100.
                .physTier("heavy_blow", "medium", 3).launch()
                .physTier("dash_punch", "weak", 5));

        // Cangrejo de cueva de Namek (Z ep. 59-60): neutral, solo pinzas. Por debajo del guerrero namekiano, pero salen cinco.
        put(out, "namek_crab", Def.of("zenkai:namek_crab", 1500, "tank", -10).mults(1.0, 0.5));

        // Su madre: minijefe, también solo pinzas. Al 40 % de vida se pone roja (la transformación dura lo que su clip).
        put(out, "namek_crab_mother", Def.of("zenkai:namek_crab_mother", 9000, "tank", -20).mults(1.6, 0.5)
                .transformation(40, 1.35, 60, 0));

        // Fauna pacífica de Namek: TP como un animal de vainilla (animalTp). Se cría, y pagada por PL sería una granja de TP.
        put(out, "namek_frog", Def.of("zenkai:namek_frog", 40, "speedster", 20).noMelee().animalTp());
        put(out, "namek_tadpole", Def.displayOnly("zenkai:namek_tadpole", 5, 20));
        put(out, "namek_sauropod", Def.of("zenkai:namek_sauropod", 800, "tank", 25).mults(1.2, 0.5).animalTp());
        // T-Rex (el dinosaurio que persigue a Bulma): ataca a los jugadores que se acercan, solo con la boca.
        put(out, "trex", Def.of("zenkai:trex", 2200, "brawler", -15).mults(1.1, 0.5));
        put(out, "namek_fish", Def.of("zenkai:namek_fish", 400, "tank", 20).mults(0.6, 0.5).animalTp());

        // Ángeles del capullo de Freezer: pacíficos (sin targetSelector), vuelan y no pegan.
        put(out, "angel", Def.of("zenkai:angel", 80, "balanced", 100).noMelee().canFly(true));

        put(out, "namekian_warrior", Def.of("zenkai:namekian_warrior", 3000, "brawler", 60)
                .attr("strength", "+20%").mults(1.0, 1.0)
                // Primer NPC con fase de transformación (prueba): al 40 % de vida, 3 s de animación y PL x1,5.
                .transformation(40, 1.5, 60, 0)
                // Vuelo de combate (canon: los guerreros de Namek vuelan): más pausados, combos de 3 y más gusto por el ki.
                .combatFlight().airCombat(7, 0.5, 3, 0.45, 1.0)
                // Canon: regeneración namekiana (una vez por pelea, quieto e interrumpible) e infusión de ki en los puños.
                .regenerate(25, 35, 50)
                .kiInfuse(0.3)
                .kiTier("wave",  3, "0x49cc5d", "weak", 20)
                .kiTier("blast", 5, "0xFFAA00", "medium", 24));

        // Fuerzas de Freezer (saga de Namek). PL del canon, como el del Saibaman y el guerrero namekiano.
        // Zarbon: elegante y a distancia; al 50 % de vida pasa a su forma monstruo (23 000 -> 30 000), que es la misma entidad.
        put(out, "zarbon", Def.of("zenkai:zarbon", 23000, "balanced", -70)
                .combatFlight().airCombat(7, 0.6, 3, 0.5, 1.1).canBlock(true).canParry().clashSkill(0.5)
                .transformation(50, 1.3, 70, 25)
                .kiTier("wave",  3, "0x6FD8C0", "medium", 24)
                .kiTier("blast", 3, "0x6FD8C0", "weak", 24)
                .physTier("barrage", "medium", 3)
                .physTier("dash_punch", "weak", 6));
        // Dodoria: bruto que embiste; el rayo le sale de la boca, así que solo lleva una onda.
        put(out, "dodoria", Def.of("zenkai:dodoria", 22000, "tank", -85)
                .attr("strength", "+15%").mults(1.2, 0.8)
                .combatFlight().airCombat(5, 0.85, 3, 0.2, 0.95).canBlock(true).clashSkill(0.4)
                .kiTier("wave", 4, "0xFF8FD0", "medium", 22)
                .physTier("heavy_blow", "medium", 3).launch()
                .physTier("dash_punch", "weak", 6));
        // Cui: el rival de Vegeta, a su mismo nivel (18 000). Fanfarrón: ataca de frente con ráfagas y no sabe desviar.
        put(out, "cui", Def.of("zenkai:cui", 18000, "balanced", -75)
                .combatFlight().airCombat(7, 0.7, 3, 0.5, 1.05).canBlock(true).clashSkill(0.3)
                .kiTier("burst", 2, "0xC890FF", "weak", 22)
                .kiTier("blast", 4, "0xC890FF", "medium", 24)
                .physTier("barrage", "medium", 3)
                .physTier("dash_punch", "weak", 6));
        // Tropa rasa: en el canon ronda los 1 000-1 500. El corpulento pega de cerca; el explorador es rápido y dispara.
        put(out, "frieza_soldier", Def.of("zenkai:frieza_soldier", 1500, "brawler", -45)
                .combatFlight().airCombat(6, 0.6, 2, 0.4, 0.95).canBlock(true).clashSkill(0.15)
                .kiTier("blast", 2, "0xFFE070", "weak", 22)
                .physTier("heavy_blow", "weak", 4)
                .physTier("dash_punch", "weak", 6));
        put(out, "frieza_scout", Def.of("zenkai:frieza_scout", 1200, "speedster", -45)
                .combatFlight().airCombat(8, 0.6, 2, 0.5, 1.1).clashSkill(0.1)
                .kiTier("burst", 2, "0xFFE070", "weak", 24)
                .kiTier("blast", 4, "0xFFE070", "weak", 24)
                .physTier("barrage", "weak", 5));
        // Guldo: el más débil de los cinco; pelea de lejos y aparta con el kiai. No para el tiempo: esa técnica no existe.
        put(out, "guldo", Def.of("zenkai:guldo", 11000, "ki_user", -80)
                .combatFlight().airCombat(9, 0.3, 2, 0.8, 0.9).clashSkill(0.2)
                .kiTier("burst", 2, "0xC8F060", "weak", 22)
                .kiTier("blast", 3, "0xC8F060", "medium", 24)
                .physTier("kiai", "medium", 4));
        // Recoome: aguanta y pega fuerte; el Recoome Eraser Gun es su onda grande.
        put(out, "recoome", Def.of("zenkai:recoome", 40000, "tank", -65)
                .attr("strength", "+20%").mults(1.3, 0.9)
                .combatFlight().airCombat(5, 0.9, 4, 0.2, 1.0).canBlock(true).clashSkill(0.6)
                .kiTier("wave", 5, "0xFF70C8", "strong", 24)
                .physTier("heavy_blow", "medium", 3).launch()
                .physTier("barrage", "medium", 3)
                .physTier("dash_punch", "weak", 6));
        // Burter: «el más rápido del universo».
        put(out, "burter", Def.of("zenkai:burter", 41000, "speedster", -65)
                .combatFlight().airCombat(8, 0.9, 5, 0.25, 1.5).canParry().clashSkill(0.4)
                .kiTier("burst", 2, "0x5AA8FF", "weak", 22)
                .physTier("dash_punch", "weak", 8)
                .physTier("barrage", "medium", 3));
        // Jeice: la Crusher Ball, roja y con una mano.
        put(out, "jeice", Def.of("zenkai:jeice", 40500, "balanced", -65)
                .combatFlight().airCombat(8, 0.7, 4, 0.5, 1.25).canBlock(true).canParry().clashSkill(0.5)
                .kiTier("blast", 5, "0xFF4530", "medium", 26)
                .kiTier("burst", 2, "0xFF7050", "weak", 22)
                .physTier("dash_punch", "weak", 6));
        // Ginyu: el capitán, con mucha diferencia el más fuerte. El cambio de cuerpo no existe todavía.
        put(out, "ginyu", Def.of("zenkai:ginyu", 120000, "brawler", -80)
                .combatFlight().airCombat(7, 0.8, 4, 0.4, 1.2).canBlock(true).canParry().kiInfuse(0.2).clashSkill(0.8)
                .kiTier("wave",  5, "0xC080FF", "strong", 26)
                .kiTier("blast", 4, "0xC080FF", "medium", 24)
                .physTier("barrage", "medium", 3)
                .physTier("heavy_blow", "medium", 3).launch()
                .physTier("kiai", "medium", 4));
        // Nail: el único del tipo guerrero que quedaba en Namek; se regenera como los demás, y más.
        put(out, "nail", Def.of("zenkai:nail", 42000, "brawler", 75)
                .combatFlight().airCombat(7, 0.6, 4, 0.4, 1.1).canBlock(true).canParry().kiInfuse(0.3).clashSkill(0.6)
                .regenerate(35, 40, 50)
                .kiTier("wave",  4, "0xFFE060", "medium", 24)
                .kiTier("blast", 3, "0xFFE060", "weak", 24)
                .physTier("barrage", "medium", 3)
                .physTier("kiai", "medium", 4));

        // Sombra de entrenamiento (ShadowTrainingManager): power_level/archetype de aquí NO
        // deciden su magnitud real — ShadowTrainingManager.start() sobreescribe sus stats en
        // código (EntityStats.applyDef con un PL = tu propio PL limpio × dificultad elegida)
        // ANTES de que la entidad entre al mundo, así que EntitySpawnStatsHandler nunca los
        // toca (ver EntityStats.isInitialized()). Lo único que SÍ lee esta ficha es el kit de
        // ki_attacks — ZenkaiDefaultMob.addKiAttackGoalIfDefined() lo busca por TIPO de entidad
        // registrado, no por instancia.
        // Variedad de ki (wave/blast/lazer/spiral/burst/disk) para que el sparring no sea
        // siempre el mismo proyectil — quedan fuera a propósito barrier (defensivo, no encaja
        // en KiAttackGoal que es puramente ofensivo), explosion (autodetonación: mataría a la
        // sombra sin sentido en un entrenamiento repetible) y big_blast/spirit_bomb (demasiado
        // lentas/fuertes para un sparring, y spirit_bomb es técnica firma de Kaio). El daño ya
        // escala solo con el PL simulado (ver el comentario grande de arriba), así que no hace
        // falta variar nada por dificultad aquí.
        put(out, "shadow_clone", Def.of("zenkai:shadow_clone", 1000, "balanced", 0)
                // Vuela estilo Vex (ver ZenkaiDefaultMob) — el propio ShadowTrainingManager la
                // gatea encima con la skill fly REAL del dueño (ShadowCloneEntity.
                // setFlightAllowed), esto solo marca la CAPACIDAD estructural en el JSON.
                .canFly(true)
                .canBlock(true)
                .ki("wave",   3, "0x552266", 90,  20, null)
                .ki("blast",  4, "0x552266", 90,  18, null)   // suelta sus tres cargas seguidas
                .ki("lazer",  2, "0x552266", 50,  22, 0.8)
                .ki("spiral", 3, "0x552266", 100, 18, 1.1)
                .ki("burst",  2, "0x552266", 110, 16, 0.7)
                .ki("disk",   3, "0x552266", 110, 18, 1.2)
                // Físicas: dash a media distancia, heavy_blow/barrage de golpe directo cerca —
                // ver PhysicalAttackGoal.pickByRange. kiai YA NO queda fuera: pedido explícito
                // para que sea la respuesta situacional a "el jugador bloquea o me va a lanzar
                // ki" (ver PhysicalAttackGoal.pickReady). Cooldowns EXACTOS pedidos por el
                // usuario (en ticks, 20/s): dash 4s=80, heavy_blow 6s=120, barrage 8s=160,
                // kiai 5s=100 — antes eran 50/140/90/100, no coincidían con el diseño.
                .phys("dash_punch", 80, 4, 1.0)
                .phys("heavy_blow", 120, 3, 1.3)
                .phys("barrage", 160, 3, 0.6)
                .phys("kiai", 100, 4, 1.0));

        // --- Jefes ----------------------------------------------------------
        put(out, "warden",         Def.of("minecraft:warden",         13000, "tank",  -60).attr("strength", "+30%"));
        put(out, "wither",         Def.of("minecraft:wither",          9300, "boss",  -95));
        put(out, "ender_dragon",   Def.of("minecraft:ender_dragon",    7440, "boss",  -85));
        put(out, "elder_guardian", Def.of("minecraft:elder_guardian",  1120, "balanced", -60));

        // --- Hostiles -------------------------------------------------------
        put(out, "iron_golem",       Def.of("minecraft:iron_golem",       715, "tank",       70).attr("strength", "+25%"));
        put(out, "ravager",          Def.of("minecraft:ravager",          715, "tank",      -75));
        put(out, "evoker",           Def.of("minecraft:evoker",           760, "balanced",  -80));
        put(out, "ghast",            Def.of("minecraft:ghast",            760, "balanced",  -40));
        put(out, "blaze",            Def.of("minecraft:blaze",            665, "balanced",  -50));
        put(out, "breeze",           Def.of("minecraft:breeze",           665, "speedster", -30));
        put(out, "illusioner",       Def.of("minecraft:illusioner",       665, "balanced",  -75));
        put(out, "pillager",         Def.of("minecraft:pillager",         665, "balanced",  -70));
        put(out, "guardian",         Def.of("minecraft:guardian",         595, "balanced",  -50));
        put(out, "witch",            Def.of("minecraft:witch",            595, "balanced",  -60));
        put(out, "bogged",           Def.of("minecraft:bogged",           545, "balanced",  -55));
        put(out, "shulker",          Def.of("minecraft:shulker",          545, "balanced",  -40));
        put(out, "stray",            Def.of("minecraft:stray",            545, "balanced",  -55));
        put(out, "enderman",         Def.of("minecraft:enderman",         540, "speedster", -10));
        put(out, "skeleton",         Def.of("minecraft:skeleton",         500, "balanced",  -50));
        put(out, "creeper",          Def.of("minecraft:creeper",          445, "brawler",   -45));
        put(out, "piglin_brute",     Def.of("minecraft:piglin_brute",     445, "brawler",   -55).attr("strength", "+15%"));
        put(out, "vindicator",       Def.of("minecraft:vindicator",       445, "brawler",   -80));
        put(out, "vex",              Def.of("minecraft:vex",              360, "speedster", -65));
        put(out, "wither_skeleton",  Def.of("minecraft:wither_skeleton",  360, "brawler",   -65));
        put(out, "cave_spider",      Def.of("minecraft:cave_spider",      300, "speedster", -40));
        put(out, "spider",           Def.of("minecraft:spider",           300, "speedster", -30));
        put(out, "hoglin",           Def.of("minecraft:hoglin",           305, "brawler",   -30));
        put(out, "zoglin",           Def.of("minecraft:zoglin",           305, "brawler",   -50));
        put(out, "phantom",          Def.of("minecraft:phantom",          280, "speedster", -45));
        put(out, "slime",            Def.of("minecraft:slime",            280, "balanced",  -10));
        put(out, "wolf",             Def.of("minecraft:wolf",             280, "speedster",  30).animalTp());
        put(out, "piglin",           Def.of("minecraft:piglin",           265, "brawler",   -25));
        put(out, "polar_bear",       Def.of("minecraft:polar_bear",       265, "brawler",   -15).animalTp());
        put(out, "zombified_piglin", Def.of("minecraft:zombified_piglin", 265, "brawler",   -20));
        put(out, "husk",             Def.of("minecraft:husk",             240, "brawler",   -55));
        put(out, "endermite",        Def.of("minecraft:endermite",        225, "speedster", -25));
        put(out, "silverfish",       Def.of("minecraft:silverfish",       225, "speedster", -25));
        put(out, "drowned",          Def.of("minecraft:drowned",          215, "brawler",   -50));
        put(out, "magma_cube",       Def.of("minecraft:magma_cube",       215, "brawler",   -35));
        put(out, "zombie",           Def.of("minecraft:zombie",           215, "brawler",   -50));
        put(out, "zombie_villager",  Def.of("minecraft:zombie_villager",  215, "brawler",   -45));

        // --- Pacíficos ------------------------------------------------------
        // El gólem de nieve no persigue: lanza bolas y punto. Es el único pacífico con stats
        // de combate, porque es el único que ataca.
        put(out, "snow_golem", Def.of("minecraft:snow_golem", 36, "balanced", 50).noMelee());

        // El resto va display_only: PL para el scouter y alineamiento para el sentido, sin
        // stats de combate. Sin ficha caían al heurístico de hostilidad, que devuelve 0 para
        // lo que no es Enemy — y 0 se pinta neutro. Un aldeano no es neutro.
        put(out, "allay",            Def.displayOnly("minecraft:allay",            12,  85));
        put(out, "villager",         Def.displayOnly("minecraft:villager",         20,  55));
        put(out, "wandering_trader", Def.displayOnly("minecraft:wandering_trader", 22,  55));
        put(out, "dolphin",          Def.displayOnly("minecraft:dolphin",          30,  50));
        put(out, "sniffer",          Def.displayOnly("minecraft:sniffer",          40,  45));
        put(out, "cat",              Def.displayOnly("minecraft:cat",              14,  45));
        put(out, "parrot",           Def.displayOnly("minecraft:parrot",           10,  40));
        put(out, "axolotl",          Def.displayOnly("minecraft:axolotl",          18,  35));
        put(out, "horse",            Def.displayOnly("minecraft:horse",            30,  35));
        put(out, "donkey",           Def.displayOnly("minecraft:donkey",           25,  35));
        put(out, "mule",             Def.displayOnly("minecraft:mule",             28,  35));
        put(out, "panda",            Def.displayOnly("minecraft:panda",            45,  35));
        put(out, "ocelot",           Def.displayOnly("minecraft:ocelot",           18,  30));
        put(out, "turtle",           Def.displayOnly("minecraft:turtle",           15,  30));
        put(out, "camel",            Def.displayOnly("minecraft:camel",            35,  30));
        put(out, "fox",              Def.displayOnly("minecraft:fox",              20,  25));
        put(out, "armadillo",        Def.displayOnly("minecraft:armadillo",        18,  25));
        put(out, "cow",              Def.displayOnly("minecraft:cow",              15,  25));
        put(out, "mooshroom",        Def.displayOnly("minecraft:mooshroom",        15,  25));
        put(out, "pig",              Def.displayOnly("minecraft:pig",              12,  25));
        put(out, "sheep",            Def.displayOnly("minecraft:sheep",            12,  25));
        put(out, "chicken",          Def.displayOnly("minecraft:chicken",           8,  25));
        put(out, "rabbit",           Def.displayOnly("minecraft:rabbit",            8,  25));
        put(out, "bee",              Def.displayOnly("minecraft:bee",              14,  20));
        put(out, "llama",            Def.displayOnly("minecraft:llama",            30,  20));
        put(out, "trader_llama",     Def.displayOnly("minecraft:trader_llama",     30,  20));
        put(out, "strider",          Def.displayOnly("minecraft:strider",          12,  20));
        put(out, "frog",             Def.displayOnly("minecraft:frog",             10,  15));
        put(out, "tadpole",          Def.displayOnly("minecraft:tadpole",           3,  15));
        put(out, "goat",             Def.displayOnly("minecraft:goat",             25,  10));
        put(out, "squid",            Def.displayOnly("minecraft:squid",            10,  10));
        put(out, "glow_squid",       Def.displayOnly("minecraft:glow_squid",       10,  10));
        put(out, "cod",              Def.displayOnly("minecraft:cod",               5,  10));
        put(out, "salmon",           Def.displayOnly("minecraft:salmon",            5,  10));
        put(out, "tropical_fish",    Def.displayOnly("minecraft:tropical_fish",     4,  10));
        put(out, "pufferfish",       Def.displayOnly("minecraft:pufferfish",        6,   5));
        put(out, "bat",              Def.displayOnly("minecraft:bat",               6,   5));

        // --- Solo display ---------------------------------------------------
        // Sin stats de combate: el maniquí solo enseña un PL. Namespace ajeno a propósito
        // (mod externo opcional): si no está instalado, la ficha simplemente no se usa.
        put(out, "target_dummy_display", Def.displayOnly("dummmmmmy:target_dummy", 1, 0));
    }

    private static void put(Map<String, JsonObject> out, String name, Def def) {
        out.put(name, def.json());
    }

    // ─────────────────────────────────────────────────────────── constructor

    /**
     * Constructor fluido de una ficha. Los valores por defecto son los del 90% de las entidades
     * (melee sí, recompensa de TP automática), así que solo se escribe lo que se sale de la
     * norma y las excepciones se ven de un vistazo en la lista de arriba.
     */
    private static final class Def {
        private final JsonObject root = new JsonObject();
        private JsonObject overrides;
        private JsonObject attributes;
        private JsonObject moveset;
        private JsonArray kiAttacks;
        private JsonArray physicalAttacks;
        private String tp = "auto";

        private Def() {}

        static Def of(String entity, long powerLevel, String archetype, int alignment) {
            Def d = new Def();
            d.root.addProperty("entity", entity);
            d.root.addProperty("power_level", powerLevel);
            d.root.addProperty("archetype", archetype);
            d.root.addProperty("alignment", clampAlign(alignment));

            d.moveset = new JsonObject();
            d.moveset.addProperty("melee", true);

            return d;
        }

        static Def displayOnly(String entity, long powerLevel, int alignment) {
            Def d = new Def();
            d.root.addProperty("entity", entity);
            d.root.addProperty("power_level", powerLevel);
            d.root.addProperty("display_only", true);
            d.root.addProperty("alignment", clampAlign(alignment));
            return d;
        }

        Def attr(String name, String value) {
            if (overrides == null) overrides = new JsonObject();
            if (attributes == null) {
                attributes = new JsonObject();
                overrides.add("attributes", attributes);
            }
            attributes.addProperty(name, value);
            return this;
        }

        Def mults(double body, double ki) {
            if (overrides == null) overrides = new JsonObject();
            overrides.addProperty("body_mult", body);
            overrides.addProperty("ki_mult", ki);
            return this;
        }

        /** TP por vida máxima, como un animal de vainilla, en vez de por PL. */
        Def animalTp() {
            tp = "animal";
            return this;
        }

        Def noMelee() {
            if (moveset != null) moveset.addProperty("melee", false);
            return this;
        }

        /** Vuelo estilo Vex, disparado por JSON — ver ZenkaiDefaultMob.createNavigation/tick/
         *  canFlyNow. Default false (no escribir la clave) si nunca se llama. */
        Def canFly(boolean canFly) {
            if (moveset != null) moveset.addProperty("can_fly", canFly);
            return this;
        }

        /** Volador DE COMBATE: anda, despega cuando su objetivo está en el aire y aterriza al acabar (ZenkaiDefaultMob
         *  .tickCombatFlight). No usar junto a canFly(true), que vuela siempre. */
        Def combatFlight() {
            if (moveset != null) moveset.addProperty("combat_flight", true);
            return this;
        }

        /** Rasgo: infunde ki en los puños a ratos (+factor al daño del melee). Ver NpcTraitDef. */
        Def kiInfuse(double factor) {
            if (moveset != null) moveset.addProperty("ki_infuse", factor);
            return this;
        }

        /** Rasgo: para golpes cuerpo a cuerpo aunque su kit no traiga Kiai. */
        Def canParry() {
            if (moveset != null) moveset.addProperty("can_parry", true);
            return this;
        }

        /** Rasgo: puntería en el choque de haces (0..1; sin declarar, 0,35). Un jefe con ki: 0,7. */
        Def clashSkill(double skill) {
            if (moveset != null) moveset.addProperty("clash_skill", skill);
            return this;
        }

        /** Rasgo: regenera una vez por pelea por debajo de atPct (interrumpible). */
        Def regenerate(int atPct, int healPct, int durationTicks) {
            if (moveset == null) return this;
            JsonObject r = new JsonObject();
            r.addProperty("at_health_pct", atPct);
            r.addProperty("heal_pct", healPct);
            r.addProperty("duration_ticks", durationTicks);
            moveset.add("regenerate", r);
            return this;
        }

        /** Rasgo: por debajo de atPct se lanza contra el objetivo y explota (se mata a sí mismo). */
        Def selfDestruct(int atPct, double damageMult, int size) {
            if (moveset == null) return this;
            JsonObject d = new JsonObject();
            d.addProperty("at_health_pct", atPct);
            d.addProperty("damage_mult", damageMult);
            d.addProperty("size", size);
            moveset.add("self_destruct", d);
            return this;
        }

        /** Carácter del vuelo de combate (AirCombatParams, AirCombatBrain). */
        Def airCombat(double orbitRadius, double aggression, int comboHits, double kiPreference, double speed) {
            if (moveset == null) return this;
            JsonObject ac = new JsonObject();
            ac.addProperty("orbit_radius", orbitRadius);
            ac.addProperty("aggression", aggression);
            ac.addProperty("combo_hits", comboHits);
            ac.addProperty("ki_preference", kiPreference);
            ac.addProperty("speed", speed);
            moveset.add("air_combat", ac);
            return this;
        }

        /** Guardia de hábito + reactiva (BlockHabitGoal), universal en ZenkaiDefaultMob. Default
         *  false (no escribir la clave) si nunca se llama. */
        Def canBlock(boolean canBlock) {
            if (moveset != null) moveset.addProperty("can_block", canBlock);
            return this;
        }

        private JsonArray transformations;

        /** Añade una fase de transformación por vida (ver EntityTransformation / TransformationGoal).
         *  Las fases se disparan en el orden en que se declaran: umbral de mayor a menor. */
        Def transformation(int atHealthPct, double powerMult, int durationTicks, double healPct) {
            if (transformations == null) {
                transformations = new JsonArray();
                root.add("transformations", transformations);
            }
            JsonObject t = new JsonObject();
            t.addProperty("at_health_pct", atHealthPct);
            t.addProperty("power_mult", powerMult);
            t.addProperty("duration_ticks", durationTicks);
            t.addProperty("heal_pct", healPct);
            transformations.add(t);
            return this;
        }

        /** damageMult null = no se escribe el campo (el cargador ya tiene su defecto). */
        Def ki(String type, int size, String rgb, int cooldown, int range, Double damageMult) {
            if (moveset == null) return this;
            if (kiAttacks == null) {
                kiAttacks = new JsonArray();
                moveset.add("ki_attacks", kiAttacks);
            }
            JsonObject o = new JsonObject();
            o.addProperty("type", type);
            o.addProperty("size", size);
            o.addProperty("rgb", rgb);
            o.addProperty("cooldown", cooldown);
            o.addProperty("range", range);
            if (damageMult != null) o.addProperty("damage_mult", damageMult);
            kiAttacks.add(o);
            return this;
        }

        /** Set de animación (1-9, los clips de ki del jugador) del ÚLTIMO ataque de ki añadido con ki(...). */
        Def animSet(int set) {
            if (kiAttacks != null && !kiAttacks.isEmpty()) kiAttacks.get(kiAttacks.size() - 1).getAsJsonObject().addProperty("anim_set", set);
            return this;
        }

        /**
         * Ataque de ki con TIER (P3.3, 2026-11-29): sin "cooldown" ni "damage_mult"; los saca el cargador del tier
         * (NpcTier: daño ×1/×1,25/×1,5 sobre los stats y enfriamiento del ciclo del jugador ×1/×1,5/×2 ×3).
         */
        Def kiTier(String type, int size, String rgb, String tier, int range) {
            if (moveset == null) return this;
            if (kiAttacks == null) {
                kiAttacks = new JsonArray();
                moveset.add("ki_attacks", kiAttacks);
            }
            JsonObject o = new JsonObject();
            o.addProperty("type", type);
            o.addProperty("size", size);
            o.addProperty("rgb", rgb);
            o.addProperty("tier", tier);
            o.addProperty("range", range);
            kiAttacks.add(o);
            return this;
        }

        /** Técnica física con TIER (P3.3): sin "cooldown" ni "damage_mult". */
        Def physTier(String type, String tier, int range) {
            if (moveset == null) return this;
            if (physicalAttacks == null) {
                physicalAttacks = new JsonArray();
                moveset.add("physical_attacks", physicalAttacks);
            }
            JsonObject o = new JsonObject();
            o.addProperty("type", type);
            o.addProperty("tier", tier);
            o.addProperty("range", range);
            physicalAttacks.add(o);
            return this;
        }

        /** Espejo de ki(...) para técnicas físicas — sin size/rgb, no hay proyectil.
         *  damageMult null = no se escribe el campo (el cargador ya tiene su defecto). */
        /** El último ataque físico añadido lanza como un meteorito (ver EntityPhysicalAttack#launch). */
        Def launch() {
            if (physicalAttacks != null) physicalAttacks.get(physicalAttacks.size() - 1).getAsJsonObject().addProperty("launch", true);
            return this;
        }

        Def phys(String type, int cooldown, int range, Double damageMult) {
            if (moveset == null) return this;
            if (physicalAttacks == null) {
                physicalAttacks = new JsonArray();
                moveset.add("physical_attacks", physicalAttacks);
            }
            JsonObject o = new JsonObject();
            o.addProperty("type", type);
            o.addProperty("cooldown", cooldown);
            o.addProperty("range", range);
            if (damageMult != null) o.addProperty("damage_mult", damageMult);
            physicalAttacks.add(o);
            return this;
        }

        JsonObject json() {
            // El ensamblado se hace AQUÍ y no en cada setter para que el orden de las claves
            // del JSON sea siempre el mismo, llames a los setters en el orden que llames.
            if (overrides != null) root.add("overrides", overrides);
            if (moveset != null) {
                root.add("moveset", moveset);
                JsonObject rewards = new JsonObject();
                rewards.addProperty("tp", tp);
                root.add("rewards", rewards);
            }
            return root;
        }

        private static int clampAlign(int a) {
            return Math.max(-100, Math.min(100, a));
        }
    }
}