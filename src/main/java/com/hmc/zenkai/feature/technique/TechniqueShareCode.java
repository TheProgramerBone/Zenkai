package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.util.CompactCode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Código de técnica compartible (P8.4, idea de {@code DMZK1:} de DragonMineZ): {@code "ZK1:"} + base62 de
 * [byte de formato 1][deflate crudo del NBT de {@link KiTechnique#save()}]. Se pega en otra cuenta y abre el editor relleno;
 * guardar pasa por el {@code TechniquePacket} SAVE de siempre, así que el SERVIDOR valida igual que una técnica hecha a
 * mano (tipo desbloqueado, no firma, huecos libres, rangos). El código nunca viaja por red.
 *
 * <p>Defensas al leer, en este orden: largo del texto antes de BigInteger (cuadrático), prefijo y byte de formato (un
 * código de otra versión se rechaza con su propio aviso, no rompe el editor), inflado con tope, NBT con cuota y, al final,
 * {@link KiTechnique#load}, que pasa cada campo por {@code set()} (nombre saneado, tamaño, efecto admitido, sonidos
 * registrados, set de animación): un código alterado no puede dar una técnica que el editor no permita.
 */
public final class TechniqueShareCode {
    private TechniqueShareCode() {}

    public static final String PREFIX = "ZK1:";
    /** Tope del texto pegado (16 K, como DMZ). Una técnica real ocupa ~100 caracteres. */
    public static final int MAX_CODE_LENGTH = 16 * 1024;
    /** Tope del NBT inflado (64 KB, como DMZ). */
    public static final int MAX_NBT_BYTES = 64 * 1024;
    /** Primer byte de la carga: marca fija que comprueba la integridad y evita que BigInteger pierda un 0 inicial. */
    private static final byte FORMAT = 1;

    /** Código ilegible o técnica no importable; {@link #component()} es el aviso traducido. */
    public static final class InvalidCode extends Exception {
        private final transient Component component;

        public InvalidCode(String reason, Object... args) {
            super(reason);
            this.component = Component.translatable("gui.zenkai.technique.share.error." + reason, args);
        }

        public String reason() { return getMessage(); }

        public Component component() { return component; }
    }

    public static String encode(KiTechnique t) {
        try {
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            try (DataOutputStream dos = new DataOutputStream(raw)) {
                NbtIo.write(t.save(), dos);
            }
            byte[] packed = CompactCode.deflate(raw.toByteArray());
            byte[] payload = new byte[packed.length + 1];
            payload[0] = FORMAT;
            System.arraycopy(packed, 0, payload, 1, packed.length);
            return PREFIX + CompactCode.toBase(payload, CompactCode.BASE62);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Lee un código pegado. Nunca lanza otra cosa que {@link InvalidCode}. */
    public static KiTechnique decode(String pasted) throws InvalidCode {
        if (pasted == null) throw new InvalidCode("empty");
        // El largo se mide ANTES de cualquier trabajo, también antes de quitar espacios (un texto de megas ya sobra).
        if (pasted.length() > MAX_CODE_LENGTH * 2) throw new InvalidCode("too_long");
        String code = CompactCode.stripWhitespace(pasted);
        if (code.isEmpty()) throw new InvalidCode("empty");
        if (code.length() > MAX_CODE_LENGTH) throw new InvalidCode("too_long");
        if (!code.startsWith(PREFIX)) {
            // «ZK2:» o cualquier «ZKn:» futuro: otra versión, no basura.
            if (code.matches("ZK\\d+:.*")) throw new InvalidCode("other_version");
            throw new InvalidCode("not_a_code");
        }
        String body = code.substring(PREFIX.length());
        if (body.isEmpty()) throw new InvalidCode("corrupt");

        byte[] payload;
        try {
            payload = CompactCode.fromBase(body, CompactCode.BASE62);
        } catch (CompactCode.Failure f) {
            throw new InvalidCode("corrupt");
        }
        if (payload.length < 2) throw new InvalidCode("corrupt");
        // La versión la lleva el prefijo; un primer byte distinto es un código cortado o alterado, no «otra versión».
        if (payload[0] != FORMAT) throw new InvalidCode("corrupt");

        byte[] packed = new byte[payload.length - 1];
        System.arraycopy(payload, 1, packed, 0, packed.length);
        byte[] nbt;
        try {
            nbt = CompactCode.inflate(packed, MAX_NBT_BYTES);
        } catch (CompactCode.Failure f) {
            throw new InvalidCode("too_big".equals(f.reason) ? "too_long" : "corrupt");
        }

        CompoundTag tag;
        try {
            tag = NbtIo.read(new DataInputStream(new ByteArrayInputStream(nbt)), NbtAccounter.create(MAX_NBT_BYTES));
        } catch (IOException | RuntimeException e) {
            throw new InvalidCode("corrupt");
        }

        KiTechnique t;
        try {
            t = KiTechnique.load(tag);
        } catch (RuntimeException e) {
            throw new InvalidCode("corrupt");
        }
        if (t == null || !t.type().enabled()) throw new InvalidCode("unknown_type");
        // Las técnicas de maestro no se crean en el editor (TechniquePacket.handleSave las rechaza): tampoco se importan.
        if (!t.type().master().isEmpty()) throw new InvalidCode("signature");
        return t;
    }
}
