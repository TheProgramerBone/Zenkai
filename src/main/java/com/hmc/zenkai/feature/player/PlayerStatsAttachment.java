package com.hmc.zenkai.feature.player;

import com.hmc.zenkai.feature.combat.PowerLevel;
import com.hmc.zenkai.feature.combat.ZenkaiCombatStats;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.Style;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.feature.skills.SkillDef;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Coordinador principal de los datos del jugador.
 * No contiene lógica propia: delega a los submódulos.
 * Submódulos:
 *   - PlayerRaceStats     → raza, estilo, atributos, TP
 *   - PlayerResourcePools → body, stamina, energy, movimiento
 *   - PlayerStateFlags    → flags especiales (inmortal, divino, etc.)
 *   - PlayerSkills        → habilidades desbloqueadas (MIND)
 *   - PlayerTechniques    → técnicas ki (tipos desbloqueados + slots)
 */
public class PlayerStatsAttachment implements ZenkaiCombatStats {

    private final PlayerRaceStats     raceStats  = new PlayerRaceStats();
    private final PlayerResourcePools pools      = new PlayerResourcePools();
    private final PlayerStateFlags    flags      = new PlayerStateFlags();
    private final PlayerSkills        skills     = new PlayerSkills();
    private final PlayerSkillTree     skillTree  = new PlayerSkillTree();
    { skills.setOnChange(this::refreshSkillTree); }
    private final PlayerTechniques    techniques = new PlayerTechniques();

    /** % de poder en uso (Ki Control): 50 maxPowerPercent. Multiplica STR/DEX-def/WIL. */
    private int powerPercent = 50;

    /** Último tick (gameTime) en que este jugador invocó a Shenlong. Cooldown por jugador. */
    private long lastSummonTick = Long.MIN_VALUE;
    /** Lo mismo para Porunga: las esferas de Namek son otro juego y llevan su propia cuenta. */
    private long lastPorungaTick = Long.MIN_VALUE;

    /** Último tick (gameTime) en que este jugador usó "Descender" en la rueda. Cooldown corto
     *  (2-3s) contra spam, mismo patrón que lastSummonTick. */
    private long lastDescendTick = Long.MIN_VALUE;

    /** NBT completo de las mascotas muertas del jugador (para el deseo de revivir). Más reciente al final. */
    private static final int MAX_DEAD_PETS = 6;
    private final List<CompoundTag> deadPets = new ArrayList<>();
    /**
     * Maestros a los que el jugador ya les ha hecho clic derecho al menos una vez («maestro conocido»).
     * Va dentro de save()/load() a propósito: SyncPlayerStatsPacket ya serializa con save(), así que el
     * cliente lo recibe sin un packet nuevo y el árbol de skills decide con él entre el retrato y el «?».
     */
    private final java.util.Set<String> metMasters = new java.util.LinkedHashSet<>();

    public PlayerStatsAttachment() {
        // Calcular los máximos iniciales y llenar los pools
        applyRecalc();
        pools.refillAll();
    }

    /** Multiplicador de forma + kaioken + majin. DERIVADO: no va a NBT, lo recalcula
     *  FormSystem cada tick. Un solo punto de escritura, así ningún camino se queda sin él. */
    private double statMultiplier = 1.0;

    /** Penalización de las pesas de entrenamiento. DERIVADO igual que statMultiplier, pero
     *  APARTE a propósito: el PL limpio (capacidad de carga, TP) necesita poder mirar los
     *  stats sin este factor, y si estuviera fusionado en statMultiplier sería irrecuperable. */
    private double weightFactor = 1.0;
    /** Carga relativa r = toneladas / capacidad. Derivado; lo escribe WeightLoadSystem. */
    private double weightLoad = 0.0;

    public void setStatMultiplier(double m) { this.statMultiplier = Math.max(0.0, m); }
    public double getStatMultiplier() { return statMultiplier; }

    public void setWeightFactor(double f) { this.weightFactor = Math.max(0.0, f); }
    public double getWeightFactor() { return weightFactor; }
    public void setWeightLoad(double r) { this.weightLoad = Math.max(0.0, r); }
    public double getWeightLoad() { return weightLoad; }

    // ── Acceso estático ──────────────────────────────────────────────────────
    public static PlayerStatsAttachment get(Player p) {
        return p.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
    }

    // ── Acceso a submódulos completos (cuando se necesita más que un getter) ─
    public PlayerRaceStats     raceStats()  { return raceStats; }
    public PlayerResourcePools pools()      { return pools; }
    public PlayerStateFlags    flags()      { return flags; }
    public PlayerSkills        skills()     { return skills; }
    public PlayerSkillTree     skillTree()  { return skillTree; }

