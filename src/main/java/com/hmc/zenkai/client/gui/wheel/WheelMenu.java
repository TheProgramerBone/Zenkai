package com.hmc.zenkai.client.gui.wheel;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.PoseClientState;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.event.tick.OverlayMetersSystem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.FormRegistry;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.pose.CombatPose;
import com.hmc.zenkai.feature.race.MajinSatiety;
import com.hmc.zenkai.feature.skills.EndgamePaths;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skills.SkillToggles;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Construye el árbol de la rueda. ÚNICO sitio donde se decide qué aparece y en qué orden.
 * La rueda NO transforma: solo ELIGE.
 *
 * <p>La raíz son huecos fijos, en el mismo orden para cualquiera (se crea memoria muscular): Formas, Kaio-ken, Armas,
 * Posturas, hueco de raza y Habilidades. Lo que no se puede usar sale apagado, no desaparece; el de raza es la excepción:
 * quien no tiene acción propia (Humano, Namekiano) no lo lleva.
 *
 * <p>Las formas van juntas en un solo anillo, agrupadas (Raza, Formas Super, Divina y un grupo por camino); las ocultas en el árbol
 * de transformaciones ({@code hidden_wheel_forms}) no salen. Si no caben, {@link WheelScreen} las pagina.
 */
public final class WheelMenu {
    private WheelMenu() {}

    public static final String KAIOKEN_SKILL = "kaioken";

    private static final String GROUP_RACE = "wheel.zenkai.forms_tier.race";
    private static final String GROUP_SUPER = "wheel.zenkai.forms_tier.super";
    private static final String GROUP_DIVINE = "wheel.zenkai.forms_tier.divine";
    private static final String GROUP_MYSTIC = "wheel.zenkai.forms_tier.mystic";
    private static final String GROUP_UI = "wheel.zenkai.forms_tier.ui";
    private static final String GROUP_UE = "wheel.zenkai.forms_tier.ue";

    /** Ancho (px) a partir del cual un nombre de forma se cambia por sus siglas: lo que cabe en el centro pequeño. */
    private static final int LONG_NAME = 70;

    public static WheelNode build(Player p) {
        List<WheelNode> roots = new ArrayList<>();
        if (p.getData(ZenkaiDataAttachments.PLAYER_STATS.get()).isRaceChosen()) {
            roots.add(formsSlot(p));
            roots.add(kaiokenSlot(p));
            roots.add(weaponsSlot(p));
            // Sobre la nube la postura la pone ella.
            if (!(p.getVehicle() instanceof com.hmc.zenkai.content.entity.misc.AbstractKintounEntity)) roots.add(posesSlot());
            WheelNode race = raceSlot(p);
            if (race != null) roots.add(race);
            roots.add(abilitiesSlot(p));
        }
        return WheelNode.category(Component.empty(), Component.empty(), ZenkaiPalette.TEXT, null, roots);
    }

    private static Component tr(String key, Object... args) { return Component.translatable(key, args); }

    private static int auraColor(FormDef def) {
        return def == null ? ZenkaiPalette.OK : (0xFF000000 | def.auraRgb());
    }

    // ── Formas ───────────────────────────────────────────────────────────────

    private static WheelNode formsSlot(Player p) {
        List<WheelNode> forms = forms(p);
        ResourceLocation selected = FormIds.topDiscipline(p, p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getSelectedForm());
        boolean base = selected == null || FormIds.BASE.equals(selected);
        Component detail = forms.isEmpty() ? tr("wheel.zenkai.none.forms")
                : base ? tr("wheel.zenkai.base") : formName(selected);
        return WheelNode.category(tr("wheel.zenkai.forms"), detail, ZenkaiPalette.OK, WheelIcon.face(), forms);
    }

