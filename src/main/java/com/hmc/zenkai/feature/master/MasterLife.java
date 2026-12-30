package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Map;

/**
 * Lo que un maestro hace por su cuenta cuando no atiende a nadie: un gesto suyo de vez en cuando, un paseo corto alrededor de su
 * punto, y la llegada y la despedida de Bills y Whis por la columna de luz. Manda el servidor y al cliente solo le llega el nombre
 * del clip ({@link ZenkaiMasterEntity#lifeClip()}); una escena de servicio o un clic lo cortan.
 *
 * Los clips y sus ticks salen de {@code tools/master_life_clips.py}: cambiar una duración es cambiarla en los dos sitios
 * (MasterLifeGameTests lo comprueba). Guía: mundo/sistemas-de-juego.md.
 */
public final class MasterLife {

    /** Un gesto en reposo: su clip y lo que dura. */
    public record Idle(String clip, int ticks) {}

    /** Sus gestos (con varios, al azar sin repetir) y bloques por tick al pasear (0 = no pasea); el paso va al ritmo de su zancada, o patinaría. */
    public record Habit(double pace, Idle... idles) {}

    private static Map.Entry<String, Habit> habit(String id, int idleTicks, double pace) {
        return Map.entry(id, new Habit(pace, new Idle("idle_" + id, idleTicks)));
    }

    public static final Map<String, Habit> HABITS = Map.ofEntries(
            habit("bills", 90, 0.043), habit("whis", 74, 0.030),
            habit("goku", 84, 0.060), habit("vegeta", 90, 0.060),
            habit("popo", 90, 0.040), habit("korin", 84, 0.022),
            habit("roshi", 110, 0.024),
            habit("kaio", 72, 0), habit("kami", 84, 0), habit("toribot", 84, 0),
            habit("guru", 120, 0), habit("babidi", 76, 0), Map.entry("cell", new Habit(0, new Idle("idle_cell_arms", 90), new Idle("idle_cell_wings", 96), new Idle("idle_cell_taunt", 84))),
            habit("freezer", 90, 0), habit("piccolo", 160, 0));

    public static final int ARRIVE_TICKS = 80, DEPART_TICKS = 76;
    /** Tick en que el báculo de Whis toca el suelo. */
    private static final int ARRIVE_KNOCK = 53, DEPART_KNOCK = 32;
    /** Lo más lejos que se aparta de su punto. */
    public static final double RADIUS = 3.0;
    /** Cada cuánto se comprueba que esté donde debe (un minuto). */
    public static final int CHECK_TICKS = 1200;
    /** Guardados sin {@code SavedX}: su punto solo vale si está a esta distancia (una estructura copiada trae el de otro sitio). */
    private static final double OLD_SAVE_REACH = RADIUS + 2.0;
    /** Sin nadie a esta distancia no hace nada. */
    private static final double AUDIENCE = 32.0;
    /** Con alguien a esta distancia se para y lo mira. */
    private static final double POLITE = 5.0;
    /** Lo que espera sin moverse tras atender a alguien. */
    private static final int AFTER_TALK = 400;
    private static final DustParticleOptions RING = new DustParticleOptions(new Vector3f(0.80f, 0.93f, 1.0f), 1.2f);

    private final ZenkaiMasterEntity master;
    private @Nullable Vec3 home;
    /** Donde lo dejó su último paso legítimo (su punto, o donde paró un paseo). Fuera de ahí, alguien lo ha movido. */
    private @Nullable Vec3 expected;
    private @Nullable Vec3 target;
    private String lastIdle = "";
    private int age, ticks;
    private int untilIdle = -1, untilStroll = -1, blocked;

    public MasterLife(ZenkaiMasterEntity master) { this.master = master; }

    public static boolean travels(String clip) { return clip.startsWith("arrive_") || clip.startsWith("depart_"); }
    public static boolean walks(String clip) { return clip.startsWith("walk_"); }

