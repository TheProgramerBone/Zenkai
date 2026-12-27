package com.hmc.zenkai.feature.master.scene;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.entity.misc.KintounEntity;
import com.hmc.zenkai.content.entity.namek.GuruEntity;
import com.hmc.zenkai.feature.master.KorinSenzuData;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Lo que acompaña al clip de cada {@link MasterScene}: partículas, sonidos y lo que aparece en la mano, por tick. Los ticks y los
 * puntos (en píxeles del modelo) son los de {@code tools/gen_master_scenes.py}.
 */
public final class MasterSceneFx {
    private MasterSceneFx() {}

    private static final DustParticleOptions CURSE = new DustParticleOptions(new Vector3f(0.42f, 0.12f, 0.55f), 1.0f);
    private static final DustParticleOptions INK = new DustParticleOptions(new Vector3f(0.08f, 0.08f, 0.12f), 0.7f);
    private static final DustParticleOptions MOONLIGHT = new DustParticleOptions(new Vector3f(1.0f, 0.95f, 0.76f), 0.8f);
    private static final DustParticleOptions BLESSING = new DustParticleOptions(new Vector3f(0.45f, 0.95f, 0.45f), 1.0f);

    private static final DustParticleOptions HALO = new DustParticleOptions(new Vector3f(0.62f, 0.86f, 1.0f), 0.6f);
    private static final DustParticleOptions HALO_CORE = new DustParticleOptions(new Vector3f(0.94f, 0.99f, 1.0f), 0.6f);

