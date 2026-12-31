package com.hmc.zenkai.content.blockentity.AllDragonBalls;

import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public class AllDragonBallsEntity extends BlockEntity implements GeoBlockEntity {

    protected static final RawAnimation AWAY_ANIM = RawAnimation.begin().thenPlay("away").thenLoop("idle");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private boolean isAnimating = false;
    private long animationStartTick = 0;
    private static final int ANIMATION_DURATION = 80;

    private boolean summoned = false;

    public AllDragonBallsEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.ALL_DRAGON_BALLS_ENTITY.get(), pos, blockState);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", state -> PlayState.STOP)
                .triggerableAnim("away", AWAY_ANIM));
    }

    public void triggerAwayAnimation() {
        this.triggerAnim("controller", "away");
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    // Sin getTick propio: devolvía el tick entero y las esferas subían y salían disparadas a saltos de 20 fps.

    // ── Estado de invocación (por-posición) ───────────────────────────────────
    public boolean isSummoned() { return summoned; }

    public void setSummoned(boolean v) {
        this.summoned = v;
        setChanged(); // marca el BE para guardarse
    }

    // ── El cielo ──────────────────────────────────────────────────────────────
    private static final long NIGHT = 13000, DAWN = 23000, DAY = 24000;
    /** Ticks que tarda en aclararse: acaba justo cuando las esferas salen disparadas. */
    public static final int SKY_CLEARS = 60;

    /** Ticks de día que saltó la invocación y cuántos se han devuelto ya. */
    private long skySkipped, skyReturned;
    /** Hora del mundo y tiempo de juego justo tras el salto: dicen si alguien ha cambiado la hora por su cuenta. */
    private long skyNight, skyGameTime;

    /** Hace de noche para la invocación y recuerda cuánto adelantó el reloj. Si ya es de noche no toca nada. */
    public void darkenSky(ServerLevel level) {
        long now = level.getDayTime(), hour = Math.floorMod(now, DAY);
        skySkipped = skyReturned = 0;
        if (hour < NIGHT || hour >= DAWN) {
            level.setDayTime(now + Math.floorMod(NIGHT - hour, DAY));
            // Leído de vuelta: en las dimensiones que siguen al reloj del Overworld, setDayTime no hace nada.
            skySkipped = level.getDayTime() - now;
        }
        skyNight = level.getDayTime();
        skyGameTime = level.getGameTime();
        setChanged();
    }

    /**
     * Un tick de cielo aclarándose. Se RESTA lo que se adelantó (no se salta al día siguiente): vuelve la hora que sería sin la
     * invocación y no se mueve la cuenta de días ni la luna.
     */
    public void clearSky(ServerLevel level) {
        if (skySkipped <= 0) return;
        float k = Math.min(1f, animationAge(level) / (float) SKY_CLEARS);
        giveBack(level, Math.round(skySkipped * (double) (k * k * (3 - 2 * k))));
    }

    public void returnAllSky(ServerLevel level) {
        if (skySkipped <= 0) return;
        giveBack(level, skySkipped);
    }

    /**
     * Si alguien durmió o usó /time desde la invocación (también a mitad de aclararse), esa hora manda: restar encima quitaría días y,
     * con ellos, dificultad local. Al revés no hay pérdida posible: nunca se baja de la hora de antes más lo jugado.
     */
    private boolean skyIsOurs(ServerLevel level) {
        long passed = level.getDayTime() + skyReturned - skyNight;
        return passed >= 0 && passed <= level.getGameTime() - skyGameTime + 20;
    }

    private void giveBack(ServerLevel level, long total) {
        if (!skyIsOurs(level)) {
            skySkipped = skyReturned = 0;
            setChanged();
            return;
        }
        long step = total - skyReturned;
        if (step > 0) {
            level.setDayTime(level.getDayTime() - step);
            skyReturned = total;
            // Vanilla manda la hora una vez por segundo: sin esto el sol iría a tirones.
            level.getServer().getPlayerList().broadcastAll(new ClientboundSetTimePacket(level.getGameTime(), level.getDayTime(),
                    level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)), level.dimension());
        }
        if (skyReturned >= skySkipped) skySkipped = skyReturned = 0;
        setChanged();
    }

    public void startAnimation(ServerLevel level) {
        if (!isAnimating) {
            this.isAnimating = true;
            this.animationStartTick = level.getGameTime();
            setChanged();
            triggerAwayAnimation();
        }
    }

    public boolean isAnimating(ServerLevel level) {
        return isAnimating && (level.getGameTime() - animationStartTick < ANIMATION_DURATION);
    }

    public long animationAge(ServerLevel level) { return level.getGameTime() - animationStartTick; }

    /** Con el dragón fuera o las esferas ya marchándose no se puede invocar otra vez. */
    public boolean isBusy() { return summoned || isAnimating; }

    public boolean hasFinishedAnimation(ServerLevel level) {
        return isAnimating && (level.getGameTime() - animationStartTick >= ANIMATION_DURATION);
    }

    public void stopAnimation() {
        this.isAnimating = false;
        setChanged();
    }

    // ── NBT (persistencia por-posición) ───────────────────────────────────────
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("summoned", summoned);
        tag.putBoolean("isAnimating", isAnimating);
        tag.putLong("animationStartTick", animationStartTick);
        if (skySkipped > 0) {
            tag.putLong("skySkipped", skySkipped);
            tag.putLong("skyReturned", skyReturned);
            tag.putLong("skyNight", skyNight);
            tag.putLong("skyGameTime", skyGameTime);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.summoned = tag.getBoolean("summoned");
        this.isAnimating = tag.getBoolean("isAnimating");
        this.animationStartTick = tag.getLong("animationStartTick");
        this.skySkipped = tag.getLong("skySkipped");
        this.skyReturned = tag.getLong("skyReturned");
        this.skyNight = tag.getLong("skyNight");
        this.skyGameTime = tag.getLong("skyGameTime");
    }
}