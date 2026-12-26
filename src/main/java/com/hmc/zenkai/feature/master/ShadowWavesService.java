package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.feature.training.ShadowWaves;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * «Oleadas de sombras» de Mr. Popo. En su lista sale una sola vez, sin nivel ({@code level} null); al elegirlo en el submenú el
 * cliente reclama {@link #idOf}, que {@code PopoEntity.service} resuelve al mismo servicio con su nivel.
 */
public record ShadowWavesService(@Nullable ShadowWaves.Level level) implements MasterService {

    public static final String ID = "waves";

    public static String idOf(ShadowWaves.Level level) { return ID + "_" + level.id(); }

    /** El nivel que pide ese id, o null si no es uno. */
    public static @Nullable ShadowWavesService byId(String id) {
        for (ShadowWaves.Level l : ShadowWaves.Level.values()) if (idOf(l).equals(id)) return new ShadowWavesService(l);
        return null;
    }

    @Override public String id() { return level == null ? ID : idOf(level); }
    @Override public Component label(ServerPlayer sp) { return Component.translatable("master.zenkai.popo.service.waves"); }
    @Override public Component description(ServerPlayer sp) { return Component.translatable("master.zenkai.popo.service.waves.desc"); }
    @Override public boolean available(ServerPlayer sp) { return ShadowWaves.whyNot(sp) == null; }

    @Override
    public Component tooltip(ServerPlayer sp) {
        Component why = ShadowWaves.whyNot(sp);
        return why == null ? Component.empty() : why;
    }

    @Override
    public boolean claim(ServerPlayer sp) { return level != null && ShadowWaves.start(sp, level); }
}
