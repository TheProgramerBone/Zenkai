package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Oficio de un namekiano comerciante (al estilo de las profesiones de vanilla). Lo da un BLOQUE DE OFICIO cercano: el
 * conjunto de bloques de cada oficio es un tag de datos ({@code data/zenkai/tags/block/namekian_job/<id>.json}), así que se
 * puede cambiar por datapack sin tocar código. Se usan bloques de vanilla y del mod que ya existen: composter (granjero),
 * cortapiedras (constructor), triturador (minero) y banco de scouter (sabio).
 */
public enum NamekianJob {
    NONE("none"), FARMER("farmer"), BUILDER("builder"), MINER("miner"), SAGE("sage");

    private final String id;
    private final TagKey<Block> workstations;

    NamekianJob(String id) {
        this.id = id;
        this.workstations = TagKey.create(Registries.BLOCK,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namekian_job/" + id));
    }

    public String id() { return id; }

    /** Bloques que dan este oficio (vacío en {@link #NONE}). */
    public TagKey<Block> workstations() { return workstations; }

    public static NamekianJob byId(String id) {
        for (NamekianJob j : values()) if (j.id.equals(id)) return j;
        return NONE;
    }
}