    /** Recalcula el espejo del skill tree desde las skills (ver SkillTreeMigration). */
    public void refreshSkillTree() {
        com.hmc.zenkai.feature.skilltree.SkillTreeMigration.refresh(this);
    }
    public PlayerTechniques    techniques() { return techniques; }

    // ────────────────────────────────────────────────────────────────────────
    // API de compatibilidad — mantiene el conjunto de llamadas existentes sin cambios
    // ────────────────────────────────────────────────────────────────────────

    // ── Raza / Estilo ────────────────────────────────────────────────────────
    public Race  getRace()  { return raceStats.getRace(); }
    public Style getStyle() { return raceStats.getStyle(); }

    /** Coste de ki de esta combinación raza/estilo (columna KI_COST del datapack). */
    @Override
    public double kiCostMult() {
        // Sangre fría del Arcosiano (RacePassives): descuento por nivel de su pasiva.
        return com.hmc.zenkai.feature.RaceStatTable.kiCostMult(getRace(), getStyle())
                * com.hmc.zenkai.feature.race.RacePassives.kiCostMult(this);
    }

    /** Coste de estamina de esta combinación raza/estilo (columna STAM_COST). */
    @Override
    public double staminaCostMult() {
        return com.hmc.zenkai.feature.RaceStatTable.staminaCostMult(getRace(), getStyle());
    }

    public void setRace(Race r)   { raceStats.setRace(r);   applyRecalc(); refreshSkillTree(); }
    public void setStyle(Style s) { raceStats.setStyle(s);  applyRecalc(); }

    public boolean isRaceChosen()       { return raceStats.isRaceChosen(); }
    public boolean isStyleChosen()      { return raceStats.isStyleChosen(); }
    public void setRaceChosen(boolean v)  { raceStats.setRaceChosen(v); refreshSkillTree(); }
    public void setStyleChosen(boolean v) { raceStats.setStyleChosen(v); }

    public void applyRaceBaseAttributes() { raceStats.applyRaceBaseAttributes(); applyRecalc(); }

    // ── Atributos / TP ───────────────────────────────────────────────────────
    public int  getAttribute(ZenkaiAttributes a)        { return raceStats.getAttribute(a); }
    public void setAttribute(ZenkaiAttributes a, int v) { raceStats.setAttribute(a, v); applyRecalc(); }
    /** Bono de las armaduras imbuidas en este atributo. */
    public int  getArmorBonus(ZenkaiAttributes a)         { return raceStats.getArmorBonus(a); }
    /** Puntos propios + armadura, sin forma ni pesas. Lo usan el drenaje de formas/Kaioken y el PL. */
    public int  getAttributeWithArmor(ZenkaiAttributes a) { return raceStats.getAttributeWithArmor(a); }
    /** Sustituye el bono de armadura; recalcula los pools solo si cambió. Devuelve si cambió. */
    public boolean setArmorBonus(java.util.Map<ZenkaiAttributes, Integer> bonus) {
        if (!raceStats.setArmorBonus(bonus)) return false;
        applyRecalc();
        return true;
    }

    public int  getAbsorbBonus(ZenkaiAttributes a)        { return raceStats.getAbsorbBonus(a); }
    /** Sustituye el bono del catálogo de presas; recalcula los pools solo si cambió. Devuelve si cambió. */
    public boolean setAbsorbBonus(java.util.Map<ZenkaiAttributes, Integer> bonus) {
        if (!raceStats.setAbsorbBonus(bonus)) return false;
        applyRecalc();
        return true;
    }

    public int  getTP()              { return raceStats.getTP(); }
    public void addTP(int amount)    { raceStats.addTP(amount); }
    public int  tpForPoints(int points) { return raceStats.tpForPoints(points); }

    public boolean spendTP(ZenkaiAttributes attr, int points) {
        boolean ok = raceStats.spendTP(attr, points);
        if (ok) applyRecalc();
        return ok;
    }

    /**
     * ¿Cuántos puntos de este atributo se pueden devolver? De MIND, solo la que está LIBRE: antes se podía vender la mente
     * que ya ocupaban las técnicas, quedarse en negativo y gastar ese TP en otro atributo sin perder nada.
     */
    public int refundable(ZenkaiAttributes attr) {
        int invested = raceStats.investedIn(attr);
        return attr == ZenkaiAttributes.MIND ? Math.max(0, Math.min(invested, mindFree())) : invested;
    }

    public int refundPoint(ZenkaiAttributes attr) {
        if (refundable(attr) <= 0) return -1;
        int given = raceStats.refundPoint(attr);
        if (given >= 0) applyRecalc();
        return given;
    }

    public int refundPoints(ZenkaiAttributes attr, int points) {
        int given = raceStats.refundPoints(attr, Math.min(points, refundable(attr)));
        if (given > 0) applyRecalc();
        return given;
    }

