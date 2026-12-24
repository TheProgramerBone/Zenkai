package com.hmc.zenkai.feature.player;

import com.hmc.zenkai.util.MathUtil;
import net.minecraft.nbt.CompoundTag;

public class PlayerResourcePools {

    private int body     = 1;
    private int bodyMax  = 1;
    private int stamina    = 1;
    private int staminaMax = 1;
    private int energy     = 1;
    private int energyMax  = 1;
    /**
     * Sobrecarga del ki Legendario (0.7.0): hueco EXTRA por encima de energyMax que deja llenar el
     * fluido de Ki Legendario. Mientras se está dentro se renueva; al salir, {@link #tickOvercharge}
     * lo encoge en línea recta hasta 0 y el ki sobrante se pierde con él. Se guarda en el NBT del
     * attachment, que es también lo que viaja al cliente, así la HUD ve «345 / 276» sin packet propio.
     */
    private int overchargeRoom = 0;
    /** Hueco al empezar a desvanecerse y segundos que quedan, para encogerlo en línea recta. */
    private int overchargePeak = 0;
    private int overchargeFadeLeft = 0;
    private double speed    = 0;
    private double flySpeed = 0;

    /**
     * «Genes rebrotando» (rebote de la cámara de contención de ki, 0.7.2): mientras esté puesto el ki
     * y la stamina máximos valen {@link #REBOUND_KI_MULT} y {@link #REBOUND_STAMINA_MULT} de lo
     * calculado. Se GUARDA el máximo crudo y se aplica el factor al leer, así que quitar el efecto lo
     * devuelve exacto (sin deriva por redondeos). Va en el NBT del attachment, que es lo que viaja
     * al cliente: la HUD ve el máximo reducido sin packet propio. Lo pone {@code RegenSystem} cada
     * segundo a partir del efecto, y la cámara al aplicarlo.
     */
    private boolean rebound = false;
    /** Sujeto en una cámara de contención: el ki no sube por NINGUNA vía (comida, semilla, parry, robo...). Sin persistir: lo
     *  pone ZenkaiTickHandlers cada tick. */
    private boolean kiLocked = false;

    public void setKiLocked(boolean locked) { this.kiLocked = locked; }
    /** Frasco de Orgullo de Vegeta: el Cuerpo no sube por ninguna vía. Sin persistir, como {@link #kiLocked}. */
    private boolean healLocked = false;
    /** Con la curación cortada, hasta dónde puede levantar un senzu a quien está derribado (Cuerpo a 0). */
    private static final double LOCKED_REVIVE_FRACTION = 0.2;

    public void setHealLocked(boolean locked) { this.healLocked = locked; }

    public static final double REBOUND_KI_MULT = 0.8;
    public static final double REBOUND_STAMINA_MULT = 0.9;
    public static final double REBOUND_REGEN_MULT = 0.25;

    public boolean isRebound() { return rebound; }
    /** Máximos SIN el recorte del rebote: la HUD los usa para dibujar el tramo bloqueado. */
    public int getRawEnergyMax() { return energyMax; }
    public int getRawStaminaMax() { return staminaMax; }
    public void setRebound(boolean on) {
        if (rebound == on) return;
        rebound = on;
        clampToCurrent();
    }

    // ── Body ─────────────────────────────────────────────────────────────────
    public int getBody()    { return body; }
    public int getBodyMax() { return bodyMax; }

    public void setBodyMax(int max) { this.bodyMax = Math.max(1, max); }

    public void addBody(int delta) {
        if (healLocked && delta > 0) {
            if (body > 0) return;
            delta = Math.min(delta, Math.max(1, (int) Math.round(bodyMax * LOCKED_REVIVE_FRACTION)));
        }
        body = MathUtil.clamp(body + delta, 0, bodyMax);
    }

    /** Fija el body a un valor absoluto (con clamp a [0, bodyMax]). */
    public void setBody(int value) {
        body = MathUtil.clamp(value, 0, bodyMax);
    }

    // ── Stamina ──────────────────────────────────────────────────────────────
    public int getStamina()    { return stamina; }
    public int getStaminaMax() { return rebound ? Math.max(1, (int) Math.round(staminaMax * REBOUND_STAMINA_MULT)) : staminaMax; }

    public void setStaminaMax(int max) { this.staminaMax = Math.max(1, max); }

    public void addStamina(int delta) {
        stamina = MathUtil.clamp(stamina + delta, 0, getStaminaMax());
    }

    public void consumeStamina(int amount) {
        if (amount <= 0 || stamina <= 0) return;
        stamina -= Math.min(amount, stamina);
    }

    // ── Energy / Ki ──────────────────────────────────────────────────────────
    public int getEnergy()    { return energy; }
    public int getEnergyMax() { return effectiveEnergyMax(); }

