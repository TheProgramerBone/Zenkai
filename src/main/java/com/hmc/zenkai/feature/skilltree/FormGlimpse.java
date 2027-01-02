package com.hmc.zenkai.feature.skilltree;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Descubrimiento de formas («vistazo temporal», Parte 1 de razas, 2026-12-20). Una forma marcada {@code "glimpse": true} en su
 * JSON del árbol NUNCA se regala: al cumplir su disparador el jugador la recibe PRESTADA unos minutos, la forma queda
 * DESCUBIERTA y su compra sale con descuento. Dos disparadores:
 *  - mantener transformar en la forma anterior con el 50 % de maestría ({@link #canTry}; lo concede la escalera de
 *    PlayerFormAttachment al completar el hold);
 *  - la furia (RageSystem): el mismo trato, con el descuento mayor.
 * Mientras dura el préstamo, {@code FormAccess.unlocked} da la forma por buena; el nodo NO se posee (el árbol sigue
 * ofreciéndola a la venta) y al acabarse FormSystem la echa a Base por el camino de siempre (la forma deja de estar usable).
 * Todo es servidor-autoritativo; el estado vive en PlayerStateFlags y viaja al cliente con el attachment.
 */
public final class FormGlimpse {
    private FormGlimpse() {}

    /** Descuento de la compra de una forma descubierta, y el de la que despertó la furia. */
    public static final double DISCOUNT = 0.50;
    public static final double DISCOUNT_RAGE = 0.70;
    /** Maestría mínima de la forma anterior para que el mantener-transformar abra el vistazo (en %). */
    public static final float MIN_PARENT_MASTERY = 50f;

    /** ¿Es una forma que se descubre (lo declara su JSON)? */
    public static boolean isGlimpseForm(ResourceLocation form) {
        SkillTreeData d = SkillTreeData.get(form);
        return d != null && d.glimpse();
    }

    /** ¿Se descubre la forma por esta vía? Lo que el JSON no declara no existe (ni en el juego ni en el tooltip). */
    public static boolean viaOf(ResourceLocation form, String via) {
        SkillTreeData d = SkillTreeData.get(form);
        return d != null && d.glimpseVia(via);
    }

    private static long now(Player p) { return p.level().getGameTime(); }

    /** Maestría del padre que pide el mantener-transformar: 50 salvo que el nodo declare {@code glimpse_mastery}. */
    public static float minMastery(ResourceLocation form) {
        SkillTreeData d = SkillTreeData.get(form);
        return d == null ? MIN_PARENT_MASTERY : d.glimpseMastery();
    }

    /** Descuento de quien la descubrió entrenando ({@code glimpse_hold_discount}; 0 = precio completo, Beast y Pleno). */
    public static double holdDiscount(ResourceLocation form) {
        SkillTreeData d = SkillTreeData.get(form);
        return d == null ? DISCOUNT : d.holdDiscount();
    }

    /** UUID -> forma que ya se le anunció. Se olvida al dejar de poder abrirla, así vuelve a avisar la próxima vez. */
    private static final Map<UUID, ResourceLocation> HINTED = new ConcurrentHashMap<>();
    private static final int HINT_EVERY_TICKS = 10;

    /**
     * Avisa en el chat cuando la forma puesta tiene otra detrás que se descubre manteniendo transformar. Se vigila en vez de
     * mirarlo solo al transformar: la maestría que falta suele llegar con la forma ya puesta, y el enfriamiento entre
     * vistazos también vence así.
     * @return true si ha avisado ahora.
     */
    public static boolean checkHint(ServerPlayer sp) {
        ResourceLocation current = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
        for (ResourceLocation child : com.hmc.zenkai.feature.forms.FormRegistry.childrenOf(current)) {
            if (!canTry(sp, child)) continue;
            if (child.equals(HINTED.put(sp.getUUID(), child))) return false;
            sp.displayClientMessage(Component.translatable("message.zenkai.glimpse.hint")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), false);
            return true;
        }
        HINTED.remove(sp.getUUID());
        return false;
    }

    /** ¿Lleva el jugador ESTA forma prestada ahora mismo? */
    public static boolean active(Player p, ResourceLocation form) {
        PlayerStateFlags f = PlayerStatsAttachment.get(p).flags();
        return !f.getGlimpseForm().isEmpty() && f.getGlimpseForm().equals(form.toString()) && now(p) < f.getGlimpseUntil();
    }

    /** ¿Hay algún préstamo en marcha? */
    public static boolean anyActive(Player p) {
        PlayerStateFlags f = PlayerStatsAttachment.get(p).flags();
        return !f.getGlimpseForm().isEmpty() && now(p) < f.getGlimpseUntil();
    }

    /** Ticks que le quedan al préstamo (0 si no hay). Para el HUD y las pruebas. */
    public static long ticksLeft(Player p) {
        PlayerStateFlags f = PlayerStatsAttachment.get(p).flags();
        return f.getGlimpseForm().isEmpty() ? 0L : Math.max(0L, f.getGlimpseUntil() - now(p));
    }

    /** «m:ss» del tiempo que queda (redondeado hacia arriba): lo usa la insignia del HUD y el tooltip del árbol. */
    public static String timeLabel(long ticks) {
        long s = Math.max(0L, (ticks + 19L) / 20L);
        return String.format("%d:%02d", s / 60, s % 60);
    }

    /** Forma que lleva prestada ahora (o null). */
    public static ResourceLocation activeForm(Player p) {
        return anyActive(p) ? ResourceLocation.tryParse(PlayerStatsAttachment.get(p).flags().getGlimpseForm()) : null;
    }

    /** El enfriamiento es de cada forma: haber visto una no retrasa las demás. */
    private static boolean cooldownReady(Player p, ResourceLocation form) {
        return now(p) >= PlayerStatsAttachment.get(p).flags().getGlimpseNextAt(form.toString());
    }

    /**
     * ¿Puede el jugador abrir el vistazo de {@code target} manteniendo transformar AHORA? Es el gate que usa
     * PlayerFormAttachment.canAdvance (cliente y servidor la misma respuesta): la forma se descubre, no se posee, su
     * padre es un peldaño que SÍ posee y lleva puesto con el 50 % de maestría, sin préstamo en curso ni enfriamiento.
     */
    public static boolean canTry(Player p, ResourceLocation target) {
        if (target == null || !viaOf(target, SkillTreeData.GLIMPSE_HOLD)) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        if (!att.isRaceChosen() || att.skillTree().owns(target) || anyActive(p) || !cooldownReady(p, target)) return false;
        FormDef def = FormDef.get(target);
        if (def == null || !def.allows(att.getRace()) || def.parent() == null || FormIds.BASE.equals(def.parent())) return false;
        if (FormAccess.legendaryBlocked(p, target)) return false;
        // El Místico no es un nodo de la cadena: vale con tener la habilidad.
        if (!FormAccess.ownsStep(p, def.parent())
                && !(FormIds.POTENTIAL_UNLOCK.equals(def.parent()) && FormAccess.unlocked(p, def.parent()))) return false;
        PlayerFormAttachment fm = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        return def.parent().equals(fm.getFormId()) && fm.getFormMastery(def.parent()) >= minMastery(target);
    }

    /** ¿Hay que abrir el vistazo al completar el hold hacia {@code target}? (no la posee y no la tiene prestada ya) */
    public static boolean needsGrant(Player p, ResourceLocation target) {
        return isGlimpseForm(target) && !FormAccess.unlocked(p, target);
    }

    /** Lo que {@link #grant} toca de una forma, para poder deshacerlo. */
    public record Snapshot(String form, long until, long nextAt, Boolean discovery) {}

    public static Snapshot snapshot(PlayerStatsAttachment att, ResourceLocation form) {
        PlayerStateFlags f = att.flags();
        return new Snapshot(f.getGlimpseForm(), f.getGlimpseUntil(), f.getGlimpseNextAt(form.toString()), f.getDiscovery(form.toString()));
    }

    public static void restore(PlayerStatsAttachment att, ResourceLocation form, Snapshot before) {
        PlayerStateFlags f = att.flags();
        f.setGlimpse(before.form(), before.until());
        f.setGlimpseNextAt(form.toString(), before.nextAt());
        f.setDiscovery(form.toString(), before.discovery());
    }

    /**
     * Presta la forma, la marca descubierta y arranca el enfriamiento. {@code byRage}: la despertó la furia (mejor descuento;
     * el hecho ya pasó por el enfriamiento propio de Rage, así que aquí no se mira el del vistazo). Devuelve si hay préstamo.
     */
    public static boolean grant(ServerPlayer sp, ResourceLocation form, boolean byRage) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!isGlimpseForm(form) || att.skillTree().owns(form)) return false;
        PlayerStateFlags f = att.flags();
        boolean first = !f.isDiscovered(form.toString());
        boolean upgraded = byRage && f.isDiscovered(form.toString()) && !f.isDiscoveredByRage(form.toString());
        f.discover(form.toString(), byRage);
        long now = now(sp);
        f.setGlimpse(form.toString(), now + ServerConfig.FORM_GLIMPSE_SECONDS.get() * 20L);
        f.setGlimpseNextAt(form.toString(), now + ServerConfig.FORM_GLIMPSE_COOLDOWN_MINUTES.get() * 60L * 20L);
        int pct = (int) Math.round((byRage ? DISCOUNT_RAGE : holdDiscount(form)) * 100);
        Component name = Component.translatable(FormDef.nameKey(form));
        sp.displayClientMessage(Component.translatable(first ? "message.zenkai.glimpse.start" : "message.zenkai.glimpse.again",
                name, ServerConfig.FORM_GLIMPSE_SECONDS.get()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        if ((first || upgraded) && pct > 0) {
            sp.displayClientMessage(Component.translatable("message.zenkai.glimpse.discount", name, Math.max(pct, 0))
                    .withStyle(ChatFormatting.YELLOW, ChatFormatting.ITALIC), false);
        }
        PlayerLifeCycle.syncIfServer(sp);
        return true;
    }

    /**
     * Cada tick de FormSystem (barato: una lectura): cierra un préstamo vencido, o ya innecesario porque compró la forma.
     * No transforma: FormSystem, justo después, ve la forma sin desbloquear y la manda a Base.
     */
    public static void tick(ServerPlayer sp) {
        if (sp.tickCount % HINT_EVERY_TICKS == 0) checkHint(sp);
        PlayerStateFlags f = PlayerStatsAttachment.get(sp).flags();
        String id = f.getGlimpseForm();
        if (id.isEmpty()) return;
        ResourceLocation form = ResourceLocation.tryParse(id);
        boolean bought = form != null && PlayerStatsAttachment.get(sp).skillTree().owns(form);
        if (!bought && now(sp) < f.getGlimpseUntil()) return;
        f.setGlimpse("", 0L);
        if (!bought && form != null) {
            sp.displayClientMessage(Component.translatable("message.zenkai.glimpse.end", Component.translatable(FormDef.nameKey(form)))
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
        }
        PlayerLifeCycle.syncIfServer(sp);
    }

    // ── Descuento de la compra ───────────────────────────────────────────────

    /** Fracción que se ahorra el jugador al comprar {@code form}: 0 si no la ha descubierto. */
    public static double discount(PlayerStatsAttachment att, ResourceLocation form) {
        if (form == null || !isGlimpseForm(form)) return 0.0;
        PlayerStateFlags f = att.flags();
        if (!f.isDiscovered(form.toString())) return 0.0;
        return f.isDiscoveredByRage(form.toString()) ? DISCOUNT_RAGE : holdDiscount(form);
    }

    /** Precio con el descuento aplicado, redondeado y nunca por debajo de 1 si el original era positivo. */
    public static int discounted(int price, double discount) {
        if (price <= 0 || discount <= 0.0) return price;
        return Math.max(1, (int) Math.round(price * (1.0 - discount)));
    }

    /** Raza de la que cuenta (por si un addon declara una forma glimpse fuera de la cadena mortal). */
    public static boolean appliesTo(Race race, ResourceLocation form) {
        return race != null && isGlimpseForm(form) && FormAccess.depthOf(race, form) > 0;
    }
}
