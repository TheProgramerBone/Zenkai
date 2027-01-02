package com.hmc.zenkai.client.gui;

/**
 * ÚNICA fuente de colores de la GUI del mod.
 * ═══ REGLA DE SOMBRA (vale para el conjunto de pantallas) ═══
 *   Sobre el beige del panel  → SIN sombra. Los colores de esta sección son oscuros y
 *                               saturados; una sombra negra bajo un marrón sobre beige claro
 *                               solo emborrona el glifo.
 *   Sobre fondo oscuro        → CON sombra. Popups, tooltips, títulos fuera del panel, HUD.
 * Los nombres lo dicen: lo que acaba en _ON_PANEL va sin sombra, el resto con ella. Si
 * hay que elegir a ojo entre dos colores, es que uno de los dos está en el grupo equivocado.
 * Los tonos del panel salen de common_screen.png, no están inventados: BEIGE/BEIGE_DEEP son el
 * relleno y su sombreado, y BORDER_* son los tres anillos del marco. Desde 2026-12-02 la textura
 * sale de tools/gen_common_screen.py y BORDER_* son EXACTAMENTE sus RED/ORA/YEL/YEL_HI (antes se
 * habían muestreado del PNG viejo de 2292 colores y diferían en unos pocos puntos por canal).
 * Si se cambia un tono, cambiarlo en los dos sitios y regenerar.
 * La escala tierra sustituye a los pasteles que había antes (0xFFFFD966, 0xFF7CFC7C…). Aquellos
 * estaban pensados para leerse sobre negro, y sobre el beige un amarillo claro con un TP de diez
 * cifras al lado era prácticamente invisible.
 * ═══ CÓMO ELEGIR ═══
 * No se elige "un color bonito", se elige el ROL de lo que se dibuja y el fondo sobre el que va:
 *   ¿qué es?                    sobre panel            sobre oscuro
 *   ─────────────────────────────────────────────────────────────────
 *   etiqueta de campo           LABEL_ON_PANEL         TEXT_DIM
 *   descripción, detalle        BODY_ON_PANEL          TEXT_DIM
 *   texto secundario            MUTED_ON_PANEL         TEXT_OFF
 *   TP                          TP_ON_PANEL            TP_ON_DARK
 *   MIND                        MIND_ON_PANEL          MIND_ON_DARK
 *   nombre de algo que posees   OWNED_ON_PANEL         OK
 *   al máximo                   MAXED_ON_PANEL         MAXED
 *   no puedes pagarlo           DENIED_ON_PANEL        DENIED
 *   valor en negativo, error    DENIED_ON_PANEL        ERROR
 *   forma / estado especial     SPECIAL_ON_PANEL       MAXED
 * Si un rol nuevo no encaja en la tabla, se añade AQUÍ una constante con su nombre — no un
 * literal en la pantalla. Un hexadecimal suelto en un Screen es siempre un fallo pendiente.
 * Y el dibujo pasa por PanelText, no por GuiGraphics directamente: drawCenteredString dibuja
 * sombra SIEMPRE, y una sombra negra bajo un color tierra sobre beige es un borrón.
 */
public final class ZenkaiPalette {
    private ZenkaiPalette() {}

    // ── Panel (extraídos de common_screen.png) ───────────────────────────────
    public static final int BEIGE       = 0xFFE1C8A9;
    public static final int BEIGE_DARK  = 0xFFD7BC9B;
    public static final int BEIGE_DEEP  = 0xFFC4A885;
    public static final int BORDER_IN   = 0xFFB3400F;   // anillo interior (RED de gen_common_screen.py)
    public static final int BORDER_MID  = 0xFFEE680E;   // anillo medio (ORA)
    public static final int BORDER_OUT  = 0xFFFACC17;   // anillo exterior (YEL)
    public static final int BORDER_HI   = 0xFFFDE46A;   // brillo (YEL_HI)

    // ── Texto sobre el beige — ESCALA TIERRA, SIEMPRE SIN SOMBRA ─────────────
    /** Etiquetas de campo: "Race:", "Alignment", "Attributes". */
    public static final int LABEL_ON_PANEL = 0xFF4A3726;
    /** Cuerpo de descripción, más suave que la etiqueta. */
    public static final int BODY_ON_PANEL  = 0xFF5A4636;
    /** Cabecera de columna y texto secundario. Al borde de la legibilidad a propósito. */
    public static final int MUTED_ON_PANEL = 0xFF8A755E;

