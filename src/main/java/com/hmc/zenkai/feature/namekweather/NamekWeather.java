package com.hmc.zenkai.feature.namekweather;

import com.hmc.zenkai.registry.ModDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

/**
 * Clima propio de Namek (1c, 2026-12-16). En vanilla las dimensiones que no son el Overworld leen la lluvia de un
 * {@code DerivedLevelData}: copian la de la Tierra y no pueden cambiarla. {@code ServerLevelWeatherMixin} desvía el ciclo de
 * Namek hacia aquí; lo demás (niveles de lluvia y trueno, {@code isRainingAt}, oscurecido del cielo) sigue siendo vanilla.
 *
 * <p>Los rayos también son de aquí y siempre solo visuales: sin fuego, sin daño y sin caballo esqueleto (decisión del usuario).
 */
public final class NamekWeather extends SavedData {

    public enum State {
        CLEAR, RAIN, STORM, GREAT_STORM;

        public boolean raining() { return this != CLEAR; }
        public boolean thundering() { return this == STORM || this == GREAT_STORM; }
        public String key() { return name().toLowerCase(java.util.Locale.ROOT); }

        public static State byOrdinal(int i) {
            return i >= 0 && i < values().length ? values()[i] : CLEAR;
        }
    }

    public record Phase(State state, int ticks) {}

    private static final int MINUTE = 20 * 60;
    static final int CLEAR_MIN = 40 * MINUTE, CLEAR_MAX = 90 * MINUTE;
    static final int RAIN_MIN = 5 * MINUTE, RAIN_MAX = 10 * MINUTE;
    static final int GREAT_MIN = 3 * MINUTE, GREAT_MAX = 5 * MINUTE;
    /** Una de cada tantas lluvias es la gran tormenta; de las demás, una de cada {@link #STORM_ONE_IN} lleva rayos. */
    static final int GREAT_ONE_IN = 15;
    static final int STORM_ONE_IN = 4;

    /** Lo que sube o baja el nivel de lluvia y de trueno por tick, igual que vanilla (5 s de transición). */
    private static final float RAMP = 0.01F;
    /** Probabilidad por tick y jugador de un rayo, como 1 entre N. */
    private static final int STORM_BOLT_ONE_IN = 240;
    private static final int GREAT_BOLT_ONE_IN = 70;
    private static final int BOLT_MIN_DIST = 24, BOLT_MAX_DIST = 96;

    private static final String NAME = "zenkai_namek_weather";

    private State state = State.CLEAR;
    private int ticks;
    /** Falso hasta el primer tick tras cargar: el nivel nace con la lluvia del Overworld y hay que ponerle la suya de golpe. */
    private boolean applied;

    public State state() { return state; }
    public int ticks() { return ticks; }

    /** Qué viene después de {@code current}. Sin estado ni mundo, para poder probarla. */
    public static Phase next(State current, RandomSource random) {
        if (current.raining()) return clearPhase(random);
        if (random.nextInt(GREAT_ONE_IN) == 0) return new Phase(State.GREAT_STORM, between(random, GREAT_MIN, GREAT_MAX));
        State s = random.nextInt(STORM_ONE_IN) == 0 ? State.STORM : State.RAIN;
        return new Phase(s, between(random, RAIN_MIN, RAIN_MAX));
    }

    static Phase clearPhase(RandomSource random) {
        return new Phase(State.CLEAR, between(random, CLEAR_MIN, CLEAR_MAX));
    }

    /** Duración por defecto de un estado forzado por comando. */
    public static int defaultTicks(State state, RandomSource random) {
        return switch (state) {
            case CLEAR -> between(random, CLEAR_MIN, CLEAR_MAX);
            case RAIN, STORM -> between(random, RAIN_MIN, RAIN_MAX);
            case GREAT_STORM -> between(random, GREAT_MIN, GREAT_MAX);
        };
    }

    private static int between(RandomSource random, int min, int max) {
        return min + random.nextInt(max - min + 1);
    }

