package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.DefenseCurve;
import com.hmc.zenkai.feature.combat.PowerLevel;
import com.hmc.zenkai.feature.combat.ZenkaiCombatStats;
import com.hmc.zenkai.registry.ModTags;
import com.hmc.zenkai.util.MathUtil;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.EnumMap;

/**
 * Stats de combate RESUELTOS de una entidad (runtime). Implementa el mismo contrato que el
 * jugador, así que el pipeline los trata igual. Se resuelve desde un {@link EntityStatDef}:
 * PL -> atributo medio -> arquetipo -> atributos -> overrides -> pools.
 * Para entidades el stat efectivo = atributo × 1 ({@link PowerLevel#npcAttributes} ya los da en
 * daño, defensa y vida); los multiplicadores de body/ki afinan cuánto aguanta/pega por encima del PL.
 * El body es la VIDA REAL (esquiva el cap de MC). Serializable: una entidad herida conserva su
 * body tras guardar/recargar (los máximos se recalculan de atributos+mults).
 */
public final class EntityStats implements ZenkaiCombatStats {

    private final EnumMap<ZenkaiAttributes, Integer> attr = new EnumMap<>(ZenkaiAttributes.class);
    private double bodyMult = 1.0;
    private double kiMult   = 1.0;

    private int body,    bodyMax;
    private int stamina, staminaMax;
    private int energy,  energyMax;
    private int tpReward = 0;
    private boolean initialized = false;
    /** Atributo medio de la ficha, del que sale su PL ({@link PowerLevel#npcShown}). */
    private double level = 0.0;
    /** Lo que se multiplica su golpe contra un jugador: 1 en una ficha propia, que ya se arma como un jugador. */
    private double punch = 1.0;
    /** Guardada antes del rediseño del PL (2026-12-26): hay que volver a resolverla al cargar el mundo. */
    private boolean outdated = false;

    /** Suelo de fuerza (mobs sin ataque); sale de la vida y no se guarda: se recalcula en recalc(). */
    private double minStrength = 0.0;

    // Ficha automática: cuánto vale en stats del mod cada punto vanilla.
    private static final double ATTACK_FACTOR = 21.0, HEALTH_FACTOR = 3.0, ARMOR_FACTOR = 18.0;
    /** La vida de estas fichas contaba doble en la fuerza; al corregirlo pagarían un 20 % menos sin haber cambiado la pelea. */
    private static final double AUTOMATIC_REWARD = 1.2;
    private static final double HOSTILE_MIN_ATTACK = 3.0, RANGED_MIN_ATTACK = 4.0;
    // Jefe: mucha vida y ataque contenido. Con el reparto anterior (2 / 3,5 / 1,7) el PL era el mismo, pero la pelea duraba
    // siete golpes y el jugador caía en dos. Lo que declara su mod cuenta entre el mínimo y el máximo.
    private static final double BOSS_MIN_HP = 120.0, BOSS_CON_PER_HP = 25.0,
            BOSS_ATTACK_MIN = 0.7, BOSS_ATTACK_MAX = 1.0, BOSS_DEFENSE_MIN = 1.0, BOSS_DEFENSE_MAX = 1.5;

    /** Pelea en curso y escala que impone (ver {@link BossFight}). Los atributos guardados son siempre los de la ficha. */
    private final BossFight fight = new BossFight();
    private double attackScale = 1.0, guardScale = 1.0, lifeScale = 1.0;
    private double matchedStrength, matchedShown;
    /** PL que aparenta mientras esconde su poder; 0 = no lo esconde. Solo cambia lo que leen los demás. */
    private long hiddenPl;
    /** Fuerza prestada mientras dura el Cambio de Ginyu; 1 = la suya. No se guarda: el cambio no sobrevive a una recarga. */
    private double borrowed = 1.0;
    /** Fases de transformación ya hechas (0 = base; EntityStatDef.transformations). Cada fase, una sola vez. */
    private int stage = 0;

