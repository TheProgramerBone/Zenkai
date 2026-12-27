package com.hmc.zenkai.feature.sense;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.feature.combat.entity.EntityStatDef;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * C2S: escaneo por ÁREA del scouter. Dos modos:
 *  - STRONGEST: entidad con MÁS PL en scouter.range. Solo cuentan jugadores con raza y
 *    entidades con stats Zenkai (EntityStats aplicado o JSON display_only). Los mobs vanilla
 *    se ignoran (el scouter "no lee" ki sin firma). Gamerule de boosts apagado -> SIN SEÑAL.
 *  - RADAR: esfera del dragón más cercana (tag zenkai:dragon_balls) en RADAR_RADIUS.
 *    Requiere la mejora DRAGON_RADAR del banco de scouter (ScouterUpgrade.DRAGON_RADAR, ver
 *    ScouterStacks.has); sin ella responde UNAVAILABLE. Ya NO se desbloquea en mesa de
 *    herrería — esa receta (scouter_radar_upgrade_smithing.json) se eliminó a propósito para
 *    que el banco sea el único camino. Búsqueda EFICIENTE: solo chunks YA CARGADOS (getChunkNow, jamás fuerza
 *    carga síncrona) y filtro por paleta de sección (maybeHas) antes de iterar bloques —
 *    la sección de 16³ solo se recorre si su paleta contiene alguna esfera.
 * Responde ScouterAreaDataPacket (posición para la flecha del cliente + PL si aplica).
 */
public record ScouterAreaScanPacket(byte mode) implements CustomPacketPayload {

    /** Valores de mode (byte propio del protocolo, NO el ordinal del enum cliente). */
    public static final byte MODE_STRONGEST = 1;
    public static final byte MODE_RADAR = 2;
    /** Radar de aliados (0.7.2): responde ScouterAllyDataPacket, no ScouterAreaDataPacket. */
    public static final byte MODE_ALLIES = 3;
    private static final int RADAR_RADIUS = 256;