    public int  previewTpCost(ZenkaiAttributes attr, int points) {
        return raceStats.previewTpCost(attr, points);
    }

    /** Respec: devuelve el TP invertido en atributos Y en los NIVELES de habilidad comprados
     *  (cada habilidad baja hasta el nivel que le otorgó un maestro; si no tenía, desaparece).
     *  Los niveles otorgados por maestros/comando no se tocan ni se devuelven. */
    public void respec() {
        int skillRefund = 0;
        for (String id : skills.allLevels().keySet()) {
            SkillDef def = SkillDef.get(id);
            if (def == null) continue;
            // El árbol de transformaciones no se reembolsa ni se reinicia con el respec general
            // (decisión de diseño del skill tree: compras sin reembolso; solo un futuro
            // "reiniciar árbol" de Kami/Shenlong/Yemma lo hará).
            if (com.hmc.zenkai.feature.skilltree.SkillTreeNodes.isTreeSkill(id)) continue;
            int bought = skills.boughtLevels(id);
            if (bought <= 0) continue;

            skillRefund += def.tpCost() * bought;
        }
        skills.clearBought(com.hmc.zenkai.feature.skilltree.SkillTreeNodes::isTreeSkill);
        int mindBefore = raceStats.investedIn(ZenkaiAttributes.MIND);
        raceStats.respec();
        raceStats.addTP(skillRefund);
        // Las técnicas y el árbol no se devuelven: la mente que ocupan se vuelve a invertir, o quedaría en negativo.
        int keep = Math.min(mindBefore, -mindFree());
        while (keep > 0 && !raceStats.spendTP(ZenkaiAttributes.MIND, keep)) keep--;
        applyRecalc();
    }

    // ── Stats de combate ─────────────────────────────────────────────────────
    // El multiplicador de forma escala SOLO STR, DEX y WIL (como DBC). CON y SPI se quedan
    // crudos: transformarse no te da más vida ni más pool de ki, te hace pegar más fuerte.
    // Las pesas (weightFactor) montan encima y siguen la MISMA regla: castigan lo ofensivo
    // y lo defensivo, no el pool ni el body.
    public double getMeleeBonus()       { return raceStats.getMeleeBonus(); }

    @Override public double formFactor() { return Math.max(1.0, statMultiplier); }
    public double computeMeleeUnweighted()   { return raceStats.computeMeleeFinal()   * powerFraction() * statMultiplier; }
    public double computeDefenseUnweighted() { return raceStats.computeDefenseFinal() * powerFraction() * statMultiplier; }
    public double computeKiPowerUnweighted() { return raceStats.computeKiPowerFinal() * powerFraction() * statMultiplier; }

    public double computeMeleeFinal()   { return computeMeleeUnweighted()   * weightFactor; }
    public double computeDefenseFinal() { return computeDefenseUnweighted() * weightFactor; }
    public double computeKiPowerFinal() { return computeKiPowerUnweighted() * weightFactor; }
    // Stats SIN supresión: el % de Ki Control es una máscara hacia fuera, no una rebaja de lo
    // que eres. Lo que mide poder de verdad (PL real, capacidad de carga, TP) usa estos.
    private double meleeUnsuppressed()   { return raceStats.computeMeleeFinal()   * statMultiplier * weightFactor; }
    private double defenseUnsuppressed() { return raceStats.computeDefenseFinal() * statMultiplier * weightFactor; }
    private double kiPowerUnsuppressed() { return raceStats.computeKiPowerFinal() * statMultiplier * weightFactor; }
    public double computeKiPoolFinal()  { return raceStats.computeKiPoolFinal(); }
    /** Poder de ki al 100 % y sin pesas con un multiplicador dado: lo que se PODRÍA alcanzar, no lo que se lleva puesto. */
    public double computeKiPowerWithStatMultiplier(double multiplier) { return raceStats.computeKiPowerFinal() * multiplier; }
    public double computeConFinal()     { return raceStats.computeConFinal(); }
    /** Escala con forma y % de poder igual que el melee: Ki Fist se beneficia de transformarse. */
    public double computeSpiritMeleeFinal() { return raceStats.computeSpiritMeleeFinal() * powerFraction() * statMultiplier * weightFactor; }
    /** Escala con forma, % de poder y pesas igual que el melee: el Black Flash se beneficia
     *  de transformarse, como lo demás. */
    @Override
    public double computeBestMeleeFinal() {
        return raceStats.computeBestMeleeFinal() * powerFraction() * statMultiplier * weightFactor;
    }
    public boolean isCombatActive() { return isRaceChosen(); }

