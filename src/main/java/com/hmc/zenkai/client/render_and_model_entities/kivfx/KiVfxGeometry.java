package com.hmc.zenkai.client.render_and_model_entities.kivfx;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Genera y CACHEA las mallas de un {@link KiVfxProfile}, en ESPACIO LOCAL con el eje de vuelo
 * siempre +Z (ver STEP 5-6 de la auditoría: nada aquí depende de cámara ni de espacio de vista —
 * eso es responsabilidad exclusiva de {@code ki_energy.vsh}, más abajo en el pipeline).
 *
 * LA LONGITUD SE HORNEA EN LA MALLA, no se aplica escalando Z en el PoseStack. Con escalado no
 * uniforme un cilindro aguanta (es un tubo sobre Z, su sección no cambia), pero el TUBO DE LA
 * HÉLICE se estira con él: cada tramo de cinta pasa de sección circular a lóbulo alargado y la
 * espiral se lee como una hilera de salchichas.
 *
 * ANCLAJE. Una bola va centrada en la entidad, pero un HAZ no: si se centra, la mitad del haz
 * sobresale por delante del proyectil y el visual atraviesa al objetivo antes de que el golpe
 * ocurra. Con {@code anchorTip} la malla ocupa z ∈ [−longitud, 0]: la punta está en la entidad y
 * el haz se extiende hacia atrás, enlazando con la estela.
 */
public final class KiVfxGeometry {

    private KiVfxGeometry() {}

    // Resolución. Subir estos números multiplica los vértices; con estos valores una esfera son
    // 880 quads y la doble hélice unos 800, que a veinte proyectiles en pantalla no se nota.
    // La esfera subió de 14x28 (128 quads, ~13° por faceta) a 22x40 el 2026-10-01: de cerca la
    // silueta de la cabeza del haz se leía poligonal. Los sectores también los usa el cilindro.
    private static final int SPHERE_RINGS = 22;
    private static final int SPHERE_SECTORS = 40;
    // 8, no 6: perfil de cinta más redondo sin tocar ninguna textura (resolución de malla, no
    // sujeta a la regla de pixel-art del mod, que es sobre texturas) — subida heredada del
    // sistema ki_fresnel.fsh anterior al rework de 2026-09-23, aplicada aquí sin volver a medir.
    private static final int TUBE_RADIAL = 8;
    private static final int HELIX_STEPS_PER_UNIT = 20;
    // 24 -> 64 el 2026-10-01: con 24 sectores (15° cada uno) el aro exterior del Kienzan se veía
    // como un polígono. Son 4 anillos x sectores x 2 caras: unos 500 quads.
    private static final int DISK_SECTORS = 64;
    private static final int CYL_SEGMENTS_PER_UNIT = 4;

    /** Radio de la cola de un haz respecto al de la punta. Un tubo de sección constante se lee
     *  como una barra; el estrechamiento es lo que dice que la energía SALE de un punto. */
    private static final float BEAM_TAPER = 0.55f;
    private static final float HELIX_TUBE_RATIO = 0.26f;
    private static final float HELIX_TWISTS_PER_UNIT = 1.55f;

    private static final Map<String, KiVfxMesh> CACHE = new ConcurrentHashMap<>();

    /**
     * DETALLE REDUCIDO en la pasada de BLOOM (P4.4, 2026-11-27). Medido con Java Flight Recorder en el escenario p40: la
     * CPU de la cola de ki (3,3 ms por pasada con cuatro técnicas grandes) es casi entera escribir vértices, y la cola se
     * reproduce dos veces por frame. El bloom se dibuja, se baja a media resolución y se difumina: una esfera de 11x20
     * en vez de 22x40 se separa de la real menos de un 1,3 % del radio, muy por debajo del radio del blur. En la pasada del
     * mundo nada cambia. {@code dev.bloom_lod} 1 = detalle completo también en el bloom (comparar A/B).
     */
    private static boolean low() {
        return KiVfxFrameQueue.bloomPass()
                && KiVfxTuning.get(KiVfxTuning.Param.DEV_BLOOM_LOD, (com.hmc.zenkai.feature.technique.KiTechniqueType) null) < 0.5f;
    }

    private static int rings() { return low() ? SPHERE_RINGS / 2 : SPHERE_RINGS; }
    private static int sectors() { return low() ? SPHERE_SECTORS / 2 : SPHERE_SECTORS; }
    private static int tubeSectors() { return low() ? TUBE_SECTORS / 2 : TUBE_SECTORS; }
    /** Sectores por anillo de una hebra fina (hélice del Makankosappo, P4.13). */
    public static int strandSectors() { return low() ? 4 : 6; }
    private static String lodKey() { return low() ? "LOW|" : ""; }

    /** La cáscara: una sola entrada, la geometría de una técnica sale entera de su perfil. */
    public static KiVfxMesh shell(KiVfxProfile p) {
        KiVfxProfile.Shell s = p.shell();
        String key = lodKey() + p.shape().name() + '|' + s.meshLength() + '|' + s.meshRadius()
                + '|' + s.headScale() + '|' + p.anchorTip();
        return CACHE.computeIfAbsent(key, k -> build(p));
    }

    /** Esfera desnuda de radio 0.5, sin cabeza ni estrechamiento — la malla de la bola que se
     *  carga en la mano. Cargando, la técnica AÚN no tiene forma: un Kamehameha no es un tubo en
     *  la palma, es energía que se contiene y solo se estira en un haz al soltarse. Excepción:
     *  DISK usa su malla real desde que empieza a cargar (ver KiVfxChargeRenderer). */
    private static final KiVfxMesh CHARGE_SPHERE = sphere(0.5f, 0f);

    public static KiVfxMesh chargeSphere() { return CHARGE_SPHERE; }

    /**
     * NÚCLEO EXPLÍCITO: malla aparte, mucho más fina/pequeña que la cáscara, para el centro
     * brillante — ver "EL NÚCLEO ES GEOMETRÍA, NO UNA BANDA DE SHADER" en KiVfxProfile. Para
     * HELIX el núcleo es un hilo RECTO (cilindro simple), no otra doble hélice trenzada: la
     * identidad de "energía enroscada" ya la da la cáscara, el núcleo solo necesita leerse como
     * un centro brillante.
     * @param real false = está CARGANDO (bola genérica): el núcleo también es una esfera lisa.
     * @return null si esta técnica no lleva núcleo explícito o es DISK (su canto incandescente ya
     *         es la lectura de núcleo, ver {@link #DISK_RIM_U}).
     */
    public static KiVfxMesh core(KiVfxProfile p, boolean real) {
        if (!p.core().enabled() || p.shape() == KiVfxShape.DISK) return null;
        if (!real || p.shape() == KiVfxShape.SPHERE) return sphereOfRadius(0.5f * p.core().scale());
        KiVfxProfile.Shell s = p.shell();
        String key = lodKey() + "CORE|" + p.shape().name() + '|' + s.meshLength() + '|' + s.meshRadius()
                + '|' + p.core().scale() + '|' + p.anchorTip();
        return CACHE.computeIfAbsent(key,
                k -> cylinder(s.meshRadius() * p.core().scale(), s.meshLength(), p.anchorTip()));
    }