    /** Constructor por defecto (attachment sin poblar). isCombatActive()=false hasta applyDef/load. */
    public EntityStats() {
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) attr.put(a, 0);
        recalc();
    }

    /** Resuelve los stats desde el plano JSON (spawn). */
    public void applyDef(EntityStatDef def, LivingEntity le) {
        applyLevel(def, le, PowerLevel.npcLevel(def.powerLevel()));
    }

    /** Como {@link #applyDef}, con el atributo medio ya decidido (sombras, que copian la fuerza de su dueño). */
    public void applyLevel(EntityStatDef def, LivingEntity le, double level) {
        resolve(def, level);
        hiddenPl = stage == 0 ? EntityStatsManager.hiddenPowerLevel(def.entity()) : 0L;

        // El pool arranca EN PROPORCIÓN a la vida vanilla actual, no siempre lleno. En un spawn
        // normal la entidad viene entera y esto da body = bodyMax, igual que antes. Donde
        // importa es en las entidades que YA estaban en el mundo y entran aquí sin inicializar:
        // mundo anterior al mod, tipo que no tenía JSON hasta ahora, o el fallback recién
        // encendido. Con `body = bodyMax` a secas, un mob que dejaste herido estrenaba pool
        // completo con la barra a la mitad.
        float maxHp = le.getMaxHealth();
        float hpRatio = maxHp > 0f ? Math.min(1.0f, le.getHealth() / maxHp) : 1.0f;
        body    = Math.max(1, Math.round(bodyMax * hpRatio));
        stamina = staminaMax;
        energy  = energyMax;

        tpReward = resolveReward(def.rewardTp(), getPowerLevel(), le);
        initialized = true;

        // Y el espejo en la otra dirección, para que vida y pool arranquen de acuerdo aunque el
        // redondeo del ratio los haya separado un punto. Aquí es donde `le` deja de ser un
        // parámetro sin usar: hasta ahora se pasaba y no se tocaba.
        mirrorToVanilla(le);
    }

    /** Atributos y multiplicadores de una ficha propia con ese atributo medio. No toca los pools actuales. */
    private void resolve(EntityStatDef def, double level) {
        EntityArchetype arch = EntityArchetype.get(def.archetype());
        EnumMap<ZenkaiAttributes, Integer> solved = PowerLevel.npcAttributes(level, arch);

        // Overrides de atributos (absolutos o en %).
        for (var e : def.attributeOverrides().entrySet()) {
            EntityStatDef.AttrOverride ov = e.getValue();
            int base = solved.getOrDefault(e.getKey(), 0);
            int val  = ov.percent()
                    ? (int) Math.round(base * (1.0 + ov.value() / 100.0))
                    : (int) Math.round(ov.value());
            solved.put(e.getKey(), Math.max(0, val));
        }

        attr.clear();
        attr.putAll(solved);
        bodyMult = arch.bodyMult() * def.bodyMultOverride();
        kiMult   = arch.kiMult()   * def.kiMultOverride();
        this.level = level;
        punch = 1.0;
        outdated = false;
        recalc();
    }

    /** ¿Viene de un mundo anterior al rediseño del PL? */
    boolean isOutdated() { return outdated; }

    /** La vuelve a resolver con la ley actual, en la misma fase y con el mismo % de vida. */
    void refreshOutdated(EntityStatDef def, LivingEntity le) {
        if (EntitySpawnStatsHandler.isAutomatic(le)) { applyVanilla(le); return; }
        if (def == null || def.displayOnly() || def.powerLevel() <= 0) { outdated = false; return; }
        double form = stage > 0 && stage <= def.transformations().size() ? def.transformations().get(stage - 1).powerMult() : 1.0;
        applyLevel(def, le, PowerLevel.npcLevel(def.powerLevel() * form));
    }

    /**
     * Pasa a la fase siguiente: el PL pasa a ser el PL BASE de la ficha por {@code t.powerMult()} (como la forma de un jugador)
     * y los atributos se vuelven a resolver con el mismo arquetipo y los mismos overrides, así que vida,
     * daño, defensa y pools suben como si el mob hubiera nacido con ese PL. La vida se conserva en
     * PROPORCIÓN (sube el máximo y el body con él) y encima recupera {@code t.healPct()} % del máximo;
     * stamina y ki se rellenan. El multiplicador es sobre el PL base, no encadenado.
     */
    public void advanceStage(EntityStatDef def, LivingEntity le, EntityTransformation t) {
        if (!initialized) return;
        float ratio = bodyMax <= 0 ? 1f : body / (float) bodyMax;

        resolve(def, PowerLevel.npcLevel(def.powerLevel() * t.powerMult()));

        body    = MathUtil.clamp(Math.round(bodyMax * ratio) + (int) Math.round(bodyMax * t.healPct() / 100.0), 1, bodyMax);
        stamina = staminaMax;
        energy  = energyMax;
        tpReward = resolveReward(def.rewardTp(), getPowerLevel(), le);
        stage++;
        hiddenPl = 0L;
        mirrorToVanilla(le);
    }

    /** Vuelve a la fase base con la vida llena: un jefe que se retira se cura y puede volver a transformarse. */
    public void resetStages(EntityStatDef def, LivingEntity le) {
        stage = 0;
        le.setHealth(le.getMaxHealth());
        applyDef(def, le);
        body = bodyMax;
        mirrorToVanilla(le);
    }

    /**
     * TP por matarla, según "rewards.tp" de la ficha: un entero fijo, "auto" (por PL) o "animal". "animal" es la misma
     * fórmula que la de un animal sin stats (vida máxima, ver EntityDeathRewardHandler): la fauna criable necesita PL para
     * defenderse, y pagada por PL sería una granja de TP.
     */
    private static int resolveReward(String raw, long pl, LivingEntity le) {
        int auto = (int) Math.max(1, Math.round(pl * ServerConfig.tpPerPl()));
        if (raw == null || raw.equalsIgnoreCase("auto")) return auto;
        if (raw.equalsIgnoreCase("animal")) {
            return (int) Math.max(1, Math.round(le.getMaxHealth() * ServerConfig.tpPerPl()));
        }
        try { return Math.max(0, Integer.parseInt(raw.trim())); }
        catch (Exception ex) { return auto; }
    }

    // ── Pools: MISMAS fórmulas y escalas de config que el jugador (simetría del pipeline),
    //    con los multiplicadores del arquetipo encima (body/ki). ──
    private void recalc() {
        double con = getAttr(ZenkaiAttributes.CONSTITUTION);
        double dex = getAttr(ZenkaiAttributes.DEXTERITY);
        double spi = getAttr(ZenkaiAttributes.SPIRIT);
        this.bodyMax    = (int) Math.max(1, Math.round((10 + con * bodyMult * ServerConfig.bodyScale()) * guardScale * lifeScale));
        this.staminaMax = (int) Math.max(1, Math.round(90 + com.hmc.zenkai.feature.StatSynergy.stamina((int) dex, (int) con, 1.0) * ServerConfig.staminaScale()));
        this.energyMax  = (int) Math.max(1, Math.round(90 + spi * kiMult * ServerConfig.energyScale()));
        this.minStrength = getAttr(ZenkaiAttributes.STRENGTH) > 0 || getAttr(ZenkaiAttributes.WILLPOWER) > 0 ? 0.0
                : PowerLevel.strengthFromShown(minShown());
    }

    /** Un mob sin ataque marca al menos un cuarto de su vida vanilla ({@link #HEALTH_FACTOR}). */
    private double minShown() {
        return bodyMax * 0.25 / HEALTH_FACTOR;
    }

    /** Espejo de un jugador (muñeco de «/zenkai debug dummy»): ataque, defensa y ki como números finales y SU cuerpo máximo
     *  tal cual, lleno. No es el reparto normal de un NPC por PL. */
    public void mirrorPlayer(int melee, int defense, int kiPower, int body, LivingEntity le) {
        attr.clear();
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) attr.put(a, 0);
        attr.put(ZenkaiAttributes.STRENGTH, melee);
        attr.put(ZenkaiAttributes.DEXTERITY, defense);
        attr.put(ZenkaiAttributes.WILLPOWER, kiPower);
        attr.put(ZenkaiAttributes.SPIRIT, kiPower);
        attr.put(ZenkaiAttributes.CONSTITUTION, Math.max(1, body - 10));
        bodyMult = 1.0 / Math.max(1.0e-6, ServerConfig.bodyScale()); // así recalc() da exactamente `body`
        kiMult = 1.0;
        punch = 1.0;
        outdated = false;
        recalc();
        level = PowerLevel.automaticLevel(melee, defense, bodyMax, punch);
        this.body = bodyMax;
        stamina = staminaMax;
        energy = energyMax;
        tpReward = 0;
        initialized = true;
        mirrorToVanilla(le);
    }

    public int getAttr(ZenkaiAttributes a) { return attr.getOrDefault(a, 0); }
    public boolean isInitialized()       { return initialized; }
    public boolean isTransformed()       { return stage > 0; }
    public int getStage()                { return stage; }
    public int getTpReward()             { return tpReward; }
    public BossFight fight()             { return fight; }
    public boolean isScaled()            { return attackScale != 1.0 || guardScale != 1.0 || lifeScale != 1.0; }

    /** Solo ataque y defensa: la vida que le queda no cambia, o el cambio lo curaría. */
    public void setBorrowed(double factor) { this.borrowed = factor; }

    /** Fuerza de la ficha, sin la escala de la pelea. */
    public double baseStrength() {
        return Math.max(minStrength, strengthAt(1.0, 1.0, 1.0));
    }

    /** Fuerza que tendría con esa escala, sin aplicarla. */
    double strengthAt(double attack, double guard, double life) {
        double sheetBody = bodyMax / (guardScale * lifeScale);
        return PowerLevel.npcStrength(getAttr(ZenkaiAttributes.STRENGTH) * attack, getAttr(ZenkaiAttributes.WILLPOWER) * attack,
                getAttr(ZenkaiAttributes.DEXTERITY) * guard, sheetBody * guard * life, punch);
    }

    /** Lo que se multiplica su golpe contra un jugador (ver {@link DefenseCurve#NPC_VS_PLAYER}). */
    public double playerPunch() { return punch; }

    /** Atributo medio de la ficha, sin la escala de la pelea. */
    double sheetLevel() { return level; }

    /** Ataque de la ficha, sin la escala de la pelea. */
    double sheetAttack() {
        return Math.max(1.0, Math.max(getAttr(ZenkaiAttributes.STRENGTH), getAttr(ZenkaiAttributes.WILLPOWER)));
    }

    /**
     * Fuerza y PL del rival al que iguala; 0 = pelea con su ficha. Es lo que se lee de él: medirlo por sus atributos escalados lo
     * traducía con la ley del NPC, y un jefe que igualaba a alguien de PL 4,8K con forma marcaba 20K.
     */
    void setMatched(double strength, double shown) {
        matchedStrength = strength;
        matchedShown = shown;
    }

    /** Escala de la pelea. Conserva el % de vida, así que la barra no se mueve. */
    void setScales(double attack, double guard, double life) {
        if (attack == attackScale && guard == guardScale && life == lifeScale) return;
        double ratio = bodyMax <= 0 ? 1.0 : body / (double) bodyMax;
        attackScale = attack;
        guardScale = guard;
        lifeScale = life;
        recalc();
        if (body > 0) body = MathUtil.clamp((int) Math.round(bodyMax * ratio), 1, bodyMax);
    }

    /** Vuelve a leer la ficha automática. Quien tiene ficha JSON con poder propio no cambia. */
    void refreshAutomatic(LivingEntity le) {
        if (!EntitySpawnStatsHandler.isAutomatic(le)) return;
        setScales(1.0, 1.0, 1.0);
        applyVanilla(le);
    }

    // ── ZenkaiCombatStats ─────────────────────────────────────────────────────
    @Override public boolean isCombatActive()     { return initialized; }
    @Override public double computeMeleeFinal()   { return getAttr(ZenkaiAttributes.STRENGTH) * attackScale * borrowed; }
    @Override public double computeDefenseFinal() { return getAttr(ZenkaiAttributes.DEXTERITY) * guardScale * borrowed; }
    @Override public double computeKiPowerFinal() { return getAttr(ZenkaiAttributes.WILLPOWER) * attackScale * borrowed; }
    @Override public double computeKiPoolFinal()  { return getAttr(ZenkaiAttributes.SPIRIT); }
    @Override public double computeConFinal()     { return getAttr(ZenkaiAttributes.CONSTITUTION); }

    @Override public int  getBody()          { return body; }
    @Override public int  getBodyMax()       { return bodyMax; }
    @Override public void addBody(int delta) { body = MathUtil.clamp(body + delta, 0, bodyMax); }

    @Override public int  getStamina()          { return stamina; }
    @Override public int  getStaminaMax()       { return staminaMax; }
    @Override public void consumeStamina(int a) { stamina = MathUtil.clamp(stamina - a, 0, staminaMax); }
    @Override public int  getEnergy()           { return energy; }
    @Override public int  getEnergyMax()        { return energyMax; }

    // ── NBT ────────────────────────────────────────────────────────────────────
    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putBoolean("init", initialized);
        t.putInt("stage", stage);
        CompoundTag a = new CompoundTag();
        for (var e : attr.entrySet()) a.putInt(e.getKey().name(), e.getValue());
        t.put("attr", a);
        t.putDouble("bodyMult", bodyMult);
        t.putDouble("kiMult",   kiMult);
        if (!outdated) {
            t.putDouble("level", level);
            t.putDouble("punch", punch);
        }
        t.putInt("body",    body);
        t.putInt("stamina", stamina);
        t.putInt("energy",  energy);
        t.putInt("tpReward", tpReward);
        if (hiddenPl > 0L) t.putLong("hiddenPl", hiddenPl);
        if (isScaled()) {
            t.putDouble("attackScale", attackScale);
            t.putDouble("guardScale", guardScale);
            t.putDouble("lifeScale", lifeScale);
            t.putDouble("matchedStrength", matchedStrength);
            t.putDouble("matchedShown", matchedShown);
        }
        CompoundTag dealt = fight.saveDamage();
        if (!dealt.isEmpty()) t.put("bossDamage", dealt);
        return t;
    }

    public void load(CompoundTag t) {
        this.initialized = t.getBoolean("init");
        // "transformed" (booleano) es el formato de la primera versión: equivale a la fase 1.
        this.stage = t.contains("stage") ? t.getInt("stage") : (t.getBoolean("transformed") ? 1 : 0);
        CompoundTag a = t.getCompound("attr");
        for (ZenkaiAttributes x : ZenkaiAttributes.values()) attr.put(x, a.getInt(x.name()));
        this.bodyMult = t.contains("bodyMult") ? t.getDouble("bodyMult") : 1.0;
        this.kiMult   = t.contains("kiMult")   ? t.getDouble("kiMult")   : 1.0;
        this.tpReward = t.getInt("tpReward");
        this.hiddenPl = t.getLong("hiddenPl");
        this.level = t.getDouble("level");
        this.punch = t.contains("punch") ? t.getDouble("punch") : 1.0;
        this.outdated = initialized && !t.contains("level");
        // Antes de recalc(): el cuerpo guardado es el escalado y con el máximo de la ficha se recortaría.
        this.attackScale = t.contains("attackScale") ? t.getDouble("attackScale") : 1.0;
        this.guardScale  = t.contains("guardScale")  ? t.getDouble("guardScale")  : 1.0;
        this.lifeScale   = t.contains("lifeScale")   ? t.getDouble("lifeScale")   : 1.0;
        this.matchedStrength = t.getDouble("matchedStrength");
        this.matchedShown = t.getDouble("matchedShown");
        fight.loadDamage(t.getCompound("bossDamage"));
        recalc();
        this.body    = MathUtil.clamp(t.getInt("body"),    0, bodyMax);
        this.stamina = MathUtil.clamp(t.getInt("stamina"), 0, staminaMax);
        this.energy  = MathUtil.clamp(t.getInt("energy"),  0, energyMax);
    }

    /**
     * Ficha automática de cualquier mob sin JSON (vanilla o de otro mod): sale de su vida, ataque y armadura.
     * Es jefe quien su mod marca como tal (tag {@code zenkai:bosses}, que incluye el común {@code c:bosses}): sus stats
     * salen sobre todo de la vida, porque muchos declaran poco ataque y nada de armadura (o pegan por código, con ataque 1).
     */
    public void applyVanilla(LivingEntity le) {
        double hp    = le.getMaxHealth();
        double atk   = attrOr(le, Attributes.ATTACK_DAMAGE, 0.0);
        double armor = attrOr(le, Attributes.ARMOR, 0.0);
        boolean ranged = le instanceof RangedAttackMob;
        if (ranged) atk = Math.max(atk, RANGED_MIN_ATTACK);
        else if (le instanceof Enemy) atk = Math.max(atk, HOSTILE_MIN_ATTACK);

        double str = atk * ATTACK_FACTOR, con = hp * HEALTH_FACTOR, dex = armor * ARMOR_FACTOR;
        if (le.getType().is(ModTags.EntityTypes.BOSSES)) {
            double size = Math.max(hp, BOSS_MIN_HP);
            str = Math.max(size * BOSS_ATTACK_MIN, Math.min(str, size * BOSS_ATTACK_MAX));
            con = size * BOSS_CON_PER_HP;
            dex = Math.max(size * BOSS_DEFENSE_MIN, Math.min(dex, size * BOSS_DEFENSE_MAX));
        }

        attr.clear();
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) attr.put(a, 0);
        attr.put(ZenkaiAttributes.CONSTITUTION, (int) Math.max(1, Math.round(con)));
        attr.put(ZenkaiAttributes.STRENGTH,     (int) Math.max(0, Math.round(str)));
        attr.put(ZenkaiAttributes.DEXTERITY,    (int) Math.max(0, Math.round(dex)));

        bodyMult = 1.0;
        kiMult   = 1.0;
        punch = DefenseCurve.NPC_VS_PLAYER;
        outdated = false;
        recalc();
        level = PowerLevel.automaticLevel(str, dex, bodyMax / (guardScale * lifeScale), punch);
        // Mismo criterio que applyDef: el pool arranca EN PROPORCIÓN a la vida vanilla actual, no siempre lleno: un mob
        // que ya estaba herido (mundo anterior al mod, fallback recién encendido) no debe estrenar pool completo.
        float maxHp = (float) hp;
        float hpRatio = maxHp > 0f ? Math.min(1.0f, le.getHealth() / maxHp) : 1.0f;
        body    = Math.max(1, Math.round(bodyMax * hpRatio));
        stamina = staminaMax;
        energy  = energyMax;

        // Un animal paga por vida (una granja no debe pagar por PL); el hoglin es Animal pero es un monstruo.
        tpReward = le instanceof net.minecraft.world.entity.animal.Animal && le.getType().getCategory() != MobCategory.MONSTER
                ? resolveReward("animal", getPowerLevel(), le)
                : resolveReward("auto", Math.round(getPowerLevel() * AUTOMATIC_REWARD), le);
        initialized = true;
        mirrorToVanilla(le);
    }

    /** Un mob sin ataque (vaca, aldeano) tiene ataque 0 y la fórmula daría 0: marca al menos un cuarto de su vida. */
    @Override
    public long getPowerLevel() {
        if (matchedStrength > 0.0) return Math.round(Math.max(matchedStrength, baseStrength()) * borrowed);
        double strength = PowerLevel.npcStrength(computeMeleeFinal(), computeKiPowerFinal(), computeDefenseFinal(), bodyMax, punch);
        return Math.round(Math.max(strength, minStrength));
    }

    /** El PL de la ficha, tal cual; en una pelea de jefe, el del rival al que iguala si es mayor. */
    @Override
    public long getShownPowerLevel() {
        double floor = bodyMax / (guardScale * lifeScale) * 0.25 / HEALTH_FACTOR;
        double shown = Math.max(Math.max(PowerLevel.npcShown(level), matchedShown), floor);
        // El PL visible no es proporcional a la fuerza: se pasa por ella para que leerlo cuadre con cómo pega.
        if (borrowed != 1.0) shown = PowerLevel.shownFromStrength(PowerLevel.strengthFromShown(shown) * borrowed);
        return Math.max(1L, Math.round(shown));
    }

    /** Quien esconde su poder engaña al scouter y al Ki Sense; las mecánicas usan {@link #getPowerLevel}. */
    @Override
    public long getApparentPowerLevel() {
        return hiddenPl > 0L ? Math.min(getPowerLevel(), Math.round(PowerLevel.strengthFromShown(hiddenPl))) : getPowerLevel();
    }

    @Override
    public long getShownApparentPowerLevel() {
        return hiddenPl > 0L ? Math.min(getShownPowerLevel(), hiddenPl) : getShownPowerLevel();
    }

    @Override
    public long getPhysicalPower() {
        return Math.round(Math.max(PowerLevel.npcPhysical(computeMeleeFinal(), bodyMax, punch), minStrength));
    }

    private static double attrOr(LivingEntity le, Holder<Attribute> a, double fallback) {
        var inst = le.getAttribute(a);   // ATTACK_DAMAGE no existe en pasivos
        return inst == null ? fallback : inst.getValue();
    }