    /** PL SIN la penalización de las pesas Y SIN supresión. Lo consumen la capacidad de carga
     *  y el TP.
     *  Sin pesas: si usaran el PL penalizado, ponerte pesas bajaría tu capacidad, lo que
     *  subiría r, lo que bajaría más el PL... bucle.
     *  Sin supresión: llevaba powerFraction dentro, así que bajar el % de Ki Control te
     *  recortaba la capacidad de carga y el TP. Esconder el ki no te hace más débil. */
    public long getPowerLevelRaw() {
        return getPowerLevelWithStatMultiplier(statMultiplier);
    }

    /** Igual que getPowerLevelRaw(), pero con un statMultiplier SUPUESTO en vez del real
     *  (statMultiplier de este jugador, el que SÍ refleja la forma activa de verdad) — para
     *  simular "qué PL tendría si estuviera en la forma X" sin transformar al jugador ni tocar
     *  ningún estado real suyo. Usado por ShadowTrainingManager para escalar la sombra a la
     *  forma que el jugador elige en ShadowTrainingScreen (pedido explícito del usuario: poder
     *  entrenar "como si" llevara puesta una transformación sin depender de llevarla puesta de
     *  verdad en ese momento). */
    public long getPowerLevelWithStatMultiplier(double simulatedStatMultiplier) {
        return PowerLevel.compute(
                raceStats.computeMeleeFinal()   * simulatedStatMultiplier,
                computeConFinal(),
                raceStats.computeDefenseFinal() * simulatedStatMultiplier,
                raceStats.computeKiPowerFinal() * simulatedStatMultiplier,
                computeKiPoolFinal());
    }

    // ── Body ─────────────────────────────────────────────────────────────────
    public int  getBody()            { return pools.getBody(); }
    public int  getBodyMax()         { return pools.getBodyMax(); }
    public void addBody(int delta)   { pools.addBody(delta); }
    public void setBody(int value)   { pools.setBody(value); }

    // ── Stamina ──────────────────────────────────────────────────────────────
    public int  getStamina()                  { return pools.getStamina(); }
    public int  getStaminaMax()               { return pools.getStaminaMax(); }
    public void addStamina(int delta)         { pools.addStamina(delta); }
    public void consumeStamina(int amount)    { pools.consumeStamina(amount); }

    // ── Energy / Ki ──────────────────────────────────────────────────────────
    public int  getEnergy()            { return pools.getEnergy(); }
    public int  getEnergyMax()         { return pools.getEnergyMax(); }
    public void addEnergy(int delta)   { pools.addEnergy(delta); }
    public void addKi(double delta)    { pools.addKi(delta); }
    public int  getKiCurrent()         { return pools.getKiCurrent(); }
    public int  getKiPool()            { return pools.getKiPool(); }

    @Override
    public void consumeEnergy(int amount) { pools.addEnergy(-Math.max(0, amount)); }

    // ── Movimiento ───────────────────────────────────────────────────────────
    public double getSpeedStat()    { return pools.getSpeedStat(); }
    public double getFlySpeedStat() { return pools.getFlySpeedStat(); }
    public double getFlySpeed()     { return pools.getFlySpeed(); }

    /**
     * Velocidad por ESTADÍSTICAS (P2.10): cuántas veces supera tu poder real al de un recién creado de tu raza, pasado por
     * {@code PowerLevel.speedFactor}. Usa el PL SIN supresión y CON la forma (statMultiplier), así que transformarse acelera y
     * esconder el ki no. Vale 1,0 al empezar. NO lleva tope: lo pone quien lo multiplica por la habilidad
     * ({@code SkillEffects.flyCeiling/runCeiling}), con el tope de config como límite real.
     */
    private double powerSpeedRatio() {
        return com.hmc.zenkai.feature.combat.PowerLevel.speedRatio(getPowerLevelRaw(), raceStats.freshPowerLevel());
    }

    /** Factor de vuelo por estadísticas (≥ 1,0). Una sola fuente: el vuelo, y la pantalla de stats, lo leen de aquí. */
    public double getFlyMultiplier() {
        return com.hmc.zenkai.feature.combat.PowerLevel.speedFactor(powerSpeedRatio(), ServerConfig.flyScaling());
    }

    /** Factor de carrera por estadísticas (≥ 1,0). */
    public double getMoveMultiplier() {
        return com.hmc.zenkai.feature.combat.PowerLevel.speedFactor(powerSpeedRatio(), ServerConfig.movementScaling());
    }