    /** Valor numérico destacado (TP, costes asumibles). Dorado QUEMADO, no amarillo claro. */
    public static final int VALUE_ON_PANEL = 0xFF8A5A08;
    /** Positivo: disponible, poseído, ventaja. Verde bosque. */
    public static final int OK_ON_PANEL    = 0xFF2E6B26;
    /** Negativo: no se puede pagar, déficit, aviso. Granate. */
    public static final int DENIED_ON_PANEL = 0xFF9A2B1E;
    /** Estado especial / transformación. Ciruela. */
    public static final int SPECIAL_ON_PANEL = 0xFF6B3A78;
    /** Enlace conceptual (nivel máximo, valor derivado). Azul pizarra. */
    public static final int ACCENT_ON_PANEL = 0xFF1F5C7A;

    // ── Texto sobre fondo oscuro / con sombra ────────────────────────────────
    public static final int TEXT       = 0xFFFFFFFF;
    public static final int TEXT_DIM   = 0xFFAAAAAA;
    public static final int TEXT_HOVER = 0xFFFFF149;
    public static final int TEXT_OFF   = 0xFFA0A0A0;

    // ── Semánticos sobre oscuro (popups, tooltips, HUD) ──────────────────────
    /** Dorado del mod: títulos, cabeceras de sección en popup. */
    public static final int GOLD      = 0xFFFFC94A;
    public static final int VALUE     = 0xFFFFD966;
    public static final int OK        = 0xFF7CFC7C;
    public static final int DENIED    = 0xFFCC6666;
    /** Rojo intenso: valor en negativo que señala un problema real (mindFree). */
    public static final int ERROR     = 0xFFFF5555;
    public static final int MAXED     = 0xFF7FD4FF;
    /** Verde dragón. UN solo verde para Shenlong. */
    public static final int SHENLONG  = 0xFF23B14C;

    // ── Barras de recurso ────────────────────────────────────────────────────
    /** Marco: el marrón del panel, NO negro. Sobre beige el negro recorta como un agujero. */
    public static final int BAR_FRAME   = BORDER_IN;
    /** Fondo del canal: beige hundido, no negro translúcido. */
    public static final int BAR_BG      = 0xFFB39676;
    /** Fondo cuando la barra va sobre un popup oscuro. */
    public static final int BAR_BG_DARK = 0x80241A12;

    // Rellenos: apagados un punto respecto a los originales para no gritar sobre el beige.
    public static final int BAR_BODY    = 0xFFC43C2E;
    public static final int BAR_STAMINA = 0xFF5EA83A;
    public static final int BAR_KI      = 0xFF2E8FBE;
    public static final int BAR_CONTROL = 0xFFD9922B;
    public static final int BAR_MASTERY = 0xFF3E86A8;

    // ── Roles fijos: SIEMPRE este color, en cada una de las pantallas ──────────────
    //
    // No son alias por comodidad: son la respuesta a que TP y MND salían los dos amarillos en
    // pantallas distintas y no se distinguían de un vistazo. Cualquier pantalla que muestre uno
    // de estos valores usa la constante, no elige color.

    /** Puntos de entrenamiento. Dorado quemado, en cualquier pantalla y contexto de panel. */
    public static final int TP_ON_PANEL   = VALUE_ON_PANEL;
    /** Puntos de entrenamiento sobre fondo oscuro. */
    public static final int TP_ON_DARK    = VALUE;
    /** MIND / mente. Azul pizarra: nunca comparte color con el TP. */
    public static final int MIND_ON_PANEL = ACCENT_ON_PANEL;
    /** MIND sobre fondo oscuro. */
    public static final int MIND_ON_DARK  = MAXED;

    /** Nombre de una cosa que el jugador posee (habilidad, técnica, forma). */
    public static final int OWNED_ON_PANEL = OK_ON_PANEL;
    /** Estado "al máximo". NO es un verde distinto: lo dice el texto, no el tono. */
    public static final int MAXED_ON_PANEL = ACCENT_ON_PANEL;

    // ── Secciones de popup ───────────────────────────────────────────────────
    //
    // Cada bloque de un popup tiene su color. Con el conjunto de cabeceras en gris había que LEER
    // "Combat", "Mobility", "Investment" para saber en qué sección se estaba; con color, el
    // ojo salta directo al bloque que busca. Los tonos son claros porque el popup es oscuro.
    //
    // La asignación no es decorativa: rojo = lo que hace daño, azul = lo que te mueve, celeste
    // = lo que has gastado, ciruela = transformación, verde = lo innato de tu raza. Repetir un
    // color en dos secciones distintas anularía justo la ventaja que se busca.