    public static final Type<ScouterAreaScanPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "scouter_area_scan"));

    public static final StreamCodec<FriendlyByteBuf, ScouterAreaScanPacket> STREAM_CODEC =
            StreamCodec.of(
                    (buf, pkt) -> buf.writeByte(pkt.mode()),
                    buf -> new ScouterAreaScanPacket(buf.readByte()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ScouterAreaScanPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;

            // Autoritativo y por el MISMO embudo que el resto: getItemBySlot(HEAD) a pelo
            // ignoraba el slot de Curios (estos dos modos no funcionaban con el scouter ahí)
            // y no comprobaba si el aparato estaba roto.
            ItemStack scouter = ScouterStacks.equipped(sp);
            if (scouter.isEmpty() || ScouterStacks.isBroken(scouter)) return;

            switch (pkt.mode()) {
                case MODE_STRONGEST -> handleStrongest(sp, scouter);
                case MODE_RADAR -> handleRadar(sp, scouter);
                case MODE_ALLIES -> ScouterAllyRadar.handle(sp, scouter);
                default -> { /* byte desconocido: ignorar */ }
            }
        });
    }

    // ------------------------------------------------------------------ STRONGEST

    private static void handleStrongest(ServerPlayer sp, ItemStack scouter) {
        if (!ScouterStacks.has(scouter, ScouterUpgrade.AREA_SCANNER)) {
            reply(sp, MODE_STRONGEST, ScouterAreaDataPacket.STATUS_UNAVAILABLE, Vec3.ZERO, 0L);
            return;
        }
        if (sp.getServer() == null || !ModGameRules.enableRaceBoosts(sp.getServer())) {
            reply(sp, MODE_STRONGEST, ScouterAreaDataPacket.STATUS_NONE, Vec3.ZERO, 0L);
            return;
        }

        // El alcance del área también sale de la mejora, no solo de la config: si no, un
        // scouter sin mejorar encontraría al más fuerte a 64 bloques y no lo vería a 20.
        double r = Math.min(ServerConfig.scouterRange(), ScouterStacks.range(scouter));
        AABB box = AABB.ofSize(sp.position(), r * 2, r * 2, r * 2);

        LivingEntity best = null;
        long bestPl = -1L;
        for (LivingEntity le : sp.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != sp && e.isAlive() && !e.isSpectator())) {
            long pl = zenkaiPowerLevel(le);
            if (pl > bestPl) {
                bestPl = pl;
                best = le;
            }
        }

        if (best != null) {
            // Rastreo (radar de aliados): el hallado queda marcado aunque cambies de modo o se aleje.
            if (ScouterStacks.has(scouter, ScouterUpgrade.ALLY_RADAR)) ScouterAllyRadar.track(sp, best);
            reply(sp, MODE_STRONGEST, ScouterAreaDataPacket.STATUS_FOUND,
                    best.position().add(0, best.getBbHeight() * 0.5, 0), bestPl);
        } else {
            reply(sp, MODE_STRONGEST, ScouterAreaDataPacket.STATUS_NONE, Vec3.ZERO, 0L);
        }
    }

    /**
     * PL con firma Zenkai, o -1 si la entidad no cuenta para el modo (mobs vanilla y
     * jugadores sin raza se ignoran).
     */
    private static long zenkaiPowerLevel(LivingEntity le) {
        if (le instanceof Player p) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
            return att.isRaceChosen() ? ZenkaiStats.shownPowerLevel(p) : -1L;
        }
        if (le.getType().is(com.hmc.zenkai.registry.ModTags.EntityTypes.DIVINE)) return -1L;   // ki divino: el aparato no lo ve
        EntityStats stats = ZenkaiStats.entityStats(le);
        if (stats != null) return ZenkaiStats.shownPowerLevel(le);

        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(le.getType());
        EntityStatDef def = EntityStatsManager.get(id);
        if (def != null && def.displayOnly()) return ZenkaiStats.displayOnlyPl(le, def);

        return -1L;
    }

    // ------------------------------------------------------------------ RADAR

    private static void handleRadar(ServerPlayer sp, ItemStack helmet) {
        if (!ScouterStacks.has(helmet, ScouterUpgrade.DRAGON_RADAR)) {
            reply(sp, MODE_RADAR, ScouterAreaDataPacket.STATUS_UNAVAILABLE, Vec3.ZERO, 0L);
            return;
        }

        BlockPos nearest = findNearestDragonBall(sp.serverLevel(), sp.blockPosition());
        if (nearest != null) {
            reply(sp, MODE_RADAR, ScouterAreaDataPacket.STATUS_FOUND, Vec3.atCenterOf(nearest), 0L);
        } else {
            reply(sp, MODE_RADAR, ScouterAreaDataPacket.STATUS_NONE, Vec3.ZERO, 0L);
        }
    }

    /**
     * Esfera más cercana en RADAR_RADIUS, SOLO en chunks cargados. Por chunk: descarta
     * secciones cuya paleta no contiene esferas (maybeHas = barato); solo las que sí,
     * se iteran bloque a bloque. Poda: chunks cuya esquina más cercana ya queda más lejos
     * que el mejor hallazgo se saltan.
     */
    private static BlockPos findNearestDragonBall(ServerLevel level, BlockPos origin) {
        int minCx = (origin.getX() - RADAR_RADIUS) >> 4, maxCx = (origin.getX() + RADAR_RADIUS) >> 4;
        int minCz = (origin.getZ() - RADAR_RADIUS) >> 4, maxCz = (origin.getZ() + RADAR_RADIUS) >> 4;

        BlockPos nearest = null;
        double bestSqr = (double) RADAR_RADIUS * RADAR_RADIUS;

        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz); // nunca carga chunks, a propósito
                if (chunk == null) continue;

                // Poda horizontal: distancia mínima posible de este chunk al origen.
                double dx = axisGap(origin.getX(), cx << 4, (cx << 4) + 15);
                double dz = axisGap(origin.getZ(), cz << 4, (cz << 4) + 15);
                if (dx * dx + dz * dz > bestSqr) continue;

                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    LevelChunkSection sec = sections[i];
                    if (sec.hasOnlyAir()) continue;
                    if (!sec.maybeHas(s -> s.is(ModTags.Blocks.DRAGON_BALLS_BLOCK))) continue; // paleta

                    int baseY = level.getSectionYFromSectionIndex(i) << 4;
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                if (!sec.getBlockState(x, y, z).is(ModTags.Blocks.DRAGON_BALLS_BLOCK)) continue;
                                BlockPos p = new BlockPos((cx << 4) + x, baseY + y, (cz << 4) + z);
                                double d = origin.distSqr(p);
                                if (d < bestSqr) {
                                    bestSqr = d;
                                    nearest = p;
                                }
                            }
                        }
                    }
                }
            }
        }
        return nearest;
    }

    /** Distancia de v al intervalo [lo, hi] (0 si está dentro). */
    private static double axisGap(int v, int lo, int hi) {
        if (v < lo) return lo - v;
        if (v > hi) return v - hi;
        return 0;
    }

    private static void reply(ServerPlayer sp, byte mode, byte status, Vec3 pos, long pl) {
        PacketDistributor.sendToPlayer(sp,
                new ScouterAreaDataPacket(mode, status, pos.x, pos.y, pos.z, pl));
    }
}