    // ── Flags ────────────────────────────────────────────────────────────────
    public boolean isFlyEnabled()    { return flags.isFlyEnabled(); }
    public boolean isChargingKi()    { return flags.isChargingKi(); }
    public boolean isOverdriveCharging()   { return flags.isOverdriveCharging(); }
    public boolean hasBrokenOverdriveOnce() { return flags.hasBrokenOverdriveOnce(); }
    public boolean isImmortal()      { return flags.isImmortal(); }
    public boolean isDivine()        { return flags.isDivine(); }
    public boolean isLegendary()     { return flags.isLegendary(); }
    public boolean hasTail()         { return flags.hasTail(); }
    public double getArcosianPp()    { return flags.getArcosianPp(); }
    public void setArcosianPp(double v) { flags.setArcosianPp(v); }
    public double getUiHeat()        { return flags.getUiHeat(); }
    public void setUiHeat(double v)  { flags.setUiHeat(v); }
    public double getUeCharge()      { return flags.getUeCharge(); }
    public void setUeCharge(double v) { flags.setUeCharge(v); }
    public boolean hasSsj4Ritual()   { return flags.hasSsj4Ritual(); }
    public boolean hasReceivedKaioWeights() { return flags.hasReceivedKaioWeights(); }

    public void setHasTail(boolean v) { flags.setHasTail(v); }
    public void setHasSsj4Ritual(boolean v) { flags.setHasSsj4Ritual(v); }
    public boolean hasReachedSuperOozaru() { return flags.hasReachedSuperOozaru(); }
    public void setReachedSuperOozaru(boolean v) { flags.setReachedSuperOozaru(v); }
    public boolean hasBeastFury() { return flags.hasBeastFury(); }
    public void setBeastFury(boolean v) { flags.setBeastFury(v); }
    public boolean hasGodKiAudience() { return flags.hasGodKiAudience(); }
    public void setGodKiAudience(boolean v) { flags.setGodKiAudience(v); }
    public void setReceivedKaioWeights(boolean v) { flags.setReceivedKaioWeights(v); }
    public void setFlyEnabled(boolean v)  { flags.setFlyEnabled(v); }
    public void setChargingKi(boolean v)  { flags.setChargingKi(v); }
    public void setOverdriveCharging(boolean v)    { flags.setOverdriveCharging(v); }
    public void setHasBrokenOverdriveOnce(boolean v) { flags.setHasBrokenOverdriveOnce(v); }
    public void setImmortal(boolean v)    { flags.setImmortal(v); }
    public void setDivine(boolean v)      { flags.setDivine(v); }
    public void setLegendary(boolean v)   { flags.setLegendary(v); }

    public boolean isInOtherworld()        { return flags.isInOtherworld(); }
    public void setInOtherworld(boolean v) { flags.setInOtherworld(v); }
    public long getOtherworldSince()       { return flags.getOtherworldSince(); }
    public void setOtherworldSince(long t) { flags.setOtherworldSince(t); }
    /** Murió en un mundo hardcore. Lo consulta Yemma para negarse a revivirlo; solo las
     *  esferas del dragón lo deshacen. Ver OtherworldManager#markPendingOtherworld. */
    public boolean isHardcoreDeath()        { return flags.isHardcoreDeath(); }
    public void setHardcoreDeath(boolean v) { flags.setHardcoreDeath(v); }

    // ── Ciclo de vida ────────────────────────────────────────────────────────
    public void refillOnRespawn() { pools.refillAll(); }

    // ── Cooldown de invocación (por jugador) ─────────────────────────────────
    /** Long.MIN_VALUE => nunca ha invocado (sin cooldown). */
    /** Instante del último deseo pedido a ese dragón; {@code Long.MIN_VALUE} = ninguno, sin espera. */
    public long getLastWishTick(com.hmc.zenkai.api.wish.DragonKind dragon) {
        return dragon == com.hmc.zenkai.api.wish.DragonKind.PORUNGA ? lastPorungaTick : lastSummonTick;
    }
    public void setLastWishTick(com.hmc.zenkai.api.wish.DragonKind dragon, long t) {
        if (dragon == com.hmc.zenkai.api.wish.DragonKind.PORUNGA) lastPorungaTick = t;
        else lastSummonTick = t;
    }
    public void clearWishCooldowns() { lastSummonTick = lastPorungaTick = Long.MIN_VALUE; }

    // ── Cooldown de "Descender" (rueda) ──────────────────────────────────────
    public long getLastDescendTick()       { return lastDescendTick; }
    public void setLastDescendTick(long t) { this.lastDescendTick = t; }

    // ── Mascotas muertas (deseo de revivir) ──────────────────────────────────
    /** Lista de solo lectura del NBT de mascotas muertas (la más reciente al final). */
    public boolean hasMetMaster(String masterId) { return metMasters.contains(masterId); }

    /** @return true si es la PRIMERA vez (el llamador muestra el mensaje de bienvenida). */
    public boolean markMasterMet(String masterId) { return metMasters.add(masterId); }

    public List<CompoundTag> getDeadPets() { return Collections.unmodifiableList(deadPets); }

