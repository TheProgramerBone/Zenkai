package com.hmc.zenkai.feature.player;

import net.minecraft.nbt.CompoundTag;

public class PlayerStateFlags {

    private boolean isImmortal  = false;
    private boolean isDivine    = false;
    private boolean isLegendary = false;
    private boolean flyEnabled  = false;
    private boolean chargingKi  = false;
    /** Murió en un mundo hardcore. Yemma no revive a estos: su trato es con las almas que
     *  aún tienen cuerpo al que volver. Solo las esferas del dragón lo deshacen. */
    private boolean hardcoreDeath = false;

    /** Acelerador del motor de vuelo 0..1 (client/fly/FlightMotor, llega por FlyThrustPacket). Solo servidor, transitorio:
     *  ni NBT ni sync. */
    private double flyThrottle = 0.0;

    /**
     * Alto de la hitbox de vuelo YA aplicado (feature/flight/FlightHitbox), por lado; {@link
     * com.hmc.zenkai.feature.flight.FlightHitbox#STANDING} = la de vanilla. Transitorio (ni NBT ni sync): sirve para
     * llamar a refreshDimensions() solo cuando cambia y para no crecer si no cabe.
     */
    private float appliedFlyHeight = com.hmc.zenkai.feature.flight.FlightHitbox.STANDING;

    /**
     * Cuenta atrás (ticks, transitoria, NO se guarda) del aterrizaje de emergencia: cuando el
     * jugador pierde la capacidad de volar a media altura (sobrecarga, respec de la skill Fly),
     * FlightSystem.tick() no corta mayfly/flying en seco — mantiene el vuelo unos ticks más con
     * velocidad recortada y descenso forzado hasta tocar el suelo o agotar esta cuenta. Ver
     * FlightSystem para el detalle; 0 = no está en aterrizaje de emergencia.
     */
    private int emergencyLandingTicks = 0;

    /**
     * El jugador sostiene Shift + la tecla de cargar ki ("forzar" el 100%). A diferencia de
     * los estados de vuelo, esto SÍ tiene que ir en save()/load(): SyncPlayerStatsPacket usa exactamente
     * ese round-trip de NBT como transporte de red cada tick (PlayerLifeCycle.syncIfServer, vía
     * ZenkaiTickHandlers) — el vuelo se libra de necesitar ese sync porque su efecto visual viaja
     * por paquetes propios, esto no tiene ese atajo y el cliente lo
     * necesita para el temblor del gauge/cámara. Mismo tratamiento que chargingKi (también
     * persistido pese a ser en esencia un estado de input) por el mismo motivo. Lo escribe
     * OverdriveChargePacket, edge-triggered desde el cliente (mismo patrón que FlyThrustPacket).
     */
    private boolean overdriveCharging = false;

    /** Ya rompió el 100% de powerPercent alguna vez (persistente). Determina cuánto tarda el
     *  temblor de romper el límite las siguientes veces (ver OverdriveTuning/KiChargeSystem) —
     *  el mod no vuelve a preguntarle al sistema de logros de Minecraft si ya lo completó en
     *  ningún otro sitio, así que aquí tampoco: es nuestro propio flag. */
    private boolean hasBrokenOverdriveOnce = false;

    /**
     * Completó el ritual de Oozaru al menos una vez (Oozaru -> Super Oozaru -> SSJ4, ver
     * OozaruSystem/PlayerFormAttachment). Super Oozaru se controla con SSJ1
     * (FormAccess.readyForSuperOozaru) y el salto a SSJ4 pide SSJ3 (readyForSsj4Ritual); SSJ4
     * no queda utilizable/visible en la rueda ni en el árbol hasta completarlo una vez — ver
     * FormAccess.unlocked(SSJ4). Persistente: no hay que repetir el ritual cada partida ni
     * cada respec, solo re-comprar el nivel si se pierde por respec.
     */
    private boolean hasSsj4Ritual = false;

    /**
     * Llegó a Súper Oozaru al menos una vez. Lo REVELA en el árbol de transformaciones
     * (SkillTreeNodes.revealed): se puede controlar desde SSJ1, pero el usuario quiere que el
     * nodo no aparezca hasta que el jugador lo consiga (2026-10-21). Persistente, viaja al
     * cliente por este mismo save()/load().
     */
    private boolean reachedSuperOozaru = false;

