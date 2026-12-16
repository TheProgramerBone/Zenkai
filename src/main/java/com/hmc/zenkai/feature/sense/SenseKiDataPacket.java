package com.hmc.zenkai.feature.sense;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.overlay.SenseKiClientState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C: percepción del Sentir Ki («Resonancia»). Cabecera (nivel con el que se filtró y si responde a un escaneo de solo
 * el fijado, para que el cliente descarte la respuesta que llega tras encender o apagar el sentido) + una lista
 * de ecos, uno por entidad percibida, con SOLO los campos que autoriza ese nivel:
 *  - nivel 1: id, posición, altura, jugador/criatura y fuerza RELATIVA categorizada;
 *  - nivel 2: + vida en cuatro estados y alineamiento aparente (matiz secundario);
 *  - nivel 3: + vida continua, stamina y ki de quien los tenga;
 *  - nivel 4: + bits de estado (cargando, preparando técnica, transformado, Kaioken, suprimiendo, aturdido, te fija; «en combate» y «jefe» solo ordenan el presupuesto);
 *  - nivel 5: + {@link TargetReading} del objetivo fijado (vida exacta, ki/stamina en milésimas).
 *
 * El servidor es la autoridad: lo que un nivel no puede saber NO viaja (valor neutro -1 o bit a
 * cero), en vez de mandarlo entero y esconderlo en el cliente. Por eso el PL ya no viaja: ni el
 * real ni el aparente, solo la categoría relativa a quien siente, calculada con el PL APARENTE
 * (que respeta Ki Control). La cifra exacta es del scouter.
 *
 * La posición viaja porque la entidad puede estar fuera del rango de seguimiento del cliente
 * (el rango del nivel 5 llega a 140 bloques); si el cliente la tiene cargada, usa la suya.
 */