    /** Añade una mascota muerta (NBT ya serializado). Respeta el tope, descartando la más antigua. */
    public void addDeadPet(CompoundTag petNbt) {
        if (petNbt == null || petNbt.isEmpty()) return;
        deadPets.add(petNbt);
        while (deadPets.size() > MAX_DEAD_PETS) deadPets.remove(0);
    }

    /** Saca y devuelve la mascota en el índice dado (para revivirla); null si el índice no es válido. */
    public CompoundTag removeDeadPet(int index) {
        if (index < 0 || index >= deadPets.size()) return null;
        return deadPets.remove(index);
    }

    /** Borra el historial de mascotas muertas. */
    public void clearDeadPets() { deadPets.clear(); }

    // ── Recalc interno ───────────────────────────────────────────────────────
    /** Propaga los máximos calculados por PlayerRaceStats a PlayerResourcePools. */
    private void applyRecalc() {
        PlayerRaceStats.RecalcResult res = raceStats.recalcAll();
        pools.setBodyMax(res.bodyMax());
        pools.setStaminaMax(res.staminaMax());
        pools.setEnergyMax(res.energyMax());
        pools.setSpeed(res.speed());
        pools.setFlySpeed(res.flySpeed());
        pools.clampToCurrent();
    }

    // ── Alineamiento (-100..+100) ────────────────────────────────────────────
    private int alignment = 0;

    public int  getAlignment()          { return alignment; }
    public void setAlignment(int v)     { this.alignment = Math.max(-100, Math.min(100, v)); }
    public void addAlignment(int delta) { setAlignment(alignment + delta); }

    // ── Maestría por técnica (clave = nombre del tipo, 0..100%) ──────────────
    private final java.util.Map<String, Float> techMastery = new java.util.HashMap<>();

    public float getTechniqueMastery(String key) {
        return techMastery.getOrDefault(key, 0f);
    }
    public void addTechniqueMastery(String key, float delta) {
        if (key == null || key.isEmpty() || delta <= 0) return;
        techMastery.merge(key, delta, Float::sum);
        techMastery.computeIfPresent(key, (k, v) -> Math.min(100f, v));
    }

    /** Reencarnación: copia la maestría de técnica de la vida anterior, multiplicada por {@code factor} (0..1). */
    public void carryOverTechniqueMastery(PlayerStatsAttachment previous, float factor) {
        techMastery.clear();
        if (factor <= 0f) return;
        for (var e : previous.techMastery.entrySet()) {
            float v = Math.min(100f, e.getValue() * factor);
            if (v > 0f) techMastery.put(e.getKey(), v);
        }
    }

    /**
     * Reencarnación a medias: el alma ya renació pero todavía no terminó de elegir raza, aspecto y estilo. Lo enciende
     * CharacterReset y lo apaga ChooseStylePacket. Va en save()/load() para sobrevivir a una desconexión y llegar al cliente,
     * que no deja cerrar la elección mientras esté encendido (ReincarnationGate).
     */
    private boolean reincarnating = false;
    public boolean isReincarnating() { return reincarnating; }
    public void setReincarnating(boolean v) { this.reincarnating = v; }

    /** Maestros que el jugador ya conoce (copia). */
    public java.util.Set<String> getMetMasters() { return new java.util.LinkedHashSet<>(metMasters); }

    /** Reset full: la maestría de técnica se pierde igual que la de forma/kaioken
     *  (PlayerFormAttachment.clearProgression()). No hay equivalente en el respec de stats:
     *  ese solo devuelve TP, no borra progreso de uso. */
    public void clearTechniqueMastery() { techMastery.clear(); }

    /** Juró lealtad a Freezer: sus soldados no le atacan primero. Se entra y se sale hablando con él. */
    private boolean friezaForce = false;

    public boolean isFriezaForce() { return friezaForce; }

    public void setFriezaForce(boolean member) { this.friezaForce = member; }

    /** Posturas de la rueda ya aprendidas (ids de CombatPose). Puro adorno: sobreviven a la reencarnación. */
    private final java.util.Set<String> poses = new java.util.LinkedHashSet<>();

    public java.util.Set<String> getPoses() { return java.util.Collections.unmodifiableSet(poses); }

    public boolean learnPose(String id) { return poses.add(id); }

    public boolean forgetPose(String id) { return poses.remove(id); }

