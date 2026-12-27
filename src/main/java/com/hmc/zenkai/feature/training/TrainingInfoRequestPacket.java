package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S: "dame mi récord y mi TP potencial de este minijuego" — disparado por
 * ShadowTrainingScreen/MeditationScreen/TargetPracticeScreen al abrir su INTRO, para poder
 * mostrar "TP potencial: hasta X" + "Récord: Y" ANTES de jugar (pedido explícito del usuario).
 * Responde con {@link TrainingInfoPacket}. El servidor SIEMPRE es la fuente de estos números
 * (récord persistido en TrainingData, potencial calculado con TrainingHooks.estimatePotential)
 * — el cliente nunca los adivina, mismo espíritu anti-trampa que el resto de Training.
 *
 * `sessionDurationTicks` es la duración de sesión ACTUALMENTE elegida en el stepper de
 * MeditationScreen (Práctica libre)/TargetPracticeScreen — pedido explícito del usuario para
 * Target Practice ("que a mayor tiempo jugando se pueda conseguir mayor TP, que el número de
 * 'up to' refleje ese cambio"), extendido a Meditation por el mismo motivo (su techo YA escalaba
 * con la duración real en MeditationSessionPacket.handle(), pero "TP potencial" en INTRO seguía
 * mostrando el número plano de 30s sin importar el stepper). Ignorado para SHADOW (sin techo de
 * sesión discreto). Clampado en el handler igual que el resto de Training: esto solo alimenta un
 * NÚMERO INFORMATIVO de solo lectura (nunca concede TP), así que el clamp aquí es generoso, no
 * el mismo anti-trampa estricto de MeditationSessionPacket/TargetPracticeSessionPacket.
 *
 * `difficultyFraction`: la dificultad elegida; con una canción, su densidad de notas medida por el cliente (el chart no vive en
 * el servidor). Solo alimenta un número informativo.
 */
public record TrainingInfoRequestPacket(int minigame, int sessionDurationTicks, float difficultyFraction)
        implements CustomPacketPayload {

    public static final int MEDITATION = 0;
    public static final int TARGET_PRACTICE = 1;
    public static final int SHADOW = 2;
    /** Oleadas de Popo: {@code durationTicks} lleva el nivel. */
    public static final int WAVES = 3;

    /** Techo generoso para el clamp de sessionDurationTicks (20 min) — muy por encima de
     *  cualquier stepper real de los dos minijuegos, solo para que un cliente modificado no
     *  pueda inflar el número mostrado a algo absurdo. */
    private static final int MAX_DURATION_TICKS = 24000;

    public static final Type<TrainingInfoRequestPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "training_info_request"));

    public static final StreamCodec<FriendlyByteBuf, TrainingInfoRequestPacket> STREAM_CODEC =
            StreamCodec.of((buf, pkt) -> {
                        buf.writeVarInt(pkt.minigame());
                        buf.writeVarInt(pkt.sessionDurationTicks());
                        buf.writeFloat(pkt.difficultyFraction());
                    },
                    buf -> new TrainingInfoRequestPacket(buf.readVarInt(), buf.readVarInt(), buf.readFloat()));

    /** Conveniencia para SHADOW, que no usa ninguno de los dos campos nuevos. */
    public TrainingInfoRequestPacket(int minigame) {
        this(minigame, 0, -1f);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TrainingInfoRequestPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            TrainingData td = sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.TRAINING.get());
            int durationTicks = Math.max(1, Math.min(pkt.sessionDurationTicks(), MAX_DURATION_TICKS));

            int record;
            int potential;
            int mindClaimed = 0;
            switch (pkt.minigame()) {
                case MEDITATION -> {
                    record = td.getBestMeditationTp();
                    potential = TrainingHooks.estimatePotential(sp, MinigameRewards.bestRawTp(sp, durationTicks,
                            pkt.difficultyFraction()), TrainingCategory.MEDITATION);
                }
                case TARGET_PRACTICE -> {
                    record = td.getBestTargetPracticeTp();
                    potential = TrainingHooks.estimatePotential(sp, MinigameRewards.bestRawTp(sp, durationTicks,
                            pkt.difficultyFraction()), TrainingCategory.TARGET_PRACTICE);
                }
                case WAVES -> {
                    var levels = ShadowWaves.Level.values();
                    record = td.getBestWavesTp();
                    for (var l : levels) {
                        if (td.hasMilestone(ShadowWaves.mindKey(l))) mindClaimed |= 1 << l.ordinal();
                    }
                    potential = ShadowWaves.potential(sp, levels[Math.max(0, Math.min(levels.length - 1, pkt.sessionDurationTicks()))]);
                }
                default -> {
                    // SHADOW: no hay techo de sesión discreto (el TP sale de golpes/kills
                    // continuos, no de un packet de fin de sesión) — sentinel -1 = "sin potencial
                    // fijo que mostrar", ver el javadoc de TrainingInfoPacket.
                    record = td.getBestShadowTp();
                    potential = -1;
                }
            }
            PacketDistributor.sendToPlayer(sp, new TrainingInfoPacket(pkt.minigame(), record, potential, mindClaimed));
        });
    }
}