public record SenseKiDataPacket(int level, boolean lockOnly, List<Entry> entries, @Nullable TargetReading reading)
        implements CustomPacketPayload {

    public static final int FLAG_CHARGING = 1;
    public static final int FLAG_TRANSFORMED = 2;
    public static final int FLAG_SUPPRESSING = 4;
    public static final int FLAG_IN_COMBAT = 8;
    public static final int FLAG_BOSS = 16;
    /** Esta entidad te tiene fijado (lock-on de un jugador o objetivo de un mob). */
    public static final int FLAG_TARGETING_YOU = 32;
    /** En mitad de la transformación (la animación); FLAG_TRANSFORMED es la forma ya activa. */
    public static final int FLAG_TRANSFORMING = 64;
    /** Firma DIVINA que quien siente no puede leer (no tiene God Ki): llega tenue y sin datos. */
    public static final int FLAG_DIVINE_UNKNOWN = 128;
    /** Kaioken activo (aparte de la forma: se está quemando el cuerpo). */
    public static final int FLAG_KAIOKEN = 256;
    /** Juntando ki para una técnica (o cargando un golpe): lo que da tiempo a reaccionar. */
    public static final int FLAG_PREPARING = 512;
    public static final int FLAG_STUNNED = 1024;
    /** De tu party: se pinta como aliado. Es información tuya, así que no depende del nivel. */
    public static final int FLAG_ALLY = 2048;

    /** Fuerza relativa a quien siente: muy por debajo, inferior, pareja, superior, abrumadora (x4), colosal (x10), insondable (x50). */
    public static final int STRENGTH_FAINT = 0;
    public static final int STRENGTH_INFERIOR = 1;
    public static final int STRENGTH_COMPARABLE = 2;
    public static final int STRENGTH_SUPERIOR = 3;
    public static final int STRENGTH_OVERWHELMING = 4;
    public static final int STRENGTH_COLOSSAL = 5;
    public static final int STRENGTH_UNFATHOMABLE = 6;

    /** Alineamiento no autorizado por el nivel (por debajo del 2). */
    public static final int NO_ALIGNMENT = Byte.MIN_VALUE;

    /**
     * Un eco.
     * @param health   vida en milésimas (0..1000), -1 si el nivel no la deja ver (nivel 1). Al nivel 2
     *                 llega ya cuantizada a cuartos.
     * @param stamina  milésimas, o -1 si no tiene o el nivel no la deja ver (nivel 3+)
     * @param ki       milésimas, o -1 igual que stamina
     * @param alignment -100..+100, o {@link #NO_ALIGNMENT}
     * @param strength  STRENGTH_* contra tu poder ACTUAL: llama, tamaño y etiqueta
     * @param threat    STRENGTH_* contra tu poder MÁXIMO: alarma, viñeta y {@link #isDanger}
     */
    public record Entry(int entityId, float x, float y, float z, float height, boolean isPlayer,
                        int strength, int threat, int alignment, int health, int stamina, int ki, int flags) {
        public float healthFraction() { return health / 1000f; }
        public boolean hasHealth() { return health >= 0; }
        public boolean hasAlignment() { return alignment != NO_ALIGNMENT; }
        public boolean has(int flag) { return (flags & flag) != 0; }
        /**
         * Un peligro: te fija o es abrumador incluso con tu poder entero fuera (con {@link #strength}, bastaba esconder tu ki
         * para que cualquiera lo fuera). Lo único que se sigue viendo del resto mientras tienes a alguien fijado.
         */
        public boolean isDanger() { return has(FLAG_TARGETING_YOU) || threat >= STRENGTH_OVERWHELMING; }
    }

    /**
     * Lectura del OBJETIVO FIJADO (solo nivel 5): vida exacta y ki/stamina por cuartos. Es la única
     * parte del Ki Sense que enseña cifras, y solo de un objetivo y solo al nivel máximo.
     * @param ki      milésimas de ki que le quedan (0..1000), o -1 si la entidad no tiene reserva de ki
     * @param stamina milésimas de stamina, o -1 si no tiene
     */
    public record TargetReading(int entityId, int body, int bodyMax, int ki, int stamina) {}

    public static final Type<SenseKiDataPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "sense_ki_data"));

    public static final StreamCodec<FriendlyByteBuf, SenseKiDataPacket> STREAM_CODEC =
            StreamCodec.of(SenseKiDataPacket::encode, SenseKiDataPacket::decode);

    private static void encode(FriendlyByteBuf buf, SenseKiDataPacket pkt) {
        buf.writeByte(pkt.level());
        buf.writeBoolean(pkt.lockOnly());
        buf.writeVarInt(pkt.entries().size());
        for (Entry e : pkt.entries()) {
            buf.writeVarInt(e.entityId());
            buf.writeFloat(e.x());
            buf.writeFloat(e.y());
            buf.writeFloat(e.z());
            buf.writeFloat(e.height());
            buf.writeBoolean(e.isPlayer());
            buf.writeByte(e.strength());
            buf.writeByte(e.threat());
            buf.writeByte(e.alignment());
            buf.writeShort(e.health());
            buf.writeShort(e.stamina());
            buf.writeShort(e.ki());
            buf.writeShort(e.flags());
        }
        TargetReading r = pkt.reading();
        buf.writeBoolean(r != null);
        if (r != null) {
            buf.writeVarInt(r.entityId());
            buf.writeVarInt(r.body());
            buf.writeVarInt(r.bodyMax());
            buf.writeShort(r.ki());
            buf.writeShort(r.stamina());
        }
    }

    private static SenseKiDataPacket decode(FriendlyByteBuf buf) {
        int level = buf.readByte();
        boolean lockOnly = buf.readBoolean();
        int n = buf.readVarInt();
        List<Entry> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new Entry(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readBoolean(), buf.readByte(), buf.readByte(), buf.readByte(),
                    buf.readShort(), buf.readShort(), buf.readShort(), buf.readShort()));
        }
        TargetReading reading = null;
        if (buf.readBoolean()) {
            reading = new TargetReading(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readShort(), buf.readShort());
        }
        return new SenseKiDataPacket(level, lockOnly, list, reading);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(SenseKiDataPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> SenseKiClientState.onData(pkt));
    }
}
