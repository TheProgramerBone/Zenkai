package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.api.event.MasterPurchaseEvent;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.master.MasterManager;
import com.hmc.zenkai.feature.player.MindBudget;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S técnicas físicas: op 0 = UNLOCK (compra TP), op 1 = BIND (position; -1 desasigna).
 * El servidor revalida (TP suficiente, desbloqueada antes de bindear).
 * masterId (op UNLOCK): "" = compra normal; con un id, es una técnica firma (ver TechniqueDef,
 * "TÉCNICA FIRMA") y solo se concede delante de SU maestro — mismo embudo que SkillBuyPacket.
 */
public record PhysicalTechniquePacket(int op, int tech, int position, String masterId)
        implements CustomPacketPayload {

    public static final Type<PhysicalTechniquePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "physical_technique"));

    public static final StreamCodec<FriendlyByteBuf, PhysicalTechniquePacket> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, PhysicalTechniquePacket::op,
                    ByteBufCodecs.VAR_INT, PhysicalTechniquePacket::tech,
                    ByteBufCodecs.VAR_INT, PhysicalTechniquePacket::position,
                    ByteBufCodecs.stringUtf8(32), PhysicalTechniquePacket::masterId,
                    PhysicalTechniquePacket::new);

    /** Desbloqueo normal (sin maestro delante). */
    public static PhysicalTechniquePacket unlock(PhysicalTechnique t) {
        return unlock(t, "");
    }

    /** Desbloqueo ANTE UN MAESTRO (técnica firma). */
    public static PhysicalTechniquePacket unlock(PhysicalTechnique t, String masterId) {
        return new PhysicalTechniquePacket(0, t.ordinal(), -1, masterId);
    }

    public static PhysicalTechniquePacket bind(PhysicalTechnique t, int position) {
        return new PhysicalTechniquePacket(1, t.ordinal(), position, "");
    }

    public static PhysicalTechniquePacket forget(PhysicalTechnique t) {
        return new PhysicalTechniquePacket(2, t.ordinal(), -1, "");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PhysicalTechniquePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            PhysicalTechnique t = PhysicalTechnique.byOrdinal(pkt.tech());
            if (t == null || !t.enabled()) return;
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);

            if (pkt.op() == 0) {
                if (att.techniques().isUnlocked(t)) return;
                // MIND como capacidad: ocupa mientras la tengas. Ver MindBudget.
                if (!MindBudget.canUnlock(att, t)) return;

                // Técnica firma: solo SU maestro la enseña, en persona (ver TechniquePacket.
                // handleUnlock para el mismo mecanismo del lado ki).
                String master = t.master().isEmpty() ? "" : pkt.masterId();
                if (!t.master().isEmpty()) {
                    if (!TechniqueDef.taughtBy(t.master(), master)) return;
                    Entity masterEntity = MasterManager.findNearby(sp, master);
                    if (masterEntity == null) return;
                    MasterManager.Result r = MasterManager.check(sp, master, masterEntity);
                    if (!r.ok()) { MasterManager.tell(sp, master, r); return; }
                }

                // Las técnicas innatas no se compran: las trae la raza (InnateTechniques).
                if (!t.innateRace().isEmpty()) return;
                // Una técnica de raza requerida (Luna Falsa) solo la compra esa raza; el servidor lo vuelve a validar.
                if (!InnateTechniques.availableTo(t, att.getRace())) return;

                if (att.getTP() < t.tpCost()) return;

                if (!master.isEmpty()) {
                    var event = new MasterPurchaseEvent(sp, master,
                            t.name().toLowerCase(java.util.Locale.ROOT));
                    NeoForge.EVENT_BUS.post(event);
                    if (event.isCanceled()) return;
                }

                att.addTP(-t.tpCost());
                att.techniques().unlock(t);
            } else if (pkt.op() == 1) {
                if (!att.techniques().isUnlocked(t)) return;
                att.techniques().bindPhysical(pkt.position(), t);
            } else if (pkt.op() == 2) {
                // Olvidar: reembolso íntegro y liberación de MIND. Ver handleForget en
                // TechniquePacket para el porqué de no penalizar.
                if (!att.techniques().isUnlocked(t) || !InnateTechniques.refundable(t)) return;
                att.techniques().forget(t);
                // Copiada de una presa (Majin): no costó TP, así que no lo devuelve; si no, tragar y olvidar en bucle daba TP gratis.
                if (!att.flags().copiedTechs().remove(t.id())) att.addTP(t.tpCost());
            } else {
                return;
            }
            PlayerLifeCycle.sync(sp);
        });
    }
}