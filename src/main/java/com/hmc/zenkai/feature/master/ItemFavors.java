package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.compat.CuriosCompat;
import com.hmc.zenkai.content.item.ScouterItem;
import com.hmc.zenkai.feature.sense.ScouterStacks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** Servicios de maestro que arreglan un objeto: Tori-Bot (repara), Kami (purifica) y Freezer (scouter). */
public final class ItemFavors {
    private ItemFavors() {}

    /** ¿Le falta algo que arreglar? Un scouter roto no tiene durabilidad: su avería es un componente. */
    public static boolean needsRepair(ItemStack stack) {
        return stack.isDamaged() || stack.getItem() instanceof ScouterItem && ScouterStacks.isBroken(stack);
    }

    public static void repair(ItemStack stack) {
        if (stack.isDamaged()) stack.setDamageValue(0);
        if (stack.getItem() instanceof ScouterItem) ScouterStacks.repair(stack);
    }

    /** El scouter roto del jugador: el puesto primero y luego el inventario. EMPTY si no hay. */
    public static ItemStack brokenScouter(ServerPlayer sp) {
        ItemStack worn = ScouterStacks.equipped(sp);
        if (!worn.isEmpty() && ScouterStacks.isBroken(worn)) return worn;
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            ItemStack s = sp.getInventory().getItem(i);
            if (s.getItem() instanceof ScouterItem && ScouterStacks.isBroken(s)) return s;
        }
        return ItemStack.EMPTY;
    }

    public static boolean isCursed(ItemStack stack) {
        return EnchantmentHelper.getEnchantmentsForCrafting(stack).keySet().stream().anyMatch(e -> e.is(EnchantmentTags.CURSE));
    }

    /**
     * El objeto maldito que Kami purificaría: el de la mano y, si no, lo puesto. Lo puesto importa porque la maldición de
     * ligamiento impide quitárselo para llevarlo en la mano.
     */
    public static ItemStack cursed(ServerPlayer sp) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack s = sp.getItemBySlot(slot);
            if (isCursed(s)) return s;
        }
        for (String slot : CuriosCompat.allSlots(sp).stream().map(CuriosCompat.Equipped::id).distinct().toList()) {
            ItemStack s = CuriosCompat.findEquipped(sp, slot);   // el stack vivo; allSlots da copias
            if (isCursed(s)) return s;
        }
        return ItemStack.EMPTY;
    }

    public static void purify(ItemStack stack) {
        EnchantmentHelper.updateEnchantments(stack, m -> m.removeIf(e -> e.is(EnchantmentTags.CURSE)));
    }
}
