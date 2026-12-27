package com.hmc.zenkai.feature.forms;

import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModDamageTypes;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Cortar la cola a un Oozaru (canon: Yajirobe a Vegeta, Kami a Goku). Un Disco o una técnica de tajo que entre POR LA ESPALDA la
 * corta: el Oozaru cae en el acto y no vuelve hasta que Kami la haga crecer. Solo en Oozaru o Súper Oozaru (decisión del usuario,
 * 2026-12-27): fuera de ahí nadie pierde la cola en una pelea cualquiera.
 */
public final class TailCut {
    private TailCut() {}

    /** Coseno mínimo entre el rumbo del golpe y la mirada de la víctima para contar como espalda (unos 60 grados a cada lado). */
    private static final double BEHIND_COS = 0.5;

    private static final List<ResourceKey<DamageType>> CUTS = List.of(ModDamageTypes.KI_DISK, ModDamageTypes.RISING_SLASH,
            ModDamageTypes.CROSS_SLASH, ModDamageTypes.SPIN_SLASH, ModDamageTypes.SKY_CLEAVE, ModDamageTypes.LIGHT_BLADE);

    /** Llamado con el golpe ya cobrado (CombatZenkaiHooks): uno parado, esquivado o sin daño no corta nada. */
    public static boolean onHurt(ServerPlayer victim, DamageSource source) {
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(victim);
        if (stats.getRace() != Race.SAIYAN || !stats.hasTail()) return false;
        PlayerFormAttachment form = victim.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        ResourceLocation id = form.getFormId();
        if (!FormIds.OOZARU.equals(id) && !FormIds.SUPER_OOZARU.equals(id)) return false;
        if (CUTS.stream().noneMatch(source::is) || !fromBehind(victim, source)) return false;

        stats.setHasTail(false);
        form.forceBase();
        PlayerLifeCycle.sync(victim);
        PlayerLifeCycle.syncFormToTrackersAndSelf(victim);
        Vec3 at = victim.position().add(0, victim.getBbHeight() * 0.4, 0);
        victim.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 3, 0.4, 0.3, 0.4, 0.0);
        victim.serverLevel().playSound(null, at.x, at.y, at.z, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.4f, 0.6f);
        victim.sendSystemMessage(Component.translatable("messages.zenkai.tail_cut"));
        if (source.getEntity() instanceof ServerPlayer cutter) {
            cutter.sendSystemMessage(Component.translatable("messages.zenkai.tail_cut.by_you", victim.getDisplayName()));
        }
        return true;
    }

    private static boolean fromBehind(ServerPlayer victim, DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct == null) return false;
        // Lo lanzado cuenta por su rumbo (un disco teledirigido puede entrar por detrás); un tajo, por dónde está quien lo da.
        Vec3 dir = direct != source.getEntity() && direct.getDeltaMovement().horizontalDistanceSqr() > 1.0E-4
                ? direct.getDeltaMovement() : victim.position().subtract(direct.position());
        dir = new Vec3(dir.x, 0, dir.z);
        if (dir.lengthSqr() < 1.0E-6) return false;
        return dir.normalize().dot(Vec3.directionFromRotation(0f, victim.getYRot())) >= BEHIND_COS;
    }
}
