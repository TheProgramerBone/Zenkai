package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.feature.combat.ImpactFxPacket;
import net.minecraft.world.phys.Vec3;

/** Cliente de {@link ImpactFxPacket}: reparte el impacto entre {@link PostFx} y {@link BlackFlashFx}. */
public final class ImpactFxClient {
    private ImpactFxClient() {}

    public static void handle(ImpactFxPacket p) {
        Vec3 pos = new Vec3(p.x(), p.y(), p.z());
        boolean bf = p.style() == ImpactFxPacket.STYLE_BLACK_FLASH;
        if (p.has(ImpactFxPacket.SHOCK)) PostFx.shockwave(pos, p.radius());
        // Humo y polvo de la detonación (P4.9). El Black Flash va sin él: emborronaría los rayos (misma trampa que el fogonazo).
        if (p.has(ImpactFxPacket.SMOKE) && !bf) KiSmoke.detonation(pos, p.smokeRadius(), p.density());
        if (p.has(ImpactFxPacket.FRAME)) PostFx.impactFrame(bf ? PostFx.STYLE_BLACK_FLASH : PostFx.STYLE_NORMAL);
        if (bf) BlackFlashFx.start(pos, new Vec3(p.dirX(), p.dirY(), p.dirZ()));
    }
}
