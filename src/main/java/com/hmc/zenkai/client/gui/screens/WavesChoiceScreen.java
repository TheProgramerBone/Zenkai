package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.feature.master.ShadowWavesService;
import com.hmc.zenkai.feature.training.ShadowWaves;
import com.hmc.zenkai.feature.training.TrainingInfoRequestPacket;
import com.hmc.zenkai.network.MasterServicePacket;
import com.hmc.zenkai.network.OpenMasterPayload;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Submenú de Mr. Popo: a qué nivel van las oleadas y qué se gana. */
class WavesChoiceScreen extends MasterSubScreen implements TrainingMinigameScreen {

    private static final int ROW_H = 30, ROW_GAP = 4;
    private static final ShadowWaves.Level[] LEVELS = ShadowWaves.Level.values();

    private final String masterId;
    private final int entityId;
    private int selected = 0;
    private int record = -1, potential = -1;
    /** -1 hasta que responde el servidor. */
    private int mindClaimed = -1;

    WavesChoiceScreen(MasterScreen parent, String masterId, int entityId, OpenMasterPayload.ServiceEntry entry) {
        super(parent, entry.label());
        this.masterId = masterId;
        this.entityId = entityId;
        ask();
    }

    private void ask() {
        record = potential = -1;
        PacketDistributor.sendToServer(new TrainingInfoRequestPacket(TrainingInfoRequestPacket.WAVES, selected, 1f));
    }

    @Override
    public void onTrainingInfoReceived(int record, int potentialTp) {
        this.record = record;
        this.potential = potentialTp;
    }

    @Override
    public void onMindClaimed(int mask) { this.mindClaimed = mask; }

    @Override protected Component acceptLabel() { return Component.translatable("screen.zenkai.training_hub.shadow.start"); }

    @Override
    protected void accept() {
        PacketDistributor.sendToServer(new MasterServicePacket(masterId, entityId, ShadowWavesService.idOf(LEVELS[selected])));
        closing = true;
    }

    /** Al empezar se vuelve al mundo, no a la pantalla de Popo. */
    private boolean closing;

    @Override
    public void onClose() {
        if (closing && minecraft != null) minecraft.setScreen(null);
        else super.onClose();
    }

    /** Una fila partida en líneas: nombre y primera vez arriba, el poder debajo. */
    private record Laid(List<FormattedCharSequence> name, List<FormattedCharSequence> claim, List<FormattedCharSequence> power,
                        int y, int height) {}

    private int innerW() { return contentRight() - listLeft() - 8; }

    /** Las filas, con su Y relativa a la zona desplazable. */
    private List<Laid> lay() {
        List<Laid> out = new ArrayList<>();
        int y = 2;
        for (ShadowWaves.Level l : LEVELS) {
            List<FormattedCharSequence> claim = List.of();
            if (mindClaimed >= 0) {
                claim = font.split(claimed(l) ? Component.translatable("screen.zenkai.waves.claimed")
                        : Component.translatable("screen.zenkai.waves.first_time", ZenkaiNumbers.screen((long) l.mind)), innerW() / 2);
            }
            int claimW = 0;
            for (FormattedCharSequence line : claim) claimW = Math.max(claimW, font.width(line));
            var name = font.split(Component.translatable("screen.zenkai.waves.level." + l.id()),
                    innerW() - (claimW > 0 ? claimW + 6 : 0));
            var power = font.split(Component.translatable("screen.zenkai.waves.power", ZenkaiNumbers.percent(l.scale)), innerW());
            int height = Math.max(ROW_H, (Math.max(name.size(), claim.size()) + power.size()) * MasterScreen.LINE + 10);
            out.add(new Laid(name, claim, power, y, height));
            y += height + ROW_GAP;
        }
        return out;
    }

    private boolean claimed(ShadowWaves.Level l) { return (mindClaimed & 1 << l.ordinal()) != 0; }

    private int rowsEnd(List<Laid> laid) {
        Laid last = laid.get(laid.size() - 1);
        return last.y() + last.height() + ROW_GAP;
    }

