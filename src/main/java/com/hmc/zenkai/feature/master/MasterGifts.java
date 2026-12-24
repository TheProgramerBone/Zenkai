package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.api.event.TPGainedEvent;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.food.FoodProperties;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/** Premios de TP de los maestros, siempre medidos en puntos de atributo: una cantidad fija no vale nada al final. */
public final class MasterGifts {
    private MasterGifts() {}

    /** Categoría de {@link TPGainedEvent} de los maestros. */
    public static final String CATEGORY = "master";

    /** Puntos que Bills da como mucho por una comida corriente; una que nunca probó vale el doble. */
    public static final int MAX_FOOD_POINTS = 5;
    /** Valor de comida que hace falta por punto. */
    private static final double FOOD_VALUE_PER_POINT = 4.0;
    /** Más allá de estos minutos, un efecto largo no suma más. */
    private static final double MAX_EFFECT_MINUTES = 5.0;

    /** Por qué no se le puede premiar (atributos al tope), o null. */
    public static @Nullable Component noRoom(ServerPlayer sp) {
        return PlayerStatsAttachment.get(sp).tpForPoints(1) > 0 ? null : Component.translatable("master.zenkai.service.maxed");
    }

    /** Da el TP que cuestan hoy {@code points} puntos y devuelve lo que sumó. */
    public static int grantPoints(ServerPlayer sp, int points) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var event = new TPGainedEvent(sp, CATEGORY, att.tpForPoints(Math.max(1, points)));
        NeoForge.EVENT_BUS.post(event);
        int tp = event.isCanceled() ? 0 : Math.max(0, event.amount());
        att.addTP(tp);
        PlayerLifeCycle.sync(sp);
        return tp;
    }

    /**
     * Puntos (1 a {@link #MAX_FOOD_POINTS}) que vale una comida, solo por lo que declara: nutrición, saturación y efectos.
     * Así sirve cualquiera de otro mod sin compatibilidad propia.
     */
    public static int foodPoints(FoodProperties food) {
        double value = food.nutrition() + food.saturation() * 0.5;
        for (var possible : food.effects()) {
            var fx = possible.effect();
            var category = fx.getEffect().value().getCategory();
            if (category == MobEffectCategory.NEUTRAL) continue;
            double minutes = fx.isInfiniteDuration() ? MAX_EFFECT_MINUTES : Math.min(MAX_EFFECT_MINUTES, fx.getDuration() / 1200.0);
            double worth = (fx.getAmplifier() + 1) * (0.5 + 0.5 * minutes) * possible.probability();
            value += category == MobEffectCategory.HARMFUL ? -worth : worth;
        }
        return (int) Math.max(1, Math.min(MAX_FOOD_POINTS, Math.ceil(value / FOOD_VALUE_PER_POINT)));
    }
}
