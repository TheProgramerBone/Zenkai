package com.hmc.zenkai.feature.master.scene;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.compat.CuriosCompat;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.ItemChoiceService;
import com.hmc.zenkai.feature.master.MasterFavors;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Un servicio con escena: se cierra la pantalla, el maestro actúa y el servicio se cumple (y gasta su plazo) al terminar. Si el
 * jugador se va antes, no se gasta nada. Lo que entrega queda guardado en {@link MasterFavors} mientras tanto: ni se duplica ni
 * se pierde si se desconecta o se cierra el servidor a media escena.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MasterScenes {
    private MasterScenes() {}

    /** Más lejos que esto, el jugador se ha ido. */
    private static final double LEAVE_DISTANCE = 16.0;
    /** Tope de una escena en bucle: algo más de lo que Kaio-sama busca como mucho. */
    private static final int LOOP_LIMIT = 1300;

    /** Una escena en marcha. Vive en el maestro y no se guarda: lo que importa (el objeto) está en {@link MasterFavors}. */
    public static final class Running {
        public final MasterScene scene;
        public final ServerPlayer player;
        final Consumer<ServerPlayer> done;
        final Consumer<ServerPlayer> left;
        public int tick;
        boolean served;
        /** La prueba que manda sobre esta escena (el agua de Korin), o null en las que solo se miran. */
        public @Nullable KorinTrial trial;
        /** Lo que la escena saca al mundo (la nube de Karin); se retira con ella. */
        @Nullable Entity actor;

        Running(MasterScene scene, ServerPlayer player, Consumer<ServerPlayer> done, Consumer<ServerPlayer> left) {
            this.scene = scene;
            this.player = player;
            this.done = done;
            this.left = left;
        }
    }

    /** Lo usa quien reclama un servicio sin objeto: con escena la empieza, sin ella lo cumple ya. Devuelve true si hay escena. */
    public static boolean claim(ZenkaiMasterEntity master, ServerPlayer sp, MasterService service) {
        if ("korin".equals(master.masterId()) && "divine_water".equals(service.id()) && service.available(sp)) {
            KorinTrial.start(master, sp, service);
            return true;
        }
        MasterScene scene = MasterScene.of(sp, master.masterId(), service.id(), ItemStack.EMPTY);
        if (scene == null || !service.available(sp)) { fulfil(master, sp, service.claim(sp)); return false; }
        if (service instanceof com.hmc.zenkai.feature.pose.PoseLessons.Lesson lesson) lesson.begin(master, sp);
        play(master, sp, scene, ItemStack.EMPTY, p -> fulfil(master, p, service.claim(p)), p -> {});
        return true;
    }

    /** Lo mismo con el objeto que eligió el jugador, que pasa a manos del maestro hasta el final. */
    public static boolean use(ZenkaiMasterEntity master, ServerPlayer sp, ItemChoiceService service, int slot, String curio) {
        ItemStack chosen = service.peek(sp, slot, curio);
        MasterScene scene = chosen.isEmpty() ? null : MasterScene.of(sp, master.masterId(), service.id(), chosen);
        // Ya hay algo suyo guardado de otra escena: no se pisa.
        if (scene == null || MasterFavors.isHolding(sp)) { fulfil(master, sp, service.use(sp, slot, curio)); return false; }
        ItemStack taken = service.take(sp, slot, curio);
        if (taken.isEmpty()) return false;
        MasterFavors.hold(sp, taken);
        play(master, sp, scene, taken.copy(), p -> {
            ItemStack held = MasterFavors.release(p);
            try {
                fulfil(master, p, service.useHeld(p, held));
            } finally {
                giveBack(p, held, slot, curio);   // lo que quede de él, aunque el servicio falle
            }
        }, p -> giveBack(p, MasterFavors.release(p), slot, curio));
        return true;
    }

    /** Un servicio cumplido cuenta para el logro de recibir uno de cada maestro. */
    static void fulfil(ZenkaiMasterEntity master, ServerPlayer sp, boolean done) {
        if (done) com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp,
                com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.SERVICE_ + master.masterId());
    }

    /** El maestro hace la escena porque sí, sin premio ni pantalla de por medio. */
    public static void join(ZenkaiMasterEntity master, ServerPlayer sp, MasterScene scene) {
        master.startScene(new Running(scene, sp, p -> {}, p -> {}), ItemStack.EMPTY);
    }

    /** Empieza la escena: {@code done} se llama en su momento y {@code left} si el jugador se va antes. */
    public static void play(ZenkaiMasterEntity master, ServerPlayer sp, MasterScene scene, ItemStack shown,
                            Consumer<ServerPlayer> done, Consumer<ServerPlayer> left) {
        sp.connection.send(new ClientboundContainerClosePacket(0));
        master.startScene(new Running(scene, sp, done, left), shown);
    }

    /**
     * Un tick de la escena de {@code master}; true cuando ha terminado. Termina SIEMPRE: por su duración, porque el jugador ya
     * no está, por el tope de las que van en bucle o por un error, que se registra y la corta en vez de repetirse cada tick.
     */
    public static boolean tick(ZenkaiMasterEntity master, Running run) {
        try {
            return advance(master, run);
        } catch (RuntimeException ex) {
            Zenkai.LOGGER.error("La escena {} de {} falló y se corta", run.scene, master.masterId(), ex);
            return true;
        }
    }

    private static boolean advance(ZenkaiMasterEntity master, Running run) {
        if (!run.served && gone(master, run.player)) {
            // La pantalla del veneno no se queda abierta sin prueba detrás.
            if (run.trial != null && !run.player.hasDisconnected()) run.player.connection.send(new ClientboundContainerClosePacket(0));
            leave(run);
            return true;
        }
        if (run.trial != null) return run.trial.tick(master);
        MasterSceneFx.tick(master, run);
        run.tick++;
        if (run.scene.ticks == 0) return run.tick >= LOOP_LIMIT;
        if (!run.served && run.tick >= run.scene.cue) {
            run.served = true;
            run.done.accept(run.player);
            MasterSceneFx.served(master, run);
        }
        return run.tick >= run.scene.ticks;
    }

    /** El jugador se fue o el maestro dejó de existir: nada se gasta y lo entregado vuelve. */
    public static void leave(Running run) {
        if (run.served) return;
        run.served = true;
        run.left.accept(run.player);
    }

    private static boolean gone(ZenkaiMasterEntity master, ServerPlayer sp) {
        return sp.isRemoved() || sp.hasDisconnected() || !sp.isAlive() || sp.level() != master.level()
                || sp.distanceToSqr(master) > LEAVE_DISTANCE * LEAVE_DISTANCE || PlayerStatsAttachment.get(sp).flags().isDowned();
    }

    /** A su hueco si sigue libre; si no, donde quepa. A quien no está (o está muerto) se le guarda hasta que vuelva. */
    private static void giveBack(ServerPlayer sp, ItemStack stack, int slot, String curio) {
        if (stack.isEmpty()) return;
        if (sp.isRemoved() || sp.hasDisconnected() || !sp.isAlive()) { MasterFavors.hold(sp, stack); return; }
        if (!curio.isEmpty()) stack = CuriosCompat.tryEquip(sp, curio, stack);
        else if (slot >= 0 && sp.getInventory().getItem(slot).isEmpty()) {
            sp.getInventory().setItem(slot, stack);
            return;
        }
        if (!stack.isEmpty()) SimpleMasterService.give(sp, stack);
    }

    private static void giveHeld(ServerPlayer sp) {
        ItemStack held = MasterFavors.release(sp);
        if (!held.isEmpty()) SimpleMasterService.give(sp, held);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp && sp.isAlive()) giveHeld(sp);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) giveHeld(sp);
    }

    public static Component busy(ZenkaiMasterEntity master) {
        return Component.translatable("messages.zenkai.master.busy", master.getDisplayName());
    }
}
