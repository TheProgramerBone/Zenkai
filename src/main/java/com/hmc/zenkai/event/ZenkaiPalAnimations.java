package com.hmc.zenkai.event;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.TechniqueAnimSets;
import com.hmc.zenkai.client.ZenkaiTransitions;
import com.hmc.zenkai.feature.pose.CombatPose;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.feature.technique.TechniqueAnimOverride;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import com.zigythebird.playeranimcore.enums.PlayState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;

public final class ZenkaiPalAnimations {
    private ZenkaiPalAnimations() {}

    /**
     * Política de 1ª persona. Los brazos vanilla van APAGADOS cuando hay cuerpo racial.
     * PAL (PlayerModelMixin, inject at RETURN de setupAnim) apaga cada una de las partes del modelo
     * en la pasada FP y vuelve a encender rightArm/leftArm — y con ellos sus mangas de segunda
     * capa — según esta configuración. Corre DESPUÉS de cualquier evento o mixin nuestro, así
     * que la visibilidad de los brazos SOLO se controla desde aquí; intentar apagarlos con
     * setAllVisible() o cancelando renderToBuffer no sirve de nada.
     * Con cuerpo racial los brazos los aporta el chestplate geo (armorLeftArm/armorRightArm)
     * a través de HumanoidArmorLayer, que es una de las dos únicas render layers que PAL deja
     * pasar en la pasada FP. Sin cuerpo racial se dejan los brazos vanilla o el jugador se
     * queda manco.
     */
    private static final FirstPersonConfiguration FP_RACIAL = new FirstPersonConfiguration()
            .setShowLeftArm(true)
            .setShowRightArm(true)
            .setShowLeftItem(true)
            .setShowRightItem(true)
            .setShowArmor(true);

    private static final FirstPersonConfiguration FP_VANILLA = new FirstPersonConfiguration()
            .setShowLeftArm(true)
            .setShowRightArm(true)
            .setShowLeftItem(true)
            .setShowRightItem(true)
            .setShowArmor(true);

    public static PlayerAnimationController newFirstPersonController(AbstractClientPlayer player) {
        PlayerAnimationController c = new PlayerAnimationController(
                player, (controller, state, animSetter) -> PlayState.STOP);
        c.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
        c.setFirstPersonConfiguration(FP_VANILLA); // se corrige en el primer tick
        return c;
    }

    /**
     * Capas cuya pose se sostiene mientras el jugador puede andar (ki, bloqueo, pose de combate): mismo controlador que
     * {@link #newFirstPersonController}, pero las piernas vuelven a la caminata vanilla al moverse (ver LegReleaseController).
     */
    public static PlayerAnimationController newLegReleaseController(AbstractClientPlayer player) {
        PlayerAnimationController c = new com.hmc.zenkai.client.LegReleaseController(
                player, (controller, state, animSetter) -> PlayState.STOP);
        c.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
        c.setFirstPersonConfiguration(FP_VANILLA); // se corrige en el primer tick
        return c;
    }

    /**
     * La capa de vuelo usa un controlador propio que aplica la orientación dinámica encima de
     * la animación. Misma política de 1ª persona que las demás: applyFirstPersonPolicy itera
     * ZenkaiPalLayers.ALL, así que esta capa también recibe la configuración al cambiar.
     */
    public static PlayerAnimationController newFlightController(AbstractClientPlayer player) {
        var c = new com.hmc.zenkai.client.fly.FlyAnimationController(
                player, (controller, state, animSetter) -> PlayState.STOP);
        // FUERA de la 1ª persona, a diferencia de las otras cinco capas. La pose de vuelo pone
        // los brazos extendidos a la altura del pecho, y en boost el cuerpo se tumba 90°: en
        // primera persona eso es el torso cruzando el plano de cámara. Con NONE, volando se
        // ven las manos vanilla y el cuerpo sigue animándose para los demás.
        c.setFirstPersonMode(FirstPersonMode.NONE);
        c.setFirstPersonConfiguration(FP_VANILLA);
        return c;
    }

    /**
     * Clips que NUNCA se ven en 1ª persona (el resto de jugadores sí los ve). Para añadir otro,
     * basta con meter aquí su id: applyFirstPersonModes lo apaga solo mientras ese clip sea el
     * actual de su capa. Beast: la pose agresiva de forzar tapa media pantalla pegada a la cámara.
     */
    private static final java.util.Set<ResourceLocation> THIRD_PERSON_ONLY = new java.util.HashSet<>();

    // ── Swing de ataque vanilla sobre capas que mandan en los brazos ─────────────────────────
    /** Ajustes del swing (1.0 = idéntico a vanilla). Un solo sitio para calibrarlo a ojo. */
    private static final float SWING_PITCH_MUL = 1.0f;   // cuánto levanta/baja el brazo
    private static final float SWING_YAW_MUL   = 1.0f;   // cuánto lo cruza hacia dentro
    private static final float SWING_ROLL_MUL  = 1.0f;   // cuánto lo abre hacia fuera

