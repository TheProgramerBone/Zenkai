package com.hmc.zenkai.feature.sense;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.radar.DragonBallTracker;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.feature.combat.entity.EntityStatDef;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * C2S: escaneo por ÁREA del scouter. Dos modos:
 *  - STRONGEST: entidad con MÁS PL en scouter.range. Solo cuentan jugadores con raza y
 *    entidades con stats Zenkai (EntityStats aplicado o JSON display_only). Los mobs vanilla
 *    se ignoran (el scouter "no lee" ki sin firma). Gamerule de boosts apagado -> SIN SEÑAL.
 *  - RADAR: esfera del dragón más cercana en RADAR_RANGE, con el buscador común (DragonBallTracker). Requiere la mejora
 *    DRAGON_RADAR del banco de mejoras; sin ella responde UNAVAILABLE.
 * Responde ScouterAreaDataPacket (posición para la flecha del cliente + PL si aplica).
 */
public record ScouterAreaScanPacket(byte mode) implements CustomPacketPayload {

    /** Valores de mode (byte propio del protocolo, NO el ordinal del enum cliente). */
    public static final byte MODE_STRONGEST = 1;
    public static final byte MODE_RADAR = 2;
    /** Radar de aliados (0.7.2): responde ScouterAllyDataPacket, no ScouterAreaDataPacket. */
    public static final byte MODE_ALLIES = 3;
    /** Como un radar de nivel II, pero solo la más cercana y sin gastar batería: la mejora pide una esfera. */
    private static final int RADAR_RANGE = 1024;
    /** El cliente pide cada 20 ticks; un cliente modificado que pida más seguido no obtiene más. */
    private static final int MIN_INTERVAL_TICKS = 10;
    private static final Map<UUID, Integer> LAST_REQUEST = new HashMap<>();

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

            int now = sp.server.getTickCount();
            Integer last = LAST_REQUEST.get(sp.getUUID());
            // now < last: otro mundo en el mismo proceso, con el contador a cero.
            if (last != null && now >= last && now - last < MIN_INTERVAL_TICKS) return;
            LAST_REQUEST.put(sp.getUUID(), now);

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
        if (com.hmc.zenkai.feature.forms.DivineLayer.radiates(le)) return -1L;   // ki divino: el aparato no lo ve
        if (le instanceof Player p) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
            return att.isRaceChosen() ? ZenkaiStats.shownPowerLevel(p) : -1L;
        }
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

        var balls = DragonBallTracker.scan(sp.serverLevel(), sp.blockPosition(), RADAR_RANGE, 1, false).balls();
        if (balls.isEmpty()) {
            reply(sp, MODE_RADAR, ScouterAreaDataPacket.STATUS_NONE, Vec3.ZERO, 0L);
            return;
        }
        var ball = balls.getFirst();
        // Sin bloque comprobado no se sabe la altura: la flecha apunta al horizonte y no a la cota 0.
        BlockPos pos = ball.exact() ? ball.pos() : ball.pos().atY(sp.getBlockY());
        reply(sp, MODE_RADAR, ScouterAreaDataPacket.STATUS_FOUND, Vec3.atCenterOf(pos), 0L);
    }

    private static void reply(ServerPlayer sp, byte mode, byte status, Vec3 pos, long pl) {
        PacketDistributor.sendToPlayer(sp,
                new ScouterAreaDataPacket(mode, status, pos.x, pos.y, pos.z, pl));
    }
}