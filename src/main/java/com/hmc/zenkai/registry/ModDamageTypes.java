package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;

/**
 * Claves de los {@link DamageType} propios del mod. El contenido de cada uno (message_id,
 * exhaustion, scaling) vive en datapack ({@code data/zenkai/damage_type/*.json}) — esta clase
 * solo referencia la clave, exactamente igual que {@code net.minecraft.world.damagesource.
 * DamageTypes} hace con los de vanilla. No hay registro en código: los tipos de daño son un
 * registro data-driven, así que basta con que el JSON exista para que
 * {@code damageSources().source(KEY, ...)} funcione.
 *
 * Existen para que la muerte de un jugador cuente CÓMO murió (un ataque de ki, una explosión,
 * una técnica física concreta...) en vez de caer siempre en el genérico "murió" — ver
 * {@link com.hmc.zenkai.feature.combat.DeathCauseTracker} para por qué hace falta un paso
 * intermedio antes de que el mensaje llegue a {@code LivingEntity.die()}.
 */
public final class ModDamageTypes {
    private ModDamageTypes() {}

    // ── Ki ───────────────────────────────────────────────────────────────────
    /** Impacto directo de un proyectil ki de tipo BLAST (el genérico) — y respaldo de
     *  {@link #forKiHit} para cualquier tipo sin entrada propia (BARRIER/EXPLOSION no llegan
     *  aquí: ni impactan ni pasan por onHitEntity). */
    public static final ResourceKey<DamageType> KI_BLAST = key("ki_blast");
    /** Impacto directo de DISK, WAVE, LAZER, SPIRAL, BIG_BLAST y BURST — un tipo, un DamageType,
     *  para que el mensaje de muerte nombre la técnica y no solo "un ataque de ki" genérico.
     *  Seleccionados por {@link #forKiHit}. */
    public static final ResourceKey<DamageType> KI_DISK = key("ki_disk");
    public static final ResourceKey<DamageType> KI_WAVE = key("ki_wave");
    public static final ResourceKey<DamageType> KI_LAZER = key("ki_lazer");
    public static final ResourceKey<DamageType> KI_SPIRAL = key("ki_spiral");
    public static final ResourceKey<DamageType> KI_BIG_BLAST = key("ki_big_blast");
    public static final ResourceKey<DamageType> KI_BURST = key("ki_burst");
    /** Técnicas firma (2026-09-23): mensaje propio en vez del respaldo genérico KI_BLAST —
     *  a diferencia de SPIRIT_BOMB (que se quedó en el respaldo por ahora), estas seis son
     *  precisamente las que más se benefician de nombrarse en el mensaje de muerte. */
    public static final ResourceKey<DamageType> KI_KAMEHAMEHA = key("ki_kamehameha");
    public static final ResourceKey<DamageType> KI_FINAL_FLASH = key("ki_final_flash");
    public static final ResourceKey<DamageType> KI_GALICK_GUN = key("ki_galick_gun");
    public static final ResourceKey<DamageType> KI_DEATH_BEAM = key("ki_death_beam");
    public static final ResourceKey<DamageType> KI_DEATH_BALL = key("ki_death_ball");
    public static final ResourceKey<DamageType> KI_SUPERNOVA = key("ki_supernova");
    public static final ResourceKey<DamageType> KI_MAKANKOSAPPO = key("ki_makankosappo");
    public static final ResourceKey<DamageType> KI_MASENKO = key("ki_masenko");
    /** Daño en área de la detonación de una técnica ki (KiProjectileEntity.detonate), con o sin
     *  destrucción de bloques — las dos ramas de detonate() usan esta misma clave, así que una
     *  explosión de ki da el mismo mensaje rompa o no bloques. */
    public static final ResourceKey<DamageType> KI_EXPLOSION = key("ki_explosion");
    /** Zona persistente del efecto LINGERING (KiLingeringZoneEntity). */
    public static final ResourceKey<DamageType> KI_FIRE = key("ki_fire");
    /** Autodetonación al soltar una técnica EXPLOSION a carga máxima (KiFirePacket.selfDamage). */
    public static final ResourceKey<DamageType> KI_SELF_DESTRUCT = key("ki_self_destruct");

