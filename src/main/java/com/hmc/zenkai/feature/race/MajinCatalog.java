package com.hmc.zenkai.feature.race;

import java.util.Locale;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.armor.ImbuedAttributes;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModDataMaps;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.EnumMap;
import java.util.Map;

/**
 * Catálogo de presas del Majin: la PRIMERA vez que absorbe cada tipo de criatura gana puntos de atributo para siempre.
 * Uno por tipo (repetir presa no suma), así que premia variar y no farmear. Los puntos entran en la misma capa que la
 * armadura imbuida (antes de StatSynergy y de las formas, por eso no se diluyen al transformarse). Sin tope (2026-12-14):
 * cada tipo paga una sola vez, así que el total ya está acotado por las criaturas que existan.
 *
 * Cuánto da cada tipo: data map {@code zenkai:absorb_yields} (datapack o addon); sin entrada, se deduce de las
 * estadísticas base de la criatura ({@link #derive}), así las de otros mods también varían.
 * Lo que se guarda son los TIPOS absorbidos (PlayerStateFlags), no los puntos: rebalancear el data map vale también
 * para lo ya absorbido.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MajinCatalog {
    private MajinCatalog() {}

    public static boolean isBoss(EntityType<?> type) {
        return type.is(ModTags.EntityTypes.BOSSES) || type.is(Tags.EntityTypes.BOSSES);
    }

    /** Puntos que da un tipo de criatura. */
    public static Map<ZenkaiAttributes, Integer> yieldFor(EntityType<?> type) {
        Map<ZenkaiAttributes, Integer> mapped = type.builtInRegistryHolder().getData(ModDataMaps.ABSORB_YIELDS);
        if (mapped != null) return mapped;
        if (isBoss(type)) return Map.of(ZenkaiAttributes.STRENGTH, 4, ZenkaiAttributes.CONSTITUTION, 4);
        if (type == EntityType.PLAYER) return Map.of(ZenkaiAttributes.WILLPOWER, 5);
        boolean hostile = type.getCategory() == MobCategory.MONSTER;
        // Solo lo vivo tiene atributos base; los de otros mods entran aquí por el mismo registro que los de vanilla.
        @SuppressWarnings("unchecked")
        EntityType<? extends LivingEntity> living = (EntityType<? extends LivingEntity>) type;
        if (!DefaultAttributes.hasSupplier(type)) return derive(0, 0, 0, false, hostile);
        AttributeSupplier base = DefaultAttributes.getSupplier(living);
        return derive(value(base, Attributes.MAX_HEALTH), value(base, Attributes.ATTACK_DAMAGE),
                value(base, Attributes.MOVEMENT_SPEED), base.hasAttribute(Attributes.FLYING_SPEED), hostile);
    }

    private static double value(AttributeSupplier base, Holder<Attribute> attribute) {
        return base.hasAttribute(attribute) ? base.getBaseValue(attribute) : 0.0;
    }

    /**
     * Puntos según cómo es la criatura: mucha vida da CON, pegar fuerte FUE y ser rápida o voladora DEX (se suman). Si
     * no destaca en nada, un punto. VOL y ESP solo salen del data map: ningún atributo dice si una criatura usa magia.
     */
    public static Map<ZenkaiAttributes, Integer> derive(double health, double damage, double speed, boolean flies,
                                                        boolean hostile) {
        Map<ZenkaiAttributes, Integer> out = new EnumMap<>(ZenkaiAttributes.class);
        int con = health >= 100 ? 4 : health >= 40 ? 3 : health >= 24 ? 2 : 0;
        int str = damage >= 10 ? 4 : damage >= 6 ? 3 : damage >= 3 ? 2 : 0;
        int dex = flies || speed >= 0.3 ? (hostile ? 2 : 1) : 0;
        if (con > 0) out.put(ZenkaiAttributes.CONSTITUTION, con);
        if (str > 0) out.put(ZenkaiAttributes.STRENGTH, str);
        if (dex > 0) out.put(ZenkaiAttributes.DEXTERITY, dex);
        if (out.isEmpty()) out.put(hostile ? ZenkaiAttributes.STRENGTH : ZenkaiAttributes.CONSTITUTION, 1);
        return out;
    }

    /** Vida base de una especie, antes de fichas y escalados. */
    @SuppressWarnings("unchecked")
    public static double baseHealth(EntityType<?> type) {
        return DefaultAttributes.hasSupplier(type)
                ? value(DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type), Attributes.MAX_HEALTH) : 0.0;
    }

    /** Total de puntos de atributo que paga un tipo (para llenar la barra de Saciedad). */
    public static int pointsOf(EntityType<?> type) {
        int sum = 0;
        Map<ZenkaiAttributes, Integer> given = yieldFor(type);
        for (ZenkaiAttributes a : ImbuedAttributes.IMBUABLE) sum += Math.max(0, given.getOrDefault(a, 0));
        return sum;
    }

    /** Bono del catálogo: los puntos ganados. Vacío si no es Majin. */
    public static Map<ZenkaiAttributes, Integer> compute(PlayerStatsAttachment att) {
        Map<ZenkaiAttributes, Integer> out = new EnumMap<>(ZenkaiAttributes.class);
        if (att.getRace() == Race.MAJIN) out.putAll(att.flags().getAbsorbedPoints());
        return out;
    }

    /** La raza que distingue a una presa jugador, o null (criaturas y jugadores sin raza). */
    public static Race raceOf(LivingEntity e) {
        if (!(e instanceof Player p)) return null;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        return att.isRaceChosen() ? att.getRace() : null;
    }

    /** Cómo se apunta en el catálogo: el tipo de criatura; a los jugadores, además, por raza (un bono por cada una). */
    public static String key(EntityType<?> type, Race race) {
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        return race == null ? id : id + "/" + race.name().toLowerCase(Locale.ROOT);
    }

    /** «Zombi», «Jugador (Saiyajin)». */
    public static Component preyName(EntityType<?> type, Race race) {
        return race == null ? type.getDescription() : Component.translatable("messages.zenkai.absorb.player_prey",
                type.getDescription(), Component.translatable("screen.zenkai.race." + race.name().toLowerCase(Locale.ROOT)));
    }

    public static boolean record(ServerPlayer sp, EntityType<?> type) {
        return record(sp, type, null);
    }

    /**
     * Apunta una presa de tipo {@code type}. Si era nueva suma sus puntos, que quedan fijados con lo que daba EN ESE
     * momento. @return true si dio puntos.
     */
    public static boolean record(ServerPlayer sp, EntityType<?> type, Race race) {
        var flags = PlayerStatsAttachment.get(sp).flags();
        if (!flags.addAbsorbedType(key(type, race))) return false;
        Map<ZenkaiAttributes, Integer> yield = new EnumMap<>(ZenkaiAttributes.class);
        Map<ZenkaiAttributes, Integer> given = yieldFor(type);
        for (ZenkaiAttributes a : ImbuedAttributes.IMBUABLE) {
            if (given.getOrDefault(a, 0) > 0) yield.put(a, given.get(a));
        }
        flags.addAbsorbedPoints(yield);
        refresh(sp);
        return !yield.isEmpty();
    }

    /** Olvida SOLO a quién se ha absorbido: los puntos se quedan y cada tipo puede volver a darlos. */
    public static void forgetCreatures(ServerPlayer sp) {
        PlayerStatsAttachment.get(sp).flags().clearAbsorbedTypes();
    }

    /** Borrón entero: criaturas, puntos ganados y la masa que quedara. */
    public static void forget(ServerPlayer sp) {
        var flags = PlayerStatsAttachment.get(sp).flags();
        forgetCreatures(sp);
        flags.clearAbsorbedPoints();
        flags.setSatiety(0.0);
        refresh(sp);
    }

    /** Recalcula el bono. @return true si cambió (ya recalculó los pools; falta sincronizar). */
    public static boolean refresh(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        return att.setAbsorbBonus(compute(att));
    }

    /** Recoge cambios que no pasan por absorber: cambio de raza, datapack recargado. */
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || sp.tickCount % 10 != 0) return;
        if (refresh(sp)) PlayerLifeCycle.sync(sp);
    }
}
