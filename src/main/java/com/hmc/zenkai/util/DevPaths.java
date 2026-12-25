package com.hmc.zenkai.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Rutas de las herramientas de desarrollo (mapas, maquetas y comparativas). La carpeta de trabajo de cada máquina se
 * escribe en {@code tools/banco.path}, relativa a la raíz del proyecto; sin ese archivo se usa {@code run/banco}.
 */
public final class DevPaths {

    private DevPaths() {}

    public static Path banco(Path projectDir) {
        Path pointer = projectDir.resolve("tools/banco.path");
        try {
            if (Files.exists(pointer)) return projectDir.resolve(Files.readString(pointer).trim());
        } catch (IOException ignored) {
            // Puntero ilegible: se usa la carpeta por defecto.
        }
        return projectDir.resolve("run/banco");
    }
}