    /**
     * Solo la bola de la punta de un haz ANCLADO ({@link KiVfxProfile#column()}), en z=0 — sin el
     * tubo horneado de longitud fija: el cuerpo del haz lo pone {@link #emitSweptTube} con la longitud
     * real de ese frame. La vista previa de TechniqueEditScreen y la bola de carga siguen usando
     * {@link #shell}, a propósito: ahí no hay punto de disparo del que tirar un tubo.
     */
    public static KiVfxMesh head(KiVfxProfile p) {
        return sphereOfRadius(Math.max(p.shell().headScale(), p.shell().meshRadius()));
    }

    private static final int TUBE_SECTORS = 24;

    // ── Tubo CURVO (haz serpiente) ──────────────────────────────────────────

    /** Separación objetivo entre anillos del tubo curvo, en bloques. */
    private static final float PATH_RING_STEP = 0.8f;

    /**
     * Trayectoria ya suavizada y con marcos para barrer un tubo a lo largo de ella. Anillos de la
     * RAÍZ (índice 0, el extremo del disparo) a la PUNTA (último). Cada anillo guarda centro,
     * tangente (hacia la punta), normal y binormal, y la longitud de arco desde la raíz.
     * Los marcos se propagan por TRANSPORTE PARALELO: un marco derivado de la dirección
     * instantánea (o de la cámara) giraría de golpe al curvarse el haz y retorcería el tubo — la
     * misma razón por la que {@code KiProjectileEntity.flightBasis} se fija una sola vez.
     */
    public static final class TubePath {
        final int n;
        final float length;
        final float[] px, py, pz, tx, ty, tz, nx, ny, nz, bx, by, bz, s;

        private TubePath(int n, float length) {
            this.n = n;
            this.length = length;
            px = new float[n]; py = new float[n]; pz = new float[n];
            tx = new float[n]; ty = new float[n]; tz = new float[n];
            nx = new float[n]; ny = new float[n]; nz = new float[n];
            bx = new float[n]; by = new float[n]; bz = new float[n];
            s = new float[n];
        }

        /** Dirección del haz en la punta, en el mismo espacio que los puntos de entrada. */
        public net.minecraft.world.phys.Vec3 tipTangent() {
            return new net.minecraft.world.phys.Vec3(tx[n - 1], ty[n - 1], tz[n - 1]);
        }

        /** Dirección del haz en la raíz. */
        public net.minecraft.world.phys.Vec3 rootTangent() {
            return new net.minecraft.world.phys.Vec3(tx[0], ty[0], tz[0]);
        }

        public float length() { return length; }

        /** Punto de la raíz ({@code tipEnd} = false) o de la punta. */
        public net.minecraft.world.phys.Vec3 end(boolean tipEnd) {
            int k = tipEnd ? n - 1 : 0;
            return new net.minecraft.world.phys.Vec3(px[k], py[k], pz[k]);
        }

        /** Dirección media del tubo (de la raíz a la punta). En un camino cerrado (un aro) la cuerda es nula y se
         *  devuelve la tangente de la punta. */
        public net.minecraft.world.phys.Vec3 chord() {
            float dx = px[n - 1] - px[0], dy = py[n - 1] - py[0], dz = pz[n - 1] - pz[0];
            if (dx * dx + dy * dy + dz * dz < 1.0e-6f) return tipTangent();
            return new net.minecraft.world.phys.Vec3(dx, dy, dz);
        }

        /** Engorde por punto, encima de cualquier perfil o cono (los pulsos que corren por el haz); null = ninguno. */
        float[] swell;

        public TubePath withSwell(java.util.function.Function<Float, Float> f) {
            swell = new float[n];
            for (int i = 0; i < n; i++) swell[i] = f.apply(s[i]);
            return this;
        }

        /** Perfil de radio opcional: multiplicador del radio por punto (null = el ahusado lineal de siempre). */
        float[] radiusMul;

        /**
         * Fija un perfil de radio: {@code f(distancia desde la raíz, longitud)} da el multiplicador del radio en cada
         * punto. Sirve para hacer una hoja entera (cuerpo recto + punta afilada) como UN solo tubo: con dos tubos
         * empalmados, la normal y la UV saltaban en la junta y salía una costura gris de través (espada en 1ª
         * persona, 2026-10-15). Devuelve este mismo camino.
         */
        public TubePath withRadiusProfile(java.util.function.BiFunction<Float, Float, Float> f) {
            radiusMul = new float[n];
            for (int i = 0; i < n; i++) radiusMul[i] = f.apply(s[i], length);
            return this;
        }
    }

    /**
     * Construye el {@link TubePath} de una polilínea de la raíz a la punta: la suaviza con
     * Catmull-Rom (con rectas colineales da rectas, así que un disparo sin HOMING sale idéntico al
     * tubo recto de siempre), la remuestrea a ~{@link #PATH_RING_STEP} bloques y calcula los marcos.
     * @param trimTip longitud de arco que se recorta de la punta (la parte que queda DENTRO de la
     *                cabeza, ver HEAD_CUT del renderer).
     * @return null si lo que queda es demasiado corto para dibujar un tubo.
     */
    public static TubePath tubePath(java.util.List<net.minecraft.world.phys.Vec3> pts, float trimTip) {
        return tubePath(pts, trimTip, PATH_RING_STEP);
    }

