package com.hmc.zenkai.feature.master;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

/** Lo que Kaio-sama apunta en su nota. Sin altura: la que da el generador es aproximada y engañaría. */
public record KaioNote(ResourceLocation structure, ResourceLocation dimension, int x, int z) {

    public static final Codec<KaioNote> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("structure").forGetter(KaioNote::structure),
            ResourceLocation.CODEC.fieldOf("dimension").forGetter(KaioNote::dimension),
            Codec.INT.fieldOf("x").forGetter(KaioNote::x),
            Codec.INT.fieldOf("z").forGetter(KaioNote::z)).apply(i, KaioNote::new));

    public static final StreamCodec<FriendlyByteBuf, KaioNote> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, KaioNote::structure,
            ResourceLocation.STREAM_CODEC, KaioNote::dimension,
            ByteBufCodecs.VAR_INT, KaioNote::x,
            ByteBufCodecs.VAR_INT, KaioNote::z,
            KaioNote::new);

    /** Coordenadas exactas y sin separadores: son para teclearlas o pegarlas. */
    public Component coords() {
        return Component.translatable("item.zenkai.kaio_note.coords", String.valueOf(x), String.valueOf(z));
    }

    /** «structure.<mod>.<id>» es la clave que ya usan otros mods; sin traducción, el id legible. */
    public static Component structureName(ResourceLocation id) { return named("structure", id); }

    public static Component dimensionName(ResourceLocation id) { return named("dimension", id); }

    private static Component named(String type, ResourceLocation id) {
        String plain = id.getPath().replace('/', ' ').replace('_', ' ').trim();
        if (!plain.isEmpty()) plain = plain.substring(0, 1).toUpperCase(Locale.ROOT) + plain.substring(1);
        return Component.translatableWithFallback(id.toLanguageKey(type), plain);
    }
}
