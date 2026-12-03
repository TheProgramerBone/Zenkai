package com.hmc.zenkai.registry;

import com.hmc.zenkai.worldgen.StaticStructurePlacer.Segment;
import net.minecraft.core.BlockPos;

import java.util.List;

public final class ModStructureSegments {
    private ModStructureSegments() {}


    // Atalaya de Kami: UNA plantilla de 107×250×107 (antes 22 segmentos de <=48, unidos con
    // tools/merge_structure_segments.py el 2026-12-03). El pie de la torre (15×15) queda en el origen del ancla y la
    // plataforma sobresale 46 por cada lado, de ahí el offset. La generación aleatoria lee el mismo offset de
    // data/zenkai/worldgen/structure/kami_palace.json (tipo zenkai:single_template); esta lista solo la usa
    // «/zenkai struct place kami».
    public static final List<Segment> KAMI = List.of(
            Segment.of("kami", -46, 0, -46)
    );

    // ── OTHERWORLD (dimensión del otro mundo, estructura única) ────────────────
    // Palacio + serpentina: una plantilla (otherworld_palace.nbt). Extensión total: X 0..143, Y 0..39, Z 0..926.
    public static final BlockPos OTHERWORLD_BASE = new BlockPos(0, 195, 0);

    // Planeta de Kaiosama: plantilla de 96³ (esfera de r=40 centrada en su local 41,41,41).
    // Estos 3 valores son el único mando: mueven el planeta entero respecto a OTHERWORLD_BASE.
    // Centrado en X sobre la punta de la serpentina (x 31..49), ecuador a la altura de la
    // calzada (y 25..27).
    // BUG corregido: KAIO_DZ estaba en 914 asumiendo que el último tramo del camino (piezas
    // otherworld_palace_42/43) medía 48 de fondo como el resto — en realidad esas dos piezas
    // miden solo 15 de fondo en Z (comprobado leyendo el tag "size" de su NBT), así que su
    // contenido real termina en z=912+15=927, no en z=912+48=960. Con KAIO_DZ=914, la cara
    // frontal de la esfera (KAIO_DZ+1=915, r=40 centrada en local 41) quedaba DENTRO del tramo
    // real del camino (912..927) — al colocarse el palacio DESPUÉS que Kaiosama
    // (ZenkaiStructurePlacement.ensureKaiosama corre antes que ensureOtherworldPalace, ver su
    // comentario de orden), esa pieza sobrescribía un mordisco de la esfera con lo que hubiera
    // en su NBT ahí, cortando un tramo visible del planeta. Subido a 935 (esfera al menos 8
    // bloques por detrás del final real del camino, z=927) para dejar hueco de sobra sin
    // pegarlo de nuevo al filo exacto.
    private static final int KAIO_DX = -1;
    private static final int KAIO_DY = 0;
    private static final int KAIO_DZ = 935;

    public static final BlockPos OTHERWORLD_NO_SPAWN_MIN = new BlockPos(
            OTHERWORLD_BASE.getX() - 16,
            OTHERWORLD_BASE.getY() - 16,
            OTHERWORLD_BASE.getZ() - 16);
    // SZ se corta justo donde empieza la zona de Kaiosama (ver KAIO_NO_SPAWN_MIN más abajo):
    // antes esta caja llegaba hasta z=1040 y se comía también el planeta de Kaiosama, así que
    // ese tramo (incluido el planeta) quedaba protegido a nombre de Yemma. Debe coincidir
    // siempre con KAIO_DZ (mismo valor) para que las dos zonas queden justo pegadas, sin hueco
    // ni solape entre el protector de Yemma y el de Kaiosama.
    public static final int OTHERWORLD_NO_SPAWN_SX = 176, OTHERWORLD_NO_SPAWN_SY = 120, OTHERWORLD_NO_SPAWN_SZ = 935;

