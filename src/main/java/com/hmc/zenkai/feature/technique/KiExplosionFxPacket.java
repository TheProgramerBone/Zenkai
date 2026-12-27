package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C, a quien esté cerca: la técnica EXPLOSION acaba de detonar en ese punto. El cliente dibuja la detonación a su tamaño REAL
 * (cúpula de luz, ondas de suelo, polvo y lo que queda después; ver {@code client/fx/ExplosionBlastFx}). Antes la detonación era
 * un único destello de partícula con tope de tamaño, que no llegaba ni de lejos al radio que hace daño.
 * Es presentación pura: el daño ya lo repartió el servidor en {@code KiProjectileEntity.detonate}.
 */
public record KiExplosionFxPacket(double x, double y, double z, float radius, float smokeRadius, float density, int rgb, boolean shock) implements CustomPacketPayload {

    public static final Type<KiExplosionFxPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "ki_explosion_fx"));

    public static final StreamCodec<FriendlyByteBuf, KiExplosionFxPacket> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                buf.writeDouble(p.x);
                buf.writeDouble(p.y);
                buf.writeDouble(p.z);
                buf.writeFloat(p.radius);
                buf.writeFloat(p.smokeRadius);
                buf.writeFloat(p.density);
                buf.writeInt(p.rgb);
                buf.writeBoolean(p.shock);
            }, buf -> new KiExplosionFxPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readInt(), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(KiExplosionFxPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            com.hmc.zenkai.client.fx.ExplosionBlastFx.start(pkt.x(), pkt.y(), pkt.z(), pkt.radius(), pkt.smokeRadius(), pkt.density(), pkt.rgb());
            // Onda de choque en pantalla (P4.6, 2026-11-27).
            if (pkt.shock()) com.hmc.zenkai.client.fx.PostFx.shockwave(new net.minecraft.world.phys.Vec3(pkt.x(), pkt.y(), pkt.z()), pkt.radius());
        });
    }
}
