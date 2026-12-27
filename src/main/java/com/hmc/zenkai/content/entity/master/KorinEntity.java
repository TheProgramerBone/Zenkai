package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.alignment.AlignmentTier;
import com.hmc.zenkai.feature.master.KorinSenzuData;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.master.MasterGifts;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Korin. No enseña a volar (eso es de Kami): entrega la nube con la que se llega hasta él. Enseña las habilidades de puño (ki_fist, ki_infuse), la agilidad de subir su torre
 * (run) y meditation (compartida con Kami y King Kai, ver zenkai_skills/meditation.json), y
 * reparte semillas del ermitaño: es la razón real por la que un jugador sube su torre.
 * El reparto de senzu NO vive aquí. Vive en KorinSenzuManager (tanda 2), por la misma razón
 * por la que los requisitos de admisión viven en MasterManager: la entidad es el punto de
 * contacto, no la regla. Si el reparto estuviera en mobInteract, /zenkai o cualquier otro
 * camino que quiera dar semillas tendría que reimplementar el contador diario.
 * offerFavor (shift-clic, camino histórico) y services() (pestaña Servicios de MasterScreen,
 * camino nuevo) llaman al MISMO claimSenzu(): un solo punto de verdad, dos entradas.
 */
public class KorinEntity extends ZenkaiMasterEntity {

    public KorinEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "korin"; }

    @Override
    protected boolean offerFavor(ServerPlayer sp) {
        if (!com.hmc.zenkai.feature.master.MasterServiceRules.enabled(sp, masterId(), "senzu")) return false;
        // El atajo es el mismo servicio: también con su escena.
        com.hmc.zenkai.feature.master.scene.MasterScenes.claim(this, sp, service("senzu"));
        return true;
    }

    @Override
    protected List<MasterService> services() {
        return List.of(new MasterService() {
            @Override public String id() { return "senzu"; }

            @Override public Component label(ServerPlayer sp) {
                int left = KorinSenzuData.get(sp.server).remaining(sp.server, sp.getUUID());
                return Component.translatable("master.zenkai.korin.service.senzu",
                        left, KorinSenzuData.dailyLimit());
            }

            @Override public boolean available(ServerPlayer sp) {
                return KorinSenzuData.get(sp.server).remaining(sp.server, sp.getUUID()) > 0;
            }

            @Override public Component tooltip(ServerPlayer sp) {
                return Component.translatable("master.zenkai.service.tomorrow");
            }

            @Override public Component description(ServerPlayer sp) {
                return Component.translatable("master.zenkai.korin.service.senzu.desc");
            }

            @Override public boolean claim(ServerPlayer sp) { return claimSenzu(sp); }
        }, new MasterService() {
            @Override public String id() { return "kintoun"; }

            @Override public Component label(ServerPlayer sp) {
                return Component.translatable("master.zenkai.korin.service.kintoun");
            }

            @Override public boolean available(ServerPlayer sp) { return cloudLock(sp) == null; }

            @Override public Component tooltip(ServerPlayer sp) {
                Component why = cloudLock(sp);
                return why == null ? Component.empty() : why;
            }

            @Override public Component description(ServerPlayer sp) {
                return Component.translatable("master.zenkai.korin.service.kintoun.desc");
            }

            @Override public boolean claim(ServerPlayer sp) { return claimKintoun(sp); }
        }, SimpleMasterService.once(masterId(), "divine_water",
                sp -> {
                    var st = PlayerStatsAttachment.get(sp);
                    return st.getBody() < st.getBodyMax()
                            ? Component.translatable("master.zenkai.korin.service.divine_water.hurt") : MasterGifts.noRoom(sp);
                },
                sp -> {
                    var st = PlayerStatsAttachment.get(sp);
                    // Veneno para casi cualquiera; a quien aguanta le saca la fuerza que llevaba dentro.
                    st.setBody(Math.max(1, st.getBodyMax() / 20));
                    int tp = MasterGifts.grantPoints(sp, ServerConfig.divineWaterPoints());
                    MasterGifts.grantMind(sp, "divine_water", 10);
                    com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.DIVINE_WATER);
                    MasterReply.say(sp, "korin", Component.translatable("messages.zenkai.korin.divine_water",
                            ZenkaiNumbers.screen((long) tp)).withStyle(ChatFormatting.GREEN));
                }));
    }

    /** Por qué no toca nube, o null. Lleva una encima: no se acumulan (se repone si se pierde). */
    private static Component cloudLock(ServerPlayer sp) {
        if (isEvil(sp)) return Component.translatable("messages.zenkai.korin.kintoun_evil");
        if (sp.getInventory().contains(new ItemStack(ModItems.KINTOUN_ITEM.get()))) {
            return Component.translatable("master.zenkai.korin.service.kintoun.have");
        }
        return KorinSenzuData.get(sp.server).hasCloudToday(sp.server, sp.getUUID())
                ? Component.translatable("master.zenkai.service.tomorrow") : null;
    }

    private static boolean isEvil(ServerPlayer sp) {
        return AlignmentTier.of(PlayerStatsAttachment.get(sp).getAlignment()) == AlignmentTier.EVIL;
    }

    /** La nube Kinton: solo para quien no es malvado, una por día y solo si no lleva otra. */
    private boolean claimKintoun(ServerPlayer sp) {
        if (cloudLock(sp) != null) return false;
        KorinSenzuData.get(sp.server).claimCloud(sp.server, sp.getUUID());
        ItemStack cloud = new ItemStack(ModItems.KINTOUN_ITEM.get());
        if (!sp.getInventory().add(cloud)) sp.drop(cloud, false);
        MasterReply.say(sp, "korin", Component.translatable("messages.zenkai.korin.kintoun").withStyle(ChatFormatting.GREEN));
        return true;
    }

    /** Único punto de verdad para dar la(s) semilla(s) del día — offerFavor y el servicio de
     *  la pantalla llaman aquí, ninguno de los dos reimplementa el contador. */
    private boolean claimSenzu(ServerPlayer sp) {
        KorinSenzuData data = KorinSenzuData.get(sp.server);
        int left = data.remaining(sp.server, sp.getUUID());
        if (left <= 0) {
            MasterReply.say(sp, "korin", Component.translatable("messages.zenkai.korin.no_senzu")
                    .withStyle(ChatFormatting.GRAY));
            return true;
        }

        int given = data.claim(sp.server, sp.getUUID(), left);
        if (given <= 0) return true;

        ItemStack beans = new ItemStack(ModItems.SENZU_BEAN.get(), given);
        // Al inventario, y al suelo solo si no cabe: la torre de Korin está a 200 bloques de
        // altura y un stack que rebota por el borde no se recupera.
        if (!sp.getInventory().add(beans)) sp.drop(beans, false);

        MasterReply.say(sp, "korin", Component.translatable("messages.zenkai.korin.senzu", given)
                .withStyle(ChatFormatting.GREEN));
        sp.level().playSound(null, this.blockPosition(),
                ModSounds.SENZU_EAT.get(), SoundSource.NEUTRAL, 0.6f, 1.4f);
        return true;
    }
}
