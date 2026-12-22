package com.hmc.zenkai.feature.technique;

/**
 * Registro de sets de animación de técnica de ki. UN SET ES UN CONCEPTO ÚNICO: los tres clips
 * de PAL y el punto del que sale la técnica son la misma decisión, no dos.
 * POR QUÉ VIVE EN COMÚN Y NO EN EL CLIENTE
 * ----------------------------------------
 * Las rutas de los clips son de PAL y por tanto solo cliente, pero el ORIGEN lo necesita el
 * servidor: KiFirePacket.execute calcula ahí el spawn del proyectil. Por eso el registro baja
 * aquí y TechniqueAnimSets (cliente) se queda solo con la construcción de ResourceLocations.
 * POR QUÉ NO ES DATAPACK
 * ----------------------
 * Un set existe si y solo si existen sus clips en assets/zenkai/player_animations/, que los
 * modelas tú en Blockbench. Un datapack podría declarar el set 5 sin animación que lo respalde
 * y el fallo aparecería en juego, no al cargar. Además PAL no permite consultar el registro
 * (por eso el conteo se lleva a mano), así que validar tampoco sería posible.
 * AÑADIR UN SET = añadir una constante aquí. Es el único sitio que tocar; el conteo, el clamp
 * y las tres rutas de cliente salen de esto.
 * El ORDEN IMPORTA: el número de set (1..N) es ordinal()+1 y viaja en ActionState.visual y en
 * el NBT de las técnicas guardadas. Los sets nuevos van AL FINAL.
 */
public enum TechniqueAnimSet {
    /** Brazo derecho al frente. */
    SET_1(TechniquePosition.RIGHT_HAND, true, ChargeClearance.FORWARD),
    /** Brazo izquierdo al frente: el reflejo del 1, no una pose distinta. */
    SET_2(TechniquePosition.LEFT_HAND, true, ChargeClearance.FORWARD),
    /** Final Flash: brazos abiertos a los lados que se juntan al disparar. */
    SET_3(TechniquePosition.BOTH_HANDS),
    /** Rayo mortal: un brazo al frente, quieto. */
    SET_4(TechniquePosition.RIGHT_HAND, true, ChargeClearance.FORWARD),
    /** Kamehameha: manos a la cadera derecha, empuje frontal. */
    SET_5(TechniquePosition.BOTH_HANDS, false),
    /** Death Ball: brazo derecho recto arriba, esfera sobre la palma. */
    SET_6(TechniquePosition.RIGHT_HAND, true, ChargeClearance.UP),
    /** Doble palma frontal: las dos manos abiertas al frente. */
    SET_7(TechniquePosition.BOTH_HANDS, true, ChargeClearance.FORWARD),
    /** Galick Gun: manos juntas al costado, a la altura de la cintura. */
    SET_8(TechniquePosition.BOTH_HANDS, false),
    /** Makankosappo. La carga tiene DOS tiempos —postura tensa y luego los dedos subiendo a
     *  la frente— y por eso su clip dura 20 ticks en vez de los 14-18 del resto. Único set que
     *  ancla en la cabeza: la esfera vive en la frente desde el primer frame hasta el disparo,
     *  sin cambiar de sitio a mitad de la secuencia. */
    SET_9(TechniquePosition.FOREHEAD);

    /**
     * Hacia dónde se aparta una bola de carga de tamaño REAL (BIG_BLAST, SPIRIT_BOMB) cuando
     * tocaría el cuerpo de quien la carga (ver KiVfxChargeRenderer.pushOutOfBody). Lo dicta la
     * pose, no la técnica: con los brazos al frente la bola se aparta hacia delante, con el brazo
     * arriba sube. NONE por defecto, porque en las poses que se mueven entre carga y disparo
     * (Kamehameha desde la cadera, Galick Gun desde el costado) o que abren los brazos a los
     * lados, cualquier empuje hace que la bola "se vaya" sola y deje de cuadrar con las manos —
     * se probó en juego con un Big Blast con la animación del Kamehameha (2026-10-02).
     */
    public enum ChargeClearance { NONE, FORWARD, UP }

    /** Apartado de los tipos que IMPONEN animación (ver {@link #BARRIER_POSITION}): de ellos
     *  solo la Genki Dama tiene tamaño real, y se sostiene con los brazos en alto. */
    public static final ChargeClearance OVERRIDE_CLEARANCE = ChargeClearance.UP;

