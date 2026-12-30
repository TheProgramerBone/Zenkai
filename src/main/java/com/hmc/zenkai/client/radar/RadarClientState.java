package com.hmc.zenkai.client.radar;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.item.DragonRadarItem;
import com.hmc.zenkai.feature.radar.DragonBallTracker.Ball;
import com.hmc.zenkai.feature.radar.RadarPulsePacket;
import com.hmc.zenkai.feature.radar.RadarTier;
import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Último pulso del radar en el cliente: lectura sobre la barra de acceso y pitido que se acelera al acercarse. */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class RadarClientState {
    private RadarClientState() {}

    /** Sin pulsos en este tiempo (guardado, otra dimensión) la pantalla se vacía. */
    private static final int STALE_TICKS = 50;
    private static final int PING_RANGE = 128, PING_MIN_TICKS = 14, PING_MAX_TICKS = 50;

    private static List<Ball> balls = List.of();
    private static boolean searching;
    private static int age = STALE_TICKS;
    private static int sincePing;
    private static @Nullable ResourceKey<Level> dimension;

    public static List<Ball> balls() { return live() ? balls : List.of(); }
    public static boolean searching() { return live() && searching; }

    private static boolean live() {
        var level = Minecraft.getInstance().level;
        return age < STALE_TICKS && level != null && level.dimension() == dimension;
    }

    /** El radar encendido que lleva en la mano, o EMPTY. */
    static ItemStack held(LocalPlayer player) {
        for (ItemStack s : new ItemStack[]{player.getMainHandItem(), player.getOffhandItem()}) {
            if (s.getItem() instanceof DragonRadarItem && DragonRadarItem.isActive(s)) return s;
        }
        return ItemStack.EMPTY;
    }

    public static void onPulse(RadarPulsePacket pkt) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        boolean hadSignal = !balls().isEmpty();
        balls = pkt.balls();
        searching = pkt.searching();
        dimension = player.level().dimension();
        age = 0;
        if (!hadSignal && !balls.isEmpty()) {
            player.playNotifySound(ModSounds.DRAGON_BALL_RADAR_SEARCHING.get(), SoundSource.PLAYERS, 0.7f, 1f);
        }
        ItemStack stack = held(player);
        if (!stack.isEmpty()) player.displayClientMessage(readout(player, stack), true);
    }

    private static Component readout(LocalPlayer player, ItemStack stack) {
        int level = RadarTier.level(stack);
        if (balls.isEmpty()) {
            return searching ? Component.translatable("messages.zenkai.dragon_ball_radar_searching").withStyle(ChatFormatting.AQUA)
                    : Component.translatable("messages.zenkai.dragon_ball_radar_not_in_range", ZenkaiNumbers.screen((long) RadarTier.range(level)));
        }
        Ball ball = nearest(player);
        if (!RadarTier.showsDistance(level)) return Component.translatable("messages.zenkai.dragon_ball_radar_signal").withStyle(ChatFormatting.GOLD);
        String metres = ZenkaiNumbers.screen(Math.round(distance(player, ball)));
        MutableComponent text = ball.carried() ? Component.translatable("messages.zenkai.dragon_ball_radar_carried", metres)
                : RadarTier.showsStars(level) && ball.stars() > 0
                ? Component.translatable("messages.zenkai.dragon_ball_radar_star", ZenkaiNumbers.screen((long) ball.stars()), metres)
                : Component.translatable("messages.zenkai.dragon_ball_radar_distance", metres);
        return Component.empty().append(text.withStyle(ball.carried() ? ChatFormatting.RED : ChatFormatting.GOLD)).append(" ").append(Component.translatable("messages.zenkai.dragon_ball_radar_scale_short",
                ZenkaiNumbers.screen((long) DragonRadarItem.scale(stack))).withStyle(ChatFormatting.GRAY));
    }

    static @Nullable Ball nearest(LocalPlayer player) {
        Ball best = null;
        for (Ball b : balls()) if (best == null || distance(player, b) < distance(player, best)) best = b;
        return best;
    }

    private static double distance(LocalPlayer player, Ball b) {
        double dx = b.pos().getX() + 0.5 - player.getX(), dz = b.pos().getZ() + 0.5 - player.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        if (age < STALE_TICKS) age++;
        sincePing++;
        if (mc.player == null || held(mc.player).isEmpty()) return;
        Ball ball = nearest(mc.player);
        if (ball == null || ball.carried()) return;
        double d = distance(mc.player, ball);
        if (d > PING_RANGE || sincePing < PING_MIN_TICKS + (PING_MAX_TICKS - PING_MIN_TICKS) * d / PING_RANGE) return;
        sincePing = 0;
        mc.player.playNotifySound(ModSounds.DRAGON_BALL_RADAR_NEAR.get(), SoundSource.PLAYERS, 0.45f, (float) (1.15 - 0.25 * d / PING_RANGE));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        balls = List.of();
        age = STALE_TICKS;
        dimension = null;
    }
}
