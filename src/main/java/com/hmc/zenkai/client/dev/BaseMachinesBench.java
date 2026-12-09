package com.hmc.zenkai.client.dev;

import com.google.gson.JsonObject;
import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * HERRAMIENTA DE DESARROLLO: escenario {@code base} del banco (tools/vfx_bench.py), para medir lo que cuestan muchas
 * máquinas de base a la vez. Rejillas de torretas y de generadores de barrera con lente, FE y fluido que se reponen solos
 * mientras dura el escenario, y blancos que no mueren ni arden (cáscaras sin IA). Usar SOLO sobre una copia extraplana.
 */
final class BaseMachinesBench {
    private BaseMachinesBench() {}

    record Params(int turrets, int barriers, int targets, boolean range, boolean multishot, int tier) {}

    private static final int COLUMNS = 8, SPACING = 3;
    private static final List<BlockPos> PLACED = new ArrayList<>();
    private static final List<Entity> TARGETS = new ArrayList<>();
    private static ServerLevel level;
    private static boolean listening;

    static CompletableFuture<JsonObject> build(Minecraft mc, Vec3 feet, Params p) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return CompletableFuture.failedFuture(new IllegalStateException("sin mundo"));
        UUID id = mc.player.getUUID();
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) { f.completeExceptionally(new IllegalStateException("jugador no está en el servidor")); return; }
            ServerLevel sl = sp.serverLevel();
            removeNow();
            level = sl;
            if (!listening) {
                NeoForge.EVENT_BUS.addListener(BaseMachinesBench::refill);
                listening = true;
            }
            server.setDifficulty(Difficulty.NORMAL, true);   // en Pacífico los blancos se borran
            BlockPos origin = BlockPos.containing(feet).offset(-COLUMNS * SPACING / 2, 0, 6);
            int cell = 0;
            for (int i = 0; i < p.turrets(); i++, cell++) turret(sl, cell(origin, cell), p);
            for (int i = 0; i < p.barriers(); i++, cell++) barrier(sl, cell(origin, cell), p);
            // Blancos en los pasillos de la rejilla, repartidos por ella.
            int rows = Math.max(1, (cell + COLUMNS - 1) / COLUMNS);
            for (int i = 0; i < p.targets(); i++) {
                Husk h = EntityType.HUSK.create(sl);
                if (h == null) break;
                int col = (i * 3) % (COLUMNS - 1), row = (i * 5) % rows;
                h.moveTo(origin.getX() + col * SPACING + 2.0, origin.getY(), origin.getZ() + row * SPACING + 2.0, 180f, 0f);
                h.setNoAi(true);
                h.setInvulnerable(true);
                h.setPersistenceRequired();
                sl.addFreshEntity(h);
                TARGETS.add(h);
            }
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
            sp.teleportTo(sl, feet.x, feet.y + 10, feet.z - 2, 0f, 28f);
            JsonObject r = new JsonObject();
            r.addProperty("turrets", p.turrets());
            r.addProperty("barriers", p.barriers());
            r.addProperty("targets", TARGETS.size());
            f.complete(r);
        });
        return f;
    }

    private static BlockPos cell(BlockPos origin, int i) {
        return origin.offset((i % COLUMNS) * SPACING, 0, (i / COLUMNS) * SPACING);
    }

    private static ItemStack lens(int tier) {
        return new ItemStack(ModItems.NAMEK_LENSES.get(KiEnergyType.byOrdinal(tier)).get());
    }

    private static void turret(ServerLevel sl, BlockPos pos, Params p) {
        sl.setBlock(pos, ModBlocks.KI_TURRET.get().defaultBlockState(), 3);
        PLACED.add(pos);
        if (!(sl.getBlockEntity(pos) instanceof KiTurretBlockEntity be)) return;
        be.items().setStackInSlot(KiTurretBlockEntity.SLOT_LENS, lens(p.tier()));
        if (p.range() || p.multishot()) {
            be.items().setStackInSlot(KiTurretBlockEntity.SLOT_MODULE, new ItemStack(ModItems.TURRET_MODULE.get()));
        }
        if (p.range()) be.items().setStackInSlot(KiTurretBlockEntity.SLOT_RANGE, new ItemStack(ModItems.TURRET_RANGE_UPGRADE.get(), 2));
        if (p.multishot()) be.items().setStackInSlot(KiTurretBlockEntity.SLOT_MULTISHOT, new ItemStack(ModItems.TURRET_MULTISHOT_UPGRADE.get()));
    }

    private static void barrier(ServerLevel sl, BlockPos pos, Params p) {
        sl.setBlock(pos, ModBlocks.BARRIER_GENERATOR.get().defaultBlockState(), 3);
        PLACED.add(pos);
        if (!(sl.getBlockEntity(pos) instanceof BarrierGeneratorBlockEntity be)) return;
        be.items().setStackInSlot(BarrierGeneratorBlockEntity.SLOT_LENS, lens(p.tier()));
    }

    private static void refill(ServerTickEvent.Pre e) {
        if (level == null || level.getGameTime() % 10 != 0) return;
        for (BlockPos pos : PLACED) {
            if (level.getBlockEntity(pos) instanceof KiTurretBlockEntity t) {
                t.fillEnergyForTests(200_000);
                t.tank().fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), 100_000), IFluidHandler.FluidAction.EXECUTE);
            } else if (level.getBlockEntity(pos) instanceof BarrierGeneratorBlockEntity b) {
                b.fillEnergyForTests(200_000);
            }
        }
    }

    /** Quita máquinas y blancos (hilo del servidor). */
    private static void removeNow() {
        if (level == null) return;
        TARGETS.forEach(Entity::discard);
        TARGETS.clear();
        ServerLevel sl = level;
        level = null;
        for (BlockPos pos : PLACED) {
            if (sl.getBlockEntity(pos) instanceof KiTurretBlockEntity t) {
                for (int i = 0; i < KiTurretBlockEntity.SLOTS; i++) t.items().setStackInSlot(i, ItemStack.EMPTY);
            } else if (sl.getBlockEntity(pos) instanceof BarrierGeneratorBlockEntity b) {
                b.items().setStackInSlot(BarrierGeneratorBlockEntity.SLOT_LENS, ItemStack.EMPTY);
            }
            sl.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
        PLACED.clear();
    }

    static void clear(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server != null) server.execute(BaseMachinesBench::removeNow);
    }
}
