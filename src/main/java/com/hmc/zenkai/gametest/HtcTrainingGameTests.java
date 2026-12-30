package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.RefillChestBlock;
import com.hmc.zenkai.content.blockentity.RefillChestBlockEntity;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.entity.misc.PracticeTargetEntity;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.master.MasterServiceRules;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.feature.training.ShadowWaves;
import com.hmc.zenkai.feature.training.TargetPractice;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Habitación del Tiempo y entrenamiento en el mundo: despensa, Mr. Popo, oleadas de sombras y tiro al blanco. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public class HtcTrainingGameTests {

    private static final BlockPos POS = new BlockPos(1, 2, 1);

    /** Se llena sola, no deja guardar ni aspirar, no se rellena recién vaciada y sí un día después. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 140)
    public static void pantryRefillsOnlyWhenEmptyAndRested(GameTestHelper helper) {
        helper.setBlock(POS, ModBlocks.REFILL_CHEST.get());
        BlockPos abs = helper.absolutePos(POS);
        ServerLevel level = helper.getLevel();
        RefillChestBlockEntity chest = (RefillChestBlockEntity) level.getBlockEntity(abs);
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(chest != null && !chest.isEmpty(), "Debe llenarse sola");
            helper.assertBlockProperty(POS, RefillChestBlock.FULL, true);
            helper.assertTrue(!chest.canPlaceItem(0, new ItemStack(Items.DIRT)) && !chest.canTakeItem(chest, 0, chest.getItem(0)), "Ni guardar ni aspirar");
            var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
            var menu = chest.createMenu(1, sp.getInventory(), sp);
            helper.assertTrue(menu != null && !menu.getSlot(0).mayPlace(new ItemStack(Items.DIRT)), "Ranura de solo sacar");
            chest.clearContent();
        });
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(chest.isEmpty(), "Recién vaciada no se rellena");
            helper.assertBlockProperty(POS, RefillChestBlock.FULL, false);
            var tag = chest.saveWithoutMetadata(level.registryAccess());
            tag.putLong("last_fill", level.getGameTime() - RefillChestBlockEntity.REFILL_TICKS);
            chest.loadWithComponents(tag, level.registryAccess());
        });
        helper.runAfterDelay(75, () -> {
            helper.assertTrue(!chest.isEmpty(), "Un día después vuelve a llenarse");
            // Guardado en la plantilla desde un mundo con más horas: vacío, no puede esperar a que este mundo lo alcance.
            chest.clearContent();
            var tag = chest.saveWithoutMetadata(level.registryAccess());
            tag.putLong("last_fill", level.getGameTime() + 1_000_000L);
            chest.loadWithComponents(tag, level.registryAccess());
        });
        helper.runAfterDelay(98, () -> {
            helper.assertTrue(!chest.isEmpty(), "Un reloj de otro mundo no lo deja vacío");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void popoServesOneMealADayAndWavesOnlyInTheChamber(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var popo = (ZenkaiMasterEntity) ModEntities.POPO.get().create(level(helper));
        helper.assertTrue(popo != null && popo.serviceEntries(sp).size() == 2, "Dos servicios en su lista");
        helper.assertTrue(MasterServiceRules.VIEW_WAVES.equals(popo.serviceEntries(sp).getFirst().view()), "Las oleadas abren su submenú");
        var meal = popo.service("meal");
        helper.assertTrue(meal.claim(sp) && !meal.available(sp) && !meal.claim(sp), "Un plato al día");
        helper.assertTrue(!sp.getInventory().isEmpty(), "Y llega al inventario");
        var hard = popo.service("waves_hard");
        helper.assertTrue(hard != null && MasterServiceRules.enabled(sp, "popo", hard.id()), "El nivel se resuelve al mismo servicio");
        helper.assertTrue(!hard.claim(sp) && !ShadowWaves.active(sp), "Fuera de la Habitación no hay oleadas");
        helper.succeed();
    }

    private static ServerLevel level(GameTestHelper helper) { return helper.getLevel(); }

    /** Superar una oleada, cobrarla y caer sin morir. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void wavesPayPerWaveAndNeverKill(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerLevel htc = helper.getLevel();   // la dimensión propia no se carga en el servidor de pruebas
        Vec3 center = helper.absoluteVec(new Vec3(1.5, 30, 1.5));
        sp.setNoGravity(true);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setBody(att.getBodyMax());
        int before = att.getTP();
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.begin(sp, ShadowWaves.Level.HARD, center, -1));
        helper.assertTrue(ShadowWaves.active(sp) && sp.position().distanceTo(center) < 1, "Empiezan en el centro");
        helper.assertTrue(!TargetPractice.start(sp, 30, 1.0), "Una sola prueba a la vez");

        run(sp, 120);
        List<ShadowCloneEntity> shadows = shadows(htc, sp);
        helper.assertTrue(shadows.size() == 2, "Dos sombras en la primera, hay " + shadows.size());
        for (ShadowCloneEntity s : shadows) {
            helper.assertTrue(s.getTarget() == sp, "Van a por su dueño");
            s.discard();
        }
        run(sp, 1);
        int afterWave = att.getTP();
        helper.assertTrue(afterWave > before, "La oleada superada paga");

        run(sp, 121);
        helper.assertTrue(shadows(htc, sp).size() == 3, "La segunda trae tres");
        helper.assertTrue(ShadowWaves.knockedOut(sp), "Caer no derriba");
        helper.assertTrue(!ShadowWaves.active(sp) && sp.isAlive() && !att.flags().isDowned() && att.getBody() > 1, "Termina y Popo lo levanta");
        helper.assertTrue(shadows(htc, sp).isEmpty() && att.getTP() == afterWave, "Sin sombras, sin premio final y con lo ganado");
        helper.succeed();
    }

    /** Las sombras miden lo que puedes liberar (50 % sin Ki Control) y las que ya están fuera suben contigo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void shadowsMatchReleasablePowerAndKeepUp(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 center = helper.absoluteVec(new Vec3(1.5, 30, 1.5));
        sp.setNoGravity(true);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 1000);
        att.setBody(att.getBodyMax());
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.begin(sp, ShadowWaves.Level.HARD, center, -1));
        run(sp, 120);
        ShadowCloneEntity shadow = shadows(helper.getLevel(), sp).get(0);
        var stats = shadow.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.ENTITY_STATS.get());
        int before = stats.getBodyMax();
        double full = com.hmc.zenkai.feature.combat.entity.BossFight.fullStrength(sp) * 0.25;
        helper.assertTrue(stats.getPowerLevel() < full, "La sombra del 25 % no se mide contra el 100 % sin Ki Control");
        stats.addBody(-before / 2);
        for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 4000);
        run(sp, 10);
        helper.assertTrue(stats.getBodyMax() > before * 2, "Sube con su dueño: " + before + " -> " + stats.getBodyMax());
        double left = stats.getBody() / (double) stats.getBodyMax();
        helper.assertTrue(Math.abs(left - 0.5) < 0.05, "Y conserva su % de vida: " + left);
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.finish(sp, ShadowWaves.Outcome.LEFT));
        helper.succeed();
    }

    /** Transformado se cobra más, pero como en los jefes: ni de lejos lo que multiplica la forma. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void wavesPayTheFormLikeBosses(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 1000);
        int plain = ShadowWaves.potential(sp, ShadowWaves.Level.HARD);
        double old = att.getStatMultiplier();
        att.setStatMultiplier(16.0);
        int formed = ShadowWaves.potential(sp, ShadowWaves.Level.HARD);
        att.setStatMultiplier(old);
        helper.assertTrue(formed > plain && formed <= plain * com.hmc.zenkai.feature.combat.entity.BossFight.FORM_REWARD_MAX,
                "En base " + plain + ", con x16 " + formed);
        helper.succeed();
    }

    /** La oleada se paga con la forma en la que se termina, aunque se empezara en base. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void wavePaysTheFinishingForm(GameTestHelper helper) {
        int plain = firstWaveTp(helper, 1.0), formed = firstWaveTp(helper, 16.0);
        helper.assertTrue(formed > plain, "Acabando transformado " + formed + " frente a " + plain);
        helper.succeed();
    }

    private static int firstWaveTp(GameTestHelper helper, double finishingForm) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setNoGravity(true);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 1000);
        att.setBody(att.getBodyMax());
        int before = att.getTP();
        Vec3 center = helper.absoluteVec(new Vec3(1.5, 30, 1.5));
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.begin(sp, ShadowWaves.Level.HARD, center, -1));
        run(sp, 120);
        double old = att.getStatMultiplier();
        att.setStatMultiplier(finishingForm);
        shadows(helper.getLevel(), sp).forEach(ShadowCloneEntity::discard);
        run(sp, 1);
        att.setStatMultiplier(old);
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.finish(sp, ShadowWaves.Outcome.LEFT));
        return att.getTP() - before;
    }

    /** Salirse da tiempo a volver, subir no es salirse, y solo agotar la cuenta termina la prueba. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void leavingTheArenaGivesTimeToReturn(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 center = helper.absoluteVec(new Vec3(1.5, 30, 1.5));
        sp.setNoGravity(true);
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.begin(sp, ShadowWaves.Level.SOFT, center, -1));
        sp.setPos(center.add(0, 90, 0));
        run(sp, 60);
        sp.setPos(center.add(ShadowWaves.RADIUS + 5, 0, 0));
        run(sp, 110);
        helper.assertTrue(ShadowWaves.active(sp), "Más de cinco segundos fuera y sigue en pie");
        sp.setPos(center);
        run(sp, 1);
        sp.setPos(center.add(0, 0, ShadowWaves.RADIUS + 5));
        run(sp, 150);
        helper.assertTrue(ShadowWaves.active(sp), "Volver pone la cuenta a cero");
        run(sp, 20);
        helper.assertTrue(!ShadowWaves.active(sp) && shadows(helper.getLevel(), sp).isEmpty(), "Agotada la cuenta, termina y recoge");
        helper.succeed();
    }

    /** Las ocho despensas de la casa, en la plantilla que se coloca. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void houseTemplateCarriesThePantries(GameTestHelper helper) {
        var template = helper.getLevel().getStructureManager().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "htc"));
        helper.assertTrue(template.isPresent(), "Existe la plantilla");
        var chests = template.get().filterBlocks(BlockPos.ZERO, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(),
                ModBlocks.REFILL_CHEST.get());
        helper.assertTrue(chests.size() == 8, "Ocho despensas, hay " + chests.size());
        helper.assertTrue(chests.stream().allMatch(c -> c.nbt() != null && c.nbt().getBoolean("per_player")), "Con comida aparte para cada jugador");
        helper.succeed();
    }

    private static void run(ServerPlayer sp, int ticks) {
        for (int i = 0; i < ticks; i++) ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.tick(sp));
    }

    private static List<ShadowCloneEntity> shadows(ServerLevel level, ServerPlayer sp) {
        // En alto sin límite: nacen sobre el terreno, y una prueba vecina puede haber construido muy arriba en esa columna.
        return level.getEntitiesOfClass(ShadowCloneEntity.class, new AABB(sp.blockPosition()).inflate(60, 400, 60),
                s -> s.isAlive() && s.getTags().contains(ShadowWaves.TAG) && sp.getUUID().equals(s.getOwnerId()));
    }

    /** Sale una diana a la vista, el disparo solo la ve a ella, acertar devuelve el ki una vez y la ronda paga. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void targetsPopRefundAndPay(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerLevel level = helper.getLevel();
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        Vec3 at = helper.absoluteVec(new Vec3(1, 40, 1));   // en alto: nada de las pruebas vecinas tapa la vista
        sp.setNoGravity(true);
        sp.moveTo(at.x, at.y, at.z, 0f, 0f);
        att.addEnergy(att.getEnergyMax());
        for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 1000);   // con poco poder, unos segundos redondean a 0 TP
        att.addEnergy(att.getEnergyMax());
        helper.assertTrue(TargetPractice.whyNot(sp) != null, "Sin técnica de ki no se puede");
        var type = KiTechniqueType.BLAST;
        att.techniques().unlock(type);
        att.techniques().addSlot(new com.hmc.zenkai.feature.technique.KiTechnique("", type, 0x66CCFF, 1, TechniqueEffect.values()[0]));
        var why = TargetPractice.whyNot(sp);
        helper.assertTrue(why == null, "No deja empezar: " + why);
        helper.assertTrue(TargetPractice.start(sp, 30, 1.0), "Empieza");

        PracticeTargetEntity target = null;
        for (int i = 0; i < 400 && target == null; i++) {
            ZenkaiGameTestHelpers.invokeHandler(() -> TargetPractice.tick(sp));
            target = level.getEntitiesOfClass(PracticeTargetEntity.class, new AABB(sp.blockPosition()).inflate(30),
                    t -> !t.isAlly() && TargetPractice.owns(sp, t)).stream().findFirst().orElse(null);
        }
        helper.assertTrue(target != null, "Sale una diana");
        PracticeTargetEntity hit = target;
        att.addEnergy(-att.getEnergyMax() / 2);
        int ki = att.getEnergy(), tp = att.getTP(), cost = Math.max(1, att.getEnergyMax() / 10);
        TargetPractice.onKiPaid(sp, cost);
        KiProjectileEntity shot = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), level);
        shot.setOwner(sp);
        helper.assertTrue(TargetPractice.isPracticeShot(shot), "Es un disparo de práctica");
        TargetPractice.onKiPaid(sp, 0);   // el siguiente ya ha salido: no le quita el gasto a este
        ZenkaiGameTestHelpers.invokeHandler(() -> TargetPractice.onHit(shot, hit));
        helper.assertTrue(hit.isRemoved(), "La revienta");
        helper.assertTrue(att.getEnergy() == ki + cost, "Devuelve el ki: " + ki + " + " + cost + " y hay " + att.getEnergy());
        for (int i = 0; i < 40; i++) ZenkaiGameTestHelpers.invokeHandler(() -> TargetPractice.tick(sp));   // que haya tiempo que pagar
        ZenkaiGameTestHelpers.invokeHandler(() -> TargetPractice.finish(sp, null));
        helper.assertTrue(!TargetPractice.active(sp) && att.getTP() > tp, "Terminar antes paga lo hecho");
        helper.assertTrue(level.getEntitiesOfClass(PracticeTargetEntity.class, new AABB(sp.blockPosition()).inflate(30), t -> t.isAlive()).isEmpty(), "Y recoge las dianas");
        helper.succeed();
    }

    /** Vuelo real: el proyectil atraviesa a un mob sin herirlo, revienta la diana de detrás y no rompe el bloque de al lado. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void aFlyingShotOnlyTouchesItsTarget(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerLevel level = helper.getLevel();
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var type = KiTechniqueType.BLAST;
        att.techniques().unlock(type);
        att.techniques().addSlot(new com.hmc.zenkai.feature.technique.KiTechnique("", type, 0x66CCFF, 1, TechniqueEffect.values()[0]));
        Vec3 at = helper.absoluteVec(new Vec3(1, 40, 1));
        sp.setNoGravity(true);
        sp.moveTo(at.x, at.y, at.z, 0f, 0f);
        att.addEnergy(att.getEnergyMax());
        helper.assertTrue(TargetPractice.start(sp, 60, 0.5), "Empieza");
        PracticeTargetEntity[] target = new PracticeTargetEntity[1];
        for (int i = 0; i < 1000 && target[0] == null; i++) {
            ZenkaiGameTestHelpers.invokeHandler(() -> TargetPractice.tick(sp));
            target[0] = level.getEntitiesOfClass(PracticeTargetEntity.class, new AABB(sp.blockPosition()).inflate(30),
                    t -> !t.isAlly() && TargetPractice.owns(sp, t)).stream().findFirst().orElse(null);
        }
        helper.assertTrue(target[0] != null, "Sale una diana");
        // Quieta y dentro del área de la prueba: donde sale al azar (hasta unos 20 bloques) el chunk puede no procesarse y nada avanza.
        target[0].setup(sp, false, helper.absoluteVec(new Vec3(8, 40, 8)), Vec3.ZERO, 110);
        Vec3 goal = target[0].getBoundingBox().getCenter();
        var zombie = ZenkaiGameTestHelpers.prepare(new net.minecraft.world.entity.monster.Zombie(level));
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.moveTo(goal.x, goal.y - 1, goal.z - 2.5, 0f, 0f);
        level.addFreshEntity(zombie);
        float health = zombie.getHealth();
        BlockPos wall = BlockPos.containing(goal).east(2);
        level.setBlock(wall, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 3);
        level.addFreshEntity(practiceShot(level, sp, goal.add(0, 0, -5), new Vec3(0, 0, 1)));
        helper.succeedWhen(() -> {
            helper.assertTrue(target[0].isRemoved() && target[0].tickCount < 60, "La diana sigue ahí o caducó sola");
            helper.assertTrue(zombie.getHealth() == health, "Hirió al zombi");
            helper.assertTrue(level.getBlockState(wall).is(net.minecraft.world.level.block.Blocks.DIRT), "Rompió un bloque");
            level.removeBlock(wall, false);
            zombie.discard();
            ZenkaiGameTestHelpers.invokeHandler(() -> TargetPractice.finish(sp, null));
        });
    }

    private static KiProjectileEntity practiceShot(ServerLevel sl, ServerPlayer owner, Vec3 at, Vec3 dir) {
        KiProjectileEntity p = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), sl);
        p.setOwner(owner);
        p.configure(owner, KiTechniqueType.BLAST, 0xFFFFFF, 1, 50, 60, TechniqueEffect.NONE);
        p.setPos(at.x, at.y, at.z);
        p.setDeltaMovement(dir.normalize().scale(KiTechniqueType.BLAST.speed()));
        return p;
    }

    /** Cada cofre con su plazo y su tabla, puestos desde el editor; se guardan y el plazo corto no espera al día. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 120)
    public static void eachChestKeepsItsOwnRefillTime(GameTestHelper helper) {
        helper.setBlock(POS, ModBlocks.REFILL_CHEST.get());
        ServerLevel level = helper.getLevel();
        RefillChestBlockEntity chest = (RefillChestBlockEntity) level.getBlockEntity(helper.absolutePos(POS));
        helper.assertTrue(chest.refillTicks() == RefillChestBlockEntity.REFILL_TICKS, "De fábrica, un día");
        var bonus = net.minecraft.world.level.storage.loot.BuiltInLootTables.SPAWN_BONUS_CHEST;
        chest.configure(bonus, 40, false, true);
        helper.assertTrue(!chest.isEmpty(), "Rellenar ahora no espera");
        chest.loadWithComponents(chest.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        helper.assertTrue(chest.refillTicks() == 40 && chest.refillTable() == bonus, "Se guardan plazo y tabla");
        chest.clearContent();
        helper.runAfterDelay(15, () -> helper.assertTrue(chest.isEmpty(), "Antes de su plazo sigue vacío"));
        helper.runAfterDelay(70, () -> {
            helper.assertTrue(!chest.isEmpty(), "Pasado su plazo se rellena");
            helper.succeed();
        });
    }

    /** Botín por jugador: lo que saca uno no lo pierde otro, se guarda con el cofre, y cápsulas y Lootr lo dejan en paz. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void personalLootIsPerPlayer(GameTestHelper helper) {
        helper.setBlock(POS, ModBlocks.REFILL_CHEST.get());
        ServerLevel level = helper.getLevel();
        RefillChestBlockEntity chest = (RefillChestBlockEntity) level.getBlockEntity(helper.absolutePos(POS));
        chest.configure(RefillChestBlockEntity.FOOD, 40, true, true);
        var goku = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var krillin = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        helper.assertTrue(!goku.getUUID().equals(krillin.getUUID()), "Dos jugadores distintos");
        helper.assertTrue(count(chest, goku) > 0, "El primero encuentra botín");
        var menu = chest.createMenu(1, goku.getInventory(), goku);
        for (int i = 0; i < 27; i++) menu.getSlot(i).set(ItemStack.EMPTY);
        helper.assertTrue(count(chest, goku) == 0, "Vaciado, no se rellena en el acto");
        helper.assertTrue(count(chest, krillin) > 0, "El segundo tiene el suyo entero");
        int left = count(chest, krillin);
        chest.loadWithComponents(chest.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        helper.assertTrue(count(chest, goku) == 0 && count(chest, krillin) == left, "Se guarda lo de cada uno");
        helper.assertTrue(chest.isEmpty(), "Nada en el cofre común");
        var state = level.getBlockState(helper.absolutePos(POS));
        helper.assertTrue(state.is(com.hmc.zenkai.registry.ModTags.Blocks.CAPSULE_BLACKLIST_BLOCKS), "Una cápsula podría llevárselo");
        var lootr = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("lootr", "convert/blacklist");
        helper.assertTrue(state.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, lootr)), "Lootr: bloque");
        helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.wrapAsHolder(chest.getType())
                .is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, lootr)), "Lootr: block entity");
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(count(chest, goku) > 0, "Pasado el plazo, el suyo vuelve");
            helper.succeed();
        });
    }

    /** Con botín personal y dos a la vez, la tapa se cierra al irse el último (antes el recuento quedaba en negativo). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void refillChestLidCloses(GameTestHelper helper) {
        helper.setBlock(POS, ModBlocks.REFILL_CHEST.get());
        BlockPos at = helper.absolutePos(POS);
        RefillChestBlockEntity chest = (RefillChestBlockEntity) helper.getLevel().getBlockEntity(at);
        chest.configure(RefillChestBlockEntity.FOOD, 40, true, true);
        var goku = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var krillin = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        for (ServerPlayer sp : List.of(goku, krillin)) {
            sp.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 1.5);
            sp.containerMenu = chest.createMenu(1, sp.getInventory(), sp);
        }
        helper.runAfterDelay(12, () -> {   // ha pasado el recuento periódico
            helper.assertTrue(chest.openers() == 2, "Tras el recuento siguen dos: " + chest.openers());
            goku.containerMenu.removed(goku);
            goku.containerMenu = goku.inventoryMenu;
            krillin.containerMenu.removed(krillin);
            krillin.containerMenu = krillin.inventoryMenu;
            helper.assertTrue(chest.openers() == 0, "Nadie mirando y sigue abierto: " + chest.openers());
            helper.succeed();
        });
    }

    /** Lo mismo que el editor, por comando: tabla, plazo y botín por jugador. Sin decirlo, el botín es común. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refillChestByCommand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(POS);
        var source = level.getServer().createCommandSourceStack().withLevel(level).withSuppressedOutput();
        String set = "setblock " + at.getX() + " " + at.getY() + " " + at.getZ() + " zenkai:refill_chest";
        level.getServer().getCommands().performPrefixedCommand(source, set + "{LootTable:\"minecraft:chests/spawn_bonus_chest\",refill_ticks:600L}");
        helper.assertTrue(level.getBlockEntity(at) instanceof RefillChestBlockEntity c && !c.perPlayer() && c.refillTicks() == 600, "Común de fábrica, con su plazo");
        level.getServer().getCommands().performPrefixedCommand(source, "data merge block " + at.getX() + " " + at.getY() + " " + at.getZ() + " {per_player:true}");
        var chest = (RefillChestBlockEntity) level.getBlockEntity(at);
        helper.assertTrue(chest.perPlayer() && chest.refillTicks() == 600 && chest.refillTable()
                == net.minecraft.world.level.storage.loot.BuiltInLootTables.SPAWN_BONUS_CHEST, "Por jugador, sin perder lo demás");
        helper.assertTrue(count(chest, ZenkaiGameTestHelpers.raceChosenPlayer(helper)) > 0, "Y da botín");
        helper.succeed();
    }

    /** Montones que ve un jugador al abrir el cofre. */
    private static int count(RefillChestBlockEntity chest, ServerPlayer sp) {
        var menu = chest.createMenu(1, sp.getInventory(), sp);
        int n = 0;
        for (int i = 0; i < 27; i++) if (!menu.getSlot(i).getItem().isEmpty()) n++;
        return n;
    }

    /** Cuatro a la vez, cada uno en su lado y lejos de los demás; el quinto espera a que alguien acabe. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void fourArenasAndThenWait(GameTestHelper helper) {
        for (int a = 0; a < ShadowWaves.ARENA_COUNT; a++) for (int b = 0; b < a; b++) {
            double gap = ShadowWaves.arenaCenter(a).distanceTo(ShadowWaves.arenaCenter(b)) - 2 * ShadowWaves.RADIUS;
            helper.assertTrue(gap > 50, "Explanadas " + a + " y " + b + " a " + gap);
        }
        List<ServerPlayer> all = new java.util.ArrayList<>();
        for (int i = 0; i < ShadowWaves.ARENA_COUNT; i++) {
            int arena = ShadowWaves.freeArena();
            helper.assertTrue(arena == i, "Toca la " + i + " y da " + arena);
            var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
            ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.begin(sp, ShadowWaves.Level.SOFT, sp.position(), arena));
            all.add(sp);
        }
        helper.assertTrue(ShadowWaves.freeArena() == -1, "No cabe un quinto");
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.finish(all.get(2), ShadowWaves.Outcome.LEFT));
        helper.assertTrue(ShadowWaves.freeArena() == 2, "Al acabar uno, su sitio queda libre");
        for (var sp : all) ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.finish(sp, ShadowWaves.Outcome.LEFT));
        helper.succeed();
    }

    /** El maestro descansa hacia donde diga su marcador, también tras guardar y cargar. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void masterRestsTowardsItsMarker(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(POS);
        level.setBlock(at, ModBlocks.NPC_MARKER.get().defaultBlockState(), 3);
        var marker = (com.hmc.zenkai.content.blockentity.NpcMarkerBlockEntity) level.getBlockEntity(at);
        marker.applyFrom("zenkai:popo", 90f, 0, 40, 0, -1, 1, 0, 0);
        marker.forceRespawn();
        var found = level.getEntitiesOfClass(com.hmc.zenkai.content.entity.master.PopoEntity.class, new net.minecraft.world.phys.AABB(at).inflate(2, 45, 2));
        helper.assertTrue(found.size() == 1, "El marcador lo crea");
        var copy = ModEntities.POPO.get().create(level);
        var tag = new net.minecraft.nbt.CompoundTag();
        found.get(0).saveWithoutId(tag);
        copy.load(tag);
        copy.setYRot(10f);
        for (int i = 0; i < 10; i++) copy.aiStep();   // se vuelve poco a poco, 10° por tick
        helper.assertTrue(Math.abs(copy.getYRot() - 90f) < 0.1f, "Mira a " + copy.getYRot());
        found.get(0).discard();
        helper.succeed();
    }

    /** Dos juntas se unen: ventana de 54 de solo sacar, luz común, tolva sin efecto y relleno solo cuando las DOS están vacías. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 160)
    public static void doublePantryActsAsOne(GameTestHelper helper) {
        var facing = net.minecraft.world.level.block.ChestBlock.FACING;
        var type = net.minecraft.world.level.block.ChestBlock.TYPE;
        ServerLevel level = helper.getLevel();
        BlockPos a = helper.absolutePos(POS);
        var right = ModBlocks.REFILL_CHEST.get().defaultBlockState().setValue(facing, net.minecraft.core.Direction.SOUTH)
                .setValue(type, net.minecraft.world.level.block.state.properties.ChestType.RIGHT);
        BlockPos b = a.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(right));
        level.setBlock(a, right, 3);
        level.setBlock(b, net.minecraft.world.level.block.Block.updateFromNeighbourShapes(
                ModBlocks.REFILL_CHEST.get().defaultBlockState().setValue(facing, net.minecraft.core.Direction.SOUTH), level, b), 3);
        helper.assertTrue(level.getBlockState(b).getValue(type) == net.minecraft.world.level.block.state.properties.ChestType.LEFT, "Se unen");
        RefillChestBlockEntity one = (RefillChestBlockEntity) level.getBlockEntity(a), two = (RefillChestBlockEntity) level.getBlockEntity(b);
        // Una tabla concreta en una mitad: manda en las dos y en cada relleno.
        var dungeon = net.minecraft.world.level.storage.loot.BuiltInLootTables.SPAWN_BONUS_CHEST;
        var tag = one.saveWithoutMetadata(level.registryAccess());
        tag.putString("LootTable", dungeon.location().toString());
        one.loadWithComponents(tag, level.registryAccess());
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(!one.isEmpty() && one.saveWithoutMetadata(level.registryAccess()).getString("refill_table").equals(dungeon.location().toString()), "Recuerda su tabla");
            var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
            var provider = level.getBlockState(a).getMenuProvider(level, a);
            var menu = provider == null ? null : provider.createMenu(1, sp.getInventory(), sp);
            helper.assertTrue(menu instanceof net.minecraft.world.inventory.ChestMenu c && c.getRowCount() == 6 && !menu.getSlot(53).mayPlace(new ItemStack(Items.DIRT)), "Ventana doble de solo sacar");
            var hopper = net.minecraft.world.level.block.entity.HopperBlockEntity.getContainerAt(level, a);
            helper.assertTrue(hopper == one && !hopper.canTakeItem(hopper, 0, ItemStack.EMPTY), "Una tolva no se la salta por ser doble");
            one.clearContent();
            if (two.isEmpty()) two.setItem(0, new ItemStack(Items.BREAD));
            age(level, one);
            age(level, two);
        });
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(one.isEmpty(), "Con comida en la otra mitad no se rellena");
            helper.assertTrue(level.getBlockState(a).getValue(RefillChestBlock.FULL), "Y el cierre sigue encendido en las dos");
            two.clearContent();
        });
        helper.runAfterDelay(75, () -> {
            helper.assertTrue(!one.isEmpty() && !two.isEmpty(), "Vacías las dos, se rellenan las dos");
            for (RefillChestBlockEntity c : List.of(one, two)) for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                helper.assertTrue(st.isEmpty() || !st.is(Items.COOKED_BEEF), "Con la tabla puesta, no con la comida");
            }
            helper.succeed();
        });
    }

    /** Como si hubiera pasado un día desde su último relleno. */
    private static void age(ServerLevel level, RefillChestBlockEntity chest) {
        var tag = chest.saveWithoutMetadata(level.registryAccess());
        tag.putLong("last_fill", level.getGameTime() - RefillChestBlockEntity.REFILL_TICKS);
        chest.loadWithComponents(tag, level.registryAccess());
    }
}
