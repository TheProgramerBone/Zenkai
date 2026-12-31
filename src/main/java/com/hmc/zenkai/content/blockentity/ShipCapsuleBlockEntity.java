package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.content.block.ShipCapsuleBlock;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.hmc.zenkai.content.item.CapsuleShipItem;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Sin datos propios: en el cliente lleva la nave de mentira que dibuja el holograma y si cabría donde se ve. */
public class ShipCapsuleBlockEntity extends BlockEntity {
    /** Cada cuánto se vuelve a mirar si cabe: el terreno puede cambiar con la cápsula puesta. */
    private static final int CHECK_EVERY = 10;

    @Nullable private CapsuleShipEntity hologram;
    private BlockState checkedState;
    private long nextCheck;

    public ShipCapsuleBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SHIP_CAPSULE.get(), pos, state);
    }

    /** Solo cliente: la nave donde se posaría, ya marcada con el color que le toca. */
    @Nullable
    public CapsuleShipEntity hologram() {
        if (level == null || !level.isClientSide()) return null;
        long now = level.getGameTime();
        if (hologram == null || checkedState != getBlockState() || now >= nextCheck || now < nextCheck - CHECK_EVERY) {
            if (hologram == null) hologram = new CapsuleShipEntity(ModEntities.CAPSULE_SHIP.get(), level);
            checkedState = getBlockState();
            nextCheck = now + CHECK_EVERY;
            float yaw = ShipCapsuleBlock.yaw(checkedState);
            boolean fits = CapsuleShipItem.settle(hologram, CapsuleShipItem.shipSpot(worldPosition, yaw), yaw);
            hologram.setHologram(fits ? CapsuleShipEntity.Hologram.FITS : CapsuleShipEntity.Hologram.BLOCKED);
        }
        return hologram;
    }
}
