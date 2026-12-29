package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ModGameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

public class NpcMarkerBlockEntity extends BlockEntity {

    /** Cada cuántos ticks se comprueba si el NPC sigue vivo. */
    private static final int CHECK_INTERVAL = 100;
    /** Comprobaciones fallidas seguidas antes de re-spawnear (margen por chunks descargando). */
    private static final int GRACE_CHECKS = 3;
    /** Espera por defecto hasta volver a aparecer, en ticks: la de siempre (3 comprobaciones). Un
     *  marcador sin valor propio, incluidos los ya colocados en estructuras, se comporta igual que antes. */
    public static final int DEFAULT_RESPAWN_TICKS = CHECK_INTERVAL * GRACE_CHECKS;
    /** Tope del valor del editor, en segundos (un día). */
    public static final int MAX_RESPAWN_SECONDS = 86400;

    /** Tope de NPC por marcador y radios. */
    public static final int MAX_COUNT = 12, MAX_RADIUS = 16, MAX_ACTIVATION = 128;
    /** Grupo (cantidad > 1): no vuelve antes de esto tras caer entero. Constante y no editable: es lo que evita la granja de TP y XP. */
    public static final int GROUP_MIN_RESPAWN_TICKS = 12000;
    private static final int DEFAULT_ACTIVATION = 48;

    /** Una o varias entidades separadas por comas; cada NPC del grupo sale al azar de la lista. */
    private String npcType;
    private int count = 1, radius = 0, activation = 0;
    private final java.util.List<UUID> group = new java.util.ArrayList<>();
    /** Grupo caído: a partir de qué tick del mundo vuelve. */
    private long nextSpawnAt;
    private float yaw = 0.0F;
    private double offX = 0.0D, offY = 0.0D, offZ = 0.0D;
    private UUID npcUuid;
    private int missed = 0;
    /** Segundos hasta volver a aparecer tras desaparecer; -1 = el valor por defecto. */
    private int respawnSeconds = -1;

