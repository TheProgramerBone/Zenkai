package com.hmc.zenkai.client.longtransform;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Transición del cuerpo del Arcosiano DURANTE una transformación larga: el cuerpo que se está viendo deforma sus cubos (cráneo,
 * cuernos, púas, tronco y extremidades) hacia los del cuerpo de destino y se le funden encima sus texturas, así al cambiar de cuerpo en
 * el estallido ya tiene esa forma y ese color (decisión del usuario, 2026-12-22: nada de transformarse primero y que después salga
 * el resto).
 * <p>
 * Parte por parte y cubo a cubo: cada cubo del destino se empareja con el más cercano del cuerpo viejo y sus vértices se interpolan;
 * el que no tiene pareja BROTA del cubo vecino, y el viejo que sobra se encoge. La cola no se deforma (sus tramos se animan), solo
 * cambia de textura. El modelo es compartido entre pintados, así que {@link #apply} restaura siempre los cubos originales antes de
 * tocar nada.
 */
public final class FeatureMorph {
    private FeatureMorph() {}

    private static final String TAIL = "cola";
    /** Distancia (bloques) hasta la que dos cubos se consideran el mismo rasgo. */
    private static final float PAIR_REACH = 0.3f;
    /** Los cubos del cuerpo cambian más de sitio entre formas que los rasgos de la cabeza. */
    private static final float BODY_PAIR_REACH = 0.55f;
    /** Distancia hasta la que un cubo nuevo cuelga de otro, y cuánto se retrasa cada eslabón de la cadena. */
    private static final float ATTACH_REACH = 0.4f;
    private static final float STAGGER = 0.2f;
    /** Holgura (bloques) de la piel nueva sobre la geometría. */
    private static final float PUFF = 0.004f;
    /** La cara se repinta aún más fuera, o la piel nueva la tapaba. */
    private static final float FACE_PUFF = 0.007f;

    private static final Map<GeoBone, List<GeoCube>> ORIGINALS = new IdentityHashMap<>();
    /** Los mismos cubos a medio camino, pero con las coordenadas de textura del DESTINO, por hueso anfitrión. */
    private static final Map<GeoBone, List<GeoCube>> OVERLAY = new IdentityHashMap<>();
    /** La cabeza a medio camino con sus texturas de siempre, un poco por fuera de la piel nueva: ahí se vuelve a pintar la cara. */
    private static final Map<GeoBone, List<GeoCube>> FACE = new IdentityHashMap<>();

    /** Cubo con sus vértices ya girados (espacio del modelo en reposo). */
    private record Solid(GeoBone bone, List<GeoQuad> quads, Vector3f center) {}

    /**
     * @param shown    modelo que se va a pintar
     * @param target   modelo de la forma de destino, o null para dejar el modelo como es
     * @param p        avance 0..1
     * @param withHead false con un casco real puesto: la cabeza no se toca (sus huesos van ocultos)
     */
    public static void apply(BakedGeoModel shown, @Nullable BakedGeoModel target, float p, boolean withHead) {
        restore(shown);
        OVERLAY.clear();
        FACE.clear();
        if (target == null || target == shown || p <= 0f) return;
        if (withHead) morph(shown, target, p, "head", "head", PAIR_REACH);
        morph(shown, target, p, "armorBody", "torso", BODY_PAIR_REACH);
        for (String limb : new String[]{"right_arm", "left_arm", "right_leg", "left_leg"}) {
            morph(shown, target, p, limb, limb, BODY_PAIR_REACH);
        }
        shown.getBone(TAIL).ifPresent(bone -> retexture(bone, target));
    }

    /** La cola conserva su geometría y sus huesos; la piel nueva toma las coordenadas del hueso del mismo nombre. */
    private static void retexture(GeoBone bone, BakedGeoModel target) {
        GeoBone goal = target.getBone(bone.getName()).orElse(null);
        if (goal != null) {
            List<GeoCube> goals = ORIGINALS.getOrDefault(goal, goal.getCubes());
            List<GeoCube> dyed = new ArrayList<>();
            for (int i = 0; i < Math.min(goals.size(), bone.getCubes().size()); i++) {
                dyed.add(puffed(reskinned(bone.getCubes().get(i), goals.get(i)), PUFF));
            }
            OVERLAY.put(bone, dyed);
        }
        for (GeoBone child : bone.getChildBones()) retexture(child, target);
    }

    /** El cubo {@code shape} con las coordenadas de textura de {@code skin}. */
    private static GeoCube reskinned(GeoCube shape, GeoCube skin) {
        GeoQuad[] quads = new GeoQuad[shape.quads().length];
        for (int q = 0; q < quads.length; q++) {
            GeoQuad from = shape.quads()[q];
            if (from == null) continue;
            GeoQuad look = q < skin.quads().length && skin.quads()[q] != null ? skin.quads()[q] : from;
            GeoVertex[] vertices = new GeoVertex[from.vertices().length];
            for (int i = 0; i < vertices.length; i++) {
                vertices[i] = new GeoVertex(from.vertices()[i].position(), look.vertices()[i].texU(), look.vertices()[i].texV());
            }
            quads[q] = new GeoQuad(vertices, from.normal(), from.direction());
        }
        return new GeoCube(quads, shape.pivot(), shape.rotation(), shape.size(), shape.inflate(), shape.mirror());
    }

    private static void morph(BakedGeoModel shown, BakedGeoModel target, float p, String rootName, String hostName, float reach) {
        GeoBone root = shown.getBone(rootName).orElse(null);
        GeoBone host = shown.getBone(hostName).orElse(null);
        GeoBone goalRoot = target.getBone(rootName).orElse(null);
        if (root == null || host == null || goalRoot == null) return;

        List<Solid> from = new ArrayList<>(), to = new ArrayList<>();
        collect(root, root, from);
        collect(goalRoot, goalRoot, to);
        if (from.isEmpty() && to.isEmpty()) return;

        int[] pair = pair(from, to, reach);
        List<GeoCube> out = new ArrayList<>(), dyed = new ArrayList<>();
        boolean[] used = new boolean[from.size()];
        // Primero los que existen en los dos cuerpos: se interpolan. De ellos cuelgan los que brotan o se encogen.
        List<Anchor> grown = new ArrayList<>(), shrunk = new ArrayList<>();
        for (int i = 0; i < to.size(); i++) {
            if (pair[i] < 0) continue;
            used[pair[i]] = true;
            Solid old = from.get(pair[i]), goal = to.get(i);
            GeoCube now = blend(old.quads(), goal.quads(), p, false);
            out.add(now);
            dyed.add(puffed(blend(old.quads(), goal.quads(), p, true), PUFF));
            grown.add(new Anchor(points(goal.quads()), points(java.util.Arrays.asList(now.quads())), 0));
            shrunk.add(new Anchor(points(old.quads()), points(java.util.Arrays.asList(now.quads())), 0));
        }
        List<Solid> fresh = new ArrayList<>(), gone = new ArrayList<>();
        for (int i = 0; i < to.size(); i++) if (pair[i] < 0) fresh.add(to.get(i));
        for (int i = 0; i < from.size(); i++) if (!used[i]) gone.add(from.get(i));
        sprout(fresh, grown, from, p, out, dyed);
        sprout(gone, shrunk, from, 1f - p, out, null);

        // Se guardan y vacían los huesos de origen; el resultado va entero al hueso anfitrión.
        for (Solid solid : from) save(solid.bone()).clear();
        save(host).clear();
        host.getCubes().addAll(out);
        OVERLAY.put(host, dyed);
        if (hostName.equals("head")) {
            List<GeoCube> face = new ArrayList<>();
            for (GeoCube cube : out) face.add(puffed(cube, FACE_PUFF));
            FACE.put(host, face);
        }
    }

    /** Los cubos de una parte, con el giro de los huesos que cuelgan de su raíz ya aplicado. La cola va aparte. */
    private static void collect(GeoBone bone, GeoBone root, List<Solid> out) {
        String name = bone.getName();
        if (name.equals(TAIL) || (bone != root && name.equals("head"))
                || com.hmc.zenkai.feature.race.layer.GeoLayerArmorModel.underArmor(name)) return;
        for (GeoCube cube : ORIGINALS.getOrDefault(bone, bone.getCubes())) out.add(solid(bone, root, cube));
        for (GeoBone child : bone.getChildBones()) collect(child, root, out);
    }

    private static Solid solid(GeoBone bone, GeoBone root, GeoCube cube) {
        // Giro del cubo alrededor de su pivote y después el de los huesos entre él y la raíz de la parte, como lo aplica GeckoLib.
        Matrix4f m = new Matrix4f();
        List<GeoBone> chain = new ArrayList<>();
        for (GeoBone b = bone; b != null && b != root; b = b.getParent()) chain.add(0, b);
        for (GeoBone b : chain) {
            var rest = b.getInitialSnapshot();
            m.translate(b.getPivotX() / 16f, b.getPivotY() / 16f, b.getPivotZ() / 16f)
                    .rotateZ(rest.getRotZ()).rotateY(rest.getRotY()).rotateX(rest.getRotX())
                    .translate(-b.getPivotX() / 16f, -b.getPivotY() / 16f, -b.getPivotZ() / 16f);
        }
        Vec3 pivot = cube.pivot(), rot = cube.rotation();
        m.translate((float) pivot.x / 16f, (float) pivot.y / 16f, (float) pivot.z / 16f)
                .rotateZ((float) rot.z).rotateY((float) rot.y).rotateX((float) rot.x)
                .translate((float) -pivot.x / 16f, (float) -pivot.y / 16f, (float) -pivot.z / 16f);

        List<GeoQuad> quads = new ArrayList<>();
        Vector3f center = new Vector3f();
        int n = 0;
        for (GeoQuad quad : cube.quads()) {
            if (quad == null) {
                quads.add(null);
                continue;
            }
            GeoVertex[] vertices = new GeoVertex[quad.vertices().length];
            for (int i = 0; i < vertices.length; i++) {
                GeoVertex v = quad.vertices()[i];
                Vector3f at = m.transformPosition(new Vector3f(v.position()));
                vertices[i] = new GeoVertex(at, v.texU(), v.texV());
                center.add(at);
                n++;
            }
            quads.add(new GeoQuad(vertices, m.transformDirection(new Vector3f(quad.normal())).normalize(), quad.direction()));
        }
        if (n > 0) center.div(n);
        return new Solid(bone, quads, center);
    }

    /** Para cada cubo del destino, el índice de su pareja en el viejo (-1 si no tiene): los pares más cercanos primero. */
    private static int[] pair(List<Solid> from, List<Solid> to, float reach) {
        int[] out = new int[to.size()];
        java.util.Arrays.fill(out, -1);
        boolean[] taken = new boolean[from.size()];
        while (true) {
            int bestTo = -1, bestFrom = -1;
            float best = reach;
            for (int i = 0; i < to.size(); i++) {
                if (out[i] >= 0) continue;
                for (int j = 0; j < from.size(); j++) {
                    if (taken[j] || from.get(j).center().x * to.get(i).center().x < -0.001f) continue;
                    float d = from.get(j).center().distance(to.get(i).center());
                    if (d < best) {
                        best = d;
                        bestTo = i;
                        bestFrom = j;
                    }
                }
            }
            if (bestTo < 0) return out;
            out[bestTo] = bestFrom;
            taken[bestFrom] = true;
        }
    }

    /** Un cubo ya resuelto del que puede colgar otro: sus vértices en reposo, dónde están ahora y su puesto en la cadena. */
    private record Anchor(List<Vector3f> rest, List<Vector3f> now, int depth) {
        /** Cuánto se ha movido lo que está pegado a este cubo por {@code v}: lo que se han movido sus vértices más cercanos. */
        Vector3f drift(Vector3f v) {
            Integer[] order = new Integer[rest.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(i -> rest.get(i).distanceSquared(v)));
            Vector3f sum = new Vector3f();
            int n = Math.min(6, order.length);
            for (int i = 0; i < n; i++) sum.add(new Vector3f(now.get(order[i])).sub(rest.get(order[i])));
            return n == 0 ? sum : sum.div(n);
        }

        float distance(Vector3f v) {
            float best = Float.MAX_VALUE;
            for (Vector3f at : rest) best = Math.min(best, at.distance(v));
            return best;
        }
    }

    private static List<Vector3f> points(List<GeoQuad> quads) {
        List<Vector3f> out = new ArrayList<>();
        for (GeoQuad quad : quads) {
            if (quad != null) for (GeoVertex v : quad.vertices()) out.add(v.position());
        }
        return out;
    }

    /**
     * El mismo cubo un pelo más grande, para que la piel nueva gane a las capas de tinte que ya hay debajo. Cada cara se empuja por su
     * propia normal (y se estira lo mismo en su plano, para no abrir las aristas): por los ejes del mundo, una pieza inclinada unos 45°
     * no se separaba nada y asomaba la piel vieja (cuernos negros en la tercera forma, 2026-12-27).
     */
    private static GeoCube puffed(GeoCube source, float amount) {
        Vector3f center = centerOf(points(java.util.Arrays.asList(source.quads())));
        GeoQuad[] quads = new GeoQuad[source.quads().length];
        for (int q = 0; q < quads.length; q++) {
            GeoQuad from = source.quads()[q];
            if (from == null) continue;
            GeoVertex[] old = from.vertices();
            Vector3f middle = centerOf(points(List.of(from)));
            Vector3f push = new Vector3f(old[2].position()).sub(old[0].position())
                    .cross(new Vector3f(old[3].position()).sub(old[1].position()));
            if (push.lengthSquared() < 1.0e-12f) push.set(from.normal());
            push.normalize(amount);
            if (push.dot(new Vector3f(middle).sub(center)) < 0f) push.negate();
            GeoVertex[] vertices = new GeoVertex[old.length];
            for (int i = 0; i < vertices.length; i++) {
                Vector3f side = new Vector3f(old[i].position()).sub(middle);
                if (side.lengthSquared() > 1.0e-12f) side.normalize(amount * 1.42f);
                vertices[i] = new GeoVertex(new Vector3f(old[i].position()).add(side).add(push), old[i].texU(), old[i].texV());
            }
            quads[q] = new GeoQuad(vertices, from.normal(), from.direction());
        }
        return new GeoCube(quads, source.pivot(), source.rotation(), source.size(), source.inflate(), source.mirror());
    }

    /**
     * Cubos que solo existen en un cuerpo (tramos nuevos de cuerno, púas): salen del extremo del que tienen al lado y lo siguen,
     * uno detrás de otro, sin trozos sueltos. {@code amount} 0 = nada, 1 = entero.
     */
    private static void sprout(List<Solid> pending, List<Anchor> anchors, List<Solid> skins, float amount, List<GeoCube> out,
                               @Nullable List<GeoCube> dyed) {
        List<Solid> left = new ArrayList<>(pending);
        while (!left.isEmpty()) {
            Solid next = null;
            Anchor parent = null;
            float best = ATTACH_REACH;
            for (Solid s : left) {
                for (Anchor a : anchors) {
                    float d = a.distance(s.center());
                    if (d < best) {
                        best = d;
                        next = s;
                        parent = a;
                    }
                }
            }
            if (next == null) {   // sin vecino: empieza una cadena nueva por el cubo más pegado al centro del cuerpo
                for (Solid s : left) if (next == null || Math.abs(s.center().x) < Math.abs(next.center().x)) next = s;
            }
            left.remove(next);
            int depth = parent == null ? 0 : parent.depth() + 1;
            float delay = Math.min(0.6f, depth * STAGGER);
            float g = Math.max(0f, Math.min(1f, (amount - delay) / (1f - delay)));
            Vector3f toward = parent != null ? centerOf(parent.rest()) : new Vector3f(0f, next.center().y, next.center().z);
            Vector3f joint = joint(next, toward);
            // La junta viaja con los vértices de su soporte aunque este gire o esté a medio crecer: sin puntas sueltas.
            Vector3f shift = parent != null ? parent.drift(joint) : new Vector3f();
            GeoCube grown = scaled(nearestSkin(skins, next), next.quads(), joint, shift, g);
            anchors.add(new Anchor(points(next.quads()), points(java.util.Arrays.asList(grown.quads())), depth));
            if (g <= 0.01f) continue;
            out.add(grown);
            if (dyed != null) dyed.add(puffed(scaled(next.quads(), next.quads(), joint, shift, g), PUFF));
        }
    }

    private static Vector3f centerOf(List<Vector3f> points) {
        Vector3f sum = new Vector3f();
        for (Vector3f v : points) sum.add(v);
        return points.isEmpty() ? sum : sum.div(points.size());
    }

    /** Extremo del cubo que mira hacia {@code toward}: la media de su mitad de vértices más cercana. */
    private static Vector3f joint(Solid s, Vector3f toward) {
        List<Vector3f> points = new ArrayList<>();
        for (GeoQuad quad : s.quads()) {
            if (quad != null) for (GeoVertex v : quad.vertices()) points.add(v.position());
        }
        points.sort(java.util.Comparator.comparingDouble(v -> v.distanceSquared(toward)));
        int half = Math.max(1, points.size() / 2);
        Vector3f sum = new Vector3f();
        for (int i = 0; i < half; i++) sum.add(points.get(i));
        return sum.div(half);
    }

    /** Textura prestada del cubo más cercano del cuerpo que se ve (o la suya, si ese cuerpo no tiene rasgos). */
    private static List<GeoQuad> nearestSkin(List<Solid> solids, Solid to) {
        Solid best = null;
        for (Solid s : solids) {
            if (best == null || s.center().distance(to.center()) < best.center().distance(to.center())) best = s;
        }
        return best == null ? to.quads() : best.quads();
    }

    /** El cubo crecido desde {@code joint} en la fracción {@code g}, desplazado lo que se ha movido su soporte. */
    private static GeoCube scaled(List<GeoQuad> skin, List<GeoQuad> shape, Vector3f joint, Vector3f shift, float g) {
        GeoQuad[] quads = new GeoQuad[shape.size()];
        for (int q = 0; q < quads.length; q++) {
            GeoQuad to = shape.get(q);
            GeoQuad look = q < skin.size() && skin.get(q) != null ? skin.get(q) : to;
            if (to == null || look == null) continue;
            GeoVertex[] vertices = new GeoVertex[to.vertices().length];
            for (int i = 0; i < vertices.length; i++) {
                Vector3f at = new Vector3f(to.vertices()[i].position()).sub(joint).mul(g).add(joint).add(shift);
                vertices[i] = new GeoVertex(at, look.vertices()[i].texU(), look.vertices()[i].texV());
            }
            quads[q] = new GeoQuad(vertices, new Vector3f(to.normal()), to.direction());
        }
        return cube(quads);
    }

    /** Cubo a medio camino entre dos, con las coordenadas de textura del viejo. */
    private static GeoCube blend(List<GeoQuad> skin, List<GeoQuad> goal, float p, boolean goalSkin) {
        GeoQuad[] quads = new GeoQuad[goal.size()];
        for (int q = 0; q < quads.length; q++) {
            GeoQuad to = goal.get(q);
            GeoQuad look = q < skin.size() && skin.get(q) != null ? skin.get(q) : to;
            if (to == null || look == null) continue;
            GeoVertex[] vertices = new GeoVertex[to.vertices().length];
            for (int i = 0; i < vertices.length; i++) {
                GeoVertex from = look.vertices()[i];
                GeoVertex uv = goalSkin ? to.vertices()[i] : from;
                vertices[i] = new GeoVertex(new Vector3f(from.position()).lerp(to.vertices()[i].position(), p), uv.texU(), uv.texV());
            }
            Vector3f normal = new Vector3f(look.normal()).lerp(to.normal(), p);
            if (normal.lengthSquared() < 1.0e-6f) normal.set(to.normal());
            quads[q] = new GeoQuad(vertices, normal.normalize(), to.direction());
        }
        return cube(quads);
    }

    private static GeoCube cube(GeoQuad[] quads) {
        return new GeoCube(quads, Vec3.ZERO, Vec3.ZERO, new Vec3(1, 1, 1), 0, false);
    }

    /**
     * Deja el modelo con SOLO la piel de destino ({@code face} false) o la cabeza donde repintar la cara ({@code face} true), para
     * pintar encima. Después hay que llamar a {@link #hideOverlay}. Devuelve false si no hay transición.
     */
    public static boolean showOverlay(BakedGeoModel model, boolean face, List<List<GeoCube>> backup) {
        Map<GeoBone, List<GeoCube>> layer = face ? FACE : OVERLAY;
        if (layer.isEmpty()) return false;
        for (GeoBone top : model.topLevelBones()) swap(top, backup, layer);
        return true;
    }

    public static void hideOverlay(BakedGeoModel model, List<List<GeoCube>> backup) {
        var saved = backup.iterator();
        for (GeoBone top : model.topLevelBones()) swapBack(top, saved);
    }

    private static void swap(GeoBone bone, List<List<GeoCube>> backup, Map<GeoBone, List<GeoCube>> layer) {
        backup.add(new ArrayList<>(bone.getCubes()));
        bone.getCubes().clear();
        bone.getCubes().addAll(layer.getOrDefault(bone, List.of()));
        for (GeoBone child : bone.getChildBones()) swap(child, backup, layer);
    }

    private static void swapBack(GeoBone bone, java.util.Iterator<List<GeoCube>> saved) {
        bone.getCubes().clear();
        bone.getCubes().addAll(saved.next());
        for (GeoBone child : bone.getChildBones()) swapBack(child, saved);
    }

    private static List<GeoCube> save(GeoBone bone) {
        ORIGINALS.computeIfAbsent(bone, b -> new ArrayList<>(b.getCubes()));
        return bone.getCubes();
    }

    private static void restore(BakedGeoModel model) {
        for (GeoBone top : model.topLevelBones()) restore(top);
    }

    private static void restore(GeoBone bone) {
        List<GeoCube> saved = ORIGINALS.remove(bone);
        if (saved != null) {
            bone.getCubes().clear();
            bone.getCubes().addAll(saved);
        }
        for (GeoBone child : bone.getChildBones()) restore(child);
    }
}