    /**
     * Beast desbloqueado por furia: una mascota propia o un miembro de la party murió cerca del
     * jugador teniendo él la maestría de Mystic requerida (ver RageSystem). Persistente, igual que
     * hasSsj4Ritual, y viaja al cliente por este mismo save()/load() para que la rueda lo sepa.
     */
    private boolean beastFury = false;
    /** Rage Forms: gameTime del servidor del último despertar o progreso por un aliado (-1 = nunca). Ver RageSystem. */
    private long rageAllyEventTick = -1L;
    /** Rage Forms: gameTime del último despertar o progreso por un hecho MENOR (mascota, aliado derribado); enfriamiento corto aparte. */
    private long rageMinorEventTick = -1L;
    /** Rage Forms: ids de los últimos hechos recompensados (anillo), contra recompensar dos veces lo mismo. */
    private final java.util.ArrayDeque<String> rageEventIds = new java.util.ArrayDeque<>();
    public static final int RAGE_EVENT_IDS_CAP = 64;
    /** Formas cuya secuencia larga (primera transformación) ya se vio. Del PERSONAJE: la reencarnación lo reinicia. */
    private final java.util.LinkedHashSet<String> longCinematicSeen = new java.util.LinkedHashSet<>();
    /**
     * Descubrimiento de formas (vistazo temporal): forma que el jugador lleva PRESTADA ahora ("" = ninguna) y el gameTime en
     * que se acaba. Mientras dura, FormAccess la da por desbloqueada sin poseer su nodo. Ver FormGlimpse.
     */
    private String glimpseForm = "";
    private long glimpseUntil = 0L;
    /** Por forma: gameTime a partir del cual puede volver a recibir SU vistazo (corre desde que empieza el anterior). */
    private final java.util.LinkedHashMap<String, Long> glimpseCooldowns = new java.util.LinkedHashMap<>();
    /**
     * Borra lo que el personaje fue ganando y no sale de sus atributos ni de su árbol (reseteo completo de un op; lista
     * decidida por el usuario, 2026-12-27). Las posturas y los maestros conocidos NO están aquí a propósito.
     */
    public void clearCharacterProgress() {
        earnedMind = 0;
        satiety = 0.0;
        absorbedTypes.clear();
        absorbedPoints.clear();
        copiedTechs.clear();
        arcosianPp = 0.0;
        fusionDonors.clear();
        fusedAt = 0L;
        rageAllyEventTick = -1L;
        rageMinorEventTick = -1L;
        rageEventIds.clear();
        longCinematicSeen.clear();
        soulBalance = 0;
        yemmaMeritSouls = 0;
        hfilRegions = 0;
        yemmaDeathPaid = false;
        uiHeat = 0.0;
        ueCharge = 0.0;
        uiDominion = 0.0;
        divineDominion = 0.0;
        overdriveCharging = false;
        hasBrokenOverdriveOnce = false;
        zenkaiReadyAt = 0L;
        majinReformReadyAt = 0L;
        htcUsed = 0L;
        htcRefreshAt = 0L;
        clearGlimpses();
    }

    /** Borra la forma prestada, los enfriamientos y los descubrimientos (con su descuento). */
    public void clearGlimpses() {
        glimpseForm = "";
        glimpseUntil = 0L;
        glimpseCooldowns.clear();
        discoveredForms.clear();
    }
    /** Fusión namekiana: ids (UUID) de los donantes con los que ya se fundió; una fusión por donante y sin tope total (como la absorción del Majin). */
    private final java.util.LinkedHashSet<String> fusionDonors = new java.util.LinkedHashSet<>();
    /** Formas descubiertas (id -> true si la despertó la furia): la compra del nodo sale con descuento. Persistente. */
    private final java.util.LinkedHashMap<String, Boolean> discoveredForms = new java.util.LinkedHashMap<>();
    /** false SOLO en partidas anteriores a Rage Forms (la clave no existe): RageMigration las pone al día al entrar. */
    private boolean rageMigrated = true;

    /**
     * Audiencia divina concedida por un maestro (Tori-Bot hoy; ver GodKiAudiencePacket): la
     * cadena de God Ki del árbol pasa de SELLADA a HABILITADA y se puede afrontar la prueba. No
     * da God Ki por sí sola. Persistente, viaja al cliente por este mismo save()/load().
     */
    private boolean godKiAudience = false;

    /**
     * Ya se hizo la tirada de «nacer Legendario» de ESTE personaje (ver LegendaryBirth). Una por vida: la reencarnación crea
     * un attachment nuevo y por eso vuelve a false. Sin él, volver a elegir raza o estilo repetiría la tirada.
     */
    private boolean legendaryRolled = false;
    /**
     * El deseo de potencial ya le dio al Namekiano el indicio del poder que hay por encima del Súper Namekiano: su nodo oculto
     * (Naranja) pasa a verse en el árbol. Persistente; viaja al cliente por este mismo save()/load().
     */
    private boolean namekOrangeHinted = false;

