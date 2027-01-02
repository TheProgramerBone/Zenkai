package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, Zenkai.MOD_ID);

    public static final Supplier<SoundEvent> DRAGON_BALL_RADAR_USE = registerSoundEvent("dragon_ball_radar_use");
    public static final Supplier<SoundEvent> DRAGON_BALL_RADAR_SEARCHING = registerSoundEvent("dragon_ball_radar_searching");
    public static final Supplier<SoundEvent> DRAGON_BALL_RADAR_NEAR = registerSoundEvent("dragon_ball_radar_close");
    public static final Supplier<SoundEvent> DRAGON_BALL_USE = registerSoundEvent("dragon_ball_use");

    /** Fondo y ruidos sueltos de la cueva de raíces: grabaciones de vainilla más graves (sounds.json). Holder: los pide el bioma. */
    public static final net.neoforged.neoforge.registries.DeferredHolder<SoundEvent, SoundEvent> NAMEK_ROOT_CAVE_LOOP = ambient("namek_root_cave_loop");
    public static final net.neoforged.neoforge.registries.DeferredHolder<SoundEvent, SoundEvent> NAMEK_ROOT_CAVE_ADDITIONS = ambient("namek_root_cave_additions");

    private static net.neoforged.neoforge.registries.DeferredHolder<SoundEvent, SoundEvent> ambient(String name) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name)));
    }

    public static final Supplier<SoundEvent> SENZU_EAT = registerSoundEvent("senzu_eat");
    public static final Supplier<SoundEvent> WISH_GRANTED = registerSoundEvent("wish_granted");
    /** Shenlong sale de las esferas / vuelve a ellas hecho luz. */
    public static final Supplier<SoundEvent> SHENLONG_APPEAR = registerSoundEvent("shenlong_appear");
    public static final Supplier<SoundEvent> SHENLONG_DEPART = registerSoundEvent("shenlong_depart");
    /** Las siete esferas brillan al elevarse / salen disparadas por el mundo. */
    public static final Supplier<SoundEvent> DRAGON_BALLS_GLOW = registerSoundEvent("dragon_balls_glow");
    public static final Supplier<SoundEvent> DRAGON_BALLS_SCATTER = registerSoundEvent("dragon_balls_scatter");
    public static final Supplier<SoundEvent> SPECIALIST = registerSoundEvent("specialist");
    /** Arranque de una sola vez (cargar ki O empezar a transformar, mismo sonido para las
     *  dos): suena una vez y, al acabar solo, ZenkaiPlayerSounds pasa a KI_CHARGE (el bucle).
     *  Ver el javadoc de esa clase para la máquina de estados completa. */
    public static final Supplier<SoundEvent> KI_CHARGE_START = registerSoundEvent("ki_charge_start");
    /** Bucle de "cargar ki" / transformar. Turbo (TURBO_LOOP) usa el MISMO archivo de audio
     *  pero un evento aparte, porque turbo salta directo al bucle sin pasar por KI_CHARGE_START
     *  — ver ZenkaiPlayerSounds. */
    public static final Supplier<SoundEvent> KI_CHARGE = registerSoundEvent("ki_charge");
    /** Cierre de una sola vez al volver de verdad a base (tap voluntario o forceBase()). */
    public static final Supplier<SoundEvent> DETRANSFORM = registerSoundEvent("detransform");
    public static final Supplier<SoundEvent> KI_ATTACK_CHARGE_1 = registerSoundEvent("ki_attack_charge_1");
    public static final Supplier<SoundEvent> KI_ATTACK_CHARGE_2 = registerSoundEvent("ki_attack_charge_2");
    public static final Supplier<SoundEvent> KI_ATTACK_CHARGE_3 = registerSoundEvent("ki_attack_charge_3");
    public static final Supplier<SoundEvent> KI_ATTACK_CHARGE_4 = registerSoundEvent("ki_attack_charge_4");
    public static final Supplier<SoundEvent> KI_ATTACK_CHARGE_5 = registerSoundEvent("ki_attack_charge_5");
    public static final Supplier<SoundEvent> KI_ATTACK_CHARGE_6 = registerSoundEvent("ki_attack_charge_6");
    public static final Supplier<SoundEvent> KI_ATTACK_RELEASE_1 = registerSoundEvent("ki_attack_release_1");
    public static final Supplier<SoundEvent> KI_ATTACK_RELEASE_2 = registerSoundEvent("ki_attack_release_2");
    public static final Supplier<SoundEvent> KI_ATTACK_RELEASE_3 = registerSoundEvent("ki_attack_release_3");
    public static final Supplier<SoundEvent> KI_ATTACK_RELEASE_4 = registerSoundEvent("ki_attack_release_4");
    public static final Supplier<SoundEvent> KI_ATTACK_RELEASE_5 = registerSoundEvent("ki_attack_release_5");
    public static final Supplier<SoundEvent> KI_ATTACK_RELEASE_6 = registerSoundEvent("ki_attack_release_6");
    public static final Supplier<SoundEvent> KI_ATTACK_RELEASE_7 = registerSoundEvent("ki_attack_release_7");
    public static final Supplier<SoundEvent> KI_ATTACK_RELEASE_8 = registerSoundEvent("ki_attack_release_8");
    /** Bucle de cargar una técnica, tras su arranque (client/sound/KiSounds). */
    public static final Supplier<SoundEvent> KI_HOLD_LOOP = registerSoundEvent("ki_hold_loop");
    /** Aviso de carga al 100 %. */
    public static final Supplier<SoundEvent> KI_HOLD_FULL = registerSoundEvent("ki_hold_full");
    /** El chorro de un haz: sigue a su cabeza. */
    public static final Supplier<SoundEvent> KI_BEAM_LOOP = registerSoundEvent("ki_beam_loop");
    /** Impactos por tamaño del estallido (KiProjectileEntity.impactSound). */
    public static final Supplier<SoundEvent> KI_IMPACT_SMALL = registerSoundEvent("ki_impact_small");
    public static final Supplier<SoundEvent> KI_IMPACT_MEDIUM = registerSoundEvent("ki_impact_medium");
    public static final Supplier<SoundEvent> KI_IMPACT_LARGE = registerSoundEvent("ki_impact_large");
    /** Dos ataques que se anulan. */
    public static final Supplier<SoundEvent> KI_CANCEL = registerSoundEvent("ki_cancel");
    /** Choque de haces: tensión en bucle, remate del forcejeo y los avisos privados del jugador. */
    public static final Supplier<SoundEvent> CLASH_LOOP = registerSoundEvent("clash_loop");
    public static final Supplier<SoundEvent> CLASH_FINAL = registerSoundEvent("clash_final");
    public static final Supplier<SoundEvent> CLASH_WIN = registerSoundEvent("clash_win");
    public static final Supplier<SoundEvent> CLASH_LOSE = registerSoundEvent("clash_lose");
    public static final Supplier<SoundEvent> CLASH_TIE = registerSoundEvent("clash_tie");
    public static final Supplier<SoundEvent> CLASH_PERFECT = registerSoundEvent("clash_perfect");
    /** Agarre: forcejeo en bucle y suelta. */
    public static final Supplier<SoundEvent> GRAB_LOOP = registerSoundEvent("grab_loop");
    public static final Supplier<SoundEvent> GRAB_END = registerSoundEvent("grab_end");
    // Eslabones del agarre: suenan a cadena de vanilla, pero con el subtítulo «Forcejeo» y no «Bloque colocado».
    public static final Supplier<SoundEvent> GRAB_LINK_BREAK = registerSoundEvent("grab_link_break");
    public static final Supplier<SoundEvent> GRAB_LINK_HOLD = registerSoundEvent("grab_link_hold");
    /** Golpe físico normal que CONECTA. UN evento con cuatro variantes en sounds.json: el
     *  motor alterna solo. Cuatro eventos separados podrían desincronizarse en volumen o
     *  subtítulo. Ver CombatFeedback.onAttack. */
    public static final Supplier<SoundEvent> HIT = registerSoundEvent("hit");
    /** Golpe físico normal contra un defensor que está bloqueando (mismo AttackEntityEvent que
     *  HIT, sustituye a HIT en vez de sonar junto a él — ver CombatFeedback.onAttack). Tres
     *  variantes, mismo motivo que HIT. */
    public static final Supplier<SoundEvent> BLOCK = registerSoundEvent("block");
    /** El golpe que derriba ("entra en derribado") o mata de verdad a un jugador — ver
     *  CombatZenkaiHooks.onBodyDepleted/markImmortalOutrightKill. NO suena en el timeout de
     *  DownedSystem: ese desenlace no es un golpe, es un temporizador expirando. */
    public static final Supplier<SoundEvent> KNOCKOUT = registerSoundEvent("knockout");
    /** Impacto de una PhysicalTechnique (Dash Punch/Heavy Blow/Barrage/Kiai) que CONECTA sin que
     *  la víctima esté bloqueando — ver PhysicalCombatServer.impactFx. */
    public static final Supplier<SoundEvent> PHYSICAL_IMPACT = registerSoundEvent("physical_impact");
    /** Mismo impacto que PHYSICAL_IMPACT, pero la víctima está bloqueando. */
    public static final Supplier<SoundEvent> PHYSICAL_IMPACT_BLOCK = registerSoundEvent("physical_impact_block");
    /** Bucle de turbo (R). Distinto del de carga de ki: son dos estados distintos y el
     *  jugador tiene que poder oír cuál está activo sin mirar el HUD. */
    public static final Supplier<SoundEvent> TURBO_LOOP = registerSoundEvent("turbo_loop");
    /** Registrado para la futura Transmisión Instantánea (teletransporte) — todavía SIN
     *  cablear a ningún sitio, esa feature no existe aún. Ver
     *  Guía: mundo/teletransporte.md. */
    public static final Supplier<SoundEvent> TELEPORT = registerSoundEvent("teleport");
    /** Despegue de la SpacePod (menú galáctico) — suena desde SpacePodEntity.beginLaunch, dura
     *  lo mismo que la cuenta atrás (3s). Placeholder sintético, ver
     *  tools/gen_space_pod_launch_sfx.py. */
    public static final Supplier<SoundEvent> SPACE_POD_LAUNCH = registerSoundEvent("space_pod_launch");
    /** Proc de Black Flash (BlackFlash.fx) — placeholder sintético, ver
     *  tools/gen_black_flash_sfx.py. Sustituye al SoundEvents.LIGHTNING_BOLT_IMPACT vanilla que
     *  usaba antes de tener paleta propia. */
    public static final Supplier<SoundEvent> BLACK_FLASH = registerSoundEvent("black_flash");

    // ── Banco de mejoras ─────────────────────────────────────────────────────
    public static final Supplier<SoundEvent> UPGRADE_BENCH_OPEN    = registerSoundEvent("upgrade_bench_open");
    public static final Supplier<SoundEvent> UPGRADE_BENCH_INSERT  = registerSoundEvent("upgrade_bench_insert");
    public static final Supplier<SoundEvent> UPGRADE_BENCH_REMOVE  = registerSoundEvent("upgrade_bench_remove");
    public static final Supplier<SoundEvent> UPGRADE_BENCH_START   = registerSoundEvent("upgrade_bench_start");
    public static final Supplier<SoundEvent> UPGRADE_BENCH_WORKING = registerSoundEvent("upgrade_bench_working");
    public static final Supplier<SoundEvent> UPGRADE_BENCH_FINISH  = registerSoundEvent("upgrade_bench_finish");
    public static final Supplier<SoundEvent> UPGRADE_BENCH_CANCEL  = registerSoundEvent("upgrade_bench_cancel");
    public static final Supplier<SoundEvent> UPGRADE_BENCH_FAIL    = registerSoundEvent("upgrade_bench_fail");
    /** Estampido sónico del vuelo (FlightFx). Evento propio para tener subtítulo propio; el audio
     *  de relleno es el de vanilla hasta que haya uno del mod. */
    /** Silbido en bucle de la nube Kinton (client/sound/KintounWindSound). */
    public static final Supplier<SoundEvent> KINTOUN_WIND = registerSoundEvent("kintoun_wind");
    public static final Supplier<SoundEvent> FLIGHT_SONIC_BOOM = registerSoundEvent("flight_sonic_boom");
    /** Golpe del aterrizaje a gran velocidad (FlightFx). Mismo criterio que FLIGHT_SONIC_BOOM. */
    public static final Supplier<SoundEvent> FLIGHT_LANDING = registerSoundEvent("flight_landing");
    /** Bucle de viento del vuelo, con volumen y tono según el acelerador (client/sound/FlightWindSounds). Relleno de vanilla. */
    public static final Supplier<SoundEvent> FLIGHT_WIND = registerSoundEvent("flight_wind");
    /** Pitido de cada nivel de carga del Heavy Blow (sube de tono más allá de 2,0, ver UnclampedSoundPacket). */
    public static final Supplier<SoundEvent> HEAVY_CHARGE_LEVEL = registerSoundEvent("heavy_charge_level");

    // ── Ki Sense. Encender y concentrarse apuntan a archivos de vanilla desde sounds.json, con subtítulo propio ──
    public static final Supplier<SoundEvent> KI_SENSE_ON = registerSoundEvent("ki_sense_on");
    public static final Supplier<SoundEvent> KI_SENSE_OFF = registerSoundEvent("ki_sense_off");
    public static final Supplier<SoundEvent> KI_SENSE_FOCUS = registerSoundEvent("ki_sense_focus");
    public static final Supplier<SoundEvent> KI_SENSE_RELEASE = registerSoundEvent("ki_sense_release");
    /** Una gran presencia. Posicional (mono): suena hacia donde está (SenseKiWarnings). */
    public static final Supplier<SoundEvent> KI_SENSE_WARNING = registerSoundEvent("ki_sense_warning");

    // ── Escena de despertar de Rage Forms (client/rage/LongTransformScene). Placeholders de tools/gen_rage_scene_sfx.py ──
    /** Latido grave del quiebre (0-0,9 s). */
    public static final Supplier<SoundEvent> RAGE_HEARTBEAT = registerSoundEvent("rage_heartbeat");
    /** Viento y zumbido que suben durante la escalada (0,9-1,9 s). */
    public static final Supplier<SoundEvent> TRANSFORM_RISE_CLASSIC = registerSoundEvent("transform_rise_classic");
    public static final Supplier<SoundEvent> TRANSFORM_BURST_CLASSIC = registerSoundEvent("transform_burst_classic");
    public static final Supplier<SoundEvent> TRANSFORM_RISE_ELECTRIC = registerSoundEvent("transform_rise_electric");
    public static final Supplier<SoundEvent> TRANSFORM_BURST_ELECTRIC = registerSoundEvent("transform_burst_electric");
    public static final Supplier<SoundEvent> TRANSFORM_RISE_DIVINE = registerSoundEvent("transform_rise_divine");
    public static final Supplier<SoundEvent> TRANSFORM_BURST_DIVINE = registerSoundEvent("transform_burst_divine");
    public static final Supplier<SoundEvent> TRANSFORM_RISE_DARK = registerSoundEvent("transform_rise_dark");
    public static final Supplier<SoundEvent> TRANSFORM_BURST_DARK = registerSoundEvent("transform_burst_dark");
    public static final Supplier<SoundEvent> AURA_LOOP_ELECTRIC = registerSoundEvent("aura_loop_electric");
    public static final Supplier<SoundEvent> AURA_LOOP_DIVINE = registerSoundEvent("aura_loop_divine");
    public static final Supplier<SoundEvent> AURA_LOOP_DARK = registerSoundEvent("aura_loop_dark");
    /** Nota grave y lenta: pérdida de un aliado. */
    public static final Supplier<SoundEvent> RAGE_NOTE_LOSS = registerSoundEvent("rage_note_loss");
    /** La misma nota, más corta y aguda: muerte de una mascota. */
    public static final Supplier<SoundEvent> RAGE_NOTE_PET = registerSoundEvent("rage_note_pet");
    /** Nota limpia: rescate de un aliado. */
    public static final Supplier<SoundEvent> RAGE_NOTE_RESCUE = registerSoundEvent("rage_note_rescue");

    /**
     * Sonidos de máquina {@code machine_<tipo>_(loop|start|stop)}. Se registran AQUÍ, en la inicialización de la clase
     * (al construir el mod), y no desde el enum MachineSounds: este se inicializa tarde y un registro tardío falla.
     */
    private static final java.util.Map<String, Supplier<SoundEvent>> MACHINE = new java.util.HashMap<>();
    static {
        for (String kind : new String[]{"generator", "containment", "gravity", "fabricator", "imbuing", "infuser", "crusher", "ki_motor", "condenser", "refiner"}) {
            for (String part : new String[]{"loop", "start", "stop"}) {
                MACHINE.put(kind + "_" + part, registerSoundEvent("machine_" + kind + "_" + part));
            }
        }
    }

    public static Supplier<SoundEvent> machine(String name) { return MACHINE.get(name); }

    // Cámaras (2026-12-09; antes, sonidos de vanilla): tools/gen_machine_sfx.py chambers.
    public static final Supplier<SoundEvent> CHAMBER_DOOR_OPEN = registerSoundEvent("chamber_door_open");
    public static final Supplier<SoundEvent> CHAMBER_DOOR_CLOSE = registerSoundEvent("chamber_door_close");
    public static final Supplier<SoundEvent> CHAMBER_EXIT = registerSoundEvent("chamber_exit");
    public static final Supplier<SoundEvent> CHAMBER_ALARM = registerSoundEvent("chamber_alarm");
    public static final Supplier<SoundEvent> RECOVERY_TANK_FILL = registerSoundEvent("recovery_tank_fill");
    public static final Supplier<SoundEvent> RECOVERY_TANK_DRAIN = registerSoundEvent("recovery_tank_drain");
    public static final Supplier<SoundEvent> RECOVERY_TANK_HEAL_START = registerSoundEvent("recovery_tank_heal_start");
    public static final Supplier<SoundEvent> RECOVERY_TANK_HEAL_PULSE = registerSoundEvent("recovery_tank_heal_pulse");
    public static final Supplier<SoundEvent> RECOVERY_TANK_HEAL_STOP = registerSoundEvent("recovery_tank_heal_stop");

    // Voces de los Namekianos. Cada evento apunta en sounds.json a un sonido de vainilla con el tono bajado (voz grave,
    // ajena a la del aldeano); para poner una grabación propia basta con cambiar su entrada por un .ogg de sounds/namekian/.
    public static final Supplier<SoundEvent> NAMEKIAN_AMBIENT = registerSoundEvent("namekian_ambient");
    public static final Supplier<SoundEvent> NAMEKIAN_HURT = registerSoundEvent("namekian_hurt");
    public static final Supplier<SoundEvent> NAMEKIAN_DEATH = registerSoundEvent("namekian_death");
    public static final Supplier<SoundEvent> NAMEKIAN_YES = registerSoundEvent("namekian_yes");
    public static final Supplier<SoundEvent> NAMEKIAN_NO = registerSoundEvent("namekian_no");
    public static final Supplier<SoundEvent> NAMEKIAN_WARRIOR_AMBIENT = registerSoundEvent("namekian_warrior_ambient");
    public static final Supplier<SoundEvent> NAMEKIAN_WARRIOR_HURT = registerSoundEvent("namekian_warrior_hurt");
    public static final Supplier<SoundEvent> NAMEKIAN_WARRIOR_DEATH = registerSoundEvent("namekian_warrior_death");

    private static Supplier<SoundEvent> registerSoundEvent(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name);
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    public static void register(IEventBus eventBus) {
        SOUND_EVENTS.register(eventBus);
    }
}
