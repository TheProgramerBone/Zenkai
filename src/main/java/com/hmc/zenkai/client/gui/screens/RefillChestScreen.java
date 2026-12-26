package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.network.SaveRefillChestPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Editor de un cofre que se rellena: qué tabla de botín usa, cada cuántos minutos y si es aparte para cada jugador. Herramienta de mapas, como {@link NpcMarkerScreen}. */
public class RefillChestScreen extends Screen {

    private static final int W = 240, TICKS_PER_MINUTE = 1200;

    private final BlockPos pos;
    private String table, minutes;
    private boolean perPlayer;
    private EditBox tableBox, minutesBox;
    private Button save, saveNow;

    public RefillChestScreen(BlockPos pos, String table, long ticks, boolean perPlayer) {
        super(Component.translatable("screen.zenkai.refill_chest"));
        this.pos = pos;
        this.table = table;
        this.perPlayer = perPlayer;
        // El número tal cual y con punto: es un campo que se vuelve a leer, no una cifra para enseñar.
        this.minutes = BigDecimal.valueOf(ticks).divide(BigDecimal.valueOf(TICKS_PER_MINUTE), 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    @Override
    protected void init() {
        int x = (this.width - W) / 2, top = this.height / 2 - 82;
        tableBox = box(x, top + 28, 256, table, "gui.zenkai.refill_chest.table.tip");
        minutesBox = box(x, top + 68, 12, minutes, "gui.zenkai.refill_chest.minutes.tip");
        addRenderableWidget(CycleButton.onOffBuilder(perPlayer).withTooltip(v -> Tooltip.create(Component.translatable("gui.zenkai.refill_chest.personal.tip")))
                .create(x, top + 98, W, 20, Component.translatable("gui.zenkai.refill_chest.personal"), (b, v) -> perPlayer = v));
        saveNow = addRenderableWidget(Button.builder(Component.translatable("gui.zenkai.refill_chest.save_now"), b -> send(true)).bounds(x, top + 122, W, 20).build());
        save = addRenderableWidget(Button.builder(Component.translatable("gui.zenkai.save_only"), b -> send(false)).bounds(x, top + 146, W / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose()).bounds(x + W / 2 + 2, top + 146, W / 2 - 2, 20).build());
        tableBox.setResponder(v -> { table = v; check(); });
        minutesBox.setResponder(v -> { minutes = v; check(); });
        check();
    }

    private EditBox box(int x, int y, int max, String value, String tip) {
        EditBox box = new EditBox(this.font, x, y, W, 20, Component.empty());
        box.setMaxLength(max);
        box.setValue(value);
        box.moveCursorToStart(false);
        box.setTooltip(Tooltip.create(Component.translatable(tip)));
        return addRenderableWidget(box);
    }

    /** Los ticks escritos, o -1 si no es un número mayor que cero. */
    private long ticks() {
        try {
            double m = Double.parseDouble(minutes.trim().replace(',', '.'));
            return m > 0 && Double.isFinite(m) ? Math.max(1, Math.round(m * TICKS_PER_MINUTE)) : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void check() { save.active = saveNow.active = ticks() > 0 && !table.isBlank(); }

    private void send(boolean now) {
        PacketDistributor.sendToServer(new SaveRefillChestPayload(pos, table.trim(), ticks(), perPlayer, now));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        int x = (this.width - W) / 2, top = this.height / 2 - 82;
        g.drawCenteredString(this.font, this.title, this.width / 2, top, 0xFFFFFF);
        g.drawString(this.font, Component.translatable("gui.zenkai.refill_chest.table"), x, top + 17, 0xA0A0A0);
        g.drawString(this.font, Component.translatable("gui.zenkai.refill_chest.minutes"), x, top + 57, 0xA0A0A0);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
