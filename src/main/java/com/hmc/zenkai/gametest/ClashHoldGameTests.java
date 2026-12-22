package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.action.ActionStateServer;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.combat.HeldBody;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.feature.technique.clash.ClashManager;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Choque de haces y agarre en el mundo: lo que ClashRulesGameTests (lógica pura) no ve. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClashHoldGameTests {
    private ClashHoldGameTests() {}

    /** La mitad crece con el equipo, y quien gana en minoría acaba mayor que las dos mitades juntas. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void clashLobesTellTheTeams(GameTestHelper helper) {
        float one = com.hmc.zenkai.feature.technique.clash.ClashRules.teamLobe(1f, 1), two = com.hmc.zenkai.feature.technique.clash.ClashRules.teamLobe(1f, 2);
        helper.assertTrue(one == 1f && two > 1.4f, "dos contra uno se ve igual que uno contra uno: " + two);
        float minority = com.hmc.zenkai.feature.technique.clash.ClashRules.winnerLobe(one, two, true);
        helper.assertTrue(minority > two && minority > com.hmc.zenkai.feature.technique.clash.ClashRules.winnerLobe(one, one, false),
                "ganar en minoría no se traga al rival: " + minority);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "clash_wall")
    public static void wallKeepsBeamsApart(GameTestHelper helper) {
        Zombie a = zombie(helper, 0.5), b = zombie(helper, 5.5);
        for (int y = 1; y <= 5; y++) for (int z = 0; z <= 5; z++) helper.setBlock(new BlockPos(3, y, z), Blocks.STONE);
        KiProjectileEntity pa = shot(helper, a, 2.3, 1), pb = shot(helper, b, 4.7, -1);
        boolean through = ClashManager.tryStart(pa);
        for (int y = 1; y <= 5; y++) for (int z = 0; z <= 5; z++) helper.setBlock(new BlockPos(3, y, z), Blocks.AIR);
        boolean open = ClashManager.tryStart(pa);
        pa.discard(); pb.discard(); a.discard(); b.discard();
        helper.assertTrue(!through, "chocaron a través de un muro");
        helper.assertTrue(open, "sin muro deberían chocar");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "clash_stun")
    public static void stunAndGrabDoNotBreakAClash(GameTestHelper helper) {
        ServerPlayer sp = player(helper, 0.5);
        Zombie b = zombie(helper, 5.5);
        KiProjectileEntity pa = shot(helper, sp, 2.3, 1), pb = shot(helper, b, 4.7, -1);
        boolean[] started = {false};
        ZenkaiGameTestHelpers.invokeHandler(() -> started[0] = ClashManager.tryStart(pa));
        int stun = StunState.apply(sp, 40);
        ZenkaiGameTestHelpers.invokeHandler(() -> PhysicalCombatServer.startMobGrab(b, sp, 1.6));
        boolean held = PhysicalCombatServer.isHeld(sp);
        ActionType type = ActionStateServer.get(sp).type();
        Vec3 home = sp.position();
        sp.setPos(home.add(3, 0, 0));
        helper.runAfterDelay(3, () -> {
            double off = sp.position().distanceTo(home);
            pa.discard(); pb.discard(); b.discard(); sp.discard();
            helper.assertTrue(started[0], "no empezó el choque");
            helper.assertTrue(stun == 0, "aturdido en pleno choque");
            helper.assertTrue(!held, "agarrado en pleno choque");
            helper.assertTrue(type == ActionType.CLASH, "se perdió el estado CLASH: " + type);
            helper.assertTrue(off < 0.8, "anduvo durante el choque: " + off);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "clash_logout", timeoutTicks = 120)
    public static void leavingLosesTheClash(GameTestHelper helper) {
        ServerPlayer sp = player(helper, 0.5);
        Zombie b = zombie(helper, 5.5);
        KiProjectileEntity pa = shot(helper, sp, 2.3, 1), pb = shot(helper, b, 4.7, -1);
        ZenkaiGameTestHelpers.invokeHandler(() -> ClashManager.tryStart(pa));
        var att = PlayerStatsAttachment.get(sp);
        att.addKi(1_000_000);
        double before = att.getKiCurrent();
        ZenkaiGameTestHelpers.invokeHandler(() -> ClashManager.onLogout(new PlayerEvent.PlayerLoggedOutEvent(sp)));
        double after = att.getKiCurrent();
        boolean rivalHeld = ClashManager.isLocked(b.getUUID()), freed = !ClashManager.isLocked(sp.getUUID());
        sp.discard();
        helper.runAfterDelay(40, () -> {
            boolean over = !ClashManager.inClash(b.getUUID());
            boolean gone = pa.isRemoved();
            pb.discard(); b.discard();
            helper.assertTrue(before > 0 && after < before * 0.7, "sin castigo de ki: " + before + " -> " + after);
            helper.assertTrue(rivalHeld && freed, "el choque no quedó resuelto a favor del rival");
            helper.assertTrue(over && gone, "el choque no terminó: over=" + over + " haz disipado=" + gone);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "clash_join_shot")
    public static void shootingTheOrbJoins(GameTestHelper helper) {
        ServerPlayer sp = player(helper, 0.5), ally = player(helper, 0.5);
        Zombie b = zombie(helper, 5.5);
        KiProjectileEntity pa = shot(helper, sp, 2.3, 1), pb = shot(helper, b, 4.7, -1);
        ZenkaiGameTestHelpers.invokeHandler(() -> ClashManager.tryStart(pa));
        KiProjectileEntity pc = shot(helper, ally, 2.6, 1);
        boolean[] in = {false};
        ZenkaiGameTestHelpers.invokeHandler(() -> in[0] = ClashManager.tryStart(pc));
        boolean feeder = pc.isClashFeeder() && pc.isClashHeld() && ClashManager.isLocked(ally.getUUID());
        pa.discard(); pb.discard(); pc.discard(); b.discard(); sp.discard(); ally.discard();
        helper.assertTrue(in[0] && feeder, "disparar a la esfera no unió al aliado");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "held_body")
    public static void heldBodyNeverEntersABlock(GameTestHelper helper) {
        for (int y = 1; y <= 5; y++) for (int z = 0; z <= 5; z++) helper.setBlock(new BlockPos(4, y, z), Blocks.STONE);
        for (int x = 0; x <= 3; x++) for (int z = 0; z <= 5; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        Zombie grabber = zombie(helper, 1.5), held = zombie(helper, 2.5);
        HeldBody body = new HeldBody();
        String bad = null;
        // Contra el muro, contra el suelo y de vuelta al hueco libre.
        double[][] targets = {{4.5, 2.5}, {2.5, 0.2}, {2.5, 2.5}};
        for (double[] t : targets) {
            Vec3 at = helper.absoluteVec(new Vec3(t[0], t[1], 2.5));
            for (int i = 0; i < 15; i++) {
                held.setPos(body.follow(held, grabber, at));
                if (!helper.getLevel().noCollision(held, held.getBoundingBox().deflate(1.0e-4))) bad = "dentro de un bloque hacia " + t[0] + "," + t[1];
            }
        }
        double left = held.position().distanceTo(helper.absoluteVec(new Vec3(2.5, 2.5, 2.5)));
        grabber.discard(); held.discard();
        helper.assertTrue(bad == null, bad);
        helper.assertTrue(left < 0.1, "no volvió a la mano: a " + left);
        helper.succeed();
    }

    /**
     * Ventana real para chocar: un NPC dispara y el rival responde N ticks después desde la mano, MOVIÉNDOSE de lado
     * (el NPC se planta al soltar un haz; tú no). Tiene que chocar siempre que el haz del rival salga antes de que llegue el otro.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "clash_window")
    public static void answeringABeamStartsAClash(GameTestHelper helper) {
        StringBuilder table = new StringBuilder();
        String bad = null;
        for (KiTechniqueType type : new KiTechniqueType[]{KiTechniqueType.WAVE, KiTechniqueType.KAMEHAMEHA, KiTechniqueType.BIG_BLAST}) {
            for (int dist : new int[]{8, 14}) {
                int flight = (int) (dist / type.speed()), ok = -1;
                for (int delay = 0; delay < flight; delay++) if (duel(helper, type, dist, delay)) ok = delay; else break;
                table.append(type).append(" a ").append(dist).append(" bloques: hasta ").append(ok).append(" de ").append(flight).append(" ticks\n");
                // Pasados ~16 ticks el rival ya se apartó 5 bloques de la línea de una bola lenta: iba a fallar, y no choca.
                if (ok < Math.min(flight, 15) - 4) bad = type + " a " + dist + " bloques: solo choca respondiendo en " + ok + " ticks de " + flight;
            }
        }
        Zenkai.LOGGER.info("[choque] ventana de respuesta\n{}", table);
        helper.assertTrue(bad == null, bad);
        helper.succeed();
    }

    /** Quien pierde no se aparta andando ni volando: sigue clavado hasta que le llega el haz, y luego vuelve a ser libre. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "clash_planted", timeoutTicks = 200)
    public static void theLoserStaysPutUntilTheBeamArrives(GameTestHelper helper) {
        ServerPlayer sp = player(helper, 0.5);
        Zombie loser = ZenkaiGameTestHelpers.zombie(helper, new Vec3(5.5, 2.0, 2.5));
        loser.setNoAi(false);
        KiProjectileEntity mine = shot(helper, sp, 2.3, 1), his = shot(helper, loser, 4.7, -1);
        ZenkaiGameTestHelpers.invokeHandler(() -> ClashManager.tryStart(mine));
        // El rival «se va»: es la forma directa de que pierda.
        Vec3 home = loser.position();
        loser.setPos(home.add(0, 0, 11));
        boolean[] seen = {false, true, true};
        double[] away = {0};
        for (int t = 1; t <= 60; t++) {
            helper.runAfterDelay(t, () -> {
                if (!ClashManager.isPlanted(loser.getUUID())) return;
                if (seen[0]) away[0] = Math.max(away[0], loser.position().distanceTo(home.add(0, 0, 11)));
                seen[0] = true;
                seen[1] &= loser.isNoAi();
                seen[2] &= !ClashManager.isLocked(loser.getUUID());
                loser.setPos(loser.position().add(0, 1.5, 0));   // intenta subir volando
            });
        }
        helper.runAfterDelay(70, () -> {
            boolean free = !ClashManager.isPlanted(loser.getUUID()) && !ClashManager.inClash(loser.getUUID());
            boolean ai = !loser.isAlive() || !loser.isNoAi();
            mine.discard(); his.discard(); loser.discard(); sp.discard();
            helper.assertTrue(seen[0], "nunca quedó clavado");
            helper.assertTrue(seen[1] && seen[2], "clavado: sin IA=" + seen[1] + ", manos libres=" + seen[2]);
            helper.assertTrue(away[0] < 1.0, "se escapó " + away[0] + " bloques");
            helper.assertTrue(free && ai, "no se soltó: libre=" + free + " IA=" + ai);
            helper.succeed();
        });
    }

    /** Un choque entero sin que el jugador pulse: la esfera se mueve entre rondas, los golpes de fuera y la remontada cuentan. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "clash_rounds", timeoutTicks = 200)
    public static void clashGoesByRounds(GameTestHelper helper) {
        ServerPlayer sp = player(helper, 0.5);
        Zombie b = zombie(helper, 5.5), outsider = zombie(helper, 0.5);
        KiProjectileEntity pa = shot(helper, sp, 2.3, 1), pb = shot(helper, b, 4.7, -1);
        ZenkaiGameTestHelpers.invokeHandler(() -> ClashManager.tryStart(pa));
        var orb = helper.getLevel().getEntitiesOfClass(com.hmc.zenkai.content.entity.technique.ClashOrbEntity.class,
                pa.getBoundingBox().inflate(4)).get(0);
        int id = ClashManager.clashIdOf(sp.getUUID());
        var att = PlayerStatsAttachment.get(sp);
        att.addKi(1_000_000);

        float dmg = 1f;
        for (int i = 0; i < 9; i++) dmg = ClashManager.outsideHit(sp, outsider);
        double hit = orb.ground();
        float byRival = ClashManager.outsideHit(sp, b);
        int full = att.getKiCurrent();
        ZenkaiGameTestHelpers.invokeHandler(() -> ClashManager.comeback(sp, id));
        double back = orb.ground();
        int paid = full - att.getKiCurrent();
        ClashManager.outsideHit(sp, outsider);
        float fdmg = dmg;
        helper.assertTrue(Math.abs(Math.abs(hit) - 0.25) < 1e-4 && fdmg == 0.25f, "golpes de fuera: terreno " + hit + ", daño ×" + fdmg);
        helper.assertTrue(byRival == 0.25f && Math.abs(back) < 1e-4, "remontada: " + back);
        helper.assertTrue(Math.abs(paid - att.getKiPool() * 0.25) <= 1.0, "coste de remontar: " + paid + " de " + att.getKiPool());
        helper.assertTrue(ClashManager.outsideHit(outsider, sp) == 1f, "a quien no choca se le pega entero");

        double[] far = {0};
        int[] locked = {0};
        Vec3 start = orb.position();
        for (int t = 2; t <= 60; t++) {
            helper.runAfterDelay(t, () -> {
                far[0] = Math.max(far[0], orb.position().distanceTo(start));
                if (ClashManager.isLocked(sp.getUUID())) locked[0]++;
                if (ClashManager.inClash(b.getUUID())) com.hmc.zenkai.util.MinigameClock.skip(6);
            });
        }
        helper.runAfterDelay(120, () -> {
            boolean over = !ClashManager.inClash(sp.getUUID()) && !ClashManager.inClash(b.getUUID()) && orb.isRemoved();
            pa.discard(); pb.discard(); b.discard(); outsider.discard(); sp.discard();
            helper.assertTrue(over, "el choque no terminó");
            helper.assertTrue(locked[0] > 12, "duró demasiado poco para tener rondas: " + locked[0]);
            helper.assertTrue(far[0] > 0.02, "la esfera no se movió: " + far[0]);
            helper.succeed();
        });
    }

    /** Las bolas pequeñas no congelan a nadie: dos se anulan (aunque una sea de una ráfaga) y un haz las atraviesa. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "clash_cancel")
    public static void smallBallsCancelInsteadOfClashing(GameTestHelper helper) {
        Zombie a = zombie(helper, 0.5), b = zombie(helper, 5.5);
        KiProjectileEntity blast = shot(helper, a, 2.6, 1, KiTechniqueType.BLAST), burst = shot(helper, b, 3.4, -1, KiTechniqueType.BURST);
        ClashManager.tryStart(blast);
        boolean both = blast.isRemoved() && burst.isRemoved();
        KiProjectileEntity wave = shot(helper, a, 2.6, 1), one = shot(helper, b, 3.4, -1, KiTechniqueType.BLAST);
        boolean stopped = ClashManager.tryStart(wave);
        boolean pierced = !stopped && one.isRemoved() && !wave.isRemoved() && !wave.isClashHeld();
        KiProjectileEntity two = shot(helper, b, 3.4, -1, KiTechniqueType.BLAST);
        ClashManager.tryStart(two);
        boolean mirrored = two.isRemoved() && !wave.isRemoved();
        boolean free = !ClashManager.inClash(a.getUUID()) && !ClashManager.inClash(b.getUUID());
        for (KiProjectileEntity k : new KiProjectileEntity[]{blast, burst, wave, one, two}) k.discard();
        a.discard(); b.discard();
        helper.assertTrue(both, "Blast y Ráfaga no se anularon");
        helper.assertTrue(pierced && mirrored, "el haz no atravesó la bola: " + pierced + " " + mirrored);
        helper.assertTrue(free, "alguien quedó en un choque");
        helper.succeed();
    }

    private static boolean duel(GameTestHelper helper, KiTechniqueType type, double dist, int delay) {
        var lvl = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 20.0, 2.5));
        Zombie a = zombie(helper, 0.5), b = zombie(helper, 0.5);
        a.setPos(at);
        b.setPos(at.add(dist, 0, 0));
        KiProjectileEntity ka = hand(b, a, type), kb = null;
        boolean clash = false;
        for (int t = 0; t < 60 && !clash && !ka.isRemoved(); t++) {
            if (t == delay) kb = hand(a, b, type);
            a.setPos(a.position().add(0, 0, 0.3));
            ka.tick();
            if (kb != null && !ka.isClashHeld()) kb.tick();
            clash = ka.isClashHeld();
        }
        ka.discard();
        if (kb != null) kb.discard();
        a.discard();
        b.discard();
        return clash;
    }

    private static KiProjectileEntity hand(Zombie from, Zombie to, KiTechniqueType type) {
        return com.hmc.zenkai.content.entity.ai.NpcKiFire.fire(from, type, 1, 0xFFFFFF, -1, 10.0, 200,
                com.hmc.zenkai.feature.technique.TechniquePosition.RIGHT_HAND, to.getBoundingBox().getCenter(), 0.0);
    }

    // ── utilidades ───────────────────────────────────────────────────────────

    private static Zombie zombie(GameTestHelper helper, double x) {
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new Vec3(x, 2.0, 2.5));
        z.setNoAi(true);
        return z;
    }

    private static ServerPlayer player(GameTestHelper helper, double x) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(x, 2.0, 2.5));
        sp.moveTo(at.x, at.y, at.z, -90f, 0f);
        return sp;
    }

    /** Haz de tamaño 1 a la altura del pecho; no se añade al choque hasta llamar a tryStart. */
    private static KiProjectileEntity shot(GameTestHelper helper, LivingEntity owner, double x, int dir) {
        return shot(helper, owner, x, dir, KiTechniqueType.WAVE);
    }

    private static KiProjectileEntity shot(GameTestHelper helper, LivingEntity owner, double x, int dir, KiTechniqueType type) {
        KiProjectileEntity k = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), helper.getLevel());
        k.configure(owner, type, 0x55AAFF, 1, 10.0, 200, TechniqueEffect.NONE);
        Vec3 at = helper.absoluteVec(new Vec3(x, 3.0, 2.5));
        k.setPos(at.x, at.y, at.z);
        k.setDeltaMovement(helper.absoluteVec(new Vec3(x + dir, 3.0, 2.5)).subtract(at));
        helper.getLevel().addFreshEntity(k);
        return k;
    }
}