    /** Anchura de la columna de luz, de 0 a 1, en el tick {@code t} de su llegada o su marcha. */
    public static float beamWidth(String clip, float t) {
        return clip.startsWith("arrive_") ? smooth(t / 5f) * smooth((56f - t) / 14f)
                : smooth((t - 31f) / 5f) * smooth((DEPART_TICKS - t) / 5f);
    }

    private static float smooth(float k) {
        k = Mth.clamp(k, 0f, 1f);
        return k * k * (3f - 2f * k);
    }

    private @Nullable Habit habit() { return HABITS.get(master.masterId()); }

    /** ¿Está de paseo o lejos de su punto? Entonces no se le vuelve a poner mirando a su sitio. */
    public boolean wandering() { return target != null || !atHome(); }

    private boolean atHome() { return home == null || home.distanceToSqr(master.position()) < 1.0E-3; }

    private boolean displaced() { return expected != null && expected.distanceToSqr(master.position()) > 1.0E-2; }

    /** Movido a propósito (un teletransporte): el sitio nuevo es su punto. */
    public void relocate() {
        home = expected = master.position();
        target = null;
    }

    /**
     * Devuelve al que han movido y baja al que quedó en el aire. Solo sin gesto ni paseo en marcha (y sin escena: ahí no hay
     * tick), y contra {@link #expected}, no contra su punto: un paseo parado a medias no es un desplazamiento.
     */
    private void putBack() {
        if (displaced()) master.setPos(expected.x, expected.y, expected.z);
        AABB under = master.getBoundingBox().move(0, -0.1, 0);
        if (!master.level().noCollision(master, under)) return;
        boolean onPost = atHome();
        master.settle();
        expected = master.position();
        if (onPost) home = expected;
    }

    private static double flat(Vec3 v) { return Math.sqrt(v.x * v.x + v.z * v.z); }

    // ── Órdenes ──────────────────────────────────────────────────────────────

    public void arrive() { play("arrive_" + master.masterId(), ARRIVE_TICKS); }
    public void depart() { play("depart_" + master.masterId(), DEPART_TICKS); }

    /** Lo que hiciera se acaba ya: alguien le habla, empieza una escena o se va a pelear. La visita no se corta. */
    public void interrupt() {
        if (master.level().isClientSide || master.isTravelling()) return;
        stop();
        target = null;
        untilIdle = Math.max(untilIdle, AFTER_TALK);
        untilStroll = Math.max(untilStroll, AFTER_TALK);
    }

    /** {@code /zenkai debug scene idle|walk|arrive|depart}. */
    public boolean debug(String what) {
        Habit habit = habit();
        if (habit == null || master.scene() != null) return false;
        switch (what) {
            case "idle" -> gesture(habit);
            case "arrive" -> { if (!visitor()) return false; arrive(); }
            case "depart" -> { if (!visitor()) return false; depart(); }
            case "walk" -> { stop(); return pickTarget(habit); }
            default -> { return false; }
        }
        return true;
    }

    private boolean visitor() { return master.masterId().equals("bills") || master.masterId().equals("whis"); }

    private void gesture(Habit habit) {
        Idle[] all = habit.idles();
        int i = master.getRandom().nextInt(all.length);
        if (all.length > 1 && all[i].clip().equals(lastIdle)) i = (i + 1) % all.length;
        lastIdle = all[i].clip();
        play(lastIdle, all[i].ticks());
        if (master.masterId().equals("toribot")) {
            master.setSceneItem(new ItemStack(Items.PAPER));
            master.setSceneProp(new ItemStack(Items.FEATHER));
        }
    }

    private void play(String clip, int length) {
        stop();
        target = null;
        age = 0;
        ticks = length;
        master.setLifeClip(clip);
    }

    private void stop() {
        ticks = 0;
        if (master.lifeClip().isEmpty()) return;
        master.setLifeClip("");
        if (master.scene() == null) {
            master.setSceneItem(ItemStack.EMPTY);
            master.setSceneProp(ItemStack.EMPTY);
        }
    }

