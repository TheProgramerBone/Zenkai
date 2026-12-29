package com.hmc.zenkai.client.face;

import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Qué cara pone cada maestro en cada momento de su escena de servicio. Solo cliente y sin red: sale del clip y del tick en que va.
 * Fuera de escena, o antes del primer gesto, no hay ninguno y se ve su cara de siempre.
 *
 * Dos clases de cara. {@code eyes}/{@code mouth} son rasgos del catálogo, para quien lo usa (Goku, Vegeta y Freezer, Whis y los
 * ojos de Bills, que tiene los suyos en {@code bills_eyes_<rasgo>.png} porque su esclerótica no es blanca). {@code painted} es el sufijo de una textura {@code <maestro>_face_<gesto>.png}, para quien la lleva pintada
 * ({@code tools/gen_caras_escenas.py}). Los ticks son los de {@code tools/gen_master_scenes.py}. Guía: mundo/sistemas-de-juego.md.
 */
public final class MasterFaces {
    private MasterFaces() {}

    /** Un gesto desde el tick {@code from}; null = ese rasgo se queda como siempre. */
    public record Gesture(int from, @Nullable String eyes, @Nullable String mouth, @Nullable String painted) {}

    private static final Map<String, List<Gesture>> SCENES = new HashMap<>();

    /** Escenas que se van apuntando con llamadas encadenadas. */
    private static final class Track {
        private final List<Gesture> list = new ArrayList<>();

        Track(String clip) { SCENES.put(clip, list); }

        Track look(int from, @Nullable String eyes, @Nullable String mouth) { return add(from, eyes, mouth, null); }
        Track paint(int from, @Nullable String painted) { return add(from, null, null, painted); }

        Track add(int from, @Nullable String eyes, @Nullable String mouth, @Nullable String painted) {
            list.add(new Gesture(from, eyes, mouth, painted));
            return this;
        }

        /** Alterna dos gestos pintados: masticar, reírse, hablar. */
        Track loop(int from, int to, int step, @Nullable String eyes, @Nullable String a, @Nullable String b) {
            for (int t = from, i = 0; t < to; t += step, i++) add(t, eyes, null, i % 2 == 0 ? a : b);
            return this;
        }
    }

    static {
        // Bills: los ojos son del catálogo y el hocico, pintado.
        new Track("bills_curious").look(6, "wide", null).look(32, "closed", null).look(46, "wide", null)
                .loop(53, 58, 3, "wide", "open", "chew").loop(59, 71, 3, "closed", "open", "chew")
                .loop(71, 82, 3, "closed", "open", "chew").add(82, null, null, "smile");
        new Track("bills_devour").add(9, "wide", null, "open").loop(18, 46, 2, "closed", "open", "chew")
                .add(46, "closed", null, "smile").add(52, "closed", null, "open").add(57, null, null, "smile");
        new Track("bills_awe").look(6, "wide", null).look(32, "closed", null).add(53, "sparkle", null, "open")
                .loop(62, 90, 2, "closed", "open", "chew").add(90, "closed", null, "smile").add(96, "closed", null, "open")
                .add(101, "sparkle", null, "smile");
        new Track("bills_bored").look(4, "lidded", null).add(24, "lidded", null, "open").loop(30, 54, 4, "lidded", "chew", null)
                .look(54, "lidded", null);
        new Track("bills_disgust").look(4, "narrow", null).add(20, "closed", null, "grimace").add(38, "narrow", null, "grimace")
                .add(50, "closed", null, "open").add(54, "wide", null, "grimace").add(60, "closed", null, "chew")
                .add(64, "closed", null, "grimace").look(76, "narrow", null);
        new Track("whis_ward").look(4, "closed", null).look(16, null, "small").look(24, "closed", "neutral").look(51, "soft", "smile");
        new Track("vegeta_moon").look(4, "narrow", "smirk").look(22, "wide", "yell").look(32, "fierce", "smirk");
        new Track("vegeta_flask").look(2, "closed", "stoic").look(16, "narrow", "smirk").look(30, "fierce", "shout").look(37, "narrow", "smirk");
        new Track("goku_travel").look(4, "alert", "open_smile").look(16, "closed", null).look(48, "alert", null);
        new Track("freezer_escort").look(2, "tyrant", "cruel").look(20, "tyrant", "cruel").look(24, "tyrant", "open_smile").look(33, "narrow", "smirk");
        new Track("piccolo_cape").look(3, "closed", "stoic").look(26, "narrow", "smirk").look(46, "fierce", "shout").look(58, "narrow", "smirk");
        new Track("roshi_shell").paint(10, "effort").paint(26, "surprise").loop(33, 50, 3, null, "laugh", null).paint(50, "proud").paint(60, "effort").paint(75, "proud");
        new Track("roshi_milk").paint(17, "surprise").paint(29, null).paint(32, "laugh").paint(46, "proud").paint(60, "laugh").paint(68, "proud");
        new Track("kami_purify").paint(4, "pray").loop(14, 44, 5, null, "chant", "pray").paint(44, "chant").paint(52, "smile");
        new Track("toribot_redraw").paint(6, "focus").loop(16, 57, 4, null, "work", "focus").paint(58, "shine").loop(66, 76, 4, null, "work", "shine").paint(76, "happy");
        new Track("kaio_listen").paint(0, "quiet");
        new Track("kaio_found").paint(0, "yell").paint(10, null);
        new Track("kaio_wristbands").paint(6, "quiet").paint(13, null).paint(21, "yell").paint(30, "strain").paint(56, "yell").paint(66, "hmm").paint(74, null);
        new Track("korin_senzu").loop(12, 32, 8, null, "open", "nod").paint(32, "nod").loop(46, 71, 6, null, "laugh", null).paint(71, "laugh");
        new Track("korin_away").paint(0, "laugh").paint(16, null);
        new Track("korin_yield").paint(2, "nod").paint(14, "laugh").paint(28, null);
        new Track("korin_cloud").paint(10, "open").paint(20, null).paint(30, "laugh").paint(48, null).paint(76, "laugh");
        new Track("guru_unleash").paint(6, "rest").paint(58, "awake").paint(68, "smile");
        new Track("guru_harvest").paint(6, "rest").paint(54, "awake").paint(62, "smile");
        new Track("babidi_mark").loop(4, 17, 3, null, "cackle", null).paint(18, null).loop(20, 50, 4, null, "chant", null)
                .paint(50, "cast").loop(68, 96, 3, null, "cackle", "cast");
        life();
    }

