package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.sound.KintounWindSound;
import com.hmc.zenkai.content.entity.misc.AbstractKintounEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Lo que solo ve el cliente de la nube: el cuerpo del jinete orientado con ella y su silbido de viento. */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class KintounRiderView {
    private KintounRiderView() {}

    @SubscribeEvent
    public static void onRender(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        if (!(p.getVehicle() instanceof AbstractKintounEntity cloud)) return;
        // Sentado de lado, el cuerpo va cruzado respecto a la marcha.
        float side = cloud.ridePoseOf(p) == AbstractKintounEntity.RidePose.SIDE ? 90f : 0f;
        p.yBodyRot = cloud.getYRot() + side;
        p.yBodyRotO = cloud.yRotO + side;
        // La cabeza no gira más de lo que un cuello permite.
        p.yHeadRot = p.yBodyRot + Mth.clamp(Mth.wrapDegrees(p.yHeadRot - p.yBodyRot), -75f, 75f);
        p.yHeadRotO = p.yBodyRotO + Mth.clamp(Mth.wrapDegrees(p.yHeadRotO - p.yBodyRotO), -75f, 75f);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() && e.getEntity() instanceof AbstractKintounEntity cloud) {
            Minecraft.getInstance().getSoundManager().queueTickingSound(new KintounWindSound(cloud));
        }
    }
}
