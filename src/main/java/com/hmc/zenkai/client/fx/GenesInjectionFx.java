package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/**
 * Inyección de la vacuna y el antibiótico de genes en PRIMERA PERSONA. Vanilla no mueve nada con {@code UseAnim.BLOCK}
 * si el ítem no es un escudo, así que parecía que no pasaba nada. Dos gestos distintos a propósito:
 * <ul>
 *   <li>en uno mismo (mientras se mantiene el clic): la jeringa viene hacia el cuerpo y se va hundiendo, temblando;</li>
 *   <li>en un animal (al confirmarlo el servidor): una estocada corta hacia delante.</li>
 * </ul>
 * La estocada pinta la pila recordada: al gastar la última, la mano ya está vacía cuando toca animarla.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class GenesInjectionFx {
    private GenesInjectionFx() {}

    private static final long JAB_MS = 500;

    private static ItemStack jabStack = ItemStack.EMPTY;
    private static InteractionHand jabHand = InteractionHand.MAIN_HAND;
    private static long jabStart;

    /** El servidor confirmó que la medicina entró en un animal. */
    public static void jab(boolean vaccine, boolean offHand) {
        jabStack = new ItemStack(vaccine ? ModItems.GENES_VACCINE.get() : ModItems.GENES_ANTIBIOTIC.get());
        jabHand = offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        jabStart = System.currentTimeMillis();
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || e.isCanceled()) return;
        HumanoidArm arm = e.getHand() == InteractionHand.MAIN_HAND ? p.getMainArm() : p.getMainArm().getOpposite();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        PoseStack pose = e.getPoseStack();

        long since = System.currentTimeMillis() - jabStart;
        if (!jabStack.isEmpty() && since >= JAB_MS) jabStack = ItemStack.EMPTY;
        if (!jabStack.isEmpty() && e.getHand() == jabHand) {
            float s = Mth.sin(Mth.PI * since / (float) JAB_MS);     // va y vuelve
            pose.pushPose();
            pose.translate(side * (0.56f - 0.38f * s), -0.52f + 0.26f * s, -0.72f - 0.45f * s);
            pose.mulPose(Axis.XP.rotationDegrees(-45f * s));
            pose.mulPose(Axis.ZP.rotationDegrees(side * 25f * s));
            draw(e, p, jabStack, arm);
            pose.popPose();
            return;
        }

        ItemStack stack = e.getItemStack();
        if (!p.isUsingItem() || p.getUsedItemHand() != e.getHand() || !isMedicine(stack)) return;
        float used = stack.getUseDuration(p) - (p.getUseItemRemainingTicks() - e.getPartialTick() + 1f);
        float in = Mth.clamp(used / 8f, 0f, 1f);
        in = in * in * (3f - 2f * in);                              // acercarse
        float push = Mth.clamp((used - 8f) / 22f, 0f, 1f);          // hundirla
        float shake = used > 8f ? Mth.sin(used * 2.4f) * 0.006f : 0f;
        pose.pushPose();
        pose.translate(side * (0.56f - 0.36f * in - 0.07f * push) + shake,
                -0.52f + 0.20f * in - 0.10f * push, -0.72f + 0.04f * in);
        pose.mulPose(Axis.YP.rotationDegrees(side * 20f * in));
        pose.mulPose(Axis.ZP.rotationDegrees(side * 55f * in));
        draw(e, p, stack, arm);
        pose.popPose();
    }

    private static boolean isMedicine(ItemStack s) {
        return s.is(ModItems.GENES_VACCINE.get()) || s.is(ModItems.GENES_ANTIBIOTIC.get());
    }

    /** Sustituye el dibujo vanilla de esa mano por el ítem en la pose actual. */
    private static void draw(RenderHandEvent e, LocalPlayer p, ItemStack stack, HumanoidArm arm) {
        e.setCanceled(true);
        boolean left = arm == HumanoidArm.LEFT;
        Minecraft.getInstance().gameRenderer.itemInHandRenderer.renderItem(p, stack,
                left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                left, e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight());
    }
}