    // ── Tick (servidor, sin escena en marcha) ────────────────────────────────

    public void tick() {
        Habit habit = habit();
        if (habit == null) return;
        if (home == null) home = master.position();
        if (expected == null) expected = master.position();
        if (ticks > 0) {
            effects(++age);
            if (age < ticks) return;
            boolean gone = master.lifeClip().startsWith("depart_");
            stop();
            if (gone) master.discard();
            return;
        }
        if ((master.level().getGameTime() + master.getId()) % CHECK_TICKS == 0 && target == null) putBack();
        if (target != null) {
            walk(habit);
            return;
        }
        if (untilIdle < 0) untilIdle = 200 + master.getRandom().nextInt(400);
        if (untilStroll < 0) untilStroll = 300 + master.getRandom().nextInt(500);
        if (untilIdle > 0) untilIdle--;
        if (untilStroll > 0) untilStroll--;
        if (untilIdle > 0 && untilStroll > 0) return;
        if (master.tickCount % 10 != 0 || atHome() && !someone(AUDIENCE)) return;   // lejos de su punto vuelve aunque no lo vea nadie
        if (displaced()) putBack();   // antes de ponerse a nada: un paseo desde el aire seguiría en el aire
        if (untilIdle == 0) {
            untilIdle = 400 + master.getRandom().nextInt(401);   // de 20 a 40 s
            gesture(habit);
        } else if (habit.pace() <= 0) {
            untilStroll = Integer.MAX_VALUE;
        } else if (!someone(POLITE)) {
            if (atHome()) {
                if (!pickTarget(habit)) untilStroll = 200;
            } else {
                target = home;
            }
        }
    }

    private boolean someone(double range) {
        Player p = master.level().getNearestPlayer(master.getX(), master.getY(), master.getZ(), range, false);
        return p != null;
    }

    /** Un punto a la vista dentro del radio, con el camino recto llano y libre: la vuelta es por el mismo sitio. */
    private boolean pickTarget(Habit habit) {
        if (habit.pace() <= 0) return false;
        Vec3 from = master.position(), center = home == null ? from : home;
        for (int i = 0; i < 12; i++) {
            double a = master.getRandom().nextDouble() * Mth.TWO_PI, d = 1.2 + master.getRandom().nextDouble() * (RADIUS - 1.2);
            Vec3 to = new Vec3(center.x + Math.cos(a) * d, from.y, center.z + Math.sin(a) * d);
            if (!clear(from, to)) continue;
            target = to;
            blocked = 0;
            return true;
        }
        return false;
    }

