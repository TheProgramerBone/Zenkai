package com.hmc.zenkai.util;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Piezas comunes de los códigos de texto que se pegan entre cuentas (peinados importados de DMZ, técnicas {@code ZK1:}):
 * bytes en base N con BigInteger y deflate crudo con tope de salida. Salió de {@code DmzHairCodec} (P8.4) para que la
 * técnica compartible no copiara el inflado seguro.
 *
 * <p>Reglas de seguridad que aplica quien lo use: medir el largo del texto ANTES de {@link #fromBase} (BigInteger es
 * cuadrático) e inflar SIEMPRE con tope ({@link #inflate}), porque un «zip bomb» de pocos KB llenaría la RAM.
 */
public final class CompactCode {
    private CompactCode() {}

    public static final String BASE62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    /** Fallo legible: {@code reason} es la cola de una clave de lang de quien llama; {@code detail}, su argumento. */
    public static final class Failure extends Exception {
        public final String reason;
        public final String detail;

        public Failure(String reason, String detail, Throwable cause) {
            super(reason + (detail == null ? "" : ": " + detail), cause);
            this.reason = reason;
            this.detail = detail;
        }
    }

    /** Dígitos -> bytes. Un carácter fuera del alfabeto da {@code bad_char}. */
    public static byte[] fromBase(String digits, String alphabet) throws Failure {
        BigInteger radix = BigInteger.valueOf(alphabet.length());
        BigInteger value = BigInteger.ZERO;
        for (int i = 0; i < digits.length(); i++) {
            int v = alphabet.indexOf(digits.charAt(i));
            if (v < 0) throw new Failure("bad_char", String.valueOf(digits.charAt(i)), null);
            value = value.multiply(radix).add(BigInteger.valueOf(v));
        }
        byte[] b = value.toByteArray();
        // toByteArray añade un 0 de signo cuando el bit alto está puesto: no es parte de los datos.
        if (b.length > 1 && b[0] == 0) {
            byte[] t = new byte[b.length - 1];
            System.arraycopy(b, 1, t, 0, t.length);
            return t;
        }
        return b;
    }

    /**
     * Bytes -> dígitos (inverso de {@link #fromBase}). Los ceros a la izquierda se pierden (es un número): quien codifique
     * datos que puedan empezar por 0 antepone un byte distinto de 0.
     */
    public static String toBase(byte[] bytes, String alphabet) {
        BigInteger value = new BigInteger(1, bytes);
        if (value.signum() == 0) return String.valueOf(alphabet.charAt(0));
        BigInteger radix = BigInteger.valueOf(alphabet.length());
        StringBuilder sb = new StringBuilder();
        while (value.signum() > 0) {
            BigInteger[] qr = value.divideAndRemainder(radix);
            sb.append(alphabet.charAt(qr[1].intValue()));
            value = qr[0];
        }
        return sb.reverse().toString();
    }

    /** Deflate crudo (sin cabecera zlib) al máximo nivel. */
    public static byte[] deflate(byte[] data) {
        Deflater def = new Deflater(9, true);
        try {
            def.setInput(data);
            def.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!def.finished()) out.write(buf, 0, def.deflate(buf));
            return out.toByteArray();
        } finally {
            def.end();
        }
    }

    /** Inflado crudo con tope de salida: {@code truncated}, {@code too_big} o {@code corrupt}. */
    public static byte[] inflate(byte[] data, int maxBytes) throws Failure {
        Inflater inf = new Inflater(true);
        try {
            inf.setInput(data);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) {
                    throw new Failure("truncated", null, null);
                }
                out.write(buf, 0, n);
                if (out.size() > maxBytes) throw new Failure("too_big", null, null);
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            throw new Failure("corrupt", null, e);
        } finally {
            inf.end();
        }
    }

    /** Quita espacios y saltos de línea (un código pegado de un chat suele venir partido). */
    public static String stripWhitespace(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c)) sb.append(c);
        }
        return sb.toString();
    }
}