    /** Color de cada dato derivado en Mis Estadísticas: el mismo en su fila y en el título de su tooltip. */
    public static final int STAT_MELEE   = 0xFFFFA45C;
    public static final int STAT_DEFENSE = 0xFF7FB2FF;
    public static final int STAT_KI      = 0xFF6FE3F0;
    /** Sección Entrenamiento: arena, para no confundirse con los celestes. */
    public static final int SECTION_TRAINING = 0xFFD2B48C;

    /** Combate: melee, defensa, poder de ki. */
    public static final int SECTION_COMBAT     = 0xFFE87066;
    /** Movilidad: correr, volar. */
    public static final int SECTION_MOBILITY   = 0xFF6BA8E8;
    /** Inversión: TP gastado, puntos. */
    public static final int SECTION_INVESTMENT = 0xFF7FD4FF;
    /** Pesas de entrenamiento. */
    public static final int SECTION_LOAD       = 0xFFE0A94A;
    /** Forma y maestría. */
    public static final int SECTION_FORM       = 0xFFC58BD8;
    /** Kaioken. Rojo más intenso que el de combate: es un estado, no una estadística. */
    public static final int SECTION_KAIOKEN    = 0xFFFF6B5B;
    /** Raza y su pasiva. */
    public static final int SECTION_RACE       = 0xFF7CE0A0;
    /** Alineamiento. */
    public static final int SECTION_ALIGNMENT  = 0xFFD8D0C0;
    /** Forzar el 100% (powerPercent > 100). Mismo naranja que KiChargeGaugeOverlay.C_FILL_
     *  OVERDRIVE a propósito: el mismo dato debe leerse igual en el HUD y en el popup. */
    public static final int SECTION_OVERDRIVE  = 0xFFFF6633;
    /** Estados especiales del jugador (Divino/Legendario/Majin) — blanco-lavanda pálido,
     *  ninguna otra sección usa un tono tan poco saturado. */
    public static final int SECTION_STATUS     = 0xFFE8E8FF;

    // ── Crónica de Rage Forms (sobre la placa oscura del skill tree, con sombra) ──
    /** Un despertar: la forma se desbloqueó. Dorado del mod. */
    public static final int CHRONICLE_AWAKENING = GOLD;
    /** Maestría que subió sin despertar. Celeste de «lo ganado». */
    public static final int CHRONICLE_PROGRESS  = SECTION_INVESTMENT;
    /** Hecho anotado sin recompensa (incluido el ignorado por enfriamiento). */
    public static final int CHRONICLE_RECORDED  = TEXT_DIM;
    /** Nombre de la forma de una primera transformación. */
    public static final int CHRONICLE_FORM      = SECTION_FORM;

    // ── Alineamiento ─────────────────────────────────────────────────────────
    // Tres colores planos, no un degradado. El número ya tiene el degradado de AlignmentPalette;
    // el NOMBRE necesita ser uno de tres estados reconocibles, y un verde-azulado a medio camino
    // entre bueno y neutro no dice nada que el número no diga mejor.

    public static final int ALIGN_GOOD    = 0xFF6BA8E8;   // azul
    public static final int ALIGN_NEUTRAL = 0xFFBBBBBB;   // gris
    public static final int ALIGN_EVIL    = 0xFFE05A5A;   // rojo

    /** Color del NOMBRE del alineamiento. Umbrales iguales a los de la clave de traducción. */
    public static int alignmentColor(int alignment) {
        return switch (com.hmc.zenkai.feature.alignment.AlignmentTier.of(alignment)) {
            case GOOD -> ALIGN_GOOD;
            case EVIL -> ALIGN_EVIL;
            case NEUTRAL -> ALIGN_NEUTRAL;
        };
    }

    // ── Utilidades ───────────────────────────────────────────────────────────
    public static final int SEPARATOR   = 0x44AC421B;
    public static final int HOVER_VEIL  = 0x30FFFFFF;
    public static final int SELECT_VEIL = 0x40FFD966;
    /** Relleno del popup lateral. Alfa parcial A PROPÓSITO: este popup flota junto al panel
     *  PRINCIPAL de Stats, que ya es opaco (common_screen.png) — un pelín de traslucidez ahí es
     *  un acabado, no un problema de legibilidad, porque el fondo real es el panel, no el mundo.
     *  NO USAR para una pantalla que no tiene ningún ancla opaca detrás: ver DIALOG_BG. */
    public static final int POPUP_BG    = 0xF01E1410;
    /**
     * Fondo OPACO para un diálogo independiente sobre el mundo (MasterScreen y similares) que,
     * a diferencia de los popups de Stats, no tiene ningún panel opaco al lado. Mismo tono que
     * POPUP_BG pero con alfa a tope: con alfa parcial el mundo de detrás —a veces tan vivo como
     * un atardecer— se colaba bajo cada línea de texto y la volvía ilegible; no es la posición
     * de las filas lo que fallaba, es que el fondo nunca llegó a tapar lo que hay detrás.
     */
    public static final int DIALOG_BG    = 0xFF1E1410;
    /** Panel del retrato dentro de un diálogo independiente. Mismo tono que BAR_BG_DARK
     *  (pensado para ir SOBRE un fondo ya opaco) pero opaco por la misma razón que DIALOG_BG. */
    public static final int DIALOG_PANEL = 0xFF241A12;

