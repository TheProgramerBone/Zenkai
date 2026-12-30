package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.effect.GenesEstabilizadosEffect;
import com.hmc.zenkai.content.effect.GenesRebrotandoEffect;
import com.hmc.zenkai.content.effect.HarvestEffect;
import com.hmc.zenkai.content.effect.ImmortalityEffect;
import com.hmc.zenkai.content.effect.MajinEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEffects {
    private ModEffects() {}

    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, Zenkai.MOD_ID);

    public static final DeferredHolder<MobEffect, MobEffect> IMMORTALITY =
            EFFECTS.register("immortality", ImmortalityEffect::new);

    public static final DeferredHolder<MobEffect, MobEffect> MAJIN =
            EFFECTS.register("majin", MajinEffect::new);

    /** Rebote de la cámara de contención de ki (ver {@link GenesRebrotandoEffect}). */
    public static final DeferredHolder<MobEffect, MobEffect> GENES_REBROTANDO =
            EFFECTS.register("genes_rebrotando", GenesRebrotandoEffect::new);

    /** Marcador de la vacuna: el siguiente rebote suma la mitad de tiempo (ver {@link GenesEstabilizadosEffect}). */
    public static final DeferredHolder<MobEffect, MobEffect> GENES_ESTABILIZADOS =
            EFFECTS.register("genes_estabilizados", GenesEstabilizadosEffect::new);

    /** Los cultivos cercanos crecen antes (ver {@link HarvestEffect}). */
    public static final DeferredHolder<MobEffect, MobEffect> HARVEST =
            EFFECTS.register("harvest", HarvestEffect::new);

    /** Frasco de Orgullo de Vegeta: más daño, ninguna curación (ver SaiyanPrideEffect). */
    public static final DeferredHolder<MobEffect, MobEffect> SAIYAN_PRIDE =
            EFFECTS.register("saiyan_pride", com.hmc.zenkai.content.effect.SaiyanPrideEffect::new);

    /** Leche de la Tortuga de Roshi: entrenar sin acumular fatiga (ver TurtleRestEffect). */
    public static final DeferredHolder<MobEffect, MobEffect> TURTLE_REST =
            EFFECTS.register("turtle_rest", com.hmc.zenkai.content.effect.TurtleRestEffect::new);

    /** Guiso de hígado de pez de Namek: ki poco a poco (ver KiSimmerEffect). */
    public static final DeferredHolder<MobEffect, MobEffect> KI_SIMMER =
            EFFECTS.register("ki_simmer", com.hmc.zenkai.content.effect.KiSimmerEffect::new);

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
    }
}