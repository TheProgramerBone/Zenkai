package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.network.MasterServicePacket;
import com.hmc.zenkai.network.OpenMasterPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Set;

/** El «¿seguro?» de los servicios que pesan: qué hace, entero, y si no tiene vuelta atrás. */
class ServiceConfirmScreen extends MasterSubScreen {

    /** Los que no se deshacen. */
    private static final Set<String> IRREVERSIBLE = Set.of("mark", "divine_water");

    private final String masterId;
    private final int entityId;
    private final OpenMasterPayload.ServiceEntry entry;

    ServiceConfirmScreen(MasterScreen parent, String masterId, int entityId, OpenMasterPayload.ServiceEntry entry) {
        super(parent, entry.label());
        this.masterId = masterId;
        this.entityId = entityId;
        this.entry = entry;
    }

    @Override protected Component acceptLabel() { return Component.translatable("screen.zenkai.master.choice.accept"); }

    @Override protected void accept() {
        PacketDistributor.sendToServer(new MasterServicePacket(masterId, entityId, entry.id()));
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY) {
        int x = listLeft(), y = contentTop() + 4, w = areaRight() - listLeft();
        for (FormattedCharSequence line : font.split(entry.desc(), w)) {
            g.drawString(font, line, x, y, ZenkaiPalette.TEXT, true);
            y += 11;
        }
        if (IRREVERSIBLE.contains(entry.id())) {
            y += 6;
            for (FormattedCharSequence line : font.split(Component.translatable("screen.zenkai.master.choice.irreversible"), w)) {
                g.drawString(font, line, x, y, ZenkaiPalette.DENIED, true);
                y += 11;
            }
        }
    }
}