    // ── Paleta fría del diálogo de maestro (master_screen.png) ──────────────
    // MasterScreen es un diálogo con un NPC, no un menú del jugador: usa el mismo lenguaje
    // estructural que common_screen.png (marco de tres anillos + sombreado por bandas + marca
    // de agua sutil, ver tools/gen_master_screen.py) pero con una paleta VIOLETA/CIRUELA en vez
    // del naranja/dorado de BORDER_*/DIALOG_* — así un diálogo con un maestro se lee distinto de
    // un panel propio del jugador de un vistazo, sin depender del retrato para notarlo.
    // Un primer intento usó azul/cian (0xFF5FAFC4 de anillo exterior, 0xFF10161C de fondo) y
    // resultó ser casi el mismo tono que ZenkaiTechPalette.CYAN (0xFF56B0C8) y SCREEN_BG
    // (0xFF12161E): el diálogo de un maestro se leía como un panel de máquina (upgrade bench,
    // energy generator), no como un personaje sabio — la familia de colores estaba ya ocupada
    // por la temática tecnológica del mod. El violeta/ciruela de aquí abajo REUTILIZA el tono
    // que ZenkaiPalette ya asocia a "forma y maestría" (SPECIAL_ON_PANEL/SECTION_FORM, ver el
    // popup de StatsScreen) en vez de competir con ese significado — y no colisiona con nada
    // más de la paleta (tech = azul/cian, alineamiento = rojo/gris/azul, menús = naranja/dorado).
    // Los roles semánticos de texto (TP_ON_DARK, OK, DENIED...) NO cambian aquí: siguen siendo
    // los mismos en cualquier pantalla, solo cambia el marco/fondo.
    // Libreta de presas del Majin: rosa chicle sobre ciruela rojiza, aparte del violeta de los maestros.
    public static final int MAJIN_BORDER_IN  = 0xFF6E2449;
    public static final int MAJIN_BORDER_MID = 0xFFB04A7A;
    public static final int MAJIN_BORDER_OUT = 0xFFFF8FC8;
    public static final int MAJIN_PANEL      = 0xFF34152A;
    public static final int MAJIN_SLOT       = 0xFF22101C;

    public static final int MASTER_BORDER_IN  = 0xFF3A1B4A;   // anillo interior: ciruela oscuro
    public static final int MASTER_BORDER_MID = 0xFF6B3A78;   // == SPECIAL_ON_PANEL, mismo "ciruela"
    public static final int MASTER_BORDER_OUT = 0xFFAF7FC4;   // anillo exterior: violeta claro
    public static final int MASTER_BORDER_HI  = 0xFFE8D0F0;   // brillo (luz arriba-izquierda del marco): lila pálido
    public static final int MASTER_DIALOG_BG    = 0xFF160F1A;
    public static final int MASTER_DIALOG_PANEL = 0xFF1F1723;

    // ── Paleta cósmica del menú de Transmisión Instantánea (instant_transmission_menu.png) ──
    // Mismo motivo que la paleta de MasterScreen arriba (un diálogo con identidad propia se lee
    // distinto de un vistazo) pero para un menú "de mapa/portal" en vez de un NPC: ÍNDIGO/
    // VIOLETA oscuro con un acento CIAN-HELADO, deliberadamente NO el cian plano de
    // ZenkaiTechPalette (máquina/scouter) ni el ciruela cálido de MASTER_* (personaje) — ver
    // tools/gen_instant_transmission_menu.py para la comparación completa. El acento
    // (TRANSMISSION_ACCENT) reutiliza el mismo tono "destello" que la propia Transmisión
    // Instantánea ya usa en otras partes del mod (0x7FE0FF) en vez de inventar un cian nuevo.
    public static final int TRANSMISSION_BORDER_IN  = 0xFF120C38;   // anillo interior: índigo casi negro
    public static final int TRANSMISSION_BORDER_MID = 0xFF3D2E86;   // anillo medio: violeta-azul
    public static final int TRANSMISSION_ACCENT     = 0xFF7FE0FF;   // anillo exterior + título: el "destello" propio de la skill
    public static final int TRANSMISSION_BORDER_HI  = 0xFFEAF7FF;   // brillo de esquina: casi blanco, tinte helado
    public static final int TRANSMISSION_DIALOG_BG    = 0xFF0A0E1E;
    public static final int TRANSMISSION_DIALOG_PANEL = 0xFF141230;

