package com.hmc.zenkai.compat.ponder;

import net.neoforged.fml.ModList;

/**
 * Puente opcional con Ponder — la librería de tutoriales 3D en pantalla que Create separó de su
 * jar principal desde 1.21.1 (net.createmod.ponder, licencia MIT). Sigue el mismo patrón que
 * CuriosCompat: cualquier tipo de la API de Ponder vive exclusivamente en clases que solo se
 * cargan desde el interior de Impl, nunca en la firma de una función pública de esta clase. Así,
 * si alguien juega sin Ponder instalado, la JVM jamás intenta resolver esos tipos y el resto del
 * jar de Zenkai no se entera de que la dependencia falta.
 *
 * Uso: llamar a {@link #register()} una única vez desde el setup de cliente (FMLClientSetupEvent),
 * igual que hace Create en CreateClient.clientInit(...) con su propio plugin.
 */
public final class PonderCompat {
    private PonderCompat() {}

    private static final boolean LOADED = ModList.get().isLoaded("ponder");

    public static boolean isLoaded() {
        return LOADED;
    }

    /**
     * Solo en desarrollo. Catnip (la base que trae Ponder) busca su pieza de plataforma con el cargador de clases del hilo
     * que la toca primero, y en el arranque de Ponder ese hilo a veces trae el de la aplicación: el juego no entraba
     * («NeoForgePlatformHelper not a subtype», al azar). Se inicializa aquí, desde el constructor del mod, con el
     * cargador de los mods; así la búsqueda ya está hecha cuando Ponder arranca.
     */
    public static void warmUpInDev() {
        if (!LOADED || net.neoforged.fml.loading.FMLEnvironment.production) return;
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        ClassLoader mods = PonderCompat.class.getClassLoader();
        try {
            thread.setContextClassLoader(mods);
            Class.forName("net.createmod.catnip.platform.CatnipServices", true, mods);
        } catch (ClassNotFoundException e) {
            com.hmc.zenkai.Zenkai.LOGGER.warn("Ponder sin CatnipServices: no se prepara", e);
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    /** Registra el plugin de escenas de Zenkai en Ponder. No hace nada si el mod no está presente. */
    public static void register() {
        if (!LOADED) return;
        Impl.register();
    }

    private static final class Impl {
        static void register() {
            net.createmod.ponder.foundation.PonderIndex.addPlugin(new ZenkaiPonderPlugin());
        }
    }
}
