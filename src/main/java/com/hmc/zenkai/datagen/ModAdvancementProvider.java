package com.hmc.zenkai.datagen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.advancement.ZenkaiTriggers;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.ChangeDimensionTrigger;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.advancements.critereon.LocationPredicate;
import net.minecraft.advancements.critereon.PlayerTrigger;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.data.AdvancementProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Los logros de Zenkai, en UNA sola pestaña.
 * POR QUÉ UNA PESTAÑA. Tres pestañas de un mod en la pantalla de logros gritan "conversión
 * total", y ese es justo el problema que el resto del diseño se esfuerza en no tener.
 * LA RAÍZ OTORGA EL MUNDO al entrar (trigger `tick` de vanilla, igual que la raíz de
 * la historia de Minecraft). No es decoración: la selección de raza vive detrás de un keybind y
 * NADA en el juego se lo dice al jugador. El toast de la raíz es el tutorial, y usa el sistema
 * que Minecraft ya tiene en vez de inventar una GUI. Quien no quiera tocar el mod ignora el
 * toast y sigue jugando: la raíz no obliga a nada.
 * RECOMPENSAS: casi ninguna. Un logro que da poder deja de ser un marcador y pasa a ser una
 * checklist obligatoria, y la economía de TP ya está calibrada. Solo XP en los dos challenge, y
 * a mano — el frame `challenge` da el mensaje morado y el sonido, pero NO da experiencia solo.
 */
public class ModAdvancementProvider extends AdvancementProvider {

    public ModAdvancementProvider(PackOutput output,
                                  CompletableFuture<HolderLookup.Provider> registries,
                                  ExistingFileHelper existingFileHelper) {
        super(output, registries, existingFileHelper, List.of(new ZenkaiAdvancements()));
    }

    private static final class ZenkaiAdvancements implements AdvancementProvider.AdvancementGenerator {

        private static final ResourceLocation BACKGROUND =
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/advancements/backgrounds/zenkai.png");