    // ── Paleta divina del deseo (shenron_screen.png) ─────────────────────────
    // Familia propia para las pantallas de Shenlong/Porunga: VERDE DRAGÓN sobre negro-noche, con una
    // serpiente de dragón de marca de agua. Un deseo no es un menú del jugador (beige) ni un NPC
    // (ciruela) ni una máquina (cian): es lo divino. El verde reutiliza SHENLONG, el color que ya
    // tiñe el título de estas pantallas. La textura sale de tools/import_shenron_screen.py (paso
    // polish): desde 2026-12-02 SHENRON_BORDER_MID/OUT son EXACTAMENTE sus bandas M y L; si cambian
    // aquí, cambiarlas allí y regenerar. IN y HI no están en el marco (contorno y brillo de botones).
    public static final int SHENRON_BORDER_IN  = 0xFF0B2E1A;
    public static final int SHENRON_BORDER_MID = 0xFF299548;   // banda M del marco
    public static final int SHENRON_BORDER_OUT = 0xFF85D694;   // banda L del marco
    public static final int SHENRON_BORDER_HI  = 0xFFE6FFEE;
    public static final int SHENRON_BG    = 0xFF0A1410;
    public static final int SHENRON_PANEL = 0xFF0F211A;
    /** Texto principal sobre el fondo oscuro de las pantallas de deseo (con sombra, ver ShenronPanelScreen). */
    public static final int SHENRON_TEXT  = 0xFFE6F2E8;
    public static final int SHENRON_MUTED = 0xFF8FB39A;
    /** El límite o el coste de un deseo: el rojo claro que se lee sobre verde casi negro. */
    public static final int SHENRON_WARN  = 0xFFFF8A7A;
    public static final int SHENRON_DIVIDER   = 0x558FE0A8;
    public static final int SHENRON_ROW       = 0x3023B14C;
    public static final int SHENRON_ROW_HOVER = 0x5523B14C;

    // ── Fondos de zona ───────────────────────────────────────────────────────
    // Los últimos literales sueltos del barrido. No son colores de texto, pero se repetían con
    // valores casi iguales en sitios distintos (0x18AC421B, 0x22AC421B) y son exactamente el
    // tipo de cosa que vuelve a divergir si no tiene nombre.

    /** Banda alterna de una fila de lista sobre el panel. */
    public static final int ROW_BAND    = 0x18AC421B;
    /** Fondo hundido de un grupo dentro del panel (la fila de nueve posiciones). */
    public static final int INSET_BG    = 0x22AC421B;
    /** Fila resaltada bajo el cursor, sobre el panel. */
    public static final int ROW_HOVER   = 0x50FFD966;
    /** Velo de un bloque agarrable en reposo, sobre fondo oscuro. */
    public static final int GRAB_IDLE   = 0x30FFFFFF;
    /** El mismo bloque, agarrado o bajo el cursor. */
    public static final int GRAB_ACTIVE = 0x60FFD966;
    /** Separador dentro de un popup oscuro. SEPARATOR es su equivalente sobre el panel. */
    public static final int SEPARATOR_DARK = 0x33FFFFFF;

    /** Un color por región del HFIL, sacado de su paisaje y aclarado para leerse sobre panel oscuro (pantalla de Yemma). */
    public static final int HFIL_BLOOD_SHORE   = 0xFFE87066;
    public static final int HFIL_NEEDLE_WASTES = 0xFFC9D6FF;
    public static final int HFIL_CINDER_DUNES  = 0xFFD9A566;
    public static final int HFIL_FROZEN_LAKE   = 0xFF8FD6F0;
    public static final int HFIL_JANEMBA_RIFT  = 0xFFDB86E0;
    /** Guía tenue sobre el mundo (anclas del HUD, referencias de colocación). */
    public static final int GUIDE       = 0x40FFFFFF;
    /** Cortina de una pantalla que trabaja sobre el mundo sin taparlo. */
    public static final int WORLD_VEIL  = 0x50000000;
    /** Banda opaca para texto que va sobre el mundo (cabecera y pie de colocación). */
    public static final int WORLD_BAND  = 0x90000000;

    /** Mismo color con alfa distinto. Evita recalcular literales a mano. */
    public static int withAlpha(int argb, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (argb & 0x00FFFFFF);
    }
}