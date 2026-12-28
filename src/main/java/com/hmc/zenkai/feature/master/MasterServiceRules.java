package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.server.level.ServerPlayer;

/** Lo que la config del servidor decide sobre los servicios de maestro: cuáles se ofrecen y con qué números. */
public final class MasterServiceRules {
    private MasterServiceRules() {}

    /** Interruptor de config del que cuelga un servicio: los que van juntos comparten grupo. */
    private static String group(String master, String id) {
        if ("kaio".equals(master) && (KaioStructures.SERVICE.equals(id) || KaioStructures.RECALL.equals(id))) return "locations";
        if ("freezer".equals(master)) return "army";
        if (id.startsWith(ShadowWavesService.ID)) return ShadowWavesService.ID;
        return id;
    }

    public static boolean enabled(ServerPlayer sp, String master, String id) {
        if (ServerConfig.masterServiceEnabled(master, group(master, id))) return true;
        // Con la armada cerrada, quien ya está dentro tiene que poder salir.
        return "freezer".equals(master) && "resign".equals(id) && PlayerStatsAttachment.get(sp).isFriezaForce();
    }

    /** Cómo se agrupan en la pestaña Servicios, en este orden. */
    public enum Category { REPEATABLE, ONCE, POSE }

    /** Sale del id, así que la pantalla la calcula sola. Los de addons cuentan como repetibles. */
    public static Category category(String master, String id) {
        if (id.startsWith("pose_")) return Category.POSE;
        return switch (master + "/" + id) {
            case "kaio/wristbands", "korin/divine_water", "piccolo/cape", "roshi/shell", "babidi/mark",
                 "whis/god_ki", "bills/god_ki", "toribot/delicacy" -> Category.ONCE;
            default -> Category.REPEATABLE;
        };
    }

    /** Lo que pesa lo bastante para pedir un «¿seguro?» antes. */
    public static String view(String master, MasterService service) {
        if (service instanceof ItemChoiceService choice) return choice.view();
        if (service instanceof ShadowWavesService) return VIEW_WAVES;
        return switch (master + "/" + service.id()) {
            case "babidi/mark", "freezer/oath", "korin/divine_water" -> VIEW_CONFIRM;
            default -> "";
        };
    }

    public static final String VIEW_CONFIRM = "confirm";
    /** Elegir el nivel de las oleadas de Popo. */
    public static final String VIEW_WAVES = "waves";

    /** Los números que cita la descripción de un servicio ({@code %s} de su clave {@code .desc}). */
    static Object[] descriptionArgs(String master, String id) {
        int value = switch (master + "/" + id) {
            case "bills/offering" -> ServerConfig.billsMaxFoodPoints();
            case "guru/unleash" -> ServerConfig.guruUnleashDays();
            case "kaio/locate" -> ServerConfig.kaioLocationDays();
            case "korin/divine_water" -> ServerConfig.divineWaterPoints();
            case "toribot/redraw" -> ServerConfig.toriBotRedrawDays();
            default -> -1;
        };
        return value < 0 ? new Object[0] : new Object[]{ZenkaiNumbers.screen((long) value)};
    }
}
