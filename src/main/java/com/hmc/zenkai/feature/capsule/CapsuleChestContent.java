package com.hmc.zenkai.feature.capsule;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Data component {@code zenkai:capsule_chest_content} de una cápsula-baúl LLENA (0.7.2). Ausente = vacía. Como el de la
 * Hoi-Poi ({@link CapsuleContent}), el ítem solo lleva el id del archivo de {@link CapsuleStorage} y el resumen del
 * tooltip (qué bloque y cuántos objetos): el contenido vive en disco, y dos copias del stack apuntan al MISMO archivo, que
 * se borra al colocar la primera (la segunda sale vacía).
 */
public record CapsuleChestContent(UUID id, ResourceLocation block, int items) {

    public static final Codec<CapsuleChestContent> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(CapsuleChestContent::id),
            ResourceLocation.CODEC.fieldOf("block").forGetter(CapsuleChestContent::block),
            Codec.INT.fieldOf("items").forGetter(CapsuleChestContent::items)
    ).apply(i, CapsuleChestContent::new));

    public static final StreamCodec<ByteBuf, CapsuleChestContent> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, CapsuleChestContent::id,
            ResourceLocation.STREAM_CODEC, CapsuleChestContent::block,
            ByteBufCodecs.VAR_INT, CapsuleChestContent::items,
            CapsuleChestContent::new);
}
