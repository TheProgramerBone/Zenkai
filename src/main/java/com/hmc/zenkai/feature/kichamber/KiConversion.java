package com.hmc.zenkai.feature.kichamber;

/**
 * Paso de fluido de Ki a FE con resto (§3.8, 2026-12-08). La comparten el conversor de la cámara de contención y el
 * Motor de Ki, para que conviertan igual.
 *
 * Antes cada uno convertía {@code floor(presupuesto / FE por mB)} mB enteros por tick: con 24 FE/mB y un tope de 64 FE/t
 * salían 2 mB = 48 FE/t, un cuarto menos de lo anunciado, y el gametest lo daba por bueno. Ahora se gasta el mB que haga
 * falta para llenar el presupuesto entero y la FE que sobra de ese último mB se guarda como resto para el tick
 * siguiente. El resto es siempre menor que un mB, va en el NBT de la máquina y nunca crea FE: cada FE sale de un mB
 * gastado.
 */
public final class KiConversion {
    private KiConversion() {}

    /** Lo que hace un tick: mB a gastar, FE a entregar y el resto nuevo. */
    public record Step(int mb, int fe, int carry) {}

    /**
     * @param budget    FE que caben este tick (tope de la máquina y hueco del búfer)
     * @param rate      FE por mB del tipo (al menos 1)
     * @param carry     resto que quedó de ticks anteriores
     * @param available mB que hay en el tanque
     */
    public static Step step(int budget, int rate, int carry, int available) {
        rate = Math.max(1, rate);
        carry = Math.max(0, carry);
        if (budget <= 0) return new Step(0, 0, carry);
        int fromCarry = Math.min(carry, budget);
        int need = budget - fromCarry;
        int mb = need <= 0 ? 0 : (int) Math.min(available, ((long) need + rate - 1) / rate);
        long produced = (long) mb * rate;
        int used = (int) Math.min(produced, need);
        return new Step(mb, fromCarry + used, (int) (carry - fromCarry + produced - used));
    }
}