    /**
     * El clic de ataque vanilla (swing) SÍ mueve el brazo que ataca aunque una capa PAL mande sobre
     * los brazos. Causa: PAL arranca cada hueso con la pose vanilla (que ya incluye el swing) pero
     * el clip SUSTITUYE la rotación del brazo (copyOtherBoneIfNotDisabled), así que el brazo se
     * quedaba quieto mientras el torso —que el clip no toca— sí giraba con el swing. Se SUMA
     * encima del brazo animado la misma rotación que HumanoidModel#setupAttackAnimation añade al
     * brazo que golpea (mano que ataca + brazo principal). Lo llama el controlador de la capa
     * desde get3DTransformRaw; hoy solo el de vuelo (FlyAnimationController).
     */
    public static void applyVanillaSwing(AbstractClientPlayer p, com.zigythebird.playeranimcore.bones.PlayerAnimBone bone) {
        boolean rightBone = "right_arm".equals(bone.getName());
        if (!rightBone && !"left_arm".equals(bone.getName())) return;

        float partial = net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        float t = p.getAttackAnim(partial);
        if (t <= 0f) return;

        net.minecraft.world.entity.HumanoidArm arm = p.swingingArm == net.minecraft.world.InteractionHand.MAIN_HAND
                ? p.getMainArm() : p.getMainArm().getOpposite();
        if ((arm == net.minecraft.world.entity.HumanoidArm.RIGHT) != rightBone) return;

        // Copia de HumanoidModel#setupAttackAnimation (1.21.1).
        float twist = net.minecraft.util.Mth.sin(net.minecraft.util.Mth.sqrt(t) * net.minecraft.util.Mth.TWO_PI)
                * 0.2f * (arm == net.minecraft.world.entity.HumanoidArm.LEFT ? -1f : 1f);
        float f1 = 1f - t;
        f1 *= f1;
        f1 *= f1;
        f1 = 1f - f1;
        float f2 = net.minecraft.util.Mth.sin(f1 * net.minecraft.util.Mth.PI);
        float headX = p.getXRot() * net.minecraft.util.Mth.DEG_TO_RAD;
        float f3 = net.minecraft.util.Mth.sin(t * net.minecraft.util.Mth.PI) * -(headX - 0.7f) * 0.75f;
        bone.rotX -= (f2 * 1.2f + f3) * SWING_PITCH_MUL;
        bone.rotY += twist * 2f * SWING_YAW_MUL;
        bone.rotZ += net.minecraft.util.Mth.sin(t * net.minecraft.util.Mth.PI) * -0.4f * SWING_ROLL_MUL;
    }

    /** Último modo aplicado por controlador (clave = el controlador mismo: al reaparecer o
     *  reconectar el jugador local es otra entidad con controladores nuevos, y un "ya aplicado"
     *  guardado solo como booleano se lo saltaría). */
    private static final java.util.Map<PlayerAnimationController, FirstPersonMode> LAST_FP_MODE =
            new java.util.WeakHashMap<>();

    /**
     * Modo de 1ª persona de cada capa, decidido por tick para el jugador local. FLY queda fuera:
     * va siempre en NONE (ver newFlightController). Una capa va en NONE (manos vanilla, sin
     * pasada corporal de PAL) cuando:
     *  - vuelo rápido (Ctrl) activo: la pasada corporal de PAL se rompe con el cuerpo tumbado, así
     *    que NINGUNA animación se ve en 1ª persona salvo las de la capa de vuelo, que ya es NONE;
     *    volar normal sí es seguro y no entra aquí;
     *  - su clip actual está en THIRD_PERSON_ONLY;
     *  - es la capa de ki y la opción de cliente "animaciones de ki en 1ª persona" está apagada.
     * Consecuencia conocida de NONE: sin pasada corporal no hay huesos de mano que leer, así que
     * la bola de carga cae a su posición de respaldo delante de la cámara (ver
     * Guía: jugador/animaciones-y-modelos.md, "PAL filtra las capas...").
     */
    private static void applyFirstPersonModes(AbstractClientPlayer player) {
        boolean fastFlight = com.hmc.zenkai.client.ClientZenkaiPalTick.fastFlightMode;
        boolean kiFp = com.hmc.zenkai.config.ClientConfig.kiFirstPersonAnimations();
        for (ResourceLocation layer : ZenkaiPalLayers.ALL) {
            if (layer.equals(ZenkaiPalLayers.FLY_LAYER)) continue;
            var c = (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, layer);
            if (c == null) continue;
            ResourceLocation clip = ZenkaiTransitions.currentClip(c);
            boolean fp = !fastFlight && (clip == null || !THIRD_PERSON_ONLY.contains(clip));
            // Derribado: el cuerpo está tumbado (pose de nado) y la pasada corporal de PAL se rompe así; en 1ª persona, manos vanilla.
            if (layer.equals(ZenkaiPalLayers.DOWNED_LAYER)) fp = false;
            if (layer.equals(ZenkaiPalLayers.KI_LAYER)) fp &= kiFp;
            FirstPersonMode mode = fp ? FirstPersonMode.THIRD_PERSON_MODEL : FirstPersonMode.NONE;
            if (LAST_FP_MODE.put(c, mode) != mode) c.setFirstPersonMode(mode);
        }
    }

    /** Último valor aplicado al jugador local (evita reescribir las cinco capas cada tick). */
    private static Boolean lastFpPolicy = null;

