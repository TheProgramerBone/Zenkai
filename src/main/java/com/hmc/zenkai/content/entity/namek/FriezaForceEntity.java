package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

/**
 * Hombres de Freezer: Dodoria, Cui, Guldo, Recoome, Burter, Jeice y Ginyu comparten esta clase (Zarbon la amplía con su forma
 * monstruo). Lo que los distingue es su ficha de {@code zenkai_entities}, su talla y su modelo.
 * Es {@link Enemy} para que los guerreros namekianos los ataquen y los aldeanos de Namek huyan con las reglas que ya tienen.
 */
public class FriezaForceEntity extends ZenkaiDefaultMob implements Enemy {

    public FriezaForceEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
    }

    /**
     * Con el scouter del mod en la ranura de casco: es el ítem, no una pieza del modelo (usuario 2026-12-23), así que se puede
     * quitar, cambiar o caer como cualquier casco. En el constructor para que valga con huevo, {@code /summon} o por código; lo
     * guardado se lee después y manda.
     *
     * @param lens          color del cristal (RGB)
     * @param scouterHeight ajuste vertical hasta los ojos de esta cabeza ({@code zenkai:scouter_height})
     */
    public FriezaForceEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level, int lens, float scouterHeight) {
        this(type, level);
        ItemStack scouter = new ItemStack(ModItems.SCOUTER.get());
        scouter.set(DataComponents.DYED_COLOR, new DyedItemColor(lens, true));
        scouter.set(ModDataComponents.SCOUTER_HEIGHT.get(), scouterHeight);
        setItemSlot(EquipmentSlot.HEAD, scouter);
    }

    @Override
    protected void registerGoals() {
        registerCombatGoals(1.1D);
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, FriezaForceEntity.class).setAlertOthers());
        // Como los piglins: a los suyos no los busca; si le pegan, HurtByTargetGoal responde igual y avisa a los demás.
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                p -> !com.hmc.zenkai.feature.player.PlayerStatsAttachment.get((Player) p).isFriezaForce()));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, NamekianWarriorEntity.class, true));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, NamekianEntity.class, true));
    }

    @Override
    public boolean isAlliedTo(@NotNull Entity entity) {
        return super.isAlliedTo(entity) || entity instanceof FriezaForceEntity;
    }

    /** Personajes con nombre: no desaparecen al alejarse. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    /** @param scale talla frente a un jugador (el modelo mide siempre lo mismo) */
    public static AttributeSupplier.Builder createAttributes(double scale) {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 60.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 7.0)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.SCALE, scale);
    }
}
