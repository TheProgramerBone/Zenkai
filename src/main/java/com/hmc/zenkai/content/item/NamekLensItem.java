package com.hmc.zenkai.content.item;

import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Lente de cristal de Namek (0.7.2, tanda de base y supervivencia, §3.8 de pendientes-0.7.0). Es un COMPONENTE, como los
 * circuitos: la lente en blanco sale de la mesa (cristal de Namek + panel de vidrio + circuito básico) y la infusora la
 * convierte en la lente de un tipo de ki con 250 mB de su fluido. El tipo es el TIER de la máquina que la lleva en su
 * ranura (torreta, barrera, balizas) y de la mejora de radar del scouter; las cifras por tier viven en cada máquina.
 *
 * Como el katchin infundido, el tipo va en la clase y no en un componente: cada lente es un ítem propio que se apila solo
 * con las de su tipo. {@code type == null} es la lente en blanco.
 */
public class NamekLensItem extends Item {

    @Nullable private final KiEnergyType type;

    public NamekLensItem(@Nullable KiEnergyType type, Properties props) {
        super(props);
        this.type = type;
    }

    /** Tipo de ki de la lente; null en la lente en blanco. */
    @Nullable public KiEnergyType type() { return type; }

    /** Tipo de la lente de una pila, o null si no es una lente infundida (vacía, en blanco u otro ítem). */
    @Nullable public static KiEnergyType tierOf(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof NamekLensItem lens ? lens.type : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        if (type == null) {
            tooltip.add(Component.translatable("item.zenkai.namek_lens.blank_hint").withStyle(ChatFormatting.GRAY));
            return;
        }
        // Color del tipo en la ETIQUETA (regla de docs/gui/gui-tecnologia.md), el resto en gris.
        tooltip.add(Component.translatable("item.zenkai.namek_lens.tier",
                        Component.translatable(type.langKey()).withStyle(Style.EMPTY.withColor(type.argb() & 0xFFFFFF)))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.zenkai.namek_lens.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
