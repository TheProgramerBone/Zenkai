package com.hmc.zenkai.gametest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Gametest PESADO: uno o más segundos de hilo de servidor (casi siempre, generación de mundo). Las pasadas rápidas y por
 * zona no lo corren; la completa y {@code -Ppruebas=pesadas}, sí. Ver {@link GameTestSelection}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface HeavyTest {
}