    /**
     * Cola de saiyan: una de las tres condiciones de Oozaru (junto con raza y luna llena, ver
     * OozaruConditions). Por defecto true: cada saiyan nace con ella. La pierde si se la cortan
     * siendo Oozaru (TailCut) y Kami se la hace crecer. No se restringe por raza aquí: PlayerStateFlags no conoce razas,
     * ese filtro vive en OozaruConditions.
     */
    private boolean hasTail = true;

    /** Power Points del Arcosiano (ver ArcosianPowerSystem): tanque que se llena en reposo. Va en
     *  save()/load() porque ese round-trip de NBT es también el transporte de red (ver
     *  overdriveCharging). */
    private double arcosianPp = 0.0;
    /** Técnicas físicas copiadas de una presa al tragarla: se quedan para siempre. */
    private final java.util.LinkedHashSet<String> copiedTechs = new java.util.LinkedHashSet<>();
    public java.util.Set<String> copiedTechs() { return copiedTechs; }
    /** MIND ganada con hitos: no cuesta TP, no se devuelve y no encarece los siguientes puntos. Ver MindBudget.total. */
    private int earnedMind = 0;
    public int getEarnedMind() { return earnedMind; }
    /** Habitación del Tiempo: ticks de tiempo acelerado gastados y gameTime en que se rellenan. Ver HtcStay. */
    private long htcUsed = 0L, htcRefreshAt = 0L;
    public long getHtcUsed() { return htcUsed; }
    public long getHtcRefreshAt() { return htcRefreshAt; }
    public void setHtcStay(long used, long refreshAt) { this.htcUsed = used; this.htcRefreshAt = refreshAt; }
    public void addEarnedMind(int v) { this.earnedMind = Math.max(0, earnedMind + v); }

    /** Barra de Saciedad del Majin, 0-100 (ver MajinSatiety). */
    private double satiety = 0.0;
    public double getSatiety() { return satiety; }
    public void setSatiety(double v) { this.satiety = Math.max(0.0, Math.min(100.0, v)); }
    /** Tipos de criatura absorbidos alguna vez, en orden (ver MajinCatalog). */
    private final java.util.LinkedHashSet<String> absorbedTypes = new java.util.LinkedHashSet<>();
    public java.util.Set<String> getAbsorbedTypes() { return java.util.Collections.unmodifiableSet(absorbedTypes); }
    /** @return true si era un tipo nuevo. */
    public boolean addAbsorbedType(String id) { return absorbedTypes.add(id); }
    public void clearAbsorbedTypes() { absorbedTypes.clear(); }

    /** Puntos de atributo ganados con el catálogo. Aparte de los tipos: olvidar las criaturas no los quita. */
    private final java.util.EnumMap<com.hmc.zenkai.feature.ZenkaiAttributes, Integer> absorbedPoints =
            new java.util.EnumMap<>(com.hmc.zenkai.feature.ZenkaiAttributes.class);
    public java.util.Map<com.hmc.zenkai.feature.ZenkaiAttributes, Integer> getAbsorbedPoints() {
        return java.util.Collections.unmodifiableMap(absorbedPoints);
    }
    public void addAbsorbedPoints(java.util.Map<com.hmc.zenkai.feature.ZenkaiAttributes, Integer> points) {
        points.forEach((a, v) -> { if (v > 0) absorbedPoints.merge(a, v, Integer::sum); });
    }
    public void clearAbsorbedPoints() { absorbedPoints.clear(); }

    /** Barra de calor de Ultra Instinct, 0-100 (ver OverlayMetersSystem). */
    private double uiHeat = 0.0;
    /** Barra de daño acumulado de Ultra Ego, 0-100. */
    private double ueCharge = 0.0;
    /** Dominio del Ultra Instinto (0..100): cuánto sabe esquivar. 0-50 es la Señal; 50-100, el Dominado. Solo sube esquivando golpes
     *  de verdad (OverlayMetersSystem.gainDominion). */
    private double uiDominion = 0.0;
    /** Dominio divino (0..100), ver DivineDominion. Negativo = partida anterior a él: DivineDominion le pone el inicial. */
    private double divineDominion = -1.0;

    /** Ya recibió las pesas de Kaio-sama (hoy solo la capa; los tirantes los da Roshi). Regalo de una
     *  sola vez: sin este flag, pedirlas repetidas veces sería una granja infinita de
     *  WEIGHTED_STRAPS/WEIGHTED_CAPE gratis. */
    private boolean receivedKaioWeights = false;

