package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.event.tick.DownedSystem;
import com.hmc.zenkai.feature.combat.DashServer;
import com.hmc.zenkai.feature.longtransform.LongTransformProtection;
import com.hmc.zenkai.feature.party.PartyService;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.world.damagesource.DamageSource;
import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.content.entity.misc.TrainingDroneEntity;
import com.hmc.zenkai.content.entity.misc.TrainingDummyEntity;
import com.hmc.zenkai.content.entity.technique.AbsorbMassEntity;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.event.tick.TickCtx;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSplitEvent;
import org.joml.Vector3f;

/**
 * Absorción del Majin (diseño aceptado 2026-10-24, Notas: trabajo/pendientes/vision-y-backlog.md): la
 * técnica INNATA de la raza ({@code PhysicalTechnique.ABSORB}, {@code innate_race: majin}), sin comprarla y sin tecla
 * propia: se enlaza a una casilla de combate como cualquier técnica física. El Majin ARROJA una masa del color de su
 * piel ({@link AbsorbMassEntity}); la primera criatura que toca se evalúa AL IMPACTO ({@link #onMassHit}) y, si cumple
 * la regla, es absorbida y suma MASA. Alcance, estamina y enfriamiento son los del JSON de la técnica
 * (physical/absorb.json); además cuesta un % del ki máximo ({@code majin.absorb_ki_cost_percent}).
 *
 * REGLA de absorber (en ServerConfig, {@code majin.*}), con el PL del Majin frente al del objetivo:
 *  - DOMINADO (solo criaturas): el Majin tiene {@code absorb_dominant_pl_ratio} veces el PL del objetivo o más -> se
 *    absorbe aunque esté sano. A un jugador, derribado o bajo el umbral de vida de la regla siguiente.
 *  - Si no, el objetivo debe estar por debajo de {@code absorb_max_health_percent} de su vida (un jefe, de {@link #BOSS_MAX_HEALTH}).
 *    Da igual lo fuerte que sea: el tope de ×1,5 se quitó a petición del usuario (2026-12-25), porque quien ya lo dejó así ganó la pelea.
 * Mobs siempre; jugadores solo con {@code majin.absorb_pvp}.
 *
 * El golpe no es instantáneo (2026-12-14): la masa envuelve a la presa, que se puede soltar, y el premio llega cuando
 * vuelve al Majin ({@link AbsorbMassEntity}).
 *
 * SIMPLIFICADO (2026-12-20): tragar es INSTANTÁNEO. Sin huecos, sin digestión, sin pilas de masa ni rasgos permanentes. La presa
 * paga al momento: (1) puntos de atributo del catálogo la PRIMERA vez por tipo ({@link MajinCatalog}), (2) la barra de
 * Saciedad, una décima parte si repite tipo ({@link MajinSatiety#fillForPoints}), y (3) la técnica física que supiera, copiada
 * para siempre ({@link PreyPowers#keepNow}). Repetir un tipo no vuelve a dar puntos.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MajinAbsorption {
    private MajinAbsorption() {}

    /** Presa envuelta o a medio volverse dulce: ni se le hace daño ni lo hace (un slime pega con solo rozar). */
    @SubscribeEvent
    public static void onCocoonedHurt(LivingIncomingDamageEvent e) {
        if (!e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (isHeld(e.getEntity()) || (e.getSource().getEntity() instanceof LivingEntity a && isHeld(a)))) {
            e.setCanceled(true);
        }
    }

    private static boolean isHeld(LivingEntity e) {
        return AbsorbMassEntity.isCocooned(e) || MajinCandyBeam.isTurning(e);
    }

    /** Marca en la presa que se está tragando: un slime o cubo de magma no deja crías. */
    private static final String SWALLOWED = "zenkai_swallowed";

    @SubscribeEvent
    public static void onSwallowedSplit(MobSplitEvent e) {
        if (e.getParent().getPersistentData().getBoolean(SWALLOWED)) e.setCanceled(true);
    }


    /** Velocidad de la masa en bloques por tick. */
    private static final double MASS_SPEED = 0.9;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    private static ResourceLocation formOf(Player p) {
        return p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
    }

    // ── Reforma (Saciedad III) ───────────────────────────────────────────────

    /** Fracción del body máximo que devuelve una Reforma (antes 3 fichas × 15 %). */
    public static final double REFORM_BODY_FRACTION = 0.45;

    /**
     * «Reforma»: un golpe que iba a derribar a un Majin de Saciedad III lo recompone con el 45 % del cuerpo gastando barra (enfriamiento
     * {@code majin.reform_cooldown_seconds}). Lo llama CombatZenkaiHooks en la rama de derribo normal; el golpe único que mata a un inmortal
     * NO pasa por aquí (regla del usuario: Majin + inmortalidad no puede ser irrompible).
     *
     * @return true si se recompuso y no debe caer.
     */
    public static boolean tryReform(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (att.getRace() != Race.MAJIN || MajinSatiety.activeGrade(sp) < 3) return false;
        PlayerStateFlags f = att.flags();
        long now = sp.level().getGameTime();
        if (f.isDowned() || now < f.getMajinReformReadyAt() || f.getSatiety() < MajinSatiety.REFORM_COST) return false;
        f.setSatiety(f.getSatiety() - MajinSatiety.REFORM_COST);

        att.setBody(Math.max(1, (int) Math.round(att.getBodyMax() * REFORM_BODY_FRACTION)));
        f.setMajinReformReadyAt(now + ServerConfig.majinReformCooldownSeconds() * 20L);

        impactFx(sp.serverLevel(), sp, massColor(sp), true);
        // Charco quieto mientras se rehace (no se le puede herir: MajinReform).
        com.hmc.zenkai.feature.combat.StunState.hold(sp, MajinReform.TICKS, false);
        sp.displayClientMessage(Component.translatable("messages.zenkai.absorb.reform"), true);
        PlayerLifeCycle.sync(sp);
        return true;
    }

    // ── Lanzar la masa ───────────────────────────────────────────────────────

    /**
     * Comprobación PREVIA de la técnica (PhysicalCombatServer.checkStart, antes de gastar estamina o enfriamiento):
     * ser Majin y tener el ki que cuesta. Si falla avisa en la action bar. A QUIÉN se puede absorber se decide al
     * IMPACTO, no aquí: la masa se arroja y vuela.
     */
    public static boolean canThrow(ServerPlayer sp) {
        if (!ServerConfig.majinAbsorbEnabled()) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return false;
        if (att.getRace() != Race.MAJIN) {
            sp.displayClientMessage(Component.translatable("messages.zenkai.absorb.not_majin"), true);
            return false;
        }
        if (att.getEnergy() < kiCost(att)) {
            sp.displayClientMessage(Component.translatable("messages.zenkai.absorb.no_ki"), true);
            return false;
        }
        return true;
    }

    static int kiCost(PlayerStatsAttachment att) {
        return (int) Math.round(att.getEnergyMax() * ServerConfig.majinAbsorbKiCostPct() / 100.0);
    }

    /** Color de la masa: la piel del Majin (el tono que haya elegido). */
    public static int massColor(ServerPlayer sp) {
        return PlayerVisualAttachment.get(sp).getSkinColorRgb() & 0xFFFFFF;
    }

    /**
     * Ejecución de la técnica (PhysicalCombatServer.execute, case ABSORB), ya pagada su estamina y puesto su
     * enfriamiento: cobra el ki y arroja la masa hacia donde mira.
     */
    public static void throwMass(ServerPlayer sp) {
        throwMass(sp, 1.0);
    }

    /** {@code reach}: multiplicador de alcance por la carga (PhysicalTechnique.rangeChargeMult). */
    public static void throwMass(ServerPlayer sp, double reach) {
        if (!canThrow(sp)) return;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.consumeEnergy(kiCost(att));
        // Una sola masa suelta por Majin: la anterior que siga por ahí se deshace al arrojar otra.
        for (AbsorbMassEntity old : sp.serverLevel().getEntities(ModEntities.ABSORB_MASS.get(),
                m -> m.isIdleMassOf(sp.getUUID()))) old.discard();
        double range = PhysicalTechnique.ABSORB.range() * reach;
        Vec3 look = sp.getLookAngle();
        AbsorbMassEntity mass = new AbsorbMassEntity(ModEntities.ABSORB_MASS.get(), sp.level());
        mass.configure(sp, (int) Math.ceil(range / MASS_SPEED), look.scale(MASS_SPEED), massColor(sp));
        Vec3 start = sp.getEyePosition().add(look.scale(0.8)).add(0, -0.45, 0);
        mass.setPos(start.x, start.y, start.z);
        mass.setYRot(sp.getYRot());
        sp.level().addFreshEntity(mass);
        sp.level().playSound(null, sp.blockPosition(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    // ── Impacto, capullo y premio ────────────────────────────────────────────

    /**
     * A un jefe solo se le puede tragar cuando agoniza, le saques el PL que le saques (decisión del usuario, 2026-12-25: 25 %; antes
     * 10 %).     */
    public static final double BOSS_MAX_HEALTH = 0.25;

    /** Lo que queda de una presa ya muerta, para pagar el premio cuando la masa vuelve. */
    public record Prey(EntityType<?> type, Component name, long powerLevel, Race race, String victim, String techs) {
        public Prey(EntityType<?> type, Component name, long powerLevel, Race race) { this(type, name, powerLevel, race, "", ""); }
        public Prey(EntityType<?> type, Component name, long powerLevel) { this(type, name, powerLevel, null); }
    }

    /**
     * Criaturas que nunca se tragan: maestros y demás NPC invulnerables, mascotas con dueño, soportes de armadura,
     * muñecos, clones (la sombra de entrenamiento), drones y lo que lleve el tag {@code zenkai:absorb_immune} (cuerpos de
     * jugador, nubes voladoras). El dragón del End tampoco: matarlo por aquí se saltaría su muerte y el portal.
     */
    private static boolean untouchable(ServerPlayer owner, LivingEntity target) {
        if (target instanceof ZenkaiDefaultNPC || target instanceof ArmorStand || target instanceof EnderDragon
                || target instanceof TrainingDummyEntity || target instanceof ShadowCloneEntity
                || target instanceof TrainingDroneEntity || target.getType().is(ModTags.EntityTypes.ABSORB_IMMUNE)) return true;
        if (target instanceof OwnableEntity pet && pet.getOwnerUUID() != null) return true;
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) return true;
        // Un jugador tragado muere sin pasar por la tubería de daño (consume): lo que allí lo protegería se mira aquí.
        if (target instanceof ServerPlayer victim && (!owner.canHarmPlayer(victim)
                || PartyService.friendlyFireBlocked(owner, victim)
                || LongTransformProtection.isProtected(victim)
                || PlayerStatsAttachment.get(victim).isInOtherworld())) return true;
        return target.isInvulnerableTo(owner.damageSources().playerAttack(owner));
    }

    /** ¿Podría este Majin tragarse alguna vez a {@code target}, dejando aparte PL, vida y lo pasajero? */
    static boolean canEverSwallow(ServerPlayer owner, LivingEntity target) {
        return !untouchable(owner, target) && !(target instanceof ServerPlayer && !ServerConfig.majinAbsorbPvp());
    }

    /** Por qué NO se puede absorber a {@code target} (clave de lang) o null si SÍ. */
    public static String refusal(ServerPlayer owner, LivingEntity target) {
        if (untouchable(owner, target) || AbsorbMassEntity.isCocooned(target) || MajinCandyBeam.isTurning(target)) return "messages.zenkai.absorb.impossible";
        if (target instanceof ServerPlayer && !ServerConfig.majinAbsorbPvp()) return "messages.zenkai.absorb.pvp_off";
        long myPl = Math.max(1L, PlayerStatsAttachment.get(owner).getPowerLevel());
        long theirPl = powerLevelOf(target);
        boolean boss = MajinCatalog.isBoss(target.getType());
        // A un jugador derribado se le traga sea cual sea su PL: ya está vencido.
        boolean player = target instanceof ServerPlayer;
        if (target instanceof ServerPlayer v && PlayerStatsAttachment.get(v).flags().isDowned()) return null;
        // DOMINADO: el Majin le saca suficiente ventaja y se lo traga aunque esté sano. Solo criaturas: a un jefe nunca, y
        // a un jugador tampoco, porque tragarlo es muerte directa y con el PvP encendido de fábrica mataba a un sano sin aviso.
        if (!boss && !player && myPl >= theirPl * ServerConfig.majinAbsorbDominantPlRatio()) return null;
        double maxHealth = boss ? BOSS_MAX_HEALTH : ServerConfig.majinAbsorbMaxHealthPct() / 100.0;
        return healthRatio(target) > maxHealth ? "messages.zenkai.absorb.too_healthy" : null;
    }

    /** Fracción de vida que le queda. A un jugador con raza se le mira el Body: sus corazones solo lo espejan si la config quiere. */
    private static double healthRatio(LivingEntity target) {
        if (target instanceof ServerPlayer p && ModGameRules.enableRaceBoosts(p.server)) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
            if (att.isRaceChosen() && att.getBodyMax() > 0) return att.getBody() / (double) att.getBodyMax();
        }
        return target.getHealth() / (double) target.getMaxHealth();
    }

    /** La masa alcanzó a {@code target}. @return true si puede envolverlo; si no, avisa y salpica. */
    public static boolean tryCatch(ServerPlayer owner, LivingEntity target) {
        String refused = refusal(owner, target);
        // En plena Evasiva o embestida no hay quien lo agarre.
        if (refused == null && target instanceof ServerPlayer p
                && (PhysicalCombatServer.hasIFrames(p.getUUID()) || DashServer.hasIFrames(p))) {
            refused = "messages.zenkai.absorb.dodged";
        }
        if (refused != null) {
            double limit = MajinCatalog.isBoss(target.getType()) ? BOSS_MAX_HEALTH : ServerConfig.majinAbsorbMaxHealthPct() / 100.0;
            owner.displayClientMessage(refused.endsWith("too_healthy")
                    ? Component.translatable(refused, com.hmc.zenkai.util.ZenkaiNumbers.percent(limit),
                            com.hmc.zenkai.util.ZenkaiNumbers.percent(healthRatio(target)))
                    : Component.translatable(refused), true);
            impactFx(owner.serverLevel(), target, massColor(owner), false);
            return false;
        }
        owner.serverLevel().playSound(null, target.blockPosition(), SoundEvents.SLIME_BLOCK_HIT, SoundSource.PLAYERS, 1.0f, 0.7f);
        return true;
    }

    /** Fin del capullo: mata a la presa. @return lo que la masa lleva de vuelta, o null si no se la pudo tragar. */
    public static Prey consume(ServerPlayer owner, LivingEntity target) {
        // Gancho de addons: cancelable, antes de matar al objetivo (ver MajinAbsorbEvent).
        if (net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new com.hmc.zenkai.api.event.MajinAbsorbEvent(owner, target)).isCanceled()) {
            impactFx(owner.serverLevel(), target, massColor(owner), false);
            return null;
        }
        Race race = MajinCatalog.raceOf(target);
        // Qué sabía la presa se mira ANTES de matarla: después ya no hay mob que preguntar.
        Prey prey = new Prey(target.getType(), MajinCatalog.preyName(target.getType(), race), powerLevelOf(target), race,
                target instanceof ServerPlayer v ? v.getUUID().toString() : "",
                PreyPowers.encode(PreyPowers.candidates(target)));
        impactFx(owner.serverLevel(), target, massColor(owner), true);
        DamageSource cause = owner.damageSources().playerAttack(owner);
        // A un jugador se le mata directo, sin derribado. Con hurt() no vale: la tubería de combate cambia la cifra por la de
        // un puñetazo del Majin, así que la presa se quedaba en pie o derribada y no había premio. Lo salvan un tótem o su
        // Reforma (a un inmortal la Reforma no le vale, igual que ante un golpe overkill).
        if (target instanceof ServerPlayer victim) {
            if (!PlayerStatsAttachment.get(victim).isImmortal() && tryReform(victim)) return null;
            return DownedSystem.killOutright(victim, cause) ? prey : null;
        }
        // Muere como si lo hubiera matado el Majin (TP y botín normales); a un mob que lo aguante se le fuerza.
        target.getPersistentData().putBoolean(SWALLOWED, true);
        target.hurt(cause, Float.MAX_VALUE);
        if (target.isAlive()) target.kill();
        // Jefes de otros mods con tope de daño por golpe o fases de «no muero todavía»: hurt y kill no bastan.
        if (target.isAlive()) {
            target.setHealth(0f);
            target.die(cause);
        }
        if (!target.isAlive()) return prey;
        target.getPersistentData().remove(SWALLOWED);
        return null;
    }

    /**
     * Tragar alimenta, también al repetir presa: de 6 a 14 puntos según lo que dé su tipo; un jefe llena la barra. Aparte de
     * {@link #reward} porque el dulce del Rayo ya trae su propia comida y alimentaría dos veces a quien lo hizo.
     */
    public static void feed(ServerPlayer owner, Prey prey) {
        owner.getFoodData().eat(MajinCatalog.isBoss(prey.type()) ? 20 : Math.min(14, 6 + MajinCatalog.pointsOf(prey.type())), 0.6f);
    }

    /** La masa volvió al Majin: la presa paga AL INSTANTE (catálogo, barra y técnica). */
    public static void reward(ServerPlayer owner, Prey prey) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(owner);
        if (att.getRace() != Race.MAJIN) return;
        boolean isNew = !att.flags().getAbsorbedTypes().contains(MajinCatalog.key(prey.type(), prey.race()));
        MajinSatiety.add(att, MajinSatiety.fillFor(MajinSatiety.grade(owner), MajinCatalog.pointsOf(prey.type()), isNew));
        if (isNew) {
            MajinCatalog.record(owner, prey.type(), prey.race());
            owner.displayClientMessage(newTypeMessage(prey), true);
        } else {
            owner.displayClientMessage(Component.translatable("messages.zenkai.absorb.repeat", prey.name()), true);
        }
        PreyPowers.keepNow(owner, prey.techs());
        owner.serverLevel().playSound(null, owner.blockPosition(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 1.0f, 0.5f);
        PlayerLifeCycle.sync(owner);
    }

    /** «Nueva presa: Araña (DEX: +2)». */
    private static Component newTypeMessage(Prey prey) {
        MutableComponent gains = Component.empty();
        boolean first = true;
        for (var e : MajinCatalog.yieldFor(prey.type()).entrySet()) {
            if (e.getValue() <= 0) continue;
            if (!first) gains.append(", ");
            gains.append(Component.translatable(attributeKey(e.getKey()), "+" + e.getValue()));
            first = false;
        }
        return Component.translatable("messages.zenkai.absorb.new_type", prey.name(), gains);
    }

    public static String attributeKey(ZenkaiAttributes a) {
        return switch (a) {
            case STRENGTH -> "attribute.zenkai.str";
            case DEXTERITY -> "attribute.zenkai.dex";
            case CONSTITUTION -> "attribute.zenkai.con";
            case WILLPOWER -> "attribute.zenkai.wil";
            case SPIRIT -> "attribute.zenkai.spi";
            case MIND -> "attribute.zenkai.mnd";
        };
    }

    /** PL del objetivo: el de su EntityStats si lo tiene, el de un jugador, o su vida máxima por el factor vainilla. */
    public static long powerLevelOf(LivingEntity e) {
        if (e instanceof ServerPlayer other) return Math.max(1L, PlayerStatsAttachment.get(other).getPowerLevel());
        if (e.hasData(ZenkaiDataAttachments.ENTITY_STATS.get())) {
            EntityStats st = e.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
            if (st.isInitialized()) return st.getPowerLevel();
        }
        return Math.max(1L, Math.round(e.getMaxHealth() * ServerConfig.vanillaPowerLevelFactor()));
    }

    /** Estallido de masa sobre el objetivo: se traga (absorbido) o salpica y se disuelve (rechazado). */
    private static void impactFx(ServerLevel level, LivingEntity target, int rgb, boolean absorbed) {
        Vector3f color = new Vector3f(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f);
        DustParticleOptions dust = new DustParticleOptions(color, 1.6f);
        Vec3 c = target.position().add(0, target.getBbHeight() * 0.5, 0);
        level.sendParticles(dust, c.x, c.y, c.z, absorbed ? 36 : 14, 0.4, 0.5, 0.4, absorbed ? 0.04 : 0.02);
        level.playSound(null, target.blockPosition(), absorbed ? SoundEvents.HONEY_BLOCK_SLIDE : SoundEvents.SLIME_BLOCK_HIT,
                SoundSource.PLAYERS, 1.0f, absorbed ? 0.5f : 0.8f);
    }
}
