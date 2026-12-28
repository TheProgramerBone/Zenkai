package com.hmc.zenkai.feature.master.scene;

import com.hmc.zenkai.feature.master.MasterFavors;
import com.hmc.zenkai.feature.master.MasterGifts;
import com.hmc.zenkai.config.ServerConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Lo que hace un maestro mientras cumple un servicio. El clip se llama como la constante: {@code scene.<nombre>} en el archivo
 * de animación del maestro (GeckoLib) o {@code zenkai.master_<nombre>} (Goku, Vegeta y Freezer, que son el cuerpo del jugador).
 * Los escribe {@code tools/gen_master_scenes.py}, con los MISMOS ticks que aquí: cambiar una duración es cambiarla en los dos.
 */
public enum MasterScene {
    BILLS_CURIOUS(90), BILLS_DEVOUR(64), BILLS_AWE(108), BILLS_BORED(64), BILLS_DISGUST(84),
    WHIS_WARD(60),
    VEGETA_MOON(50, 30), VEGETA_FLASK(50),
    GOKU_TRAVEL(80, 54),
    ROSHI_MILK(80),
    KAMI_PURIFY(80),
    TORIBOT_REDRAW(80),
    /** En bucle: dura lo que tarde la búsqueda (KaioStructures la termina). */
    KAIO_LISTEN(0), KAIO_FOUND(30),
    KORIN_SENZU(84), KORIN_CLOUD(96),
    /** La prueba del agua ({@link KorinTrial}): en bucle, cambia de una a otra según lo que pase. */
    KORIN_TAKE(0), KORIN_IDLE(0), KORIN_OFFER(0), KORIN_AWAY(0), KORIN_FEINT(0), KORIN_FEINT_AGAIN(0), KORIN_WATCH(0),
    KORIN_YIELD(30),
    GURU_UNLEASH(80), GURU_HARVEST(80),
    FREEZER_ESCORT(40, 26),
    KAIO_WRISTBANDS(80), ROSHI_SHELL(80), PICCOLO_CAPE(70, 52),
    BABIDI_MARK(96, 66),
    /** Lecciones de postura (feature/pose/PoseLessons): se aprende a mitad y se queda posando. */
    POSE_TWO_FINGERS(100, 60), POSE_DUEL(100, 60), POSE_FINAL_FLASH(100, 60), POSE_KAMEHAMEHA(100, 60),
    POSE_CLAW(100, 60), POSE_MAKANKOSAPPO(100, 60), POSE_CROSSED_ARMS(100, 60), POSE_SPIRIT_BOMB(100, 60),
    POSE_PERFECT(100, 60), POSE_MAJIN(100, 60), POSE_CRANE(100, 60), POSE_ATTENDANT(100, 60),
    POSE_HAKAI(100, 60), POSE_FRIEZA(100, 60);

    /** Duración en ticks; 0 = en bucle hasta que alguien la termine. */
    public final int ticks;
    /** Tick en el que se cumple el servicio. Casi siempre el último; antes solo si el gesto ES el servicio (lanzar la luna). */
    public final int cue;

    MasterScene(int ticks) { this(ticks, ticks); }

    MasterScene(int ticks, int cue) { this.ticks = ticks; this.cue = cue; }

    public String clip() { return name().toLowerCase(Locale.ROOT); }

    public static @Nullable MasterScene byClip(String clip) {
        for (MasterScene s : values()) if (s.clip().equals(clip)) return s;
        return null;
    }

    /** La escena de un servicio, o null si se cumple al instante. {@code stack} = lo que el jugador le entrega. */
    public static @Nullable MasterScene of(ServerPlayer sp, String master, String service, ItemStack stack) {
        if (service.startsWith("pose_")) return byClip(service);
        return switch (master + "/" + service) {
            case "bills/offering" -> reaction(sp, stack);
            case "whis/ward" -> WHIS_WARD;
            case "vegeta/moon" -> VEGETA_MOON;
            case "vegeta/pride" -> VEGETA_FLASK;
            case "goku/last_death" -> GOKU_TRAVEL;
            case "roshi/milk" -> ROSHI_MILK;
            case "kami/purify" -> KAMI_PURIFY;
            case "toribot/redraw" -> TORIBOT_REDRAW;
            case "korin/senzu" -> KORIN_SENZU;
            case "korin/kintoun" -> KORIN_CLOUD;
            case "guru/unleash" -> GURU_UNLEASH;
            case "guru/harvest" -> GURU_HARVEST;
            case "freezer/escort" -> FREEZER_ESCORT;
            case "kaio/wristbands" -> KAIO_WRISTBANDS;
            case "roshi/shell" -> ROSHI_SHELL;
            case "piccolo/cape" -> PICCOLO_CAPE;
            case "babidi/mark" -> BABIDI_MARK;
            default -> null;
        };
    }

    /** Bills reacciona a lo que come: riquísima, mala, nueva o ya conocida. */
    static @Nullable MasterScene reaction(ServerPlayer sp, ItemStack stack) {
        var food = stack.getFoodProperties(sp);
        if (food == null) return null;
        int points = MasterGifts.foodPoints(food);
        boolean known = MasterFavors.tasted(sp).contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        if (points >= ServerConfig.billsMaxFoodPoints()) return known ? BILLS_DEVOUR : BILLS_AWE;
        if (points <= 1) return BILLS_DISGUST;
        return known ? BILLS_BORED : BILLS_CURIOUS;
    }
}
