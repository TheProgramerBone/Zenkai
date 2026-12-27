package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.AjisaFlowerBlock;
import com.hmc.zenkai.content.effect.SaiyanPrideEffect;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.entity.master.KorinEntity;
import com.hmc.zenkai.content.entity.namek.FriezaForceEntity;
import com.hmc.zenkai.event.tick.DownedSystem;
import com.hmc.zenkai.feature.master.ItemChoiceService;
import com.hmc.zenkai.feature.master.ItemFavors;
import com.hmc.zenkai.feature.master.KaioStructures;
import com.hmc.zenkai.feature.master.LastDeath;
import com.hmc.zenkai.feature.master.MasterFavors;
import com.hmc.zenkai.feature.master.MasterGifts;
import com.hmc.zenkai.feature.master.WhisWard;
import com.hmc.zenkai.feature.master.scene.MasterScene;
import com.hmc.zenkai.feature.master.scene.MasterScenes;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.sense.ScouterStacks;
import com.hmc.zenkai.feature.training.TrainingCategory;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModEffects;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModPotions;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.function.Supplier;

/** Los servicios de los maestros: se gastan al usarse, se bloquean cuando toca y no se gastan si no hicieron nada. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public class MasterServicesGameTests {

    private static ZenkaiMasterEntity master(GameTestHelper helper, Supplier<? extends EntityType<?>> type) {
        return (ZenkaiMasterEntity) type.get().create(helper.getLevel());
    }

    private static void hold(ServerPlayer sp, ItemStack stack) { sp.setItemInHand(InteractionHand.MAIN_HAND, stack); }

    private static ItemStack drink(GameTestHelper helper, ServerPlayer sp, Item item) {
        return new ItemStack(item).finishUsingItem(helper.getLevel(), sp);
    }

    /** ServerPlayer.hurt rechaza cualquier golpe sus primeros 60 ticks, que el jugador de prueba no gasta. */
    private static void clearSpawnInvulnerability(ServerPlayer sp) {
        try {
            var f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            f.setAccessible(true);
            f.setInt(sp, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Korin da lo que cuestan 50 puntos hoy, y una vez. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void korinWaterIsWorthPoints(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        att.setBody(att.getBodyMax());
        int before = att.getTP(), worth = att.tpForPoints(com.hmc.zenkai.config.ServerConfig.divineWaterPoints());
        var water = master(helper, com.hmc.zenkai.registry.ModEntities.KORIN).service("divine_water");
        helper.assertTrue(water.claim(sp), "Debería beberla");
        helper.assertTrue(att.getTP() - before == worth, "Dio " + (att.getTP() - before) + " en vez de " + worth);
        att.setBody(att.getBodyMax());
        helper.assertTrue(!water.claim(sp), "Solo una vez");
        helper.assertTrue(att.flags().getEarnedMind() == 10, "Mente del agua: " + att.flags().getEarnedMind());
        var kaio = master(helper, com.hmc.zenkai.registry.ModEntities.KAIO).service("joke");
        for (int i = 0; i < 200; i++) kaio.claim(sp);
        helper.assertTrue(att.flags().getEarnedMind() == 15, "Los chistes dan su Mente una vez: " + att.flags().getEarnedMind());
        helper.succeed();
    }

    /** La prueba del agua: fallar no gasta nada; atrapar el frasco y aguantar los latidos cumple el servicio. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void korinTrialNeedsBothPhases(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        att.setBody(att.getBodyMax());
        var korin = master(helper, com.hmc.zenkai.registry.ModEntities.KORIN);
        sp.moveTo(korin.getX() + 1, korin.getY(), korin.getZ());
        var water = korin.service("divine_water");

        helper.assertTrue(MasterScenes.claim(korin, sp, water) && korin.scene().trial != null, "Empieza la prueba");
        var trial = korin.scene().trial;
        for (int i = 0; i < 600 && korin.scene() != null; i++) MasterScenes.tick(korin, korin.scene());
        helper.assertTrue(att.getTP() == 0 && water.available(sp), "Sin atraparla no se gasta nada");
        korin.endScene();

        att.setBody(att.getBodyMax());
        MasterScenes.claim(korin, sp, water);
        trial = korin.scene().trial;
        for (int i = 0; i < 2000 && !korin.sceneClip().equals("korin_watch"); i++) {
            MasterScenes.tick(korin, korin.scene());
            if (korin.sceneClip().equals("korin_offer")) trial.grab(korin);
        }
        helper.assertTrue(korin.sceneClip().equals("korin_watch"), "Tres atrapadas y bebe: " + korin.sceneClip());
        trial.pulse(korin, com.hmc.zenkai.feature.master.scene.KorinPulses.COUNT - 1, 2);
        helper.assertTrue(att.getTP() == 0, "No se puede saltar al último latido");
        for (int i = 0; i < 2000 && att.getTP() == 0; i++) {
            MasterScenes.tick(korin, korin.scene());
            trial.pulse(korin, trial.pulsesDone(), 2);
        }
        helper.assertTrue(trial.pulsesDone() == com.hmc.zenkai.feature.master.scene.KorinPulses.GOAL / 2,
                "Los perfectos valen doble: " + trial.pulsesDone());
        helper.assertTrue(att.getTP() > 0 && !water.available(sp), "Superada: da el TP y ya no se repite");
        korin.endScene();
        // Los dos reinicios no se pisan.
        com.hmc.zenkai.feature.master.MasterFavors.mark(sp, "prueba/plazo");
        com.hmc.zenkai.feature.master.MasterFavors.reset(sp, com.hmc.zenkai.feature.master.MasterFavors.Kind.REPEATABLE);
        helper.assertTrue(!water.available(sp) && !com.hmc.zenkai.feature.master.MasterFavors.usedEver(sp, "prueba/plazo"), "Solo lo de plazo");
        com.hmc.zenkai.feature.master.MasterFavors.mark(sp, "prueba/plazo");
        com.hmc.zenkai.feature.master.MasterFavors.reset(sp, com.hmc.zenkai.feature.master.MasterFavors.Kind.ONCE);
        att.setBody(att.getBodyMax());
        helper.assertTrue(water.available(sp) && com.hmc.zenkai.feature.master.MasterFavors.usedEver(sp, "prueba/plazo"), "Solo lo de una vez");
        helper.succeed();
    }

    /** Bills: mejor comida, más puntos; la nueva vale el doble; el cuenco vuelve; una al día. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void billsTastesFood(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        int fish = points(sp, Items.PUFFERFISH), berry = points(sp, Items.SWEET_BERRIES), steak = points(sp, Items.COOKED_BEEF),
                apple = points(sp, Items.ENCHANTED_GOLDEN_APPLE);
        helper.assertTrue(fish == 1 && berry <= steak && steak <= apple && apple == com.hmc.zenkai.config.ServerConfig.billsMaxFoodPoints(),
                "Puntos: " + fish + " " + berry + " " + steak + " " + apple);
        var att = PlayerStatsAttachment.get(sp);
        var offering = master(helper, com.hmc.zenkai.registry.ModEntities.BILLS).service("offering");
        helper.assertTrue(!offering.claim(sp), "Sin comida no");
        hold(sp, new ItemStack(Items.MUSHROOM_STEW));
        int before = att.getTP(), worth = att.tpForPoints(points(sp, Items.MUSHROOM_STEW) * 2);
        helper.assertTrue(offering.claim(sp) && att.getTP() - before == worth, "Nueva: " + (att.getTP() - before) + " / " + worth);
        helper.assertTrue(sp.getInventory().countItem(Items.BOWL) == 1, "Debe devolver el cuenco");
        helper.assertTrue(!MasterFavors.taste(sp, "minecraft:mushroom_stew") && MasterFavors.taste(sp, "minecraft:bread"),
                "Recuerda lo que ya probó");
        hold(sp, new ItemStack(Items.BREAD));
        helper.assertTrue(!offering.claim(sp) && sp.getMainHandItem().getCount() == 1, "Una al día");
        helper.succeed();
    }

    private static int points(ServerPlayer sp, Item item) {
        return MasterGifts.foodPoints(new ItemStack(item).getFoodProperties(sp));
    }

    /** Lo que recuerda MasterFavors sobrevive a guardar y cargar. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void favorsSurviveSaving(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        MasterFavors.taste(sp, "minecraft:apple");
        var access = helper.getLevel().registryAccess();
        CompoundTag saved = MasterFavors.get(sp.server).save(new CompoundTag(), access);
        CompoundTag again = MasterFavors.load(saved, access).save(new CompoundTag(), access);
        helper.assertTrue(saved.equals(again) && saved.getCompound("tasted").contains(sp.getStringUUID()), "Se perdió algo al cargar");
        helper.succeed();
    }

    /** Whis: salva una vez de caer, deja la mitad del Cuerpo y protege un instante. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void whisWardSavesOnce(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        helper.assertTrue(!WhisWard.trySave(sp), "Sin salvavidas no hay nada que gastar");
        helper.assertTrue(master(helper, com.hmc.zenkai.registry.ModEntities.WHIS).service("ward").claim(sp), "Debería darlo");
        clearSpawnInvulnerability(sp);
        att.setBody(1);
        sp.hurt(sp.damageSources().generic(), 100000f);
        helper.assertTrue(!att.flags().isDowned() && !DownedSystem.hasPendingOutrightKill(sp)
                && att.getBody() == Math.round(att.getBodyMax() * WhisWard.BODY_FRACTION), "Cuerpo: " + att.getBody());
        helper.assertTrue(WhisWard.ticksLeft(att, sp.level().getGameTime()) == 0, "Se gasta");
        int kept = att.getBody();
        sp.invulnerableTime = 0;
        sp.hurt(sp.damageSources().generic(), 100000f);
        helper.assertTrue(att.getBody() == kept, "Recién salvado no recibe daño");
        helper.assertTrue(!WhisWard.trySave(sp), "Solo una vez");
        helper.succeed();
    }

    /** Goku: sin muerte o en el Otro Mundo se bloquea; el vacío no tiene dónde pisar; con suelo te deja encima. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void gokuTakesYouToYourDeath(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var service = master(helper, com.hmc.zenkai.registry.ModEntities.GOKU).service("last_death");
        sp.setLastDeathLocation(Optional.empty());
        helper.assertTrue(!service.available(sp), "Sin muertes no");
        sp.setLastDeathLocation(Optional.of(GlobalPos.of(ModDimensions.OTHERWORLD_LEVEL, BlockPos.ZERO)));
        helper.assertTrue(!service.available(sp), "Al Otro Mundo no");
        BlockPos floor = new BlockPos(1, 1, 1);
        helper.setBlock(floor, Blocks.STONE);
        BlockPos death = helper.absolutePos(floor.above());
        BlockPos spot = LastDeath.landing(helper.getLevel(), death);
        helper.assertTrue(death.equals(spot), "Aterriza en " + spot + " y no en " + death);
        helper.setBlock(floor, Blocks.MAGMA_BLOCK);
        helper.assertTrue(!death.equals(LastDeath.landing(helper.getLevel(), death)), "Encima del magma no");
        helper.setBlock(floor, Blocks.STONE);
        sp.setLastDeathLocation(Optional.of(GlobalPos.of(helper.getLevel().dimension(), death)));
        helper.assertTrue(service.claim(sp) && sp.blockPosition().equals(death), "Está en " + sp.blockPosition());
        helper.assertTrue(!service.claim(sp), "Una vez al día");
        helper.succeed();
    }

    /** Tori-Bot y Kami: sin nada que arreglar no se gastan; Kami llega también a lo puesto y deja el resto de encantamientos. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void toribotAndKamiFixItems(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var redraw = master(helper, com.hmc.zenkai.registry.ModEntities.TORIBOT).service("redraw");
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        hold(sp, pick);
        helper.assertTrue(!redraw.claim(sp), "Sin daño no");
        pick.setDamageValue(100);
        helper.assertTrue(redraw.claim(sp) && !pick.isDamaged(), "Debería repararlo");
        pick.setDamageValue(100);
        helper.assertTrue(!redraw.claim(sp), "Una vez por semana");

        var purify = master(helper, com.hmc.zenkai.registry.ModEntities.KAMI).service("purify");
        helper.assertTrue(!purify.claim(sp), "Sin maldición no");
        var ench = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        ItemStack helmet = new ItemStack(Items.IRON_HELMET);
        helmet.enchant(ench.getOrThrow(Enchantments.BINDING_CURSE), 1);
        helmet.enchant(ench.getOrThrow(Enchantments.PROTECTION), 2);
        sp.setItemSlot(EquipmentSlot.HEAD, helmet);
        int alignment = PlayerStatsAttachment.get(sp).getAlignment();
        helper.assertTrue(purify.claim(sp) && !ItemFavors.isCursed(helmet), "Debería quitarla de lo puesto");
        helper.assertTrue(helmet.getEnchantmentLevel(ench.getOrThrow(Enchantments.PROTECTION)) == 2, "Protección debe quedarse");
        helper.assertTrue(PlayerStatsAttachment.get(sp).getAlignment() > alignment, "Sube el alineamiento");
        helper.succeed();
    }

    /** Freezer: nada para quien no es de los suyos; al miembro le arregla el scouter y le presta una escolta que se guarda bien. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void friezaServesHisArmy(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var at = helper.absolutePos(new BlockPos(1, 2, 1));
        sp.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        var freezer = master(helper, com.hmc.zenkai.registry.ModEntities.FREEZER);
        ItemStack scouter = new ItemStack(ModItems.SCOUTER.get());
        scouter.set(com.hmc.zenkai.registry.ModDataComponents.SCOUTER_BROKEN.get(), true);
        hold(sp, scouter);
        helper.assertTrue(ScouterStacks.isBroken(scouter), "El de la prueba debe estar roto");
        helper.assertTrue(!freezer.service("scouter_repair").claim(sp) && !freezer.service("escort").claim(sp), "Solo para los suyos");
        PlayerStatsAttachment.get(sp).setFriezaForce(true);
        helper.assertTrue(freezer.service("scouter_repair").claim(sp) && !ScouterStacks.isBroken(scouter), "Debería arreglarlo");
        helper.assertTrue(!freezer.service("scouter_repair").claim(sp), "Sin avería no");
        helper.assertTrue(freezer.service("escort").claim(sp) && !freezer.service("escort").claim(sp), "Una escolta al día");
        var escort = helper.getLevel().getEntitiesOfClass(FriezaForceEntity.class, sp.getBoundingBox().inflate(12), FriezaForceEntity::isEscort);
        helper.assertTrue(escort.size() == 2, "Soldados: " + escort.size());
        FriezaForceEntity soldier = escort.getFirst();
        helper.assertTrue(!soldier.canAttack(sp) && !soldier.hurt(sp.damageSources().playerAttack(sp), 5f), "Ni atacan a su protegido ni él a ellos");
        CompoundTag tag = soldier.saveWithoutId(new CompoundTag());
        helper.assertTrue(tag.hasUUID("EscortOf") && tag.getLong("EscortUntil") > helper.getLevel().getGameTime(), "La escolta se guarda");
        escort.forEach(FriezaForceEntity::discard);
        helper.succeed();
    }

    /** Maestro en el mundo con el jugador delante, listo para una escena. */
    private static ZenkaiMasterEntity onStage(GameTestHelper helper, ServerPlayer sp, Supplier<? extends EntityType<?>> type) {
        var at = helper.absolutePos(new BlockPos(1, 2, 1));
        sp.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 2.5);
        var m = master(helper, type);
        m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        helper.getLevel().addFreshEntity(m);
        return m;
    }

    private static ItemChoiceService offering(ZenkaiMasterEntity bills) { return (ItemChoiceService) bills.service("offering"); }

    /** El premio llega al acabar la escena, no antes; mientras tanto nadie toca al maestro y la comida no está duplicada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void sceneRewardsAtTheEnd(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var bills = onStage(helper, sp, com.hmc.zenkai.registry.ModEntities.BILLS);
        var att = PlayerStatsAttachment.get(sp);
        int before = att.getTP();
        sp.getInventory().setItem(3, new ItemStack(Items.COOKED_BEEF, 2));
        helper.assertTrue(MasterScenes.use(bills, sp, offering(bills), 3, ""), "Debe empezar la escena");
        helper.assertTrue(sp.getInventory().countItem(Items.COOKED_BEEF) == 1 && att.getTP() == before, "Entrega una y aún no cobra");
        helper.assertTrue(bills.refuseWhileActing(sp) && bills.skipAttackInteraction(sp) && !bills.isAttackable() && !bills.canBeLeashed(),
                "Ocupado: ni clic derecho ni izquierdo");
        helper.succeedWhen(() -> {
            helper.assertTrue(!bills.isActing(), "Sigue actuando");
            helper.assertTrue(att.getTP() > before && sp.getInventory().countItem(Items.COOKED_BEEF) == 1, "Cobra al terminar");
            helper.assertTrue(!MasterFavors.isHolding(sp), "Nada guardado");
            bills.discard();
        });
    }

    /** Los regalos de una sola vez también esperan a su escena, y no se repiten. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void onceGiftArrivesAfterTheScene(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var roshi = onStage(helper, sp, com.hmc.zenkai.registry.ModEntities.ROSHI);
        var shell = com.hmc.zenkai.registry.ModItems.WEIGHTED_TURTLE_SHELL.get();
        helper.assertTrue(MasterScenes.claim(roshi, sp, roshi.service("shell")) && roshi.isActing(), "Debe empezar la escena");
        helper.assertTrue(sp.getInventory().countItem(shell) == 0 && roshi.service("shell").available(sp), "Aún no lo da ni lo gasta");
        helper.succeedWhen(() -> {
            helper.assertTrue(!roshi.isActing(), "Sigue actuando");
            helper.assertTrue(sp.getInventory().countItem(shell) == 1 && !roshi.service("shell").available(sp), "Lo da una vez");
            roshi.discard();
        });
    }

    private static boolean feat(ServerPlayer sp, String advancement, String criterion) {
        var holder = sp.server.getAdvancements().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, advancement));
        if (holder == null) throw new IllegalStateException("Falta el logro " + advancement);
        var progress = sp.getAdvancements().getOrStartProgress(holder).getCriterion(criterion);
        if (progress == null) throw new IllegalStateException("Falta el criterio " + criterion + " de " + advancement);
        return progress.isDone();
    }

    /** Cada maestro con servicios cuenta para «De todos se aprende»; entrenar con una pesa, solo esa pesa. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void masterFeats(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var babidi = onStage(helper, sp, com.hmc.zenkai.registry.ModEntities.BABIDI);
        PlayerStatsAttachment.get(sp).setAlignment(-100);
        MasterScenes.claim(babidi, sp, babidi.service("mark"));
        helper.assertTrue(!feat(sp, "all_masters", "babidi"), "Aún no: la escena no ha llegado al conjuro");
        for (int i = 0; i < 70 && babidi.scene() != null; i++) MasterScenes.tick(babidi, babidi.scene());
        helper.assertTrue(feat(sp, "all_masters", "babidi") && feat(sp, "water_and_mark", "mark") && !feat(sp, "water_and_mark", "water"),
                "La marca cuenta para los dos logros");
        babidi.discard();
        sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(com.hmc.zenkai.registry.ModItems.WEIGHTED_TURTLE_SHELL.get()));
        com.hmc.zenkai.feature.training.TrainingHooks.grantFromAddon(sp, 1000);
        helper.assertTrue(feat(sp, "all_weights", "weighted_turtle_shell") && !feat(sp, "all_weights", "weighted_cape"), "Solo la pesa puesta");
        helper.assertTrue(!feat(sp, "gravity_100", "train"), "Sin cámara no hay ×100");
        helper.succeed();
    }

    /** El jefe cae con la escolta al lado: cuenta; sin ella, no. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void escortBossFeat(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        for (boolean escorted : new boolean[]{false, true}) {
            if (escorted) com.hmc.zenkai.content.entity.namek.FriezaForceEntity.sendEscort(sp);
            var boss = net.minecraft.world.entity.EntityType.ELDER_GUARDIAN.create(helper.getLevel());
            boss.moveTo(sp.position());
            helper.getLevel().addFreshEntity(boss);
            boss.setLastHurtByPlayer(sp);
            boss.die(helper.getLevel().damageSources().playerAttack(sp));
            boss.discard();
            helper.assertTrue(feat(sp, "escort_boss", "boss") == escorted, "Con escolta: " + escorted);
        }
        helper.getLevel().getEntitiesOfClass(com.hmc.zenkai.content.entity.namek.FriezaForceEntity.class,
                sp.getBoundingBox().inflate(32)).forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    /** Irse, o que el maestro desaparezca, devuelve lo entregado y no gasta el día. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void sceneLeftRefunds(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var bills = onStage(helper, sp, com.hmc.zenkai.registry.ModEntities.BILLS);
        sp.getInventory().setItem(3, new ItemStack(Items.BREAD));
        MasterScenes.use(bills, sp, offering(bills), 3, "");
        bills.discard();
        helper.assertTrue(sp.getInventory().getItem(3).is(Items.BREAD) && !MasterFavors.isHolding(sp), "El pan vuelve a su hueco");
        var again = onStage(helper, sp, com.hmc.zenkai.registry.ModEntities.BILLS);
        MasterScenes.use(again, sp, offering(again), 3, "");
        sp.moveTo(sp.getX() + 40, sp.getY(), sp.getZ());
        helper.succeedWhen(() -> {
            helper.assertTrue(!again.isActing() && sp.getInventory().countItem(Items.BREAD) == 1, "Al alejarse también");
            helper.assertTrue(offering(again).available(sp), "Y no gasta el día");
            again.discard();
        });
    }

    /** El clic de la pantalla: empieza la escena, un segundo jugador no puede colarse y el plazo se gasta una sola vez. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void sceneFromThePacket(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var other = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var guru = onStage(helper, sp, com.hmc.zenkai.registry.ModEntities.GURU);
        other.moveTo(sp.getX() + 1, sp.getY(), sp.getZ());
        var click = new com.hmc.zenkai.network.MasterServicePacket(guru.masterId(), guru.getId(), "harvest");
        for (var player : java.util.List.of(sp, other, sp)) {
            var ctx = ZenkaiGameTestHelpers.fakeCtx(player);
            ZenkaiGameTestHelpers.invokeHandler(() -> com.hmc.zenkai.network.MasterServicePacket.handle(click, ctx));
        }
        helper.assertTrue(guru.isActing() && guru.scene().player == sp, "Atiende al primero");
        helper.assertTrue(guru.service("harvest").available(sp), "El plazo no se gasta al empezar");
        helper.succeedWhen(() -> {
            helper.assertTrue(!guru.isActing(), "Sigue actuando");
            helper.assertTrue(!guru.service("harvest").available(sp) && guru.service("harvest").available(other), "Solo cobró el primero");
            guru.discard();
        });
    }

    /** Un error a media escena la corta: ni se queda ocupado ni tumba el servidor. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 150)
    public static void brokenSceneEnds(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var whis = onStage(helper, sp, com.hmc.zenkai.registry.ModEntities.WHIS);
        MasterScenes.play(whis, sp, MasterScene.WHIS_WARD, ItemStack.EMPTY, p -> { throw new IllegalStateException("a propósito"); }, p -> {});
        helper.succeedWhen(() -> {
            helper.assertTrue(!whis.isActing(), "Sigue ocupado");
            whis.discard();
        });
    }

    /** En este mundo no hay aldeas que encontrar (la búsqueda de vanilla lo paraba 53 s): Kaio se rinde solo y sin nota. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 1400)
    public static void kaioGivesUp(GameTestHelper helper) {
        var level = helper.getLevel();
        var id = net.minecraft.resources.ResourceLocation.parse("minecraft:village_plains");
        var village = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
                .getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, id));
        var search = new KaioStructures.Search(level, village, helper.absolutePos(BlockPos.ZERO), id, -1);
        boolean[] done = new boolean[1];
        long[] worst = new long[1];
        helper.onEachTick(() -> {
            if (done[0]) return;
            long t0 = System.nanoTime();
            done[0] = search.advance();
            worst[0] = Math.max(worst[0], System.nanoTime() - t0);
            if (!done[0]) return;
            Zenkai.LOGGER.info("Kaio se rinde: tick {}, el peor de {} ms", helper.getTick(), worst[0] / 1_000_000);
            helper.assertTrue(search.found() == null, "No debería encontrar nada");
            helper.succeed();
        });
    }

    /** Vetos de Kaio: un id entero o un mod completo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kaioBannedStructures(GameTestHelper helper) {
        var id = net.minecraft.resources.ResourceLocation.parse("minecraft:mansion");
        helper.assertTrue(KaioStructures.isBanned(id, java.util.List.of(" minecraft:mansion ")), "Id entero");
        helper.assertTrue(KaioStructures.isBanned(id, java.util.List.of("minecraft:*")), "Mod completo");
        helper.assertTrue(!KaioStructures.isBanned(id, java.util.List.of("mine:*", "minecraft:mans", "")), "Nada más");
        helper.succeed();
    }

    /** Leche: fatiga a cero. Frasco: pega más, no se cura por ninguna vía y la leche de vaca no lo quita. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 60)
    public static void milkAndPrideFlask(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        helper.assertTrue(master(helper, com.hmc.zenkai.registry.ModEntities.ROSHI).service("milk").claim(sp)
                && sp.getInventory().countItem(ModItems.TURTLE_MILK.get()) == 1, "Roshi da la leche");
        helper.assertTrue(master(helper, com.hmc.zenkai.registry.ModEntities.VEGETA).service("pride").claim(sp)
                && sp.getInventory().countItem(ModItems.PRIDE_FLASK.get()) == 1, "Vegeta da el frasco");
        var training = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        for (var cat : TrainingCategory.values()) training.setFatigue(cat, 5);
        ItemStack bottle = drink(helper, sp, ModItems.TURTLE_MILK.get());
        helper.assertTrue(bottle.is(Items.GLASS_BOTTLE) && sp.hasEffect(ModEffects.TURTLE_REST), "Deja la botella y el descanso");
        for (var cat : TrainingCategory.values()) helper.assertTrue(training.getFatigue(cat) == 0, "Fatiga de " + cat);

        drink(helper, sp, ModItems.PRIDE_FLASK.get());
        helper.assertTrue(com.hmc.zenkai.feature.mastery.MasteryEffects.formBonuses(sp).stream().anyMatch(b ->
                b.source() == com.hmc.zenkai.feature.mastery.MasteryEffects.Source.PRIDE && b.value() == SaiyanPrideEffect.STAT_MULT), "Sube el multiplicador");
        helper.assertTrue(SaiyanPrideEffect.damageFactor(sp) == 1f, "Con raza no se cuenta dos veces");
        helper.assertTrue(!sp.getEffect(ModEffects.SAIYAN_PRIDE).isVisible(), "Sin partículas");
        sp.removeEffectsCuredBy(net.neoforged.neoforge.common.EffectCures.MILK);
        helper.assertTrue(SaiyanPrideEffect.active(sp) && !sp.hasEffect(ModEffects.TURTLE_REST), "El cubo de leche no quita el orgullo");
        // La bandera la pone el tick del jugador; se fija a mano porque el de prueba no siempre recibe ticks.
        att.pools().setHealLocked(true);
        int max = att.getBodyMax();
        att.setBody(max / 2);
        att.addBody(max);
        helper.assertTrue(att.getBody() == max / 2, "No debe curarse: " + att.getBody());
        att.addBody(-1);
        helper.assertTrue(att.getBody() == max / 2 - 1, "El daño sí entra");
        att.setBody(0);
        att.addBody(max);
        helper.assertTrue(att.getBody() > 0 && att.getBody() <= Math.max(1, Math.round(max * 0.2)), "Un senzu levanta, no cura entero");
        att.pools().setHealLocked(false);
        att.addBody(max);
        helper.assertTrue(att.getBody() == max, "Al acabar vuelve a curarse");
        helper.succeed();
    }

    /** La poción de la cosecha se prepara con la flor; la de Gurú no sale de ninguna mezcla. La flor abonada suelta otra. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void harvestPotionAndFlower(GameTestHelper helper) {
        var brewing = helper.getLevel().potionBrewing();
        ItemStack awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        ItemStack harvest = brewing.mix(new ItemStack(ModBlocks.AJISA_FLOWER.get()), awkward);
        helper.assertTrue(is(harvest, ModPotions.HARVEST), "Flor de Ajisa: " + harvest);
        helper.assertTrue(is(brewing.mix(new ItemStack(Items.REDSTONE), harvest), ModPotions.LONG_HARVEST), "Redstone");
        ItemStack strong = brewing.mix(new ItemStack(Items.GLOWSTONE_DUST), harvest);
        helper.assertTrue(is(strong, ModPotions.STRONG_HARVEST), "Piedra luminosa");
        helper.assertTrue(is(brewing.mix(new ItemStack(Items.GLOWSTONE_DUST), strong), ModPotions.STRONG_HARVEST), "De II no pasa");

        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos.below(), Blocks.GRASS_BLOCK);
        helper.setBlock(pos, ModBlocks.AJISA_FLOWER.get());
        var level = helper.getLevel();
        ((AjisaFlowerBlock) ModBlocks.AJISA_FLOWER.get()).performBonemeal(level, level.random, helper.absolutePos(pos),
                level.getBlockState(helper.absolutePos(pos)));
        helper.assertItemEntityPresent(ModBlocks.AJISA_FLOWER.get().asItem(), pos, 2);
        helper.succeed();
    }

    private static boolean is(ItemStack stack, net.minecraft.core.Holder<net.minecraft.world.item.alchemy.Potion> potion) {
        var contents = stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        return contents != null && contents.is(potion);
    }

    /** Kaio: nunca enseña las esferas, y lo que no existe ni se busca ni gasta la semana. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kaioHidesDragonBalls(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var travel = com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment.get(sp);
        helper.assertTrue(KaioStructures.realms(sp).isEmpty() == !travel.hasVisitedDimension(net.minecraft.world.level.Level.OVERWORLD),
                "Sin visitar nada, Kaio no ofrece nada");
        travel.markDimensionVisited(net.minecraft.world.level.Level.OVERWORLD);
        var realms = KaioStructures.realms(sp);
        helper.assertTrue(realms.stream().noneMatch(r -> r.dimension().getPath().equals("the_nether")), "El Nether aún no lo ha pisado");
        helper.assertTrue(!KaioStructures.request(sp, -1, ResourceLocation.withDefaultNamespace("the_nether"),
                ResourceLocation.withDefaultNamespace("fortress")), "Ni pidiéndola a mano");
        travel.markDimensionVisited(net.minecraft.world.level.Level.NETHER);
        helper.assertTrue(sp.server.getLevel(net.minecraft.world.level.Level.NETHER) == null
                || KaioStructures.realms(sp).stream().anyMatch(r -> r.dimension().getPath().equals("the_nether")), "Pisado el Nether, ya lo ofrece");
        for (var realm : realms) {
            helper.assertTrue(!realm.structures().isEmpty(), "Dimensión vacía: " + realm.dimension());
            for (var id : realm.structures()) helper.assertTrue(!id.getPath().contains("ball"), "No debería salir " + id);
        }
        var overworld = ResourceLocation.withDefaultNamespace("overworld");
        helper.assertTrue(!KaioStructures.request(sp, -1, overworld, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "dragon_ball_1")),
                "Un cliente no puede pedir una esfera a mano");
        helper.assertTrue(!KaioStructures.request(sp, -1, ResourceLocation.withDefaultNamespace("nope"), overworld), "Dimensión falsa");
        helper.assertTrue(KaioStructures.lock(sp) == null, "Fallar no gasta la semana");
        // El mundo de los gametests se crea sin estructuras: debe contestar al instante, sin nota y sin gastar la semana.
        var village = ResourceLocation.withDefaultNamespace("village_plains");
        helper.assertTrue(realms.stream().anyMatch(r -> r.dimension().equals(overworld) && r.structures().contains(village)),
                "Debería ofrecer la aldea: " + realms);
        helper.assertTrue(!sp.server.getWorldData().worldGenOptions().generateStructures(), "Este mundo no debería tener estructuras");
        helper.assertTrue(!KaioStructures.request(sp, -1, overworld, village) && KaioStructures.lock(sp) == null
                && sp.getInventory().countItem(ModItems.KAIO_NOTE.get()) == 0, "Sin estructuras no hay nota ni gasto");
        helper.succeed();
    }

    /** Repasar: cualquiera ve y recoge lo apuntado en el mundo, con el nombre de quien lo pidió, sin gastar nada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kaioRecall(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var overworld = ResourceLocation.withDefaultNamespace("overworld");
        var village = ResourceLocation.withDefaultNamespace("village_plains");
        var other = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        MasterFavors.reset(sp, true);
        MasterFavors.reveal(sp, overworld + "|" + village, new BlockPos(120, 0, -40).asLong());
        var notes = KaioStructures.revealedNotes(sp.server).stream().filter(n -> n.x() == 120 && n.z() == -40).toList();
        helper.assertTrue(notes.size() == 1 && notes.get(0).x() == 120 && notes.get(0).z() == -40
                && notes.get(0).requester().equals(sp.getGameProfile().getName()), "Debería listarla: " + notes);
        helper.assertTrue(KaioStructures.recallLock(other) == null, "Quien no pidió nada también la ve");
        helper.assertTrue(!KaioStructures.recall(other, overworld, village, 1, 1), "Una posición inventada no");
        helper.assertTrue(KaioStructures.recall(other, overworld, village, 120, -40)
                && KaioStructures.recall(other, overworld, village, 120, -40), "Gratis y repetible");
        helper.assertTrue(other.getInventory().countItem(ModItems.KAIO_NOTE.get()) > 0 && KaioStructures.lock(other) == null,
                "Da la nota sin gastar la semana");
        helper.succeed();
    }

    /** /zenkai reset services: libres otra vez los diarios, los de una sola vez y las semillas; las comidas de Bills, solo con el completo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void resetServices(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        MasterFavors.mark(sp, "test/daily");
        MasterFavors.taste(sp, "minecraft:apple");
        var korin = com.hmc.zenkai.feature.master.KorinSenzuData.get(sp.server);
        korin.claim(sp.server, sp.getUUID(), 2);
        korin.claimCloud(sp.server, sp.getUUID());
        MasterFavors.reset(sp, false);
        helper.assertTrue(!MasterFavors.usedEver(sp, "test/daily") && MasterFavors.daysLeft(sp, "test/daily", 7) == 0, "Servicio libre");
        helper.assertTrue(korin.remaining(sp.server, sp.getUUID()) == com.hmc.zenkai.feature.master.KorinSenzuData.dailyLimit()
                && !korin.hasCloudToday(sp.server, sp.getUUID()), "Semillas y nube de Karin");
        helper.assertTrue(!MasterFavors.taste(sp, "minecraft:apple"), "Bills recuerda la manzana");
        MasterFavors.reset(sp, true);
        helper.assertTrue(MasterFavors.taste(sp, "minecraft:apple"), "Con el completo, la olvida");
        for (String name : java.util.List.of("services", "shenlong", "summon")) {
            var node = sp.server.getCommands().getDispatcher().getRoot().getChild("zenkai").getChild("reset").getChild(name);
            helper.assertTrue(node != null && node.getCommand() != null, "Falta /zenkai reset " + name);
        }
        helper.succeed();
    }
}