    // Zona de no-spawn/protección propia del planeta de Kaiosama, separada de la de Yemma
    // (arriba) para que el protector mostrado en ese tramo sea Kaiosama y no Yemma.
    // Envuelve la plantilla de 96³ del planeta (ver comentario de KAIO_DX/DY/DZ) con el mismo
    // margen de 16 que usa la zona de Yemma.
    public static final BlockPos KAIO_NO_SPAWN_MIN = new BlockPos(
            OTHERWORLD_BASE.getX() + KAIO_DX - 16,
            OTHERWORLD_BASE.getY() + KAIO_DY - 16,
            OTHERWORLD_BASE.getZ() + KAIO_DZ - 16);
    public static final int KAIO_NO_SPAWN_SX = 128, KAIO_NO_SPAWN_SY = 128, KAIO_NO_SPAWN_SZ = 128;

    /** Punto de aterrizaje fijo del planeta de Kaiosama, para Instant Transmission (Fase 2):
     *  centro X/Z del cubo 2×2×2 y justo encima del centro de la esfera (r=40, centrada en su
     *  local 41,41,41 — ver el comentario de KAIO_DX/DY/DZ), para caer en la superficie de
     *  arriba. Mismo espíritu que OtherworldManager.OTHERWORLD_SPAWN para Yemma: una posición
     *  FIJA conocida en vez de calcularla en runtime, ver TeleportAnchors. */
    public static final BlockPos KAIOSAMA_ENTRANCE = new BlockPos(
            OTHERWORLD_BASE.getX() + KAIO_DX + 48,
            OTHERWORLD_BASE.getY() + KAIO_DY + 48 + 41,
            OTHERWORLD_BASE.getZ() + KAIO_DZ + 48);

    // Separado de la lista de Kaiosama (ver KAIOSAMA más abajo) en la sesión de la Fase 2 de
    // Instant Transmission: el sistema de "el jugador encontró esta estructura" necesita una
    // clave de colocación PROPIA por estructura (ver ZenkaiStructurePlacement.ensureKaiosama),
    // y las dos vivían fusionadas bajo el mismo placeOnce. El desplazamiento relativo a
    // OTHERWORLD_BASE de cada pieza no cambió, así que el resultado en el mundo es idéntico a
    // antes — solo se coloca en dos llamadas en vez de una.
    public static final List<Segment> OTHERWORLD_PALACE = List.of(
            // Palacio + serpentina en UNA plantilla de 144×40×927 (antes 43 segmentos, unidos 2026-12-03 con
            // tools/merge_structure_segments.py). Se coloca por trozos en memoria (TemplateTiles).
            Segment.of("otherworld_palace", 0, 0, 0)
    );

    // Planeta de Kaiosama, al final de la serpentina — clave de colocación propia
    // (ZenkaiStructurePlacement.ensureKaiosama), separada del palacio de Yemma.
    public static final List<Segment> KAIOSAMA = List.of(
            // Una plantilla de 96×96×96 (antes el cubo 2×2×2 de kaiosama_1..8, unidos 2026-12-03).
            Segment.of("kaiosama", KAIO_DX, KAIO_DY, KAIO_DZ)
    );

    // ── HABITACIÓN DEL TIEMPO (HTC, dimensión propia, estructura única) ────────
    // La base del suelo de htc_block queda en ~y63; coloca la estructura sobre él.
    public static final BlockPos HTC_BASE = new BlockPos(0, 64, 0);

    // Dónde aparece el jugador al entrar (fallback: manda el marcador de datos «htc_spawn» de la plantilla, ver HtcTravel).
    public static final BlockPos HTC_ENTRANCE = new BlockPos(39, 67, 32);
    public static final BlockPos HTC_NO_SPAWN_MIN = new BlockPos(HTC_BASE.getX() - 32, HTC_BASE.getY() - 8, HTC_BASE.getZ() - 32);
    public static final int HTC_NO_SPAWN_SX = 96, HTC_NO_SPAWN_SY = 120, HTC_NO_SPAWN_SZ = 96;

    public static final List<Segment> HTC = List.of(
            // Una plantilla de 80×32×48 (antes htc_1 + htc_2, unidos 2026-12-03).
            Segment.of("htc", 0, 0, 0)
    );
}