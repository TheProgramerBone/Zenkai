package com.hmc.zenkai.content.item;

import com.hmc.zenkai.feature.radar.DragonBallTracker;
import com.hmc.zenkai.feature.radar.RadarPulsePacket;
import com.hmc.zenkai.feature.radar.RadarTier;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Radar del Dragón. Clic derecho enciende y apaga; agachado, encendido, cambia la escala de la pantalla. Encendido y en la
 * mano gasta FE y manda un pulso por segundo ({@link RadarPulsePacket}); las esferas las encuentra {@link DragonBallTracker} y
 * la pantalla en vivo la dibuja {@code client/radar}. Los niveles ({@link RadarTier}) se suben en el banco de mejoras.
 */
public class DragonRadarItem extends Item {

    private static final String RADAR_ACTIVE = "RadarActive";
    /** Pasos de acercamiento desde la escala más amplia. */
    private static final String RADAR_ZOOM = "RadarZoom";
    private static final int TOGGLE_COOLDOWN_TICKS = 6;
    private static final int PULSE_TICKS = 20;

    public DragonRadarItem(Properties properties) {
        super(properties);
    }

    // ── Estado del stack ─────────────────────────────────────────────────────

    public static boolean isActive(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean(RADAR_ACTIVE);
    }

    private static void setActive(ItemStack stack, boolean on) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (on) tag.putBoolean(RADAR_ACTIVE, true);
            else tag.remove(RADAR_ACTIVE);
        });
    }

    /** Radio de la pantalla, en bloques. */
    public static int scale(ItemStack stack) {
        int[] scales = RadarTier.scales(RadarTier.level(stack));
        int zoom = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(RADAR_ZOOM);
        return scales[scales.length - 1 - Math.floorMod(zoom, scales.length)];
    }

    /** Sin componente = recién hecho o de antes de la 0.8.0: sale con la carga entera de un nivel I. */
    public static int energy(ItemStack stack) {
        int cap = RadarTier.capacity(RadarTier.level(stack));
        return Mth.clamp(stack.getOrDefault(ModDataComponents.STORED_ENERGY.get(), RadarTier.capacity(1)), 0, cap);
    }

    public static boolean isEmpty(ItemStack stack) { return energy(stack) < RadarTier.drain(RadarTier.level(stack)); }

    /** Solo se carga: si se pudiera vaciar, cada radar nuevo regalaría su carga de fábrica a una máquina. */
    public static IEnergyStorage storage(ItemStack stack) {
        return new IEnergyStorage() {
            @Override public int receiveEnergy(int max, boolean simulate) {
                int now = energy(stack);
                int in = Math.min(Math.min(max, com.hmc.zenkai.config.ServerConfig.batteryMaxTransfer()), getMaxEnergyStored() - now);
                if (in <= 0) return 0;
                if (!simulate) stack.set(ModDataComponents.STORED_ENERGY.get(), now + in);
                return in;
            }
            @Override public int extractEnergy(int max, boolean simulate) { return 0; }
            @Override public int getEnergyStored() { return energy(stack); }
            @Override public int getMaxEnergyStored() { return RadarTier.capacity(RadarTier.level(stack)); }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };
    }

    // ── Uso ──────────────────────────────────────────────────────────────────

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // El sonido, solo desde el servidor: playNotifySound también suena en el cliente que la llama y se oía doble.
        if (player instanceof ServerPlayer sp) {
            boolean active = isActive(stack);
            if (active && sp.isShiftKeyDown()) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(RADAR_ZOOM,
                        (tag.getInt(RADAR_ZOOM) + 1) % RadarTier.scales(RadarTier.level(stack)).length));
                say(sp, Component.translatable("messages.zenkai.dragon_ball_radar_scale", ZenkaiNumbers.screen((long) scale(stack))), 1.2F);
            } else if (active) {
                setActive(stack, false);
                say(sp, Component.translatable("messages.zenkai.dragon_ball_radar_off"), 0.7F);
            } else if (isEmpty(stack) && !sp.hasInfiniteMaterials()) {
                say(sp, Component.translatable("messages.zenkai.dragon_ball_radar_empty").withStyle(ChatFormatting.RED), 0.5F);
            } else {
                setActive(stack, true);
                say(sp, Component.translatable("messages.zenkai.dragon_ball_radar_on"), 0.85F);
                pulse(sp, stack);
            }
            sp.getCooldowns().addCooldown(this, TOGGLE_COOLDOWN_TICKS);
        }
        return InteractionResultHolder.success(stack);
    }

    private static void say(ServerPlayer sp, Component text, float pitch) {
        sp.displayClientMessage(text, true);
        sp.playNotifySound(ModSounds.DRAGON_BALL_RADAR_USE.get(), SoundSource.PLAYERS, 0.9F, pitch);
    }

    @Override
    public void inventoryTick(@NotNull ItemStack stack, @NotNull Level level, @NotNull Entity entity, int slot, boolean selected) {
        if (!(entity instanceof ServerPlayer sp)) return;
        if (stack.has(ModDataComponents.RADAR_TARGET.get())) stack.remove(ModDataComponents.RADAR_TARGET.get());   // radares de antes
        if (!isActive(stack) || (sp.tickCount + sp.getId()) % PULSE_TICKS != 0) return;

        // No se mira `selected`: para la mano secundaria vale «la casilla 0 de la barra está elegida», que no dice nada.
        ItemStack main = sp.getMainHandItem();
        if (stack != main && (stack != sp.getOffhandItem() || main.getItem() instanceof DragonRadarItem && isActive(main))) return;

        if (!sp.hasInfiniteMaterials()) {
            int left = energy(stack) - RadarTier.drain(RadarTier.level(stack)) * PULSE_TICKS;
            stack.set(ModDataComponents.STORED_ENERGY.get(), Math.max(0, left));
            if (left <= 0) {
                setActive(stack, false);
                say(sp, Component.translatable("messages.zenkai.dragon_ball_radar_empty").withStyle(ChatFormatting.RED), 0.5F);
                return;
            }
        }
        pulse(sp, stack);
    }

    private static void pulse(ServerPlayer sp, ItemStack stack) {
        int level = RadarTier.level(stack), range = RadarTier.range(level);
        DragonBallTracker.Scan scan = DragonBallTracker.scan(sp.serverLevel(), sp.blockPosition(), range,
                RadarTier.balls(level), RadarTier.showsStars(level));
        List<DragonBallTracker.Ball> balls = new ArrayList<>(scan.balls());
        if (RadarTier.seesPlayers(level)) balls.addAll(DragonBallTracker.carried(sp, range));
        PacketDistributor.sendToPlayer(sp, new RadarPulsePacket(scan.searching(), balls));
    }

    // ── Presentación ─────────────────────────────────────────────────────────

    /** La batería baja cada segundo: sin esto, la mano repetiría la animación de sacar el ítem en cada pulso. */
    @Override
    public boolean shouldCauseReequipAnimation(@NotNull ItemStack oldStack, @NotNull ItemStack newStack, boolean slotChanged) {
        return slotChanged || !oldStack.is(newStack.getItem());
    }

    @Override public boolean isBarVisible(@NotNull ItemStack stack) { return true; }

    @Override
    public int getBarWidth(@NotNull ItemStack stack) {
        return Math.round(13f * energy(stack) / Math.max(1, RadarTier.capacity(RadarTier.level(stack))));
    }

    @Override public int getBarColor(@NotNull ItemStack stack) { return 0x43E88D; }   // el verde de la batería

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext context,
                                @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        int level = RadarTier.level(stack);
        tooltip.add(Component.translatable("tooltip.zenkai.dragon_ball_radar.level", roman(level),
                ZenkaiNumbers.screen((long) RadarTier.range(level))).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(ZenkaiNumbers.screen((long) energy(stack)) + " / "
                + ZenkaiNumbers.screen((long) RadarTier.capacity(level)) + " FE").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.zenkai.dragon_ball_radar.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.zenkai.dragon_ball_radar.zoom").withStyle(ChatFormatting.GRAY));
        if (level < RadarTier.MAX) tooltip.add(Component.translatable("tooltip.zenkai.dragon_ball_radar.upgrade").withStyle(ChatFormatting.DARK_GRAY));
    }

    public static String roman(int level) {
        return switch (level) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; default -> "IV"; };
    }
}
