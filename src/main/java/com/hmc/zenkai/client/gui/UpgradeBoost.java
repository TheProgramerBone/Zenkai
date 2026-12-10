package com.hmc.zenkai.client.gui;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Lo que da AHORA una mejora puesta en su ranura (2026-12-09: tooltip del bonus actual de la tira). Clase común de todas las
 * pantallas de máquina: calcula con las mismas fórmulas y topes que el servidor (en cliente la config de ServerConfig viaja
 * sincronizada y la ranura es la copia del menú), de modo que lo que el jugador lee es lo que la máquina aplica. Cifras por
 * {@link ZenkaiNumbers}. Devuelve una línea gris lista para añadir bajo el nombre del ítem, o vacío si la ranura no da bonus
 * (batería) o está vacía.
 *
 * <p>Los índices son los del HANDLER ({@link KiContainmentChamberBlockEntity#SLOT_TOLERANCE}…, y
 * {@link KiMachineBlockEntity#SLOT_EFFICIENCY}); {@code chamber} = la cámara de contención, cuya velocidad es otra curva
 * (multiplicador compuesto del tope de FE por tick) que el paso por tick de las demás máquinas.
 */
public final class UpgradeBoost {

    private UpgradeBoost() {}

    public static List<Component> lines(int handlerIndex, ItemStack stack, boolean chamber) {
        if (stack.isEmpty()) return List.of();
        int n = stack.getCount();
        Component line;
        switch (handlerIndex) {
            case KiContainmentChamberBlockEntity.SLOT_TOLERANCE -> {
                KiEnergyType lvl = KiContainmentChamberBlockEntity.toleranceLevel(stack);
                if (lvl == null) return List.of();
                line = Component.translatable("screen.zenkai.boost.tolerance", Component.translatable(lvl.langKey()));
            }
            case KiContainmentChamberBlockEntity.SLOT_SPEED -> {
                int used = Math.min(KiContainmentChamberBlockEntity.MAX_SPEED, n);
                double mult = chamber ? Math.pow(ServerConfig.kiChamberSpeedMult(), used)
                        : 1.0 + used * KiMachineBlockEntity.SPEED_PER_UPGRADE;
                line = Component.translatable("screen.zenkai.boost.speed", ZenkaiNumbers.fmt2(mult),
                        ZenkaiNumbers.screen((long) used), ZenkaiNumbers.screen((long) KiContainmentChamberBlockEntity.MAX_SPEED));
            }
            case KiContainmentChamberBlockEntity.SLOT_STORAGE -> {
                int used = Math.min(KiContainmentChamberBlockEntity.MAX_STORAGE, n);
                line = Component.translatable("screen.zenkai.boost.storage",
                        ZenkaiNumbers.fmt2(used * ServerConfig.kiChamberStoragePercent()),
                        ZenkaiNumbers.screen((long) used), ZenkaiNumbers.screen((long) KiContainmentChamberBlockEntity.MAX_STORAGE));
            }
            case KiMachineBlockEntity.SLOT_EFFICIENCY -> {
                if (chamber) return List.of();   // el índice 3 de la cámara es la batería
                int used = Math.min(KiMachineBlockEntity.MAX_EFFICIENCY, n);
                line = Component.translatable("screen.zenkai.boost.efficiency",
                        ZenkaiNumbers.fmt2(used * KiMachineBlockEntity.EFFICIENCY_PER_UPGRADE * 100.0),
                        ZenkaiNumbers.screen((long) used), ZenkaiNumbers.screen((long) KiMachineBlockEntity.MAX_EFFICIENCY));
            }
            default -> { return List.of(); }
        }
        return List.of(line.copy().withStyle(ChatFormatting.AQUA));
    }
}
