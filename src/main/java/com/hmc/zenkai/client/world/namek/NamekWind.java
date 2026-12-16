package com.hmc.zenkai.client.world.namek;

import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Ráfagas de la gran tormenta de Namek sobre el jugador local en vuelo. Se SUMAN al movimiento del tick sin entrar en la
 * velocidad del motor de vuelo: así empujan mientras duran y no se acumulan.
 */
public final class NamekWind {
    private NamekWind() {}

    /** Tope en bloques/tick. Constante a propósito: es un tope contra el mareo. */
    private static final double MAX_PUSH = 0.07;

    public static Vec3 gust(LocalPlayer p) {
        float great = NamekWeatherClient.great(1F);
        if (great <= 0F || KiVfxTuning.get(KiVfxTuning.Param.NAMEK_WIND, (com.hmc.zenkai.feature.technique.KiTechniqueType) null) <= 0F) return Vec3.ZERO;
        if (!p.level().canSeeSky(BlockPos.containing(p.getEyePosition()))) return Vec3.ZERO;
        double t = p.level().getGameTime();
        // Dos ondas de periodos distintos: rachas irregulares con calmas entre medias.
        double strength = Math.max(0.0, Math.sin(t / 23.0) * 0.6 + Math.sin(t / 61.0 + 1.3) * 0.7);
        double push = Math.min(MAX_PUSH, MAX_PUSH * strength) * great;
        if (push <= 0.0) return Vec3.ZERO;
        double angle = 0.38 + Math.sin(t / 310.0) * 0.9;
        return new Vec3(Math.cos(angle) * push, Math.sin(t / 17.0) * push * 0.25, Math.sin(angle) * push);
    }
}
