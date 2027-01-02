package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.network.MasterServicePacket;
import com.hmc.zenkai.network.OpenMasterPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Set;

/** El «¿seguro?» de los servicios que pesan: qué hace, entero, y si no tiene vuelta atrás. */
class ServiceConfirmScreen extends MasterSubScreen {

    /** Los que no se deshacen. */
    private static final Set<String> IRREVERSIBLE = Set.of("mark");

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
    protected int contentHeight() { return text(null, 0); }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY) {
        text(g, scrolledTop());
    }

    /** Escribe la explicación desde {@code top} y devuelve cuánto ocupa; sin {@code g} solo mide. */
    private int text(GuiGraphics g, int top) {
        int x = listLeft(), y = top + 4, w = contentRight() - x;
        y = MasterScreen.wrapped(g, font, entry.desc(), x, y, w, ZenkaiPalette.TEXT);
        if (IRREVERSIBLE.contains(entry.id())) {
            y = MasterScreen.wrapped(g, font, Component.translatable("screen.zenkai.master.choice.irreversible"), x, y + 6, w,
                    ZenkaiPalette.DENIED);
        }
        return y - top;
    }
}
