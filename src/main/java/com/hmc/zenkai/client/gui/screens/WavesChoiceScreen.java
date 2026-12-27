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

    private int rowTop(int i) { return contentTop() + 2 + i * (ROW_H + ROW_GAP); }

    private int rowAt(double mx, double my) {
        if (mx < listLeft() - 2 || mx >= areaRight()) return -1;
        for (int i = 0; i < LEVELS.length; i++) if (my >= rowTop(i) && my < rowTop(i) + ROW_H) return i;
        return -1;
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY) {
        int x = listLeft(), w = areaRight() - listLeft(), over = rowAt(mouseX, mouseY);
        for (int i = 0; i < LEVELS.length; i++) {
            ShadowWaves.Level l = LEVELS[i];
            int y = rowTop(i);
            MasterScreen.frame(g, x - 2, y, w + 2, ROW_H, i == selected ? ZenkaiPalette.MASTER_BORDER_MID : ZenkaiPalette.MASTER_DIALOG_PANEL,
                    i == selected ? ZenkaiPalette.GOLD : ZenkaiPalette.MASTER_BORDER_IN);
            if (over == i) g.fill(x - 1, y + 1, x + w - 1, y + ROW_H - 1, ZenkaiPalette.HOVER_VEIL);
            PanelText.onDark(g, font, Component.translatable("screen.zenkai.waves.level." + l.id()), x + 5, y + 6, ZenkaiPalette.TEXT);
            if (mindClaimed >= 0) {
                boolean done = (mindClaimed & 1 << l.ordinal()) != 0;
                PanelText.rightOnDark(g, font, done ? Component.translatable("screen.zenkai.waves.claimed")
                                : Component.translatable("screen.zenkai.waves.first_time", ZenkaiNumbers.screen((long) l.mind)),
                        x + w - 7, y + 6, done ? ZenkaiPalette.TEXT_DIM : ZenkaiPalette.VALUE);
            }
            PanelText.onDark(g, font, PanelText.fit(font, Component.translatable("screen.zenkai.waves.power",
                    ZenkaiNumbers.percent(l.scale)), w - 12), x + 5, y + 17, ZenkaiPalette.TEXT_DIM);
        }
        int y = rowTop(LEVELS.length) + 3;
        for (FormattedCharSequence line : font.split(Component.translatable("screen.zenkai.waves.rules"), w)) {
            if (y + 9 > buttonsTop() - 26) break;
            g.drawString(font, line, x, y, ZenkaiPalette.TEXT_DIM, true);
            y += 10;
        }
        int foot = buttonsTop() - 24;
        PanelText.onDark(g, font, Component.translatable("screen.zenkai.training.potential"), x, foot, ZenkaiPalette.TEXT_DIM);
        PanelText.rightOnDark(g, font, tp(potential), areaRight() - 2, foot, ZenkaiPalette.VALUE);
        PanelText.onDark(g, font, Component.translatable("screen.zenkai.training.record"), x, foot + 11, ZenkaiPalette.TEXT_DIM);
        PanelText.rightOnDark(g, font, tp(record), areaRight() - 2, foot + 11, ZenkaiPalette.TEXT);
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
