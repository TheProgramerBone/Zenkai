package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * C2S: fin de una sesión de Meditation (MeditationScreen), al completarse o al cerrar antes de
 * tiempo. Lleva desempeño CRUDO (golpes desglosados por tier de precisión SICK/GOOD/OK, fallos
 * y duración) — NUNCA un TP ni un % de precisión ya calculados, mismo principio
 * anti-trampa que TrainingSwingPacket: el cliente mide, el SERVIDOR decide cuánto vale eso
 * ({@link MinigameRewards}) antes de llamar a
 * TrainingHooks.grantFromMeditation. `notesHit` ya no viaja como campo propio — se deriva de
 * `sickCount+goodCount+okCount` (una sola fuente de verdad; MeditationScreen garantiza por
 * construcción que un golpe cae en exactamente un tier).
 */
public record MeditationSessionPacket(
        int sickCount, int goodCount, int okCount, int missCount, int sessionDurationTicks)
        implements CustomPacketPayload {

    public static final Type<MeditationSessionPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "meditation_session"));

    /** Peso de cada tier de precisión (0.0-1.0) al promediar el % de accuracy estilo FNF — SICK
     *  cuenta como perfecto, MISS como 0 (implícito, sin constante). Públicos a propósito:
     *  MeditationScreen usa EXACTAMENTE estos mismos números para el % que muestra en vivo/en
     *  RESULTS, así que en el caso honesto el número que ve el jugador coincide con el factor que
     *  de verdad aplicó el servidor sobre su TP (ver handle()). */
    public static final double WEIGHT_SICK = 1.0;
    public static final double WEIGHT_GOOD = 0.7;
    public static final double WEIGHT_OK = 0.4;

    public static final StreamCodec<FriendlyByteBuf, MeditationSessionPacket> STREAM_CODEC =
            StreamCodec.of((buf, pkt) -> {
                        buf.writeVarInt(pkt.sickCount());
                        buf.writeVarInt(pkt.goodCount());
                        buf.writeVarInt(pkt.okCount());
                        buf.writeVarInt(pkt.missCount());
                        buf.writeVarInt(pkt.sessionDurationTicks());
                    },
                    buf -> new MeditationSessionPacket(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                            buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** Fin de la sesión anterior de cada jugador (gameTime). */
    private static final Map<UUID, Long> LAST_SESSION_END = new ConcurrentHashMap<>();

    /** Techo de densidad: 1 nota cada 2 ticks, más de lo que trae cualquier canción o la práctica más difícil. */
    private static final double MAX_NOTES_PER_TICK = 1.0 / 2.0;
    /** Cubre los discos más largos con margen. */
    public static final int MAX_SESSION_TICKS = 6000;
    /** Ticks entre notas con dificultad 100 % (el intervalo base de la práctica libre, 450 ms). */
    public static final double BASE_NOTE_TICKS = 9.0;

    public static void handle(MeditationSessionPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            TrainingData td = sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.TRAINING.get());

            // Solo se paga el tiempo que de verdad ha pasado desde la sesión anterior. Antes había una espera fija y reintentar
            // antes de tiempo daba 0 TP sin explicación. El margen cubre un servidor algo lento.
            long now = sp.level().getGameTime();
            Long last = LAST_SESSION_END.put(sp.getUUID(), now);
            long elapsed = last == null ? sp.tickCount : now - last;
            int ticks = (int) Math.min(Math.min(pkt.sessionDurationTicks(), MAX_SESSION_TICKS), Math.max(0, elapsed) * 1.1 + 20);

            int sick = Math.max(0, pkt.sickCount()), good = Math.max(0, pkt.goodCount());
            int ok = Math.max(0, pkt.okCount()), miss = Math.max(0, pkt.missCount());
            double judged = (double) sick + good + ok + miss;
            if (ticks <= 0 || judged <= 0) return;
            // La dificultad sale de las notas juzgadas por minuto: así vale lo mismo para una canción que para la práctica.
            double notes = Math.min(judged, ticks * MAX_NOTES_PER_TICK);
            double difficulty = notes * BASE_NOTE_TICKS / ticks;
            double score = accuracy(sick, good, ok, miss);
            int granted = TrainingHooks.grantFromMeditation(sp, MinigameRewards.rawTp(sp, ticks, difficulty, score, miss == 0));
            int mind = MinigameRewards.milestones(sp, "meditation", ticks, difficulty, score);
            boolean record = granted > td.getBestMeditationTp();
            if (record) td.setBestMeditationTp(granted);
            if (granted > 0) com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.MEDITATION_DONE);
            com.hmc.zenkai.feature.notice.TpGainPacket.session(sp, net.minecraft.network.chat.Component.translatable(
                    "messages.zenkai.tp_source.meditation", com.hmc.zenkai.util.ZenkaiNumbers.percent(score)), granted, mind, record);
        });
    }

    /** Precisión 0..1 (SICK = perfecto, fallo = 0). La misma que enseña la pantalla. */
    public static double accuracy(int sick, int good, int ok, int miss) {
        double judged = (double) sick + good + ok + miss;
        return judged <= 0 ? 1.0 : (sick * WEIGHT_SICK + good * WEIGHT_GOOD + ok * WEIGHT_OK) / judged;
    }
}