    /**
     * Las formas utilizables, en orden de grupo. Recorre el ÁRBOL entero (cada hijo, no solo el primero) porque
     * hay hermanas equivalentes (Blue/Rosé) y hay que ofrecer las dos. Solo se enseña lo que ya se tiene: listar lo
     * que falta adelantaría la progresión.
     */
    private static List<WheelNode> forms(Player p) {
        Race race = p.getData(ZenkaiDataAttachments.PLAYER_STATS.get()).getRace();
        ResourceLocation selected = FormIds.topDiscipline(p, p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getSelectedForm());

        List<WheelNode> raceTier = new ArrayList<>();
        List<WheelNode> superTier = new ArrayList<>();
        List<WheelNode> divineTier = new ArrayList<>();

        Deque<ResourceLocation> queue = new ArrayDeque<>();
        ResourceLocation first = FormRegistry.firstFormFor(race);
        if (first != null) queue.add(first);
        // Ikari es raíz fuera de la cadena (como Oozaru) pero SÍ se elige en la rueda: solo aparece si se tiene.
        if (FormRegistry.get(FormIds.IKARI) != null && FormRegistry.isAllowed(race, FormIds.IKARI)) queue.add(FormIds.IKARI);
        Set<ResourceLocation> seen = new HashSet<>();
        while (!queue.isEmpty()) {
            ResourceLocation id = queue.poll();
            if (!seen.add(id)) continue; // corta ciclos de un datapack roto
            // De Disciplina solo sale el grado más alto.
            if (FormAccess.usable(p, id) && id.equals(FormIds.topDiscipline(p, id))) {
                switch (tierOf(FormDef.get(id))) {
                    case DIVINE -> addForm(divineTier, id, selected, GROUP_DIVINE);
                    case SUPER -> addForm(superTier, id, selected, GROUP_SUPER);
                    default -> addForm(raceTier, id, selected, GROUP_RACE);
                }
            }
            for (ResourceLocation child : FormRegistry.childrenOf(id)) {
                FormDef cd = FormDef.get(child);
                if (cd != null && cd.allows(race)) queue.add(child);
            }
        }

        // Caminos, cada uno su grupo: Místico (forma propia, fuera de la cadena) con Bestia, Ultra Instinto y Ultra Ego.
        List<WheelNode> mysticPath = new ArrayList<>();
        ResourceLocation mystic = FormIds.POTENTIAL_UNLOCK;
        if (FormDef.get(mystic) != null && FormAccess.unlocked(p, mystic)) addForm(mysticPath, mystic, selected, GROUP_MYSTIC);
        addEndgameChain(p, FormIds.BEAST, mysticPath, selected, GROUP_MYSTIC);
        List<WheelNode> uiPath = new ArrayList<>();
        addEndgameChain(p, FormIds.ULTRA_INSTINCT_SIGN, uiPath, selected, GROUP_UI);
        List<WheelNode> uePath = new ArrayList<>();
        addEndgameChain(p, FormIds.ULTRA_EGO, uePath, selected, GROUP_UE);

        List<WheelNode> out = new ArrayList<>(raceTier);
        out.addAll(superTier);
        out.addAll(divineTier);
        out.addAll(mysticPath);
        out.addAll(uiPath);
        out.addAll(uePath);
        return out;
    }