    public NpcMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.NPC_MARKER.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel server)) return;
        if (npcType == null) return;
        if (server.getGameTime() % CHECK_INTERVAL != 0) return;
        if (ModGameRules.keepStructureNpcs(server.getServer())) return;

        if (count > 1) {
            tickGroup(server);
            return;
        }
        if (activation > 0 && !playerWithin(server, activation)) return;
        if (npcUuid != null) {
            Entity existing = server.getEntity(npcUuid);
            if (existing != null && existing.isAlive()) { missed = 0; return; }
        }
        // La espera es para REAPARECER: un marcador que aún no ha puesto a nadie lo hace en la primera comprobación.
        if (npcUuid != null && ++missed < graceChecks()) return;

        spawnNpc(server);
    }

    /** El grupo entra cuando hay un jugador cerca y solo se repone cuando ha caído ENTERO y pasó la espera. */
    private void tickGroup(ServerLevel server) {
        // Sin nadie cerca no se juzga: un NPC en un chunk descargado parecería muerto.
        if (!playerWithin(server, activation > 0 ? activation : DEFAULT_ACTIVATION)) return;
        if (!group.isEmpty()) {
            for (UUID id : group) {
                Entity e = server.getEntity(id);
                if (e != null && e.isAlive()) { missed = 0; return; }
            }
            if (++missed < GRACE_CHECKS) return;
            group.clear();
            missed = 0;
            int wait = Math.max(GROUP_MIN_RESPAWN_TICKS, respawnSeconds * 20);
            nextSpawnAt = server.getGameTime() + wait;
            setChanged();
            return;
        }
        if (server.getGameTime() >= nextSpawnAt) spawnNpc(server);
    }

    private boolean playerWithin(ServerLevel server, int range) {
        return server.hasNearbyAlivePlayer(worldPosition.getX() + 0.5D, worldPosition.getY() + 0.5D,
                worldPosition.getZ() + 0.5D, range);
    }

    /** Comprobaciones seguidas sin el NPC antes de recrearlo; la granularidad es CHECK_INTERVAL (5 s). */
    private int graceChecks() {
        if (respawnSeconds < 0) return GRACE_CHECKS;
        return Math.max(1, (int) Math.ceil(respawnSeconds * 20.0D / CHECK_INTERVAL));
    }

    /** Los ids de la lista que existen de verdad; vacía si alguno es ilegible o no hay ninguno. */
    public static java.util.List<ResourceLocation> parseTypes(String spec) {
        var out = new java.util.ArrayList<ResourceLocation>();
        if (spec == null) return out;
        for (String part : spec.split(",")) {
            if (part.isBlank()) continue;
            ResourceLocation id = ResourceLocation.tryParse(part.trim());
            if (id == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(id)) return java.util.List.of();
            out.add(id);
        }
        return out;
    }

    /** Aplica los valores del editor. Olvida a los NPC anotados: lo guardado deja de ser válido. */
    public void applyFrom(String types, float newYaw, double x, double y, double z, int respawnSecs,
                          int newCount, int newRadius, int newActivation) {
        this.npcType = types;
        this.yaw = newYaw;
        this.offX = x;
        this.offY = y;
        this.offZ = z;
        this.respawnSeconds = respawnSecs < 0 ? -1 : Math.min(respawnSecs, MAX_RESPAWN_SECONDS);
        this.count = Math.clamp(newCount, 1, MAX_COUNT);
        this.radius = Math.clamp(newRadius, 0, MAX_RADIUS);
        this.activation = Math.clamp(newActivation, 0, MAX_ACTIVATION);
        this.npcUuid = null;
        this.group.clear();
        this.nextSpawnAt = 0;
        this.missed = 0;
        setChanged();
    }

    /** Quita los NPC actuales y los vuelve a crear ya, para ver el cambio sin esperar al tick. */
    public void forceRespawn() {
        if (!(level instanceof ServerLevel server)) return;
        var old = new java.util.ArrayList<>(group);
        if (npcUuid != null) old.add(npcUuid);
        for (UUID id : old) {
            Entity e = server.getEntity(id);
            if (e != null) e.discard();
        }
        npcUuid = null;
        group.clear();
        spawnNpc(server);
    }

    private void spawnNpc(ServerLevel server) {
        var types = parseTypes(npcType);
        if (types.isEmpty()) return;
        for (int i = 0; i < count; i++) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(types.get(server.random.nextInt(types.size())));
            if (!(type.create(server) instanceof Mob mob)) continue;

            double x = worldPosition.getX() + 0.5D + offX;
            double y = worldPosition.getY() + offY;
            double z = worldPosition.getZ() + 0.5D + offZ;
            mob.moveTo(x, y, z, yaw, 0.0F);
            if (radius > 0) {
                // Hasta 10 intentos de sitio libre con suelo dentro del radio; si no lo hay, sale en el marcador.
                for (int t = 0; t < 10; t++) {
                    double rx = x + server.random.nextInt(radius * 2 + 1) - radius;
                    double rz = z + server.random.nextInt(radius * 2 + 1) - radius;
                    mob.moveTo(rx, y, rz, yaw, 0.0F);
                    if (server.noCollision(mob) && !server.noCollision(mob, mob.getBoundingBox().move(0, -1, 0))) break;
                    mob.moveTo(x, y, z, yaw, 0.0F);
                }
            }
            mob.setYBodyRot(yaw);
            mob.setYHeadRot(yaw);
            if (mob instanceof com.hmc.zenkai.content.entity.ZenkaiMasterEntity master) master.setRestYaw(yaw);
            mob.setPersistenceRequired();
            mob.restrictTo(worldPosition, Math.max(12, radius + 6));
            net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(mob, server,
                    server.getCurrentDifficultyAt(worldPosition), MobSpawnType.STRUCTURE, null);
            server.addFreshEntity(mob);
            if (count > 1) group.add(mob.getUUID());
            else npcUuid = mob.getUUID();
        }
        missed = 0;
        setChanged();
    }

    public int getCount() { return count; }
    public int getRadius() { return radius; }
    public int getActivation() { return activation; }
    public int getGroupSize() { return group.size(); }

    public String getNpcType() { return npcType; }
    public float getYaw() { return yaw; }
    public double getOffX() { return offX; }
    public double getOffY() { return offY; }
    public double getOffZ() { return offZ; }
    public int getRespawnSeconds() { return respawnSeconds; }

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        super.loadAdditional(tag, registries);
        npcType = tag.contains("NpcType") ? tag.getString("NpcType") : null;
        count = tag.contains("Count") ? Math.clamp(tag.getInt("Count"), 1, MAX_COUNT) : 1;
        radius = tag.getInt("Radius");
        activation = tag.getInt("Activation");
        nextSpawnAt = tag.getLong("NextSpawnAt");
        group.clear();
        for (var t : tag.getList("Group", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) group.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
        yaw = tag.getFloat("Yaw");
        offX = tag.getDouble("OffX");
        offY = tag.getDouble("OffY");
        offZ = tag.getDouble("OffZ");
        npcUuid = tag.hasUUID("NpcUuid") ? tag.getUUID("NpcUuid") : null;
        // Sin la clave (marcadores ya colocados en estructuras) = el valor por defecto.
        respawnSeconds = tag.contains("RespawnSeconds") ? tag.getInt("RespawnSeconds") : -1;
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        super.saveAdditional(tag, registries);
        if (npcType != null) tag.putString("NpcType", npcType);
        if (count > 1) tag.putInt("Count", count);
        if (radius > 0) tag.putInt("Radius", radius);
        if (activation > 0) tag.putInt("Activation", activation);
        if (nextSpawnAt > 0) tag.putLong("NextSpawnAt", nextSpawnAt);
        if (!group.isEmpty()) {
            var list = new net.minecraft.nbt.ListTag();
            group.forEach(id -> list.add(net.minecraft.nbt.NbtUtils.createUUID(id)));
            tag.put("Group", list);
        }
        tag.putFloat("Yaw", yaw);
        tag.putDouble("OffX", offX);
        tag.putDouble("OffY", offY);
        tag.putDouble("OffZ", offZ);
        if (npcUuid != null) tag.putUUID("NpcUuid", npcUuid);
        if (respawnSeconds >= 0) tag.putInt("RespawnSeconds", respawnSeconds);
    }
}