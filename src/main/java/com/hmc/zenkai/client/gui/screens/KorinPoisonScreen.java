package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.feature.master.scene.KorinPulsePacket;
import com.hmc.zenkai.feature.master.scene.KorinPulses;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * El veneno del Agua Ultra Divina: un anillo se cierra y hay que pulsar (clic o espacio) mientras cruza las franjas, que son
 * exactamente lo que cuenta: la de fuera y dentro «bien» (1 latido), la del centro «perfecto» (2). El mundo se sigue viendo en
 * tercera persona, con los bordes cada vez más oscuros. Manda cada resultado; quien decide es el servidor.
 */
public class KorinPoisonScreen extends Screen {

    private static final int TARGET = 30, START = 70;

    private final int entityId;
    private final KorinPulses pulses;
    private int age, next, fails, score, flash, last;
    private float partial;
    private CameraType previous;

    public KorinPoisonScreen(int entityId, long seed) {
        super(Component.translatable("screen.zenkai.korin.poison"));
        this.entityId = entityId;
        this.pulses = new KorinPulses(seed);
    }

    @Override public boolean isPauseScreen() { return false; }

    /** Desde atrás, para verse aguantando el veneno con Korin delante; al salir vuelve la cámara que hubiera. */
    @Override
    protected void init() {
        if (previous == null) previous = minecraft.options.getCameraType();
        minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    @Override
    public void removed() {
        if (previous != null) minecraft.options.setCameraType(previous);
    }

    @Override
    public void tick() {
        age++;
        if (flash > 0) flash--;
        if (next < KorinPulses.COUNT && age > pulses.beat(next) + KorinPulses.GOOD) resolve(0);
    }

    private void press() {
        if (next >= KorinPulses.COUNT) return;
        // Con la fracción de tick del último fotograma: cuenta lo que se ve, no el tick anterior.
        float off = age + partial - pulses.beat(next);
        // Antes de que asome el anillo no cuenta; una vez a la vista, pulsar a destiempo lo pierde.
        if (off < -pulses.lead(next, score)) return;
        float miss = Math.abs(off);
        resolve(miss <= KorinPulses.PERFECT ? 2 : miss <= KorinPulses.GOOD ? 1 : 0);
    }

    private void resolve(int quality) {
        PacketDistributor.sendToServer(new KorinPulsePacket(entityId, next, quality));
        next++;
        score += quality;
        if (quality == 0) fails++;
        last = quality;
        flash = 12;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(
                quality > 0 ? SoundEvents.WARDEN_HEARTBEAT : SoundEvents.PLAYER_HURT, quality == 2 ? 1.8f : quality == 1 ? 1.3f : 0.7f, 0.8f));
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        press();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            press();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    /** Salir a mano es rendirse; cuando la cierra el servidor no pasa por aquí. */
    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new KorinPulsePacket(entityId, -1, 0));
        super.onClose();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int band = Math.min(width, height) / 4 + fails * 12;
        int alpha = Math.min(0xE0, 0x70 + fails * 0x30 + next * 2);
        int solid = alpha << 24 | 0x1A0526, clear = 0x001A0526;
        g.fillGradient(0, 0, width, band, solid, clear);
        g.fillGradient(0, height - band, width, height, clear, solid);
        // Los lados, por franjas: fillGradient solo degrada en vertical.
        for (int i = 0; i < band; i += 3) {
            int c = (alpha * (band - i) / band) << 24 | 0x1A0526;
            g.fill(i, 0, i + 3, height, c);
            g.fill(width - i - 3, 0, width - i, height, c);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        partial = partialTick;
        // Abajo, para no tapar al personaje.
        int cx = width / 2, cy = height - START - 24;
        int shown = Math.min(next, KorinPulses.COUNT - 1);
        float perTick = (START - TARGET) / pulses.lead(shown, score);
        band(g, cx, cy, TARGET - KorinPulses.GOOD * perTick, TARGET + KorinPulses.GOOD * perTick, 0x6046B84A);
        band(g, cx, cy, TARGET - KorinPulses.PERFECT * perTick, TARGET + KorinPulses.PERFECT * perTick, 0xA0FFC94A);
        if (next < KorinPulses.COUNT) {
            float left = pulses.beat(next) - age - partialTick;
            if (left <= pulses.lead(next, score)) {
                float r = Math.max(4, TARGET + left * perTick);
                band(g, cx, cy, r - 1, r + 1, ZenkaiPalette.TEXT);
            }
        }
        if (flash > 0) {
            Component grade = Component.translatable(last == 2 ? "screen.zenkai.korin.poison.perfect"
                    : last == 1 ? "screen.zenkai.korin.poison.good" : "screen.zenkai.korin.poison.miss");
            g.drawCenteredString(font, grade, cx, cy - 4, last == 2 ? ZenkaiPalette.GOLD : last == 1 ? 0xFF6FE05A : 0xFFFF5040);
        }
        g.drawCenteredString(font, Component.translatable("screen.zenkai.korin.poison.hint"), cx, cy - START - 12, ZenkaiPalette.TEXT);
        g.drawCenteredString(font, Component.translatable("screen.zenkai.korin.poison.count",
                ZenkaiNumbers.screen((long) Math.min(score, KorinPulses.GOAL)), ZenkaiNumbers.screen((long) KorinPulses.GOAL),
                ZenkaiNumbers.screen((long) Math.max(0, KorinPulses.MAX_FAILS - fails))), cx, cy - START - 24, ZenkaiPalette.GOLD);
    }

    /** Un aro relleno entre dos radios, fila a fila. */
    private static void band(GuiGraphics g, int cx, int cy, float inner, float outer, int color) {
        for (int dy = -(int) outer; dy <= (int) outer; dy++) {
            float row = dy + 0.5f;
            if (Math.abs(row) >= outer) continue;
            int xo = Math.round((float) Math.sqrt(outer * outer - row * row));
            int xi = Math.abs(row) < inner ? Math.round((float) Math.sqrt(inner * inner - row * row)) : 0;
            g.fill(cx - xo, cy + dy, cx - xi, cy + dy + 1, color);
            g.fill(cx + xi, cy + dy, cx + xo, cy + dy + 1, color);
        }
    }
}
