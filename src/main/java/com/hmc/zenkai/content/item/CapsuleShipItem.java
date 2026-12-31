package com.hmc.zenkai.content.item;

import com.hmc.zenkai.content.block.ShipCapsuleBlock;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.hmc.zenkai.content.entity.misc.ThrownCapsuleEntity;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * La nave comunitaria en su cápsula, con los mismos gestos que una Hoi-Poi llena: clic derecho la LANZA y se despliega donde
 * cae; Shift + clic derecho en el suelo la COLOCA con holograma y un clic sobre ella la despliega.
 */
public class CapsuleShipItem extends Item {
    /** De la cápsula al centro de la nave (el pie de la rampa queda junto a ella), y cuánto puede subir o bajar para apoyarse. */
    private static final int AHEAD = 9, CLIMB = 3;

    public CapsuleShipItem(Properties properties) {
        super(properties);
    }

    /** Yaw de la puerta mirando hacia quien mira con {@code yRot}, en pasos de 45°. */
    public static float facing(float yRot) {
        return Mth.positiveModulo(Math.round((yRot + 180f) / 45f), 8) * 45f;
    }

    /** Centro de la nave cuya rampa acaba junto a la cápsula. */
    public static BlockPos shipSpot(BlockPos capsule, float yaw) {
        Vec3 back = Vec3.directionFromRotation(0f, yaw + 180f).scale(AHEAD);
        return capsule.offset((int) Math.round(back.x), 0, (int) Math.round(back.z));
    }

    /** La deja apoyada sobre lo más alto de su planta, cerca de {@code spot}. Falso si no cabe o no hay suelo. */
    public static boolean settle(CapsuleShipEntity ship, BlockPos spot, float yaw) {
        Level level = ship.level();
        BlockPos.MutableBlockPos at = spot.above(CLIMB).mutable();
        put(ship, at, yaw);
        // Con el terreno ya en contra arriba, se deja a la altura pedida: el holograma rojo se ve donde se intentó.
        if (!level.noCollision(ship, ship.getBoundingBox())) {
            put(ship, spot, yaw);
            return false;
        }
        int drop = 0;
        while (drop < CLIMB * 2 && level.noCollision(ship, ship.getBoundingBox().move(0, -1, 0))) {
            put(ship, at.move(0, -1, 0), yaw);
            drop++;
        }
        if (level.noCollision(ship, ship.getBoundingBox().move(0, -1, 0))) {
            put(ship, spot, yaw);
            return false;
        }
        return ship.fits() && level.getEntities(ship, ship.getBoundingBox(), Entity::isPickable).isEmpty();
    }

    private static void put(CapsuleShipEntity ship, BlockPos pos, float yaw) {
        ship.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0f);
        ship.placeParts();
    }

    /** Despliega la nave. Si no cabe, avisa y no cambia nada. */
    public static boolean deploy(ServerLevel level, BlockPos spot, float yaw, Player owner) {
        CapsuleShipEntity ship = new CapsuleShipEntity(ModEntities.CAPSULE_SHIP.get(), level);
        if (!level.mayInteract(owner, spot) || !settle(ship, spot, yaw)) {
            owner.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.no_room"), true);
            return false;
        }
        ship.setOwner(owner.getUUID());
        level.addFreshEntity(ship);
        level.sendParticles(ParticleTypes.CLOUD, ship.getX(), ship.getY() + 4, ship.getZ(), 160, 3, 2.5, 3, 0.08);
        level.sendParticles(ParticleTypes.POOF, ship.getX(), ship.getY() + 0.5, ship.getZ(), 80, 4, 0.3, 4, 0.05);
        level.playSound(null, ship.blockPosition(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 1.5F, 0.6F);
        level.playSound(null, ship.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1.5F, 0.5F);
        return true;
    }

    @Override
    public @NotNull InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        // Sin Shift no se coloca, se lanza: use() corre justo después de este PASS.
        if (player == null || !player.isShiftKeyDown()) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        BlockPos clicked = ctx.getClickedPos();
        BlockPos at = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(ctx.getClickedFace());
        BlockState state = ModBlocks.SHIP_CAPSULE.get().defaultBlockState()
                .setValue(ShipCapsuleBlock.TURN, (int) (facing(player.getYRot()) / 45f));
        if (!level.getBlockState(at).canBeReplaced() || !state.canSurvive(level, at)) return InteractionResult.FAIL;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        level.setBlock(at, state, 3);
        level.playSound(null, at, SoundEvents.ITEM_FRAME_PLACE, SoundSource.BLOCKS, 0.8F, 1.4F);
        ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player,
                                                           @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW,
                SoundSource.PLAYERS, 0.5F, 0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));
        if (level instanceof ServerLevel sl) {
            ThrownCapsuleEntity thrown = new ThrownCapsuleEntity(sl, player);
            thrown.setItem(stack.copyWithCount(1));
            thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.2F, 1.0F);
            sl.addFreshEntity(thrown);
        }
        player.getCooldowns().addCooldown(this, 10);
        stack.shrink(1);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    /** Dónde se despliega la lanzada: donde cae, pero nunca encima de quien la lanzó. */
    public static BlockPos landingSpot(BlockPos hit, Player thrower) {
        double dx = hit.getX() + 0.5 - thrower.getX(), dz = hit.getZ() + 0.5 - thrower.getZ();
        if (dx * dx + dz * dz >= AHEAD * AHEAD) return hit;
        return shipSpot(new BlockPos(thrower.getBlockX(), hit.getY(), thrower.getBlockZ()), facing(thrower.getYRot()));
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx,
                                @NotNull List<Component> tip, @NotNull TooltipFlag flag) {
        tip.add(Component.translatable("item.zenkai.capsule_ship.desc").withStyle(ChatFormatting.GRAY));
    }
}