    /** Punto del modelo (píxeles; frente = -Z, su derecha = -X) en el mundo. */
    private static Vec3 at(ZenkaiMasterEntity m, double x, double y, double z) {
        double k = (m instanceof GuruEntity ? GuruEntity.MODEL_SCALE : 1.0) * m.getScale() / 16.0;
        float yaw = m.yBodyRot * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw), cos = Mth.cos(yaw);
        double front = -z * k, right = -x * k;
        return m.position().add(-sin * front - cos * right, y * k, cos * front - sin * right);
    }

    private static void puff(ZenkaiMasterEntity m, ParticleOptions type, Vec3 p, int count, double spread, double speed) {
        ((ServerLevel) m.level()).sendParticles(type, p.x, p.y, p.z, count, spread, spread, spread, speed);
    }

    private static void sound(ZenkaiMasterEntity m, SoundEvent sound, float volume, float pitch) {
        m.level().playSound(null, m.getX(), m.getEyeY(), m.getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }

    static void tick(ZenkaiMasterEntity m, MasterScenes.Running run) {
        int t = run.tick;
        ServerPlayer sp = run.player;
        switch (run.scene) {
            case BILLS_CURIOUS -> {
                if (t == 34 || t == 42) sound(m, SoundEvents.FOX_SNIFF, 0.8f, 0.7f);
                if (t == 54 || t == 60) bite(m, 1.0f);
                if (t == 72 || t == 76 || t == 80) bite(m, 1.1f);
            }
            case BILLS_DEVOUR -> {
                if (t == 9) sound(m, SoundEvents.CAT_AMBIENT, 0.9f, 0.6f);
                devour(m, t, 18, 46);
            }
            case BILLS_AWE -> {
                if (t == 34 || t == 42) sound(m, SoundEvents.FOX_SNIFF, 0.8f, 0.7f);
                if (t == 53) sound(m, SoundEvents.CAT_AMBIENT, 0.9f, 0.6f);
                devour(m, t, 62, 90);
            }
            case BILLS_BORED -> {
                if (t == 14) sound(m, SoundEvents.SNOWBALL_THROW, 0.5f, 0.8f);
                if (t == 32 || t == 38 || t == 44 || t == 50) bite(m, 0.8f);
            }
            case BILLS_DISGUST -> {
                if (t == 16) sound(m, SoundEvents.FOX_SNIFF, 0.8f, 0.7f);
                if (t == 22) sound(m, SoundEvents.CAT_HISS, 0.6f, 0.7f);
                if (t == 52) bite(m, 0.7f);
                if (t == 60) sound(m, SoundEvents.GENERIC_DRINK, 0.8f, 0.6f);
            }
            case WHIS_WARD -> whis(m, sp, t);
            case VEGETA_MOON -> {
                if (t == 4) sound(m, SoundEvents.BEACON_POWER_SELECT, 0.6f, 1.4f);
                if (t >= 4 && t < 26) puff(m, MOONLIGHT, at(m, -4, 20, -11), 3, 0.12, 0.0);
                if (t >= 26 && t < 31) puff(m, ParticleTypes.END_ROD, at(m, -5, 34, -2), 2, 0.08, 0.02);
            }
            case VEGETA_FLASK -> {
                if (t == 16) m.setSceneItem(new ItemStack(ModItems.PRIDE_FLASK.get()));
                if (t == 32) toss(m, sp, m.sceneItem(), at(m, -6, 20, -8), true);
            }
            case GOKU_TRAVEL -> {
                if (t == 76) appear(m);
            }
            case ROSHI_MILK -> {
                if (t == 8) m.setSceneItem(new ItemStack(ModItems.TURTLE_MILK.get()));
                if (t == 32 || t == 37 || t == 42) sound(m, SoundEvents.GENERIC_DRINK, 0.7f, 0.9f);
            }
            case KAMI_PURIFY -> {
                Vec3 p = at(m, 0, 23, -9);
                if (t < 46) {
                    if (t % 2 == 0) puff(m, CURSE, p, 3, 0.18, 0.0);
                    if (t % 4 == 0) puff(m, ParticleTypes.SMOKE, p, 2, 0.12, 0.01);
                    if (t == 4) sound(m, SoundEvents.SOUL_ESCAPE.value(), 1.2f, 0.8f);
                } else if (t == 46) {
                    sound(m, SoundEvents.WOOD_HIT, 1.0f, 0.7f);
                    sound(m, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 0.8f);
                    puff(m, ParticleTypes.END_ROD, p, 24, 0.1, 0.12);
                } else if (t < 74 && t % 3 == 0) puff(m, ParticleTypes.END_ROD, p, 1, 0.2, 0.01);
            }
            case TORIBOT_REDRAW -> {
                if (t == 6) m.setSceneProp(new ItemStack(Items.FEATHER));
                if (t >= 16 && t < 58) {
                    puff(m, INK, at(m, 3.0 * Math.sin(t * 0.9), 13 + 3.0 * Math.sin(t * 0.55), -12), 1, 0.02, 0.0);
                    if (t % 9 == 0) sound(m, SoundEvents.VILLAGER_WORK_CARTOGRAPHER, 0.6f, 1.3f);
                }
                if (t == 59) {
                    puff(m, ParticleTypes.CRIT, at(m, 0, 13, -14), 10, 0.1, 0.25);
                    sound(m, SoundEvents.ITEM_PICKUP, 0.7f, 0.8f);
                }
                if (t == 62 || t == 66) puff(m, ParticleTypes.SPLASH, at(m, 5, 24, -5), 3, 0.05, 0.0);
            }
            case KAIO_LISTEN -> {
                if (t % 10 == 0) sound(m, SoundEvents.NOTE_BLOCK_BIT.value(), 0.35f, 1.2f + 0.2f * (t / 10 % 4));
            }
            case KAIO_FOUND -> {
                if (t == 2) {
                    sound(m, SoundEvents.NOTE_BLOCK_BELL.value(), 1.0f, 1.6f);
                    puff(m, ParticleTypes.NOTE, at(m, 0, 36, 0), 4, 0.4, 0.5);
                }
                if (t == 12) m.setSceneItem(new ItemStack(ModItems.KAIO_NOTE.get()));
            }
            case KORIN_SENZU -> {
                if (t == 0) m.setSceneProp(new ItemStack(Items.DECORATED_POT));
                if (t == 12 || t == 20 || t == 28) sound(m, SoundEvents.DECORATED_POT_INSERT, 0.8f, 0.9f + t * 0.01f);
                if (t == 36) m.setSceneItem(new ItemStack(ModItems.SENZU_BEAN.get()));
                if (t >= 46 && t <= 70 && (t - 46) % 6 == 0
                        && (t - 46) / 6 < KorinSenzuData.get(sp.server).remaining(sp.server, sp.getUUID())) {
                    toss(m, sp, new ItemStack(ModItems.SENZU_BEAN.get()), at(m, 5, 13, -6), false);
                }
            }
            case KORIN_CLOUD -> cloud(m, run, t);
            case GURU_UNLEASH -> {
                Vec3 head = sp.position().add(0, sp.getBbHeight() + 0.25, 0);
                if (t >= 26 && t < 60 && t % 2 == 0) puff(m, HALO, head, 3, 0.3, 0.0);
                if (t == 26) sound(m, SoundEvents.BEACON_AMBIENT, 1.2f, 0.8f);
                if (t == 62) {
                    // Tres anillos alrededor, nunca encima: en primera persona un destello aquí lo ciega.
                    for (int i = 0; i < 48; i++) {
                        double a = i * Math.PI / 8;
                        puff(m, i % 2 == 0 ? HALO_CORE : HALO,
                                sp.position().add(Math.cos(a) * 1.3, 0.2 + 0.7 * (i / 16), Math.sin(a) * 1.3), 2, 0.05, 0.0);
                    }
                    m.level().playSound(null, sp.blockPosition(), ModSounds.TRANSFORM_BURST_CLASSIC.get(), SoundSource.PLAYERS, 0.5f, 1.2f);
                }
            }
            case GURU_HARVEST -> {
                Vec3 p = at(m, 0, 20, -15);
                if (t == 8) m.setSceneItem(new ItemStack(Items.GLASS_BOTTLE));
                if (t >= 10 && t < 54) {
                    double a = t * 0.5, r = 0.9 * (1.0 - (t - 10) / 44.0) + 0.1;
                    puff(m, BLESSING, p.add(Math.cos(a) * r, 0.3 * Math.sin(t * 0.3), Math.sin(a) * r), 2, 0.03, 0.0);
                    if (t % 3 == 0) puff(m, ParticleTypes.HAPPY_VILLAGER, p.add(-Math.cos(a) * r, 0, -Math.sin(a) * r), 1, 0.03, 0.0);
                    if (t % 12 == 0) sound(m, SoundEvents.AZALEA_LEAVES_PLACE, 1.0f, 0.8f);
                }
                if (t == 54) {
                    m.setSceneItem(GuruEntity.harvestPotion());
                    sound(m, SoundEvents.BOTTLE_FILL, 1.0f, 1.0f);
                    puff(m, ParticleTypes.HAPPY_VILLAGER, p, 14, 0.35, 0.0);
                }
            }
            case KAIO_WRISTBANDS -> {
                if (t == 6) m.setSceneItem(new ItemStack(ModItems.WEIGHTED_STRAPS.get()));
                if (t == 24) thud(m, at(m, -6, 1, -13));
                if (t == 30 || t == 38 || t == 46) sound(m, SoundEvents.VILLAGER_NO, 0.6f, 0.7f);
                if (t == 62) toss(m, sp, m.sceneItem(), at(m, -6, 16, -11), true);
            }
            case ROSHI_SHELL -> {
                if (t == 8) m.setSceneItem(new ItemStack(ModItems.WEIGHTED_TURTLE_SHELL.get()));
                if (t == 27) thud(m, at(m, 4, 1, -11));
                if (t == 36 || t == 44) sound(m, SoundEvents.VILLAGER_CELEBRATE, 0.7f, 0.75f);
                if (t >= 62 && t < 74 && t % 4 == 0) puff(m, ParticleTypes.POOF, at(m, 4, 1, -11 - (t - 62)), 1, 0.1, 0.0);
            }
            case PICCOLO_CAPE -> {
                // Si el jugador se va a mitad, setBare caduca solo y vuelve a estar vestido.
                if (t == 26 && m instanceof com.hmc.zenkai.content.entity.master.PiccoloEntity piccolo) {
                    piccolo.setBare(100);
                    m.setSceneItem(new ItemStack(ModItems.WEIGHTED_CAPE.get()));
                    sound(m, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0f, 0.7f);
                }
                if (t == 50) {
                    toss(m, sp, m.sceneItem(), at(m, -6, 22, -10), true);
                    toss(m, sp, new ItemStack(ModItems.WEIGHTED_TURBAN.get()), at(m, -5, 24, -10), false);
                }
                if (t == 62) thud(m, sp.position());
            }
            case BABIDI_MARK -> mark(m, sp, t);
            case FREEZER_ESCORT -> {
                if (t == 24) sound(m, SoundEvents.BAMBOO_BREAK, 1.2f, 1.8f);
            }
        }
    }

    /** Justo después de cumplir el servicio. */
    static void served(ZenkaiMasterEntity m, MasterScenes.Running run) {
        // Goku se va con el jugador y vuelve un momento después; si no había dónde pisar, no se movió nadie.
        if (run.scene == MasterScene.GOKU_TRAVEL && (run.player.level() != m.level() || run.player.distanceToSqr(m) > 256)) {
            m.setInvisible(true);
        }
    }

    /** Recoge lo que la escena dejó en el mundo. */
    public static void clear(ZenkaiMasterEntity m, MasterScenes.Running run) {
        if (run.actor != null) run.actor.discard();
        run.actor = null;
        appear(m);
    }

    private static void appear(ZenkaiMasterEntity m) {
        if (!m.isInvisible()) return;
        m.setInvisible(false);
        sound(m, ModSounds.TELEPORT.get(), 0.4f, 1.0f);
    }

    /** Un bocado: migas de lo que tiene en la mano y su sonido. */
    private static void bite(ZenkaiMasterEntity m, float pitch) {
        ItemStack food = m.sceneItem();
        if (food.isEmpty()) return;
        puff(m, new ItemParticleOption(ParticleTypes.ITEM, food), at(m, 0, 26, -7), 7, 0.08, 0.05);
        sound(m, food.getEatingSound(), 0.8f, pitch);
    }

    private static void devour(ZenkaiMasterEntity m, int t, int from, int to) {
        if (t >= from && t < to && (t - from) % 4 == 0) bite(m, 1.2f + m.getRandom().nextFloat() * 0.3f);
        if (t == to + 6) sound(m, SoundEvents.PLAYER_BURP, 0.8f, 0.7f);
    }

    /** El golpe de bastón y el anillo de luz que se cierra sobre el jugador, de los pies a la cabeza. */
    private static void whis(ZenkaiMasterEntity m, ServerPlayer sp, int t) {
        if (t == 18) {
            sound(m, SoundEvents.AMETHYST_BLOCK_HIT, 1.4f, 0.6f);
            sound(m, SoundEvents.BELL_RESONATE, 0.8f, 1.6f);
            puff(m, ParticleTypes.END_ROD, at(m, -8, 36, -6), 10, 0.08, 0.05);
        }
        if (t < 20 || t > 50) return;
        double f = (t - 20) / 30.0, r = 2.4 - 1.3 * f, y = 0.1 + f * sp.getBbHeight();
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + t * 0.12;
            // Polvo y no END_ROD: el jugador está DENTRO en primera persona y esos destellos se quedan segundos tapándole la vista.
            puff(m, i % 3 == 0 ? HALO_CORE : HALO, sp.position().add(Math.cos(a) * r, y, Math.sin(a) * r), 1, 0, 0);
        }
        if (t == 50) sound(m, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 1.3f);
    }

    /** Algo muy pesado contra el suelo. */
    private static void thud(ZenkaiMasterEntity m, Vec3 p) {
        sound(m, SoundEvents.ANVIL_LAND, 0.6f, 0.6f);
        // A ras de suelo: el humo que sube le tapaba la cara a quien lo dejó caer.
        puff(m, new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, m.level().getBlockState(m.getOnPos())), p, 30, 0.35, 0.1);
        puff(m, ParticleTypes.POOF, p, 4, 0.3, 0.01);
    }

    /** Babidi junta la magia entre las palmas, la lanza y la marca se cierra en un anillo oscuro sobre la frente. */
    private static void mark(ZenkaiMasterEntity m, ServerPlayer sp, int t) {
        Vec3 palms = at(m, 0, 32, -4);   // sobre la cabeza: delante le tapaba la cara
        if (t == 4 || t == 80) sound(m, SoundEvents.WITCH_CELEBRATE, 0.9f, 1.4f);
        if (t == 20) sound(m, SoundEvents.EVOKER_PREPARE_ATTACK, 0.8f, 1.2f);
        if (t >= 20 && t < 52) {
            double a = t * 0.6, r = 0.7 * (52 - t) / 32.0 + 0.1;
            puff(m, CURSE, palms.add(Math.cos(a) * r, 0.3 * Math.sin(a) * r, Math.sin(a) * r), 1, 0.03, 0.0);
            puff(m, CURSE, palms.add(-Math.cos(a) * r, -0.3 * Math.sin(a) * r, -Math.sin(a) * r), 1, 0.03, 0.0);
        }
        // Al pecho y no a los ojos: en primera persona el rayo tapaba la vista.
        Vec3 chest = sp.position().add(0, sp.getBbHeight() * 0.65, 0);
        if (t == 54) sound(m, SoundEvents.EVOKER_CAST_SPELL, 1.0f, 1.1f);
        if (t >= 54 && t < 64) {
            puff(m, CURSE, palms.lerp(chest, Math.min(0.7, (t - 54) / 10.0)), 2, 0.04, 0.0);
        }
        if (t >= 60 && t < 72 && t % 2 == 0) {
            double r = 1.9 - (t - 60) * 0.04, y = sp.getBbHeight() * (t - 60) / 12.0;
            for (int i = 0; i < 12; i++) {
                puff(m, CURSE, sp.position().add(Math.cos(i * Math.PI / 6) * r, y, Math.sin(i * Math.PI / 6) * r), 1, 0, 0);
            }
        }
    }

    /** La Kinton llega volando, da una vuelta alrededor del jugador y se recoge ante Karin. */
    private static void cloud(ZenkaiMasterEntity m, MasterScenes.Running run, int t) {
        ServerPlayer sp = run.player;
        if (t == 12) sound(m, SoundEvents.NOTE_BLOCK_FLUTE.value(), 1.2f, 1.5f);
        if (t == 16) sound(m, SoundEvents.NOTE_BLOCK_FLUTE.value(), 1.2f, 1.9f);
        Vec3 from = m.position().subtract(sp.position()).multiply(1, 0, 1);
        double base = Math.atan2(from.z, from.x);
        if (t == 20) {
            KintounEntity cloud = new KintounEntity(ModEntities.KINTOUN.get(), m.level());
            cloud.actInScene();
            Vec3 far = orbit(sp, base + 0.9, 14.0, 7.0);
            cloud.moveTo(far.x, far.y, far.z, 0f, 0f);
            m.level().addFreshEntity(cloud);
            run.actor = cloud;
        }
        if (run.actor == null) return;
        Vec3 goal;
        if (t < 40) {
            double f = (t - 20) / 20.0, e = f * f * (3 - 2 * f);
            goal = orbit(sp, base + 0.9, Mth.lerp(e, 14.0, 2.6), Mth.lerp(e, 7.0, 0.6));
        } else if (t < 78) {
            goal = orbit(sp, base + 0.9 + (t - 40) / 38.0 * (Math.PI * 2 - 0.9), 2.6, 0.6 + 0.3 * Math.sin(t * 0.25));
        } else {
            goal = run.actor.position().lerp(at(m, 22, 3, -8), 0.3);
        }
        Vec3 step = goal.subtract(run.actor.position());
        if (step.horizontalDistanceSqr() > 1.0E-4) run.actor.setYRot((float) (Mth.atan2(step.z, step.x) * Mth.RAD_TO_DEG) - 90f);
        run.actor.setPos(goal);
        if (t == 88) {
            puff(m, ParticleTypes.CLOUD, run.actor.position().add(0, 0.4, 0), 24, 0.4, 0.04);
            sound(m, SoundEvents.ITEM_PICKUP, 0.8f, 0.7f);
            run.actor.discard();
            run.actor = null;
            m.setSceneItem(new ItemStack(ModItems.KINTOUN_ITEM.get()));
        }
    }

    private static Vec3 orbit(ServerPlayer sp, double angle, double radius, double height) {
        return sp.position().add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    /** Lanza el objeto al jugador. Es solo el gesto: nadie puede recogerlo y desaparece solo; el de verdad llega al final. */
    private static void toss(ZenkaiMasterEntity m, ServerPlayer sp, ItemStack stack, Vec3 from, boolean empties) {
        if (stack.isEmpty()) return;
        int flight = 12;
        Vec3 to = sp.position().add(0, sp.getBbHeight() * 0.6, 0).subtract(from);
        ItemEntity thrown = new ItemEntity(m.level(), from.x, from.y, from.z, stack.copyWithCount(1),
                to.x / flight, to.y / flight + 0.02 * flight, to.z / flight);
        thrown.setNeverPickUp();
        thrown.lifespan = flight;
        m.level().addFreshEntity(thrown);
        sound(m, SoundEvents.SNOWBALL_THROW, 0.5f, 1.0f);
        if (empties) m.setSceneItem(ItemStack.EMPTY);
    }
}
