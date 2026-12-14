package com.hmc.zenkai.feature.machinesound;

import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.function.Supplier;

/**
 * Sonidos de las máquinas (0.7.2): un bucle de trabajo, un arranque y un fin por tipo. Los audios los genera
 * {@code tools/gen_machine_sfx.py}.
 *
 * <p>CÓMO SE ENTERA EL CLIENTE: el bloque ya publica si trabaja en su blockstate ({@code lit} o {@code active}), pero un
 * cambio de blockstate no avisa a nadie en el cliente. Por eso el servidor, en el mismo punto donde enciende o apaga
 * el bloque, llama a {@link #notifyChange}: un paquete diminuto a los jugadores que ven ese chunk (solo en cada
 * transición, nunca por tick). El cliente arranca o para el bucle y toca el arranque o el fin. Quien llega con la
 * máquina ya encendida no recibe ese paquete: para eso {@code animateTick} del bloque llama a
 * {@code MachineLoops.ensure}, que arranca el bucle si falta.
 */
public enum MachineSounds {
    GENERATOR("generator"), CONTAINMENT("containment"), GRAVITY("gravity"), FABRICATOR("fabricator"),
    IMBUING("imbuing"), INFUSER("infuser"), CRUSHER("crusher"), KI_MOTOR("ki_motor"),
    CONDENSER("condenser"), REFINER("refiner");

    private static final MachineSounds[] VALUES = values();

    public final String id;
    public final Supplier<SoundEvent> loop, start, stop;

    MachineSounds(String id) {
        this.id = id;
        this.loop = ModSounds.machine(id + "_loop");
        this.start = ModSounds.machine(id + "_start");
        this.stop = ModSounds.machine(id + "_stop");
    }

    public static MachineSounds byOrdinal(int i) { return i >= 0 && i < VALUES.length ? VALUES[i] : GENERATOR; }

    /** ¿Está trabajando según el blockstate? Todas las máquinas usan {@code lit} o {@code active}. */
    public static boolean isOn(BlockState state) {
        for (var p : state.getProperties()) {
            if (p instanceof BooleanProperty b && (p.getName().equals("lit") || p.getName().equals("active"))) {
                return state.getValue(b);
            }
        }
        return false;
    }

    /**
     * Servidor: la máquina acaba de encenderse o apagarse. Avisa a quien la tiene a la vista SOLO al encender: el apagado
     * lo decide el propio bucle en el cliente (con unos ticks de gracia, para que una máquina que parpadea entre trabajos
     * no repita arranque y fin sin parar).
     */
    public void notifyChange(Level level, BlockPos pos, boolean on) {
        if (on && level instanceof ServerLevel sl) {
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(pos),
                    new MachineSoundPacket(pos, ordinal(), on));
        }
    }
}