    /** El jugador está muerto / en el otro mundo. */
    private boolean inOtherworld = false;
    /** gameTime en que fue enviado al otro mundo (para el contador de Yemma). */
    private long otherworldSince = 0L;
    /**
     * Visita a la Tierra por Uranai Baba: ticks que le quedan (0 = sin visita). Se guarda como ticks restantes y no como
     * instante de fin porque el reloj solo corre con el jugador conectado. Durante la visita {@code inOtherworld} sigue
     * puesto (sigue muerto: halo, Esferas, Yemma al volver); este campo es lo que dice que está en la Tierra.
     */
    private long earthVisitTicksLeft = 0L;
    /**
     * Espera hasta poder pedir otra visita a Baba (0 = libre). Empieza al TERMINAR una visita y, como el reloj de la visita,
     * solo avanza con el jugador conectado. Sin ella se encadenarían visitas sin coste. Se borra al revivir y con
     * {@code /zenkai reset visit}.
     */
    private long earthVisitCooldownTicks = 0L;

    /** Almas entregadas a Yemma y sin gastar (ver YemmaPenance). */
    private int soulBalance = 0;
    public int getSoulBalance() { return soulBalance; }
    public void setSoulBalance(int v) { this.soulBalance = Math.max(0, v); }
    /** Almas de mérito ya cobradas: descuento permanente de la espera de Yemma. */
    private int yemmaMeritSouls = 0;
    public int getYemmaMeritSouls() { return yemmaMeritSouls; }
    public void setYemmaMeritSouls(int v) { this.yemmaMeritSouls = Math.max(0, v); }
    /** Regiones del HFIL recorridas, un bit por cada una de YemmaPenance.REGIONS. */
    private int hfilRegions = 0;
    public int getHfilRegions() { return hfilRegions; }
    public void setHfilRegions(int v) { this.hfilRegions = v; }
    /** Ya pagó el alma que acorta la espera de ESTA muerte; se apaga al volver a morir. */
    private boolean yemmaDeathPaid = false;
    public boolean isYemmaDeathPaid() { return yemmaDeathPaid; }
    public void setYemmaDeathPaid(boolean v) { this.yemmaDeathPaid = v; }

    /** gameTime en que expira el estado "en combate". Ver InCombatState: es un instante
     *  futuro y no un contador para no tener que decrementarlo cada tick. */
    private long inCombatUntil = 0L;

    /** gameTime hasta el que el jugador está EN el ritual de God Ki (candidato o participante): el
     *  cliente oculta el gauge de carga de ki (el texto del ritual se solapaba con él). Instante futuro,
     *  como inCombatUntil: caduca solo, sin tener que apagarlo. Viaja en save()/load() (transporte de sync). */
    private long godKiRitualUntil = 0L;

    /** gameTime hasta el que está concentrado en el Sentir Ki (ojos cerrados). Instante futuro: caduca solo si el cliente
     *  deja de escanear. Viaja en save()/load(), que es el transporte hacia quienes lo ven. */
    private long senseFocusUntil = 0L;
    public long getSenseFocusUntil() { return senseFocusUntil; }
    public void setSenseFocusUntil(long t) { this.senseFocusUntil = t; }

    /** gameTime hasta el que dura el salvavidas de Whis (ver WhisWard); 0 = sin él. Viaja en save()/load() para su insignia. */
    private long whisWardUntil = 0L;
    public long getWhisWardUntil() { return whisWardUntil; }
    public void setWhisWardUntil(long t) { this.whisWardUntil = t; }

    /** El jugador está "derribado" (acostado, transición previa al otro mundo). */
    private boolean downed = false;
    /** gameTime en que el derribado termina y muere de verdad si no lo curan. */
    private long downedUntil = 0L;

    /** gameTime a partir del cual el zenkai racial vuelve a dar TP. */
    private long zenkaiReadyAt;
    public long getZenkaiReadyAt() { return zenkaiReadyAt; }
    public void setZenkaiReadyAt(long v) { zenkaiReadyAt = v; }

    public boolean isImmortal()  { return isImmortal; }
    public boolean isDivine()    { return isDivine; }
    public boolean isLegendary() { return isLegendary; }
    public boolean isFlyEnabled()  { return flyEnabled; }
    public boolean isChargingKi()  { return chargingKi; }
    public double getFlyThrottle() { return flyThrottle; }
    public float getAppliedFlyHeight() { return appliedFlyHeight; }
    public int  getEmergencyLandingTicks() { return emergencyLandingTicks; }
    public boolean isOverdriveCharging() { return overdriveCharging; }
    public boolean hasBrokenOverdriveOnce() { return hasBrokenOverdriveOnce; }
    public boolean isInOtherworld() { return inOtherworld; }
    public long getOtherworldSince() { return otherworldSince; }
    public boolean isDowned()     { return downed; }
    public long getDownedUntil()  { return downedUntil; }
    public long getGodKiRitualUntil() { return godKiRitualUntil; }
    public void setGodKiRitualUntil(long t) { this.godKiRitualUntil = t; }
    /** gameTime desde el que «Reforma» (Majin Primigenio) vuelve a estar lista. */
    private long majinReformReadyAt = 0L;
    public long getMajinReformReadyAt()  { return majinReformReadyAt; }
    public void setMajinReformReadyAt(long t) { this.majinReformReadyAt = t; }