    /**
     * Origen de CUALQUIER tipo que imponga su animación (ver TechniqueAnimOverride): no tienen
     * set, así que tampoco heredan su posición. Conserva el nombre BARRIER_POSITION porque la
     * barrera fue el primer caso, pero hoy lo comparten los tres — y a los tres les vale
     * BOTH_HANDS: la barrera nace entre las manos, la explosión ni siquiera lo usa
     * (KiChargeRenderer la ancla al centro del cuerpo) y la Genki Dama se sostiene con las dos
     * manos en alto, que es justo el punto medio entre los dos huesos de mano
     * (PlayerHandTracker.Anchors.resolve) — por eso la esfera sube con los brazos sola, sin
     * ninguna posición nueva.
     * A propósito NO es una excepción escondida en el enum: es una constante con nombre para
     * que se vea que es una regla aparte.
     */
    public static final TechniquePosition BARRIER_POSITION = TechniquePosition.BOTH_HANDS;

    private final TechniquePosition position;
    private final boolean firesFromChargePose;
    private final ChargeClearance chargeClearance;

    TechniqueAnimSet(TechniquePosition position) {
        this(position, true);
    }

    TechniqueAnimSet(TechniquePosition position, boolean firesFromChargePose) {
        this(position, firesFromChargePose, ChargeClearance.NONE);
    }

    TechniqueAnimSet(TechniquePosition position, boolean firesFromChargePose,
                     ChargeClearance chargeClearance) {
        this.position = position;
        this.firesFromChargePose = firesFromChargePose;
        this.chargeClearance = chargeClearance;
    }

    /** Ver {@link ChargeClearance}. */
    public ChargeClearance chargeClearance() { return chargeClearance; }

    /**
     * ¿La técnica sale de donde estaba la bola de CARGA? true en casi cualquier set: la pose de
     * carga ya es la de disparo (brazo al frente, palma arriba, dedos en la frente). false
     * cuando el clip de release MUEVE las manos a otro sitio — el Kamehameha (cadera → empuje
     * frontal, ki_attack_5_release) y el Galick Gun (costados → al frente, ki_attack_8_release),
     * leído de los keyframes reales, no supuesto. Ahí el centro de la bola de carga quedaría en
     * la cadera mientras las manos empujan hacia delante, así que el servidor usa el offset fijo
     * de {@link #position()}, pensado para el punto del empuje. Ver KiFirePacket.spawnCenter.
     */
    public boolean firesFromChargePose() { return firesFromChargePose; }

    /** De dónde sale la técnica con este set. Ya no lo elige el jugador: lo dicta la animación. */
    public TechniquePosition position() { return position; }

    /** Número de set tal como viaja por la red y se guarda (1..N). */
    public int number() { return ordinal() + 1; }

    /** Nombre visible del set. Un set no es un número: son tres clips y un origen, y en el
     *  editor "Animation: 4" no le dice nada a nadie. La clave se deriva del número para que
     *  añadir un set siga siendo añadir UNA constante aquí y UNA línea en el lang. */
    public String langKey() { return "technique.zenkai.anim_set." + number(); }

    public static int count() { return values().length; }

    /** Cualquier número guardado cae dentro de lo que existe hoy. Un set inexistente anima
     *  como el 1: que una técnica no se anime es peor que animarse distinto. */
    public static int clamp(int set) {
        return (set < 1 || set > values().length) ? 1 : set;
    }

    public static TechniqueAnimSet byNumber(int set) {
        return values()[clamp(base(set)) - 1];
    }

    public static TechniquePosition positionOf(int set) {
        TechniquePosition p = byNumber(set).position();
        return isMirrored(set) ? TechniquePosition.LEFT_HAND : p;
    }

    /** Un set de la mano derecha hecho con la izquierda viaja como {@code MIRROR + set}. Solo en ActionState.visual y en el
     *  paquete de carga: nunca se guarda en la técnica ni se ofrece en el editor. Sus clips son {@code ki_attack_N_lefty_*}. */
    private static final int MIRROR = 100;

    public static boolean isMirrored(int set) { return set > MIRROR; }

    public static int base(int set) { return isMirrored(set) ? set - MIRROR : set; }

    /** El mismo gesto con la mano contraria (solo sets de una mano). El 1 y el 2 ya son reflejo uno del otro. */
    public static int mirror(int set) {
        return switch (byNumber(set)) {
            case SET_1 -> SET_2.number();
            case SET_2 -> SET_1.number();
            default -> byNumber(set).position == TechniquePosition.RIGHT_HAND ? MIRROR + set : set;
        };
    }
}