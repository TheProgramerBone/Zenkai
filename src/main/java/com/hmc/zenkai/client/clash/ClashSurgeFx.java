package com.hmc.zenkai.client.clash;

import com.hmc.zenkai.client.aura.AuraChargeGroundFx;
import com.hmc.zenkai.client.fx.PostFx;
import com.hmc.zenkai.content.entity.technique.ClashOrbEntity;
import com.hmc.zenkai.feature.technique.clash.ClashSurgePacket;
import com.hmc.zenkai.registry.ModParticles;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** La remontada vista desde fuera: estalla el ki de quien la usa y su mitad de la esfera se hincha. */
public final class ClashSurgeFx {
    private ClashSurgeFx() {}

    private static final int COLUMN = 26;

    public static void play(ClashSurgePacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Entity who = mc.level.getEntity(p.entityId());
        ClashOrbEntity orb = mc.level.getEntity(p.orbId()) instanceof ClashOrbEntity o ? o : null;
        if (orb != null) {
            int side = orb.sideOf(p.entityId());
            orb.surge(side);
            PostFx.shockwave(orb.position(), 3f);
            int mine = orb.sideOf(mc.player.getId());
            if (mine >= 0) ClashClientState.surge(mine == side);
        }
        if (who == null) return;
        var rnd = mc.level.random;
        // Columna de ki que sube pegada al cuerpo.
        for (int i = 0; i < COLUMN; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2, r = 0.35 + rnd.nextDouble() * 0.45;
            mc.level.addParticle(ModParticles.spark(p.rgb(), 1.1f + rnd.nextFloat() * 0.6f), who.getX() + Math.cos(ang) * r,
                    who.getY() + rnd.nextDouble() * who.getBbHeight(), who.getZ() + Math.sin(ang) * r,
                    Math.cos(ang) * 0.06, 0.22 + rnd.nextDouble() * 0.3, Math.sin(ang) * 0.06);
        }
        mc.level.addParticle(ModParticles.impact(p.rgb(), 2.6f), who.getX(), who.getY(0.5), who.getZ(), 0, 0, 0);
        if (who instanceof Player pl && who.onGround()) {
            var g = AuraChargeGroundFx.findGround(mc.level, pl, who.getX(), who.getY(), who.getZ());
            if (g != null) AuraChargeGroundFx.burst(mc.level, pl, g, 24, 8, false);
        }
        mc.level.playLocalSound(who.getX(), who.getY(), who.getZ(), ModSounds.KI_IMPACT_LARGE.get(), SoundSource.PLAYERS, 1.0f, 1.25f, false);
    }
}