    public long getInCombatUntil()  { return inCombatUntil; }
    public void setInCombatUntil(long t) { this.inCombatUntil = t; }
    public boolean isHardcoreDeath() { return hardcoreDeath; }
    public void setHardcoreDeath(boolean v) { this.hardcoreDeath = v; }
    public boolean hasTail() { return hasTail; }
    public void setHasTail(boolean v) { this.hasTail = v; }
    public double getArcosianPp() { return arcosianPp; }
    public void setArcosianPp(double v) { this.arcosianPp = Math.max(0.0, v); }
    public double getUiHeat() { return uiHeat; }
    public void setUiHeat(double v) { this.uiHeat = Math.max(0.0, Math.min(100.0, v)); }
    public double getUiDominion() { return uiDominion; }
    public void setUiDominion(double v) { this.uiDominion = Math.max(0.0, Math.min(100.0, v)); }
    public double getDivineDominion() { return Math.max(0.0, divineDominion); }
    public void setDivineDominion(double v) { this.divineDominion = Math.max(0.0, Math.min(100.0, v)); }
    public boolean hasDivineDominion() { return divineDominion >= 0.0; }
    public double getUeCharge() { return ueCharge; }
    public void setUeCharge(double v) { this.ueCharge = Math.max(0.0, Math.min(100.0, v)); }
    public boolean hasSsj4Ritual() { return hasSsj4Ritual; }
    public void setHasSsj4Ritual(boolean v) { this.hasSsj4Ritual = v; }
    public boolean hasReachedSuperOozaru() { return reachedSuperOozaru; }
    public void setReachedSuperOozaru(boolean v) { this.reachedSuperOozaru = v; }
    public boolean hasBeastFury() { return beastFury; }
    public void setBeastFury(boolean v) { this.beastFury = v; }

    public boolean hasSeenLongCinematic(String form) { return longCinematicSeen.contains(form); }
    /** @return true si es la primera vez (no estaba) */
    public boolean markLongCinematicSeen(String form) { return longCinematicSeen.add(form); }
    /** Solo para los arneses de capturas: vuelve a dejar la forma como «no vista» para repetir su primera secuencia larga. */
    public void forgetLongCinematicSeen(String form) { longCinematicSeen.remove(form); }
    /** Vuelve a armar la secuencia larga de cada forma (comando de pruebas {@code /zenkai debug rage scene reset}). */
    public void clearLongCinematicSeen() { longCinematicSeen.clear(); }
    public java.util.Set<String> longCinematicSeen() { return java.util.Collections.unmodifiableSet(longCinematicSeen); }
    public boolean isRageMigrated() { return rageMigrated; }
    public void setRageMigrated(boolean v) { this.rageMigrated = v; }

    public java.util.Set<String> fusionDonors() { return java.util.Collections.unmodifiableSet(fusionDonors); }
    public boolean hasFusedWith(String donor) { return fusionDonors.contains(donor); }
    public int fusionCount() { return fusionDonors.size(); }
    public void addFusionDonor(String donor) { fusionDonors.add(donor); }
    /** Tick del Overworld desde el que se puede volver a fundir (Fusión namekiana). */
    private long fusedAt = 0L;
    public long getFusedAt() { return fusedAt; }
    public void setFusedAt(long t) { this.fusedAt = Math.max(0L, t); }
    public String getGlimpseForm() { return glimpseForm; }
    public long getGlimpseUntil() { return glimpseUntil; }
    public void setGlimpse(String form, long until) { this.glimpseForm = form == null ? "" : form; this.glimpseUntil = until; }
    public long getGlimpseNextAt(String form) { return glimpseCooldowns.getOrDefault(form, 0L); }
    public void setGlimpseNextAt(String form, long t) { glimpseCooldowns.put(form, t); }
    public boolean isDiscovered(String form) { return discoveredForms.containsKey(form); }
    public boolean isDiscoveredByRage(String form) { return Boolean.TRUE.equals(discoveredForms.get(form)); }
    /** Anota el descubrimiento; la furia mejora uno previo (nunca lo empeora). */
    public void discover(String form, boolean byRage) { discoveredForms.merge(form, byRage, (a, b) -> a || b); }

