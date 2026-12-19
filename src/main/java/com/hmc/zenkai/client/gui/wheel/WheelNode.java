package com.hmc.zenkai.client.gui.wheel;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Nodo del menú radial. El árbol es RECURSIVO y genérico: la rueda no sabe qué es una forma o un kaioken. Cada
 * categoría se abre como un anillo propio que sustituye al anterior (nunca subdivide el gajo del padre, que era lo
 * que dejaba las formas en rayas ilegibles).
 *
 * @param kind    lo que se manda al servidor si es hoja
 * @param value   carga útil en texto (id de forma, de interruptor, modo de paso...)
 * @param label   nombre corto, el que se pinta en el gajo y como título del centro
 * @param detail  segunda línea del centro (forma elegida, estado, por qué no se puede)
 * @param color   color propio (aura de la forma, color del grupo)
 * @param enabled false = se dibuja apagado y no responde; los huecos de la raíz nunca desaparecen
 * @param active  es el estado actual del jugador: se marca en dorado
 * @param icon    icono del gajo; null = solo texto
 * @param state   interruptor encendido/apagado (palomita o caja hueca); null = sin marca
 * @param group   clave de traducción del grupo dentro del anillo (formas); null = sin grupos
 */
public record WheelNode(Kind kind, String value, Component label, Component detail, int color,
                        boolean enabled, boolean active, @Nullable WheelIcon icon, @Nullable Boolean state,
                        @Nullable String group, List<WheelNode> children) {

    public enum Kind { CATEGORY, FORM, KAIOKEN, TOGGLE, STEP, DESCEND, TAIL_MODE, POSE }

    public boolean isCategory() { return kind == Kind.CATEGORY; }

    public static WheelNode category(Component label, Component detail, int color, @Nullable WheelIcon icon,
                                     List<WheelNode> children) {
        return new WheelNode(Kind.CATEGORY, "", label, detail, color, !children.isEmpty(), false, icon, null, null,
                List.copyOf(children));
    }

    public static WheelNode leaf(Kind kind, String value, Component label, Component detail, int color,
                                 boolean enabled, boolean active, @Nullable WheelIcon icon,
                                 @Nullable Boolean state) {
        return new WheelNode(kind, value, label, detail, color, enabled, active, icon, state, null, List.of());
    }

    public WheelNode inGroup(String key) {
        return new WheelNode(kind, value, label, detail, color, enabled, active, icon, state, key, children);
    }
}
