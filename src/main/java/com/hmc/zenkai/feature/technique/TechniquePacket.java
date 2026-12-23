package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.api.event.MasterPurchaseEvent;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.master.MasterManager;
import com.hmc.zenkai.feature.player.MindBudget;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * C2S del sistema de técnicas (validación 100% servidor).
 * op = UNLOCK: desbloquear un tipo (cuesta type.tpCost). Si el tipo tiene master() (técnica
 *              firma, ver TechniqueDef), 'name' se REUTILIZA para llevar el id del maestro
 *              delante de quien se está comprando ("" = ninguno) — mismo truco que ya usa BIND
 *              con 'size'; UNLOCK no usa 'name' para nada más.
 * op = SAVE:   crear (slot = -1) o editar (slot >= 0) una instancia.
 * op = DELETE: borrar el slot indicado (las asignaciones se reparan solas).
 * op = BIND:   asignar el slot a una posición del overlay (usa 'size' como posición 0..8;
 *              -1 = quitar). Sí, reutiliza el campo.
 * op = MOVE:   subir/bajar una instancia dentro de la lista (usa 'size' como DESPLAZAMIENTO
 *              con signo — mismo campo reutilizado que BIND). No cambia las asignaciones:
 *              swapSlots las arrastra con la técnica.
 * Los sonidos viajan como texto ("" = ninguno) y se validan contra TechniqueAssets: el
 * cliente puede mandar cualquier id, así que aquí se comprueba que esté registrado.
 */