    /** null: sin descubrir; true: la descubrió la furia. */
    public Boolean getDiscovery(String form) { return discoveredForms.get(form); }
    public void setDiscovery(String form, Boolean byRage) {
        if (byRage == null) discoveredForms.remove(form); else discoveredForms.put(form, byRage);
    }

    public long getRageAllyEventTick() { return rageAllyEventTick; }
    public void setRageAllyEventTick(long t) { this.rageAllyEventTick = t; }
    public long getRageMinorEventTick() { return rageMinorEventTick; }
    public void setRageMinorEventTick(long t) { this.rageMinorEventTick = t; }
    public boolean hasRageEvent(String id) { return rageEventIds.contains(id); }
    /** Anota un hecho ya recompensado; el anillo descarta el más antiguo al pasar de RAGE_EVENT_IDS_CAP. */
    public void addRageEvent(String id) {
        if (rageEventIds.contains(id)) return;
        rageEventIds.addLast(id);
        while (rageEventIds.size() > RAGE_EVENT_IDS_CAP) rageEventIds.removeFirst();
    }
    public boolean hasGodKiAudience() { return godKiAudience; }
    public boolean isLegendaryRolled() { return legendaryRolled; }
    public void setLegendaryRolled(boolean v) { this.legendaryRolled = v; }
    public boolean isNamekOrangeHinted() { return namekOrangeHinted; }
    public void setNamekOrangeHinted(boolean v) { this.namekOrangeHinted = v; }
    public void setGodKiAudience(boolean v) { this.godKiAudience = v; }
    public boolean hasReceivedKaioWeights() { return receivedKaioWeights; }
    public void setReceivedKaioWeights(boolean v) { this.receivedKaioWeights = v; }

    public void setImmortal(boolean v)  { this.isImmortal  = v; }
    public void setDivine(boolean v)    { this.isDivine    = v; }
    public void setLegendary(boolean v) { this.isLegendary = v; }
    public void setFlyEnabled(boolean v)  { this.flyEnabled  = v; }
    public void setChargingKi(boolean v)  { this.chargingKi  = v; }
    public void setFlyThrottle(double v) { this.flyThrottle = Math.max(0.0, Math.min(1.0, v)); }
    public void setAppliedFlyHeight(float v) { this.appliedFlyHeight = v; }
    public void setEmergencyLandingTicks(int v) { this.emergencyLandingTicks = v; }
    public void setOverdriveCharging(boolean v) { this.overdriveCharging = v; }
    public void setHasBrokenOverdriveOnce(boolean v) { this.hasBrokenOverdriveOnce = v; }
    public void setInOtherworld(boolean v) { this.inOtherworld = v; }
    public void setOtherworldSince(long t) { this.otherworldSince = t; }
    public long getEarthVisitTicksLeft() { return earthVisitTicksLeft; }
    public void setEarthVisitTicksLeft(long t) { this.earthVisitTicksLeft = Math.max(0L, t); }
    public long getEarthVisitCooldownTicks() { return earthVisitCooldownTicks; }
    public void setEarthVisitCooldownTicks(long t) { this.earthVisitCooldownTicks = Math.max(0L, t); }
    public void setDowned(boolean v)     { this.downed = v; }
    public void setDownedUntil(long t)   { this.downedUntil = t; }