    private static void addEndgameChain(Player p, ResourceLocation root, List<WheelNode> out, ResourceLocation selected,
                                        String group) {
        Set<ResourceLocation> seen = new HashSet<>();
        Deque<ResourceLocation> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            ResourceLocation id = queue.poll();
            if (!seen.add(id)) continue;
            if (EndgamePaths.unlocked(p, id)) addForm(out, id, selected, group);
            for (ResourceLocation child : FormRegistry.childrenOf(id)) {
                if (FormDef.get(child) != null) queue.add(child);
            }
        }
    }

    private static void addForm(List<WheelNode> out, ResourceLocation id, ResourceLocation selected, String group) {
        // Oculta por el jugador (clic derecho en el árbol de transformaciones). La seleccionada se ve siempre.
        if (!id.equals(selected) && ClientConfig.wheelFormHidden(id.toString())) return;
        for (WheelNode n : out) if (n.value().equals(id.toString())) return;
        int color = auraColor(FormDef.get(id));
        boolean sel = id.equals(selected);
        out.add(WheelNode.leaf(WheelNode.Kind.FORM, id.toString(), formName(id),
                sel ? tr("wheel.zenkai.selected") : tr(group), color, true, sel,
                WheelIcon.form(FormIds.humanDisciplineIcon(id), color), null).inGroup(group));
    }

    /**
     * Nombre de una forma para la rueda: el completo, o sus siglas si es largo. Primero las propias de la rueda
     * ({@code wheel.zenkai.short.<id>}) y luego las del árbol ({@code form.<ns>.<id>.short}).
     */
    private static Component formName(ResourceLocation id) {
        Component full = tr(FormDef.nameKey(id));
        if (Minecraft.getInstance().font.width(full) <= LONG_NAME) return full;
        for (String key : new String[]{"wheel.zenkai.short." + id.getPath(), FormDef.nameKey(id) + ".short"}) {
            if (I18n.exists(key)) return tr(key);
        }
        return full;
    }

    private enum Tier { RACE, SUPER, DIVINE }

    /**
     * divineTier() manda siempre (energía divina, cruza razas). Si no, descendable() == "Race": es la cadena de la raza
     * (o uno de sus limitadores). Si no es descendable pero ALGÚN antepasado suyo sí lo es, es una continuación por
     * encima de un limitador liberado ("Super Forms": Golden/Black del arcosiano). El resto cae en "Race".
     */
    private static Tier tierOf(FormDef def) {
        if (def == null) return Tier.RACE;
        if (def.divineTier()) return Tier.DIVINE;
        if (def.descendable()) return Tier.RACE;
        ResourceLocation parent = def.parent();
        while (parent != null) {
            FormDef parentDef = FormDef.get(parent);
            if (parentDef == null) return Tier.RACE;
            if (parentDef.descendable()) return Tier.SUPER;
            parent = parentDef.parent();
        }
        return Tier.RACE;
    }

    // ── Kaio-ken, armas, posturas, raza ──────────────────────────────────────

    /** Interruptor del kaioken. El escalón se sube con la tecla de transformar, no aquí: el centro solo lo enseña. */
    private static WheelNode kaiokenSlot(Player p) {
        PlayerFormAttachment fm = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        Component label = tr("wheel.zenkai.kaioken");
        WheelIcon icon = WheelIcon.skill(KAIOKEN_SKILL);
        boolean known = SkillEffects.level(p, KAIOKEN_SKILL) > 0;
        // Sacado de la rueda en «Mis habilidades» (2026-12-09): allí se enciende, junto con el tope.
        if (!known || fm.isKaiokenHiddenInWheel()) {
            return WheelNode.leaf(WheelNode.Kind.KAIOKEN, "", label,
                    tr(known ? "wheel.zenkai.none.kaioken_hidden" : "wheel.zenkai.none.kaioken"),
                    ZenkaiPalette.DENIED, false, false, icon, null);
        }
        boolean on = fm.isKaiokenSwitch();
        KaiokenTier tier = fm.getKaioken();
        Component detail = !on ? tr("wheel.zenkai.off")
                : tier.isOn() ? tr("wheel.zenkai.on_tier", tier.label()) : tr("wheel.zenkai.on");
        return WheelNode.leaf(WheelNode.Kind.KAIOKEN, "", label, detail,
                on ? ZenkaiPalette.OK : ZenkaiPalette.DENIED, true, false, icon, on);
    }

    /** Las armas de ki marcadas para la rueda (se eligen en «Mis habilidades»), encendidas o no. */
    private static WheelNode weaponsSlot(Player p) {
        List<WheelNode> kids = new ArrayList<>();
        for (SkillToggles.Toggle t : SkillToggles.all()) {
            if (!SkillToggles.CAT_KI_WEAPONS.equals(t.category()) || !SkillToggles.inWheel(p, t.id())) continue;
            WheelNode n = toggleNode(p, t.id(), WheelIcon.skill(t.id()));
            if (n != null) kids.add(n);
        }
        return WheelNode.category(tr("wheel.zenkai.weapons"),
                kids.isEmpty() ? tr("wheel.zenkai.none.weapons") : Component.empty(),
                ZenkaiPalette.MAXED, WheelIcon.skill("weapons"), kids);
    }

    /** Posturas: adorno sin coste. La puesta se resalta y volver a pulsarla la quita. */
    private static WheelNode posesSlot() {
        List<WheelNode> kids = new ArrayList<>();
        var me = net.minecraft.client.Minecraft.getInstance().player;
        for (CombatPose pose : CombatPose.values()) {
            if (me == null || !pose.allows(PlayerStatsAttachment.get(me).getRace())) continue;
            boolean on = PoseClientState.local() == pose.ordinal();
            boolean known = pose == CombatPose.GREETING || PlayerStatsAttachment.get(me).getPoses().contains(pose.id());
            Component detail = !known ? (pose.master() != null
                    ? tr("wheel.zenkai.pose.master", tr("entity.zenkai." + pose.master()))
                    : tr("wheel.zenkai.pose." + pose.id()))
                    : on ? tr("wheel.zenkai.selected") : Component.empty();
            kids.add(WheelNode.leaf(WheelNode.Kind.POSE, Integer.toString(pose.ordinal()), tr(pose.langKey()),
                    detail, ZenkaiPalette.MAXED, known, on, null, null));
        }
        return WheelNode.category(tr("wheel.zenkai.poses"), Component.empty(), ZenkaiPalette.MAXED,
                WheelIcon.skill("poses"), kids);
    }

    /**
     * El hueco de la raza. Saiyan con cola: estilo de la cola (capricho cosmético sin coste; si tiene cola o no lo
     * decide Kami). Majin con algún grado: esconder su Saciedad. Arcosiano: "Descender", que vuelve a Base desde una forma de CONTENCIÓN (FormDef.descendable());
     * Golden/Black no lo son a propósito. El resto: null, sin hueco
     * (el usuario lo veía apagado en el Humano sin que sirviera de nada, 2026-12-29).
     */
    private static WheelNode raceSlot(Player p) {
        PlayerStatsAttachment st = p.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        FormDef active = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).activeDef();
        boolean can = active != null && active.descendable();
        // Descender manda si un datapack marca como de contención una forma de otra raza.
        if (!can && st.getRace() == Race.SAIYAN && st.hasTail()) {
            PlayerVisualAttachment vis = p.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get());
            boolean waist = "waist".equals(vis.getTailStyleId());
            return WheelNode.leaf(WheelNode.Kind.TAIL_MODE, "", tr("wheel.zenkai.tail"),
                    tr(waist ? "wheel.zenkai.tail.waist" : "wheel.zenkai.tail.loose"), ZenkaiPalette.GOLD, true, false,
                    WheelIcon.texture(waist ? "tail_waist" : "tail_loose"), null);
        }
        // Majin: esconder o mostrar su grado de Saciedad, a un solo gesto.
        if (!can) {
            WheelNode satiety = toggleNode(p, MajinSatiety.SKILL, nodeIcon("majin_super"));
            if (satiety != null) return satiety;
            if (st.getRace() != Race.ARCOSIAN) return null;
        }
        return WheelNode.leaf(WheelNode.Kind.DESCEND, "", tr("wheel.zenkai.descend"),
                tr(can ? "wheel.zenkai.base" : "wheel.zenkai.none.descend"), ZenkaiPalette.DENIED, can, false,
                WheelIcon.face(), null);
    }

    // ── Habilidades ──────────────────────────────────────────────────────────

    private static WheelNode abilitiesSlot(Player p) {
        List<WheelNode> kids = new ArrayList<>();
        kids.add(stepNode(p));
        for (SkillToggles.Toggle t : SkillToggles.all()) {
            // La Saciedad va en el hueco de la raza.
            if (SkillToggles.CAT_KI_WEAPONS.equals(t.category()) || SkillEffects.QUICK_STEP.equals(t.id())
                    || MajinSatiety.SKILL.equals(t.id())) continue;
            WheelIcon icon;
            if (SkillEffects.ULTRA_INSTINCT.equals(t.id())) icon = nodeIcon("node_ultra_instinct");
            else if (SkillEffects.ULTRA_EGO.equals(t.id())) icon = nodeIcon("node_ultra_ego");
            else if (SkillEffects.NAMEK_GIANT.equals(t.id())) icon = nodeIcon("namek_giant");
            else icon = WheelIcon.skill(t.id());
            WheelNode n = toggleNode(p, t.id(), icon);
            if (n != null) kids.add(n);
        }
        return WheelNode.category(tr("wheel.zenkai.abilities"), Component.empty(), ZenkaiPalette.MAXED,
                WheelIcon.skill("ki_control"), kids);
    }

    private static WheelIcon nodeIcon(String name) {
        return WheelIcon.form(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name), -1);
    }

    /**
     * El doble toque de movimiento, con sus tres modos: Paso Rápido (hay que aprenderlo), dash normal o nada.
     * El icono del hueco es el del modo puesto.
     */
    private static WheelNode stepNode(Player p) {
        SkillToggles.StepMode mode = SkillToggles.stepMode(p);
        boolean knows = SkillToggles.available(p, SkillEffects.QUICK_STEP);
        WheelIcon quick = WheelIcon.skill(SkillEffects.QUICK_STEP);
        WheelIcon normal = WheelIcon.skill("run");
        WheelIcon off = WheelIcon.texture("step_none");
        List<WheelNode> kids = new ArrayList<>();
        kids.add(stepLeaf(SkillToggles.StepMode.QUICK, mode, quick, knows));
        kids.add(stepLeaf(SkillToggles.StepMode.NORMAL, mode, normal, true));
        kids.add(stepLeaf(SkillToggles.StepMode.OFF, mode, off, true));
        WheelIcon current = switch (mode) {
            case QUICK -> quick;
            case NORMAL -> normal;
            case OFF -> off;
        };
        return WheelNode.category(tr("wheel.zenkai.step"), tr(stepKey(mode)), ZenkaiPalette.MAXED, current, kids);
    }

    private static String stepKey(SkillToggles.StepMode m) {
        return "wheel.zenkai.step." + m.name().toLowerCase(Locale.ROOT);
    }

    private static WheelNode stepLeaf(SkillToggles.StepMode m, SkillToggles.StepMode current, WheelIcon icon,
                                      boolean enabled) {
        boolean on = m == current;
        Component detail = !enabled ? tr("wheel.zenkai.none.quick_step")
                : on ? tr("wheel.zenkai.selected") : Component.empty();
        return WheelNode.leaf(WheelNode.Kind.STEP, m.name(), tr(stepKey(m)), detail, ZenkaiPalette.MAXED,
                enabled, on, icon, null);
    }

    private static WheelNode toggleNode(Player p, String id, WheelIcon icon) {
        if (!SkillToggles.available(p, id)) return null;
        // La técnica cuenta como ACTIVA también si su forma está puesta (ver OverlayMetersSystem.uiActive/ueActive).
        ResourceLocation form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
        boolean formImplies = (SkillEffects.ULTRA_INSTINCT.equals(id) && OverlayMetersSystem.isUiForm(form))
                || (SkillEffects.ULTRA_EGO.equals(id) && OverlayMetersSystem.isUeForm(form));
        boolean on = SkillToggles.isOn(p, id) || formImplies;
        return WheelNode.leaf(WheelNode.Kind.TOGGLE, id, tr("skill.zenkai." + id),
                tr(on ? "wheel.zenkai.on" : "wheel.zenkai.off"),
                on ? ZenkaiPalette.OK : ZenkaiPalette.DENIED, true, false, icon, on);
    }
}
