package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.armor.ImbuedAttributes;
import com.hmc.zenkai.feature.combat.DashServer;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Qué marca lleva encima cada presa mientras el Majin tiene seleccionada la Absorción o el Rayo de caramelo. Lo decide el
 * servidor con las mismas reglas que el golpe ({@link MajinAbsorption#refusal}): el cliente no sabe el PL, la vida real
 * ni a quién protege la party.
 */
public final class MajinMarks {
    private MajinMarks() {}

    /** Si lanzas la técnica ahora, la traga (o la vuelve dulce). */
    public static final int CATCHABLE = 1;
    /** Ese tipo de criatura todavía no ha pagado sus puntos permanentes. */
    public static final int BONUS = 2;
    /** Acompaña a {@link #CATCHABLE}: con un toque no llega, hay que cargar el alcance. El cliente apaga la gota. */
    public static final int FAR = 4;

    /** Como mucho estas presas por petición, las más cercanas. */
    private static final int MAX_MARKS = 40;
    private static final int MIN_TICKS_BETWEEN = 3;

    private static final Map<ServerPlayer, Long> LAST = new WeakHashMap<>();

    /** Marcas (bits) de una presa para la técnica seleccionada; 0 = ninguna. */
    public static int marks(ServerPlayer owner, LivingEntity target, PhysicalTechnique tech) {
        if (!MajinAbsorption.canEverSwallow(owner, target)) return 0;
        int bits = 0;
        boolean boss = MajinCatalog.isBoss(target.getType());
        if (!(boss && tech == PhysicalTechnique.CANDY_BEAM) && MajinAbsorption.refusal(owner, target) == null
                && !(target instanceof ServerPlayer p
                        && (PhysicalCombatServer.hasIFrames(p.getUUID()) || DashServer.hasIFrames(p)))
                && canUseNow(owner, tech)) {
            bits |= CATCHABLE;
            // Se mide de los ojos a la hitbox con el alcance SIN cargar. Con el cargado (el del barrido de scan) la gota
            // prometía hasta 20 bloques y un toque dejaba caer la masa a los 10.
            double tap = tech.range();
            if (target.getBoundingBox().distanceToSqr(owner.getEyePosition()) > tap * tap) bits |= FAR;
        }
        var type = target.getType();
        boolean taken = PlayerStatsAttachment.get(owner).flags().getAbsorbedTypes()
                .contains(MajinCatalog.key(type, MajinCatalog.raceOf(target)));
        if (!taken && java.util.Arrays.stream(ImbuedAttributes.IMBUABLE)
                .anyMatch(a -> MajinCatalog.yieldFor(type).getOrDefault(a, 0) > 0)) {
            bits |= BONUS;
        }
        return bits;
    }

    /** ¿Saldría ahora mismo la técnica? Sin enfriamiento y con la estamina y el ki que cuesta. */
    private static boolean canUseNow(ServerPlayer sp, PhysicalTechnique tech) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int ki = tech == PhysicalTechnique.CANDY_BEAM ? MajinCandyBeam.kiCost(att) : MajinAbsorption.kiCost(att);
        return PhysicalCombatServer.isReady(sp, tech) && att.getEnergy() >= ki
                && att.getStamina() >= PhysicalCombatServer.staminaCost(att, tech);
    }

    /**
     * Presas a la vista y al alcance máximo (cargado), de cerca a lejos: id de entidad y bits. Vacío = ya no hay ninguna y
     * el cliente debe borrar las suyas; null = petición demasiado seguida, no se contesta.
     */
    public static Map<Integer, Integer> scan(ServerPlayer sp, PhysicalTechnique tech) {
        Map<Integer, Integer> out = new LinkedHashMap<>();
        if (!tech.chargesRange() || !ServerConfig.majinAbsorbEnabled()) return out;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (att.getRace() != Race.MAJIN || !att.techniques().isUnlocked(tech)) return out;
        long now = sp.level().getGameTime();
        Long last = LAST.get(sp);
        if (last != null && now >= last && now - last < MIN_TICKS_BETWEEN) return null;
        LAST.put(sp, now);

        double reach = tech.range() * PhysicalTechnique.RANGE_CHARGE_MAX;
        sp.level().getEntitiesOfClass(LivingEntity.class, sp.getBoundingBox().inflate(reach),
                        e -> e != sp && e.isAlive() && !e.isInvisible() && e.distanceToSqr(sp) <= reach * reach)
                .stream()
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(sp)))
                .filter(sp::hasLineOfSight)
                .forEach(e -> {
                    if (out.size() >= MAX_MARKS) return;
                    int bits = marks(sp, e, tech);
                    if (bits != 0) out.put(e.getId(), bits);
                });
        return out;
    }
}