    public static NamekWeather get(ServerLevel namek) {
        return namek.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(NamekWeather::new, NamekWeather::load), NAME);
    }

    public static NamekWeather load(CompoundTag tag, HolderLookup.Provider registries) {
        NamekWeather w = new NamekWeather();
        w.state = State.byOrdinal(tag.getInt("state"));
        w.ticks = tag.getInt("ticks");
        return w;
    }

    @Override
    public @NotNull CompoundTag save(CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        tag.putInt("state", state.ordinal());
        tag.putInt("ticks", ticks);
        return tag;
    }

    public void set(ServerLevel namek, State state, int ticks) {
        boolean changed = this.state != state;
        this.state = state;
        this.ticks = Math.max(1, ticks);
        setDirty();
        if (changed) PacketDistributor.sendToPlayersInDimension(namek, new NamekWeatherPacket(state));
    }

    /** Sustituye a {@code ServerLevel#advanceWeatherCycle} en Namek. */
    public static void tick(ServerLevel level) {
        NamekWeather w = get(level);
        RandomSource random = level.getRandom();
        if (w.ticks <= 0) {
            // Mundo nuevo (o datos vacíos): se empieza despejado.
            Phase first = clearPhase(random);
            w.set(level, first.state, first.ticks);
        } else if (level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE)) {
            if (--w.ticks <= 0) {
                Phase phase = next(w.state, random);
                w.set(level, phase.state, phase.ticks);
            } else {
                w.setDirty();
            }
        }

        boolean wasRaining = level.isRaining();
        float rainTarget = w.state.raining() ? 1F : 0F;
        float thunderTarget = w.state.thundering() ? 1F : 0F;
        float oldRain = level.rainLevel;
        float oldThunder = level.thunderLevel;
        if (!w.applied) {
            w.applied = true;
            level.setRainLevel(rainTarget);
            level.setThunderLevel(thunderTarget);
        } else {
            level.oRainLevel = oldRain;
            level.oThunderLevel = oldThunder;
            level.rainLevel = approach(oldRain, rainTarget);
            level.thunderLevel = approach(oldThunder, thunderTarget);
        }

        // Mismos avisos al cliente que vanilla, y en el mismo orden.
        var players = level.getServer().getPlayerList();
        if (oldRain != level.rainLevel) {
            players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, level.rainLevel), level.dimension());
        }
        if (oldThunder != level.thunderLevel) {
            players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, level.thunderLevel), level.dimension());
        }
        if (wasRaining != level.isRaining()) {
            players.broadcastAll(new ClientboundGameEventPacket(wasRaining ? ClientboundGameEventPacket.STOP_RAINING
                    : ClientboundGameEventPacket.START_RAINING, 0F), level.dimension());
            players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, level.rainLevel), level.dimension());
            players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, level.thunderLevel), level.dimension());
        }

        if (w.state.thundering() && level.rainLevel > 0.8F) {
            int oneIn = w.state == State.GREAT_STORM ? GREAT_BOLT_ONE_IN : STORM_BOLT_ONE_IN;
            for (ServerPlayer player : level.players()) {
                if (player.isSpectator() || random.nextInt(oneIn) != 0) continue;
                strikeNear(level, player, random);
            }
        }
    }

    private static void strikeNear(ServerLevel level, ServerPlayer player, RandomSource random) {
        double angle = random.nextDouble() * Math.PI * 2;
        double dist = between(random, BOLT_MIN_DIST, BOLT_MAX_DIST);
        int x = (int) Math.floor(player.getX() + Math.cos(angle) * dist);
        int z = (int) Math.floor(player.getZ() + Math.sin(angle) * dist);
        // Nunca cargar ni generar un chunk por un rayo de adorno.
        if (!level.hasChunk(x >> 4, z >> 4)) return;
        BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z));
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        bolt.moveTo(Vec3.atBottomCenterOf(pos));
        bolt.setVisualOnly(true);
        level.addFreshEntity(bolt);
    }

    private static float approach(float value, float target) {
        return value < target ? Math.min(target, value + RAMP) : Math.max(target, value - RAMP);
    }

    public static boolean owns(ServerLevel level) {
        return level.dimension() == ModDimensions.NAMEK_LEVEL;
    }
}
