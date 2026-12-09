package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.combat.KiInfusedShot;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment;
import com.hmc.zenkai.feature.training.TrainingData;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public class ZenkaiDataAttachments {
    public static final DeferredRegister<AttachmentType<?>> REGISTER =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Zenkai.MOD_ID);

    public static final Codec<PlayerStatsAttachment> PLAYER_STATS_CODEC = CompoundTag.CODEC.xmap(
            tag -> {
                PlayerStatsAttachment att = new PlayerStatsAttachment();
                att.load(tag);
                return att;
            },
            PlayerStatsAttachment::save // de objeto a NBT
    );

    public static final Codec<PlayerVisualAttachment> PLAYER_VISUAL_CODEC = CompoundTag.CODEC.xmap(
            tag -> {
                PlayerVisualAttachment att = new PlayerVisualAttachment();
                att.load(tag);
                return att;
            },
            PlayerVisualAttachment::saveFull // de objeto a NBT (con la biblioteca de peinados)
    );

    public static final Codec<PlayerFormAttachment> PLAYER_FORM_CODEC =
            CompoundTag.CODEC.xmap(
                    tag -> {
                        var att = new PlayerFormAttachment();
                        att.load(tag);
                        return att;
                    },
                    PlayerFormAttachment::save
            );

    public static final Supplier<AttachmentType<PlayerStatsAttachment>> PLAYER_STATS =
            REGISTER.register("player_stats", () ->
                    AttachmentType.builder(PlayerStatsAttachment::new)
                            .serialize(PLAYER_STATS_CODEC)
                            .copyOnDeath()
                            .build());

    public static final Supplier<AttachmentType<PlayerVisualAttachment>> PLAYER_VISUAL =
            REGISTER.register("player_visual", () ->
                    AttachmentType.builder(PlayerVisualAttachment::new)
                            .serialize(PLAYER_VISUAL_CODEC)
                            .copyOnDeath()
                            .build());

    public static final Supplier<AttachmentType<PlayerFormAttachment>> PLAYER_FORM =
            REGISTER.register("player_form", () ->
                    AttachmentType.builder(PlayerFormAttachment::new)
                            .serialize(PLAYER_FORM_CODEC)
                            .copyOnDeath()
                            .build());

    /** Cuerpo que el jugador lleva en brazos. Sincronizado con un códec ligero (sin el NBT); NO copyOnDeath: al morir se suelta. */
    public static final Supplier<AttachmentType<com.hmc.zenkai.feature.player.death.CarriedBody>> CARRIED_BODY =
            REGISTER.register("carried_body", () ->
                    AttachmentType.builder(() -> com.hmc.zenkai.feature.player.death.CarriedBody.NONE)
                            .serialize(com.hmc.zenkai.feature.player.death.CarriedBody.CODEC)
                            .sync(com.hmc.zenkai.feature.player.death.CarriedBody.SYNC)
                            .build());

    /** Datos de infusión pegados a un proyectil. Default NONE: nunca hay que comprobar null. */
    public static final Supplier<AttachmentType<KiInfusedShot>> KI_SHOT =
                REGISTER.register("ki_shot", () ->
                    AttachmentType.builder(() -> KiInfusedShot.NONE)
                        .serialize(KiInfusedShot.CODEC)
                        .build());

    // Stats de entidad (mobs/npc). Sin copyOnDeath: las entidades no respawn.
    public static final Codec<EntityStats> ENTITY_STATS_CODEC = CompoundTag.CODEC.xmap(
            tag -> { EntityStats s = new EntityStats(); s.load(tag); return s; },
            EntityStats::save);

    public static final Supplier<AttachmentType<EntityStats>> ENTITY_STATS =
            REGISTER.register("entity_stats", () ->
                    AttachmentType.builder(EntityStats::new)
                            .serialize(ENTITY_STATS_CODEC)
                            .build());
    public static final Codec<TrainingData> TRAINING_CODEC =
            CompoundTag.CODEC.xmap(
                    tag -> {
                        var td = new TrainingData();
                        td.load(tag);
                        return td;
                    },
                    TrainingData::save);

    public static final Supplier<AttachmentType<TrainingData>> TRAINING =
            REGISTER.register("training", () ->
                    AttachmentType.builder(TrainingData::new)
                            .serialize(TRAINING_CODEC)
                            .copyOnDeath()
                            .build());

    public static final Codec<InstantTransmissionAttachment> INSTANT_TRANSMISSION_CODEC =
            CompoundTag.CODEC.xmap(
                    tag -> {
                        var att = new InstantTransmissionAttachment();
                        att.load(tag);
                        return att;
                    },
                    InstantTransmissionAttachment::save
            );

    public static final Supplier<AttachmentType<InstantTransmissionAttachment>> INSTANT_TRANSMISSION =
            REGISTER.register("instant_transmission", () ->
                    AttachmentType.builder(InstantTransmissionAttachment::new)
                            .serialize(INSTANT_TRANSMISSION_CODEC)
                            .copyOnDeath()
                            .build());


    /** Crónica de Rage Forms: historia del jugador, sobrevive a la muerte y a la reencarnación (ver CharacterReset.KEPT). */
    public static final Codec<com.hmc.zenkai.feature.rage.RageChronicle> RAGE_CHRONICLE_CODEC =
            CompoundTag.CODEC.xmap(
                    tag -> {
                        var c = new com.hmc.zenkai.feature.rage.RageChronicle();
                        c.load(tag);
                        return c;
                    },
                    com.hmc.zenkai.feature.rage.RageChronicle::save
            );

    public static final Supplier<AttachmentType<com.hmc.zenkai.feature.rage.RageChronicle>> RAGE_CHRONICLE =
            REGISTER.register("rage_chronicle", () ->
                    AttachmentType.builder(com.hmc.zenkai.feature.rage.RageChronicle::new)
                            .serialize(RAGE_CHRONICLE_CODEC)
                            .copyOnDeath()
                            .build());

    /**
     * Cámaras multibloque (0.7.2): ¿ya se convirtieron los ítems de cámara viejos (1 ítem = cámara entera) en 2 piezas?
     * Uno para el jugador (inventario, cofre de Ender) y otro para el chunk (contenedores colocados). Ver
     * LegacyChamberItems. Se conserva al morir y al reencarnar: convertir dos veces duplicaría piezas.
     */
    public static final Supplier<AttachmentType<Boolean>> CHAMBERS_MIGRATED =
            REGISTER.register("chambers_migrated", () ->
                    AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath().build());

    public static final Supplier<AttachmentType<Boolean>> CHUNK_CHAMBERS_MIGRATED =
            REGISTER.register("chunk_chambers_migrated", () ->
                    AttachmentType.builder(() -> false).serialize(Codec.BOOL).build());

}