    /** Lo que hacen por su cuenta (tools/master_life_clips.py). */
    private static void life() {
        new Track("idle_bills").look(6, "lidded", null).add(13, "closed", null, "open").add(31, "lidded", null, null).look(46, "closed", null).look(74, "lidded", null).look(86, null, null);
        new Track("arrive_bills").look(0, "closed", null).look(40, "lidded", null).add(53, "closed", null, "open").add(71, "lidded", null, null);
        new Track("depart_bills").look(4, "lidded", null).look(28, null, null).look(40, "closed", null);
        new Track("idle_whis").look(12, "closed", "smile").look(48, "soft", "smile").look(58, "closed", "small");
        new Track("arrive_whis").look(0, "closed", "smile").look(42, "soft", "smile").look(58, "closed", "smile").look(76, "soft", "smile");
        new Track("depart_whis").look(4, "closed", "smile").look(20, "soft", "smile").look(38, "closed", "smile");
        new Track("idle_kaio").paint(4, "hmm").loop(20, 60, 3, null, null, "yell").paint(60, null);
        new Track("idle_korin").loop(8, 38, 4, null, "open", "laugh").paint(38, "laugh").paint(70, null);
        new Track("idle_kami").paint(18, "pray").paint(56, null).paint(62, "smile");
        new Track("idle_toribot").paint(6, "focus").loop(16, 54, 4, null, "work", "focus").paint(56, "shine").paint(70, "happy");
        new Track("idle_guru").paint(40, "rest").paint(94, "awake").paint(108, "smile");
        new Track("idle_roshi").paint(76, "surprise").paint(96, null);
        new Track("idle_babidi").loop(5, 36, 6, null, "cast", null).loop(38, 66, 3, null, "cackle", "cast");
        new Track("idle_cell_arms").paint(8, "smirk").paint(20, "closed").paint(34, "smirk").paint(82, null);
        new Track("idle_cell_wings").paint(4, "closed").paint(34, "effort").paint(80, "smirk").paint(92, null);
        new Track("idle_cell_taunt").paint(8, "smirk").loop(26, 53, 4, null, "laugh", "smirk").paint(54, "smirk").paint(78, null);
        new Track("idle_goku").look(8, "closed", null).look(46, "alert", null).look(52, "alert", "open_smile").look(74, null, null);
        new Track("idle_vegeta").look(8, "closed", "stoic").look(28, "narrow", "stoic").look(62, "closed", "stoic").look(78, null, null);
        new Track("idle_freezer").look(8, "narrow", "smirk").look(54, "tyrant", "cruel").look(78, null, null);
        new Track("idle_piccolo").look(12, "closed", "stoic").look(146, null, null);
    }

    /** El gesto de {@code entity} ahora mismo, o null si pone su cara de siempre. */
    public static @Nullable Gesture now(Entity entity) {
        if (!(entity instanceof ZenkaiMasterEntity master) || master.shownClip().isEmpty() || !ClientConfig.faceExpressions()) return null;
        return at(master.shownClip(), master.sceneAge());
    }

    static @Nullable Gesture at(String clip, int age) {
        List<Gesture> track = SCENES.get(clip);
        if (track == null) return null;
        Gesture current = null;
        for (Gesture g : track) {
            if (g.from() > age) break;
            current = g;
        }
        return current;
    }
}
