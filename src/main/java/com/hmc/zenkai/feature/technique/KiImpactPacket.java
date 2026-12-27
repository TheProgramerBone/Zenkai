package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C, a quien esté cerca: un ki que se nota reventó ahí. Solo se dibuja ({@code client/fx/KiImpactFx}). */
public record KiImpactPacket(Vec3 at, Vec3 dir, float radius, float ground, KiTechniqueType tech, int rgb, boolean scorch) implements CustomPacketPayload {

    public static final Type<KiImpactPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "ki_impact"));

    public static final StreamCodec<FriendlyByteBuf, KiImpactPacket> STREAM_CODEC = StreamCodec.of((buf, p) -> {
        buf.writeVec3(p.at);
        buf.writeVec3(p.dir);
        buf.writeFloat(p.radius);
        buf.writeFloat(p.ground);
        buf.writeEnum(p.tech);
        buf.writeInt(p.rgb);
        buf.writeBoolean(p.scorch);
    }, buf -> new KiImpactPacket(buf.readVec3(), buf.readVec3(), buf.readFloat(), buf.readFloat(), buf.readEnum(KiTechniqueType.class), buf.readInt(), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(KiImpactPacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.fx.KiImpactFx.impact(p.at, p.dir, p.radius, p.ground, p.tech, p.rgb, p.scorch));
    }
}
