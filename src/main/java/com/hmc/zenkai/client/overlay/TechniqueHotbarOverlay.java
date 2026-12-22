package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.util.ZenkaiNumbers;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.CombatModeClientState;
import com.hmc.zenkai.client.PhysicalIcons;
import com.hmc.zenkai.client.TechniqueIcons;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerTechniques;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiTechnique;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * Overlay del modo combate.
 *
 * DOS BLOQUES CON REGLAS DISTINTAS, y la diferencia es deliberada:
 *
 *  - La BARRA DE TÉCNICAS es colocable: ancla, orientación y desplazamiento libre. Es una lista
 *    de referencia que cada jugador consulta con el rabillo del ojo, y dónde le resulta cómoda
 *    depende de su resolución, de su ratón y de qué otros mods lleve encima.
 *
 *  - La CARGA y el ICONO DE BLOQUEO se quedan clavados bajo la mira. Son información del
 *    instante —cuánto llevas cargado, si estás bloqueando— y se leen sin apartar la vista del
 *    enemigo. Moverlos a una esquina convertiría en un vistazo lo que ahora es visión
 *    periférica, y eso cambia cómo se juega, no solo cómo se ve.
 *
 * El dibujo de las celdas usa slot_hud.png, hermano oscuro del slot.png del menú: mismo marco
 * de 1 px, mismo bisel y mismas esquinas recortadas, pero con fondo translúcido oscuro. El del
 * menú es marrón sobre beige y sobre el mundo se perdería en cuanto el jugador mirase a la
 * arena o al cielo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class TechniqueHotbarOverlay {
    private TechniqueHotbarOverlay() {}

    private static final ResourceLocation ICONS_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");
    private static final ResourceLocation SLOT_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/slots/slot_hud.png");

    private static final int SLOT_ATLAS_W = 60, SLOT_ATLAS_H = 20;
    private static final int ICON_INSET = 2;

    private static final int BLOCK_ICON_U = 3 * 20;
    private static final int BLOCK_ICON_V = 20;

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!CombatModeClientState.isActive()) return;
        if (mc.player == null || mc.options.hideGui) return;

        PlayerStatsAttachment att = PlayerStatsAttachment.get(mc.player);
        if (!att.isRaceChosen()) return;

        GuiGraphics g = e.getGuiGraphics();
        TechniqueHudLayout layout = TechniqueHudLayout.current(g.guiWidth(), g.guiHeight());

        renderBar(g, mc, att, layout, CombatModeClientState.selected());
        renderCharge(g, mc, att);
        renderBlockIcon(g);
    }

    // ── Barra de técnicas ────────────────────────────────────────────────────

    /**
     * Dibuja las nueve celdas. Público y sin depender del estado de combate para que la
     * pantalla de colocación pinte EXACTAMENTE lo mismo que verá en juego: una previsualización
     * aproximada haría que el jugador colocase una cosa y se encontrase otra.
     */
    public static void renderBar(GuiGraphics g, Minecraft mc, PlayerStatsAttachment att,
                                 TechniqueHudLayout layout, int selected) {
        PlayerTechniques tech = att.techniques();
        int inner = TechniqueHudLayout.CELL - ICON_INSET * 2;

        for (int pos = 0; pos < PlayerTechniques.BIND_POSITIONS; pos++) {
            int x = layout.cellX(pos);
            int y = layout.cellY(pos);

            int slotIdx = tech.binding(pos);
            KiTechnique t = tech.slot(slotIdx);
            PhysicalTechnique ph = tech.physicalBinding(pos);
            boolean occupied = (t != null || ph != null);
            boolean sel = (pos == selected);

            // Estado del atlas: 0 vacía, 1 seleccionada, 2 ocupada.
            int u = sel ? TechniqueHudLayout.CELL
                    : occupied ? TechniqueHudLayout.CELL * 2 : 0;
            g.blit(SLOT_TEX, x, y, u, 0, TechniqueHudLayout.CELL, TechniqueHudLayout.CELL,
                    SLOT_ATLAS_W, SLOT_ATLAS_H);

            double cd = 0.0;
            if (t != null) {
                TechniqueIcons.draw(g, x + ICON_INSET, y + ICON_INSET, inner, t);
                cd = CombatModeClientState.cooldownFraction(mc, slotIdx);
            } else if (ph != null) {
                PhysicalIcons.draw(g, x + ICON_INSET, y + ICON_INSET, inner, ph);
                cd = CombatModeClientState.physCooldownFraction(mc, ph);
            }

            // El velo de enfriamiento baja DENTRO del marco, sin taparlo: si cubriera la celda
            // entera, una técnica en cooldown perdería el borde y parecería una ranura vacía.
            if (cd > 0) {
                int h = (int) Math.ceil((TechniqueHudLayout.CELL - 2) * cd);
                g.fill(x + 1, y + TechniqueHudLayout.CELL - 1 - h,
                        x + TechniqueHudLayout.CELL - 1, y + TechniqueHudLayout.CELL - 1,
                        0xB0101010);
            }
            // Cargas (Blast): un punto por tiro, encendido si está listo.
            int charges = t == null ? 1 : t.type().charges();
            if (charges > 1) {
                int left = CombatModeClientState.chargesLeft(mc, slotIdx, t);
                int px = x + (TechniqueHudLayout.CELL - (charges * 4 - 1) - 1) / 2, py = y + TechniqueHudLayout.CELL - 5;
                g.fill(px - 1, py - 1, px + charges * 4, py + 4, 0xFF101010);
                for (int i = 0; i < charges; i++) {
                    g.fill(px + i * 4, py, px + i * 4 + 3, py + 3, i < left ? 0xFFFFD24A : 0xFF5A5A62);
                }
            }

            // Etiqueta = la TECLA asignada al slot (por defecto 1-9, reasignable en Controles). Las
            // teclas especiales (flechas, Shift, ratón...) tienen representación propia, ver KeyLabel.
            int labelColor = sel ? 0xFFFFFFFF : 0xFFAAAAAA;
            var slotKey = pos < com.hmc.zenkai.client.input.KeyBindings.COMBAT_SLOTS.length
                    ? com.hmc.zenkai.client.input.KeyBindings.COMBAT_SLOTS[pos] : null;
            if (slotKey == null || slotKey.isUnbound()) {
                g.drawString(mc.font, String.valueOf(pos + 1), x + 2, y + 1, labelColor, true);
            } else {
                com.hmc.zenkai.client.input.KeyLabel.draw(g, mc.font, slotKey, x + 2, y + 1, labelColor);
            }

            // Aviso de manos: la técnica existe pero lo que llevas en ellas no la deja ejecutarse.
            Component handsNeed = handsNeed(mc, t, ph);
            if (handsNeed != null) {
                g.fill(x + 1, y + 1, x + TechniqueHudLayout.CELL - 1, y + TechniqueHudLayout.CELL - 1,
                        0x80400000);
                g.drawString(mc.font, "!", x + TechniqueHudLayout.CELL - 6, y + TechniqueHudLayout.CELL - 9,
                        0xFFFF5050, true);
            }

            if (sel && occupied) {
                Component name = (t != null) ? Component.literal(t.name())
                        : Component.translatable(ph.nameKey());
                drawSelectedName(g, mc.font, layout, x, y, name, handsNeed);
            }
        }
    }

    /**
     * Nombre de la técnica seleccionada, colocado según el ancla.
     *
     * En vertical va al lado contrario del borde al que está pegada la barra; en horizontal, al
     * contrario en el eje Y. Sin esto, una barra anclada a la izquierda escribiría su nombre
     * hacia fuera de la pantalla, que es exactamente lo que hacía la versión anterior en cuanto
     * dejaba de estar a la derecha.
     */
    private static void drawSelectedName(GuiGraphics g, Font font, TechniqueHudLayout layout,
                                         int cellX, int cellY, Component name, Component warning) {
        HudAnchor anchor = com.hmc.zenkai.config.ClientConfig.hudAnchor();
        int w = font.width(name);

        if (layout.horizontal()) {
            // Arriba si la barra está en la mitad inferior, abajo si está en la superior.
            int y = anchor.isTop()
                    ? layout.y() + layout.height() + 3
                    : layout.y() - font.lineHeight - 3;
            int x = cellX + TechniqueHudLayout.CELL / 2 - w / 2;
            x = Math.max(2, Math.min(x, g.guiWidth() - w - 2));
            g.drawString(font, name, x, y, 0xFFFFFFFF, true);
            if (warning != null) {
                // La segunda línea se aleja de la barra, en el mismo sentido que la primera.
                int wy = anchor.isTop() ? y + font.lineHeight + 2 : y - font.lineHeight - 2;
                int wx = cellX + TechniqueHudLayout.CELL / 2 - font.width(warning) / 2;
                wx = Math.max(2, Math.min(wx, g.guiWidth() - font.width(warning) - 2));
                g.drawString(font, warning, wx, wy, 0xFFFF5050, true);
            }
            return;
        }

        boolean toLeft = !anchor.isLeft();   // pegada a la derecha o al centro → texto a la izquierda
        int x = toLeft ? cellX - 6 - w : cellX + TechniqueHudLayout.CELL + 6;
        int ny = cellY + (TechniqueHudLayout.CELL - 8) / 2;
        g.drawString(font, name, x, ny, 0xFFFFFFFF, true);
        if (warning != null) {
            int wx = toLeft ? cellX - 6 - font.width(warning) : x;
            g.drawString(font, warning, wx, ny + font.lineHeight + 2, 0xFFFF5050, true);
        }
    }

    /**
     * Motivo por el que lo que llevas en las manos impide esta técnica, o null si puede ejecutarse.
     * Las de ki, solo si son de una mano y las dos están ocupadas (GuardHands.kiHands); las físicas, lo que diga su {@code weapon_requirement}
     * (mismas reglas que ActionRules.canFirePhysical, que es quien decide de verdad).
     */
    private static Component handsNeed(Minecraft mc, KiTechnique ki, PhysicalTechnique ph) {
        if (mc.player == null) return null;
        boolean free = com.hmc.zenkai.feature.combat.GuardHands.handsFree(mc.player);
        if (ki != null) {
            return com.hmc.zenkai.feature.combat.GuardHands.kiHands(mc.player, ki.position())
                    != com.hmc.zenkai.feature.combat.GuardHands.KiHands.BUSY
                    ? null : Component.translatable("hud.zenkai.requires_free_hand");
        }
        if (ph == null) return null;
        return switch (ph.weaponRequirement()) {
            case NONE -> null;
            case EMPTY_HANDS -> free ? null : Component.translatable("hud.zenkai.requires_free_hands");
            case SWORD -> com.hmc.zenkai.feature.combat.GuardHands.isHoldingSword(mc.player)
                    ? null : Component.translatable("hud.zenkai.requires_sword");
        };
    }

    // ── Carga: FIJA bajo la mira ─────────────────────────────────────────────

    /** Carga de alcance de las técnicas del Majin: la misma barra, con lo que lleva cargado. */
    private static void renderRangeCharge(GuiGraphics g, Minecraft mc) {
        float ratio = com.hmc.zenkai.client.combat.MajinCastClient.localChargeRatio();
        if (ratio < 0F) return;
        int bx = g.guiWidth() / 2 - ChargeBar.W / 2;
        int by = g.guiHeight() / 2 + 12;
        ChargeBar.render(g, bx, by, ratio, 0.0, 0xFF6EBE);
        g.drawString(mc.font, ZenkaiNumbers.percent(ratio), bx + 2, by + ChargeBar.H + 2, 0xFFFFFFFF);
    }

    /**
     * Carga FIJA bajo la mira (rediseño 2026-12-01, maqueta S elegida por el usuario): la barra simétrica
     * {@link ChargeBar} en el lenguaje de las barras del HUD y, debajo, dos filas: % a la izquierda y ◆coste a la
     * derecha (a los extremos de la barra) y, centrado, el daño en el color de la técnica. Cada dato aparece una sola
     * vez; el texto lleva la sombra vanilla y no hay placa detrás, así que se lee igual sobre cielo claro y sobre arena.
     */
    private static void renderCharge(GuiGraphics g, Minecraft mc, PlayerStatsAttachment att) {
        if (!CombatModeClientState.isCharging()) {
            renderRangeCharge(g, mc);
            return;
        }

        KiTechnique t = att.techniques().slot(CombatModeClientState.chargingSlot());
        double ratio = CombatModeClientState.chargeRatio(mc);
        int rgb = t != null ? com.hmc.zenkai.feature.technique.EvilSpiritBomb.rgb(mc.player, t) : 0xFFFFFF;

        int bx = g.guiWidth() / 2 - ChargeBar.W / 2;
        int by = g.guiHeight() / 2 + 12;
        ChargeBar.render(g, bx, by, ratio, KiTechniqueType.MIN_CHARGE, rgb);

        Font font = mc.font;
        boolean over = ratio > 1.0;
        boolean releasable = ratio >= KiTechniqueType.MIN_CHARGE;
        int ty = by + ChargeBar.H + 2;
        int pad = 2;

        String pct = ZenkaiNumbers.percent(ratio);
        g.drawString(font, pct, bx + pad, ty, over ? ChargeBar.GOLD : 0xFFFFFFFF);

        String costTxt = null;
        boolean affordable = true;
        if (t != null) {
            // Coste de ki EN VIVO: crece con la carga igual que el daño, así el jugador no adivina
            // cuánto le va a costar soltar ahora mismo.
            int fullCost = KiCombatServer.computeCost(att, t.type(), t.size(), t.effect());
            int cost = (int) Math.max(1, Math.ceil(
                    fullCost * KiCombatServer.chargeCostFactor(ratio) * att.powerFraction()
                            * KiCombatServer.ueImbueCostMult(mc.player)));
            affordable = att.getEnergy() >= cost;
            costTxt = "◆" + ZenkaiNumbers.screen(cost);
            g.drawString(font, costTxt, bx + ChargeBar.W - pad - font.width(costTxt), ty,
                    affordable ? 0xFF40A0FF : 0xFFFF5050);
        }

        if (t != null) {
            // BARRIER no hace daño: en vez de dejar este hueco vacío muestra su vida/absorción real EN
            // VIVO — escala con `ratio` igual que el daño de las ofensivas (ver
            // KiCombatServer.chargeSplitFactor), así que este número sube mientras sigues cargando.
            boolean isBarrier = t.type().defensive();
            double value = isBarrier
                    ? KiCombatServer.barrierPool(att.computeKiPowerFinal(), t.size(), ratio)
                    : previewDamage(mc, att, t, ratio);
            // Con un objetivo fijado y su DEF conocida (LockTargetInfoPacket), el número es lo que le HARÍA a ÉL, no el bruto:
            // «→ 1240» (con «≈» si está guardando, que el cálculo no cuenta). Es una estimación a propósito: sin armadura
            // vanilla ni perforaciones. Un dato por sitio: con lock no se enseña además el bruto.
            String prefix = "";
            int lockId = com.hmc.zenkai.client.LockOnClientState.targetId();
            if (!isBarrier && com.hmc.zenkai.client.LockOnClientState.target(mc) != null
                    && com.hmc.zenkai.client.LockTargetInfoClientState.has(lockId)) {
                value = KiCombatServer.kiDamageVsTarget(value, att.computeKiPowerFinal(),
                        com.hmc.zenkai.client.LockTargetInfoClientState.defense(),
                        com.hmc.zenkai.client.LockTargetInfoClientState.playerRules())
                        // El menor de los dos multiplicadores (DefenseCurve): el paquete trae el del objetivo, 1 si no es jugador.
                        / com.hmc.zenkai.feature.combat.DefenseCurve.formDivisor(att.getStatMultiplier(),
                                com.hmc.zenkai.client.LockTargetInfoClientState.formDivisor());
                prefix = (com.hmc.zenkai.client.LockTargetInfoClientState.blocking() ? "≈" : "") + "→ ";
            }
            String txt = prefix + ZenkaiNumbers.screen(value);
            if (!isBarrier && t.type().count() > 1) txt = txt + " x" + t.type().count();
            int dmgColor = releasable ? (0xFF000000 | rgb) : 0xA0FFFFFF;
            // Fila propia, siempre: con cifras de 4+ dígitos no cabe entre el % y el coste, y alternar entre una y dos
            // filas según el número hacía saltar el layout mientras se carga (captura con el puente, 2026-12-01).
            g.drawString(font, txt, g.guiWidth() / 2 - font.width(txt) / 2, ty + 10, dmgColor);
        }
    }

    private static void renderBlockIcon(GuiGraphics g) {
        if (!CombatModeClientState.isBlockingLocal()) return;
        g.blit(ICONS_TEX, g.guiWidth() / 2 - 10, g.guiHeight() / 2 - 10 - 16,
                BLOCK_ICON_U, BLOCK_ICON_V, 20, 20, 256, 256);
    }

    /** Daño estimado del disparo actual (espeja KiFirePacket + KiCombatServer.computeDamage). */
    private static double previewDamage(Minecraft mc, PlayerStatsAttachment att,
                                        KiTechnique t, double ratio) {
        if (mc.player == null || t == null || t.type().defensive()) return 0;
        double kiPower = att.computeKiPowerFinal();
        double dmg = KiCombatServer.shotDamage(kiPower, t.type(), t.size(), ratio);
        if (t.type() == KiTechniqueType.EXPLOSION) {
            // Mismo sacrificio que cobra KiFirePacket.execute (ratio ya congelado por ki, = rawRatio).
            dmg += KiCombatServer.explosionSacrificeDamage(
                    KiCombatServer.explosionBodySpent(att.getBody(), att.getBodyMax(), ratio));
        }
        return dmg;
    }
}