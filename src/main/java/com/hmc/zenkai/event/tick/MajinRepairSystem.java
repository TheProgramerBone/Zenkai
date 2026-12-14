package com.hmc.zenkai.event.tick;

import com.hmc.zenkai.content.item.ScouterItem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.combat.InCombatState;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.RacePassives;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/**
 * El Majin repara con su masa la armadura que lleva puesta (línea de su pasiva «Cuerpo elástico»): fuera de combate,
 * cada pulso devuelve unos puntos de durabilidad a cada pieza y cobra ki por punto. Sin ki no repara. El scouter
 * queda fuera: romperse y repararse es parte de su diseño (ScouterRepair).
 */
public final class MajinRepairSystem {
    private MajinRepairSystem() {}

    /** Ticks entre pulsos. */
    public static final int PERIOD = 40;

    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public static void tick(TickCtx c) {
        if (c.p().tickCount % PERIOD != 0 || !(c.p() instanceof ServerPlayer sp)) return;
        repair(sp);
    }

    /** Un pulso de reparación. @return durabilidad devuelta en el conjunto de las piezas. */
    public static int repair(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen() || att.getRace() != Race.MAJIN || InCombatState.isInCombat(sp)) return 0;
        int perPiece = RacePassives.majinArmorRepair(sp);
        int kiPerPoint = (int) Math.max(1, Math.round(att.getEnergyMax() * RacePassives.MAJIN_ARMOR_REPAIR_KI));
        int total = 0;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = sp.getItemBySlot(slot);
            if (!(stack.getItem() instanceof ArmorItem) || stack.getItem() instanceof ScouterItem || !stack.isDamaged()) continue;
            int points = Math.min(Math.min(perPiece, stack.getDamageValue()), att.getEnergy() / kiPerPoint);
            if (points <= 0) break;
            stack.setDamageValue(stack.getDamageValue() - points);
            att.consumeEnergy(points * kiPerPoint);
            total += points;
        }
        return total;
    }
}
