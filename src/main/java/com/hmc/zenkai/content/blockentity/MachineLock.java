package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.feature.party.PartyManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Dueño y candado de una máquina (P6.2 del plan de auditorías). Pieza común que guarda cada block entity con pantalla
 * ({@link LockableMachine}) en su NBT, bajo «ZenkaiLock»; no es una base nueva porque las máquinas ya cuelgan de bases
 * distintas (KiMachineBlockEntity, BaseContainerBlockEntity, BlockEntity a secas) y meterlas en una sola cambiaría su NBT.
 *
 * Reglas (las valida SIEMPRE el servidor, el cliente solo pinta el botón):
 * - Sin dueño = sin candado: las máquinas colocadas antes de la 0.7.0 siguen abriéndose para cualquiera. El dueño se fija
 *   al colocar (MachineLockEvents, evento de colocación) y solo si no había uno; quien rompa y recoloque una máquina pasa a
 *   ser su dueño: el ítem soltado conserva su estado y el modo del candado, nunca el dueño ({@code MachineState}).
 * - Modo por defecto EVERYONE («cualquiera»): no se endurece nada por sorpresa; el dueño cierra si quiere.
 * - «Mi party» mira la party del DUEÑO por UUID en PartyManager, así que funciona con el dueño desconectado.
 * - Un OP (permiso 2) abre y rompe siempre: un admin tiene que poder sacar una máquina abandonada.
 * - La automatización no pasa por aquí: capabilities de ítems, fluido y FE quedan como estaban.
 */
public final class MachineLock {

    public enum Mode {
        EVERYONE, PARTY, OWNER;

        public Mode next() { return values()[(ordinal() + 1) % values().length]; }

        public String langKey() { return "screen.zenkai.machine_lock.mode." + name().toLowerCase(java.util.Locale.ROOT); }

        public static Mode byId(int id) { return id >= 0 && id < values().length ? values()[id] : EVERYONE; }
    }

    /** Nombre de la clave en el NBT del block entity. */
    public static final String TAG = "ZenkaiLock";

    private final Runnable onChange;
    @Nullable private UUID owner;
    /** Último nombre conocido del dueño, para el aviso de rechazo con el dueño desconectado. */
    private String ownerName = "";
    private Mode mode = Mode.EVERYONE;

    public MachineLock(Runnable onChange) { this.onChange = onChange; }

    @Nullable public UUID owner() { return owner; }
    public String ownerName() { return ownerName; }
    public Mode mode() { return mode; }
    public boolean hasOwner() { return owner != null; }
    public boolean isOwner(Player p) { return owner != null && owner.equals(p.getUUID()); }

    /** Fija el dueño si aún no tiene. Devuelve true si lo fijó. */
    public boolean claim(Player p) {
        if (owner != null) return false;
        owner = p.getUUID();
        ownerName = p.getGameProfile().getName();
        onChange.run();
        return true;
    }

    public void setMode(Mode m) {
        if (m == mode) return;
        mode = m;
        onChange.run();
    }

    /** Solo para gametests y comandos de depuración: dueño concreto sin jugador de verdad. */
    /**
     * Una pieza SIN dueño que entra en una cámara multibloque toma el del guía (ChamberFormation). Caso real: la mitad de
     * arriba de una cámara de antes de la 0.7.2 no tenía block entity ni dueño, y sin esto no se uniría a la de abajo.
     * No pisa un dueño que ya exista.
     */
    public void adoptOwner(MachineLock from) {
        if (owner != null || from.owner == null) return;
        owner = from.owner;
        ownerName = from.ownerName;
        onChange.run();
    }

    public void setOwnerForTests(@Nullable UUID id, String name) {
        owner = id;
        ownerName = name;
        onChange.run();
    }

    /** OP de servidor: entra siempre (y en un mundo de un jugador con trucos, también). */
    public static boolean bypass(ServerPlayer sp) { return sp.hasPermissions(2); }

    /** ¿Puede este jugador usar la máquina (abrir su pantalla, romperla)? */
    public boolean canAccess(ServerPlayer sp) {
        return canAccess(sp.server, sp.getUUID()) || bypass(sp);
    }

    /** La misma regla por UUID, sin el atajo de OP (lo que comprueban los gametests). */
    public boolean canAccess(MinecraftServer server, UUID who) {
        if (owner == null || mode == Mode.EVERYONE || owner.equals(who)) return true;
        if (mode == Mode.PARTY) {
            // Como RageListeners.sameParty: la party del dueño contiene al otro (members incluye al líder).
            PartyManager.Party party = PartyManager.get(server).partyOf(owner);
            return party != null && party.members.contains(who);
        }
        return false;
    }

    /** Aviso del rechazo, con el nombre del dueño y qué candado tiene. */
    public Component refusal() {
        String key = mode == Mode.PARTY ? "messages.zenkai.machine_lock.denied_party" : "messages.zenkai.machine_lock.denied_owner";
        return Component.translatable(key, ownerName.isEmpty() ? "?" : ownerName);
    }

    // ── NBT ──────────────────────────────────────────────────────────────────

    public void save(CompoundTag beTag) {
        if (owner == null) return;   // sin dueño no se escribe nada: el NBT de una máquina vieja queda igual
        CompoundTag t = new CompoundTag();
        t.putUUID("Owner", owner);
        t.putString("OwnerName", ownerName);
        t.putInt("Mode", mode.ordinal());
        beTag.put(TAG, t);
    }

    public void load(CompoundTag beTag) {
        // Sin la clave no se toca nada: una máquina vieja ya arranca sin dueño, y los paquetes de bloque parciales
        // (la cámara de contención manda solo GlowType) no deben borrar un dueño.
        if (!beTag.contains(TAG)) return;
        CompoundTag t = beTag.getCompound(TAG);
        owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
        ownerName = t.getString("OwnerName");
        mode = Mode.byId(t.getInt("Mode"));
    }
}