    /**
     * ÚNICO sitio donde se decide la configuración FP. Se llama una vez por tick para el
     * jugador local; solo escribe cuando el estado cambia (elegir raza, activar/desactivar
     * la skin racial, cambiar de forma sin cuerpo propio).
     */
    public static void applyFirstPersonPolicy(AbstractClientPlayer player) {
        applyFirstPersonModes(player);
        boolean racial = com.hmc.zenkai.feature.race.ZenkaiFirstPersonBody.hasRacialBody(player);
        if (lastFpPolicy != null && lastFpPolicy == racial) return;
        lastFpPolicy = racial;

        FirstPersonConfiguration cfg = racial ? FP_RACIAL : FP_VANILLA;
        for (ResourceLocation layer : ZenkaiPalLayers.ALL) {
            var c = (PlayerAnimationController) PlayerAnimationAccess
                    .getPlayerAnimationLayer(player, layer);
            if (c != null) c.setFirstPersonConfiguration(cfg);
        }
    }

    public static final ResourceLocation TRANSFORMATION_1 =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.transformation1");
    public static final ResourceLocation TRANSFORMATION_2 =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.transformation2");

    private static final ResourceLocation BLOCK_ANIM =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.block");


    public static PlayerAnimationController controller(AbstractClientPlayer player) {
        return (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, ZenkaiPalLayers.TRANSFORM_LAYER);
    }

    public static PlayerAnimationController flyController(AbstractClientPlayer player) {
        return (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, ZenkaiPalLayers.FLY_LAYER);
    }

    public static void playFly(AbstractClientPlayer player, ResourceLocation anim) {
        ZenkaiTransitions.play(flyController(player), anim, ZenkaiTransitions.FLY);
    }

    public static void stopFly(AbstractClientPlayer player) {
        ZenkaiTransitions.stop(flyController(player), ZenkaiTransitions.FLY);
    }

    public static void playTransformStart(AbstractClientPlayer player) {
        ZenkaiTransitions.play(controller(player), TRANSFORMATION_1, ZenkaiTransitions.TRANSFORM);
    }

    public static void playTransformLoop(AbstractClientPlayer player) {
        // start -> loop también funde: sin esto el salto al loop es un tirón visible.
        ZenkaiTransitions.play(controller(player), TRANSFORMATION_2, ZenkaiTransitions.TRANSFORM);
    }

    public static void stopTransform(AbstractClientPlayer player) {
        ZenkaiTransitions.stop(controller(player), ZenkaiTransitions.TRANSFORM);
    }

    public static PlayerAnimationController blockController(AbstractClientPlayer player) {
        return (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, ZenkaiPalLayers.BLOCK_LAYER);
    }

    private static final ResourceLocation BLOCK_SHIELD_LEFT =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.block_shield_left");
    private static final ResourceLocation BLOCK_SHIELD_RIGHT =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.block_shield_right");

    public static void playBlock(AbstractClientPlayer player) {
        // Con un escudo de ki materializado la defensa es la de vanilla con escudo: solo el brazo del escudo
        // (la mano secundaria) se levanta; el otro queda libre para el arma.
        ResourceLocation anim = BLOCK_ANIM;
        if (com.hmc.zenkai.feature.combat.GuardHands.hasKiShield(player)) {
            anim = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT
                    ? BLOCK_SHIELD_LEFT : BLOCK_SHIELD_RIGHT;
        }
        ZenkaiTransitions.play(blockController(player), anim, ZenkaiTransitions.BLOCK_IN);
    }

    public static void stopBlock(AbstractClientPlayer player) {
        // El fundido de salida NO retrasa el input: dejar de defender ya se resolvió en
        // servidor cuando esto se ejecuta. Es solo la representación la que se toma 4 ticks.
        ZenkaiTransitions.stop(blockController(player), ZenkaiTransitions.BLOCK_OUT);
    }

