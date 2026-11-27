package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.action.AnimTimeline;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * CRONOLOGÍA de las técnicas físicas (P0.3 del plan de auditorías): en qué tick llega el daño, que el Barrage no pierde
 * pulsos por los i-frames de un jugador y hacia dónde salen lanzados los golpeados.
 *
 * Qué caza cada test si se rompe a propósito:
 *  - Un {@code contact} borrado, fuera del clip o más tarde que {@code anim_ticks} (el estado sincronizado se apagaría
 *    antes del golpe): {@link #everyTimedClipDeclaresAValidContact}.
 *  - El servidor deja de esperar al contacto (vuelve a pegar en el tick de la pulsación) o lo calcula mal:
 *    {@link #instantStrikesLandOnTheirContactTick}.
 *  - Un i-frame que se come pulsos del Barrage contra un jugador, o el primer pulso fuera del contacto:
 *    {@link #barrageLandsEveryPulseOnAPlayer}.
 *  - El tajo ascendente que ya no levanta, o el Heavy Blow que empuja hacia el atacante:
 *    {@link #launchesGoTheRightWay}.
 *
 * El tiempo se avanza A MANO y de forma síncrona (PhysicalCombatServer.onPlayerTick con un PlayerTickEvent hecho aquí):
 * el jugador de prueba no tiene conexión que lo haga tickear, y así el número de tick es exacto y no depende de la carga
 * del servidor de tests (sin intermitencias). El daño se cuenta con {@link Probe}, que mira LivingDamageEvent.Post: es
 * lo que de verdad llegó, después de i-frames, defensa y reglas de PvP.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CombatTimelineGameTests {
    private CombatTimelineGameTests() {}

    /** Las físicas cuyo golpe espera al clip. */
    private static final PhysicalTechnique[] INSTANT = {
            PhysicalTechnique.HEAVY_BLOW, PhysicalTechnique.KIAI, PhysicalTechnique.RISING_SLASH,
            PhysicalTechnique.SPIN_SLASH, PhysicalTechnique.SKY_CLEAVE};

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyTimedClipDeclaresAValidContact(GameTestHelper helper) {
        AnimTimeline.clearCache();
        List<String> bad = new ArrayList<>();
        List<PhysicalTechnique> timed = new ArrayList<>(List.of(INSTANT));
        timed.add(PhysicalTechnique.LIGHT_BLADE);
        timed.add(PhysicalTechnique.BARRAGE);
        timed.add(PhysicalTechnique.CROSS_SLASH);
        for (PhysicalTechnique t : timed) {
            var tl = AnimTimeline.of(t);
            if (tl.isEmpty()) { bad.add(t + ": sin zenkai_timeline"); continue; }
            int at = tl.get().releaseOrContact();
            if (at < 1) bad.add(t + ": contacto en el tick " + at + " (tiene que ser >= 1)");
            if (at > tl.get().lengthTicks()) bad.add(t + ": contacto " + at + " después del final del clip (" + tl.get().lengthTicks() + ")");
            // El ActionState INSTANT se apaga a los anim_ticks contados desde el arranque: un golpe más tardío se vería
            // en un jugador que los demás ya dan por terminado.
            if (at > t.animTicks()) bad.add(t + ": contacto " + at + " después de anim_ticks (" + t.animTicks() + ")");
        }
        var cross = AnimTimeline.of(PhysicalTechnique.CROSS_SLASH);
        if (cross.isPresent() && cross.get().contacts().length < 2) bad.add("CROSS_SLASH: hacen falta dos contactos (dos tajos)");
        for (String clip : new String[]{"phys_punch_r", "phys_punch_l", "phys_kick"}) {
            var tl = AnimTimeline.of(clip);
            if (tl.isEmpty() || !tl.get().hasContact()) { bad.add(clip + ": sin contacto"); continue; }
            if (tl.get().contact() < 1 || tl.get().contact() > tl.get().lengthTicks()) bad.add(clip + ": contacto fuera del clip");
        }
        helper.assertTrue(bad.isEmpty(), String.join(" | ", bad));
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void instantStrikesLandOnTheirContactTick(GameTestHelper helper) {
        List<String> bad = new ArrayList<>();
        for (PhysicalTechnique t : INSTANT) {
            ServerPlayer sp = attacker(helper);
            Zombie target = dummy(helper, 3.5);
            int expected = PhysicalCombatServer.contactTicks(t);
            int got = firstHitTick(sp, target, t, expected + 4);
            if (got != expected) bad.add(t + ": daño en el tick " + got + ", el clip dice " + expected);
            cleanup(sp, target);
        }
        helper.assertTrue(bad.isEmpty(), String.join(" | ", bad));
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void barrageLandsEveryPulseOnAPlayer(GameTestHelper helper) {
        ServerPlayer sp = attacker(helper);
        ServerPlayer victim = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 3.5));
        victim.moveTo(at.x, at.y, at.z, 180.0F, 0.0F);
        sturdy(victim);
        clearSpawnInvulnerability(victim);

        // El servidor de gametests arranca con PvP apagado (MinecraftServer.pvp es false por defecto y nadie lo enciende):
        // sin esto ServerPlayer.canHarmPlayer rechaza cualquier golpe entre jugadores y el test mediría eso.
        var server = helper.getLevel().getServer();
        boolean pvpBefore = server.isPvpAllowed();
        server.setPvpAllowed(true);

        // Contra un jugador se cuentan las bajadas de VIDA, no LivingDamageEvent.Post: el daño a jugadores de Zenkai no
        // pasa por ese evento (medido: la vida baja y el evento no salta). Un pulso = un tick con menos vida.
        ZenkaiGameTestHelpers.invokeHandler(() -> PhysicalCombatServer.execute(sp, PhysicalTechnique.BARRAGE, 0));
        int first = -1;
        int hits = 0;
        for (int i = 1; i <= 40 && PhysicalCombatServer.isBusy(sp.getUUID()); i++) {
            float before = victim.getHealth();
            tick(sp);
            if (victim.getHealth() < before) {
                hits++;
                if (first < 0) first = i;
            }
        }
        server.setPvpAllowed(pvpBefore);
        int expectedFirst = Math.max(PhysicalCombatServer.contactTicks(PhysicalTechnique.BARRAGE), 2);
        int expectedHits = PhysicalCombatServer.hitsPerUse(PhysicalTechnique.BARRAGE);
        cleanup(sp, victim);
        helper.assertTrue(hits == expectedHits, "el Barrage conectó " + hits + " de " + expectedHits + " pulsos contra un jugador");
        helper.assertTrue(first == expectedFirst, "primer pulso en el tick " + first + ", el clip dice " + expectedFirst);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void launchesGoTheRightWay(GameTestHelper helper) {
        // Tajo ascendente: el golpeado sale hacia arriba (ver PhysicalCombatServer.risingSlash, 0.85).
        ServerPlayer sp = attacker(helper);
        Zombie target = dummy(helper, 3.5);
        int hit = firstHitTick(sp, target, PhysicalTechnique.RISING_SLASH, 12);
        double up = target.getDeltaMovement().y;
        cleanup(sp, target);
        helper.assertTrue(hit > 0, "el tajo ascendente no conectó");
        helper.assertTrue(up >= 0.8, "el tajo ascendente lanza a " + up + " hacia arriba (esperado >= 0.8)");

        // Heavy Blow: el golpeado sale hacia DELANTE del atacante (+Z, que es donde mira), no hacia él ni de lado.
        ServerPlayer sp2 = attacker(helper);
        Zombie target2 = dummy(helper, 3.5);
        int hit2 = firstHitTick(sp2, target2, PhysicalTechnique.HEAVY_BLOW, 12);
        Vec3 v = target2.getDeltaMovement();
        cleanup(sp2, target2);
        helper.assertTrue(hit2 > 0, "el Heavy Blow no conectó");
        helper.assertTrue(v.z > 0.2 && Math.abs(v.x) < v.z * 0.5,
                "el Heavy Blow empuja hacia " + v + " (esperado hacia +Z, lejos del atacante)");
        helper.succeed();
    }

    // ── utilidades ───────────────────────────────────────────────────────────

    /** Atacante en (2.5, 2, 1.5) mirando a +Z, en modo combate. */
    private static ServerPlayer attacker(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 1.5));
        sp.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        ZenkaiGameTestHelpers.invokeHandler(() -> CombatModeServerState.update(sp, true));
        return sp;
    }

    /** Zombi quieto y con vida de sobra delante del atacante (z relativa). */
    private static Zombie dummy(GameTestHelper helper, double z) {
        Zombie zb = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(2.5, 2.0, z));
        sturdy(zb);
        return zb;
    }

    private static void sturdy(LivingEntity e) {
        var hp = e.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(1000.0);
        e.setHealth(1000.0F);
        var kb = e.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.setBaseValue(0.0);
    }

    /** Lanza la técnica y devuelve en qué tick llegó el primer daño al blanco (0 = en el mismo de la pulsación,
     *  -1 = nunca en {@code maxTicks}). */
    private static int firstHitTick(ServerPlayer sp, LivingEntity target, PhysicalTechnique t, int maxTicks) {
        Probe.watch(target.getUUID());
        try {
            ZenkaiGameTestHelpers.invokeHandler(() -> PhysicalCombatServer.execute(sp, t, 0));
            if (Probe.hits > 0) return 0;
            for (int i = 1; i <= maxTicks; i++) {
                tick(sp);
                if (Probe.hits > 0) return i;
            }
            return -1;
        } finally {
            Probe.watch(null);
        }
    }

    /** Un ServerPlayer nuevo es invulnerable sus primeros 60 ticks ({@code spawnInvulnerableTime}, privado; se gasta en
     *  doTick, que el jugador de prueba no corre) y ServerPlayer.hurt rechaza cualquier golpe mientras tanto. NeoForge
     *  1.21 corre con nombres de Mojang, así que basta con el nombre del campo. */
    private static void clearSpawnInvulnerability(ServerPlayer sp) {
        try {
            var f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            f.setAccessible(true);
            f.setInt(sp, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("No se pudo quitar la invulnerabilidad de aparición al jugador de prueba", e);
        }
    }

    private static void tick(ServerPlayer sp) {
        ZenkaiGameTestHelpers.invokeHandler(() -> PhysicalCombatServer.onPlayerTick(new PlayerTickEvent.Post(sp)));
    }

    private static void cleanup(ServerPlayer sp, LivingEntity other) {
        PhysicalCombatServer.clear(sp.getUUID());
        sp.discard();
        other.discard();
    }

    /** Cuenta el daño que de verdad llegó a UNA entidad vigilada. Fuera de los tests no vigila nada. */
    @EventBusSubscriber(modid = Zenkai.MOD_ID)
    public static final class Probe {
        private Probe() {}
        static volatile UUID watched;
        static int hits;

        static void watch(UUID id) {
            watched = id;
            hits = 0;
        }

        @SubscribeEvent
        public static void onDamage(LivingDamageEvent.Post e) {
            UUID w = watched;
            if (w != null && w.equals(e.getEntity().getUUID()) && e.getNewDamage() > 0.0F) hits++;
        }
    }
}
