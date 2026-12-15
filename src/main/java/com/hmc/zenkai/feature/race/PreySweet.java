package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.feature.Race;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.EntityType;

import java.util.Optional;
import java.util.UUID;

/**
 * La presa que lleva dentro un caramelo o un chocolate del Rayo: con ella, {@code maker} cobra al comerlo lo mismo que
 * con la Absorción. Solo vive en el stack mientras sirve de algo (MajinCandyItem.worthKeeping): sin ella el dulce es uno
 * cualquiera y se apila. {@code race}: la de una presa jugador, o null.
 */
public record PreySweet(EntityType<?> type, long powerLevel, UUID maker, Race race) {

    public static final Codec<PreySweet> CODEC = RecordCodecBuilder.create(i -> i.group(
            BuiltInRegistries.ENTITY_TYPE.byNameCodec().fieldOf("type").forGetter(PreySweet::type),
            Codec.LONG.fieldOf("power_level").forGetter(PreySweet::powerLevel),
            UUIDUtil.CODEC.fieldOf("maker").forGetter(PreySweet::maker),
            Codec.STRING.xmap(Race::valueOf, Race::name).optionalFieldOf("race")
                    .forGetter(s -> Optional.ofNullable(s.race()))
    ).apply(i, (type, pl, maker, race) -> new PreySweet(type, pl, maker, race.orElse(null))));

    public static final StreamCodec<RegistryFriendlyByteBuf, PreySweet> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.registry(Registries.ENTITY_TYPE), PreySweet::type,
            ByteBufCodecs.VAR_LONG, PreySweet::powerLevel,
            UUIDUtil.STREAM_CODEC, PreySweet::maker,
            ByteBufCodecs.VAR_INT, s -> s.race() == null ? -1 : s.race().ordinal(),
            (type, pl, maker, race) -> new PreySweet(type, pl, maker, race < 0 ? null : Race.values()[race]));
}
