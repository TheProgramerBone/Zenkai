package com.hmc.zenkai.content.blockentity;

/**
 * Block entity de máquina con dueño y candado (P6.2). Lo implementan las máquinas con pantalla: las cuatro de
 * KiMachineBlockEntity (Fabricadora, Estación de imbuido, Infusora, Triturador), el generador de FE, el banco de scouter,
 * la cámara de contención y la consola de la cámara de gravedad. Tanques, cables y puertos NO: son automatización.
 * Reglas y NBT: {@link MachineLock}; validación al abrir y el packet del botón: feature/machinelock/.
 */
public interface LockableMachine {
    MachineLock machineLock();
}