    private boolean clear(Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from);
        int steps = Math.max(1, Mth.ceil(flat(way) / 0.25));
        for (int i = 1; i <= steps; i++) if (!standable(from.add(way.scale((double) i / steps)))) return false;
        return true;
    }

    /** Suelo a la misma altura bajo los pies, sitio para el cuerpo y nada líquido. */
    private boolean standable(Vec3 at) {
        var level = master.level();
        AABB feet = new AABB(at.x - 0.2, at.y - 0.1, at.z - 0.2, at.x + 0.2, at.y - 0.01, at.z + 0.2);
        return !level.noCollision(master, feet) && level.noCollision(master, master.getBoundingBox().move(at.subtract(master.position())))
                && level.getFluidState(BlockPos.containing(at)).isEmpty();
    }

    private void walk(Habit habit) {
        if (displaced()) {   // movido a mitad del paseo
            halt(100);
            putBack();
            return;
        }
        if (someone(POLITE)) {   // se para y lo mira; seguirá cuando se quede solo
            halt(100);
            return;
        }
        Vec3 way = target.subtract(master.position());
        double left = flat(way);
        if (left <= habit.pace()) {
            boolean back = home != null && target.distanceToSqr(home.x, target.y, home.z) < 1.0E-4;
            master.setPos(target.x, master.getY(), target.z);
            expected = master.position();
            halt(back ? 500 + master.getRandom().nextInt(700) : 60 + master.getRandom().nextInt(100));
            return;
        }
        float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90f;
        float now = Mth.approachDegrees(master.getYRot(), yaw, 12f);
        master.setYRot(now);
        master.setYBodyRot(now);
        master.setYHeadRot(now);
        if (Mth.degreesDifferenceAbs(now, yaw) > 40f) return;   // primero se gira
        Vec3 step = new Vec3(way.x / left * habit.pace(), 0, way.z / left * habit.pace());
        if (!standable(master.position().add(step))) {
            boolean home = this.home != null && target == this.home;
            halt(100);
            // Le han puesto algo en medio del camino de vuelta: tras varios intentos sin nadie delante, a su sitio.
            if (home && ++blocked > 5 && !someone(8)) {
                master.setPos(this.home.x, this.home.y, this.home.z);
                expected = this.home;
                blocked = 0;
            }
            return;
        }
        String clip = "walk_" + master.masterId();
        if (!clip.equals(master.lifeClip())) master.setLifeClip(clip);
        master.setPos(master.getX() + step.x, master.getY(), master.getZ() + step.z);
        expected = master.position();
    }

    private void halt(int wait) {
        target = null;
        master.setLifeClip("");
        untilStroll = wait;
    }

    // ── Luz y sonido de la visita ────────────────────────────────────────────

    private void effects(int t) {
        String clip = master.lifeClip();
        if (!travels(clip) || !(master.level() instanceof ServerLevel level)) return;
        boolean arriving = clip.startsWith("arrive_"), whis = master.masterId().equals("whis");
        if (whis && t == (arriving ? ARRIVE_KNOCK : DEPART_KNOCK)) {
            sound(SoundEvents.AMETHYST_BLOCK_HIT, 1.4f, 0.6f);
            sound(SoundEvents.BELL_RESONATE, 0.8f, 1.6f);
            for (int i = 0; i < 28; i++) {
                double a = i * Mth.TWO_PI / 28;
                level.sendParticles(RING, master.getX() + Math.cos(a) * 1.3, master.getY() + 0.08, master.getZ() + Math.sin(a) * 1.3, 0, Math.cos(a), 0, Math.sin(a), 0.35);
            }
            if (!arriving) sound(SoundEvents.BEACON_DEACTIVATE, 1f, 1.6f);
        }
        if (!whis && arriving && t == 54) sound(SoundEvents.CAT_AMBIENT, 0.8f, 0.5f);
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        master.level().playSound(null, master.getX(), master.getEyeY(), master.getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }

    // ── Guardado: solo su punto, por si se descarga a mitad de un paseo ──────

    public void save(CompoundTag tag) {
        if (home == null || atHome()) return;
        tag.putDouble("HomeX", home.x);
        tag.putDouble("HomeY", home.y);
        tag.putDouble("HomeZ", home.z);
        // Dónde estaba al guardar: el punto se recupera RELATIVO a esto, así una copia en una estructura no lo manda al original.
        tag.putDouble("SavedX", master.getX());
        tag.putDouble("SavedY", master.getY());
        tag.putDouble("SavedZ", master.getZ());
    }

    public void load(CompoundTag tag) {
        home = null;
        expected = null;
        if (!tag.contains("HomeX")) return;
        Vec3 saved = new Vec3(tag.getDouble("HomeX"), tag.getDouble("HomeY"), tag.getDouble("HomeZ"));
        if (tag.contains("SavedX")) {
            home = master.position().add(saved.subtract(tag.getDouble("SavedX"), tag.getDouble("SavedY"), tag.getDouble("SavedZ")));
        } else if (saved.distanceTo(master.position()) <= OLD_SAVE_REACH) {
            home = saved;
        }
    }
}
