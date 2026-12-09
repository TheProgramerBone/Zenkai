package com.hmc.zenkai.feature.machine;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.InventoryCarrier;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;

/**
 * Botín y XP de las muertes de la torreta (Módulo de torreta, 0.7.2). La muerte ocurre DENTRO del golpe, así que basta
 * con recordar qué torreta está golpeando y a quién mientras dura ese golpe: los eventos de botín y de XP que salten ahí
 * son suyos. El Saqueo no puede ser el encantamiento (el disparo no lleva causante): suma de 0 a N unidades a cada botín
 * apilable, nunca a los jefes.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class TurretLoot {
    private TurretLoot() {}

    /** {@code carried}: las pilas que la víctima llevaba encima ANTES del golpe, por identidad. El saqueo no las toca. */
    private record Strike(ServerLevel level, BlockPos turret, LivingEntity victim, Set<ItemStack> carried) {}

    private static Set<ItemStack> carriedBy(LivingEntity e) {
        Set<ItemStack> out = Collections.newSetFromMap(new IdentityHashMap<>());
        for (EquipmentSlot slot : EquipmentSlot.values()) out.add(e.getItemBySlot(slot));
        if (e instanceof InventoryCarrier carrier) {
            for (int i = 0; i < carrier.getInventory().getContainerSize(); i++) out.add(carrier.getInventory().getItem(i));
        }
        out.removeIf(ItemStack::isEmpty);
        return out;
    }

    /** Solo el hilo del servidor; se restaura al salir por si un golpe provoca otro. */
    @Nullable private static Strike current;

    public static void during(ServerLevel level, BlockPos turret, LivingEntity victim, Runnable hit) {
        Strike before = current;
        current = new Strike(level, turret, victim, carriedBy(victim));
        try {
            hit.run();
        } finally {
            current = before;
        }
    }

    @Nullable
    private static KiTurretBlockEntity turretKilling(LivingEntity dead) {
        Strike s = current;
        if (s == null || s.victim() != dead || !s.level().isLoaded(s.turret())) return null;
        return s.level().getBlockEntity(s.turret()) instanceof KiTurretBlockEntity be ? be : null;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDrops(LivingDropsEvent e) {
        KiTurretBlockEntity be = turretKilling(e.getEntity());
        if (be == null) return;
        int looting = e.getEntity().getType().is(Tags.EntityTypes.BOSSES) ? 0 : be.lootingLevel();
        boolean collects = be.collects();
        Set<ItemStack> carried = current == null ? Set.of() : current.carried();
        for (Iterator<ItemEntity> it = e.getDrops().iterator(); it.hasNext(); ) {
            ItemEntity drop = it.next();
            ItemStack stack = drop.getItem().copy();
            // Solo el botín propio del mob: lo recogido del suelo se multiplicaba con cada muerte.
            if (looting > 0 && stack.getMaxStackSize() > 1 && !carried.contains(drop.getItem())) {
                stack.setCount(Math.min(stack.getMaxStackSize(), stack.getCount() + e.getEntity().getRandom().nextInt(looting + 1)));
            }
            if (collects) stack = be.storeLoot(stack);
            if (stack.isEmpty()) it.remove();
            else drop.setItem(stack);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onExperience(LivingExperienceDropEvent e) {
        KiTurretBlockEntity be = turretKilling(e.getEntity());
        if (be == null || !be.collects()) return;
        be.storeXp(e.getDroppedExperience());
        e.setCanceled(true);
    }
}