    // ── NBT ──────────────────────────────────────────────────────────────────
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("isImmortal",  isImmortal);
        tag.putBoolean("isDivine",    isDivine);
        tag.putBoolean("isLegendary", isLegendary);
        tag.putBoolean("flyEnabled",  flyEnabled);
        tag.putBoolean("chargingKi",  chargingKi);
        tag.putBoolean("inOtherworld", inOtherworld);
        tag.putLong("otherworldSince", otherworldSince);
        tag.putInt("soulBalance", soulBalance);
        tag.putInt("yemmaMeritSouls", yemmaMeritSouls);
        tag.putInt("hfilRegions", hfilRegions);
        tag.putBoolean("yemmaDeathPaid", yemmaDeathPaid);
        tag.putLong("earthVisitTicksLeft", earthVisitTicksLeft);
        tag.putLong("earthVisitCooldownTicks", earthVisitCooldownTicks);
        tag.putBoolean("downed", downed);
        tag.putLong("downedUntil", downedUntil);
        tag.putLong("inCombatUntil", inCombatUntil);
        tag.putLong("majinReformReadyAt", majinReformReadyAt);
        tag.putLong("godKiRitualUntil", godKiRitualUntil);
        tag.putLong("senseFocusUntil", senseFocusUntil);
        tag.putLong("whisWardUntil", whisWardUntil);
        tag.putBoolean("hardcoreDeath", hardcoreDeath);
        tag.putBoolean("hasBrokenOverdriveOnce", hasBrokenOverdriveOnce);
        tag.putBoolean("overdriveCharging", overdriveCharging);
        tag.putBoolean("hasTail", hasTail);
        tag.putBoolean("hasSsj4Ritual", hasSsj4Ritual);
        tag.putBoolean("reachedSuperOozaru", reachedSuperOozaru);
        tag.putBoolean("beastFury", beastFury);
        tag.putLong("rageAllyEventTick", rageAllyEventTick);
        tag.putLong("rageMinorEventTick", rageMinorEventTick);
        tag.putBoolean("rageMigrated", rageMigrated);
        net.minecraft.nbt.ListTag fused = new net.minecraft.nbt.ListTag();
        for (String d : fusionDonors) fused.add(net.minecraft.nbt.StringTag.valueOf(d));
        tag.put("fusionDonors", fused);
        tag.putString("glimpseForm", glimpseForm);
        tag.putLong("glimpseUntil", glimpseUntil);
        CompoundTag cooldowns = new CompoundTag();
        glimpseCooldowns.forEach(cooldowns::putLong);
        tag.put("glimpseCooldowns", cooldowns);
        CompoundTag disc = new CompoundTag();
        discoveredForms.forEach(disc::putBoolean);
        tag.put("discoveredForms", disc);
        net.minecraft.nbt.ListTag seen = new net.minecraft.nbt.ListTag();
        for (String f : longCinematicSeen) seen.add(net.minecraft.nbt.StringTag.valueOf(f));
        tag.put("longCinematicSeen", seen);
        net.minecraft.nbt.ListTag rage = new net.minecraft.nbt.ListTag();
        for (String id : rageEventIds) rage.add(net.minecraft.nbt.StringTag.valueOf(id));
        tag.put("rageEventIds", rage);
        tag.putBoolean("godKiAudience", godKiAudience);
        tag.putBoolean("legendaryRolled", legendaryRolled);
        tag.putBoolean("namekOrangeHinted", namekOrangeHinted);
        tag.putDouble("arcosianPp", arcosianPp);
        net.minecraft.nbt.ListTag copied = new net.minecraft.nbt.ListTag();
        for (String id : copiedTechs) copied.add(net.minecraft.nbt.StringTag.valueOf(id));
        tag.put("copiedTechs", copied);
        tag.putDouble("satiety", satiety);
        tag.putLong("fusedAt", fusedAt);
        tag.putInt("earnedMind", earnedMind);
        tag.putLong("htcUsed", htcUsed);
        tag.putLong("htcRefreshAt", htcRefreshAt);
        net.minecraft.nbt.ListTag absorbed = new net.minecraft.nbt.ListTag();
        for (String id : absorbedTypes) absorbed.add(net.minecraft.nbt.StringTag.valueOf(id));
        tag.put("absorbedTypes", absorbed);
        CompoundTag points = new CompoundTag();
        absorbedPoints.forEach((a, v) -> points.putInt(a.name(), v));
        tag.put("absorbedPoints", points);
        tag.putLong("zenkaiReadyAt", zenkaiReadyAt);
        tag.putDouble("uiHeat", uiHeat);
        tag.putDouble("ueCharge", ueCharge);
        tag.putDouble("uiDominion", uiDominion);
        tag.putDouble("divineDominion", divineDominion);
        tag.putBoolean("receivedKaioWeights", receivedKaioWeights);
        return tag;
    }

    public void load(CompoundTag tag) {
        this.whisWardUntil = tag.getLong("whisWardUntil");
        // hasTail: default true. Una partida guardada ANTES de que este campo existiera no
        // tiene la clave -> debe leer true igual (cada saiyan la tenía), no false por omisión
        // como haría getBoolean() con una key ausente.
        this.hasTail = !tag.contains("hasTail") || tag.getBoolean("hasTail");
        this.hasSsj4Ritual = tag.getBoolean("hasSsj4Ritual");
        this.reachedSuperOozaru = tag.getBoolean("reachedSuperOozaru");
        this.beastFury = tag.getBoolean("beastFury");
        this.rageAllyEventTick = tag.contains("rageAllyEventTick") ? tag.getLong("rageAllyEventTick") : -1L;
        this.rageMinorEventTick = tag.contains("rageMinorEventTick") ? tag.getLong("rageMinorEventTick") : -1L;
        // Sin la clave = partida anterior a Rage Forms: pendiente de migrar (ver RageMigration).
        this.rageMigrated = tag.getBoolean("rageMigrated");
        fusedAt = tag.getLong("fusedAt");
        fusionDonors.clear();
        for (net.minecraft.nbt.Tag d : tag.getList("fusionDonors", net.minecraft.nbt.Tag.TAG_STRING)) fusionDonors.add(d.getAsString());
        this.glimpseForm = tag.getString("glimpseForm");
        this.glimpseUntil = tag.getLong("glimpseUntil");
        glimpseCooldowns.clear();
        CompoundTag cooldowns = tag.getCompound("glimpseCooldowns");
        for (String k : cooldowns.getAllKeys()) glimpseCooldowns.put(k, cooldowns.getLong(k));
        discoveredForms.clear();
        CompoundTag disc = tag.getCompound("discoveredForms");
        for (String k : disc.getAllKeys()) discoveredForms.put(k, disc.getBoolean(k));
        longCinematicSeen.clear();
        net.minecraft.nbt.ListTag seen = tag.getList("longCinematicSeen", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < seen.size(); i++) longCinematicSeen.add(seen.getString(i));
        rageEventIds.clear();
        net.minecraft.nbt.ListTag rage = tag.getList("rageEventIds", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < rage.size(); i++) rageEventIds.add(rage.getString(i));
        this.godKiAudience = tag.getBoolean("godKiAudience");
        // Sin la clave = partida anterior a la 0.7.0: PlayerStatsAttachment.load decide (un personaje ya creado no tira).
        this.legendaryRolled = tag.getBoolean("legendaryRolled");
        this.namekOrangeHinted = tag.getBoolean("namekOrangeHinted");
        this.arcosianPp = tag.getDouble("arcosianPp");
        copiedTechs.clear();
        for (net.minecraft.nbt.Tag id : tag.getList("copiedTechs", net.minecraft.nbt.Tag.TAG_STRING)) copiedTechs.add(id.getAsString());
        this.satiety = tag.getDouble("satiety");
        this.earnedMind = Math.max(0, tag.getInt("earnedMind"));
        this.htcUsed = tag.getLong("htcUsed");
        this.htcRefreshAt = tag.getLong("htcRefreshAt");
        this.absorbedTypes.clear();
        for (net.minecraft.nbt.Tag id : tag.getList("absorbedTypes", net.minecraft.nbt.Tag.TAG_STRING)) {
            this.absorbedTypes.add(id.getAsString());
        }
        this.absorbedPoints.clear();
        CompoundTag points = tag.getCompound("absorbedPoints");
        for (com.hmc.zenkai.feature.ZenkaiAttributes a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) {
            if (points.getInt(a.name()) > 0) this.absorbedPoints.put(a, points.getInt(a.name()));
        }
        this.zenkaiReadyAt = tag.getLong("zenkaiReadyAt");
        this.uiHeat = tag.getDouble("uiHeat");
        this.ueCharge = tag.getDouble("ueCharge");
        this.uiDominion = tag.getDouble("uiDominion");
        this.divineDominion = tag.contains("divineDominion") ? tag.getDouble("divineDominion") : -1.0;
        this.receivedKaioWeights = tag.getBoolean("receivedKaioWeights");
        this.isImmortal  = tag.getBoolean("isImmortal");
        this.isDivine    = tag.getBoolean("isDivine");
        this.isLegendary = tag.getBoolean("isLegendary");
        this.flyEnabled  = tag.getBoolean("flyEnabled");
        this.chargingKi  = tag.getBoolean("chargingKi");
        this.inOtherworld = tag.getBoolean("inOtherworld");
        this.otherworldSince = tag.getLong("otherworldSince");
        this.soulBalance = tag.getInt("soulBalance");
        this.yemmaMeritSouls = tag.getInt("yemmaMeritSouls");
        this.hfilRegions = tag.getInt("hfilRegions");
        this.yemmaDeathPaid = tag.getBoolean("yemmaDeathPaid");
        this.earthVisitTicksLeft = tag.getLong("earthVisitTicksLeft");
        this.earthVisitCooldownTicks = tag.getLong("earthVisitCooldownTicks");
        this.downed = tag.getBoolean("downed");
        this.downedUntil = tag.getLong("downedUntil");
        this.inCombatUntil = tag.getLong("inCombatUntil");
        this.majinReformReadyAt = tag.getLong("majinReformReadyAt");
        this.godKiRitualUntil = tag.getLong("godKiRitualUntil");
        this.senseFocusUntil = tag.getLong("senseFocusUntil");
        this.hardcoreDeath = tag.getBoolean("hardcoreDeath");
        this.hasBrokenOverdriveOnce = tag.getBoolean("hasBrokenOverdriveOnce");
        this.overdriveCharging = tag.getBoolean("overdriveCharging");
    }
}