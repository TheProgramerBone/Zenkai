package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.master.DivineVisit;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.training.MasterSparring;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Whis y Bills: la visita que trae el manjar de Tori-Bot y el sparring, que paga maestría solo si hay pelea. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DivineSparringGameTests {
    private DivineSparringGameTests() {}

    private static ZenkaiMasterEntity master(GameTestHelper helper, java.util.function.Supplier<? extends net.minecraft.world.entity.EntityType<? extends ZenkaiMasterEntity>> type) {
        ZenkaiMasterEntity m = type.get().create(helper.getLevel());
        m.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        helper.getLevel().addFreshEntity(m);
        return m;
    }

    private static ServerPlayer fighter(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setPos(helper.absoluteVec(new Vec3(2.5, 2, 1.5)));
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.addBody(att.getBodyMax());
        att.setPowerPercent(50, 50);
        return sp;
    }

    private static void ticks(ServerPlayer sp, int n) {
        for (int i = 0; i < n; i++) ZenkaiGameTestHelpers.invokeHandler(() -> MasterSparring.tick(sp));
    }

    /** Un golpe de {@code from} a {@code to}, parado o no: el mismo evento que lanza el juego. */
    private static void blow(net.minecraft.world.entity.LivingEntity from, net.minecraft.world.entity.LivingEntity to) {
        var source = from instanceof ServerPlayer p ? p.damageSources().playerAttack(p) : from.damageSources().mobAttack(from);
        MasterSparring.onAttack(new LivingIncomingDamageEvent(to, new DamageContainer(source, 1f)));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void toribotTeachesTheDelicacy(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var toribot = ModEntities.TORIBOT.get().create(helper.getLevel());
        helper.assertTrue(toribot.service("god_ki") == null, "Tori-Bot ya no enseña lo divino");
        helper.assertTrue(ModEntities.WHIS.get().create(helper.getLevel()).service("god_ki") != null
                && ModEntities.BILLS.get().create(helper.getLevel()).service("god_ki") != null, "Lo divino es de Whis y Bills");
        var service = toribot.service("delicacy");
        int tp = att.getTP();
        helper.assertTrue(service.claim(sp) && sp.getRecipeBook().contains(DivineVisit.RECIPE) && att.getTP() == tp, "Enseña la receta y no cobra");
        helper.assertTrue(!service.available(sp), "Aprendida, no se repite");
        var in = net.minecraft.world.item.crafting.CraftingInput.of(2, 2, java.util.List.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CAKE),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SWEET_BERRIES), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SWEET_BERRIES),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SNOWBALL)));
        var made = helper.getLevel().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, in, helper.getLevel());
        helper.assertTrue(made.isPresent() && made.get().value().assemble(in, helper.getLevel().registryAccess()).is(ModItems.DIVINE_DELICACY.get()), "La receta debe salir");
        helper.succeed();
    }

    /** Vienen los dos, no se repiten, y se van solos al acabar su rato. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void theyComeAndLeave(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 100, 1.5));   // lejos de los Bills y Whis de las pruebas vecinas
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(at).offset(-6, -1, -6), BlockPos.containing(at).offset(6, -1, 6))) {
            helper.getLevel().setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        }
        sp.setPos(at);
        helper.assertTrue(DivineVisit.invite(sp) == null, "Con sitio deben venir");
        helper.assertTrue(DivineVisit.invite(sp) != null, "Ya están: no se gasta otro");
        var gods = helper.getLevel().getEntitiesOfClass(ZenkaiMasterEntity.class, sp.getBoundingBox().inflate(8), m -> m.visitUntil() > 0);
        helper.assertTrue(gods.size() == 2, "Vinieron " + gods.size());
        helper.assertTrue(gods.stream().allMatch(m -> m.lifeClip().startsWith("arrive_") && m.refuseWhileActing(sp)), "Llegan por la luz y aún no atienden");
        for (var m : gods) m.setVisitUntil(helper.getLevel().getGameTime());
        for (int i = 0; i < com.hmc.zenkai.feature.master.MasterLife.ARRIVE_TICKS; i++) gods.forEach(net.minecraft.world.entity.LivingEntity::aiStep);
        gods.forEach(net.minecraft.world.entity.LivingEntity::aiStep);
        helper.assertTrue(gods.stream().allMatch(m -> m.lifeClip().startsWith("depart_") && !m.isRemoved()), "Se despiden antes de irse");
        for (int i = 0; i < com.hmc.zenkai.feature.master.MasterLife.DEPART_TICKS; i++) gods.stream().filter(m -> !m.isRemoved()).forEach(net.minecraft.world.entity.LivingEntity::aiStep);
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(at).offset(-6, -1, -6), BlockPos.containing(at).offset(6, -1, 6))) {
            helper.getLevel().setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        }
        helper.assertTrue(gods.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "Siguen aquí pasada su hora");
        helper.succeed();
    }

    /** Pide audiencia, una vez al día, mide al rival a tu poder y paga maestría solo con intercambio y con tope. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void sparringPaysMasteryOnlyForFighting(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        PlayerFormAttachment form = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        var bills = master(helper, ModEntities.BILLS);
        var service = bills.service("sparring");
        helper.assertTrue(!service.available(sp), "Sin audiencia no pelea contigo");
        att.setGodKiAudience(true);
        helper.assertTrue(service.available(sp), "Con audiencia sí: " + service.tooltip(sp).getString());
        ZenkaiGameTestHelpers.invokeHandler(() -> service.claim(sp));
        var rival = MasterSparring.rival(sp);
        helper.assertTrue(rival != null && bills.isInvisible() && bills.refuseWhileActing(sp), "El maestro está peleando, no atendiendo");
        helper.assertTrue(!service.available(sp), "Una vez al día");
        double mine = com.hmc.zenkai.feature.combat.PowerLevel.compute(att), his = com.hmc.zenkai.feature.combat.PowerLevel.compute(ZenkaiStats.of(rival));
        helper.assertTrue(his > mine * 0.5 && his < mine * 2.0, "Su fuerza " + his + " no se parece a la tuya " + mine);

        form.setFormId(FormIds.SSJ1);
        att.setStatMultiplier(2.5);   // lo pone el tick del jugador, que aquí no corre
        int tp = att.getTP();
        helper.assertTrue(MasterSparring.waiting(sp), "Aún cuenta atrás");
        ticks(sp, 60 + 200);
        double risen = com.hmc.zenkai.feature.combat.PowerLevel.compute(ZenkaiStats.of(rival));
        helper.assertTrue(risen > his * 1.5, "Al transformarte sube contigo: " + his + " -> " + risen);
        double quiet = MasterSparring.minutes(sp);
        helper.assertTrue(quiet > 0, "Solo participar ya enseña algo");
        for (int i = 0; i < 20; i++) { blow(sp, rival); ticks(sp, 20); }
        double oneSided = MasterSparring.minutes(sp) - quiet;
        for (int i = 0; i < 20; i++) { blow(sp, rival); blow(rival, sp); ticks(sp, 20); }
        double minutes = MasterSparring.minutes(sp);
        helper.assertTrue(minutes - quiet - oneSided > oneSided * 2 && form.getFormMastery(FormIds.SSJ1) > 0 && att.getTP() == tp, "Con intercambio da maestría y no TP: " + minutes);
        for (int i = 0; i < 100; i++) { for (int k = 0; k < 10; k++) blow(sp, rival); blow(rival, sp); ticks(sp, 20); }
        helper.assertTrue(MasterSparring.minutes(sp) <= MasterSparring.MAX_MINUTES + 1e-6, "Pasó del tope: " + MasterSparring.minutes(sp));
        float earned = form.getFormMastery(FormIds.SSJ1);
        form.setFormId(FormIds.BASE);
        ZenkaiGameTestHelpers.invokeHandler(() -> MasterSparring.knockedOut(sp));
        helper.assertTrue(form.getFormMastery(FormIds.SSJ1) == earned, "Destransformarse y caer no quita lo ganado");
        helper.assertTrue(rival.isRemoved() && !bills.isInvisible() && !bills.refuseWhileActing(sp), "Al acabar vuelve a su sitio");
        bills.discard();
        helper.succeed();
    }

    /** Nadie muere: caer lo termina y tumbarlo también. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void nobodyDiesInASparring(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setGodKiAudience(true);
        var whis = master(helper, ModEntities.WHIS);
        ZenkaiGameTestHelpers.invokeHandler(() -> MasterSparring.start(sp, whis));
        helper.assertTrue(MasterSparring.active(sp), "Debe empezar");
        ticks(sp, 400);
        helper.assertTrue(MasterSparring.waiting(sp), "En Base no corre ni la cuenta atrás");
        ZenkaiGameTestHelpers.invokeHandler(() -> MasterSparring.knockedOut(sp));
        helper.assertTrue(!MasterSparring.active(sp) && !att.flags().isDowned() && att.getBody() > 1, "Caer solo lo termina");
        att.addBody(att.getBodyMax());
        ZenkaiGameTestHelpers.invokeHandler(() -> MasterSparring.start(sp, whis));
        var rival = MasterSparring.rival(sp);
        float hp = rival.getHealth();
        for (int i = 0; i < 5; i++) rival.hurt(sp.damageSources().playerAttack(sp), 5f);
        helper.assertTrue(rival.getHealth() == hp, "A Whis no le llega ningún golpe");
        com.hmc.zenkai.feature.combat.StunState.apply(rival, 20);
        helper.assertTrue(!rival.tryDodge(sp.damageSources().playerAttack(sp)), "Aturdido no reacciona: ahí está el hueco");
        var death = new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(rival, sp.damageSources().playerAttack(sp));
        ZenkaiGameTestHelpers.invokeHandler(() -> NeoForge.EVENT_BUS.post(death));
        helper.assertTrue(death.isCanceled() && MasterSparring.active(sp) && !rival.isRemoved() && rival.getHealth() == rival.getMaxHealth(),
                "No se le puede vencer: se repone y la sesión sigue");
        ZenkaiGameTestHelpers.invokeHandler(() -> MasterSparring.finish(sp, MasterSparring.Outcome.TIME_OUT));
        whis.discard();
        helper.succeed();
    }
}
