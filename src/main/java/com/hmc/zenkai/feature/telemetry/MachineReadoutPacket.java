package com.hmc.zenkai.feature.telemetry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C: lectura de la máquina que el jugador mira con el scouter (P6.3), al estilo de las gafas de Create.
 *
 * @param ownerName  nombre del dueño ("" sin dueño)
 * @param lockMode   ordinal de MachineLock.Mode, o -1 si la máquina no tiene dueño (o no es de las que lo tienen)
 * @param locked     el candado deja fuera a este jugador: la lectura solo enseña nombre y dueño, ni energía ni contenido
 * @param energyCap  -1 = la máquina no tiene FE
 * @param fluids     hasta {@link #MAX_FLUIDS} tanques (vacíos incluidos, con su capacidad en {@code fluidCaps})
 * @param status     ordinal de MachineStatus, o -1 si el bloque no tiene estado (tanques y cables)
 * @param progress   0..1, o negativo sin avance
 * @param extras     líneas propias de la máquina, ya formateadas
 */
public record MachineReadoutPacket(BlockPos pos, Component title, String ownerName, int lockMode, boolean locked,
                                   long energy, long energyCap, List<FluidStack> fluids, List<Integer> fluidCaps,
                                   int status, float progress, List<Component> extras) implements CustomPacketPayload {

    public static final int MAX_FLUIDS = 2;
    public static final int MAX_EXTRAS = 3;
    private static final int NAME_MAX = 64;

    public static final Type<MachineReadoutPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "machine_readout"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MachineReadoutPacket> STREAM_CODEC = StreamCodec.of(
            MachineReadoutPacket::write, MachineReadoutPacket::read);

    private static void write(RegistryFriendlyByteBuf buf, MachineReadoutPacket p) {
        buf.writeBlockPos(p.pos);
        ComponentSerialization.STREAM_CODEC.encode(buf, p.title);
        String n = p.ownerName;
        buf.writeUtf(n.length() > NAME_MAX ? n.substring(0, NAME_MAX) : n, NAME_MAX);
        buf.writeVarInt(p.lockMode + 1);
        buf.writeBoolean(p.locked);
        buf.writeVarLong(Math.max(0, p.energy));
        buf.writeVarLong(p.energyCap + 1);
        int nf = Math.min(MAX_FLUIDS, Math.min(p.fluids.size(), p.fluidCaps.size()));
        buf.writeVarInt(nf);
        for (int i = 0; i < nf; i++) {
            FluidStack.OPTIONAL_STREAM_CODEC.encode(buf, p.fluids.get(i));
            buf.writeVarInt(Math.max(0, p.fluidCaps.get(i)));
        }
        buf.writeVarInt(p.status + 1);
        buf.writeFloat(p.progress);
        int ne = Math.min(MAX_EXTRAS, p.extras.size());
        buf.writeVarInt(ne);
        for (int i = 0; i < ne; i++) ComponentSerialization.STREAM_CODEC.encode(buf, p.extras.get(i));
    }

    private static MachineReadoutPacket read(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
        String owner = buf.readUtf(NAME_MAX);
        int lockMode = buf.readVarInt() - 1;
        boolean locked = buf.readBoolean();
        long energy = buf.readVarLong();
        long cap = buf.readVarLong() - 1;
        int nf = Math.min(MAX_FLUIDS, buf.readVarInt());
        List<FluidStack> fluids = new ArrayList<>(nf);
        List<Integer> caps = new ArrayList<>(nf);
        for (int i = 0; i < nf; i++) {
            fluids.add(FluidStack.OPTIONAL_STREAM_CODEC.decode(buf));
            caps.add(buf.readVarInt());
        }
        int status = buf.readVarInt() - 1;
        float progress = buf.readFloat();
        int ne = Math.min(MAX_EXTRAS, buf.readVarInt());
        List<Component> extras = new ArrayList<>(ne);
        for (int i = 0; i < ne; i++) extras.add(ComponentSerialization.STREAM_CODEC.decode(buf));
        return new MachineReadoutPacket(pos, title, owner, lockMode, locked, energy, cap, fluids, caps, status, progress,
                extras);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public boolean hasEnergy() { return energyCap >= 0; }

    public static void handle(MachineReadoutPacket p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.hmc.zenkai.client.telemetry.ClientTelemetry.readout(p));
    }
}