    /**
     * Como {@link #tubePath(java.util.List, float)} con la separación entre anillos indicada. Las armas de ki usan una
     * fina: con la de los haces (0,8 bloques) una hoja de hacha de medio bloque definida con tres puntos quedaba en
     * tres anillos, facetada y con franjas de sombreado (1ª persona, 2026-10-15).
     */
    public static TubePath tubePath(java.util.List<net.minecraft.world.phys.Vec3> pts, float trimTip, float ringStep) {
        int m = pts.size();
        if (m < 2) return null;
        java.util.ArrayList<double[]> dense = new java.util.ArrayList<>();
        for (int i = 0; i < m - 1; i++) {
            net.minecraft.world.phys.Vec3 p1 = pts.get(i), p2 = pts.get(i + 1);
            net.minecraft.world.phys.Vec3 p0 = i > 0 ? pts.get(i - 1) : p1.subtract(p2.subtract(p1));
            net.minecraft.world.phys.Vec3 p3 = i + 2 < m ? pts.get(i + 2) : p2.add(p2.subtract(p1));
            int k = Math.max(1, (int) Math.ceil(p1.distanceTo(p2) / ringStep));
            for (int j = 0; j < k; j++) addDense(dense, catmull(p0, p1, p2, p3, (double) j / k));
        }
        net.minecraft.world.phys.Vec3 last = pts.get(m - 1);
        addDense(dense, new double[] {last.x, last.y, last.z});
        if (dense.size() < 2) return null;

        // Longitud de arco y recorte de la punta.
        int cnt = dense.size();
        double[] arc = new double[cnt];
        for (int i = 1; i < cnt; i++) {
            double[] a = dense.get(i - 1), b = dense.get(i);
            arc[i] = arc[i - 1] + Math.sqrt(sq(b[0] - a[0]) + sq(b[1] - a[1]) + sq(b[2] - a[2]));
        }
        double total = arc[cnt - 1];
        double keep = total - Math.max(0f, trimTip);
        if (keep < 0.05) return null;
        if (keep < total) {
            int end = cnt - 1;
            while (end > 0 && arc[end - 1] >= keep) end--;
            // end es el primer índice con arc >= keep; se sustituye por el punto interpolado.
            double[] a = dense.get(end - 1), b = dense.get(end);
            double f = (keep - arc[end - 1]) / Math.max(1.0e-9, arc[end] - arc[end - 1]);
            double[] cut = {a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
            while (dense.size() > end) dense.remove(dense.size() - 1);
            dense.add(cut);
            cnt = dense.size();
            arc = java.util.Arrays.copyOf(arc, cnt);
            arc[cnt - 1] = keep;
        }
        if (cnt < 2) return null;

        TubePath tp = new TubePath(cnt, (float) arc[cnt - 1]);
        for (int i = 0; i < cnt; i++) {
            double[] c = dense.get(i);
            double[] a = dense.get(Math.max(0, i - 1)), b = dense.get(Math.min(cnt - 1, i + 1));
            double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
            double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (l < 1.0e-9) { dx = 0; dy = 0; dz = 1; l = 1; }
            tp.px[i] = (float) c[0]; tp.py[i] = (float) c[1]; tp.pz[i] = (float) c[2];
            tp.tx[i] = (float) (dx / l); tp.ty[i] = (float) (dy / l); tp.tz[i] = (float) (dz / l);
            tp.s[i] = (float) arc[i];
        }
        // Marco inicial perpendicular a la tangente de la raíz; después, transporte paralelo.
        float rx = Math.abs(tp.ty[0]) > 0.99f ? 1f : 0f, ry = rx == 1f ? 0f : 1f, rz = 0f;
        float dot = rx * tp.tx[0] + ry * tp.ty[0] + rz * tp.tz[0];
        float ux = rx - tp.tx[0] * dot, uy = ry - tp.ty[0] * dot, uz = rz - tp.tz[0] * dot;
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        tp.nx[0] = ux / ul; tp.ny[0] = uy / ul; tp.nz[0] = uz / ul;
        for (int i = 0; i < cnt; i++) {
            if (i > 0) {
                float d = tp.nx[i - 1] * tp.tx[i] + tp.ny[i - 1] * tp.ty[i] + tp.nz[i - 1] * tp.tz[i];
                float vx = tp.nx[i - 1] - tp.tx[i] * d, vy = tp.ny[i - 1] - tp.ty[i] * d, vz = tp.nz[i - 1] - tp.tz[i] * d;
                float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
                if (vl < 1.0e-6f) { vx = tp.nx[i - 1]; vy = tp.ny[i - 1]; vz = tp.nz[i - 1]; vl = 1f; }
                tp.nx[i] = vx / vl; tp.ny[i] = vy / vl; tp.nz[i] = vz / vl;
            }
            // b = t × n: con x=n, y=b, z=t la terna es la misma (derecha) que la del tubo recto.
            tp.bx[i] = tp.ty[i] * tp.nz[i] - tp.tz[i] * tp.ny[i];
            tp.by[i] = tp.tz[i] * tp.nx[i] - tp.tx[i] * tp.nz[i];
            tp.bz[i] = tp.tx[i] * tp.ny[i] - tp.ty[i] * tp.nx[i];
        }
        return tp;
    }

    /**
     * Línea central de una hebra de hélice enroscada a lo largo de un {@link TubePath} ENTERO (P4.13, Makankosappo), de la raíz a
     * la punta, en el mismo espacio que el camino. Usa los marcos de TRANSPORTE PARALELO del camino: con HOMING la hélice gira con
     * el haz sin aplastarse en un plano ni saltar de fase, y como los marcos se propagan desde la RAÍZ (fija) y el ángulo se mide
     * desde ella, un tramo ya dibujado no cambia mientras la cabeza avanza (antes la hélice salía de los últimos 26 puntos de la
     * estela y por detrás quedaba el haz liso).
     * @param radius     radio de la hélice (bloques).
     * @param pitch      avance por vuelta (bloques).
     * @param phase      fase de la hebra más el giro animado (radianes).
     * @param rootGrow   en los primeros {@code rootGrow} bloques el radio crece desde 0 (la espiral sale del dedo, spiral_2).
     * @param perTurn    muestras por vuelta.
     */
    public static java.util.List<net.minecraft.world.phys.Vec3> helixAlong(TubePath tp, float radius, float pitch, double phase,
                                                                           float rootGrow, int perTurn) {
        java.util.ArrayList<net.minecraft.world.phys.Vec3> out = new java.util.ArrayList<>();
        if (tp == null || tp.n < 2 || pitch <= 1.0e-4f) return out;
        float step = pitch / Math.max(4, perTurn);
        int count = Math.max(2, (int) Math.ceil(tp.length / step) + 1);
        int k = 1;
        for (int i = 0; i < count; i++) {
            float s = Math.min(tp.length, i * step);
            while (k < tp.n - 1 && tp.s[k] < s) k++;
            float s0 = tp.s[k - 1], s1 = tp.s[k];
            float f = s1 > s0 ? Math.min(1f, Math.max(0f, (s - s0) / (s1 - s0))) : 0f;
            float cx = tp.px[k - 1] + (tp.px[k] - tp.px[k - 1]) * f;
            float cy = tp.py[k - 1] + (tp.py[k] - tp.py[k - 1]) * f;
            float cz = tp.pz[k - 1] + (tp.pz[k] - tp.pz[k - 1]) * f;
            // Marco interpolado y re-ortogonalizado contra la tangente interpolada.
            float tx = tp.tx[k - 1] + (tp.tx[k] - tp.tx[k - 1]) * f;
            float ty = tp.ty[k - 1] + (tp.ty[k] - tp.ty[k - 1]) * f;
            float tz = tp.tz[k - 1] + (tp.tz[k] - tp.tz[k - 1]) * f;
            float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tl < 1.0e-6f) { tx = tp.tx[k]; ty = tp.ty[k]; tz = tp.tz[k]; tl = 1f; }
            tx /= tl; ty /= tl; tz /= tl;
            float nx = tp.nx[k - 1] + (tp.nx[k] - tp.nx[k - 1]) * f;
            float ny = tp.ny[k - 1] + (tp.ny[k] - tp.ny[k - 1]) * f;
            float nz = tp.nz[k - 1] + (tp.nz[k] - tp.nz[k - 1]) * f;
            float d = nx * tx + ny * ty + nz * tz;
            nx -= tx * d; ny -= ty * d; nz -= tz * d;
            float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nl < 1.0e-6f) { nx = tp.nx[k]; ny = tp.ny[k]; nz = tp.nz[k]; nl = 1f; }
            nx /= nl; ny /= nl; nz /= nl;
            float bx = ty * nz - tz * ny, by = tz * nx - tx * nz, bz = tx * ny - ty * nx;
            float grow = rootGrow > 1.0e-4f ? Math.min(1f, s / rootGrow) : 1f;
            float rr = radius * (0.15f + 0.85f * grow * grow * (3f - 2f * grow));
            double a = phase + 2 * Math.PI * s / pitch;
            float c = (float) Math.cos(a), sn = (float) Math.sin(a);
            out.add(new net.minecraft.world.phys.Vec3(cx + (nx * c + bx * sn) * rr, cy + (ny * c + by * sn) * rr,
                    cz + (nz * c + bz * sn) * rr));
            if (s >= tp.length) break;
        }
        return out;
    }

    private static double sq(double v) { return v * v; }

    private static void addDense(java.util.List<double[]> out, double[] p) {
        if (!out.isEmpty()) {
            double[] q = out.get(out.size() - 1);
            if (sq(p[0] - q[0]) + sq(p[1] - q[1]) + sq(p[2] - q[2]) < 1.0e-8) return;
        }
        out.add(p);
    }

    private static double[] catmull(net.minecraft.world.phys.Vec3 p0, net.minecraft.world.phys.Vec3 p1,
                                    net.minecraft.world.phys.Vec3 p2, net.minecraft.world.phys.Vec3 p3, double t) {
        double t2 = t * t, t3 = t2 * t;
        return new double[] {
                cr(p0.x, p1.x, p2.x, p3.x, t, t2, t3),
                cr(p0.y, p1.y, p2.y, p3.y, t, t2, t3),
                cr(p0.z, p1.z, p2.z, p3.z, t, t2, t3)};
    }

    private static double cr(double a, double b, double c, double d, double t, double t2, double t3) {
        return 0.5 * ((2 * b) + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3);
    }

    /**
     * Tubo barrido a lo largo de un {@link TubePath} (con una trayectoria recta es un cilindro
     * ahusado). Los quads se emiten directamente: la longitud cambia cada frame y cachearlos no
     * tiene sentido. UV y y el resto en radios, para que el ruido de ki_energy.vsh tenga la misma
     * escala que el de la cabeza esférica. Convención: radio
     * {@code radius} en la punta, {@code radius*rootRadiusMul} en la raíz; UV x = vuelta (0..1),
     * UV y = distancia desde la punta en radios. Los vértices salen ya en las coordenadas de la
     * trayectoria (sin rotar): la pose que se pase solo debe trasladar.
     */
    public static void emitSweptTube(com.mojang.blaze3d.vertex.VertexConsumer vc,
                                     com.mojang.blaze3d.vertex.PoseStack.Pose pose, TubePath tp,
                                     float radius, float rootRadiusMul,
                                     float r, float g, float b, float alpha, boolean flatUv) {
        emitSweptTube(vc, pose, tp, radius, rootRadiusMul, r, g, b, alpha, flatUv, 0f);
    }

    /**
     * Igual, con el extremo de la PUNTA fundido a alfa 0 en los últimos {@code tipFade} bloques (0 = corte seco). P4.11
     * (2026-11-28): el tubo acaba dentro de la cabeza translúcida (HEAD_CUT) y donde se solapaban las dos capas el alfa doble
     * terminaba en seco: una línea vertical dura junto a la cabeza, muy visible en el Final Flash.
     */
    public static void emitSweptTube(com.mojang.blaze3d.vertex.VertexConsumer vc,
                                     com.mojang.blaze3d.vertex.PoseStack.Pose pose, TubePath tp,
                                     float radius, float rootRadiusMul,
                                     float r, float g, float b, float alpha, boolean flatUv, float tipFade) {
        emitSweptTube(vc, pose, tp, radius, rootRadiusMul, r, g, b, alpha, flatUv, tipFade, 0f, 1f);
    }

    /**
     * Igual, con la RAÍZ abierta en trompeta: en los primeros {@code rootFlare} bloques el radio nace a {@code rootStart} veces el
     * suyo y se abre con una curva suave, y el alfa entra con él. P4.11 (2026-11-28, captura del usuario): sin la envolvente de la
     * bola del origen, la boca del tubo de la envolvente del Final Flash arrancaba a radio completo y se leía como un RECTÁNGULO
     * entre el origen y el haz. La normal suma la pendiente de la apertura para que el fresnel no salga plano en ese tramo.
     */
    public static void emitSweptTube(com.mojang.blaze3d.vertex.VertexConsumer vc,
                                     com.mojang.blaze3d.vertex.PoseStack.Pose pose, TubePath tp,
                                     float radius, float rootRadiusMul,
                                     float r, float g, float b, float alpha, boolean flatUv, float tipFade,
                                     float rootFlare, float rootStart) {
        emitSweptTube(vc, pose, tp, radius, rootRadiusMul, r, g, b, alpha, flatUv, tipFade, rootFlare, rootStart, tubeSectors());
    }

    /** Igual, con el número de sectores por anillo indicado (las hebras finas de la hélice del Makankosappo van con 6: con los 24
     *  del haz eran el triple de vértices sin diferencia visible a su grosor). */
    public static void emitSweptTube(com.mojang.blaze3d.vertex.VertexConsumer vc,
                                     com.mojang.blaze3d.vertex.PoseStack.Pose pose, TubePath tp,
                                     float radius, float rootRadiusMul,
                                     float r, float g, float b, float alpha, boolean flatUv, float tipFade,
                                     float rootFlare, float rootStart, int sectors) {
        if (tp == null || radius <= 1.0e-4f) return;
        float slope = radius * (1f - rootRadiusMul) / tp.length;
        float nl = (float) Math.sqrt(1f + slope * slope);
        float[] sl = null, nls = null;
        if (tp.radiusMul != null) {
            // Con perfil, la pendiente (d radio / d distancia desde la raíz) cambia por punto: diferencia centrada.
            sl = new float[tp.n];
            nls = new float[tp.n];
            for (int k = 0; k < tp.n; k++) {
                int a = Math.max(0, k - 1), c = Math.min(tp.n - 1, k + 1);
                float ds = tp.s[c] - tp.s[a];
                sl[k] = ds > 1.0e-6f ? radius * (tp.radiusMul[c] - tp.radiusMul[a]) / ds : 0f;
                nls[k] = (float) Math.sqrt(1f + sl[k] * sl[k]);
            }
        }
        float[] flare = null;
        if (rootFlare > 1.0e-4f && rootStart < 1f) {
            // Por punto: MUL del radio, y pendiente y longitud de normal ya corregidas con la derivada de la apertura.
            flare = new float[tp.n * 3];
            for (int k = 0; k < tp.n; k++) {
                float u = Math.min(1f, Math.max(0f, tp.s[k] / rootFlare));
                float sm = u * u * (3f - 2f * u), dsm = u < 1f ? 6f * u * (1f - u) / rootFlare : 0f;
                float mul = rootStart + (1f - rootStart) * sm;
                float base = sl != null ? sl[k] : slope;
                float f = (tp.length - tp.s[k]) / tp.length;
                float rrBase = tp.radiusMul != null ? radius * tp.radiusMul[k] : radius * (1f + (rootRadiusMul - 1f) * f);
                float sk = base * mul + rrBase * (1f - rootStart) * dsm;
                flare[k * 3] = mul;
                flare[k * 3 + 1] = sk;
                flare[k * 3 + 2] = (float) Math.sqrt(1f + sk * sk);
            }
        }
        for (int k = tp.n - 1; k > 0; k--) {
            float sk = sl != null ? sl[k] : slope, nk = sl != null ? nls[k] : nl;
            float sk1 = sl != null ? sl[k - 1] : slope, nk1 = sl != null ? nls[k - 1] : nl;
            float m = 1f, m1 = 1f;
            if (flare != null) {
                m = flare[k * 3]; sk = flare[k * 3 + 1]; nk = flare[k * 3 + 2];
                m1 = flare[(k - 1) * 3]; sk1 = flare[(k - 1) * 3 + 1]; nk1 = flare[(k - 1) * 3 + 2];
            }
            // Alfa de la raíz: entra con la apertura (0 en la boca), así no queda borde.
            float ra = flare != null ? (m - rootStart) / (1f - rootStart) : 1f, ra1 = flare != null ? (m1 - rootStart) / (1f - rootStart) : 1f;
            for (int j = 0; j < sectors; j++) {
                float a0 = (float) j / sectors, a1 = (float) (j + 1) / sectors;
                float ak = alpha * tipAlpha(tp, k, tipFade) * ra, ak1 = alpha * tipAlpha(tp, k - 1, tipFade) * ra1;
                pathVertex(vc, pose, tp, k, a0, radius * m, rootRadiusMul, sk, nk, r, g, b, ak, flatUv);
                pathVertex(vc, pose, tp, k - 1, a0, radius * m1, rootRadiusMul, sk1, nk1, r, g, b, ak1, flatUv);
                pathVertex(vc, pose, tp, k - 1, a1, radius * m1, rootRadiusMul, sk1, nk1, r, g, b, ak1, flatUv);
                pathVertex(vc, pose, tp, k, a1, radius * m, rootRadiusMul, sk, nk, r, g, b, ak, flatUv);
            }
        }
    }

    /**
     * HALO a lo largo de un {@link TubePath}: discos de una textura radial (ki_halo) paralelos a la PANTALLA,
     * repartidos por la longitud del tubo y solapados, así que la suma es un resplandor continuo que cae en suave
     * hacia fuera y redondea los extremos. Es el sustituto del bloom donde no hay bloom (la mano de 1ª persona, ver
     * KiWeaponVfx.drawNow).
     * Primera versión (2026-10-15): una CINTA encarada a la cámara con lateral cross(tangente, vista). Donde la pieza
     * apunta casi hacia la cámara (punta, guarda, aros, la curva de la guadaña) ese lateral se hace casi nulo y gira
     * de golpe: la cinta se retorcía en abanico y se veían rayos/estrellas. Los discos no dependen de la orientación.
     * REQUISITO: {@code pose} lleva a ESPACIO DE VISTA (X derecha, Y arriba de la pantalla).
     * Tamaño del disco: {@code halfMul * radioDelTubo + halfAdd} de medio lado.
     */
    /** Medio lado máximo de un disco de {@link #emitViewHalo}, en bloques (lo visible es ~0,4 de esto). */
    private static final float HALO_MAX_HALF = 0.45f;

    public static void emitViewHalo(com.mojang.blaze3d.vertex.VertexConsumer vc,
                                    com.mojang.blaze3d.vertex.PoseStack.Pose pose, TubePath tp,
                                    float radius, float rootRadiusMul, float halfMul, float halfAdd,
                                    float r, float g, float b, float alpha) {
        if (tp == null || tp.n < 2) return;
        org.joml.Matrix4f m = pose.pose();
        // ki_halo solo se ve en su 40 % central: el paso entre discos va a ~0,15 del medio lado para que el
        // resplandor salga continuo y no como cuentas de collar.
        float s = 0f;
        int k = 1;
        while (true) {
            while (k < tp.n - 1 && tp.s[k] < s) k++;
            float s0 = tp.s[k - 1], s1 = tp.s[k];
            float f = s1 > s0 ? Math.min(1f, Math.max(0f, (s - s0) / (s1 - s0))) : 0f;
            float x = tp.px[k - 1] + (tp.px[k] - tp.px[k - 1]) * f;
            float y = tp.py[k - 1] + (tp.py[k] - tp.py[k - 1]) * f;
            float z = tp.pz[k - 1] + (tp.pz[k] - tp.pz[k - 1]) * f;
            float fromTip = Math.max(0f, tp.length - s);
            float rr = tp.radiusMul != null
                    ? radius * (tp.radiusMul[k - 1] + (tp.radiusMul[k] - tp.radiusMul[k - 1]) * f)
                    : radius * (1f + (rootRadiusMul - 1f) * fromTip / tp.length);
            // Tope: la cabeza del martillo (radio 0,13-0,17) daba un resplandor del doble que el resto (captura 2026-10-15).
            float half = Math.min(HALO_MAX_HALF, halfMul * rr + halfAdd);
            org.joml.Vector3f p = m.transformPosition(x, y, z, new org.joml.Vector3f());
            haloVertex(vc, p.x - half, p.y - half, p.z, 0f, 1f, r, g, b, alpha);
            haloVertex(vc, p.x + half, p.y - half, p.z, 1f, 1f, r, g, b, alpha);
            haloVertex(vc, p.x + half, p.y + half, p.z, 1f, 0f, r, g, b, alpha);
            haloVertex(vc, p.x - half, p.y + half, p.z, 0f, 0f, r, g, b, alpha);
            if (s >= tp.length) break;
            s = Math.min(tp.length, s + Math.max(0.01f, half * 0.15f));
        }
    }

    /**
     * TAPA de un extremo de un {@link TubePath} (los tubos son abiertos): disco perpendicular al tubo con la textura
     * radial de halo, brillante en el centro. Sin tapa, en una pieza gruesa vista de cerca (la cabeza del martillo en
     * 1ª persona) se veía el hueco por el extremo. No pasa por el fresnel: un disco es plano y el fresnel axial lo
     * dejaría transparente. {@code tipEnd} = la punta (último punto) o la raíz.
     * {@code uvRim}: distancia al centro de la textura que cae en el borde del disco (0.5 = textura entera).
     */
    public static void emitEndCap(com.mojang.blaze3d.vertex.VertexConsumer vc,
                                  com.mojang.blaze3d.vertex.PoseStack.Pose pose, TubePath tp, boolean tipEnd,
                                  float radius, float uvRim, float r, float g, float b, float alpha) {
        if (tp == null || radius <= 1.0e-4f) return;
        int k = tipEnd ? tp.n - 1 : 0;
        final int seg = 16;
        for (int i = 0; i < seg; i++) {
            double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
            capVertex(vc, pose, tp, k, 0.0, 0f, uvRim, r, g, b, alpha);
            capVertex(vc, pose, tp, k, 0.0, 0f, uvRim, r, g, b, alpha);
            capVertex(vc, pose, tp, k, a0, radius, uvRim, r, g, b, alpha);
            capVertex(vc, pose, tp, k, a1, radius, uvRim, r, g, b, alpha);
        }
    }

    private static void capVertex(com.mojang.blaze3d.vertex.VertexConsumer vc,
                                  com.mojang.blaze3d.vertex.PoseStack.Pose pose, TubePath tp, int k, double ang,
                                  float rr, float uvRim, float r, float g, float b, float alpha) {
        float c = (float) Math.cos(ang), s = (float) Math.sin(ang);
        float dx = tp.nx[k] * c + tp.bx[k] * s, dy = tp.ny[k] * c + tp.by[k] * s, dz = tp.nz[k] * c + tp.bz[k] * s;
        float f = rr > 0f ? 1f : 0f;
        vc.addVertex(pose, tp.px[k] + dx * rr, tp.py[k] + dy * rr, tp.pz[k] + dz * rr)
                .setColor(r, g, b, alpha)
                .setUv(0.5f + uvRim * c * f, 0.5f + uvRim * s * f)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0)
                .setNormal(pose, tp.tx[k], tp.ty[k], tp.tz[k]);
    }

    /** Vértice de {@link #emitViewHalo}: ya en el espacio final (pose identidad). */
    private static void haloVertex(com.mojang.blaze3d.vertex.VertexConsumer vc, float x, float y, float z,
                                   float u, float v, float r, float g, float b, float alpha) {
        vc.addVertex(x, y, z)
                .setColor(r, g, b, alpha)
                .setUv(u, v)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0)
                .setNormal(0f, 0f, 1f);
    }

    private static float tipAlpha(TubePath tp, int k, float tipFade) {
        if (tipFade <= 1.0e-4f) return 1f;
        float t = Math.min(1f, Math.max(0f, (tp.length - tp.s[k]) / tipFade));
        return t * t * (3f - 2f * t);
    }

    // ── Borde suave por cámara (hebras del Spiral, 2026-12-01) ─────────────
    // Con softEdge activo, el alfa de cada vértice del tubo baja cuanto más de PERFIL lo ve la cámara (normal casi
    // perpendicular a la vista): la silueta se funde en vez de cortar en seco. Las hebras de la hélice son tubos de color
    // plano (render glow, sin el shader del ki, que el usuario descartó en la maqueta por blanquecino); con 6 sectores la
    // interpolación entre vértices ya da un degradado limpio. Estado de hilo de render, como el eje de KiVfxRenderTypes:
    // quien lo enciende lo apaga en el mismo dibujo.
    private static boolean softEdge;
    private static float softCx, softCy, softCz, softWidth;

    /** Enciende el borde suave. {@code cam} en las MISMAS coordenadas que los puntos del tubo; {@code width} = fracción de
     *  encare (0..1) a partir de la cual el vértice va a alfa completo. */
    public static void softEdgeOn(double camX, double camY, double camZ, float width) {
        softEdge = true;
        softCx = (float) camX; softCy = (float) camY; softCz = (float) camZ;
        softWidth = Math.max(0.05f, width);
    }

    public static void softEdgeOff() { softEdge = false; }

    private static void pathVertex(com.mojang.blaze3d.vertex.VertexConsumer vc,
                                   com.mojang.blaze3d.vertex.PoseStack.Pose pose, TubePath tp, int k,
                                   float around, float radius, float rootMul, float slope, float nl,
                                   float r, float g, float b, float alpha, boolean flatUv) {
        double th = 2 * Math.PI * around;
        float c = (float) Math.cos(th), sn = (float) Math.sin(th);
        float dx = tp.nx[k] * c + tp.bx[k] * sn;
        float dy = tp.ny[k] * c + tp.by[k] * sn;
        float dz = tp.nz[k] * c + tp.bz[k] * sn;
        float fromTip = tp.length - tp.s[k];
        float f = fromTip / tp.length; // 0 = punta, 1 = raíz
        float rr = tp.radiusMul != null ? radius * tp.radiusMul[k] : radius * (1f + (rootMul - 1f) * f);
        if (tp.swell != null) rr *= tp.swell[k];
        if (softEdge) {
            float vx = softCx - (tp.px[k] + dx * rr), vy = softCy - (tp.py[k] + dy * rr), vz = softCz - (tp.pz[k] + dz * rr);
            float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (vl > 1.0e-5f) {
                float facing = Math.abs(dx * vx + dy * vy + dz * vz) / vl;
                float t = Math.min(1f, facing / softWidth);
                alpha *= t * t * (3f - 2f * t);
            }
        }
        vc.addVertex(pose, tp.px[k] + dx * rr, tp.py[k] + dy * rr, tp.pz[k] + dz * rr)
                .setColor(r, g, b, alpha)
                .setUv(flatUv ? 0.5f : around, flatUv ? 0.5f : fromTip / radius)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0)
                .setNormal(pose, (dx - tp.tx[k] * slope) / nl, (dy - tp.ty[k] * slope) / nl,
                        (dz - tp.tz[k] * slope) / nl);
    }

    /** Núcleo de la cabeza de un haz anclado: la esfera de {@link #head} reducida por
     *  {@code core.scale} — {@link #core}(p, false) mide respecto al diámetro de la bola de
     *  carga, no al radio de la cabeza, y casi la llenaría entera. */
    public static KiVfxMesh headCore(KiVfxProfile p) {
        if (!p.core().enabled()) return null;
        return sphereOfRadius(Math.max(p.shell().headScale(), p.shell().meshRadius()) * p.core().scale());
    }

    /** Mallas esféricas cacheadas (cabezas y núcleos) — ver {@link #isRound}. */
    private static final java.util.Set<KiVfxMesh> ROUND = ConcurrentHashMap.newKeySet();

    /** ¿Es {@code mesh} una de las esferas de este cache? El núcleo en dos capas la encoge entera;
     *  un hilo de haz, solo en sección. */
    public static boolean isRound(KiVfxMesh mesh) { return ROUND.contains(mesh); }

    /** ¿Es {@code mesh} una esfera de las que se sombrean como esfera aunque la técnica tenga eje? Las de {@link #isRound}
     *  más la bola de carga ({@link #chargeSphere}, fuera de ese conjunto porque se crea antes que él). */
    public static boolean isSphere(KiVfxMesh mesh) { return mesh == CHARGE_SPHERE || ROUND.contains(mesh); }

    private static KiVfxMesh sphereOfRadius(float radius) {
        String key = lodKey() + "CORE_SPHERE|" + radius;
        return CACHE.computeIfAbsent(key, k -> {
            KiVfxMesh m = sphere(radius, 0f);
            ROUND.add(m);
            return m;
        });
    }

    private static KiVfxMesh build(KiVfxProfile p) {
        KiVfxProfile.Shell s = p.shell();
        float len = s.meshLength();
        boolean tip = p.anchorTip();
        KiVfxMesh mesh = switch (p.shape()) {
            case SPHERE -> sphere(0.5f, 0f);
            case BEAM -> cylinder(s.meshRadius(), len, tip);
            case HELIX -> helix(s.meshRadius(), s.meshRadius() * HELIX_TUBE_RATIO, len, tip);
            case DISK -> disk();
        };
        // CABEZA: la bola de energía en la punta. Es lo que hace que un chorro se lea como
        // Kamehameha y no como una barra de luz — el haz EMPUJA algo, no es el algo.
        if (s.headScale() > 0f) {
            mesh = merge(mesh, sphere(s.headScale(), tip ? 0f : len * 0.5f));
        }
        return mesh;
    }

    private static float zFront(float len, boolean tip) { return tip ? 0f : len * 0.5f; }
    private static float zBack(float len, boolean tip) { return tip ? -len : -len * 0.5f; }

    // ── Constructor de quads ────────────────────────────────────────────────

    private static final class Buf {
        float[] d = new float[4096 * KiVfxMesh.STRIDE];
        int n = 0;

        void v(float x, float y, float z, float u, float vv,
               float nx, float ny, float nz, float w) {
            if ((n + 1) * KiVfxMesh.STRIDE > d.length) {
                float[] bigger = new float[d.length * 2];
                System.arraycopy(d, 0, bigger, 0, d.length);
                d = bigger;
            }
            int o = n * KiVfxMesh.STRIDE;
            d[o] = x; d[o + 1] = y; d[o + 2] = z;
            d[o + 3] = u;
            d[o + 4] = vv;
            d[o + 5] = nx; d[o + 6] = ny; d[o + 7] = nz;
            d[o + 8] = w;
            n++;
        }

        KiVfxMesh done() {
            float[] exact = new float[n * KiVfxMesh.STRIDE];
            System.arraycopy(d, 0, exact, 0, exact.length);
            return new KiVfxMesh(exact, n / 4);
        }
    }

    private static KiVfxMesh merge(KiVfxMesh a, KiVfxMesh b) {
        float[] out = new float[a.data().length + b.data().length];
        System.arraycopy(a.data(), 0, out, 0, a.data().length);
        System.arraycopy(b.data(), 0, out, a.data().length, b.data().length);
        return new KiVfxMesh(out, a.quadCount() + b.quadCount());
    }

    // ── Formas ──────────────────────────────────────────────────────────────

    private static KiVfxMesh sphere(float radius, float zOff) {
        Buf b = new Buf();
        int rings = rings(), sectors = sectors();
        for (int i = 0; i < rings; i++) {
            double p0 = Math.PI * i / rings;
            double p1 = Math.PI * (i + 1) / rings;
            for (int j = 0; j < sectors; j++) {
                double t0 = 2 * Math.PI * j / sectors;
                double t1 = 2 * Math.PI * (j + 1) / sectors;
                sphereVert(b, radius, zOff, p0, t0, i, j, rings, sectors);
                sphereVert(b, radius, zOff, p1, t0, i + 1, j, rings, sectors);
                sphereVert(b, radius, zOff, p1, t1, i + 1, j + 1, rings, sectors);
                sphereVert(b, radius, zOff, p0, t1, i, j + 1, rings, sectors);
            }
        }
        return b.done();
    }

    private static void sphereVert(Buf b, float radius, float zOff,
                                   double phi, double theta, int ri, int si, int rings, int sectors) {
        float nx = (float) (Math.sin(phi) * Math.cos(theta));
        float ny = (float) Math.cos(phi);
        float nz = (float) (Math.sin(phi) * Math.sin(theta));
        float w = 0.18f * (float) Math.pow(Math.sin(phi), 2.0);
        b.v(nx * radius, ny * radius, nz * radius + zOff,
                (float) si / sectors, (float) ri / rings, nx, ny, nz, w);
    }

    /**
     * Tubo cónico a lo largo del eje de vuelo, tapas abiertas (NO_CULL enseña el otro lado por
     * dentro, lo que da sensación de volumen hueco). La normal se inclina con el cono: la radial
     * pura dejaba una arista de brillo donde el fresnel cambiaba de golpe.
     */
    private static KiVfxMesh cylinder(float radius, float length, boolean tip) {
        Buf b = new Buf();
        float zf = zFront(length, tip), zb = zBack(length, tip);
        int segments = Math.max(4, Math.round(CYL_SEGMENTS_PER_UNIT * length));
        float slope = (radius - radius * BEAM_TAPER) / Math.max(1.0e-4f, length);

        int sectors = sectors();
        for (int s = 0; s < segments; s++) {
            float f0 = (float) s / segments, f1 = (float) (s + 1) / segments;
            for (int j = 0; j < sectors; j++) {
                double t0 = 2 * Math.PI * j / sectors;
                double t1 = 2 * Math.PI * (j + 1) / sectors;
                cylVert(b, radius, zb, zf, slope, f0, t0, j, sectors);
                cylVert(b, radius, zb, zf, slope, f1, t0, j, sectors);
                cylVert(b, radius, zb, zf, slope, f1, t1, j + 1, sectors);
                cylVert(b, radius, zb, zf, slope, f0, t1, j + 1, sectors);
            }
        }
        return b.done();
    }

    /** @param f 0 = cola, 1 = punta. */
    private static void cylVert(Buf b, float radius, float zb, float zf, float slope,
                                float f, double theta, int ji, int sectors) {
        float rr = radius * (BEAM_TAPER + (1f - BEAM_TAPER) * f);
        float z = zb + (zf - zb) * f;
        float cx = (float) Math.cos(theta), cy = (float) Math.sin(theta);
        float nl = (float) Math.sqrt(1f + slope * slope);
        b.v(cx * rr, cy * rr, z, (float) ji / sectors, f,
                cx / nl, cy / nl, -slope / nl, 0.22f);
    }

    /**
     * Dos cintas tubulares barridas sobre una hélice alrededor del eje de vuelo, desfasadas media
     * vuelta: energía enroscada, no un muelle. Vueltas POR UNIDAD DE LONGITUD, no en total, o una
     * espiral larga sale con el paso estirado y una corta apelmazada.
     */
    private static KiVfxMesh helix(float radius, float tube, float length, boolean tip) {
        Buf b = new Buf();
        float zf = zFront(length, tip), zb = zBack(length, tip);
        int steps = Math.max(24, Math.round(HELIX_STEPS_PER_UNIT * length));
        double twists = HELIX_TWISTS_PER_UNIT * length;
        for (int s = 0; s < 2; s++) {
            double phase = Math.PI * s;
            for (int i = 0; i < steps; i++) {
                double a0 = phase + 2 * Math.PI * twists * i / steps;
                double a1 = phase + 2 * Math.PI * twists * (i + 1) / steps;
                float z0 = zb + (zf - zb) * i / steps;
                float z1 = zb + (zf - zb) * (i + 1) / steps;
                for (int j = 0; j < TUBE_RADIAL; j++) {
                    double r0 = 2 * Math.PI * j / TUBE_RADIAL;
                    double r1 = 2 * Math.PI * (j + 1) / TUBE_RADIAL;
                    tubeVert(b, radius, tube, a0, z0, r0, (float) i / steps, j);
                    tubeVert(b, radius, tube, a1, z1, r0, (float) (i + 1) / steps, j);
                    tubeVert(b, radius, tube, a1, z1, r1, (float) (i + 1) / steps, j + 1);
                    tubeVert(b, radius, tube, a0, z0, r1, (float) i / steps, j + 1);
                }
            }
        }
        return b.done();
    }

    /**
     * Ángulo de una hebra de la hélice horneada por {@link #helix}, medido HACIA ATRÁS desde la
     * PUNTA (d=0 en la punta, d=length en la cola). Se puede evaluar con d > length, más allá de
     * la cola, para que la estela continúe la MISMA torsión sin costura visible donde la malla
     * horneada termina — ver {@code KiRibbon}/{@code KiVfxProfile#helixTrail}. `phase` es la fase
     * de la hebra (0 o π).
     */
    public static double helixAngleFromTip(float length, double d, double phase) {
        return phase + 2 * Math.PI * HELIX_TWISTS_PER_UNIT * (length - d);
    }

    private static void tubeVert(Buf b, float radius, float tube,
                                 double along, float z, double around, float v, int ri) {
        float cx = (float) (Math.cos(along) * radius);
        float cy = (float) (Math.sin(along) * radius);
        float ox = (float) (Math.cos(along) * Math.cos(around));
        float oy = (float) (Math.sin(along) * Math.cos(around));
        float oz = (float) Math.sin(around);
        b.v(cx + ox * tube, cy + oy * tube, z + oz * tube,
                (float) ri / TUBE_RADIAL, v, ox, oy, oz, 0.35f);
    }

    private static final float DISK_HALF_THICK = 0.045f;
    /** Coordenada de banda del canto. Va ALTA a propósito: con el valor geométrico (1.0) el
     *  fresnel lo trataría como borde exterior y el filo se desvanecería justo donde está la
     *  lectura del arma. A 0.42 cae cerca del núcleo y el canto sale incandescente. */
    private static final float DISK_RIM_U = 0.42f;

    /**
     * Disco como LENTE: dos caras de quads concéntricos más un canto que las une — coronas, no
     * abanicos de triángulos (un abanico mete dos vértices en el mismo punto central, cada cara
     * es un quad degenerado y los huecos se ven como dientes de engranaje).
     */
    private static KiVfxMesh disk() {
        Buf b = new Buf();
        final int rings = 4;

        for (int side = 0; side < 2; side++) {
            float z = (side == 0) ? DISK_HALF_THICK : -DISK_HALF_THICK;
            float nz = (side == 0) ? 1f : -1f;
            for (int ri = 0; ri < rings; ri++) {
                float r0 = 0.5f * ri / rings;
                float r1 = 0.5f * (ri + 1) / rings;
                float w0 = 0.85f * (1f - (float) ri / rings);
                float w1 = 0.85f * (1f - (float) (ri + 1) / rings);
                for (int j = 0; j < DISK_SECTORS; j++) {
                    double t0 = 2 * Math.PI * j / DISK_SECTORS;
                    double t1 = 2 * Math.PI * (j + 1) / DISK_SECTORS;
                    diskVert(b, r0, t0, z, nz, w0);
                    diskVert(b, r1, t0, z, nz, w1);
                    diskVert(b, r1, t1, z, nz, w1);
                    diskVert(b, r0, t1, z, nz, w0);
                }
            }
        }

        for (int j = 0; j < DISK_SECTORS; j++) {
            double t0 = 2 * Math.PI * j / DISK_SECTORS;
            double t1 = 2 * Math.PI * (j + 1) / DISK_SECTORS;
            rimVert(b, t0,  DISK_HALF_THICK);
            rimVert(b, t0, -DISK_HALF_THICK);
            rimVert(b, t1, -DISK_HALF_THICK);
            rimVert(b, t1,  DISK_HALF_THICK);
        }
        return b.done();
    }

    private static void diskVert(Buf b, float radius, double theta, float z, float nz, float w) {
        float x = (float) Math.cos(theta) * radius;
        float y = (float) Math.sin(theta) * radius;
        b.v(x, y, z, radius / 0.5f, (float) (theta / (2 * Math.PI)), 0, 0, nz, w);
    }

    private static void rimVert(Buf b, double theta, float z) {
        float cx = (float) Math.cos(theta), cy = (float) Math.sin(theta);
        b.v(cx * 0.5f, cy * 0.5f, z, DISK_RIM_U, (float) (theta / (2 * Math.PI)), cx, cy, 0, 0.85f);
    }
}
