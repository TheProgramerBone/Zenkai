package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.entity.EntityStatDef;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.FormRegistry;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Train with your shadow" (TrainingHubScreen -> ShadowTrainingScreen -> StartShadowTrainingPacket):
 * spawnea/rastrea/limpia el clon de un jugador. UNA sombra activa por jugador a la vez.
 *
 * El reward de TP NO se calcula aquí — es CERO código nuevo a propósito:
 *  - Matar la sombra: EntityDeathRewardHandler ya concede TP a CUALQUIER LivingEntity con
 *    EntityStats inicializado (ver su onDeath), y aquí YA dejamos EntityStats inicializado
 *    ANTES de spawnear (ver start()), así que el kill ya rinde con el pipeline normal.
 *  - Golpearla en vivo: CombatZenkaiHooks.applyToVanillaVictim ya llama grantTraining para
 *    CUALQUIER ServerPlayer atacante contra cualquier víctima que no sea otro jugador Zenkai —
 *    la sombra cuenta como "víctima vanilla" para ese pipeline, así que cada golpe ya reparte
 *    TP con pesas/HTC incluidos, sin tocar ese archivo.
 * Esta clase solo decide CUÁNTO PL tiene la sombra (tu PL limpio × dificultad) y quién es dueño
 * de quién, para la limpieza (despawnear al desconectar/morir/respawnear).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class ShadowTrainingManager {
    private ShadowTrainingManager() {}

    public static final float MIN_FRACTION = 0.05f;
    public static final float MAX_FRACTION = 2.0f;

    /** playerId -> shadowId. Transitorio a propósito, igual que CombatModeServerState: un
     *  crash de servidor a mitad de sesión deja como mucho un mob huérfano en el mundo, no un
     *  estado inconsistente que sobreviva al reinicio. */
    private static final Map<UUID, UUID> ACTIVE = new ConcurrentHashMap<>();

    /**
     * @param simulatedFormId forma cuyo % de stats (a la maestría real del jugador en ella) se
     *                         usa para escalar el PL de la sombra — pedido explícito del usuario:
     *                         poder elegir "voy a entrenar como si llevara puesta X" desde
     *                         ShadowTrainingScreen sin depender de que el jugador se transforme
     *                         de verdad antes de pulsar Start. NO transforma al jugador ni toca
     *                         ningún otro estado suyo, solo el cálculo de PL de la sombra (ver
     *                         simulatedPowerLevel()/PlayerStatsAttachment.
     *                         getPowerLevelWithStatMultiplier). FormIds.BASE simula de verdad
     *                         "sin ninguna forma puesta" (statMultiplier=1.0), no "el PL actual
     *                         del jugador tal cual esté" — un id no desbloqueado/no permitido
     *                         para su raza cae a BASE, server-authoritative, nunca se confía en
     *                         el id que mande el cliente sin validarlo aquí.
     */
    public static ShadowCloneEntity start(ServerPlayer sp, float frac, ResourceLocation simulatedFormId) {
        ServerLevel level = sp.serverLevel();
        // Ya tiene una sombra activa DE VERDAD (no una entrada colgada de una que ya
        // desapareció sin pasar por onDeath, p. ej. un /kill de admin).
        if (ACTIVE.containsKey(sp.getUUID())) {
            if (!stillTracked(sp)) ACTIVE.remove(sp.getUUID());
        }
        // Ni con otra prueba en marcha ni sin raza, y diciendo por qué.
        var why = TrainingSessions.blocked(sp);
        if (why != null) {
            com.hmc.zenkai.feature.notice.NoticePacket.send(sp, why);
            return null;
        }
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);

        // Contra lo que el jugador puede LIBERAR (techo de Ki Control), como los jefes, las oleadas y el sparring; medida contra
        // el 100 %, con un techo del 60 % la sombra «igual» pegaba casi el doble. El TP se paga al 100 % (trainingPay).
        double full = Math.max(1, simulatedPowerLevel(sp, att, simulatedFormId, 1.0));
        double released = Math.max(1, simulatedPowerLevel(sp, att, simulatedFormId,
                com.hmc.zenkai.feature.combat.entity.BossFight.releaseShare(sp)));
        long shadowPl = Math.max(1, Math.round(released * frac));

        // +1 en Y: delante de una cuesta la sombra podía nacer dentro del bloque de tierra; así cae sobre el suelo real.
        Vec3 pos = sp.position().add(sp.getLookAngle().normalize().scale(3.0)).add(0, 1.0, 0);
        ShadowCloneEntity shadow = create(sp, pos, sp.getYRot() + 180f, shadowPl, 1.0);
        if (shadow == null) return null;
        shadow.setTrainingPay(full / released);
        level.addFreshEntity(shadow);
        ACTIVE.put(sp.getUUID(), shadow.getUUID());

        sp.getData(ZenkaiDataAttachments.TRAINING.get()).setShadowSessionTp(0);
        return shadow;
    }

    /** Una sombra de {@code sp} con esa fuerza, con su kit y sus límites puestos, sin añadir al mundo. */
    static ShadowCloneEntity create(ServerPlayer sp, Vec3 pos, float yaw, long strength, double body) {
        ShadowCloneEntity shadow = ModEntities.SHADOW_CLONE.get().create(sp.serverLevel());
        if (shadow == null) return null;

        shadow.moveTo(pos.x, pos.y, pos.z, yaw, 0f);
        shadow.setOwner(sp);
        // El vuelo estilo Vex es solo la CAPACIDAD (shadow_clone.json can_fly:true) — el gate
        // real por-instancia es que el DUEÑO tenga la skill fly desbloqueada, pedido explícito
        // del usuario. Mismo query que ya usa el propio jugador (FlightSystem.tick()).
        shadow.setFlightAllowed(SkillEffects.canFly(sp));
        // Y pelea con SUS técnicas, su ki infuse y su parry (ShadowCloneEntity.mirrorOwnerKit): la sombra es su reflejo.
        shadow.mirrorOwnerKit(sp);

        // Stats en runtime ANTES de addFreshEntity: para cuando EntityJoinLevelEvent dispare,
        // EntitySpawnStatsHandler ve isInitialized()=true y no los pisa (ver su propio onJoin).
        setStrength(shadow, strength, body);
        return shadow;
    }

    /** Pone o cambia la fuerza de una sombra conservando su % de vida. {@code body}: parte de la vida que tendría un jugador así. */
    static void setStrength(ShadowCloneEntity shadow, long strength, double body) {
        EntityStats stats = shadow.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
        if (stats.isInitialized() && stats.getBodyMax() > 0) {
            // applyLevel saca el % de la vida vanilla: se iguala antes al del cuerpo, que es el que manda.
            shadow.setHealth(shadow.getMaxHealth() * stats.getBody() / stats.getBodyMax());
        }
        EntityStatDef def = new EntityStatDef(
                BuiltInRegistries.ENTITY_TYPE.getKey(ModEntities.SHADOW_CLONE.get()),
                com.hmc.zenkai.feature.combat.PowerLevel.shownFromStrength(strength),
                false,
                "balanced",
                0,
                new EnumMap<>(ZenkaiAttributes.class),
                body, 1.0,
                List.of(),
                true,
                "auto",
                List.of(),
                false, false); // canFly/canBlock aquí son irrelevantes: ZenkaiDefaultMob lee el vuelo del def del
                        // DATAPACK vía EntityStatsManager.get(id) (shadow_clone.json), no de este
                        // EntityStatDef local — este solo alimenta stats.applyDef (vida/daño/PL).
        stats.applyLevel(def, shadow, strength / com.hmc.zenkai.feature.combat.PowerLevel.STRENGTH_PER_POINT);
        shadow.setData(ZenkaiDataAttachments.ENTITY_STATS.get(), stats);
    }

    /** ¿Tiene una sombra activa ahora mismo? (La prueba de God Ki no deja empezar otra.) */
    public static boolean hasActive(ServerPlayer sp) {
        return ACTIVE.containsKey(sp.getUUID()) && stillTracked(sp);
    }

    /** Prueba de God Ki (GodKi.TRIAL_TAG): caer derribado a mitad de ella es perderla. */
    public static void checkTrialDowned(ServerPlayer sp) {
        UUID shadowId = ACTIVE.get(sp.getUUID());
        if (shadowId == null || !PlayerStatsAttachment.get(sp).flags().isDowned()) return;
        Entity e = find(sp, shadowId);
        if (e != null && e.getTags().contains(com.hmc.zenkai.feature.skilltree.GodKi.TRIAL_TAG)) despawnFor(sp);
    }

    /** ¿Sigue vivo el mob que rastreamos para este jugador? Si desapareció sin pasar por
     *  onDeath (chunk descargado y la entidad se limpió, /kill de un admin...) no dejamos la
     *  entrada colgada bloqueando una sesión nueva para siempre. */
    private static boolean stillTracked(ServerPlayer sp) {
        return find(sp, ACTIVE.get(sp.getUUID())) != null;
    }

    /** En cualquier dimensión: quien cambia de mundo la deja atrás, y buscarla solo en el suyo la dejaba huérfana. */
    @org.jetbrains.annotations.Nullable
    private static Entity find(ServerPlayer sp, @org.jetbrains.annotations.Nullable UUID id) {
        if (id == null) return null;
        for (ServerLevel level : sp.server.getAllLevels()) {
            Entity e = level.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) despawnFor(sp);
    }

    /**
     * PL simulado a SU maestría real de la forma pedida (0 si nunca la maestreó, igual que
     * cualquier otra consulta de maestría) — SIEMPRE se calcula así, BASE incluido
     * (FormRegistry.statPercent(BASE,...) ya da 0, así que el factor sale 1.0 solo, sin
     * necesitar un caso especial). Un id no desbloqueado/inventado/de otra raza cae a BASE antes
     * de calcular nada (`unlocked()` ya cubre BASE -> siempre true, y la rama divina vía
     * DivineForms.unlocked).
     *
     * A propósito NO devuelve el PL "real tal cual está el jugador ahora mismo" cuando se pide
     * BASE — un primer intento de esta función trataba BASE como sentinel de "usa mi PL actual",
     * lo que rompía la premisa del selector: si el jugador estaba transformado en SSJ y elegía
     * "Base" en la lista esperando simular una pelea SIN transformar, el PL no bajaba nada. Con
     * el cálculo uniforme, "Base" simula de verdad sus stats sin ninguna forma puesta, sea cual
     * sea su transformación real en ese instante.
     * Package-private (sin `private`): reusado también por ShadowPotentialRequestPacket para el
     * "TP potential: up to X" del selector, sin duplicar esta cuenta una tercera vez.
     *
     * @param share parte del poder que cuenta: 1.0 para lo que PAGA, {@code BossFight.releaseShare} para medir al rival. Va en el
     *              multiplicador y no sobre el PL porque la vida y el ki no dependen del % liberado.
     */
    static long simulatedPowerLevel(ServerPlayer sp, PlayerStatsAttachment att,
                                     ResourceLocation simulatedFormId, double share) {
        ResourceLocation formId = (simulatedFormId != null
                && (FormIds.BASE.equals(simulatedFormId) || FormAccess.usable(sp, simulatedFormId)))
                ? simulatedFormId : FormIds.BASE;
        PlayerFormAttachment formAtt = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        double mastery = formAtt.getFormMastery(formId);
        // La Saciedad del Majin es de su cuerpo, no de la forma: sin sumarla su sombra salía varias veces más floja.
        double statMult = 1.0 + FormRegistry.statPercent(formId, att.getRace(), mastery)
                + com.hmc.zenkai.feature.race.MajinSatiety.bonusWith(sp, formId);
        return att.getPowerLevelWithStatMultiplier(statMult * share);
    }

    /** La Sombra es un sparring personal (petición del usuario, 2026-10-11): sus golpes, su ki y
     *  sus áreas solo le hacen daño a su dueño. Un filtro aquí cubre cada ruta de daño a la vez;
     *  el daño que RECIBE lo filtra ShadowCloneEntity.isInvulnerableTo. */
    @SubscribeEvent
    public static void onShadowOutgoingDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) {
        if (e.getSource().getEntity() instanceof ShadowCloneEntity shadow && !shadow.mayHurt(e.getEntity())) {
            e.setCanceled(true);
        }
    }

    /** Después de EntityDeathRewardHandler: el total tiene que llevar ya el TP de la muerte. */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOW)
    public static void onShadowDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ShadowCloneEntity shadow)) return;
        // Muñeco de "/zenkai debug dummy": no es una sesión de Shadow Training, así que ni toca
        // ACTIVE ni actualiza el récord ni manda la pantalla de resultado.
        if (shadow.getTags().contains(ShadowCloneEntity.DEBUG_DUMMY_TAG)) return;
        if (shadow.getTags().contains(ShadowWaves.TAG)) return;
        UUID ownerId = shadow.getOwnerId();
        if (ownerId == null) return;
        ACTIVE.remove(ownerId, shadow.getUUID());

        if (!(shadow.level() instanceof ServerLevel level)) return;
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null) return;

        // Prueba de God Ki (skill tree F5): vencerla da God Ki; no es una sesión de entrenamiento.
        if (shadow.getTags().contains(com.hmc.zenkai.feature.skilltree.GodKi.TRIAL_TAG)) {
            com.hmc.zenkai.feature.skilltree.GodKi.onTrialWon(owner);
            return;
        }
        com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(owner, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.SHADOW_TRAINING_DONE);
        TrainingData td = owner.getData(ZenkaiDataAttachments.TRAINING.get());
        int earned = td.getShadowSessionTp();
        boolean record = earned > td.getBestShadowTp();
        if (record) td.setBestShadowTp(earned);
        com.hmc.zenkai.feature.notice.TpGainPacket.session(owner,
                net.minecraft.network.chat.Component.translatable("messages.zenkai.tp_source.shadow"), earned, 0, record);
    }

    /** Morir a mitad de sesión despawnea la sombra en vez de dejarla abandonada peleando
     *  contra nadie. */
    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) despawnFor(sp);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) despawnFor(sp);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) despawnFor(sp);
    }

    private static void despawnFor(ServerPlayer sp) {
        UUID shadowId = ACTIVE.remove(sp.getUUID());
        if (shadowId == null) return;
        Entity e = find(sp, shadowId);
        if (e != null && e.getTags().contains(com.hmc.zenkai.feature.skilltree.GodKi.TRIAL_TAG)) {
            com.hmc.zenkai.feature.skilltree.GodKi.onTrialLost(sp);
        }
        if (e != null) e.discard();
    }
}
