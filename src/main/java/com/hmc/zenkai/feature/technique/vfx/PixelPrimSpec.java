package com.hmc.zenkai.feature.technique.vfx;

import com.google.gson.JsonObject;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

/**
 * Una primitiva pixelada de un efecto de {@code zenkai_vfx_effects/} (P4.1, 2026-11-29): anillo, trazo o disco encajados en una
 * rejilla de texels ({@code texel}, 1/16 de bloque por defecto), dibujados por {@code client/fx/PixelPrims} dentro de la cola
 * diferida del ki (mundo + bloom). Plantilla, no instancia: posición, dirección, color de aura y nivel los pone quien dispara el
 * efecto ({@link ZenkaiVfxEffect#spawnPrimitives}).
 * <p>
 * Campos del JSON (lista {@code primitives}, todos opcionales salvo {@code type}):
 * <ul>
 *   <li>{@code type}: {@code ring} | {@code streak} | {@code disc}.</li>
 *   <li>{@code count} instancias (+ {@code count_per_level} por nivel de carga), una cada {@code delay} segundos.</li>
 *   <li>{@code life} segundos (× (1 − {@code life_per_level}·nivel), nunca menos de la mitad).</li>
 *   <li>{@code radius_from} → {@code radius_to} bloques (× (1 + {@code radius_per_level}·nivel)); de mayor a menor = implosión
 *       (acelera al final), de menor a mayor = explosión (frena al final).</li>
 *   <li>{@code width} bloques (anillo y trazo), {@code length} bloques (trazo), {@code spin} grados por segundo (trazos).</li>
 *   <li>{@code axis}: {@code view} (de cara a la cámara: la rejilla queda alineada con la pantalla), {@code look} (perpendicular a
 *       la dirección del golpe) o {@code up} (horizontal).</li>
 *   <li>{@code color}: {@code aura} (el que llega en el disparo), {@code white} o {@code #rrggbb}; {@code core} 0..1 = franja
 *       interior más clara; {@code alpha} 0..1.</li>
 *   <li>{@code anchor}: {@code none} (punto del disparo), {@code fist_right} o {@code chest} (siguen a la entidad ancla).</li>
 *   <li>{@code offset}: bloques hacia delante a lo largo de la dirección del disparo; {@code texel}: tamaño de celda.</li>
 * </ul>
 */
public record PixelPrimSpec(Type type, int count, float countPerLevel, float delay, float life, float lifePerLevel,
                            float radiusFrom, float radiusTo, float radiusPerLevel, float width, float length, float spin,
                            Axis axis, int color, float core, float alpha, Anchor anchor, float offset, float texel) {

    public enum Type { RING, STREAK, DISC }

    public enum Axis { VIEW, LOOK, UP }

    public enum Anchor { NONE, FIST_RIGHT, CHEST }

    /** {@link #color} = este valor: el color del disparo (aura del atacante). */
    public static final int AURA = -1;

    public static PixelPrimSpec parse(JsonObject p) {
        Type type = Type.valueOf(str(p, "type", "ring").toUpperCase(Locale.ROOT));
        String c = str(p, "color", "aura").toLowerCase(Locale.ROOT);
        int color = switch (c) {
            case "aura" -> AURA;
            case "white" -> 0xFFFFFF;
            default -> Integer.parseInt(c.startsWith("#") ? c.substring(1) : c, 16) & 0xFFFFFF;
        };
        return new PixelPrimSpec(type,
                Math.max(1, (int) num(p, "count", 1)), num(p, "count_per_level", 0), num(p, "delay", 0),
                Math.max(0.02f, num(p, "life", 0.4f)), num(p, "life_per_level", 0),
                num(p, "radius_from", 1), num(p, "radius_to", 0.2f), num(p, "radius_per_level", 0),
                num(p, "width", 0.125f), num(p, "length", 0.5f), num(p, "spin", 0),
                Axis.valueOf(str(p, "axis", "view").toUpperCase(Locale.ROOT)), color,
                num(p, "core", 0), num(p, "alpha", 0.9f),
                Anchor.valueOf(str(p, "anchor", "none").toUpperCase(Locale.ROOT)), num(p, "offset", 0),
                Math.max(1f / 64f, num(p, "texel", 1f / 16f)));
    }

    private static float num(JsonObject o, String k, float def) { return o.has(k) ? o.get(k).getAsFloat() : def; }

    private static String str(JsonObject o, String k, String def) { return o.has(k) ? o.get(k).getAsString() : def; }

    public static final StreamCodec<FriendlyByteBuf, PixelPrimSpec> STREAM_CODEC = StreamCodec.of(
            (buf, s) -> {
                buf.writeByte(s.type.ordinal());
                buf.writeVarInt(s.count);
                buf.writeFloat(s.countPerLevel);
                buf.writeFloat(s.delay);
                buf.writeFloat(s.life);
                buf.writeFloat(s.lifePerLevel);
                buf.writeFloat(s.radiusFrom);
                buf.writeFloat(s.radiusTo);
                buf.writeFloat(s.radiusPerLevel);
                buf.writeFloat(s.width);
                buf.writeFloat(s.length);
                buf.writeFloat(s.spin);
                buf.writeByte(s.axis.ordinal());
                buf.writeInt(s.color);
                buf.writeFloat(s.core);
                buf.writeFloat(s.alpha);
                buf.writeByte(s.anchor.ordinal());
                buf.writeFloat(s.offset);
                buf.writeFloat(s.texel);
            },
            buf -> new PixelPrimSpec(Type.values()[buf.readByte()], buf.readVarInt(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), Axis.values()[buf.readByte()], buf.readInt(), buf.readFloat(),
                    buf.readFloat(), Anchor.values()[buf.readByte()], buf.readFloat(), buf.readFloat()));
}