    public int getKiCurrent() { return energy; }
    public int getKiPool()    { return effectiveEnergyMax(); }

    private int effectiveEnergyMax() {
        return rebound ? Math.max(1, (int) Math.round(energyMax * REBOUND_KI_MULT)) : energyMax;
    }

    public void setEnergyMax(int max) { this.energyMax = Math.max(1, max); }

    /** Techo real del ki: el pool más la sobrecarga Legendaria que quede. */
    private int energyCap() { return effectiveEnergyMax() + overchargeRoom; }

    public void addEnergy(int delta) {
        if (kiLocked && delta > 0) return;
        energy = MathUtil.clamp(energy + delta, 0, energyCap());
    }

    public void addKi(double delta) {
        if (kiLocked && delta > 0) return;
        energy = MathUtil.clamp((int) Math.round(energy + delta), 0, energyCap());
    }

    public int getOverchargeRoom() { return overchargeRoom; }

    /**
     * Dentro del fluido Legendario: abre (o mantiene) el hueco de sobrecarga y reinicia el
     * desvanecimiento, que empezará cuando deje de renovarse.
     */
    public void holdOvercharge(int room, int fadeSeconds) {
        overchargeRoom = Math.max(overchargeRoom, Math.max(0, room));
        overchargePeak = overchargeRoom;
        overchargeFadeLeft = Math.max(1, fadeSeconds) + 1;   // +1: el segundo en curso no cuenta
    }

    /** Una vez por segundo (RegenSystem): encoge el hueco y recorta el ki que ya no cabe. */
    public void tickOvercharge() {
        if (overchargeRoom <= 0) return;
        overchargeFadeLeft--;
        if (overchargeFadeLeft <= 0) overchargeRoom = 0;
        else overchargeRoom = Math.min(overchargeRoom,
                (int) Math.ceil(overchargePeak * (overchargeFadeLeft / (double) (overchargeFadeLeft + 1))));
        energy = Math.min(energy, energyCap());
    }

    // ── Movimiento ───────────────────────────────────────────────────────────
    public double getSpeedStat()    { return speed; }
    public double getFlySpeedStat() { return flySpeed; }
    public double getFlySpeed()     { return flySpeed; }

    public void setSpeed(double v)    { this.speed    = v; }
    public void setFlySpeed(double v) { this.flySpeed = v; }

    // (2026-11-27) getFlyMultiplier/getMoveMultiplier se BORRARON de aquí: leían `speed`/`flySpeed`, que desde que DEX dejó de
    // alimentar la velocidad valen siempre 0, así que devolvían 1,0 y la pantalla de stats mostraba 100 % para cualquiera. La
    // velocidad por estadísticas sale ahora del poder (PlayerStatsAttachment.getFlyMultiplier/getMoveMultiplier, P2.10).

    // ── Clamp y refill ───────────────────────────────────────────────────────
    public void clampToCurrent() {
        body    = Math.min(body,    bodyMax);
        stamina = Math.min(stamina, getStaminaMax());
        energy  = Math.min(energy,  energyCap());
    }

    public void refillAll() {
        body    = bodyMax;
        stamina = getStaminaMax();
        energy  = effectiveEnergyMax();
    }

    // ── NBT ──────────────────────────────────────────────────────────────────
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("body",       body);
        tag.putInt("bodyMax",    bodyMax);
        tag.putInt("stamina",    stamina);
        tag.putInt("staminaMax", staminaMax);
        tag.putInt("energy",     energy);
        tag.putInt("energyMax",  energyMax);
        if (overchargeRoom > 0) {
            tag.putInt("overchargeRoom", overchargeRoom);
            tag.putInt("overchargePeak", overchargePeak);
            tag.putInt("overchargeFade", overchargeFadeLeft);
        }
        if (rebound) tag.putBoolean("rebound", true);
        tag.putDouble("speed",    speed);
        tag.putDouble("flySpeed", flySpeed);
        return tag;
    }

    public void load(CompoundTag tag) {
        this.body       = tag.getInt("body");
        this.bodyMax    = tag.getInt("bodyMax");
        this.stamina    = tag.getInt("stamina");
        this.staminaMax = tag.getInt("staminaMax");
        this.energy     = tag.getInt("energy");
        this.energyMax  = tag.getInt("energyMax");
        this.overchargeRoom     = tag.getInt("overchargeRoom");
        this.overchargePeak     = tag.getInt("overchargePeak");
        this.overchargeFadeLeft = tag.getInt("overchargeFade");
        this.rebound    = tag.getBoolean("rebound");
        this.speed      = tag.getDouble("speed");
        this.flySpeed   = tag.getDouble("flySpeed");
    }
}