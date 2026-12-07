package com.hmc.zenkai.feature.machinesound;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/** S2C: una máquina se encendió o se apagó (arranque/fin y bucle). Ver {@link MachineSounds}. */
public record MachineSoundPacket(BlockPos pos, int kind, boolean on) implements CustomPacketPayload {

    public static final Type<MachineSoundPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "machine_sound"));

    public static final StreamCodec<FriendlyByteBuf, MachineSoundPacket> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, MachineSoundPacket::pos,
                    ByteBufCodecs.VAR_INT, MachineSoundPacket::kind,
                    ByteBufCodecs.BOOL, MachineSoundPacket::on,
                    MachineSoundPacket::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(MachineSoundPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.sound.MachineLoops.toggle(
                pkt.pos(), MachineSounds.byOrdinal(pkt.kind()), pkt.on()));
    }
}
