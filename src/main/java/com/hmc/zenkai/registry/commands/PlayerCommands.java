package com.hmc.zenkai.registry.commands;

import com.hmc.zenkai.feature.master.MasterFavors;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.effect.MajinEffect;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.Style;
import com.hmc.zenkai.feature.aura.TurboServerState;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.training.TrainingCategory;
import com.hmc.zenkai.feature.training.TrainingData;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.hmc.zenkai.registry.*;

/**
 * Comandos que tocan los DATOS del jugador (TP, atributos, raza, estilo, alineamiento, resets, mascotas, revivir, respec). El árbol /zenkai vive en {@link ModCommands}; aquí solo las implementaciones.
 */
public final class PlayerCommands {
    private PlayerCommands() {}

    public static int addTp(CommandContext<CommandSourceStack> ctx, ServerPlayer sp, int amount) {
        var att = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        att.addTP(amount);
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.tp_added", amount, sp.getGameProfile().getName()), true);
        return 1;
    }

    public static int setAttr(CommandContext<CommandSourceStack> ctx,
                               ServerPlayer sp, String attrName, int value) {
        var att = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        ZenkaiAttributes a = parseAttr(attrName);
        if (a == null) {
            ctx.getSource().sendFailure(Component.translatable("command.zenkai.player.unknown_attribute", attrName));
            return 0;
        }
        att.setAttribute(a, value);
        PlayerLifeCycle.sync(sp);
        int applied = att.getAttribute(a); // el tope recorta: se anuncia lo que quedó
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.attribute_set", a.toString(), applied, sp.getGameProfile().getName()), true);
        return 1;
    }

    /** Ver el comentario de la rama "alignment" más arriba. {@code value} llega SIN acotar:
     *  setAlignment() ya lo satura a [-100, 100], así que un admin puede pedir 9999 o -9999
     *  sin que el comando falle — simplemente queda en el extremo correspondiente. */
    public static int alignmentSet(CommandContext<CommandSourceStack> ctx, ServerPlayer sp, int value) {
        var att = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        att.setAlignment(value);
        PlayerLifeCycle.sync(sp);
        int applied = att.getAlignment();
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.alignment_set", applied, sp.getGameProfile().getName()), true);
        return 1;
    }

