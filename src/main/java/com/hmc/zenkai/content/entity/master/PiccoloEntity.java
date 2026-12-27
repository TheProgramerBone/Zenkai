package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Piccolo: Makankosappo y Masenko. Regala su capa y su turbante con peso, una vez por jugador, y se queda un día sin ellos:
 *  entonces se le ve el gi y marca su PL entero (322 con el peso y 408 sin él, lo que leyó Raditz). */
public class PiccoloEntity extends ZenkaiMasterEntity {

    /** Lo que tarda en hacerse otra ropa. */
    public static final int BARE_TICKS = 24000;
    /** PL con el peso puesto y sin él: el de la ficha es el segundo. */
    private static final double WEIGHTED_PL = 322.0 / 408.0;

    private static final EntityDataAccessor<Boolean> DATA_WEIGHTED =
            SynchedEntityData.defineId(PiccoloEntity.class, EntityDataSerializers.BOOLEAN);
    private int bareTicks;

    public PiccoloEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "piccolo"; }

    @Override
    public float portraitHeight() { return 2.3f; }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_WEIGHTED, true);
    }

    /** ¿Lleva la capa y el turbante? Vale en los dos lados. */
    public boolean isWeighted() { return this.entityData.get(DATA_WEIGHTED); }

    /** Se quita el peso durante {@code ticks}; 0 = se lo vuelve a poner. */
    public void setBare(int ticks) {
        bareTicks = Math.max(0, ticks);
        this.entityData.set(DATA_WEIGHTED, bareTicks == 0);
    }

    @Override
    public long shownPl(long base) { return isWeighted() ? Math.round(base * WEIGHTED_PL) : base; }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && bareTicks > 0 && --bareTicks == 0) setBare(0);
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("BareTicks", bareTicks);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setBare(tag.getInt("BareTicks"));
    }

    @Override
    protected List<MasterService> services() {
        return List.of(SimpleMasterService.once(masterId(), "cape", sp -> null, sp -> {
            SimpleMasterService.give(sp, ModItems.WEIGHTED_CAPE.get().getDefaultInstance());
            SimpleMasterService.give(sp, ModItems.WEIGHTED_TURBAN.get().getDefaultInstance());
            setBare(BARE_TICKS);
            MasterReply.say(sp, "piccolo", Component.translatable("messages.zenkai.piccolo.cape").withStyle(ChatFormatting.GREEN));
        }));
    }
}