    /** Rótulo a la izquierda y cifra a la derecha; si no caben juntos, la cifra baja. Sin {@code g} solo mide. */
    private int pair(GuiGraphics g, Component label, Component value, int y, int color) {
        int x = listLeft(), r = contentRight();
        int next = MasterScreen.wrapped(g, font, label, x, y, r - x, ZenkaiPalette.TEXT_DIM);
        int at = font.width(label) + 8 + font.width(value) <= r - x ? y : next;
        if (g != null) PanelText.rightOnDark(g, font, value, r - 2, at, color);
        return Math.max(next, at + MasterScreen.LINE) + 1;
    }

    private int foot(GuiGraphics g, int y) {
        y = pair(g, Component.translatable("screen.zenkai.training.potential"), tp(potential), y, ZenkaiPalette.VALUE);
        return pair(g, Component.translatable("screen.zenkai.training.record"), tp(record), y, ZenkaiPalette.TEXT);
    }

    private Component rules() { return Component.translatable("screen.zenkai.waves.rules"); }

    @Override
    protected int contentHeight() {
        int y = rowsEnd(lay()) + 3;
        y = MasterScreen.wrapped(null, font, rules(), listLeft(), y, contentRight() - listLeft(), 0);
        return foot(null, y + 3);
    }

    private int rowAt(double mx, double my) {
        if (mx < listLeft() - 2 || mx >= contentRight() + 2 || !inView(my)) return -1;
        List<Laid> laid = lay();
        for (int i = 0; i < laid.size(); i++) {
            int y = scrolledTop() + laid.get(i).y();
            if (my >= y && my < y + laid.get(i).height()) return i;
        }
        return -1;
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY) {
        int x = listLeft(), w = contentRight() - listLeft() + 2, over = rowAt(mouseX, mouseY);
        List<Laid> laid = lay();
        for (int i = 0; i < LEVELS.length; i++) {
            Laid l = laid.get(i);
            int y = scrolledTop() + l.y(), h = l.height();
            MasterScreen.frame(g, x - 2, y, w + 2, h, i == selected ? ZenkaiPalette.MASTER_BORDER_MID : ZenkaiPalette.MASTER_DIALOG_PANEL,
                    i == selected ? ZenkaiPalette.GOLD : ZenkaiPalette.MASTER_BORDER_IN);
            if (over == i) g.fill(x - 1, y + 1, x + w - 1, y + h - 1, ZenkaiPalette.HOVER_VEIL);
            int ty = y + 6;
            for (FormattedCharSequence line : l.name()) {
                g.drawString(font, line, x + 4, ty, ZenkaiPalette.TEXT, true);
                ty += MasterScreen.LINE;
            }
            int cy = y + 6;
            for (FormattedCharSequence line : l.claim()) {
                g.drawString(font, line, contentRight() - 4 - font.width(line), cy,
                        claimed(LEVELS[i]) ? ZenkaiPalette.TEXT_DIM : ZenkaiPalette.VALUE, true);
                cy += MasterScreen.LINE;
            }
            ty = Math.max(ty, cy) + 1;
            for (FormattedCharSequence line : l.power()) {
                g.drawString(font, line, x + 4, ty, ZenkaiPalette.TEXT_DIM, true);
                ty += MasterScreen.LINE;
            }
        }
        int y = scrolledTop() + rowsEnd(laid) + 3;
        y = MasterScreen.wrapped(g, font, rules(), x, y, contentRight() - x, ZenkaiPalette.TEXT_DIM) + 3;
        // El pie va abajo del todo mientras sobre sitio, y tras las reglas cuando no.
        foot(g, Math.max(y, contentTop() + viewH() - foot(null, 0)));
    }

    private static Component tp(int v) {
        return v < 0 ? Component.literal("…") : Component.translatable("screen.zenkai.training.tp", ZenkaiNumbers.screen((long) v));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int row = button == 0 ? rowAt(mouseX, mouseY) : -1;
        if (row >= 0) {
            if (row != selected) {
                selected = row;
                ask();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