// ── ESPEJO A LA VIDA VANILLA ──────────────────────────────────────────────

    /** Vida vanilla mínima mientras quede body. Solo tiene que ser > 0. */
    private static final float MIN_MIRROR_HEALTH = 0.01f;

    /**
     * Última vida que escribimos NOSOTROS y el maxHealth con el que se calculó. Con estos dos
     * reconcile() distingue "esta vida la puso el espejo" de "esta vida la ha tocado otro".
     * No van a NBT a propósito: al cargar valen NaN y el primer reconcile los resiembra.
     */
    private float lastMirrored  = Float.NaN;
    private float lastMaxHealth = Float.NaN;

    /**
     * Proyecta el body sobre la vida vanilla conservando el RATIO. Lo que lea
     * getHealth()/getMaxHealth() (barra del Wither, del dragón, corazones de montura, HUDs de
     * terceros) queda correcto sin tocar nada suyo.
     * EL SUELO YA NO ES 1.0. Con 1.0, un mob de 20 de vida no podía enseñar menos del 5% de
     * barra, y reconcile leía ese 5% como curación externa y le devolvía body: los mobs
     * pequeños se curaban solos al borde de la muerte. Basta con que sea > 0 para que
     * isDeadOrDying() siga siendo false; matar sigue siendo cosa del pipeline de daño.
     */
    public void mirrorToVanilla(LivingEntity le) {
        if (bodyMax <= 0) return;
        float maxHp = le.getMaxHealth();
        if (maxHp <= 0f) return;

        float target = maxHp * (body / (float) bodyMax);
        le.setHealth(Math.max(MIN_MIRROR_HEALTH, Math.min(maxHp, target)));

        lastMirrored  = le.getHealth();   // se relee: setHealth clampa por su cuenta
        lastMaxHealth = maxHp;
    }

    /**
     * Reconciliación por tick. Traduce a body las escrituras de vida que NO hemos hecho
     * nosotros (cristales del End, /data, otro mod) y vuelve a proyectar.
     * NO SE RECONCILIA A UN MUERTO. En el tick en el que la entidad muere, su vida vanilla es 0
     * y lastMirrored todavía es la de antes del golpe: el delta se leería como una escritura
     * externa enorme, el suelo de 1 punto devolvería el pool a 1 y la proyección le pondría
     * vida otra vez. Y eso no es solo un parpadeo — die() ya ha corrido, pero al volver
     * isDeadOrDying() a false, baseTick deja de llamar a tickDeath() y la entidad no se elimina
     * NUNCA. Es exactamente el bug de "el mob no muere".
     * Las otras dos reglas siguen igual: umbral RELATIVO al maxHealth (el ruido de coma
     * flotante no cuenta como curación) y un delta que redondea a 0 puntos de body se descarta
     * en vez de forzarse a ±1.
     */
    public void reconcile(LivingEntity le) {
        if (!initialized || bodyMax <= 0) return;
        if (body <= 0 || le.isDeadOrDying() || le.isRemoved()) return;

        float maxHp = le.getMaxHealth();
        if (maxHp <= 0f) return;

        // Primera pasada tras cargar del disco, o alguien ha cambiado MAX_HEALTH: no hay delta
        // que interpretar, solo se resiembra la proyección.
        if (Float.isNaN(lastMirrored) || lastMaxHealth != maxHp) {
            mirrorToVanilla(le);
            return;
        }

        float delta = le.getHealth() - lastMirrored;
        float minDelta = Math.max(0.05f, maxHp * 0.005f);
        if (Math.abs(delta) < minDelta) return;

        int bodyDelta = (int) Math.round(delta * (bodyMax / maxHp));
        if (bodyDelta == 0) return;

        // MATAR NO ES COSA DE AQUÍ: una escritura externa puede vaciar el pool pero no rematar.
        // El suelo es 1 y el pipeline de daño se encarga del golpe final.
        body = MathUtil.clamp(body + bodyDelta, 1, bodyMax);
        mirrorToVanilla(le);
    }
}