        @Override
        public void generate(HolderLookup.@NotNull Provider registries, @NotNull Consumer<AdvancementHolder> saver,
                             @NotNull ExistingFileHelper efh) {

            HolderGetter<Biome> biomes = registries.lookupOrThrow(Registries.BIOME);

            // ── RAÍZ ────────────────────────────────────────────────────────
            AdvancementHolder root = Advancement.Builder.advancement()
                    .display(ModItems.SENZU_BEAN.get(), title("awakening"), desc("awakening"),
                            BACKGROUND, AdvancementType.TASK, true, true, false)
                    .addCriterion("tick", PlayerTrigger.TriggerInstance.tick())
                    .save(saver, id("awakening"), efh);

            AdvancementHolder chooseRace = child(saver, efh, root, "choose_race",
                    ModItems.SPACE_POD_ITEM.get(), AdvancementType.TASK, false,
                    "race", raceChosen());

            // ── PODER ───────────────────────────────────────────────────────
            AdvancementHolder firstTp = child(saver, efh, chooseRace, "first_tp",
                    net.minecraft.world.item.Items.EXPERIENCE_BOTTLE, AdvancementType.TASK, false,
                    "tp", tp(1));

            AdvancementHolder pl1k = child(saver, efh, firstTp, "pl_1000",
                    ModItems.ENERGY_CRYSTAL.get(), AdvancementType.TASK, false,
                    "pl", powerLevel(1_000));

            AdvancementHolder pl100k = child(saver, efh, pl1k, "pl_100k",
                    ModItems.NAMEK_CRYSTAL.get(), AdvancementType.TASK, false,
                    "pl", powerLevel(100_000));

            Advancement.Builder.advancement().parent(pl100k)
                    .display(ModItems.SACRED_STONE.get(), title("pl_1m"), desc("pl_1m"),
                            null, AdvancementType.CHALLENGE, true, true, true)
                    .rewards(AdvancementRewards.Builder.experience(100))
                    .addCriterion("pl", powerLevel(1_000_000))
                    .save(saver, id("pl_1m"), efh);

            // ── ENTRENAMIENTO ───────────────────────────────────────────────
            AdvancementHolder weights = child(saver, efh, chooseRace, "weights",
                    ModItems.WEIGHTED_STRAPS.get(), AdvancementType.TASK, false,
                    "equip", net.minecraft.advancements.critereon.InventoryChangeTrigger.TriggerInstance.hasItems(
                            net.minecraft.advancements.critereon.ItemPredicate.Builder.item()
                            .of(ModItems.WEIGHTED_TURTLE_SHELL.get(), ModItems.WEIGHTED_STRAPS.get())));

            child(saver, efh, weights, "max_load",
                    ModItems.WEIGHTED_CAPE.get(), AdvancementType.GOAL, false,
                    "load", weightLoad(1.0));

            child(saver, efh, chooseRace, "yamcha",
                    ModItems.SAIBAMAN_SPAWN_EGG.get(), AdvancementType.TASK, true,
                    "crater", milestone(ZenkaiTriggers.Kinds.POSE_ + "crater"));

            // ── MAESTROS ────────────────────────────────────────────────────
            Advancement.Builder.advancement().parent(chooseRace)
                    .display(Items.WRITABLE_BOOK, title("all_masters"), desc("all_masters"),
                            null, AdvancementType.CHALLENGE, true, true, false)
                    .rewards(AdvancementRewards.Builder.experience(100))
                    .addCriterion("babidi", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "babidi"))
                    .addCriterion("bills", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "bills"))
                    .addCriterion("freezer", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "freezer"))
                    .addCriterion("goku", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "goku"))
                    .addCriterion("guru", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "guru"))
                    .addCriterion("kaio", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "kaio"))
                    .addCriterion("kami", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "kami"))
                    .addCriterion("korin", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "korin"))
                    .addCriterion("piccolo", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "piccolo"))
                    .addCriterion("popo", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "popo"))
                    .addCriterion("roshi", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "roshi"))
                    .addCriterion("toribot", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "toribot"))
                    .addCriterion("vegeta", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "vegeta"))
                    .addCriterion("whis", milestone(ZenkaiTriggers.Kinds.SERVICE_ + "whis"))
                    .save(saver, id("all_masters"), efh);

            AdvancementHolder critic = child(saver, efh, chooseRace, "bills_delighted",
                    Items.CAKE, AdvancementType.TASK, false,
                    "delight", milestone(ZenkaiTriggers.Kinds.BILLS_DELIGHTED));

            Advancement.Builder.advancement().parent(critic)
                    .display(Items.GOLDEN_CARROT, title("bills_palate"), desc("bills_palate"),
                            null, AdvancementType.CHALLENGE, true, true, false)
                    .rewards(AdvancementRewards.Builder.experience(100))
                    .addCriterion("foods", milestone(ZenkaiTriggers.Kinds.BILLS_PALATE))
                    .save(saver, id("bills_palate"), efh);

            child(saver, efh, chooseRace, "whis_saved",
                    Items.CLOCK, AdvancementType.TASK, false,
                    "saved", milestone(ZenkaiTriggers.Kinds.WHIS_SAVED));

            Advancement.Builder.advancement().parent(chooseRace)
                    .display(ModItems.KAIO_NOTE.get(), title("kaio_jokes"), desc("kaio_jokes"),
                            null, AdvancementType.TASK, true, true, true)
                    .addCriterion("joke_0", milestone(ZenkaiTriggers.Kinds.KAIO_JOKE_ + 0))
                    .addCriterion("joke_1", milestone(ZenkaiTriggers.Kinds.KAIO_JOKE_ + 1))
                    .addCriterion("joke_2", milestone(ZenkaiTriggers.Kinds.KAIO_JOKE_ + 2))
                    .addCriterion("joke_3", milestone(ZenkaiTriggers.Kinds.KAIO_JOKE_ + 3))
                    .save(saver, id("kaio_jokes"), efh);

            Advancement.Builder.advancement().parent(chooseRace)
                    .display(Items.DECORATED_POT, title("water_and_mark"), desc("water_and_mark"),
                            null, AdvancementType.GOAL, true, true, true)
                    .addCriterion("water", milestone(ZenkaiTriggers.Kinds.DIVINE_WATER))
                    .addCriterion("mark", milestone(ZenkaiTriggers.Kinds.MAJIN_MARK))
                    .save(saver, id("water_and_mark"), efh);

            child(saver, efh, chooseRace, "escort_boss",
                    ModItems.SCOUTER.get(), AdvancementType.GOAL, true,
                    "boss", milestone(ZenkaiTriggers.Kinds.ESCORT_BOSS));

            Advancement.Builder.advancement().parent(weights)
                    .display(ModItems.WEIGHTED_TURTLE_SHELL.get(), title("all_weights"), desc("all_weights"),
                            null, AdvancementType.GOAL, true, true, false)
                    .addCriterion("weighted_turtle_shell", milestone(ZenkaiTriggers.Kinds.TRAINED_WITH_ + "weighted_turtle_shell"))
                    .addCriterion("weighted_straps", milestone(ZenkaiTriggers.Kinds.TRAINED_WITH_ + "weighted_straps"))
                    .addCriterion("weighted_cape", milestone(ZenkaiTriggers.Kinds.TRAINED_WITH_ + "weighted_cape"))
                    .addCriterion("weighted_turban", milestone(ZenkaiTriggers.Kinds.TRAINED_WITH_ + "weighted_turban"))
                    .save(saver, id("all_weights"), efh);

            child(saver, efh, weights, "gravity_100",
                    ModBlocks.GRAVITY_CHAMBER.get(), AdvancementType.GOAL, false,
                    "train", milestone(ZenkaiTriggers.Kinds.GRAVITY_100));

            child(saver, efh, chooseRace, "kintoun_flight",
                    ModItems.KINTOUN_ITEM.get(), AdvancementType.TASK, false,
                    "fly", milestone(ZenkaiTriggers.Kinds.KINTOUN_FLIGHT));

            Advancement.Builder.advancement().parent(chooseRace)
                    .display(ModItems.CAPSULE_COPPER.get(), title("capsule_house"), desc("capsule_house"),
                            null, AdvancementType.TASK, true, true, false)
                    .addCriterion("stored", milestone(ZenkaiTriggers.Kinds.CAPSULE_STORED))
                    .addCriterion("placed", milestone(ZenkaiTriggers.Kinds.CAPSULE_PLACED))
                    .save(saver, id("capsule_house"), efh);

            // ── MINIJUEGOS DE ENTRENAMIENTO ─────────────────────────────────
            // Cada uno se completa al TERMINAR una sesión (no al abrirla). La descripción dice
            // dónde se abren: son el mini tutorial de la pestaña Training.
            AdvancementHolder shadowTraining = child(saver, efh, firstTp, "shadow_training",
                    Items.COAL, AdvancementType.TASK, false,
                    "done", milestone(ZenkaiTriggers.Kinds.SHADOW_TRAINING_DONE));
            AdvancementHolder meditation = child(saver, efh, firstTp, "meditation_minigame",
                    Items.NOTE_BLOCK, AdvancementType.TASK, false,
                    "done", milestone(ZenkaiTriggers.Kinds.MEDITATION_DONE));
            AdvancementHolder targetPractice = child(saver, efh, firstTp, "target_practice",
                    Items.BOW, AdvancementType.TASK, false,
                    "done", milestone(ZenkaiTriggers.Kinds.TARGET_PRACTICE_DONE));

            // Los tres criterios y ninguna llamada a requirements(): AND por defecto, hacen falta
            // LOS TRES (mismo patrón que all_wishes y hfil_biomes).
            Advancement.Builder.advancement().parent(meditation)
                    .display(Items.DIAMOND_BOOTS, title("training_all"), desc("training_all"),
                            null, AdvancementType.GOAL, true, true, false)
                    .addCriterion("shadow", milestone(ZenkaiTriggers.Kinds.SHADOW_TRAINING_DONE))
                    .addCriterion("meditation", milestone(ZenkaiTriggers.Kinds.MEDITATION_DONE))
                    .addCriterion("target", milestone(ZenkaiTriggers.Kinds.TARGET_PRACTICE_DONE))
                    .save(saver, id("training_all"), efh);

            // ── HABILIDADES ─────────────────────────────────────────────────
            child(saver, efh, chooseRace, "fly",
                    ModItems.KINTOUN_ITEM.get(), AdvancementType.TASK, false,
                    "skill", skill("fly", 1));

            // Obtener la cápsula (no exige que venga de una receta: mismo criterio que
            // radar/scouter, "hasItems" ya cuenta cualquier vía de conseguirla). Colgado de
            // chooseRace igual que el resto de esta sección, no es exclusivo de ninguna raza.
            AdvancementHolder spacePod = child(saver, efh, chooseRace, "space_pod",
                    ModItems.SPACE_POD_ITEM.get(), AdvancementType.TASK, false,
                    "get", hasItems(ModItems.SPACE_POD_ITEM.get()));

            // Viajar de verdad con el menú galáctico (SpacePodEntity.executeLaunch), no solo
            // tener la nave — mismo criterio que instant_transmission_menu colgado de
            // instant_transmission un paso antes.
            child(saver, efh, spacePod, "space_pod_travel",
                    net.minecraft.world.item.Items.FIREWORK_ROCKET, AdvancementType.TASK, false,
                    "used", milestone(ZenkaiTriggers.Kinds.SPACE_POD_LAUNCH_USED));

            AdvancementHolder kiSense = child(saver, efh, chooseRace, "ki_sense",
                    net.minecraft.world.item.Items.ENDER_EYE, AdvancementType.TASK, false,
                    "skill", skill("ki_sense", 1));

            child(saver, efh, kiSense, "scouter",
                    ModItems.SCOUTER.get(), AdvancementType.TASK, false,
                    "get", hasItems(ModItems.SCOUTER.get()));

            // No oculto por el mismo motivo que combat_stance: Alt Izquierdo para fijar un
            // objetivo no se adivina, y su descripción tiene que poder leerse en la pantalla de
            // logros ANTES de completarlo. Dispara al fijar de verdad (LockOnPacket.handle), no
            // solo al comprar Ki Sense.
            child(saver, efh, kiSense, "lock_on",
                    net.minecraft.world.item.Items.TARGET, AdvancementType.TASK, false,
                    "lock", milestone(ZenkaiTriggers.Kinds.LOCK_ON_USED));

            child(saver, efh, chooseRace, "kaioken",
                    net.minecraft.world.item.Items.BLAZE_POWDER, AdvancementType.TASK, false,
                    "skill", skill("kaioken", 1));

            // No oculto por el mismo motivo que combat_stance/wheel_menu: mantener TAB (y encima
            // hace falta clic derecho, no solo soltar la tecla) no se adivina, y su descripción
            // tiene que poder leerse en la pantalla de logros ANTES de completarlo. Dispara al
            // completar el gesto de verdad (InstantTransmissionSystem.tryBlink), no solo al
            // comprar la skill — un jugador que compra el nivel 1 y nunca prueba la tecla no
            // debería ver esto ya tachado.
            AdvancementHolder instantTransmission = child(saver, efh, chooseRace, "instant_transmission",
                    net.minecraft.world.item.Items.ENDER_PEARL, AdvancementType.TASK, false,
                    "used", milestone(ZenkaiTriggers.Kinds.INSTANT_TRANSMISSION_USED));

            // Colgado del anterior, mismo patrón que wheel_menu bajo combat_stance: es la misma
            // tecla, un paso más — soltar tras el clic derecho blinkea, mantenerse quieto en vez
            // de soltar arma el menú de planetas. Requiere nivel 3 (SkillEffects.
            // instantTransmissionMenuUnlocked), así que este logro ya implica el anterior.
            child(saver, efh, instantTransmission, "instant_transmission_menu",
                    net.minecraft.world.item.Items.FILLED_MAP, AdvancementType.TASK, false,
                    "opened", milestone(ZenkaiTriggers.Kinds.INSTANT_TRANSMISSION_MENU_OPENED));

            // No oculto por el mismo motivo que combat_stance: la tecla H no se adivina, y su
            // descripción tiene que poder leerse ANTES de desbloquear la primera forma.
            // Un nodo de forma poseído en el árbol (la Base no cuenta: es gratis y no es un nodo propio), así que el logro no se
            // completa solo con elegir raza. Antes: nivel 2 de la skill super_forms (eliminada en la 0.7.0).
            AdvancementHolder transformation = child(saver, efh, chooseRace, "transformation",
                    net.minecraft.world.item.Items.GOLDEN_APPLE, AdvancementType.TASK, false,
                    "form", formNodes(1));

            // God Ki (skill tree F5): las dos vías con logro. Ocultos: son el final de la cadena
            // mortal y su gracia es descubrirlos. Frases del usuario para el del ritual.
            child(saver, efh, transformation, "god_ki_ritual",
                    Items.NETHER_STAR, AdvancementType.CHALLENGE, true,
                    "ritual", milestone(ZenkaiTriggers.Kinds.GOD_KI_RITUAL));
            child(saver, efh, transformation, "god_ki_trial",
                    Items.TOTEM_OF_UNDYING, AdvancementType.GOAL, true,
                    "trial", milestone(ZenkaiTriggers.Kinds.GOD_KI_TRIAL));

            AdvancementHolder allSkills = Advancement.Builder.advancement().parent(chooseRace)
                    .display(ModItems.ELITE_CIRCUIT.get(), title("all_skills"), desc("all_skills"),
                            null, AdvancementType.GOAL, true, true, true)
                    .addCriterion("skills", allSkills(false))
                    .save(saver, id("all_skills"), efh);

            Advancement.Builder.advancement().parent(allSkills)
                    .display(Items.NETHER_STAR, title("all_skills_max"), desc("all_skills_max"),
                            null, AdvancementType.CHALLENGE, true, true, true)
                    .rewards(AdvancementRewards.Builder.experience(100))
                    .addCriterion("skills", allSkills(true))
                    .save(saver, id("all_skills_max"), efh);

            // ── COMBATE ─────────────────────────────────────────────────────
            // No oculto a propósito: su descripción (qué tecla entra/sale de la postura de
            // combate, y qué hacen 1-9/click derecho una vez dentro) tiene que poder leerse
            // en la pantalla de logros ANTES de completarlo, si no no sirve de tutorial.
            AdvancementHolder combatStance = child(saver, efh, chooseRace, "combat_stance",
                    net.minecraft.world.item.Items.IRON_SWORD, AdvancementType.TASK, false,
                    "stance", milestone(ZenkaiTriggers.Kinds.COMBAT_STANCE));

            // No oculto por el mismo motivo que combat_stance: MANTENER pulsada la X (en vez de
            // solo pulsarla) es un gesto que nadie adivina, y su descripción tiene que poder
            // leerse ANTES de completarlo. Colgado de combat_stance porque es la misma tecla,
            // un paso más — pulsar entra en combate, mantener abre el menú radial.
            child(saver, efh, combatStance, "wheel_menu",
                    net.minecraft.world.item.Items.COMPASS, AdvancementType.TASK, false,
                    "wheel", milestone(ZenkaiTriggers.Kinds.WHEEL_USED));

            // ── COMBAT UPDATE (0.4.0) ───────────────────────────────────────
            // Ninguno oculto: cada uno se activa con una tecla o un gesto que no se adivina, y la
            // descripción es el tutorial (se lee en la pantalla de logros ANTES de completarlo).
            AdvancementHolder dash = child(saver, efh, combatStance, "dash",
                    Items.FEATHER, AdvancementType.TASK, false,
                    "used", milestone(ZenkaiTriggers.Kinds.DASH_USED));
            child(saver, efh, dash, "quick_step",
                    Items.CHORUS_FRUIT, AdvancementType.TASK, false,
                    "used", milestone(ZenkaiTriggers.Kinds.QUICK_STEP_USED));

            AdvancementHolder parry = child(saver, efh, combatStance, "parry",
                    Items.GOLDEN_SWORD, AdvancementType.TASK, false,
                    "parry", milestone(ZenkaiTriggers.Kinds.PARRY_SUCCESS));
            child(saver, efh, parry, "parry_projectile",
                    Items.ARROW, AdvancementType.GOAL, false,
                    "parry", milestone(ZenkaiTriggers.Kinds.PARRY_PROJECTILE));
            child(saver, efh, parry, "parry_mastery",
                    Items.ENCHANTED_BOOK, AdvancementType.TASK, false,
                    "skill", skill("parry_mastery", 1));

            child(saver, efh, combatStance, "guard_break",
                    Items.IRON_AXE, AdvancementType.TASK, false,
                    "broken", milestone(ZenkaiTriggers.Kinds.GUARD_BROKEN));

            AdvancementHolder shieldBlock = child(saver, efh, combatStance, "shield_block",
                    Items.SHIELD, AdvancementType.TASK, false,
                    "blocked", milestone(ZenkaiTriggers.Kinds.SHIELD_BLOCKED));
            child(saver, efh, shieldBlock, "ki_shield",
                    Items.AMETHYST_SHARD, AdvancementType.GOAL, false,
                    "infused", milestone(ZenkaiTriggers.Kinds.KI_SHIELD));

            // ── TÉCNICAS ────────────────────────────────────────────────────
            AdvancementHolder firstTech = child(saver, efh, chooseRace, "first_technique",
                    net.minecraft.world.item.Items.FIRE_CHARGE, AdvancementType.TASK, false,
                    "use", technique(0.0));

            AdvancementHolder fullCharge = child(saver, efh, firstTech, "full_charge",
                    net.minecraft.world.item.Items.GLOWSTONE_DUST, AdvancementType.TASK, false,
                    "use", technique(1.0));

            child(saver, efh, fullCharge, "overcharge",
                    ModBlocks.ENERGY_CRYSTAL_BLOCK.get(), AdvancementType.GOAL, false,
                    "use", technique(2.0));

            // ── CHOQUE DE HACES ─────────────────────────────────────────────
            AdvancementHolder beamClash = child(saver, efh, firstTech, "beam_clash",
                    Items.LIGHTNING_ROD, AdvancementType.TASK, false,
                    "clash", milestone(ZenkaiTriggers.Kinds.CLASH_STARTED));
            AdvancementHolder clashWin = child(saver, efh, beamClash, "clash_win",
                    Items.GOLD_INGOT, AdvancementType.TASK, false,
                    "won", milestone(ZenkaiTriggers.Kinds.CLASH_WON));
            child(saver, efh, clashWin, "clash_perfect",
                    Items.DIAMOND, AdvancementType.GOAL, false,
                    "perfect", milestone(ZenkaiTriggers.Kinds.CLASH_PERFECT));

            // ── OCULTOS DE COMBATE ──────────────────────────────────────────
            Advancement.Builder.advancement().parent(chooseRace)
                    .display(Items.POLISHED_BLACKSTONE, title("black_flash"), desc("black_flash"),
                            null, AdvancementType.GOAL, true, true, true)
                    .addCriterion("proc", milestone(ZenkaiTriggers.Kinds.BLACK_FLASH))
                    .save(saver, id("black_flash"), efh);

            Advancement.Builder.advancement().parent(chooseRace)
                    .display(net.minecraft.world.item.Items.TOTEM_OF_UNDYING, title("revived"), desc("revived"),
                            null, AdvancementType.TASK, true, true, true)
                    .addCriterion("revived", milestone(ZenkaiTriggers.Kinds.REVIVED))
                    .save(saver, id("revived"), efh);

            Advancement.Builder.advancement().parent(chooseRace)
                    .display(net.minecraft.world.item.Items.NETHER_STAR, title("overdrive"), desc("overdrive"),
                            null, AdvancementType.GOAL, true, true, true)
                    .addCriterion("overdrive", milestone(ZenkaiTriggers.Kinds.OVERDRIVE))
                    .save(saver, id("overdrive"), efh);

            // ── REBOTE DE GENES (cámara de contención de ki) ────────────────
            AdvancementHolder genesRebound = child(saver, efh, chooseRace, "genes_rebound",
                    ModBlocks.KI_CONTAINMENT_CHAMBER.get(), AdvancementType.TASK, false,
                    "rebound", milestone(ZenkaiTriggers.Kinds.GENES_REBOUND));
            AdvancementHolder genesVaccine = child(saver, efh, genesRebound, "genes_vaccine",
                    ModItems.GENES_VACCINE.get(), AdvancementType.TASK, false,
                    "vaccine", milestone(ZenkaiTriggers.Kinds.GENES_VACCINATED));
            child(saver, efh, genesVaccine, "genes_antibiotic",
                    ModItems.GENES_ANTIBIOTIC.get(), AdvancementType.TASK, false,
                    "cure", milestone(ZenkaiTriggers.Kinds.GENES_CURED));
            child(saver, efh, genesVaccine, "genes_animal",
                    Items.HAY_BLOCK, AdvancementType.TASK, false,
                    "animal", milestone(ZenkaiTriggers.Kinds.GENES_ANIMAL));
            child(saver, efh, genesRebound, "genes_limit",
                    Items.WITHER_ROSE, AdvancementType.GOAL, true,
                    "limit", milestone(ZenkaiTriggers.Kinds.GENES_LIMIT));

            // ── ESFERAS DEL DRAGÓN ──────────────────────────────────────────
            AdvancementHolder firstBall = child(saver, efh, chooseRace, "first_ball",
                    ModBlocks.DRAGON_BALL_4.get(), AdvancementType.TASK, false,
                    "ball", hasTag(ModTags.Items.DRAGON_BALLS_ITEM));

            AdvancementHolder radar = child(saver, efh, firstBall, "radar",
                    ModItems.DRAGON_BALL_RADAR.get(), AdvancementType.TASK, false,
                    "get", hasItems(ModItems.DRAGON_BALL_RADAR.get()));

            AdvancementHolder sevenEarth = child(saver, efh, radar, "seven_earth",
                    ModItems.ALL_DRAGON_BALLS_ITEM.get(), AdvancementType.GOAL, false,
                    "seven", hasItems(
                            ModBlocks.DRAGON_BALL_1.get(), ModBlocks.DRAGON_BALL_2.get(),
                            ModBlocks.DRAGON_BALL_3.get(), ModBlocks.DRAGON_BALL_4.get(),
                            ModBlocks.DRAGON_BALL_5.get(), ModBlocks.DRAGON_BALL_6.get(),
                            ModBlocks.DRAGON_BALL_7.get()));

            AdvancementHolder sevenNamek = child(saver, efh, radar, "seven_namek",
                    ModItems.NAMEK_ALL_DRAGON_BALLS_ITEM.get(), AdvancementType.GOAL, false,
                    "seven", hasItems(
                            ModBlocks.NAMEK_DRAGON_BALL_1.get(), ModBlocks.NAMEK_DRAGON_BALL_2.get(),
                            ModBlocks.NAMEK_DRAGON_BALL_3.get(), ModBlocks.NAMEK_DRAGON_BALL_4.get(),
                            ModBlocks.NAMEK_DRAGON_BALL_5.get(), ModBlocks.NAMEK_DRAGON_BALL_6.get(),
                            ModBlocks.NAMEK_DRAGON_BALL_7.get()));

            // El tutorial de la H, UN logro por juego con el paso a paso en su descripción. Se otorga al
            // fundirse las esferas (la última, en el centro de la H); cuelga de juntar las siete.
            AdvancementHolder hEarth = child(saver, efh, sevenEarth, "dragon_h",
                    ModItems.ALL_DRAGON_BALLS_ITEM.get(), AdvancementType.TASK, false,
                    "fused", milestone(ZenkaiTriggers.Kinds.DRAGON_BALLS_FUSED));
            child(saver, efh, sevenNamek, "dragon_h_namek",
                    ModItems.NAMEK_ALL_DRAGON_BALLS_ITEM.get(), AdvancementType.TASK, false,
                    "fused", milestone(ZenkaiTriggers.Kinds.NAMEK_DRAGON_BALLS_FUSED));

            AdvancementHolder firstWish = child(saver, efh, hEarth, "first_wish",
                    ModBlocks.ALL_DRAGON_BALLS.get(), AdvancementType.TASK, false,
                    "wish", wish(null));

            // Los seis criterios y ninguna llamada a requirements(): el default de vanilla es
            // AND, o sea que hacen falta LOS SEIS. Es justo lo que queremos aquí.
            Advancement.Builder.advancement().parent(firstWish)
                    .display(net.minecraft.world.item.Items.DRAGON_EGG, title("all_wishes"), desc("all_wishes"),
                            null, AdvancementType.CHALLENGE, true, true, false)
                    .rewards(AdvancementRewards.Builder.experience(100))
                    .addCriterion("immortality", wish("immortality"))
                    .addCriterion("training_points", wish("training_points"))
                    .addCriterion("revive_player", wish("revive_player"))
                    .addCriterion("revive_pet", wish("revive_pet"))
                    .addCriterion("enchant_villager", wish("enchant_villager"))
                    .addCriterion("stack", wish("stack"))
                    .save(saver, id("all_wishes"), efh);

            // ── LUGARES ─────────────────────────────────────────────────────
            AdvancementHolder namek = child(saver, efh, chooseRace, "namek",
                    ModBlocks.NAMEKIAN_GRASS_BLOCK.get(), AdvancementType.TASK, false,
                    "go", ChangeDimensionTrigger.TriggerInstance.changedDimensionTo(ModDimensions.NAMEK_LEVEL));

            child(saver, efh, namek, "crab_mother",
                    ModItems.NAMEK_CRAB_SHELL.get(), AdvancementType.GOAL, false,
                    "kill", net.minecraft.advancements.critereon.KilledTrigger.TriggerInstance.playerKilledEntity(
                            net.minecraft.advancements.critereon.EntityPredicate.Builder.entity()
                                    .of(com.hmc.zenkai.registry.ModEntities.NAMEK_CRAB_MOTHER.get())));

            child(saver, efh, chooseRace, "htc",
                    ModBlocks.HTC_BLOCK.get(), AdvancementType.TASK, false,
                    "go", ChangeDimensionTrigger.TriggerInstance.changedDimensionTo(ModDimensions.HTC_LEVEL));

            AdvancementHolder otherworld = Advancement.Builder.advancement().parent(chooseRace)
                    .display(ModItems.HALO.get(), title("otherworld"), desc("otherworld"),
                            null, AdvancementType.TASK, true, true, true)
                    .addCriterion("go", ChangeDimensionTrigger.TriggerInstance
                            .changedDimensionTo(ModDimensions.OTHERWORLD_LEVEL))
                    .save(saver, id("otherworld"), efh);

            // Visita a la Tierra (muerte permanente): se otorga al EMPEZAR la visita con Uranai Baba.
            child(saver, efh, otherworld, "earth_visit",
                    Items.GRASS_BLOCK, AdvancementType.TASK, true,
                    "visit", milestone(ZenkaiTriggers.Kinds.EARTH_VISIT));

            // Un criterio por bioma y ninguna llamada a requirements(): el default de vanilla es
            // AND (mismo patrón que all_wishes arriba), o sea que hacen falta TODOS los biomas
            // del HFIL — desde 2026-10-02 son cuatro, con el lago helado, y cinco desde 2026-10-04 con el
            // Janemba Rift. Quien ya lo tenía
            // cumplido lo conserva (vanilla no revoca un logro ganado al añadirle un criterio).
            // Primer uso de LocationTrigger/LocationPredicate de vanilla en el mod — no hace
            // falta ningún trigger propio de Zenkai para "el jugador está en tal bioma".
            Advancement.Builder.advancement().parent(otherworld)
                    .display(Items.BONE_BLOCK, title("hfil_biomes"), desc("hfil_biomes"),
                            null, AdvancementType.TASK, true, true, true)
                    .addCriterion("blood_shore", inBiome(biomes, ModBiomes.HFIL_BLOOD_SHORE))
                    .addCriterion("needle_wastes", inBiome(biomes, ModBiomes.HFIL_NEEDLE_WASTES))
                    .addCriterion("cinder_dunes", inBiome(biomes, ModBiomes.HFIL_CINDER_DUNES))
                    .addCriterion("frozen_lake", inBiome(biomes, ModBiomes.HFIL_FROZEN_LAKE))
                    .addCriterion("janemba_rift", inBiome(biomes, ModBiomes.HFIL_JANEMBA_RIFT))
                    .save(saver, id("hfil_biomes"), efh);

            // Chiste de las nubes sólidas (2026-11-15): las nubes del Otherworld se pisan, así que
            // «caer al infierno» pasa si uno se agacha en el borde (shift). Se otorga al pisar CUALQUIER
            // bioma del HFIL (estrategia OR, a diferencia de hfil_biomes, que exige todos). Oculto,
            // para que el título no avise de la caída.
            Advancement.Builder.advancement().parent(otherworld)
                    .display(Items.FEATHER, title("hfil_first"), desc("hfil_first"),
                            null, AdvancementType.TASK, true, true, true)
                    .addCriterion("blood_shore", inBiome(biomes, ModBiomes.HFIL_BLOOD_SHORE))
                    .addCriterion("needle_wastes", inBiome(biomes, ModBiomes.HFIL_NEEDLE_WASTES))
                    .addCriterion("cinder_dunes", inBiome(biomes, ModBiomes.HFIL_CINDER_DUNES))
                    .addCriterion("frozen_lake", inBiome(biomes, ModBiomes.HFIL_FROZEN_LAKE))
                    .addCriterion("janemba_rift", inBiome(biomes, ModBiomes.HFIL_JANEMBA_RIFT))
                    .requirements(net.minecraft.advancements.AdvancementRequirements.Strategy.OR)
                    .save(saver, id("hfil_first"), efh);
        }

        // =================================================================
        // HELPERS
        // =================================================================

        /** Un logro corriente colgado de otro. Existe para que las 20 llamadas de arriba quepan
         *  en una línea y las excepciones (challenge, oculto, recompensa) se vean de lejos. */
        private static AdvancementHolder child(Consumer<AdvancementHolder> saver, ExistingFileHelper efh,
                                               AdvancementHolder parent, String name, ItemLike icon,
                                               AdvancementType type, boolean hidden,
                                               String critName, Criterion<?> crit) {
            return Advancement.Builder.advancement().parent(parent)
                    .display(icon, title(name), desc(name), null, type, true, true, hidden)
                    .addCriterion(critName, crit)
                    .save(saver, id(name), efh);
        }

        /** El overload de save() que acepta ExistingFileHelper es la extensión de NeoForge y
         *  pide ResourceLocation; el de String es el de vanilla, que no valida el padre. */
        private static ResourceLocation id(String name) {
            return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name);
        }
        private static Component title(String name) { return Component.translatable("advancements.zenkai." + name + ".title"); }
        private static Component desc(String name)  { return Component.translatable("advancements.zenkai." + name + ".description"); }

        // ── Criterios de Zenkai ──────────────────────────────────────────

        private static Criterion<?> raceChosen() {
            return ZenkaiTriggers.RACE_CHOSEN.get().createCriterion(
                    new ZenkaiTriggers.RaceChosen.Instance(Optional.empty(), Optional.empty(), Optional.empty()));
        }

        private static Criterion<?> stat(Optional<Long> pl, Optional<Integer> tp, Optional<Double> load,
                                         Optional<String> skill, Optional<Integer> skillLvl,
                                         Optional<Boolean> all, Optional<Boolean> allMax) {
            return stat(pl, tp, load, skill, skillLvl, all, allMax, Optional.empty());
        }

        private static Criterion<?> stat(Optional<Long> pl, Optional<Integer> tp, Optional<Double> load,
                                         Optional<String> skill, Optional<Integer> skillLvl,
                                         Optional<Boolean> all, Optional<Boolean> allMax, Optional<Integer> formNodes) {
            return ZenkaiTriggers.STAT_THRESHOLD.get().createCriterion(
                    new ZenkaiTriggers.StatThreshold.Instance(Optional.empty(), pl, tp, load, skill, skillLvl, all, allMax, formNodes));
        }

        /** Posee al menos {@code n} nodos de forma en el skill tree (la primera transformación comprada, desbloqueada o despertada). */
        private static Criterion<?> formNodes(int n) {
            return stat(Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(n));
        }

        private static Criterion<?> powerLevel(long v) {
            return stat(Optional.of(v), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        private static Criterion<?> tp(int v) {
            return stat(Optional.empty(), Optional.of(v), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        private static Criterion<?> weightLoad(double v) {
            return stat(Optional.empty(), Optional.empty(), Optional.of(v),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        private static Criterion<?> skill(String id, int lvl) {
            return stat(Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.of(id), Optional.of(lvl), Optional.empty(), Optional.empty());
        }

        private static Criterion<?> allSkills(boolean maxed) {
            return stat(Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(),
                    maxed ? Optional.empty() : Optional.of(true),
                    maxed ? Optional.of(true) : Optional.empty());
        }

        private static Criterion<?> technique(double charge) {
            return ZenkaiTriggers.TECHNIQUE_USED.get().createCriterion(
                    new ZenkaiTriggers.TechniqueUsed.Instance(Optional.empty(), Optional.empty(),
                            charge <= 0.0 ? Optional.empty() : Optional.of(charge)));
        }

        private static Criterion<?> wish(String id) {
            return ZenkaiTriggers.WISH_GRANTED.get().createCriterion(
                    new ZenkaiTriggers.WishGranted.Instance(Optional.empty(), Optional.ofNullable(id)));
        }

        private static Criterion<?> milestone(String kind) {
            return ZenkaiTriggers.MILESTONE.get().createCriterion(
                    new ZenkaiTriggers.Milestone.Instance(Optional.empty(), Optional.of(kind)));
        }

        // ── Criterios de vanilla ─────────────────────────────────────────

        private static Criterion<?> hasItems(ItemLike... items) {
            return InventoryChangeTrigger.TriggerInstance.hasItems(items);
        }

        private static Criterion<?> hasTag(net.minecraft.tags.TagKey<net.minecraft.world.item.Item> tag) {
            return InventoryChangeTrigger.TriggerInstance.hasItems(
                    ItemPredicate.Builder.item().of(tag));
        }

        /** El jugador está actualmente en el bioma dado — mismo trigger CriteriaTriggers.LOCATION
         *  de vanilla que ya usa PlayerTrigger.TriggerInstance.located(...) para "pisando tal
         *  bloque"; aquí con un LocationPredicate de bioma en vez de bloque. Sondeo periódico de
         *  vanilla, misma cadencia que StatThreshold (ver su javadoc en ZenkaiTriggers). Usado
         *  por hfil_biomes; no hace falta ningún trigger propio de Zenkai para esto. */
        private static Criterion<?> inBiome(HolderGetter<Biome> biomes, ResourceKey<Biome> biome) {
            return PlayerTrigger.TriggerInstance.located(
                    LocationPredicate.Builder.inBiome(biomes.getOrThrow(biome)));
        }
    }
}