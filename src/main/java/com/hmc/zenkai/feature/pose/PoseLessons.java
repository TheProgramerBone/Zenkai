package com.hmc.zenkai.feature.pose;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.entity.namek.GinyuEntity;
import com.hmc.zenkai.content.entity.overworld.SaibamanEntity;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.advancement.ZenkaiTriggers;
import com.hmc.zenkai.feature.master.MasterChat;
import com.hmc.zenkai.feature.master.MasterManager;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.scene.MasterScene;
import com.hmc.zenkai.feature.master.scene.MasterScenes;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Cómo se consiguen las posturas: las enseña un maestro desde su pestaña Servicios (gratis, haciéndola juntos), y quien ya la
 * sabe puede repetirla con él poniéndosela a su lado. Las frases del maestro van solo al jugador que la pide.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class PoseLessons {
    private PoseLessons() {}

    /** A esta distancia, ponerse una postura que él enseña hace que se una. */
    private static final double JOIN_DISTANCE = 6.0;
    /** Entre dos veces que un maestro se une solo al mismo jugador: repetir en la rueda no llena el chat. */
    private static final int JOIN_COOLDOWN = 400;
    /** Lo lejos que se entera un jugador de la caída de Ginyu. */
    private static final double GINYU_RANGE = 32.0;

    private static final Map<ServerPlayer, Long> JOINED = new WeakHashMap<>();

    public static boolean knows(ServerPlayer sp, CombatPose pose) {
        return pose == CombatPose.GREETING || PlayerStatsAttachment.get(sp).getPoses().contains(pose.id());
    }

    /** La aprende si no la sabía, y lo anuncia: arriba de la pantalla y en el chat. */
    public static void learn(ServerPlayer sp, CombatPose pose) {
        if (knows(sp, pose)) return;
        PlayerStatsAttachment.get(sp).learnPose(pose.id());
        PlayerLifeCycle.sync(sp);
        Component message = Component.translatable("messages.zenkai.pose.learned",
                Component.translatable(pose.langKey()).withStyle(ChatFormatting.GOLD));
        NoticePacket.sendGood(sp, message);
        sp.sendSystemMessage(message);
        ZenkaiTriggers.MILESTONE.get().trigger(sp, ZenkaiTriggers.Kinds.POSE_ + pose.id());
    }

    /** Las que enseña ese maestro, como servicios de su pantalla. */
    public static List<MasterService> services(String masterId) {
        List<MasterService> out = new ArrayList<>();
        for (CombatPose pose : CombatPose.values()) if (masterId.equals(pose.master())) out.add(new Lesson(masterId, pose));
        return out;
    }

    public record Lesson(String masterId, CombatPose pose) implements MasterService {
        @Override public String id() { return "pose_" + pose.id(); }

        @Override public Component label(ServerPlayer sp) { return Component.translatable(pose.langKey()); }

        @Override public Component description(ServerPlayer sp) { return Component.translatable("master.zenkai.pose.desc"); }

        @Override
        public boolean available(ServerPlayer sp) {
            return pose.allows(PlayerStatsAttachment.get(sp).getRace()) && !knows(sp, pose);
        }

        @Override
        public Component tooltip(ServerPlayer sp) {
            if (!pose.allows(PlayerStatsAttachment.get(sp).getRace())) return Component.translatable("master.zenkai.pose.wrong_race");
            return knows(sp, pose) ? Component.translatable("master.zenkai.pose.owned") : Component.empty();
        }

        /** Empieza la lección: su frase y el jugador ya en la postura. */
        public void begin(ZenkaiMasterEntity master, ServerPlayer sp) {
            face(master, sp);
            MasterChat.send(sp, masterId, Component.translatable("messages.zenkai.pose." + pose.id() + ".teach"));
            PoseServerState.force(sp, pose);
        }

        @Override
        public boolean claim(ServerPlayer sp) {
            if (!available(sp)) return false;
            MasterChat.send(sp, masterId, Component.translatable("messages.zenkai.pose." + pose.id() + ".done"));
            learn(sp, pose);
            return true;
        }
    }

    /** El jugador se puso una postura: si quien la enseña está al lado y libre, la hace con él. */
    static void join(ServerPlayer sp, CombatPose pose) {
        String id = pose.master();
        MasterScene scene = MasterScene.byClip("pose_" + pose.id());
        if (id == null || scene == null) return;
        long now = sp.serverLevel().getGameTime();
        Long last = JOINED.get(sp);
        if (last != null && now - last < JOIN_COOLDOWN) return;
        for (ZenkaiMasterEntity master : sp.serverLevel().getEntitiesOfClass(ZenkaiMasterEntity.class,
                sp.getBoundingBox().inflate(JOIN_DISTANCE), m -> id.equals(m.masterId()) && !m.isActing())) {
            if (!master.hasLineOfSight(sp) || !MasterManager.check(sp, id, master).ok()) continue;
            JOINED.put(sp, now);
            face(master, sp);
            MasterChat.send(sp, id, Component.translatable("messages.zenkai.pose.join." + id));
            MasterScenes.join(master, sp, scene);
            return;
        }
    }

    /** La postura gira el cuerpo respecto a su frente: el maestro se pone de cara al jugador antes de hacerla. */
    private static void face(ZenkaiMasterEntity master, ServerPlayer sp) {
        float yaw = (float) (Mth.atan2(sp.getZ() - master.getZ(), sp.getX() - master.getX()) * Mth.RAD_TO_DEG) - 90.0f;
        master.setYRot(yaw);
        master.setYBodyRot(yaw);
        master.setYHeadRot(yaw);
    }

    @SubscribeEvent
    public static void onGinyuDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof GinyuEntity ginyu) || !(e.getSource().getEntity() instanceof ServerPlayer)) return;
        for (var player : ginyu.level().players()) {
            if (player instanceof ServerPlayer sp && sp.distanceToSqr(ginyu) <= GINYU_RANGE * GINYU_RANGE) learn(sp, CombatPose.GINYU);
        }
    }

    /** La del cráter se gana perdiendo: en el tick siguiente al estallido se mira si el jugador cayó. */
    @SubscribeEvent
    public static void onSelfDestruct(LivingIncomingDamageEvent e) {
        // Su estallido es una técnica EXPLOSION pegada al rival (NpcTraits.startFuse). KI_SELF_DESTRUCT no vale: ese es solo
        // el daño que se hace a sí mismo el jugador que usa la técnica.
        if (!(e.getEntity() instanceof ServerPlayer sp) || !(e.getSource().getEntity() instanceof SaibamanEntity)
                || !(e.getSource().getDirectEntity() instanceof KiProjectileEntity blast)
                || blast.techniqueType() != KiTechniqueType.EXPLOSION) return;
        sp.server.tell(new TickTask(sp.server.getTickCount() + 1, () -> {
            if (sp.isDeadOrDying() || PlayerStatsAttachment.get(sp).flags().isDowned()) learn(sp, CombatPose.CRATER);
        }));
    }
}
