package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.feature.teleport.StructureAnchors;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModStructureSegments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * Viaje a/desde la Habitación del Tiempo. El bloque de portal solo llama a enterHtc/exitHtc.
 *  - enterHtc: recuerda de dónde vino, garantiza la estructura (una sola vez) y teletransporta a la HTC.
 *  - exitHtc:  vuelve al punto guardado; si no hay, cae a la base de Kami en el overworld.
 * El punto de retorno se guarda en los datos persistentes del jugador (sobrevive a relogs).
 */
public final class HtcTravel {
    private HtcTravel() {}

    private static final String RETURN_TAG = "zenkai_htc_return";

    public static void enterHtc(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel htc = server.getLevel(ModDimensions.HTC_LEVEL);
        if (htc == null) return;

        // Recordar de dónde vino (para volver por el portal).
        CompoundTag ret = new CompoundTag();
        ret.putString("dim", player.level().dimension().location().toString());
        ret.putLong("pos", player.blockPosition().asLong());
        player.getPersistentData().put(RETURN_TAG, ret);

        // Asegurar que la estructura de la HTC exista (idempotente, una sola vez por mundo).
        ZenkaiStructurePlacement.ensureHtcStructure(htc);
        renewChests(htc);

        // "htc_spawn" (marcador de datos, ver StructureAnchors) si ya existe; si no, la
        // constante fija de siempre como respaldo (mundo con piezas viejas sin el marcador).
        BlockPos anchor = StructureAnchors.get(server, "htc_spawn");
        BlockPos e = (anchor != null) ? anchor : ModStructureSegments.HTC_ENTRANCE;
        player.teleportTo(htc, e.getX() + 0.5, e.getY(), e.getZ() + 0.5, player.getYRot(), player.getXRot());
    }

    /** Los cofres de la casa, relativos a su base. */
    private static final int[][] CHESTS = {{22, 2, 24}, {23, 2, 24}, {26, 2, 24}, {27, 2, 24}, {22, 2, 28}, {23, 2, 28}, {26, 2, 28}, {27, 2, 28}};

    /**
     * Mundos de antes del 2026-12-26: los cofres normales de la casa pasan a ser los que se rellenan solos. Uno con cosas dentro
     * no se toca: se cambiará cuando su dueño lo vacíe.
     */
    private static void renewChests(ServerLevel htc) {
        // Se leen los ocho estados antes de cambiar ninguno: si no, al ir uno a uno la otra mitad se queda suelta.
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> old = new java.util.LinkedHashMap<>();
        for (int[] c : CHESTS) {
            BlockPos pos = ModStructureSegments.HTC_BASE.offset(c[0], c[1], c[2]);
            var state = htc.getBlockState(pos);
            if (state.is(net.minecraft.world.level.block.Blocks.CHEST)
                    && htc.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity be
                    && (be.getLootTable() != null || be.isEmpty())) old.put(pos, state);
        }
        var whole = java.util.Set.copyOf(old.keySet());
        old.forEach((pos, state) -> {
            boolean single = state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.SINGLE;
            if (!single && !whole.contains(pos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(state)))) return;
            if (htc.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity be) be.setLootTable(null);
            htc.setBlock(pos, com.hmc.zenkai.registry.ModBlocks.REFILL_CHEST.get().withPropertiesOf(state),
                    net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
            // Como los de la casa nueva: la comida es aparte para cada jugador.
            if (htc.getBlockEntity(pos) instanceof com.hmc.zenkai.content.blockentity.RefillChestBlockEntity chest) {
                chest.configure(com.hmc.zenkai.content.blockentity.RefillChestBlockEntity.FOOD,
                        com.hmc.zenkai.content.blockentity.RefillChestBlockEntity.REFILL_TICKS, true, false);
            }
        });
    }

    public static void exitHtc(ServerPlayer player) {
        MinecraftServer server = player.server;

        ServerLevel dst = null;
        BlockPos pos = null;
        CompoundTag pd = player.getPersistentData();
        if (pd.contains(RETURN_TAG)) {
            CompoundTag ret = pd.getCompound(RETURN_TAG);
            ResourceKey<Level> dimKey = ResourceKey.create(
                    Registries.DIMENSION, ResourceLocation.parse(ret.getString("dim")));
            dst = server.getLevel(dimKey);
            pos = BlockPos.of(ret.getLong("pos"));
        }
        if (dst == null) { // fallback: base de Kami en el overworld
            dst = server.overworld();
            BlockPos kami = ZenkaiWorldData.get(server).getPos(ZenkaiStructurePlacement.KEY_KAMI);
            pos = (kami != null) ? kami : dst.getSharedSpawnPos();
        }
        player.teleportTo(dst, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player.getYRot(), player.getXRot());
    }
}