    // ── NBT ──────────────────────────────────────────────────────────────────
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("race",       raceStats.save());
        tag.put("pools",      pools.save());
        tag.put("flags",      flags.save());
        tag.put("skills",     skills.save());
        tag.put("skillTree",  skillTree.save());
        tag.put("techniques", techniques.save());
        tag.putLong("lastSummonTick", lastSummonTick);
        tag.putLong("lastPorungaTick", lastPorungaTick);
        tag.putLong("lastDescendTick", lastDescendTick);
        ListTag pets = new ListTag();
        pets.addAll(deadPets);
        tag.put("deadPets", pets);
        tag.putInt("alignment", alignment);
        CompoundTag tm = new CompoundTag();
        for (var e : techMastery.entrySet()) tm.putFloat(e.getKey(), e.getValue());
        tag.put("techMastery", tm);
        tag.putInt("powerPercent", powerPercent);
        tag.putBoolean("reincarnating", reincarnating);
        tag.putBoolean("friezaForce", friezaForce);
        ListTag met = new ListTag();
        for (String m : metMasters) met.add(net.minecraft.nbt.StringTag.valueOf(m));
        tag.put("metMasters", met);
        ListTag learned = new ListTag();
        for (String pose : poses) learned.add(net.minecraft.nbt.StringTag.valueOf(pose));
        tag.put("poses", learned);
        return tag;
    }

    public void load(CompoundTag tag) {
        if (tag.contains("race"))       raceStats.load(tag.getCompound("race"));
        if (tag.contains("pools"))      pools.load(tag.getCompound("pools"));
        if (tag.contains("flags"))      flags.load(tag.getCompound("flags"));
        // Nacer Legendario (0.7.0): un personaje creado ANTES de que existiera la tirada no la recibe después. La clave falta
        // solo en esas partidas; con raza y estilo ya elegidos se da por hecha.
        if (tag.contains("flags") && !tag.getCompound("flags").contains("legendaryRolled")
                && raceStats.isRaceChosen() && raceStats.isStyleChosen()) {
            flags.setLegendaryRolled(true);
        }
        if (tag.contains("skills"))     skills.load(tag.getCompound("skills"));
        // Partidas anteriores al skill tree (sin "skillTree") o con una regla de derivación vieja:
        // se migran desde las skills. El resto confía en lo guardado/sincronizado.
        if (tag.contains("techniques")) techniques.load(tag.getCompound("techniques"));
        if (tag.contains("skillTree")) skillTree.load(tag.getCompound("skillTree"));
        else if (tag.contains("race")) skillTree.setVersion(0);   // guardado real anterior al árbol: migrar desde el principio
        if (skillTree.version() < PlayerSkillTree.VERSION) {
            com.hmc.zenkai.feature.skilltree.SkillTreeMigration.migrate(this);
        }
        lastSummonTick = tag.contains("lastSummonTick") ? tag.getLong("lastSummonTick") : Long.MIN_VALUE;
        // Sin la clave (mundo anterior) valía la misma cuenta para los dos dragones: Porunga queda libre.
        lastPorungaTick = tag.contains("lastPorungaTick") ? tag.getLong("lastPorungaTick") : Long.MIN_VALUE;
        lastDescendTick = tag.contains("lastDescendTick") ? tag.getLong("lastDescendTick") : Long.MIN_VALUE;
        setAlignment(tag.contains("alignment") ? tag.getInt("alignment") : 0);
        techMastery.clear();
        if (tag.contains("techMastery")) {
            CompoundTag tm = tag.getCompound("techMastery");
            for (String k : tm.getAllKeys()) techMastery.put(k, Math.min(100f, Math.max(0f, tm.getFloat(k))));
        }
        deadPets.clear();
        if (tag.contains("deadPets")) {
            ListTag pets = tag.getList("deadPets", Tag.TAG_COMPOUND);
            for (int i = 0; i < pets.size(); i++) deadPets.add(pets.getCompound(i));
        }
        powerPercent = tag.contains("powerPercent") ? Math.max(0, tag.getInt("powerPercent")) : 50;
        reincarnating = tag.getBoolean("reincarnating");
        friezaForce = tag.getBoolean("friezaForce");
        metMasters.clear();
        if (tag.contains("metMasters")) {
            ListTag met = tag.getList("metMasters", Tag.TAG_STRING);
            for (int i = 0; i < met.size(); i++) metMasters.add(met.getString(i));
        }
        poses.clear();
        ListTag learned = tag.getList("poses", Tag.TAG_STRING);
        for (int i = 0; i < learned.size(); i++) poses.add(learned.getString(i));
        // Recalc por si los atributos cambiaron al cargar
        applyRecalc();
    }

    public int getPowerPercent() { return powerPercent; }

    public double powerFraction() { return powerPercent / 100.0; }

    /** Clampa a [0, techo por skill]. Devuelve true si cambió. */
    public boolean setPowerPercent(int pct, int maxAllowed) {
        int clamped = Math.max(0, Math.min(maxAllowed, pct));
        if (clamped == powerPercent) return false;
        powerPercent = clamped;
        return true;
    }

    /**
     * Atributo con el bono de armadura y el boost de forma aplicados. SOLO para mostrar y para cálculos de combate.
     * Para costes de TP, requisitos de MND y el cap se usa getAttribute() (el crudo): si no,
     * transformarse (o vestirse) te desbloquearía habilidades y abarataría subidas.
     */
    public int getEffectiveAttribute(ZenkaiAttributes a) {
        int raw = raceStats.getAttributeWithArmor(a);
        return switch (a) {
            case STRENGTH, DEXTERITY, WILLPOWER -> (int) Math.round(raw * statMultiplier * weightFactor);
            default -> raw; // CON y SPI no escalan con la forma; MIND tampoco
        };
    }

    /** MIND ocupada por habilidades Y técnicas. Ver MindBudget: es el único sitio donde se
     *  suman los tres orígenes. */
    public int mindUsed() { return MindBudget.used(this); }

    /** MIND libre. Puede salir NEGATIVA y no se corrige a propósito — ver MindBudget#free. */
    public int mindFree() { return MindBudget.free(this); }

    /** PL REAL. No lo baja esconder el ki. */
    @Override
    public long getPowerLevel() {
        return PowerLevel.compute(meleeUnsuppressed(), computeConFinal(), defenseUnsuppressed(),
                kiPowerUnsuppressed(), computeKiPoolFinal());
    }

    /** Física real: tampoco la baja esconder el ki. */
    @Override
    public long getPhysicalPower() {
        return Math.round(PowerLevel.physical(meleeUnsuppressed(), PowerLevel.playerBody(computeConFinal())));
    }

    /** Física en base (sin forma, pesas ni supresión): la capacidad de carga. */
    public long getBasePhysicalPower() {
        return Math.round(PowerLevel.physical(raceStats.computeMeleeFinal(), PowerLevel.playerBody(computeConFinal())));
    }

    /** PL APARENTE: el real por el % de Ki Control, con suelo. Es lo único que ven los demás. */
    @Override
    public long getApparentPowerLevel() {
        return PowerLevel.suppress(getPowerLevel(), powerFraction());
    }

    /**
     * PL LIBERABLE: lo máximo que este jugador puede sacar HOY, o sea el crudo por el techo
     * de Ki Control. No es ninguno de los otros tres:
     *   - getPowerLevelRaw()      = potencial total, aunque no puedas usarlo
     *   - getApparentPowerLevel() = lo que estás mostrando ahora mismo (el slider)
     *   - este                    = tu tope real
     * Lo consumen los maestros y los logros de PL. Con el crudo, un jugador con 1600 de
     * potencial y Ki Control al 50% desbloqueaba el logro de 1000 teniendo 800 usables.
     * Sin pesas, por la misma razón que getPowerLevelRaw: entrenar con lastre no debe
     * alejarte de los hitos.
     */
    public long getReleasablePowerLevel() {
        int cap = Math.min(100, SkillEffects.maxPowerPercent(this));
        return Math.round(getPowerLevelRaw() * (cap / 100.0));
    }

    // ── PL visible (ver PowerLevel): atributos en curva × forma, y encima pesas y ki liberado. Lineales: ×7 se lee ×7 ──
    /** Sin redondear: los cinco atributos de pelea, con armadura y con la forma. */
    private double shownExact() {
        return PowerLevel.shownFromAttributes(fightingAttributes()) * statMultiplier;
    }

    /** PL en base: sin forma, pesas ni ki liberado. */
    public double getShownBase() { return PowerLevel.shownFromAttributes(fightingAttributes()); }

    /** Suma de STR, CON, DEX, WIL y SPI, con el bono de armadura. */
    private double fightingAttributes() {
        double sum = 0.0;
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) {
            if (a != ZenkaiAttributes.MIND) sum += raceStats.getAttributeWithArmor(a);
        }
        return sum;
    }

    @Override
    public long getShownPowerLevel() {
        return Math.max(1L, Math.round(shownExact() * weightFactor));
    }

    @Override
    public long getShownApparentPowerLevel() {
        return PowerLevel.suppress(getShownPowerLevel(), powerFraction());
    }

    /** Sin pesas ni supresión, como {@link #getPowerLevelRaw()}. */
    public long getShownPowerLevelRaw() {
        return Math.max(1L, Math.round(shownExact()));
    }

    /** PL en base que marcaría al llegar a esa fuerza en base subiendo con su mismo reparto. */
    public long shownAtStrength(double strength) {
        double grow = strength / Math.max(1.0, getPowerLevelWithStatMultiplier(1.0));
        return Math.max(1L, Math.round(PowerLevel.shownFromAttributes(fightingAttributes() * grow)));
    }

    /** Lo que ven maestros, logros y requisitos del árbol: sus cifras son PL visible. */
    public long getShownReleasablePowerLevel() {
        return Math.round(shownExact() * Math.min(100, SkillEffects.maxPowerPercent(this)) / 100.0);
    }
}