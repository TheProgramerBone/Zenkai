package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.DefenseCurve;
import com.hmc.zenkai.feature.combat.PowerLevel;
import com.hmc.zenkai.feature.combat.SkillEdge;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.BossFight;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;

/** Rediseño del PL (2026-12-26): el número, la ley de los NPC, el daño entre la forma y la habilidad contra el poder. */
@GameTestHolder(Zenkai.MOD_ID)
@net.neoforged.neoforge.gametest.PrefixGameTestTemplate(false)
public final class PowerLevelGameTests {
    private PowerLevelGameTests() {}

    private static boolean near(double got, double want, double tolerance) {
        return Math.abs(got - want) <= tolerance;
    }

    private static PlayerStatsAttachment trained(ServerPlayer sp, int points) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        for (var a : ZenkaiAttributes.values()) att.setAttribute(a, points);
        att.setPowerPercent(100, 100);
        att.setWeightFactor(1.0);
        att.setBody(att.getBodyMax());
        return att;
    }

    /** ×7 se lee ×7; las pesas y el ki liberado, en proporción; MIND no cuenta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void formMultipliesTheShownNumber(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = trained(sp, 30);
        double old = att.getStatMultiplier();
        try {
            att.setStatMultiplier(1.0);
            long base = att.getShownPowerLevel();
            helper.assertTrue(near(base, 10 * Math.pow(6, 2.6), 1), "30 de media: " + base);
            att.setAttribute(ZenkaiAttributes.MIND, 500);
            helper.assertTrue(att.getShownPowerLevel() == base, "MIND no debe subir el PL");
            att.setStatMultiplier(7.0);
            helper.assertTrue(near(att.getShownPowerLevel(), base * 7.0, 4), "×7 se lee ×" + att.getShownPowerLevel() / (double) base);
            att.setWeightFactor(0.8);
            helper.assertTrue(near(att.getShownPowerLevel(), base * 5.6, 4), "las pesas bajan el PL en proporción");
            helper.assertTrue(near(att.getShownPowerLevelRaw(), base * 7.0, 4), "el PL sin pesas no cambia");
            att.setPowerPercent(50, 100);
            helper.assertTrue(near(att.getShownApparentPowerLevel(), base * 2.8, 4), "al 50 % se lee la mitad");
        } finally {
            att.setStatMultiplier(old);
            att.setWeightFactor(1.0);
        }
        helper.assertTrue(near(PowerLevel.chargeSurge(2.4, 1.0), 2.4, 1e-9) && PowerLevel.chargeSurge(0.5, 1.0) == 1.0,
                "cargar sube el PL lo que multiplica la técnica, y una floja no lo baja");
        helper.succeed();
    }

    /** Más atributos es siempre más PL, y la inversa cuadra en los tres tramos. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void npcLawIsMonotonicAndInvertible(GameTestHelper helper) {
        double before = 0.0;
        for (double pl = 1.0; pl < 1.0e10; pl *= 1.07) {
            double level = PowerLevel.npcLevel(pl);
            helper.assertTrue(level > before, "no crece en PL " + pl);
            helper.assertTrue(near(PowerLevel.npcShown(level) / pl, 1.0, 1e-4), "la inversa falla en PL " + pl + ": " + PowerLevel.npcShown(level));
            before = level;
        }
        helper.succeed();
    }

    /** Cada ficha propia marca exactamente el PL de su JSON y tiene la vida de un jugador así, no una décima parte. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void sheetsShowTheirPowerAndHaveRealLife(GameTestHelper helper) {
        int seen = 0;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            var def = EntityStatsManager.get(id);
            if (def == null || def.displayOnly() || def.powerLevel() <= 0) continue;
            if (!(type.create(helper.getLevel()) instanceof LivingEntity le)) continue;
            EntityStats st = new EntityStats();
            st.applyDef(def, le);
            Zenkai.LOGGER.info("[PL] {} PL {} vida {} golpe {} defensa {} ki {} fuerza {} TP {}", id, st.getShownPowerLevel(), st.getBodyMax(),
                    st.computeMeleeFinal(), st.computeDefenseFinal(), st.computeKiPowerFinal(), st.getPowerLevel(), st.getTpReward());
            helper.assertTrue(near(st.getShownPowerLevel(), def.powerLevel(), Math.max(1, def.powerLevel() * 0.001)), id + ": PL " + st.getShownPowerLevel());
            helper.assertTrue(st.getBodyMax() > st.computeMeleeFinal() * 1.5, id + ": cae de un golpe de los suyos");

            // Una criatura guardada antes del rediseño se vuelve a resolver; una actual vuelve igual.
            EntityStats loaded = new EntityStats();
            loaded.load(st.save());
            helper.assertTrue(loaded.getShownPowerLevel() == st.getShownPowerLevel() && loaded.getBodyMax() == st.getBodyMax(), id + ": no se guarda bien");
            le.discard();
            seen++;
        }
        helper.assertTrue(seen > 15, "solo " + seen + " fichas");
        helper.succeed();
    }

    /** Los mobs que ya estaban en un mundo viejo estrenan la ley nueva al cargarse. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void oldSavesAreResolvedAgain(GameTestHelper helper) {
        LivingEntity ginyu = ModEntities.GINYU.get().create(helper.getLevel());
        EntityStats now = new EntityStats();
        now.applyDef(EntityStatsManager.get(BuiltInRegistries.ENTITY_TYPE.getKey(ginyu.getType())), ginyu);
        var tag = now.save();
        tag.remove("level");
        tag.remove("punch");
        var attr = tag.getCompound("attr");
        for (String k : attr.getAllKeys()) attr.putInt(k, attr.getInt(k) / 8);
        EntityStats old = new EntityStats();
        old.load(tag);
        ginyu.setData(ZenkaiDataAttachments.ENTITY_STATS.get(), old);
        ginyu.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        helper.getLevel().addFreshEntity(ginyu);
        EntityStats got = ZenkaiStats.entityStats(ginyu);
        helper.assertTrue(got.getBodyMax() == now.getBodyMax() && got.getShownPowerLevel() == now.getShownPowerLevel(),
                "vida " + got.getBodyMax() + " en vez de " + now.getBodyMax());
        ginyu.discard();
        helper.succeed();
    }

    /** Golpe real de un NPC: con la misma defensa, transformarse divide lo que entra entre la forma. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void npcDamageIsDividedByTheVictimsForm(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        CombatEffectsGameTests.clearSpawnProtection(sp);
        PlayerStatsAttachment att = trained(sp, 3000);
        LivingEntity ginyu = helper.spawnWithNoFreeWill(ModEntities.GINYU.get(), new Vec3(1.5, 2, 1.5));
        double old = att.getStatMultiplier();
        try {
            att.setStatMultiplier(1.0);
            double plain = hit(sp, att, ginyu);
            att.setStatMultiplier(4.0);
            double formed = hit(sp, att, ginyu);
            helper.assertTrue(plain > 0 && formed > 0, "no entró daño: " + plain + " / " + formed);
            helper.assertTrue(formed * 3.9 < plain, "con ×4 debe entrar menos de la cuarta parte: " + plain + " -> " + formed);
        } finally {
            att.setStatMultiplier(old);
        }
        ginyu.discard();
        helper.succeed();
    }

    private static double hit(ServerPlayer sp, PlayerStatsAttachment att, LivingEntity attacker) {
        att.setBody(att.getBodyMax());
        sp.invulnerableTime = 0;
        int before = att.getBody();
        sp.hurt(sp.damageSources().mobAttack(attacker), 1f);
        return before - att.getBody();
    }

    /** Golpe real: aturdir a alguien más fuerte abre su defensa; a alguien más débil, no cambia nada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void stunnedStrongerTargetTakesMore(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = trained(sp, 100);
        LivingEntity recoome = helper.spawnWithNoFreeWill(ModEntities.RECOOME.get(), new Vec3(1.5, 2, 1.5));
        double ratio = ZenkaiStats.entityStats(recoome).getPowerLevel() / (double) att.getPowerLevel();
        double normal = blast(sp, recoome);
        com.hmc.zenkai.feature.combat.StunState.apply(recoome, 40);
        double open = blast(sp, recoome);
        helper.assertTrue(ratio > 1.5 && near(open / normal, Math.pow(Math.min(10, ratio), SkillEdge.OPEN_GUARD), 0.03),
                "fuerza ×" + ratio + ": " + normal + " -> " + open);
        for (var a : ZenkaiAttributes.values()) att.setAttribute(a, 20_000);
        com.hmc.zenkai.feature.combat.StunState.release(recoome, false);
        normal = blast(sp, recoome);
        com.hmc.zenkai.feature.combat.StunState.apply(recoome, 40);
        helper.assertTrue(near(blast(sp, recoome), normal, 2), "contra alguien más débil no debe cambiar");
        recoome.discard();
        helper.succeed();
    }

    private static double blast(ServerPlayer sp, LivingEntity target) {
        EntityStats st = ZenkaiStats.entityStats(target);
        st.addBody(st.getBodyMax());
        target.invulnerableTime = 0;
        target.hurt(sp.damageSources().source(com.hmc.zenkai.registry.ModDamageTypes.KI_BLAST, sp), 2000f);
        return st.getBodyMax() - st.getBody();
    }

    /** La habilidad premia contra quien te supera, nada entre iguales, y nunca quita más que contra un igual. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void skillEdgeOnlyAgainstTheStronger(GameTestHelper helper) {
        helper.assertTrue(SkillEdge.factor(100, 100, SkillEdge.PERFECT_COUNTER) == 1.0 && SkillEdge.factor(100, 40, SkillEdge.KIENZAN) == 1.0,
                "ni entre iguales ni contra el débil");
        helper.assertTrue(near(SkillEdge.factor(100, 400, SkillEdge.COUNTER), 2.0, 1e-9), "×4 de fuerza con 0,5 da ×2");
        for (double ratio = 1.0; ratio < 50; ratio *= 1.3) {
            helper.assertTrue(SkillEdge.factor(1, ratio, SkillEdge.PERFECT_COUNTER) <= ratio, "quita más que contra un igual en ×" + ratio);
        }
        helper.succeed();
    }

    private record Duel(double die, double kill, long mine, long boss, double label) {}

    /** Golpes normales para morir y para matar contra un jefe de 120 de vida (como Naga), con sus cuentas reales y sin ki ni combos. */
    private static Duel duel(LivingEntity boss, ServerPlayer sp, double form, int str, int dex, int con, int rest) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setAttribute(ZenkaiAttributes.STRENGTH, str);
        att.setAttribute(ZenkaiAttributes.DEXTERITY, dex);
        att.setAttribute(ZenkaiAttributes.CONSTITUTION, con);
        att.setAttribute(ZenkaiAttributes.WILLPOWER, rest);
        att.setAttribute(ZenkaiAttributes.SPIRIT, rest);
        att.setStatMultiplier(form);
        double share = BossFight.releaseShare(sp);
        EntityStats st = ZenkaiStats.entityStats(boss);
        st.fight().expire(st, boss.level().getGameTime() + BossFight.LEAVE_TICKS + 1);
        BossFight.onHit(boss, sp);
        double taken = st.playerPunch() * DefenseCurve.afterDefense(st.computeMeleeFinal(),
                att.raceStats().computeDefenseFinal() * share * form, true) / form;
        double dealt = DefenseCurve.afterDefense(att.raceStats().computeMeleeFinal() * share * form, st.computeDefenseFinal(), false);
        return new Duel(att.getBodyMax() / taken, st.getBodyMax() / dealt, Math.round(att.getShownPowerLevelRaw() * share),
                st.getShownPowerLevel(), st.getPowerLevel() / BossFight.currentStrength(sp));
    }

    /**
     * El jefe se iguala, pero entrenar siempre acerca a ganarle: ningún atributo empeora la pelea. Con la fuerza total, doblar la
     * defensa hacía que matara antes y que aguantara más.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void trainingNeverMakesTheBossWorse(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = trained(sp, 25);
        LivingEntity guardian = helper.spawnWithNoFreeWill(EntityType.ELDER_GUARDIAN, new Vec3(2.5, 2, 2.5));
        double old = att.getStatMultiplier();
        try {
            for (var race : new com.hmc.zenkai.feature.Race[]{com.hmc.zenkai.feature.Race.HUMAN, com.hmc.zenkai.feature.Race.MAJIN}) {
                att.setRace(race);
                att.setStyle(com.hmc.zenkai.feature.Style.WARRIOR);
                Duel before = null;
                for (int n : new int[]{15, 25, 50, 100, 300, 1000, 5000, 20000}) {
                    Duel d = duel(guardian, sp, 7, n, n, n, n);
                    Zenkai.LOGGER.info("[DUELO] {} {} puntos: {}", race, n, d);
                    if (before != null) helper.assertTrue(d.die >= before.die * 0.99 && d.kill <= before.kill * 1.01,
                            race + " con " + n + " puntos va peor: " + before + " -> " + d);
                    before = d;
                    Duel str = duel(guardian, sp, 7, n * 2, n, n, n), dex = duel(guardian, sp, 7, n, n * 2, n, n),
                            con = duel(guardian, sp, 7, n, n, n * 2, n);
                    if (n == 25 || n == 300) Zenkai.LOGGER.info("[DUELO]   doble STR {} | DEX {} | CON {}", str, dex, con);
                    helper.assertTrue(str.die >= d.die * 0.99 && str.kill <= d.kill * 1.01, race + " " + n + ": STR empeora " + d + " -> " + str);
                    helper.assertTrue(dex.die >= d.die * 0.99 && dex.kill <= d.kill * 1.01, race + " " + n + ": DEX empeora " + d + " -> " + dex);
                    helper.assertTrue(con.die >= d.die * 0.99 && con.kill <= d.kill * 1.01, race + " " + n + ": CON empeora " + d + " -> " + con);
                }
                Duel far = duel(guardian, sp, 1, 1000, 1000, 1000, 1000), blue = duel(guardian, sp, 20, 1000, 1000, 1000, 1000);
                Zenkai.LOGGER.info("[DUELO] {} 1000 puntos en base {} y con ×20 {}", race, far, blue);
                helper.assertTrue(far.kill < 3 && far.die > 100, "pasado su alcance, el jefe queda atrás: " + far);
                helper.assertTrue(near(blue.kill / far.kill, 1.0, 0.05) && near(blue.die / far.die, 1.0, 0.05),
                        "la forma no cuenta para el tope: " + far + " / " + blue);
                Duel even = duel(guardian, sp, 7, 30, 30, 30, 30);
                helper.assertTrue(near(even.boss / (double) even.mine, 1.0, 0.35), "quien te iguala debe marcar tu PL: " + even);
                helper.assertTrue(even.label > 0.8 && even.label < 1.25, "y leerse parejo: " + even);
                helper.assertTrue(even.die > 7 && even.die < 17, "golpes para morir: " + even);
            }
        } finally {
            att.setStatMultiplier(old);
            guardian.discard();
        }
        helper.succeed();
    }
}
