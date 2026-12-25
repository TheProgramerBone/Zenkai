package com.hmc.zenkai.network;

import com.hmc.zenkai.Zenkai;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Servidor → cliente: abre la tienda de un maestro.
 * Lo que enseña sale de las SkillDef/TechniqueDef, que ya están sincronizadas, y los
 * requisitos no se muestran (si el paquete llega, es que ya pasaste). El entityId es para
 * dibujar al maestro en el panel izquierdo.
 * services: lo que ese maestro ofrece en la pestaña "Servicios" (ZenkaiMasterEntity.services()),
 * YA resuelto por jugador server-side (p. ej. "Semilla del día (3/5)") — a diferencia de
 * Skills/Técnicas, un servicio no tiene estado sincronizado por su cuenta (KorinSenzuData no
 * viaja al cliente para nada más), así que viaja aquí en el momento de abrir; un claim exitoso
 * lo refresca con MasterServicesUpdatePayload sin reabrir la pantalla entera.
 */
public record OpenMasterPayload(String masterId, int entityId, List<ServiceEntry> services)
        implements CustomPacketPayload {

    /** Los textos viajan como Component para que los traduzca el CLIENTE: resueltos en un servidor dedicado
     *  salían siempre en inglés. enabled = MasterService.available() para este jugador; tooltip es el motivo
     *  cuando enabled es false y desc lo que hace el servicio. */
    public record ServiceEntry(String id, Component label, boolean enabled, Component tooltip, Component desc,
                               String view) {
        public static final StreamCodec<FriendlyByteBuf, ServiceEntry> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.STRING_UTF8, ServiceEntry::id,
                        ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, ServiceEntry::label,
                        ByteBufCodecs.BOOL, ServiceEntry::enabled,
                        ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, ServiceEntry::tooltip,
                        ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, ServiceEntry::desc,
                        ByteBufCodecs.STRING_UTF8, ServiceEntry::view,
                        ServiceEntry::new);
    }

    public static final Type<OpenMasterPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "master_open"));

    public static final StreamCodec<FriendlyByteBuf, OpenMasterPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, OpenMasterPayload::masterId,
                    ByteBufCodecs.VAR_INT,     OpenMasterPayload::entityId,
                    ByteBufCodecs.collection(ArrayList::new, ServiceEntry.STREAM_CODEC),
                    OpenMasterPayload::services,
                    OpenMasterPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}