    // ── Técnicas físicas ────────────────────────────────────────────────────
    public static final ResourceKey<DamageType> DASH_PUNCH = key("dash_punch");
    public static final ResourceKey<DamageType> HEAVY_BLOW = key("heavy_blow");
    public static final ResourceKey<DamageType> BARRAGE = key("barrage");
    public static final ResourceKey<DamageType> KIAI = key("kiai");
    // Técnicas de espada
    public static final ResourceKey<DamageType> RISING_SLASH = key("rising_slash");
    public static final ResourceKey<DamageType> CROSS_SLASH = key("cross_slash");
    public static final ResourceKey<DamageType> PIERCING_THRUST = key("piercing_thrust");
    public static final ResourceKey<DamageType> SPIN_SLASH = key("spin_slash");
    public static final ResourceKey<DamageType> SKY_CLEAVE = key("sky_cleave");
    public static final ResourceKey<DamageType> LIGHT_BLADE = key("light_blade");
    public static final ResourceKey<DamageType> DIVE = key("dive");
    public static final ResourceKey<DamageType> GRAB = key("grab");
    /** Daño del Rayo de caramelo a quien no se puede convertir. */
    public static final ResourceKey<DamageType> CANDY_BEAM = key("candy_beam");
    /** Impacto del rival lanzado por un Agarre contra el suelo, una pared u otra entidad. */
    public static final ResourceKey<DamageType> SLAM = key("slam");
    public static final ResourceKey<DamageType> PARRY = key("parry");

    // ── Combate cuerpo a cuerpo ─────────────────────────────────────────────
    /** Proc de Black Flash (feature.combat.BlackFlash) sobre un golpe de Ki Fist. El golpe base
     *  sigue siendo el playerAttack de vanilla — esta clave solo se usa para ATRIBUIR la muerte
     *  cuando el golpe que la causó fue justo el que tuvo el proc, ver
     *  CombatZenkaiHooks.onDamage/BlackFlash.consumeProc. */
    public static final ResourceKey<DamageType> BLACK_FLASH = key("black_flash");

    /** Tag data-driven de "esto es daño de ki" (data/&lt;ns&gt;/tags/damage_type/ki_damage.json,
     *  fusión estándar de tags vanilla). {@link com.hmc.zenkai.feature.race.RacePassives
     *  #isKiDamage} lo consulta en vez de comparar el namespace del DamageType: un addon con su
     *  propio tipo de daño de energía solo necesita su propio archivo de tag para que la
     *  mitigación física del Majin lo trate como energía, sin tocar Java. */
    public static final TagKey<DamageType> KI_DAMAGE_TAG =
            TagKey.create(Registries.DAMAGE_TYPE,
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "ki_damage"));

    /** ¿Qué DamageType usa el impacto DIRECTO de esta técnica ki? BARRIER y EXPLOSION no
     *  aparecen aquí porque nunca llegan a KiProjectileEntity.onHitEntity (no viajan, no
     *  impactan). BLAST es el respaldo para cualquier tipo sin entrada propia. */
    public static ResourceKey<DamageType> forKiHit(KiTechniqueType type) {
        return switch (type) {
            case DISK -> KI_DISK;
            case WAVE -> KI_WAVE;
            case LAZER -> KI_LAZER;
            case SPIRAL -> KI_SPIRAL;
            case BIG_BLAST -> KI_BIG_BLAST;
            case BURST -> KI_BURST;
            case KAMEHAMEHA -> KI_KAMEHAMEHA;
            case FINAL_FLASH -> KI_FINAL_FLASH;
            case GALICK_GUN -> KI_GALICK_GUN;
            case DEATH_BEAM -> KI_DEATH_BEAM;
            case DEATH_BALL -> KI_DEATH_BALL;
            case SUPERNOVA -> KI_SUPERNOVA;
            case MAKANKOSAPPO -> KI_MAKANKOSAPPO;
            case MASENKO -> KI_MASENKO;
            default -> KI_BLAST;
        };
    }

    private static ResourceKey<DamageType> key(String path) {
        return ResourceKey.create(Registries.DAMAGE_TYPE,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path));
    }
}