    // ── Posturas sobre la nube ───────────────────────────────────────────────
    public static void playRide(AbstractClientPlayer player,
                                com.hmc.zenkai.content.entity.misc.AbstractKintounEntity.RidePose pose) {
        var c = (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, ZenkaiPalLayers.RIDE_LAYER);
        if (pose == com.hmc.zenkai.content.entity.misc.AbstractKintounEntity.RidePose.NONE) {
            ZenkaiTransitions.stop(c, ZenkaiTransitions.COMBAT);
        } else {
            ZenkaiTransitions.play(c, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                    "zenkai.nimbus_" + pose.name().toLowerCase(java.util.Locale.ROOT)), ZenkaiTransitions.COMBAT);
        }
    }

    // ── Posturas de la rueda (feature/pose/CombatPose) ───────────────────────
    public static PlayerAnimationController combatController(AbstractClientPlayer player) {
        return (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player, ZenkaiPalLayers.COMBAT_LAYER);
    }

    private static ResourceLocation poseClip(CombatPose pose) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + pose.clip());
    }

    public static void playPoseLoop(AbstractClientPlayer player, CombatPose pose) {
        ZenkaiTransitions.play(combatController(player), poseClip(pose), ZenkaiTransitions.COMBAT);
    }

    public static void stopCombatIdle(AbstractClientPlayer player) {
        ZenkaiTransitions.stop(combatController(player), ZenkaiTransitions.COMBAT);
    }

    // ── Técnicas físicas: una animación one-shot por técnica (sin loop):
    //    "zenkai.phys_dash_punch", "zenkai.phys_heavy_blow", "zenkai.phys_barrage",
    //    "zenkai.phys_kiai" (orden = PhysicalTechnique.ordinal()). ──
    private static final ResourceLocation[] PHYS_ANIMS;
    static {
        var vals = PhysicalTechnique.values();
        PHYS_ANIMS = new ResourceLocation[vals.length];
        for (int i = 0; i < vals.length; i++) {
            PHYS_ANIMS[i] = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                    "zenkai.phys_" + vals[i].name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    public static void playPhysical(AbstractClientPlayer player, PhysicalTechnique t) {
        playPhysical(player, t, 0);
    }

    /** {@code fromTick}: ticks que el clip arranca ya avanzado (estado de un jugador remoto que llegó tarde, ver
     *  ClientZenkaiPalTick.lateTicks); 0 = desde el principio. */
    public static void playPhysical(AbstractClientPlayer player, PhysicalTechnique t, int fromTick) {
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        // 2 ticks: el golpe tiene que salir seco. Fundir más se siente como lag.
        ResourceLocation clip = PHYS_ANIMS[t.ordinal()];
        // El agarre se hace con la mano contraria a la principal (PhysicalCombatServer.grabHand): zurdo = clip espejado.
        if (t == PhysicalTechnique.GRAB && player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT) {
            clip = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.phys_grab_r");
        }
        // El golpe pesado va con la mano principal: zurdo = clip espejado.
        if (t == PhysicalTechnique.HEAVY_BLOW) clip = handed(player, "phys_heavy_blow");
        // La Absorción lanza con la mano principal: zurdo = clip espejado.
        if (t == PhysicalTechnique.ABSORB) clip = handed(player, "phys_absorb");
        GRAB_CHARGING.remove(player.getId());
        ZenkaiTransitions.playFrom(c, clip, ZenkaiTransitions.PHYS, fromTick);
    }

    /** Pose de carga de las técnicas del Majin, sostenida hasta el lanzamiento. */
    public static void playMajinCharge(AbstractClientPlayer player, PhysicalTechnique t) {
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_CHARGE_LAYER);
        if (c == null) return;
        ResourceLocation clip = t == PhysicalTechnique.ABSORB ? handed(player, "phys_absorb_charge")
                : ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.phys_candy_beam_charge");
        ZenkaiTransitions.play(c, clip, 3);
    }

    public static void stopMajinCharge(AbstractClientPlayer player) {
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_CHARGE_LAYER);
        if (c != null) ZenkaiTransitions.stop(c, ZenkaiTransitions.PHYS);
    }

    /** Gesto sostenido de la Fusión namekiana (constantes de NamekFusionAnimPacket). */
    public static void playFusion(AbstractClientPlayer player, int gesture) {
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_CHARGE_LAYER);
        if (c == null) return;
        String clip = switch (gesture) {
            case 1 -> "fusion_give";
            case 2 -> "fusion_receive";
            case 3 -> "fusion_forced";
            default -> null;
        };
        if (clip == null) ZenkaiTransitions.stop(c, ZenkaiTransitions.PHYS);
        else ZenkaiTransitions.play(c, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + clip), 4);
    }

    /** Agarre + picado: subes con el rival sujeto con los dos brazos y lo estampas de cabeza (no es la patada). */
    public static void playDiveCarry(AbstractClientPlayer player, int fromTick) {
        playPhysClip(player, "phys_dive_carry", fromTick);
    }

    /** Aterrizaje del picado (rodilla en tierra). */
    public static void playDiveLand(AbstractClientPlayer player) {
        playPhysClip(player, "phys_dive_land", 0);
    }

    private static void playPhysClip(AbstractClientPlayer player, String clip, int fromTick) {
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        GRAB_CHARGING.remove(player.getId());
        ZenkaiTransitions.playFrom(c, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + clip),
                ZenkaiTransitions.PHYS, fromTick);
    }

    /** Quienes cargan el golpe pesado SIN soltar el agarre (id de entidad): al abandonar la carga vuelve la pose de agarre. */
    private static final java.util.Set<Integer> GRAB_CHARGING = new java.util.HashSet<>();

    private static ResourceLocation handed(AbstractClientPlayer player, String clip) {
        String suffix = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? "_lefty" : "";
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + clip + suffix);
    }

    /** ¿Tiene a alguien agarrado? (estado sincronizado, local o remoto) */
    public static boolean isGrabbing(AbstractClientPlayer player) {
        var action = player == net.minecraft.client.Minecraft.getInstance().player
                ? com.hmc.zenkai.client.action.ActionStateClient.local()
                : com.hmc.zenkai.client.action.ActionStateClient.of(player.getId());
        return action.type() == com.hmc.zenkai.feature.action.ActionType.PHYSICAL && action.physBusy()
                && action.payload() == PhysicalTechnique.GRAB.ordinal();
    }

    /** Ticks de margen entre que arranca el golpe básico y su contacto: el daño del golpe básico es el ataque de
     *  vanilla, que sale al hacer clic, y vuelve pintado ~1-2 ticks después. El clip se arranca lo justo para que el
     *  puño llegue en ese margen (contacto del clip menos esto); con un contacto más temprano no se adelanta nada. */
    private static final int BASIC_STRIKE_LEAD_TICKS = 2;

    /** Golpe básico de mano vacía. variant: 0 puño de la mano principal, 1 puño de la otra, 2 puño (principal), 3 patada.
     *  Solo presentación (client/combat/BasicStrikeAnim). Fundido de 1 tick: el golpe tiene que arrancar seco. */
    public static void playBasicStrike(AbstractClientPlayer player, int variant) {
        playBasicStrike(player, variant, 0);
    }

    /** {@code lateTicks}: lo que tardó en llegar el aviso de un golpe REMOTO (0 para el propio). Se suma al adelanto
     *  que pide el contacto del clip (zenkai_timeline, ver AnimTimeline). */
    public static void playBasicStrike(AbstractClientPlayer player, int variant, int lateTicks) {
        // Pegando con la mano libre sin soltar el agarre: clip propio, que acaba en la pose de sujetar.
        if (isGrabbing(player)) {
            var grab = (PlayerAnimationController) PlayerAnimationAccess
                    .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
            if (grab != null) ZenkaiTransitions.play(grab, handed(player, "phys_grab_punch"), 1);
            return;
        }
        boolean leftHanded = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
        String name = switch (variant) {
            case 3 -> "phys_kick";
            case 1 -> leftHanded ? "phys_punch_r" : "phys_punch_l";
            default -> leftHanded ? "phys_punch_l" : "phys_punch_r";
        };
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        int lead = com.hmc.zenkai.feature.action.AnimTimeline.of(name)
                .map(tl -> Math.max(0, tl.contact() - BASIC_STRIKE_LEAD_TICKS)).orElse(0);
        ZenkaiTransitions.playFrom(c, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + name), 1,
                lead + Math.max(0, lateTicks));
    }

    /** ¿Carga el golpe pesado con la mano libre mientras sujeta a alguien? Esa pose no la puede cortar un tirón del rival. */
    public static boolean isGrabCharging(AbstractClientPlayer player) { return GRAB_CHARGING.contains(player.getId()); }

    public static void playHeavyCharge(AbstractClientPlayer player, boolean max) {
        // Agarrando, la pose va en la capa de las técnicas: la de carga queda DEBAJO del clip de agarre y no se vería.
        boolean grabbing = GRAB_CHARGING.contains(player.getId()) || isGrabbing(player);
        var c = (PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(player,
                grabbing ? ZenkaiPalLayers.PHYS_LAYER : ZenkaiPalLayers.PHYS_CHARGE_LAYER);
        if (c == null) return;
        if (grabbing) GRAB_CHARGING.add(player.getId());
        String clip = (grabbing ? "phys_grab_heavy_charge" : "phys_heavy_blow_charge") + (max ? "_max" : "");
        ZenkaiTransitions.play(c, handed(player, clip), max ? ZenkaiTransitions.PHYS : 3);
    }

    public static void stopHeavyCharge(AbstractClientPlayer player) {
        // Sigue marcado = no hubo golpe: se abandonó la carga con el rival aún sujeto.
        if (GRAB_CHARGING.remove(player.getId()) && isGrabbing(player)) playPhysical(player, PhysicalTechnique.GRAB);
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_CHARGE_LAYER);
        if (c != null) ZenkaiTransitions.stop(c, ZenkaiTransitions.PHYS);
    }

    /** Corta la técnica física en curso (el picado mantiene su pose hasta el impacto y se apaga aquí). */
    public static void stopPhysical(AbstractClientPlayer player) {
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        ZenkaiTransitions.stop(c, ZenkaiTransitions.PHYS);
    }

    // ── Dash y Paso rápido: un clip por dirección (0 adelante, 1 atrás, 2 izquierda, 3 derecha,
    //    igual que DashServer.DIR_*). Se generan con tools/gen_dash_animations.py. ──
    private static final String[] DASH_DIRS = {"forward", "back", "left", "right"};

    public static void playDash(AbstractClientPlayer player, int dir, boolean step) {
        if (dir < 0 || dir >= DASH_DIRS.length) return;
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        // Fundido de 2 ticks para el dash y de 1 para el Paso rápido, que tiene que ser más brusco.
        ZenkaiTransitions.play(c, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                        "zenkai." + (step ? "step_" : "dash_") + DASH_DIRS[dir]),
                step ? 1 : ZenkaiTransitions.PHYS);
    }

    // ── Parry: un solo clip (la mano aparta el golpe, estilo «Futile»), generado con
    //    tools/gen_parry_animation.py. Una pasada one-shot en la capa de físicas. ──
    public static void playParry(AbstractClientPlayer player) {
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        // Fundido de 1 tick: el manotazo tiene que arrancar seco, como el Paso rápido.
        ZenkaiTransitions.play(c, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                "zenkai.parry"), 1);
    }

    // ── Esquive automático de Ultra Instinct: seis clips one-shot (tools/gen_ui_dodge_animations.py). El servidor elige cuál
    //    según el golpe que llega; el ORDEN es el de las constantes de feature/skills/UiDodgeChoice. ──
    private static final ResourceLocation[] UI_DODGE_ANIMS = {
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_dodge_lean_left"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_dodge_lean_right"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_dodge_back"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_dodge_duck"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_dodge_turn_left"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_dodge_turn_right"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_counter_palm"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_counter_kick"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_counter_side_left"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_counter_side_right"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.ui_counter_back")};

    public static void playUiDodge(AbstractClientPlayer player, int variant) {
        if (variant < 0 || variant >= UI_DODGE_ANIMS.length) return;
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        // Misma capa y fundido corto que las técnicas físicas: reactivo, tiene que salir seco.
        ZenkaiTransitions.play(c, UI_DODGE_ANIMS[variant], ZenkaiTransitions.PHYS);
        // Sin esperar al tick siguiente: si no, el primer tick del esquive aún se vería en 1ª persona.
        if (player == net.minecraft.client.Minecraft.getInstance().player) applyFirstPersonModes(player);
    }

    // ── Escena de la secuencia larga: clips de ~6,3 s por familia de forma (tools/gen_rage_scene_animations.py) ──
    // Los nombres son los valores válidos de "long_scene.pose" en el JSON de una forma (FormDef#longScenePose).
    private static final String[] LONG_SCENE_CLIPS = {"rage_kneel", "rage_roar", "rage_clutch", "rage_resolve",
            "rage_ssj3_long", "rage_serene", "rage_guard_charge", "rage_pride", "rage_skyward", "rage_flex", "rage_crossed",
            "rage_ultra_ego", "rage_ui_sign", "rage_ui_mastered", "rage_potential", "rage_beast", "rage_oozaru",
            "rage_super_oozaru", "rage_ssj4", "rage_ikari", "rage_rose", "rage_cocoon", "rage_black", "rage_kata",
            "rage_frieza_second", "rage_frieza_third", "rage_frieza_final", "rage_reach", "rage_defiance", "rage_golden"};
    private static final ResourceLocation[] LONG_SCENE_ANIMS = new ResourceLocation[LONG_SCENE_CLIPS.length];
    static {
        for (int i = 0; i < LONG_SCENE_CLIPS.length; i++) {
            LONG_SCENE_ANIMS[i] = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + LONG_SCENE_CLIPS[i]);
        }
        // El cuerpo entero se mueve (de rodillas, encorvado): en 1ª persona el brazo pegado a la cámara tapa la vista.
        Collections.addAll(THIRD_PERSON_ONLY, LONG_SCENE_ANIMS);
        // El agarrado se lleva las manos al cuello y el lanzado abre los brazos: en 1ª persona tapaban media pantalla.
        for (String c : new String[]{"phys_grabbed", "phys_grabbed_tug", "phys_clung", "phys_clung_tug", "phys_thrown",
                "clash_overpowered"}) {
            THIRD_PERSON_ONLY.add(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + c));
        }
    }

    /** Clips de escena puestos alguna vez (los de Zenkai y los de addons), para que stopLongScene los reconozca. */
    private static final java.util.Set<ResourceLocation> LONG_SCENE_PLAYED = new java.util.HashSet<>();

    /**
     * @param pose nombre corto de un clip de Zenkai ("serene" → {@code zenkai:zenkai.rage_serene}) o id PAL con namespace de un clip
     *             propio de un addon ("miaddon:mi_clip"), tal como viene de {@code LongTransformScene.pick}.
     */
    public static void playLongScene(AbstractClientPlayer player, String pose) {
        if (pose == null || pose.isEmpty()) return;
        ResourceLocation anim = pose.indexOf(':') >= 0 ? ResourceLocation.tryParse(pose)
                : ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.rage_" + pose);
        if (anim == null) return;
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        if (c == null) return;
        // El de un addon también mueve el cuerpo entero: solo en 3ª persona, como los de Zenkai.
        THIRD_PERSON_ONLY.add(anim);
        LONG_SCENE_PLAYED.add(anim);
        ZenkaiTransitions.play(c, anim, ZenkaiTransitions.TRANSFORM);
        if (player == net.minecraft.client.Minecraft.getInstance().player) applyFirstPersonModes(player);
    }

    /** Corta la escena de despertar (p. ej. si la forma ya no es la del despertar o el jugador sale del mundo). */
    public static void stopLongScene(AbstractClientPlayer player) {
        var c = (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.PHYS_LAYER);
        if (c == null) return;
        ResourceLocation cur = ZenkaiTransitions.currentClip(c);
        if (cur != null && (LONG_SCENE_PLAYED.contains(cur) || java.util.Arrays.asList(LONG_SCENE_ANIMS).contains(cur))) {
            ZenkaiTransitions.stop(c, ZenkaiTransitions.PHYS);
        }
    }

    // ── Técnicas de ki ───────────────────────────────────────────────────────

    public static PlayerAnimationController kiController(AbstractClientPlayer player) {
        return (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.KI_LAYER);
    }

    public static void playKiCharge(AbstractClientPlayer p, int animSet) {
        ZenkaiTransitions.play(kiController(p), TechniqueAnimSets.charge(animSet),
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playKiOvercharge(AbstractClientPlayer p, int animSet) {
        // charge -> overcharge es un cambio de pose sostenida: funde como la carga.
        ZenkaiTransitions.play(kiController(p), TechniqueAnimSets.overcharge(animSet),
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playKiStream(AbstractClientPlayer p, int hands) {
        ZenkaiTransitions.play(kiController(p), TechniqueAnimSets.stream(hands), ZenkaiTransitions.KI_CHARGE);
    }

    public static void playKiRelease(AbstractClientPlayer p, int animSet) {
        ZenkaiTransitions.play(kiController(p), TechniqueAnimSets.release(animSet),
                ZenkaiTransitions.KI_RELEASE);
    }

    /**
     * Choque de haces: el jugador se queda en la POSE DEL DISPARO mientras dura. Reproduce
     * {@code <clip>_hold} (player_animations/ki_release_holds.animation.json, generado por
     * tools/gen_ki_release_holds.py): una sola pose con hold_on_last_frame, el mismo modo que las
     * poses de carga. NO es el último tick del clip de disparo: esos clips son la recuperación del
     * golpe y terminan con los brazos en reposo — sostener su final era justo el bug del primer
     * intento (2026-10-08). Sin el clip _hold, play devuelve false y no pasa nada.
     */
    public static void holdKiRelease(AbstractClientPlayer p, ResourceLocation releaseClip) {
        ZenkaiTransitions.play(kiController(p), ResourceLocation.fromNamespaceAndPath(
                releaseClip.getNamespace(), releaseClip.getPath() + "_hold"), ZenkaiTransitions.KI_RELEASE);
    }

    public static void playKiBarrier(AbstractClientPlayer p) {
        ZenkaiTransitions.play(kiController(p), TechniqueAnimSets.BARRIER,
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void stopKi(AbstractClientPlayer p) {
        ZenkaiTransitions.stop(kiController(p), ZenkaiTransitions.KI_CHARGE);
    }

    public static void playChargeKiStart(AbstractClientPlayer p) {
        ZenkaiTransitions.play(combatController(p), TechniqueAnimSets.KI_CHARGE_START,
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playChargeKiLoop(AbstractClientPlayer p) {
        ZenkaiTransitions.play(combatController(p), TechniqueAnimSets.KI_CHARGE_LOOP,
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playOverdriveStart(AbstractClientPlayer p) {
        ZenkaiTransitions.play(combatController(p), TechniqueAnimSets.KI_OVERDRIVE_START,
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playOverdriveLoop(AbstractClientPlayer p) {
        ZenkaiTransitions.play(combatController(p), TechniqueAnimSets.KI_OVERDRIVE_LOOP,
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playOverrideCharge(AbstractClientPlayer p, TechniqueAnimOverride ov) {
        ZenkaiTransitions.play(kiController(p), TechniqueAnimSets.overrideCharge(ov),
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playOverrideOvercharge(AbstractClientPlayer p, TechniqueAnimOverride ov) {
        ZenkaiTransitions.play(kiController(p), TechniqueAnimSets.overrideOvercharge(ov),
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playOverrideRelease(AbstractClientPlayer p, TechniqueAnimOverride ov) {
        ZenkaiTransitions.play(kiController(p), TechniqueAnimSets.overrideRelease(ov),
                ZenkaiTransitions.KI_RELEASE);
    }

    // ── Transmisión Instantánea (TAB sostenido) ─────────────────────────────

    /** Pose de carga, sostenida mientras dura el hold — tanto si termina en blink (toque
     *  rápido) como si llega a los 5s que arman el menú. Nombre de archivo/clip fijado en el
     *  plan de la Fase 1 antes de que existiera el .animation.json: ver
     *  Guía: mundo/teletransporte.md. */
    private static final ResourceLocation INSTANT_TRANSMISSION_CHARGE =
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.instant_transmission_charge");

    /** Clip de salida (el brazo baja solo) cuando el blink SÍ se ejecutó — ver
     *  ClientZenkaiPalTick.onInstantTransmissionTeleported. Mismo patrón que el par charge/
     *  release de las técnicas de ki (TechniqueAnimSets): un clip SOSTENIDO (hold_on_last_frame)
     *  para la espera y un clip CORTO, de un solo disparo (sin loop), para el cierre — nunca un
     *  fade-to-null (ver la prohibición documentada en ZenkaiTransitions.stop). Archivo pendiente
     *  de crear en Blockbench por el usuario: sin él, ZenkaiTransitions.play devuelve false y el
     *  llamador cae al corte en seco de siempre — no revienta nada. */
    private static final ResourceLocation INSTANT_TRANSMISSION_RELEASE =
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.instant_transmission_release");

    public static PlayerAnimationController transmissionController(AbstractClientPlayer player) {
        return (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(player, ZenkaiPalLayers.TRANSMISSION_LAYER);
    }

    public static void playInstantTransmissionCharge(AbstractClientPlayer p) {
        ZenkaiTransitions.play(transmissionController(p), INSTANT_TRANSMISSION_CHARGE,
                ZenkaiTransitions.KI_CHARGE);
    }

    /** @return true si el clip de salida existe y se lanzó — false si el asset todavía no
     *  existe, para que el llamador caiga a stopInstantTransmissionCharge (corte en seco) en vez
     *  de dejar la pose de carga congelada para siempre sin ningún camino de salida. */
    public static boolean playInstantTransmissionRelease(AbstractClientPlayer p) {
        return ZenkaiTransitions.play(transmissionController(p), INSTANT_TRANSMISSION_RELEASE,
                ZenkaiTransitions.KI_RELEASE);
    }

    /** Corte SIEMPRE en seco (nunca fade-to-null, ver ZenkaiTransitions.stop). Reservado para
     *  cuando el hold NO termina en un blink real: se cancela a medio camino, se arma el menú en
     *  vez de blinkear, o el clip de salida (arriba) todavía no existe — ver
     *  ClientZenkaiPalTick.onInstantTransmissionTeleported/onInstantTransmissionMenuOpened y el
     *  timeout IT_AWAIT_TIMEOUT_TICKS. Cuando SÍ hay blink real, usar
     *  playInstantTransmissionRelease en su lugar para que el brazo baje solo. */
    public static void stopInstantTransmissionCharge(AbstractClientPlayer p) {
        ZenkaiTransitions.stop(transmissionController(p), ZenkaiTransitions.KI_CHARGE);
    }

    static {
        // Esquives de Ultra Instinct: el cuerpo entero se mueve y en 1ª persona rompen la vista.
        Collections.addAll(THIRD_PERSON_ONLY, UI_DODGE_ANIMS);
        // Posturas: brazos cruzados o dos dedos en la frente tapan la vista pegados a la cámara.
        for (CombatPose pose : CombatPose.values()) THIRD_PERSON_ONLY.add(poseClip(pose));
    }

    // ── Capa de PREVIEW (editores) ───────────────────────────────────────────

    /**
     * Controlador de la capa de preview. FirstPersonMode.NONE, igual que la capa de vuelo y
     * por la misma razón: hay poses que no tienen sentido pegadas a la cámara. Aquí además
     * es el objetivo, no un efecto lateral — el preview del editor debe verse SOLO en el
     * modelo renderizado, nunca en las manos del jugador.
     * No comparte controlador con KI_LAYER a propósito: conmutar el modo de la capa real al
     * abrir y cerrar la pantalla deja estados inconsistentes si el cierre no llega.
     */
    public static PlayerAnimationController newPreviewController(AbstractClientPlayer player) {
        PlayerAnimationController c = new PlayerAnimationController(
                player, (controller, state, animSetter) -> PlayState.STOP);
        c.setFirstPersonMode(FirstPersonMode.NONE);
        c.setFirstPersonConfiguration(FP_VANILLA);
        return c;
    }

    private static PlayerAnimationController previewController(AbstractClientPlayer p) {
        return (PlayerAnimationController) PlayerAnimationAccess
                .getPlayerAnimationLayer(p, ZenkaiPalLayers.PREVIEW_LAYER);
    }

    /** Mismos clips y mismos fundidos que la capa de ki real: el preview tiene que enseñar
     *  lo que se va a ver en combate, no una versión suya. */
    public static void playPreviewStream(AbstractClientPlayer p) {
        ZenkaiTransitions.play(previewController(p), TechniqueAnimSets.stream(0), ZenkaiTransitions.KI_CHARGE);
    }

    public static void playPreviewCharge(AbstractClientPlayer p, int animSet) {
        ZenkaiTransitions.play(previewController(p), TechniqueAnimSets.charge(animSet),
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playPreviewOvercharge(AbstractClientPlayer p, int animSet) {
        ZenkaiTransitions.play(previewController(p), TechniqueAnimSets.overcharge(animSet),
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playPreviewRelease(AbstractClientPlayer p, int animSet) {
        ZenkaiTransitions.play(previewController(p), TechniqueAnimSets.release(animSet),
                ZenkaiTransitions.KI_RELEASE);
    }

    /** Clip único de la barrera. Se mantiene aparte porque no tiene par carga/disparo. */
    public static void playPreviewBarrier(AbstractClientPlayer p) {
        ZenkaiTransitions.play(previewController(p), TechniqueAnimSets.BARRIER,
                ZenkaiTransitions.KI_CHARGE);
    }

    // Anulaciones con las tres fases (explosión). Mismos clips y mismos fundidos que en
    // combate: el preview enseña lo que se va a ver, no una versión suya.

    public static void playPreviewOverrideCharge(AbstractClientPlayer p, TechniqueAnimOverride ov) {
        ZenkaiTransitions.play(previewController(p), TechniqueAnimSets.overrideCharge(ov),
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playPreviewOverrideOvercharge(AbstractClientPlayer p, TechniqueAnimOverride ov) {
        ZenkaiTransitions.play(previewController(p), TechniqueAnimSets.overrideOvercharge(ov),
                ZenkaiTransitions.KI_CHARGE);
    }

    public static void playPreviewOverrideRelease(AbstractClientPlayer p, TechniqueAnimOverride ov) {
        ZenkaiTransitions.play(previewController(p), TechniqueAnimSets.overrideRelease(ov),
                ZenkaiTransitions.KI_RELEASE);
    }

    public static void stopPreview(AbstractClientPlayer p) {
        ZenkaiTransitions.stop(previewController(p), ZenkaiTransitions.KI_CHARGE);
    }
}