public record TechniquePacket(byte op, int slot, String typeName, String name,
                              int rgb, int size, int effect, String chargeSound, String releaseSound, int animSet, int rgb2)
        implements CustomPacketPayload {

    public static final byte OP_UNLOCK = 0;
    public static final byte OP_SAVE = 1;
    public static final byte OP_DELETE = 2;
    public static final byte OP_BIND = 3;
    public static final byte OP_FORGET = 4;
    public static final byte OP_MOVE = 5;

    private static final int SOUND_ID_MAX = 128;

    /** Valores de partida de la instancia que se crea sola al aprender una técnica firma. La
     *  animación de aquí es solo un relleno: la real la impone el datapack (anim_set, igual que
     *  charge_sound/release_sound) al leer la instancia — ver KiTechnique.animSet(). */
    private static final int SIGNATURE_DEFAULT_SIZE = 3;
    private static final int SIGNATURE_DEFAULT_ANIM = 1;

    public static final Type<TechniquePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "technique"));

    public static final StreamCodec<FriendlyByteBuf, TechniquePacket> STREAM_CODEC =
            StreamCodec.of(
                    (buf, pkt) -> {
                        buf.writeByte(pkt.op());
                        buf.writeVarInt(pkt.slot());
                        buf.writeUtf(pkt.typeName(), 32);
                        buf.writeUtf(pkt.name(), KiTechnique.MAX_NAME_LENGTH * 4);
                        buf.writeInt(pkt.rgb());
                        buf.writeVarInt(pkt.size());
                        buf.writeVarInt(pkt.effect());
                        buf.writeUtf(pkt.chargeSound(), SOUND_ID_MAX);
                        buf.writeUtf(pkt.releaseSound(), SOUND_ID_MAX);
                        buf.writeVarInt(pkt.animSet());
                        buf.writeInt(pkt.rgb2());
                    },
                    buf -> new TechniquePacket(buf.readByte(), buf.readVarInt(),
                            buf.readUtf(32), buf.readUtf(KiTechnique.MAX_NAME_LENGTH * 4),
                            buf.readInt(), buf.readVarInt(), buf.readVarInt(),
                            buf.readUtf(SOUND_ID_MAX), buf.readUtf(SOUND_ID_MAX),
                            buf.readVarInt(), buf.readInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    // ---- Constructores de conveniencia (cliente) ----
    /** Desbloqueo normal (sin maestro delante). Para una técnica firma, usar la otra
     *  sobrecarga con el id del maestro — esta manda "" y el servidor la rechazará. */
    public static TechniquePacket unlock(KiTechniqueType t) {
        return unlock(t, "");
    }

    /** Desbloqueo ANTE UN MAESTRO: 'masterId' viaja en 'name' (ver comentario de la clase). */
    public static TechniquePacket unlock(KiTechniqueType t, String masterId) {
        return new TechniquePacket(OP_UNLOCK, -1, t.name(), masterId, 0, 0, 0, "", "", 1, -1);
    }

    /** Olvidar un tipo de ki: libera su MIND y devuelve el TP. */
    public static TechniquePacket forget(KiTechniqueType t) {
        return new TechniquePacket(OP_FORGET, -1, t.name(), "", 0, 0, 0, "", "", 1, -1);
    }

    public static TechniquePacket save(int slot, KiTechniqueType t, String name,
                                       int rgb, int size, TechniqueEffect effect,
                                       ResourceLocation chargeSound,
                                       ResourceLocation releaseSound,
                                       int animSet, int rgb2) {
        return new TechniquePacket(OP_SAVE, slot, t.name(), name, rgb, size,
                effect == null ? TechniqueEffect.NONE.ordinal() : effect.ordinal(),
                chargeSound == null ? "" : chargeSound.toString(),
                releaseSound == null ? "" : releaseSound.toString(),
                animSet, rgb2);
    }

    public static TechniquePacket delete(int slot) {
        return new TechniquePacket(OP_DELETE, slot, "", "", 0, 0, 0, "", "", 1, -1);
    }

    /** position 0..8 del overlay; -1 = desasignar. Ojo: viaja en 'size', no en 'position'. */
    public static TechniquePacket bind(int slot, int overlayPosition) {
        return new TechniquePacket(OP_BIND, slot, "", "", 0, overlayPosition, 0, "", "", 1, -1);
    }

    /**
     * offset con signo: -1 sube una posición, +1 baja. Ojo: viaja en 'size', igual que la
     * posición del overlay en bind() — el record no tiene un campo libre para esto.
     * NO se limita a ±1 porque la pantalla ya no lista TODAS las instancias en la categoría
     * ki (las de técnica firma viven en la de maestro), así que dos filas vecinas EN PANTALLA
     * pueden estar a más de un slot de distancia y la flecha tiene que saltar por encima de
     * lo que no se ve. No amplía lo que puede hacer un cliente modificado: encadenando ±1 ya
     * podía llegar a cualquier par, y swapSlots valida los dos índices igual.
     */
    public static TechniquePacket move(int slot, int offset) {
        return new TechniquePacket(OP_MOVE, slot, "", "", 0, offset, 0, "", "", 1, -1);
    }

    public static void handle(TechniquePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            if (!att.isRaceChosen()) return;

            boolean changed = switch (pkt.op()) {
                case OP_UNLOCK -> handleUnlock(sp, att, pkt);
                case OP_SAVE -> {
                    boolean ok = handleSave(sp, att, pkt);
                    // El editor ya aplicó el guardado en su copia (optimista): si el servidor lo rechaza, se resincroniza
                    // para que la técnica fantasma desaparezca, y handleSave ya dijo por qué (P8.4).
                    if (!ok) PlayerLifeCycle.syncIfServer(sp);
                    yield ok;
                }
                case OP_DELETE -> {
                    boolean ok = att.techniques().slot(pkt.slot()) != null;
                    if (ok) att.techniques().removeSlot(pkt.slot());
                    yield ok;
                }
                case OP_BIND -> {
                    boolean ok = att.techniques().slot(pkt.slot()) != null;
                    if (ok) att.techniques().bind(pkt.size(), pkt.slot());
                    yield ok;
                }
                case OP_FORGET -> handleForget(att, pkt);
                case OP_MOVE -> {
                    int offset = pkt.size();   // con signo, ver move(): no es solo ±1
                    yield offset != 0
                            && att.techniques().swapSlots(pkt.slot(), pkt.slot() + offset);
                }
                default -> false;
            };
            if (changed) PlayerLifeCycle.syncIfServer(sp);
        });
    }

    private static boolean handleUnlock(ServerPlayer sp, PlayerStatsAttachment att, TechniquePacket pkt) {
        KiTechniqueType type = KiTechniqueType.byName(pkt.typeName());
        if (type == null || !type.enabled() || att.techniques().isUnlocked(type)) return false;
        if (!MindBudget.canUnlock(att, type)) return false;

        // Técnica firma (ver TechniqueDef, "TÉCNICA FIRMA"): solo SU maestro la enseña, en
        // persona. Mismo embudo que SkillBuyPacket usa para el nivel 1 de una habilidad con
        // maestro — un cliente que no manda el masterId correcto (o lo manda sin estar
        // delante) se queda exactamente igual que si no hubiera pedido nada.
        // Puede haber varios: vale cualquiera de la lista, y es con ESE con quien se comprueba la admisión.
        String master = type.master().isEmpty() ? "" : pkt.name(); // 'name' reutilizado como masterId
        if (!type.master().isEmpty()) {
            if (!TechniqueDef.taughtBy(type.master(), master)) return false;
            Entity masterEntity = MasterManager.findNearby(sp, master);
            if (masterEntity == null) return false;
            MasterManager.Result r = MasterManager.check(sp, master, masterEntity);
            if (!r.ok()) { MasterManager.tell(sp, master, r); return false; }
        }

        if (att.getTP() < type.tpCost()) return false;

        if (!master.isEmpty()) {
            var event = new MasterPurchaseEvent(sp, master, type.id());
            NeoForge.EVENT_BUS.post(event);
            if (event.isCanceled()) return false;
        }

        att.addTP(-type.tpCost());
        return grant(att, type);
    }

    /**
     * Apunta el tipo como aprendido y, si es una técnica firma, le crea su instancia.
     * SIN COBRAR NI VALIDAR NADA: quien llama ya decidió que se puede (aquí, tras comprobar
     * TP/MND/maestro; en /zenkai tech unlock, porque es un comando de administrador).
     * Existe como función aparte para que el comando no tenga que repetir la parte de la
     * instancia — que es la mitad fácil de olvidar: sin ella el jugador tiene la técnica firma
     * "aprendida" pero sin nada que asignar a una casilla, y no hay ningún error que lo diga.
     * Devuelve false si el tipo ya estaba desbloqueado (nada que sincronizar).
     * Una técnica de maestro NO cuenta contra el límite de 12 slots de ki (ese límite es solo
     * para las que fabrica el jugador en el editor, ver PlayerTechniques.customSlotCount()),
     * así que su instancia se crea siempre, sin gate de hueco.
     */
    public static boolean grant(PlayerStatsAttachment att, KiTechniqueType type) {
        if (att.techniques().isUnlocked(type)) return false;
        att.techniques().unlock(type);

        // Una técnica firma no se "fabrica" en el editor como las genéricas: el maestro te la
        // enseña ENTERA, así que su instancia se crea aquí mismo y aparece ya lista para
        // asignar. El nombre se guarda VACÍO a propósito — displayName() cae al nombre
        // traducido del tipo, y así cada jugador lo lee en su idioma (ver KiTechnique).
        if (!type.master().isEmpty()) {
            att.techniques().addSlot(new KiTechnique("", type, type.defaultRgb(),
                    SIGNATURE_DEFAULT_SIZE, TechniqueEffect.NONE, null, null,
                    SIGNATURE_DEFAULT_ANIM));
        }
        return true;
    }

    private static boolean handleForget(PlayerStatsAttachment att, TechniquePacket pkt) {
        KiTechniqueType type = KiTechniqueType.byName(pkt.typeName());
        if (type == null || !att.techniques().isUnlocked(type)) return false;

        att.techniques().forget(type);
        att.addTP(type.tpCost());
        return true;
    }

    private static boolean handleSave(ServerPlayer sp, PlayerStatsAttachment att, TechniquePacket pkt) {
        KiTechniqueType type = KiTechniqueType.byName(pkt.typeName());
        if (type == null || !type.enabled()) return false;
        if (!att.techniques().isUnlocked(type)) {
            // Lo normal es que el editor no deje guardar un tipo bloqueado; con una técnica pegada (P8.4) o un cliente
            // desfasado puede llegar igual, y antes se perdía en silencio.
            com.hmc.zenkai.feature.notice.NoticePacket.send(sp, "notice.zenkai.technique.locked",
                    Component.translatable(type.nameKey()));
            return false;
        }

        // TÉCNICA FIRMA: no se edita, punto. El maestro te la enseña ENTERA — ni nombre, ni
        // tamaño, ni color, ni sonidos, ni animación. Antes solo se forzaba el color (su
        // identidad visual) y el resto seguía siendo editable; desde 2026-09-06 el trato es
        // "desbloquear o equipar, y ya", así que el editor no ofrece siquiera abrirla y esta
        // línea es el respaldo del servidor para un cliente que lo intente igualmente.
        // Se rechaza TAMBIÉN la creación (slot < 0): antes era como el jugador recuperaba, gratis,
        // la instancia que borraba con la papelera, y eso era un bug — la papelera de una técnica
        // de maestro ahora la OLVIDA (OP_FORGET) y solo el maestro puede volver a enseñarla. La
        // instancia se crea sola al aprenderla (grant), que no pasa por aquí.
        if (!type.master().isEmpty()) return false;

        String name = KiTechnique.sanitizeName(pkt.name());
        int size = KiTechnique.clampSize(pkt.size());
        // El color de una técnica firma es su identidad (p.ej. "morada"), no una elección del
        // jugador: se ignora lo que mande el cliente. Aquí solo puede llegar en modo creación,
        // que es donde se reponen los valores de fábrica.
        int rgb = type.master().isEmpty() ? (pkt.rgb() & 0xFFFFFF) : type.defaultRgb();
        ResourceLocation charge = validSound(pkt.chargeSound(), true);
        ResourceLocation release = validSound(pkt.releaseSound(), false);
        int animSet = TechniqueAnimSet.clamp(pkt.animSet());
        // Segundo color: libre en una técnica normal (-1 = ninguno); en una firma lo impone el
        // datapack al LEER (KiTechnique.rgb2), así que lo que mande el cliente da igual.
        int rgb2 = pkt.rgb2() < 0 ? -1 : (pkt.rgb2() & 0xFFFFFF);

        if (pkt.slot() < 0) { // crear
            // El límite de 12 solo aplica a técnicas que el jugador fabrica (sin master): una
            // técnica firma recreada aquí (papelera -> "Create") no ocupa ese hueco, ver
            // PlayerTechniques.customSlotCount().
            if (type.master().isEmpty()
                    && att.techniques().customSlotCount() >= ServerConfig.techniqueMaxSlots()) {
                com.hmc.zenkai.feature.notice.NoticePacket.send(sp, "notice.zenkai.technique.slots_full",
                        ServerConfig.techniqueMaxSlots());
                return false;
            }
            KiTechnique created = new KiTechnique(name, type, rgb, size,
                    TechniqueEffect.byOrdinal(pkt.effect()), charge, release, animSet);
            created.setRgb2(rgb2);
            att.techniques().addSlot(created);
            return true;
        }
        KiTechnique existing = att.techniques().slot(pkt.slot()); // editar
        if (existing == null) return false;
        // El TIPO no se puede cambiar una vez creada la técnica: es lo que decide daño, coste,
        // animación y qué efectos admite, así que reasignarlo a mitad de vida es más "borrar y
        // crear otra" que "editar" — y el TextOnlyButton del cliente ya no deja tocarlo en este
        // caso (TechniqueEditScreen), pero el servidor es quien manda: un pkt.typeName() de otro
        // tipo (cliente modificado, o un draft viejo aún abierto cuando el tipo cambió en otro
        // sitio) se IGNORA en vez de aplicarse.
        existing.set(name, existing.type(), rgb, size, TechniqueEffect.byOrdinal(pkt.effect()),
                charge, release, animSet);
        existing.setRgb2(rgb2);
        return true;
    }

    /**
     * Sonido que manda el editor, validado. "Sin sonido" ya no es una elección (2026-10-02): lo
     * vacío o desconocido cae en el PRIMER sonido de la lista, el mismo que enseña el editor por
     * defecto, así que un cliente modificado tampoco puede guardar una técnica muda. Solo queda
     * null si no hay ningún sonido registrado con el prefijo.
     */
    private static ResourceLocation validSound(String raw, boolean charge) {
        ResourceLocation id = (raw == null || raw.isEmpty()) ? null : ResourceLocation.tryParse(raw);
        boolean ok = charge ? TechniqueAssets.isValidCharge(id) : TechniqueAssets.isValidRelease(id);
        if (ok) return id;
        var list = charge ? TechniqueAssets.chargeSounds() : TechniqueAssets.releaseSounds();
        return list.isEmpty() ? null : list.get(0);
    }
}