    public static int setAllAttr(CommandContext<CommandSourceStack> ctx, ServerPlayer sp, int value) {
        var att = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        int v = Math.max(0, Math.min(value, ServerConfig.globalAttributeCap()));
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) att.setAttribute(a, v);
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.all_attributes_set", v, sp.getGameProfile().getName()), true);
        return 1;
    }

    public static int maxAllAttr(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        return setAllAttr(ctx, sp, ServerConfig.globalAttributeCap());
    }

    public static int setRace(CommandContext<CommandSourceStack> ctx, ServerPlayer sp, String raceName) {
        Race r;
        try { r = Race.valueOf(raceName.toUpperCase()); }
        catch (IllegalArgumentException ex) {
            ctx.getSource().sendFailure(Component.translatable("command.zenkai.player.unknown_race", raceName));
            return 0;
        }
        var stats = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        boolean changed = stats.getRace() != r;
        sp.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get()).onRaceChanged(stats.getRace(), r);
        stats.setRace(r);
        stats.setRaceChosen(true);
        com.hmc.zenkai.feature.race.FaceBans.reconcile(r, sp.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get()));
        if (changed) {
            // La forma activa y el árbol son de la raza anterior.
            sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).resetAll();
            com.hmc.zenkai.feature.skilltree.SkillTree.resetTree(sp);
        }
        com.hmc.zenkai.feature.technique.InnateTechniques.ensure(sp, stats);
        PlayerLifeCycle.sync(sp);
        PlayerLifeCycle.syncVisualToTrackersAndSelf(sp);
        PlayerLifeCycle.syncFormToTrackersAndSelf(sp);
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.race_set", r.toString(), sp.getGameProfile().getName()), true);
        return 1;
    }

    public static int setStyle(CommandContext<CommandSourceStack> ctx, ServerPlayer sp, String styleName) {
        Style s;
        try { s = Style.valueOf(styleName.toUpperCase()); }
        catch (IllegalArgumentException ex) {
            ctx.getSource().sendFailure(Component.translatable("command.zenkai.player.unknown_style", styleName));
            return 0;
        }
        sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get()).setStyle(s);
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.style_set", s.toString(), sp.getGameProfile().getName()), true);
        return 1;
    }

    /** Olvida las criaturas absorbidas por un Majin; los puntos se quedan y cada una puede volver a darlos. */
    public static int resetAbsorbed(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        com.hmc.zenkai.feature.race.MajinCatalog.forgetCreatures(sp);
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.absorbed_reset", sp.getGameProfile().getName()), true);
        return 1;
    }

    /** Como {@link #resetAbsorbed}, y además quita los puntos ganados y la masa. */
    public static int resetAbsorbedAll(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        com.hmc.zenkai.feature.race.MajinCatalog.forget(sp);
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.absorbed_reset_all", sp.getGameProfile().getName()), true);
        return 1;
    }

    /** Olvida las formas y su maestría: árbol vacío (formas, pasivas y God Ki, sin devolver TP) y de vuelta a base. */
    public static int resetForms(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).clearProgression();
        com.hmc.zenkai.feature.skilltree.SkillTree.resetTree(sp);
        // resetTree() solo manda las stats: sin esto el cliente seguía pintando la transformación anterior.
        PlayerLifeCycle.syncFormToTrackersAndSelf(sp);
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.tree.reset.done", sp.getGameProfile().getName()), true);
        return 1;
    }

    /**
     * Reset completo: raza, estilo, stats, TP y apariencia visual (pelo, ojos, colores, etc.).
     * El jugador deberá pasar por la creación de personaje de nuevo.
     */
    public static int resetFull(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        // ── Stats ─────────────────────────────────────────────────────────────
        var att = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        att.skills().clear();
        // Catálogo de presas del Majin: sin esto el personaje nuevo, si volvía a ser Majin, recuperaba los puntos.
        com.hmc.zenkai.feature.race.MajinCatalog.forget(sp);
        // Técnicas físicas y de ki aprendidas: submódulo aparte de las habilidades, así que
        // skills().clear() no las toca. Un reset "full" que las dejara vivas no sería full.
        att.techniques().clearAll();
        // Maestría de técnica: la de forma/kaioken ya se limpia abajo vía
        // PLAYER_FORM.clearProgression(), pero esa no toca la de PlayerStatsAttachment.
        att.clearTechniqueMastery();
        att.setRace(Race.HUMAN);
        att.setStyle(Style.MARTIAL_ARTIST);
        att.respec();
        sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).clearProgression();
        sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).forceBase();
        att.addTP(-att.getTP());
        att.setRaceChosen(false);
        att.setStyleChosen(false);
        att.setFlyEnabled(false);
        att.setImmortal(false);
        att.setLegendary(false);
        // Personaje nuevo: vuelve a tener su tirada de nacer Legendario y pierde el indicio del deseo de potencial.
        att.flags().setLegendaryRolled(false);
        att.flags().setNamekOrangeHinted(false);
        att.setDivine(false);
        // "Majin" no tiene flag propio en PlayerStatsAttachment (ese campo se eliminó por
        // vestigial, no representaba nada) — el estado real es
        // PlayerVisualAttachment.hasMajinMark, y ese YA queda limpio más abajo cuando el
        // reset recarga el attachment visual entero con los valores por defecto.
        // Ritual de Oozaru: un reset "full" que dejara esto vivo permitiría re-desbloquear
        // SSJ4 sin repetir el ritual en cuanto se re-comprara el nivel — no sería full. La
        // cola vuelve a su valor por defecto (true) por la misma razón de "estado limpio",
        // aunque el ítem de cola puede haberla puesto en false.
        att.setHasSsj4Ritual(false);
        att.setBeastFury(false); // idem: Beast se vuelve a desbloquear con una nueva furia
        att.setReachedSuperOozaru(false);
        // Skill tree: nodos propios (pasivas, formas divinas), God Ki y audiencia divina. Mismo
        // punto único que usará la reencarnación (SkillTree.resetTree).
        com.hmc.zenkai.feature.skilltree.SkillTree.resetTree(sp);
        att.setHasTail(true);
        // Muerte (pedido del usuario, 2026-11-12): un personaje nuevo nace VIVO. Antes el reset dejaba inOtherworld y la visita a la
        // Tierra puestos, así que el personaje recién creado seguía muerto con halo y temporizador. Se usa la misma resurrección
        // que Yemma, /zenkai revive y el deseo (limpia muerte, visita y su espera, muerte hardcore, espectador residual): si está
        // en el Otherworld vuelve a su punto de respawn; si está de visita en la Tierra se queda donde está.
        if (att.isInOtherworld()) {
            if (sp.level().dimension().equals(com.hmc.zenkai.registry.ModDimensions.OTHERWORLD_LEVEL)) {
                com.hmc.zenkai.feature.player.OtherworldManager.revive(sp);
            } else {
                com.hmc.zenkai.feature.player.OtherworldManager.reviveAt(sp, sp.serverLevel(), sp.getX(), sp.getY(), sp.getZ());
            }
        }
        // Servicio de Kaiosama: un reset "full" también devuelve el derecho a pedir las
        // pesas de nuevo, igual que borra lo demás — no sería full si dejara este
        // regalo de una sola vez "ya gastado" para una vida completamente nueva.
        att.setReceivedKaioWeights(false);
        // Y el resto de servicios de maestros, con las comidas que Bills ya probó y la protección de Whis en marcha.
        MasterFavors.reset(sp, true);
        att.flags().setWhisWardUntil(0L);
        // Lo que dejan los maestros fuera de sus plazos: el juramento a Freezer y sus
        // bendiciones activas (pociones del Gurú, frasco de Vegeta), con los modificadores de atributos que el mod tenga puestos.
        att.setFriezaForce(false);
        att.flags().clearCharacterProgress();
        att.clearDeadPets();
        // Récords, logros de entrenamiento, fatiga y primeras victorias (sin borrarlos, la Mente regalada no volvería a ganarse),
        // lugares de la Transmisión Instantánea y crónica de furia.
        sp.setData(ZenkaiDataAttachments.TRAINING.get(), new TrainingData());
        sp.setData(ZenkaiDataAttachments.INSTANT_TRANSMISSION.get(), new com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment());
        com.hmc.zenkai.feature.rage.RageChronicle.get(sp).clear();
        sp.removeAllEffects();
        com.hmc.zenkai.feature.player.CharacterReset.clearZenkaiModifiers(sp);
        att.setAlignment(0);
        // Sin deseos concedidos todavía: el cooldown de Shenlong solo corre desde el primer deseo.
        // (Antes esto guardaba la DURACIÓN del cooldown como si fuera un instante: tras un reset
        // el jugador quedaba bloqueado para invocar hasta que el mundo cumpliera esos días.)
        att.clearWishCooldowns();
        // Cooldown de la cámara de contención de ki: un personaje nuevo no arrastra el enfriamiento.
        sp.removeEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
        att.pools().setRebound(false);
        // No se queda cargando ki ni con el % de poder subido: vuelve al 50% base (el mismo
        // que da SkillEffects.maxPowerPercent con Ki Control en 0, que es donde acaba de
        // dejarlo skills().clear() de arriba).
        att.setChargingKi(false);
        att.setPowerPercent(50, SkillEffects.maxPowerPercent(sp));
        // El turbo vive en un mapa estático aparte (TurboServerState), no en el attachment:
        // sin esto el jugador seguía drenando ki con el modo turbo encendido tras el reset.
        TurboServerState.set(sp, false);

        AttributeInstance scaleAttr = sp.getAttribute(Attributes.SCALE);
        if (scaleAttr != null) {
            scaleAttr.setBaseValue(1.0D);
            scaleAttr.getModifiers().forEach(scaleAttr::removeModifier);
        }

        PlayerLifeCycle.sync(sp);
        // clearProgression()+forceBase() ya dejan formId en BASE en el attachment del
        // SERVIDOR, pero PlayerLifeCycle.sync() solo manda SyncPlayerStatsPacket: sin este
        // sync aparte, el cliente (propio y quien lo esté trackeando) se queda con la forma
        // vieja cacheada — así es como un reset full seguido de elegir una raza nueva podía
        // dejar, por ejemplo, a un Human recién creado con el aura/escala/pelo de un SSJ4.
        PlayerLifeCycle.syncForm(sp);
        // ── Visual (pelo, ojos, colores, índices) ─────────────────────────────
        // Cargar un attachment limpio con el conjunto de valores por defecto
        var visual = sp.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get());
        visual.load(new PlayerVisualAttachment().save());
        PlayerLifeCycle.syncVisualToTrackersAndSelf(sp);
        // El load() de arriba ya deja majinMark=false en el attachment, pero NO quita el
        // MobEffectInstance si el jugador tenía Majin activo — sin este removeEffect síncrono,
        // el propio tick del efecto (MajinEffect.applyEffectTick, que corre ANTES que
        // PersistentEffectsSystem dentro del mismo tick de juego) lo detecta todavía presente y
        // vuelve a poner el flag en true, deshaciendo el reset. Ver el javadoc de
        // MajinEffect.setMark para el porqué exacto de la condición de carrera.
        sp.removeEffect(ModEffects.MAJIN);

        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.full_reset_done", sp.getGameProfile().getName()), true);
        return 1;
    }

    /**
     * Reinicia a 0 la fatiga/carry/lastDecay de las TRES categorías de entrenamiento (ver
     * TrainingCategory: COMBAT/MEDITATION/TARGET_PRACTICE, cada una independiente desde
     * 2026-09-09) — pedido explícito del usuario. NO toca récords (bestMeditationTp/
     * bestTargetPracticeTp/bestShadowTp) ni el TP ya ganado: esto solo reinicia el "cansancio"
     * que penaliza la eficiencia de seguir ganando, no el progreso conseguido.
     */
    public static int resetTrainingFatigue(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        TrainingData td = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        long now = sp.level().getGameTime();
        for (TrainingCategory cat : TrainingCategory.values()) {
            td.setFatigue(cat, 0.0);
            td.setCarry(cat, 0.0);
            td.setLastDecayTime(cat, now);
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.player.fatigue_reset", sp.getGameProfile().getName()), true);
        return 1;
    }

    /**
     * Devuelve el derecho a invocar al dragón: borra las esperas POR JUGADOR de los dos dragones. Ese cooldown
     * ({@code summon_cooldown_ticks}) corre desde el último DESEO concedido (WishFinalizer guarda el instante en
     * {@code lastSummonTick}); {@code Long.MIN_VALUE} es "sin deseos todavía", o sea sin cooldown. No toca el
     * gamerule de invocación ni al dragón que ya esté invocado.
     */
    public static int resetSummon(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get()).clearWishCooldowns();
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.player.summon_reset", sp.getGameProfile().getName()), true);
        return 1;
    }

    /** {@code /zenkai reset services}: cualquier servicio de maestro vuelve a estar libre, también los de una sola vez. */
    public static int resetServices(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        MasterFavors.reset(sp, false);
        sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get()).setReceivedKaioWeights(false);
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.player.services_reset", sp.getGameProfile().getName()), true);
        return 1;
    }

    /** {@code /zenkai reset services cooldown|once}: solo los que tienen plazo, o solo los de una vez. */
    public static int resetServices(CommandContext<CommandSourceStack> ctx, ServerPlayer sp, MasterFavors.Kind kind) {
        MasterFavors.reset(sp, kind);
        boolean once = kind == MasterFavors.Kind.ONCE;
        if (once) sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get()).setReceivedKaioWeights(false);
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(() -> Component.translatable(once ? "command.zenkai.player.services_reset.once"
                : "command.zenkai.player.services_reset.cooldown", sp.getGameProfile().getName()), true);
        return 1;
    }

    /** {@code /zenkai reset visit}: quita la espera entre visitas a la Tierra (no toca una visita en curso). */
    public static int resetVisit(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        var flags = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get()).flags();
        flags.setEarthVisitCooldownTicks(0L);
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.player.visit_reset", sp.getGameProfile().getName()), true);
        return 1;
    }

    public static int clearPets(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        var att = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        int n = att.getDeadPets().size();
        att.clearDeadPets();
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.zenkai.player.pets_cleared", n, sp.getGameProfile().getName()), true);
        return 1;
    }

    /** Borra la crónica de Rage Forms y manda la lista vacía al cliente para que la pantalla no muestre datos viejos. */
    public static int clearRageChronicle(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        var chronicle = com.hmc.zenkai.feature.rage.RageChronicle.get(sp);
        int n = chronicle.size();
        chronicle.clear();
        // También los enfriamientos de los hechos (aliado y menores: muerte de mascota, aliado derribado): sin esto, tras vaciar la
        // crónica para probar, el siguiente hecho seguía saliendo «ignorado por enfriamiento».
        var cooldowns = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp).flags();
        cooldowns.setRageAllyEventTick(-1L);
        cooldowns.setRageMinorEventTick(-1L);
        com.hmc.zenkai.feature.player.PlayerLifeCycle.sync(sp);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                com.hmc.zenkai.feature.rage.RageChronicleSyncPacket.of(sp));
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.player.chronicle_cleared", n, sp.getGameProfile().getName()), true);
        return 1;
    }

    /**
     * Olvida las formas «ya vistas»: la próxima vez que te transformes en cada una vuelve la secuencia larga con su escena. Sirve para
     * probarla en una partida antigua, donde la migración marcó como vista cada forma que ya tenías.
     */
    public static int resetRageScene(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        var flags = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp).flags();
        int n = flags.longCinematicSeen().size();
        flags.clearLongCinematicSeen();
        com.hmc.zenkai.feature.player.PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.player.cinematics_forgotten", n, sp.getGameProfile().getName()), true);
        return 1;
    }

    public static int revivePlayer(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        boolean ok = com.hmc.zenkai.feature.player.OtherworldManager.revive(target);
        if (!ok) {
            ctx.getSource().sendFailure(Component.translatable("command.zenkai.player.not_dead", target.getGameProfile().getName()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.player.revived", target.getGameProfile().getName()), true);
        return 1;
    }

    /** Nombre completo o abreviatura de 3 letras (str, con, dex, wil, spi, mnd); null si no existe. */
    @org.jetbrains.annotations.Nullable
    public static ZenkaiAttributes parseAttr(String raw) {
        String s = raw.toUpperCase(java.util.Locale.ROOT);
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) if (a.name().equals(s)) return a;
        return switch (s) {
            case "STR" -> ZenkaiAttributes.STRENGTH;
            case "CON" -> ZenkaiAttributes.CONSTITUTION;
            case "DEX" -> ZenkaiAttributes.DEXTERITY;
            case "WIL" -> ZenkaiAttributes.WILLPOWER;
            case "SPI" -> ZenkaiAttributes.SPIRIT;
            case "MND" -> ZenkaiAttributes.MIND;
            default -> null;
        };
    }

    public static int respec(CommandContext<CommandSourceStack> ctx, ServerPlayer sp) {
        var att = sp.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        int before = att.getTP();
        att.respec();
        int refunded = att.getTP() - before;
        PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "command.zenkai.respec.done", refunded, sp.getName()), true);
        return 1;
    }
}
